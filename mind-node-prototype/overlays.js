'use strict';

/**
 * overlays.js —— 副事件（事件叠加）：一边做正事，一边干点别的
 *
 * 机制：
 *   · 主事件（吃饭 / 上课 / 自习 / 在家歇着 / 走路……）进入时，daemon 调 choose() 给它挑一个「副事件」；
 *   · 副事件与主事件**并行**：同时开始，时长 ≤ 主事件时长（从副事件自己的 dur 里随机，再截断到主事件结束之前）；
 *   · 收益**同时拿**：主事件的 enter / perHour 照常生效，副事件的 perHour 额外叠加（相加），
 *     比如 吃饭 + 刷手机 = 饱腹/血糖照常涨，外加多巴胺、压力降；
 *   · 主事件在跑的那段时间里，副事件的收益按 tick 逐段结算（只结算到副事件 until 为止）；
 *   · 睡觉 / 午休不叠加任何副事件（sleeping、nap 都被 deny）。
 *
 * 能不能叠加（allow / deny）：
 *   刷手机 phone  —— 几乎哪儿都行（除 睡觉/午休/上课/锻炼：上课没有手机，锻炼手机放包里）
 *   看小说 novel  —— 除 睡觉/午休/锻炼/泡温泉 都行（纸质书或离线，所以上课也能看）
 *   看动漫 anime  —— 吃饭、上课（离线）、在家歇着、网吧上网
 *   看电视 tv     —— 吃饭（食堂电视 / 家里电视）、在家歇着
 *
 * 「分享欲」：有内容的小事件（看小说 / 看动漫 / 看电视）额外带 share（每小时的分享欲增量，0..1 累积），
 * 刷手机不带；分享欲涨过阈值后，由 daemon 并入 share_state 候选（和生理状态分享共用同一个概率/冷却/上限）。
 *
 * 想加一个副事件：在 OVERLAYS 里加一项（allow 或 deny 二选一），其余不用改。
 */

const calendar = require('./calendar');

const OVERLAYS = {
  phone: {
    id: 'phone', name: '刷手机', icon: '📱', dur: [5, 25], weight: 1.0,
    deny: ['sleeping', 'nap', 'night_awake', 'class_am', 'class_pm', 'exercise', 'club', 'call'],
    perHour: { dopamine: 0.20, stress: -0.04 },
    gain: '多巴胺 +0.20/小时、压力 −0.04/小时',
    // 刷手机不给分享欲：滑完就忘，而且它是通用副事件，会给分享欲开后门
  },
  novel: {
    id: 'novel', name: '看小说', icon: '📖', dur: [10, 40], weight: 0.65,
    deny: ['sleeping', 'nap', 'night_awake', 'exercise', 'hotspring', 'call'],
    perHour: { knowledge: 0.02, stress: -0.05, dopamine: 0.04 },
    gain: '知识 +0.02/小时、压力 −0.05/小时、多巴胺 +0.04/小时、分享欲 +1.4/小时',
    share: 1.4,          // 有剧情有内容：最想跟人讲
  },
  anime: {
    id: 'anime', name: '看动漫', icon: '🎬', dur: [10, 35], weight: 0.5,
    allow: ['breakfast', 'lunch', 'dinner', 'class_am', 'class_pm', 'relax', 'rest_sick', 'internet'],
    perHour: { dopamine: 0.16, stress: -0.08 },
    gain: '多巴胺 +0.16/小时、压力 −0.08/小时、分享欲 +1.1/小时',
    share: 1.1,
  },
  tv: {
    id: 'tv', name: '看电视', icon: '📺', dur: [10, 40], weight: 0.45,
    allow: ['breakfast', 'lunch', 'dinner', 'relax', 'rest_sick'],
    perHour: { dopamine: 0.14, stress: -0.07 },
    gain: '多巴胺 +0.14/小时、压力 −0.07/小时、分享欲 +0.9/小时',
    share: 0.9,
  },
  music: {
    id: 'music', name: '听歌', icon: '🎧', dur: [10, 40], weight: 0.75,
    deny: ['sleeping', 'nap', 'night_awake', 'class_am', 'class_pm', 'exercise', 'club', 'call'],
    perHour: { dopamine: 0.06, serotonin: 0.02, stress: -0.03 },
    gain: '多巴胺 +0.06/小时、血清素 +0.02/小时、压力 −0.03/小时、分享欲 +0.5/小时',
    share: 0.5,
  },
};
for (const [id, o] of Object.entries(OVERLAYS)) o.id = id;

const NONE_WEIGHT = 0.45;       // 「这次不叠加任何副事件」的权重（和上面权重同尺度）
const MIN_OVERLAY_MIN = 4;      // 主事件短于 4 分钟就不叠了

function allowed(o, actId) {
  if (o.allow) return o.allow.includes(actId);
  if (o.deny) return !o.deny.includes(actId);
  return true;
}

/** 某个主事件能叠的副事件清单（给文档/调试/UI 用） */
function allowedIn(actId) {
  return Object.values(OVERLAYS).filter((o) => allowed(o, actId)).map((o) => o.id);
}

/**
 * 给一个主事件挑副事件。
 * @param {string} actId       主事件 id
 * @param {number} mainMinutes 主事件时长（分钟）
 * @param {Function} rng       0..1 随机函数
 * @returns {null | {id,name,icon,minutes,perHour,gain}}
 */
function choose(actId, mainMinutes, rng) {
  if (!(mainMinutes >= MIN_OVERLAY_MIN)) return null;
  const pool = Object.values(OVERLAYS).filter((o) => allowed(o, actId));
  if (!pool.length) return null;
  const total = pool.reduce((s, o) => s + o.weight, 0) + NONE_WEIGHT;
  let r = rng() * total;
  if (r < NONE_WEIGHT) return null;
  r -= NONE_WEIGHT;
  let pick = null;
  for (const o of pool) { r -= o.weight; if (r <= 0) { pick = o; break; } }
  if (!pick) pick = pool[pool.length - 1];

  const lo = Math.min(pick.dur[0], mainMinutes);
  const hi = Math.min(pick.dur[1], mainMinutes);
  let minutes = Math.round(lo + rng() * Math.max(0, hi - lo));
  minutes = Math.max(Math.min(mainMinutes, MIN_OVERLAY_MIN), Math.min(minutes, mainMinutes));
  return { id: pick.id, name: pick.name, icon: pick.icon, minutes, perHour: pick.perHour, gain: pick.gain, share: pick.share || 0 };
}

/** 按「日期 + 主事件 + 开始分钟」播种：同一个时段可复现，不同时段自然不同 */
function rngFor(dateKey, actId, fromMin) {
  return calendar.mulberry32(calendar.hashStr(`${dateKey}|overlay|${actId}|${fromMin}`));
}

/** 副事件每秒/每 tick 的收益结算（与主事件 applyPerHour 同时生效，直接相加） */
function applyPerHour(body, overlay, dtMin) {
  if (!overlay || !overlay.perHour || !(dtMin > 0)) return;
  const S = body.secretions, N = body.inner;
  const h = dtMin / 60;
  for (const [k, v] of Object.entries(overlay.perHour)) {
    if (k in S) S[k] = Math.max(0, Math.min(1.3, S[k] + v * h));
    else if (k in N) N[k] = Math.max(0, Math.min(1, N[k] + v * h));
  }
}

module.exports = { OVERLAYS, NONE_WEIGHT, MIN_OVERLAY_MIN, allowed, allowedIn, choose, rngFor, applyPerHour };