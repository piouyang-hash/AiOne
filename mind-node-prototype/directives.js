'use strict';

/**
 * directives.js —— 「紧急悬挂 / 事件插入」的结构体与规则（纯函数，不碰状态）
 *
 * 场景：调用方（以后是大模型）从用户话里分析出「你现在立刻给我去吃饭」这种即时指令，
 * 把它变成一个结构体 POST 给 daemon（POST /directive）。系统不关心语义从哪来，只认结构体：
 *
 *   输入（调用方 → 系统）：
 *   {
 *     "action":   "eat",              // 想让他去干嘛：eat/sleep/class/study/homework/relax/gaming/internet/exercise/walk/hotspring
 *     "activityId": "dinner",         // 可选：直接指定活动 id（优先于 action，能精确到午饭/晚饭）
 *     "delayMin":  3,                 // 可选：几分钟后动身；不给就随机 1~6（以后按距离+交通方式算）
 *     "ttlMin":    120,               // 可选：悬挂上限，超过这么久还没轮到执行就作废
 *     "reason":    "用户让我现在去吃饭", // 可选：给人看的说明，会写进事件
 *     "source":    "llm"              // 可选：谁让的（llm | user | script）
 *   }
 *
 * 为什么是「悬挂」而不是立刻跳过去：人的动作有惯性 —— 手上这件事要么能随时放下（过几分钟动身），
 * 要么放不下（上课/睡觉/自习/打游戏/写作业……）就得先挂着等结束。这一层在 daemon 里判断。
 */

const world = require('./world');

const DEFAULTS = {
  delayMinRange: [1, 6],   // 未指定 delayMin 时：随机几分钟后动身（真正从哪到哪的耗时以后按距离+交通方式算）
  ttlMin: 120,             // 悬挂上限（分钟），超过就作废
  delayMinMax: 240,
  ttlMinMax: 720,
};

// action → 目标活动；饭点/白天/晚上决定具体是哪个活动
const ACTIONS = {
  eat:       { label: '去吃饭', dynamic: true, resolve: (c) => (c.clockMin < 600 ? 'breakfast' : c.clockMin < 900 ? 'lunch' : 'dinner') },
  sleep:     { label: '去睡觉', dynamic: true, resolve: (c) => (c.clockMin >= 1200 || c.clockMin < 360 ? 'sleeping' : 'nap') },
  class:     { label: '去上课', resolve: (c) => (c.clockMin < 720 ? 'class_am' : 'class_pm') },
  study:     { label: '去自习', resolve: () => 'study' },
  homework:  { label: '去写作业', resolve: () => 'homework' },
  relax:     { label: '回家歇着', resolve: () => 'relax' },
  gaming:    { label: '去打游戏', resolve: () => 'gaming' },
  internet:  { label: '去上网', resolve: () => 'internet' },
  exercise:  { label: '去锻炼', resolve: () => 'exercise' },
  walk:      { label: '去散步', resolve: () => 'walk' },
  hotspring: { label: '去泡温泉', resolve: () => 'hotspring' },
};
// 也可以直接点某一餐
for (const id of ['breakfast', 'lunch', 'dinner']) {
  ACTIONS[id] = { label: '去吃' + world.ACTIVITIES[id].name.replace(/^.*吃/, ''), resolve: () => id };
}

/**
 * 把调用方给的结构体校验/补全成「指令草稿」。
 * @param {Object} input 调用方结构体
 * @param {Object} ctx   { clockMin } 当前一天内的分钟数（用来解析 eat/sleep/class）
 * @returns {{ok:true, directive:Object} | {ok:false, error:string}}
 */
function normalize(input, ctx = {}) {
  if (!input || typeof input !== 'object' || Array.isArray(input)) {
    return { ok: false, error: 'directive 必须是 JSON 对象' };
  }
  const clockMin = Number.isFinite(ctx.clockMin) ? ctx.clockMin : 0;
  const rawAct = typeof input.activityId === 'string' ? input.activityId.trim()
    : (typeof input.activity === 'string' ? input.activity.trim() : '');
  const rawAction = String(input.action ?? input.intent ?? input.type ?? '').trim().toLowerCase();

  let activityId = null, label = '', def = null;
  if (rawAct) {
    if (!world.ACTIVITIES[rawAct]) return { ok: false, error: `未知的 activityId: ${rawAct}` };
    activityId = rawAct;
    label = rawAct === 'dinner' ? '去吃晚饭' : rawAct === 'lunch' ? '去吃午饭' : rawAct === 'breakfast' ? '去吃早饭' : world.ACTIVITIES[rawAct].name;
  } else {
    def = ACTIONS[rawAction];
    if (!def) return { ok: false, error: `未知的 action: ${rawAction || '(空)'}；可用：${Object.keys(ACTIONS).join('/')}，或直接给 activityId` };
    activityId = def.resolve({ clockMin });
    if (!world.ACTIVITIES[activityId]) return { ok: false, error: `action ${rawAction} 解析到了不存在的活动 ${activityId}` };
    label = def.label;
  }

  // delayMin：没给就随机几分钟
  let delayMin;
  if (input.delayMin == null) {
    const [lo, hi] = DEFAULTS.delayMinRange;
    delayMin = lo + Math.floor(Math.random() * (hi - lo + 1));
  } else {
    const n = Number(input.delayMin);
    if (!Number.isFinite(n) || n < 0) return { ok: false, error: 'delayMin 必须是非负数（分钟）' };
    delayMin = Math.min(DEFAULTS.delayMinMax, Math.round(n));
  }

  // ttlMin
  const ttlRaw = input.ttlMin == null ? DEFAULTS.ttlMin : Number(input.ttlMin);
  if (!Number.isFinite(ttlRaw) || ttlRaw <= 0) return { ok: false, error: 'ttlMin 必须是正数（分钟）' };
  const ttlMin = Math.min(DEFAULTS.ttlMinMax, Math.round(ttlRaw));

  const reason = String(input.reason ?? input.note ?? '').replace(/\s+/g, ' ').trim().slice(0, 140);
  const source = String(input.source ?? 'external').replace(/\s+/g, ' ').trim().slice(0, 32) || 'external';

  const act = world.ACTIVITIES[activityId];
  return {
    ok: true,
    directive: {
      action: rawAction || activityId,
      activityId,
      activityName: act.name,
      label,
      dynamic: !rawAct && !!(def && def.dynamic),   // eat/sleep：真正执行时按当时的钟点再算一次（挂了一节课可能就从早饭变午饭）
      delayMin, ttlMin, reason, source,
    },
  };
}

/** 动态目标（eat/sleep）在某个钟点解析成什么活动；静态的直接返回 null */
function resolveDynamic(action, clockMin) {
  const def = ACTIONS[action];
  if (!def || !def.dynamic) return null;
  const id = def.resolve({ clockMin });
  return world.ACTIVITIES[id] ? { activityId: id, activityName: world.ACTIVITIES[id].name, label: def.label } : null;
}

/** 这个活动本身能不能被中途打断（锚点类由 daemon 另外判断） */
function canInterruptActivity(actId) {
  const a = world.ACTIVITIES[actId];
  if (!a) return true;
  return a.canReply !== false;
}

module.exports = { ACTIONS, DEFAULTS, normalize, canInterruptActivity, resolveDynamic };