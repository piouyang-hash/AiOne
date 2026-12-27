'use strict';

/**
 * planner.js —— 自主决定「接下来干什么」（纯程序：效用打分，不用大模型）
 *
 * 世界分成两种时间：
 *   1) 硬锚点 ANCHORS：不可动 —— 睡觉（季节化：春 06:30–23:00 / 夏 06:00–23:20 / 秋 06:30–23:10 / 冬 06:40–22:50），
 *      以及工作日上学（通勤 + 上午/下午两节课，因为“要上学”是承诺）。
 *   2) 其余全部自由：每到一个决定点，给所有候选活动算一个 0~1.5 的分数，取最高的，再给它一个随机时长；
 *      分数 = 需求驱动（饿 / 累 / 压力 / 精力 / 学业 / 作业截止）+ 时段适配 + 天气适配 + 季节偏好
 *             - 今天已经做过（重复惩罚）+ 随机扰动（0~0.16，让每天不一样）。
 *
 * 决定点：上一个自由活动结束 / 锚点结束 / 新的一天。
 * 随机数用「日期 + 今天第几次决定」做种子：同一天同样的状态下结果可复现（方便调试），不同天自然不同。
 *
 * 想改行为：只改这个文件。CANDIDATES 每项：
 *   id       活动 id（对应 world.js 的 ACTIVITIES）
 *   dur      [最少分钟, 最多分钟]（会截断到下一个锚点开始之前）
 *   window   [起, 止] 一天内分钟数（0..1440），只有在这个时段里才考虑
 *   ok(ctx)  硬条件（不满足直接不考虑）
 *   score    打分函数（越大越想做）
 *   why      给事件/状态用的「为什么选它」人话说明
 */

const world = require('./world');
const calendar = require('./calendar');

const DAY_MIN = 1440;
const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const pct = (v) => Math.round(clamp(v) * 100) + '%';
const pad2 = (n) => String(n).padStart(2, '0');
const clockStr = (m) => `${pad2(Math.floor((((m % DAY_MIN) + DAY_MIN) % DAY_MIN) / 60))}:${pad2(Math.floor(m) % 60)}`;

// ── 硬锚点：睡觉 + 工作日上学 ────────────────────────────────────────────────
// 睡觉锚点由季节决定；工作日：07:10–07:50 上学路上、07:50–11:50 上午课、13:40–14:00 上学路上、14:00–16:40 下午课
const _anchorCache = new Map();
function anchorsFor(dayType, seasonId) {
  const key = `${dayType}|${seasonId || 'spring'}`;
  if (_anchorCache.has(key)) return _anchorCache.get(key);
  const sea = calendar.SEASONS[seasonId] || calendar.SEASONS.spring;
  const wakeMin = 360 + (sea.wakeShift || 0);
  const sleepMin = Math.min(DAY_MIN, 1410 + (sea.sleepShift || 0));
  const list = [
    { id: 'sleeping', from: 0, to: wakeMin },
    { id: 'sleeping', from: sleepMin, to: DAY_MIN },
  ];
  if (dayType === 'weekday') {
    list.push(
      { id: 'commute_am', from: 430, to: 470 },
      { id: 'class_am', from: 470, to: 710 },
      { id: 'commute_pm', from: 820, to: 840 },
      { id: 'class_pm', from: 840, to: 1000 },
    );
  }
  list.sort((a, b) => a.from - b.from || a.to - b.to);
  _anchorCache.set(key, list);
  return list;
}

/** 当前分钟是否在某个硬锚点里；是 → { id, from, to } */
function anchorAt(minuteOfDay, dayType, seasonId) {
  const m = ((Math.floor(minuteOfDay) % DAY_MIN) + DAY_MIN) % DAY_MIN;
  for (const a of anchorsFor(dayType, seasonId)) if (m >= a.from && m < a.to) return a;
  return null;
}

/** 下一个锚点开始的分钟数（同一天内）；今天没有了就返回 1440 */
function nextAnchorStart(minuteOfDay, dayType, seasonId) {
  const m = ((Math.floor(minuteOfDay) % DAY_MIN) + DAY_MIN) % DAY_MIN;
  let next = DAY_MIN;
  for (const a of anchorsFor(dayType, seasonId)) if (a.from > m && a.from < next) next = a.from;
  return next;
}

// ── 候选活动 ─────────────────────────────────────────────────────────────────
const inWin = (c, a, b) => c.clockMin >= a && c.clockMin < b;
const done = (c, id) => (c.today && c.today[id]) || 0;
// 感冒（needs.sick ≥ 0.30）时这些活动不考虑：不运动、不泡温泉、不出门乱逛/社交/开黑
const SICK_AVOID = new Set(['exercise', 'hotspring', 'gaming', 'internet', 'club', 'hangout', 'grocery', 'call', 'walk']);
// 距上次做这件事过了几天（没有记录 = 很久；需要 daemon 传 dayIndex + lastDone）
const daysAgo = (c, id) => (c.lastDone && c.lastDone[id] != null && c.dayIndex != null) ? c.dayIndex - c.lastDone[id] : 999;

const CANDIDATES = [
  // 早饭：醒来饿了才吃，只在早上
  {
    id: 'breakfast', dur: [25, 45], window: [330, 620],
    ok: (c) => c.needs.hunger >= 0.34 && done(c, 'breakfast') === 0,
    score: (c) => 0.12 + (c.needs.hunger - 0.30) * 2.4 + (c.clockMin < 480 ? 0.22 : 0),
    why: (c) => `早上饿了（饥饿 ${pct(c.needs.hunger)}），在家弄点吃的`,
  },
  // 午饭（食堂）
  {
    id: 'lunch', dur: [30, 50], window: [660, 840],
    ok: (c) => c.needs.hunger >= 0.34 && done(c, 'lunch') === 0,
    score: (c) => 0.10 + (c.needs.hunger - 0.30) * 2.4 + (c.clockMin >= 700 && c.clockMin < 800 ? 0.28 : 0.05),
    why: (c) => `到饭点了，饿了（饥饿 ${pct(c.needs.hunger)}），去食堂`,
  },
  // 晚饭（食堂）
  {
    id: 'dinner', dur: [30, 55], window: [1020, 1200],
    ok: (c) => c.needs.hunger >= 0.34 && done(c, 'dinner') === 0,
    score: (c) => 0.10 + (c.needs.hunger - 0.30) * 2.4 + (c.clockMin >= 1040 && c.clockMin < 1160 ? 0.26 : 0.05),
    why: (c) => `晚饭时间，饥饿 ${pct(c.needs.hunger)}，去食堂`,
  },
  // 午休
  {
    id: 'nap', dur: [25, 50], window: [740, 870],
    ok: (c) => done(c, 'nap') === 0 && (c.needs.energy < 0.72 || c.needs.sleepiness > 0.42),
    score: (c) => 0.12 + Math.max(0, 0.72 - c.needs.energy) * 1.8 + c.needs.sleepiness * 0.5 + (c.clockMin < 810 ? 0.22 : 0),
    why: (c) => `中午犯困（精力 ${pct(c.needs.energy)} / 困意 ${pct(c.needs.sleepiness)}），眯一会儿`,
  },
  // 写作业（工作日，一次；越晚越紧迫）
  {
    id: 'homework', dur: [50, 85], window: [1060, 1410],
    ok: (c) => c.dayType === 'weekday' && !c.homeworkDone,
    score: (c) => {
      const late = clamp((c.clockMin - 1140) / 260, 0, 1);
      return 0.30 + late * 1.15 + (c.needs.stress < 0.55 ? 0.14 : 0) - (c.today.homework ? 0.6 : 0) - (c.needs.sick || 0) * 0.25;
    },
    why: (c) => (c.clockMin >= 1260 ? '作业还没写，再拖就要熬夜了，硬着头皮写' : '作业还没动，趁早写掉'),
  },
  // 自习
  {
    id: 'study', dur: [40, 80], window: [420, 1350],
    ok: (c) => c.needs.stress < 0.82 && c.needs.energy > 0.30,
    score: (c) => 0.18
      + (c.dayType === 'weekday' ? (c.clockMin >= 1060 ? 0.24 : 0.04) : (c.clockMin < 720 ? 0.30 : 0.08))
      + (c.needs.stress < 0.5 ? 0.10 : 0)
      - done(c, 'study') * 0.32
      - (c.clockMin >= 1320 ? 0.50 : 0)
      - (c.needs.sick || 0) * 0.25,
    why: (c) => (c.dayType === 'weekend' && c.clockMin < 720 ? '周末上午脑子清楚，去图书馆坐会儿' : '想看点书，去图书馆'),
  },
  // 网吧开黑（压力越大越想去；周末/晚上/下雨天更想去）
  {
    id: 'gaming', dur: [50, 110], window: [540, 1380],
    ok: (c) => c.needs.energy > 0.30,
    score: (c) => 0.02
      + Math.max(0, c.needs.stress - 0.25) * 1.10
      + (c.dayType === 'weekend' ? 0.08 : 0)
      + (c.clockMin >= 1080 ? 0.08 : 0)
      + (c.weather && c.weather.outdoor === 'bad' ? 0.08 : 0)
      + (c.seasonId === 'summer' ? 0.03 : 0)
      - done(c, 'gaming') * 0.45
      - (c.needs.energy < 0.45 ? 0.30 : 0),
    why: (c) => (c.needs.stress >= 0.5 ? `心里烦（压力 ${pct(c.needs.stress)}），想开黑发泄一下` : '手痒，想去网吧打两把'),
  },
  // 网吧上网（轻度）
  {
    id: 'internet', dur: [30, 65], window: [480, 1380],
    ok: (c) => c.needs.energy > 0.25,
    score: (c) => 0.03
      + Math.max(0, c.needs.stress - 0.30) * 0.70
      + (c.weather && c.weather.outdoor === 'bad' ? 0.06 : 0)
      + (c.clockMin >= 1080 ? 0.06 : 0)
      - done(c, 'internet') * 0.50,
    why: () => '不想动脑，去网吧刷会儿网页',
  },
  // 在家自由时间
  {
    id: 'relax', dur: [25, 60], window: [340, 1410],
    ok: () => true,
    score: (c) => 0.14 + c.needs.stress * 0.50
      + (c.needs.energy < 0.5 ? (0.5 - c.needs.energy) * 1.5 : 0)
      + (c.clockMin >= 1320 ? 0.20 : 0)
      + (c.needs.sick || 0) * 0.20
      - done(c, 'relax') * 0.18,
    why: (c) => (c.clockMin >= 1320 ? '快睡觉了，在家洗漱、刷会儿手机' : '没什么事，在家瘫一会儿'),
  },
  // 操场锻炼（天气好、有精力）
  {
    id: 'exercise', dur: [35, 65], window: [420, 1120],
    ok: (c) => !world.badWeatherFor(world.ACTIVITIES.exercise, c.weather) && c.needs.energy > 0.45 && c.needs.hunger < 0.85,
    score: (c) => 0.06 + c.needs.stress * 0.85
      + (c.clockMin >= 960 ? 0.12 : 0)
      + (c.seasonId === 'summer' ? 0.06 : 0)
      - done(c, 'exercise') * 0.70,
    why: (c) => `坐了一天，想动一动（压力 ${pct(c.needs.stress)}）`,
  },
  // 散步（天气好；晴天加分）
  {
    id: 'walk', dur: [25, 55], window: [420, 1140],
    ok: (c) => !world.badWeatherFor(world.ACTIVITIES.walk, c.weather),
    score: (c) => 0.06 + c.needs.stress * 0.50
      + (c.weather && c.weather.id === 'sunny' ? 0.16 : 0.02)
      + (c.dayType === 'weekend' ? 0.08 : 0)
      + (c.seasonId === 'autumn' || c.seasonId === 'spring' ? 0.05 : 0)
      - done(c, 'walk') * 0.50,
    why: (c) => (c.weather && c.weather.id === 'sunny' ? '外面出太阳了，想去操场走两圈' : '想出去透透气，沿跑道走两圈'),
  },
  // 泡温泉（压力明显大才去；天冷/周末更想去；下雨打雷不去，下雪可以去）
  {
    id: 'hotspring', dur: [45, 80], window: [480, 1340],
    ok: (c) => c.weather && !(c.weather.outdoor === 'bad' && c.weather.id !== 'snow') && c.needs.stress >= 0.42,
    score: (c) => (c.needs.stress - 0.38) * 1.7
      + (c.seasonId === 'winter' ? 0.10 : c.seasonId === 'autumn' ? 0.04 : c.seasonId === 'summer' ? -0.10 : 0)
      + (c.dayType === 'weekend' ? 0.06 : 0)
      - done(c, 'hotspring') * 1.20,
    why: (c) => `浑身紧绷（压力 ${pct(c.needs.stress)}），想去泡个温泉松一松`,
  },
  // ── 生活 / 社交类活动（驱动：饥饿、社交需求 socialNeed、周末、天气）──────────
  // 在家做饭（替代某一顿食堂：午饭 10:30–13:00 / 晚饭 17:00–19:20；周末更愿意下厨）
  {
    id: 'cook', dur: [30, 60], window: [600, 1180],
    ok: (c) => ((c.clockMin >= 630 && c.clockMin < 780) || (c.clockMin >= 1020 && c.clockMin < 1160))
      && c.needs.hunger >= 0.34 && done(c, 'cook') === 0 && done(c, 'lunch') === 0 && done(c, 'dinner') === 0,
    // 注意：选到 cook 后由 daemon 记成 lunch（15:00 前）或 dinner（之后），这样一天不会既做饭又再吃一顿食堂
    score: (c) => 0.10 + (c.needs.hunger - 0.30) * 2.2
      + (c.dayType === 'weekend' ? 0.20 : 0.02)
      + (c.clockMin >= 1040 && c.clockMin < 1140 ? 0.10 : 0)
      + (c.needs.stress >= 0.45 ? 0.06 : 0),
    why: (c) => (c.dayType === 'weekend' ? `周末不想去食堂，家里有菜（饥饿 ${pct(c.needs.hunger)}），自己做一顿` : `食堂吃腻了，回家随便做点（饥饿 ${pct(c.needs.hunger)}）`),
  },
  // 在家洗衣服（家务：周末上午更愿意做；一天最多一次）
  {
    id: 'laundry', dur: [20, 35], window: [540, 1200],
    ok: (c) => done(c, 'laundry') === 0 && c.needs.energy > 0.35,
    score: (c) => 0.08
      + (c.dayType === 'weekend' ? 0.22 : 0.04)
      + (c.clockMin >= 540 && c.clockMin < 720 ? 0.12 : 0),
    why: (c) => (c.dayType === 'weekend' ? '周末把攒了一周的衣服洗了' : '换下来的衣服堆了两天，晚上洗一桶'),
  },
  // 超市买东西（周末更想去；傍晚饭后顺便逛）
  {
    id: 'grocery', dur: [20, 40], window: [540, 1230],
    ok: (c) => done(c, 'grocery') === 0 && c.needs.energy > 0.35 && c.needs.hunger < 0.80,
    score: (c) => 0.06
      + (c.dayType === 'weekend' ? 0.16 : 0.03)
      + (c.clockMin >= 1020 ? 0.10 : 0)
      + (c.needs.stress >= 0.40 ? 0.05 : 0),
    why: (c) => (c.clockMin >= 1020 ? '冰箱空了，去超市补点零食和明天的菜' : '顺路去超市逛逛，买点日用品'),
  },
  // 社团活动（一周几次；社交需求越高越想去；工作日晚上 / 周末下午）
  {
    id: 'club', dur: [50, 90], window: [960, 1290],
    ok: (c) => daysAgo(c, 'club') >= 2 && (c.dayType === 'weekend' ? (c.clockMin >= 840 && c.needs.socialNeed >= 0.55) : (c.clockMin >= 1020 && c.needs.socialNeed >= 0.55)),
    score: (c) => (c.needs.socialNeed - 0.50) * 1.6
      + (c.dayType === 'weekend' ? 0.12 : 0.04)
      + (c.clockMin >= 1080 ? 0.08 : 0)
      + (c.needs.energy > 0.5 ? 0.05 : -0.10)
      - done(c, 'club') * 1.20,
    why: (c) => `几天没跟人好好说话了（社交需求 ${pct(c.needs.socialNeed)}），今晚社团有活动`,
  },
  // 给朋友打电话（在家打的，社交需求高、晚上更想打）
  {
    id: 'call', dur: [15, 35], window: [480, 1320],
    ok: (c) => daysAgo(c, 'call') >= 1 && c.needs.socialNeed >= 0.60 && c.needs.energy > 0.30,
    score: (c) => 0.05
      + (c.needs.socialNeed - 0.55) * 1.4
      + (c.clockMin >= 1140 ? 0.12 : 0)
      + (c.dayType === 'weekend' ? 0.06 : 0)
      - done(c, 'call') * 1.20,
    why: (c) => `有点想找人聊聊（社交需求 ${pct(c.needs.socialNeed)}），给朋友打个电话`,
  },
  // 和朋友去咖啡馆（周末下午/傍晚，社交需求高）
  {
    id: 'hangout', dur: [70, 120], window: [780, 1260],
    ok: (c) => c.dayType === 'weekend' && c.needs.energy > 0.45 && c.needs.socialNeed >= 0.55 && done(c, 'hangout') === 0,
    score: (c) => 0.12
      + (c.needs.socialNeed - 0.50) * 1.2
      + (c.needs.stress >= 0.35 ? 0.08 : 0)
      + (c.weather && c.weather.outdoor === 'bad' ? 0.04 : 0),
    why: () => '周末约了朋友，去咖啡馆坐坐聊聊天',
  },
  // 在家养病（只有感冒时才出现：越难受越想躺着；一天几次都行，次数多了略微减分）
  {
    id: 'rest_sick', dur: [45, 90], window: [360, 1400],
    ok: (c) => (c.needs.sick || 0) >= 0.25,
    score: (c) => 0.28 + (c.needs.sick || 0) * 1.05
      + (c.needs.energy < 0.5 ? (0.5 - c.needs.energy) * 0.5 : 0)
      - done(c, 'rest_sick') * 0.12,
    why: (c) => `感冒了难受（症状 ${pct(c.needs.sick)}），在家躺着养病`,
  },
];

// ── 决定 ─────────────────────────────────────────────────────────────────────
/**
 * @param {Object} ctx { clockMin, dayType, seasonId, weather, dateKey, needs{...}, emotion{...},
 *                       today{id:count}, homeworkDone, untilNextAnchor(下一个锚点开始的绝对分钟), lastActivityId }
 * @param {Function} rng 0..1 的随机函数（按 日期+第几次决定 播种）
 * @returns {{id:string, minutes:number, score:number, why:string, altFrom?:string}}
 */
function chooseNext(ctx, rng) {
  // 到下一个锚点前能自由支配的分钟（untilNextAnchor 是绝对分钟，要减去当前分钟）
  const nextStart = ctx.untilNextAnchor == null ? DAY_MIN : ctx.untilNextAnchor;
  const cap = Math.max(15, Math.floor(nextStart - ctx.clockMin));
  const sickNow = clamp((ctx.needs && ctx.needs.sick) || 0);
  const scores = [];
  for (const cand of CANDIDATES) {
    if (cand.window && !inWin(ctx, cand.window[0], cand.window[1])) continue;
    if (sickNow >= 0.30 && SICK_AVOID.has(cand.id)) continue;
    if (cand.ok && !cand.ok(ctx)) continue;
    if (cand.dur[0] > cap) continue;          // 剩下的时间连最少时长都不够（比如快上课前的 5 分钟）→ 不选，避免「5 分钟自习/5 分钟锻炼」
    const base = cand.score ? cand.score(ctx) : 0;
    const jitter = typeof rng === 'function' ? rng() * 0.16 : 0;
    scores.push({ cand, score: base + jitter });
  }
  scores.sort((a, b) => b.score - a.score);
  let pick = scores[0];

  // 兜底：没什么特别想干的 → 在家歇着
  if (!pick || pick.score < 0.12) {
    const relax = CANDIDATES.find((x) => x.id === 'relax');
    pick = { cand: relax, score: pick ? pick.score : 0 };
  }

  const cand = pick.cand;
  const lo = cand.dur[0], hi = cand.dur[1];
  let minutes = Math.round(lo + (typeof rng === 'function' ? rng() : 0.5) * (hi - lo));
  minutes = Math.max(10, Math.min(minutes, cap));

  // 选了户外项目但天气不行 → 换成室内替代（理论上 ok 已经挡掉了，双保险）
  let id = cand.id;
  let altFrom = null;
  if (world.badWeatherFor(world.ACTIVITIES[id], ctx.weather)) {
    altFrom = id;
    id = world.weatherAlt(id, ctx.weather);
  }
  const why = cand.why ? cand.why(ctx) : '';
  return { id, minutes, score: Math.round(pick.score * 1000) / 1000, why, altFrom };
}

/** 某次决定的随机数种子：日期 + 当天第几次决定 */
function rngFor(dateKey, decisionIndex) {
  return calendar.mulberry32(calendar.hashStr(`${dateKey}|plan|${decisionIndex}`));
}

module.exports = {
  anchorsFor, anchorAt, nextAnchorStart, CANDIDATES,
  chooseNext, rngFor, clockStr,
};