'use strict';

/**
 * sleep.js —— 睡眠扰动层（事件扰动 v1：先把「睡觉」做有趣）
 *
 * 睡觉原本是整块硬锚点（上床 → 睡够 → 醒），中间什么都没有。这个文件给睡觉加了内部节律和扰动：
 *
 *   ① 内部阶段（按已睡着分钟数算，15 分钟粒度的决策也能用）：
 *        入睡/浅睡（前 20 分钟）→ 每 90 分钟一个周期：深睡 0–45 分 / 浅睡 45–70 分 / REM 做梦 70–90 分
 *      REM 段偶尔发「做梦」事件（纯打扰、不醒）；在某一轮 REM 里可能触发「噩梦」→ 直接惊醒。
 *
 *   ② 扰动（disturbance）种类：
 *        dream        普通做梦（不醒）
 *        nightmare    噩梦 → 惊醒（肾上腺素/皮质醇/压力↑，安全感↓，必醒）
 *        wake         自发微醒（一夜最多一次，概率不高；翻个身、迷迷糊糊醒一下）
 *        restless     夜醒后的小动作（深呼吸、裹被子、开小夜灯、喝水、卫生间、发呆、摸手机）
 *        insomnia     醒来超过 40 分钟还睡不着 → 正式失眠（越急越清醒，小脾气/压力↑）
 *        deliberation 心理斗争：想给用户发消息，又怕吵到他（只对外向/黏人/中性有；高冷、内向不纠结）
 *        held_back    纠结完还是忍住了，没发
 *        back_to_sleep 终于又睡着
 *        sleep_report 早上收尾：昨夜小结 + 睡眠债 → 白天更容易累、午睡概率↑
 *
 *   ③ 醒着的生理规律（简化版，用户说「不知道正常生理规律」所以写死成一条规则）：
 *        半夜醒来 → 前 20–30 分钟人是清醒/心慌的（肾上腺素、皮质醇上来），
 *        到「犯困点」（默认醒来后约半小时）困意才重新漫上来 → 之后每分钟有概率睡回去；
 *        看手机会把困意往后推，被用户哄一下会更快睡着。
 *        睡不着 = 醒着（world 切到 night_awake：canReply=true、b.sleeping=false），但很困。
 *
 *   ④ 白天后果：昨夜睡得少/碎 → 写进 body.inner.sleepDebt（睡眠债）：
 *        白天困意涨得快、精力上限低、疲劳高、午睡更容易被选中（planner 看 needs.energy/sleepiness 自然会选）。
 *
 * 随机数全部用「这一夜的日期」做种子（calendar.mulberry32(hashStr(nightKey|sleep|tag))）：
 * 同一夜可复现，不同夜自然不同。
 *
 * 和 daemon 的接口（ctx 由 daemon 提供）：
 *   { dtMin, now, clockMin, wakeMin, inSleepAnchor, env, dials, nightReach, emit(evt), enterActivity(id, blk, meta) }
 * daemon 负责：调用 tick / onEnterSleeping / endNight / noteUserReplied / takeNightSend 等，
 * 以及把 disturbance 事件发出去、把 night_awake 当成一个「能回消息但不是白天」的活动。
 */

const calendar = require('./calendar');
const emo = require('./emotion');
const core = require('./physio-core');

const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const r3 = (v) => Math.round(v * 1000) / 1000;
const pad2 = (n) => String(n).padStart(2, '0');
const clockStr = (m) => `${pad2(Math.floor((((m % 1440) + 1440) % 1440) / 60))}:${pad2(Math.floor(m) % 60)}`;

// ── 梦境素材（引擎自带的短文本，只用来写进事件 detail；台词仍由调用方生成）──────────
const DREAMS = [
  '梦到在食堂打饭，排到窗口发现饭卡不见了',
  '梦到赶去上课，走到教室才想起书包还落在家里',
  '梦到在操场上放风筝，线越放越长，风筝一直往云里钻',
  '梦到图书馆多了一只橘猫，蹲在自习桌对面看你翻书',
  '梦到家里多了一扇门，推开门外面是学校操场',
  '梦到超市货架全变成了书架，随手抽一本就下起雨来',
  '梦到给朋友打电话，号码怎么按都按不对',
  '梦到在网吧打游戏，键盘上全是棉花，怎么按都没反应',
  '梦到学校后面开了一家没见过的店，门口排着长队',
  '梦到躺在一片很软的水面上，慢慢漂，一点也不冷',
  '梦到食堂的汤桶怎么也盛不满，一勺接一勺',
  '梦到在车站等一趟不知道开往哪里的车',
];

const NIGHTMARES = [
  '一直在被什么东西追，怎么跑都跑不到学校',
  '从很高的地方一脚踩空，身体猛地一坠',
  '身边所有人都不理自己，怎么喊都没人回头',
  '教室空无一人，灯一盏一盏灭掉',
  '手机屏幕一片漆黑，怎么按都亮不起来',
  '站在空荡荡的操场中央，天忽然全黑，只剩自己一个人',
  '被锁在门外，钥匙在手里怎么都插不进锁孔',
  '考试铃响了，卷子上一个字都看不清',
];

// ── 夜醒小动作 ────────────────────────────────────────────────────────────────
const REST_ACTIONS = {
  breathe: { name: '深呼吸', icon: '🌬', detail: '翻来覆去睡不着，闭着眼慢慢深呼吸、数羊', dur: [5, 10], calm: 0.35, eff: { adrenaline: -0.10, cortisol: -0.04, stress: -0.03, endorphin: 0.05 } },
  blanket: { name: '裹紧被子', icon: '🛌', detail: '把被子往上拉了拉，整个人缩成一团', dur: [3, 7], calm: 0.15, eff: { cortisol: -0.02 } },
  lamp:    { name: '开小夜灯', icon: '💡', detail: '摸黑拧开床头的小夜灯，屋里没那么黑了', dur: [4, 8], calm: 0.20, eff: { cortisol: -0.03 } },
  water:   { name: '喝口水', icon: '🥛', detail: '摸黑下床倒了口温水喝，嗓子没那么干了', dur: [3, 6], calm: 0.08, eff: { hydration: 0.10 } },
  toilet:  { name: '去卫生间', icon: '🚽', detail: '轻手轻脚去趟卫生间，回来重新躺下', dur: [4, 8], calm: 0.02, eff: {} },
  stare:   { name: '发呆',   icon: '👀', detail: '盯着天花板发呆，脑子里乱七八糟的念头停不下来', dur: [4, 9], calm: -0.05, eff: { stress: 0.02 } },
  phone:   { name: '摸过手机', icon: '📱', detail: '还是摸过手机看了一眼，屏幕的光刺得眼睛发酸，拇指不自觉往下滑', dur: [6, 14], calm: -0.20, phone: true, eff: { dopamine: 0.05, adrenaline: 0.03 } },
};

// ── 状态 ─────────────────────────────────────────────────────────────────────
function createSleepState() {
  return {
    inNight: false,
    nightKey: null,
    mode: 'awake',            // 'asleep' | 'awake'（只在 inNight 时有意义）
    phase: null,              // falling | deep | light | rem | awake
    asleepTotalMin: 0,        // 今晚累计真正睡着的分钟
    awakeTotalMin: 0,         // 今晚累计夜醒分钟
    insomniaMin: 0,           // 其中「正式失眠」的分钟
    dreams: 0, nightmares: 0, awakenings: 0, insomniaCount: 0, resumedCount: 0,
    // 今夜随机计划（入睡时掷一次，保证同一夜可复现）
    willNightmare: false, nightmareCycle: 0, nightmareDone: false, nightmareSeverity: 0.5,
    willBriefWake: false, briefAtMin: 0, briefDone: false,
    dreamCycles: {},
    wake: null,               // 当前这次夜醒 { at, clock, cause, severity, sleepyAtMin, actions, ... }
    nightMsg: 'none',         // none | deliberating | ready | sent | held
    pendingSend: null,        // 纠结完决定要发 → 交给 decideProactive 发 night_wake
    bedClock: null,
    bedStress: 0, bedDejection: 0, bedCortisol: 0, bedLoneliness: 0, bedStorm: false,
    targetSleepMin: 450,
    tickSeq: 0,
    morningWakeHandled: false,
    lastNight: null,          // 昨夜小结（跨夜保留）
  };
}

/** 这一夜的确定性随机：同一个 nightKey + 同一个 tag 永远同一个数 */
function rnd(s, tag) {
  return calendar.mulberry32(calendar.hashStr(`${s.nightKey}|sleep|${tag}`))();
}
function pickFrom(arr, s, tag) {
  return arr[Math.floor(rnd(s, tag) * arr.length) % arr.length];
}

// ── 入睡 / 收尾 ───────────────────────────────────────────────────────────────
function beginNight(state, ctx) {
  const s = state.sleep;
  const b = state.body, e = state.emotion, S = b.secretions, N = b.inner;
  const stress = clamp(N.stress), dej = clamp(e.dejection), cor = clamp(S.cortisol), lon = clamp(e.loneliness);
  const storm = !!(ctx.env && ctx.env.weather && ctx.env.weather.id === 'storm');

  s.inNight = true;
  s.nightKey = ctx.env.date.dateKey;
  s.mode = 'asleep';
  s.phase = 'falling';
  s.asleepTotalMin = 0; s.awakeTotalMin = 0; s.insomniaMin = 0;
  s.dreams = 0; s.nightmares = 0; s.awakenings = 0; s.insomniaCount = 0; s.resumedCount = 0;
  s.dreamCycles = {};
  s.wake = null;
  s.nightMsg = 'none'; s.pendingSend = null;
  s.tickSeq = 0;
  s.morningWakeHandled = false;
  s.bedClock = clockStr(ctx.clockMin);
  s.bedStress = r3(stress); s.bedDejection = r3(dej); s.bedCortisol = r3(cor); s.bedLoneliness = r3(lon); s.bedStorm = storm;

  const season = (ctx.env && ctx.env.season) || calendar.SEASONS.spring;
  s.targetSleepMin = Math.round(1440 - (1410 + (season.sleepShift || 0)) + (360 + (season.wakeShift || 0)));

  // 噩梦概率：基线 0.06 + 睡前压力×0.20 + 委屈×0.20 + 皮质醇高出部分×0.18 + 雷雨 +0.10
  // 正常人（睡前委屈≈0、压力≈0.2）约 10%/夜；被冷落很久/白天被骂（委屈 0.8）能到 ~30%/夜
  const pNightmare = clamp(0.06 + stress * 0.20 + dej * 0.20 + Math.max(0, cor - 0.25) * 0.18 + (storm ? 0.10 : 0), 0.03, 0.55);
  s.willNightmare = rnd(s, 'nm?') < pNightmare;
  s.nightmareDone = false;
  s.nightmareCycle = 1 + Math.floor(rnd(s, 'nmCycle') * 2);        // 第 2 或第 3 个睡眠周期（睡着后约 2.8–4.5 小时 → 凌晨 1:40–3:20 左右）
  s.nightmareSeverity = r3(clamp(0.45 + 0.30 * stress + 0.35 * dej + (storm ? 0.10 : 0) + rnd(s, 'nmSev') * 0.12, 0.35, 0.95));
  s.willBriefWake = rnd(s, 'brief?') < 0.20;
  s.briefAtMin = 150 + Math.round(rnd(s, 'briefAt') * 120);        // 睡着后 2.5–4.5 小时
  s.briefDone = false;
  s._plan = { pNightmare: r3(pNightmare) };
}

/** enterActivity('sleeping') 时由 daemon 调用：第一次 = 开始今夜；夜醒后又睡着 = 续睡 */
function onEnterSleeping(state, ctx) {
  const s = state.sleep;
  if (!s) return;
  if (!s.inNight) { beginNight(state, ctx); return; }
  if (s.mode !== 'asleep' || s.wake) {
    s.mode = 'asleep';
    s.phase = 'falling';
    s.wake = null;
  }
}

/** 早上离开夜间流程时由 daemon 调用：算昨夜小结、写睡眠债、发 sleep_report */
function endNight(state, ctx) {
  const s = state.sleep;
  if (!s || !s.inNight) return null;
  const N = state.body.inner, S = state.body.secretions;
  const asleep = Math.round(s.asleepTotalMin || 0);
  const awake = Math.round(s.awakeTotalMin || 0);
  const insomniaMin = Math.round(s.insomniaMin || 0);
  const target = Math.round(s.targetSleepMin || 450);
  const quality = r3(clamp(1 - 0.10 * (awake / 30) - 0.10 * (s.nightmares || 0) - 0.05 * Math.max(0, (s.awakenings || 0) - 1), 0.25, 1));
  const debtMin = Math.max(0, target - asleep);

  s.lastNight = {
    nightKey: s.nightKey,
    bedClock: s.bedClock, wakeClock: ctx ? clockStr(ctx.clockMin) : null,
    asleepMin: asleep, awakeMin: awake, insomniaMin,
    awakenings: s.awakenings || 0, nightmares: s.nightmares || 0, dreams: s.dreams || 0,
    quality, debtMin,
    nightMsg: s.nightMsg || 'none',
    bed: { stress: s.bedStress, dejection: s.bedDejection, cortisol: s.bedCortisol, storm: s.bedStorm },
  };
  // 白天残留：欠的睡眠 → inner.sleepDebt（0..1）
  N.sleepDebt = clamp(debtMin / 150 + (1 - quality) * 0.30, 0, 1);
  if (quality < 0.75) {
    N.stress = clamp(N.stress + 0.05 * (1 - quality));
    S.cortisol = clamp(S.cortisol + 0.05 * (1 - quality), 0, 1.3);
  }
  s.inNight = false;
  s.mode = 'awake';
  s.phase = null;
  s.wake = null;
  s.pendingSend = null;

  const h = Math.floor(asleep / 60), m = asleep % 60;
  const tail = s.lastNight.nightMsg === 'sent' ? '｜半夜还是没忍住给他发了消息'
    : s.lastNight.nightMsg === 'held' ? '｜半夜纠结过要不要发消息，最后忍住了'
    : s.lastNight.nightMsg === 'deliberating' ? '｜半夜动过要不要发消息的念头'
    : '';
  const detail = `📊 昨夜睡眠小结：睡着 ${h}h${m}m，夜醒 ${s.lastNight.awakenings} 次共 ${awake} 分钟（噩梦 ${s.lastNight.nightmares} 次、做梦 ${s.lastNight.dreams} 次、失眠 ${insomniaMin} 分钟），质量 ${quality} → ${debtMin > 15 ? `欠睡 ${debtMin} 分钟，今天会更容易犯困、午睡概率变高` : '睡得还行，今天精力正常'}${tail}`;
  if (ctx && ctx.emit) ctx.emit({ type: 'disturbance', kind: 'sleep_report', lastNight: s.lastNight, detail });
  return s.lastNight;
}

// ── 惊醒 / 夜醒 ───────────────────────────────────────────────────────────────
function wakeUp(state, ctx, cause, severity, extra = {}) {
  const s = state.sleep, b = state.body;
  if (b.sleeping) core.applyStimulus(b, 'wake');
  s.mode = 'awake';
  s.phase = 'awake';
  s.awakenings += 1;

  const now = ctx.now;
  // 犯困点：噩梦惊醒后约 22–36 分钟（≈半小时后很困）才重新犯困；微醒 4–12 分钟就困了
  const delay = cause === 'nightmare'
    ? 22 + Math.round(rnd(s, 'sleepyDelay' + s.awakenings) * 14)
    : 4 + Math.round(rnd(s, 'sleepyDelay' + s.awakenings) * 8);

  s.wake = {
    at: now, clock: clockStr(ctx.clockMin), cause, severity: severity || 0,
    scene: extra.scene || null,
    sleepyAtMin: now + delay,
    nextActionAt: now + 2 + Math.round(rnd(s, 'actDelay' + s.awakenings) * 4),
    actions: 0, lastAction: null, lastActionUntil: 0, calm: 0, lastPick: null,
    insomnia: false, deliberated: false, deliberation: null,
    replied: false, repliedAt: null,
  };

  let detail = extra.detail || '';
  if (cause === 'nightmare') {
    const d = emo.appraiseNightmare(state.emotion, b, severity);
    detail = `${detail}｜${d}`;
  }

  // 切到「半夜醒着」：算醒着（canReply=true），但还是夜里
  if (ctx.enterActivity) {
    ctx.enterActivity('night_awake', { from: ctx.clockMin, to: ctx.wakeMin }, {
      by: 'disturbance',
      why: cause === 'nightmare' ? '做噩梦惊醒' : '半夜醒了',
    });
  }
  ctx.emit({
    type: 'disturbance',
    kind: cause === 'nightmare' ? 'nightmare' : 'wake',
    cause, severity: severity || 0, phase: 'awake', scene: extra.scene || null,
    detail,
  });
}

function applyActionEffects(state, act) {
  const b = state.body, S = b.secretions, N = b.inner, O = b.organs;
  for (const [k, v] of Object.entries(act.eff || {})) {
    if (k === 'hydration') O.blood.hydration = clamp(O.blood.hydration + v, 0, 1);
    else if (k in S) S[k] = Math.max(0, Math.min(1.3, S[k] + v));
    else if (k in N) N[k] = clamp(N[k] + v, 0, 1);
  }
}

function doRestless(state, s, ctx) {
  const w = s.wake;
  const now = ctx.now;
  const beforeSleepy = now < w.sleepyAtMin;
  const table = (w.cause === 'nightmare'
    ? [['breathe', 0.28], ['blanket', 0.16], ['lamp', 0.14], ['phone', beforeSleepy && w.actions < 2 ? 0.24 : 0.10], ['water', 0.10], ['stare', 0.10]]
    : [['breathe', 0.22], ['water', 0.18], ['phone', beforeSleepy ? 0.24 : 0.16], ['toilet', 0.14], ['blanket', 0.12], ['stare', 0.10]])
    .filter(([k]) => k !== w.lastPick || w.actions === 0)   // 别连续做同一个动作（发呆/深呼吸也不会连着来两次）
    .filter(([k], i, arr) => !(arr.length > 1 && k === w.lastPick));
  const total = table.reduce((a, [, x]) => a + x, 0);
  let r = rnd(s, `act:${s.awakenings}:${w.actions}`) * total;
  let key = table[table.length - 1][0];
  for (const [k, x] of table) { r -= x; if (r <= 0) { key = k; break; } }
  w.lastPick = key;
  const act = REST_ACTIONS[key];
  w.actions += 1;
  const dur = Math.round(act.dur[0] + rnd(s, `adur:${s.awakenings}:${w.actions}`) * (act.dur[1] - act.dur[0]));
  w.nextActionAt = now + dur + 3 + Math.round(rnd(s, `agap:${s.awakenings}:${w.actions}`) * 3);
  if (act.phone) {
    w.lastAction = 'phone';
    w.lastActionUntil = now + dur;
    w.sleepyAtMin = Math.max(w.sleepyAtMin, now + dur + 6);   // 看手机把困意往后推
  }
  w.calm = clamp((w.calm || 0) + (act.calm || 0), 0, 1.5);
  applyActionEffects(state, act);
  ctx.emit({
    type: 'disturbance', kind: 'restless', phase: 'awake', action: key, actionName: act.name, severity: w.severity,
    detail: `${act.icon || '🌀'} ${act.detail}${act.phone ? '（屏幕的光让眼睛更酸，困意被往后推了一点）' : ''}`,
  });
}

// ── 心理斗争：要不要发消息 ─────────────────────────────────────────────────────
function tryStartDeliberation(state, s, ctx, nightReach) {
  const w = s.wake, e = state.emotion, S = state.body.secretions;
  const now = ctx.now;

  let cause = null, drive = 0;
  if (w.cause === 'nightmare' && (w.severity || 0) >= 0.35) { cause = 'nightmare'; drive = clamp(0.45 + 0.5 * (w.severity || 0.5)); }
  else if (e.loneliness >= 0.50) { cause = 'longing'; drive = clamp((e.loneliness - 0.40) / 0.45, 0.2, 1); }
  else if (e.dejection >= 0.45 || e.valence <= 0.30) { cause = 'special'; drive = 0.50; }
  else if (S.oxytocin >= 0.72 || e.valence >= 0.80) { cause = 'special'; drive = 0.35; }
  if (!cause) return;                          // 没念头：等下一个 tick 再看（醒来一开始没念头、翻着翻着才想起来也正常）

  w.deliberated = true;
  const A = clamp(ctx.dials ? ctx.dials.expressiveness : 0.5);
  const pConsider = clamp(nightReach * drive * (0.6 + 0.6 * A), 0, 0.92);
  if (rnd(s, 'consider:' + s.awakenings) >= pConsider) return;

  w.deliberation = {
    startedAt: now, resolveAt: now + 8 + Math.round(rnd(s, 'delib:' + s.awakenings) * 14),
    cause, drive, severity: w.severity || 0, done: false,
  };
  s.nightMsg = 'deliberating';
  const why = cause === 'nightmare' ? '刚被噩梦吓醒，心里发慌' : cause === 'longing' ? '太想他了，翻来覆去睡不着' : '半夜里心里空落落的，说不清的情绪';
  ctx.emit({
    type: 'disturbance', kind: 'deliberation', phase: 'awake', cause,
    detail: `💭 拿起手机又放下：${why}，特别想给用户发条消息——可现在是 ${clockStr(ctx.clockMin)}，他肯定睡着了吧，会不会吵到他？……犹豫着要不要发`,
  });
}

function resolveDeliberation(state, s, ctx, nightReach) {
  const w = s.wake, d = w.deliberation, now = ctx.now;
  d.done = true;
  const elapsed = Math.max(1, Math.round(now - d.startedAt));
  const A = clamp(ctx.dials ? ctx.dials.expressiveness : 0.5);
  const hm = ctx.clockMin / 60;
  // 怕打扰：凌晨 2–4:30 最不敢；临睡前、快天亮稍微好一点
  const timeFear = (hm >= 2 && hm < 4.5) ? 0.62 : (hm >= 4.5 ? 0.82 : 0.72);
  let pSend = nightReach * (0.50 + 0.50 * d.drive) * (0.55 + 0.45 * A) * timeFear;
  if (state.unanswered >= 1) pSend *= 0.35;     // 最近被冷落过，更不敢打扰
  pSend = clamp(pSend, 0, 0.92);
  const send = rnd(s, 'send:' + s.awakenings) < pSend && !w.replied && s.nightMsg !== 'sent' && s.nightMsg !== 'held';

  if (send) {
    s.pendingSend = {
      cause: d.cause, severity: w.severity || 0, drive: r3(d.drive),
      deliberationMin: elapsed, awakeMin: Math.round(w.awakeMin || (now - w.at)),
      clock: clockStr(ctx.clockMin), scene: w.scene || null,
    };
    s.nightMsg = 'ready';
  } else {
    s.nightMsg = 'held';
    const what = d.cause === 'nightmare' ? '被噩梦吓醒，真的有点想找他' : d.cause === 'longing' ? '真的太想他了' : '心里乱糟糟的';
    ctx.emit({
      type: 'disturbance', kind: 'held_back', phase: 'awake', cause: d.cause, deliberationMin: elapsed,
      detail: `🤐 犹豫了 ${elapsed} 分钟，还是没发：${what}，可 ${clockStr(ctx.clockMin)} 他肯定睡熟了，别吵到他——叹了口气，把手机扣在枕头边`,
    });
  }
}

// ── 又睡着了 ───────────────────────────────────────────────────────────────────
function backToSleep(state, s, ctx) {
  const w = s.wake;
  const awakeMin = Math.max(1, Math.round(ctx.now - w.at));
  const cause = w.cause;
  s.mode = 'asleep';
  s.phase = 'falling';
  s.wake = null;
  s.pendingSend = null;
  s.resumedCount = (s.resumedCount || 0) + 1;
  if (ctx.enterActivity) {
    ctx.enterActivity('sleeping', { from: ctx.clockMin, to: ctx.wakeMin }, { by: 'disturbance', why: '又睡着了' });
  }
  const detail = cause === 'nightmare'
    ? `兜兜转转 ${awakeMin} 分钟，眼皮实在撑不住了，总算又睡着了（${clockStr(ctx.clockMin)}）`
    : `醒了 ${awakeMin} 分钟，困意又漫上来，迷迷糊糊睡回去了（${clockStr(ctx.clockMin)}）`;
  ctx.emit({ type: 'disturbance', kind: 'back_to_sleep', phase: 'falling', awakeMin, detail });
}

// ── 醒着的 tick ────────────────────────────────────────────────────────────────
function tickAwake(state, s, ctx) {
  const w = s.wake;
  if (!w) { s.mode = 'asleep'; return; }
  const now = ctx.now;
  const dt = ctx.dtMin;
  s.awakeTotalMin += dt;
  w.awakeMin = now - w.at;
  const e = state.emotion, S = state.body.secretions;

  // 1) 烦躁的小动作：到点换一个（噩梦最多 3 个、微醒最多 2 个）
  const maxAct = w.cause === 'nightmare' ? 3 : 2;
  if (now >= w.nextActionAt && w.actions < maxAct && w.awakeMin < 120) doRestless(state, s, ctx);

  // 2) 拖成失眠：醒来超过 40 分钟还没睡着
  if (!w.insomnia && w.awakeMin >= 40) {
    w.insomnia = true;
    s.insomniaCount = (s.insomniaCount || 0) + 1;
    e.irritation = clamp((e.irritation || 0) + 0.08);
    state.body.inner.stress = clamp(state.body.inner.stress + 0.05);
    ctx.emit({
      type: 'disturbance', kind: 'insomnia', phase: 'awake', awakeMin: Math.round(w.awakeMin),
      detail: `😵 翻来覆去 ${Math.round(w.awakeMin)} 分钟了还是睡不着（失眠）：越急越清醒，脑子里乱糟糟的，有点烦`,
    });
  }
  if (w.insomnia) s.insomniaMin += dt;

  // 3) 心理斗争：要不要给用户发消息（nightReach=0 的人设根本不会纠结：高冷、内向）
  const nightReach = Number(ctx.nightReach) || 0;
  if (nightReach > 0 && !w.replied) {
    if (!w.deliberated && s.nightMsg !== 'sent' && s.nightMsg !== 'held' && w.awakeMin >= 4 && ctx.clockMin < ctx.wakeMin - 20) {
      tryStartDeliberation(state, s, ctx, nightReach);
    }
    if (w.deliberation && !w.deliberation.done && now >= w.deliberation.resolveAt) {
      resolveDeliberation(state, s, ctx, nightReach);
    }
  }

  // 4) 重新入睡：到「犯困点」之后才越来越困
  if (now >= w.sleepyAtMin) {
    const over = now - w.sleepyAtMin;
    let pMin = 0.032 * (1 + Math.min(1.6, over / 15));
    if (w.cause === 'nightmare') pMin *= 1 - 0.35 * clamp(((w.severity || 0) - 0.5) / 0.45, 0, 1);
    if (w.insomnia) pMin *= 1.25;
    if (w.replied) pMin *= 1.7;
    if (w.lastAction === 'phone' && now < w.lastActionUntil) pMin *= 0.35;
    if (e.arousal > 0.65) pMin *= 0.55;
    if (S.cortisol > 0.55) pMin *= 0.6;
    pMin *= 1 + 0.45 * Math.min(1, w.calm || 0);
    const p = 1 - Math.pow(1 - clamp(pMin, 0, 0.5), dt);
    s.tickSeq = (s.tickSeq || 0) + 1;
    if (rnd(s, 'onset:' + s.tickSeq) < p) backToSleep(state, s, ctx);
  }
}

// ── 睡着时的 tick（阶段 / 梦 / 噩梦 / 微醒）────────────────────────────────────
function tickSleeping(state, s, ctx) {
  s.asleepTotalMin += ctx.dtMin;
  const el = s.asleepTotalMin;
  const cyc = Math.floor(el / 90), pos = el % 90;
  let phase = 'deep';
  if (el < 20) phase = 'falling';
  else if (pos >= 70) phase = 'rem';
  else if (pos >= 45) phase = 'light';
  s.phase = phase;

  // 噩梦：预定的那一轮 REM 中段（睡着后约 2.8–4.5 小时）→ 惊醒
  if (s.willNightmare && !s.nightmareDone && phase === 'rem' && cyc === s.nightmareCycle && pos >= 78) {
    s.nightmareDone = true;
    s.dreamCycles[cyc] = true;
    s.nightmares += 1;
    const scene = pickFrom(NIGHTMARES, s, 'nmscene');
    wakeUp(state, ctx, 'nightmare', s.nightmareSeverity, {
      scene,
      detail: `😱 做噩梦了：「${scene}」—— 猛地惊醒，心咚咚直跳，背后一层冷汗`,
    });
    return true;
  }

  // 普通做梦：每个 REM 周期只掷一次（60%），一夜最多 3 次，不醒
  if (phase === 'rem' && !s.dreamCycles[cyc]) {
    s.dreamCycles[cyc] = true;
    if (s.dreams < 3 && cyc !== s.nightmareCycle && rnd(s, 'dream?' + cyc) < 0.60) {
      s.dreams += 1;
      const scene = pickFrom(DREAMS, s, 'dreamsc' + cyc);
      ctx.emit({ type: 'disturbance', kind: 'dream', phase: 'rem', cycle: cyc + 1, scene, detail: `🌙 做梦（第 ${cyc + 1} 个睡眠周期）：${scene}` });
    }
  }

  // 自发微醒：一夜一次，睡着后 2.5–4.5 小时
  if (s.willBriefWake && !s.briefDone && el >= s.briefAtMin) {
    s.briefDone = true;
    wakeUp(state, ctx, 'brief', 0.15, {
      detail: '🛏 睡到一半迷迷糊糊醒了一下：翻了个身，意识有点清醒，但还困得睁不开眼',
    });
    return true;
  }
  return false;
}

/**
 * 每个 tick 由 daemon 的 tickWorld 调用（只在 inNight 时）。
 * 返回 true = 现在处于夜醒（night_awake），daemon 不要再跑日程/锚点，保持当前夜醒状态。
 */
function tick(state, ctx) {
  const s = state.sleep;
  if (!s || !s.inNight) return false;
  if (!ctx.inSleepAnchor) return false;         // 到早上了：交给 enterActivity → endNight 收尾
  if (s.mode === 'awake') {
    tickAwake(state, s, ctx);
    return s.mode === 'awake';                  // 睡回去了就返回 false，让 tickWorld 继续跑 sleeping 锚点
  }
  tickSleeping(state, s, ctx);
  return s.mode === 'awake';
}

// ── 给 daemon 的小接口 ─────────────────────────────────────────────────────────
/** 纠结完了、决定要发 → decideProactive 取走（返回 { reason:'night_wake', night }） */
function takeNightSend(state) {
  const s = state.sleep;
  if (!s || s.mode !== 'awake' || !s.pendingSend) return null;
  return { reason: 'night_wake', night: s.pendingSend };
}
/** emitProactive 发出去之后调用 */
function markNightSent(state) {
  const s = state.sleep;
  if (!s) return;
  s.nightMsg = 'sent';
  s.pendingSend = null;
  if (s.wake) s.wake.deliberation = null;
}
/** 每日上限挡住了 / 不发了：算忍住了 */
function nightSendBlocked(state) {
  const s = state.sleep;
  if (!s) return;
  s.nightMsg = 'held';
  s.pendingSend = null;
}

/** 夜醒期间用户来消息（或看到之前被卡住的消息）：被安抚，不再纠结发不发；更快重新犯困 */
function noteUserReplied(state) {
  const s = state.sleep;
  if (!s || !s.inNight || s.mode !== 'awake' || !s.wake) return;
  const w = s.wake;
  w.replied = true;
  w.repliedAt = state.mindMinutes;
  if (s.nightMsg === 'deliberating' || s.pendingSend) { s.nightMsg = 'held'; s.pendingSend = null; w.deliberation = null; }
  w.sleepyAtMin = Math.min(w.sleepyAtMin, state.mindMinutes + 8);
  w.calm = clamp((w.calm || 0) + 0.6, 0, 1.5);
}

/** 给 /status 和 snapshot 的摘要 */
function view(state) {
  const s = state.sleep;
  if (!s) return null;
  const now = state.mindMinutes;
  const w = s.inNight ? s.wake : null;
  return {
    inNight: !!s.inNight,
    nightKey: s.nightKey,
    mode: s.inNight ? s.mode : 'awake',
    phase: s.inNight ? s.phase : null,
    asleepMin: Math.round(s.asleepTotalMin || 0),
    awakeMin: Math.round(s.awakeTotalMin || 0),
    awakenings: s.awakenings || 0,
    dreams: s.dreams || 0,
    nightmares: s.nightmares || 0,
    nightMsg: s.inNight ? (s.nightMsg || 'none') : ((s.lastNight && s.lastNight.nightMsg) || 'none'),
    sleepy: !!(w && w.sleepyAtMin != null && now >= w.sleepyAtMin),
    wake: w ? {
      at: w.clock, cause: w.cause, severity: w.severity,
      awakeMin: Math.round(now - w.at),
      sleepyInMin: Math.max(0, Math.round(w.sleepyAtMin - now)),
      insomnia: !!w.insomnia,
      deliberating: !!(w.deliberation && !w.deliberation.done),
      replied: !!w.replied,
    } : null,
    lastNight: s.lastNight || null,
    debt: state.body && state.body.inner ? r3(state.body.inner.sleepDebt || 0) : 0,
  };
}

module.exports = {
  createSleepState, onEnterSleeping, endNight, tick,
  takeNightSend, markNightSent, nightSendBlocked, noteUserReplied, view,
  DREAMS, NIGHTMARES, REST_ACTIONS,
};