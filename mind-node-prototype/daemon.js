'use strict';

/**
 * daemon.js —— 主动消息引擎（常驻小系统）
 *
 * 它模拟一个「人」：
 *   生理层（physio-core）：器官 + 12 种分泌物 → 饿 / 渴 / 困 / 压力 / 激素
 *   情感层（emotion）    ：孤独 / 安全感 / 委屈 / 期待 / 小脾气 / 愉悦
 *   说话决策（本文件）  ：在“不能频繁”和“不能不发”之间找平衡，输出一条条事件
 *
 * 每条事件的 type：
 *   'proactive' —— 主动说话的「动机」（核心产物）：{ reason, motive, urgency, state }
 *                  —— 只给「现在想说话（多强）+ 为什么 + 自身状态」，台词由调用方自己生成
 *   'reaction'  —— 用户来消息后的即时情绪反应；带 canReply / replyBlock：
 *                  canReply=false 表示当前活动不能回消息（睡觉/上课/自习/开黑/锻炼/午休/写作业），调用方不要回复
 *   'activity'  —— 小世界事件：进入某个地点/活动（由 planner.js 的自主决定驱动，带 by / why）
 *   'directive' —— 紧急指令：外部（以后是大模型）让系统「立刻去做某件事」，被排定 / 悬挂 / 执行 / 作废
 *   'overlay'   —— 副事件（事件叠加）：一边做正事一边干点别的（吃饭刷手机 / 上课看小说…），时长 ≤ 主事件，收益和主事件同时拿
 *   'weather'   —— 日历/天气事件：新的一天换了日期、季节、天气（由 calendar.js 驱动；会带 date / season / weather）
 *   'emotion'   —— 纯情绪节点：被忽略 / 睡醒 / 看到之前不能回的消息
 *   'selfcare'  —— 生理自理：自己吃饭 / 喝水 / 泡温泉
 *
 * 用法：
 *   node mind/daemon.js                     # 真实时间（1 现实秒 = 1 秒）
 *   node mind/daemon.js --scale=120         # 倍速：1 现实秒 = 2 分钟（调试用）
 *   node mind/daemon.js --port=5789         # HTTP 控制端口
 *   node mind/daemon.js --reset             # 清空存档重来
 *   node mind/daemon.js --clock=10:00       # 全新开始时把时钟定到 10:00（调试用）
 *   node mind/daemon.js --date=2026-07-15   # 全新开始时指定日期（决定星期/季节/天气）
 *   node mind/daemon.js --weekday=6         # 全新开始时把当天定为周六（0=周日…6=周六，调试用；与 --date 二选一）
 *   node mind/daemon.js --weather=snow      # 全新开始时强制天气（snow/rain/storm/sunny/cloudy/overcast/fog）
 *   node mind/daemon.js --scale=300 --ff=11520   # 快进：不开 HTTP、不等待，直接把 11520 分钟（8 天）跑完再退出（回归/生活规律检查用）
 *   node mind/lifecheck.js                  # 读 out/events.jsonl，检查这些天睡得够不够、有没有按时吃饭、有没有深夜活动
 *   node mind/daemon.js --json              # stdout 输出纯 JSON 行（NDJSON）
 *
 * HTTP（默认 127.0.0.1:5789）：
 *   POST /user   {"text":"..."}   用户说了一句话 → 返回 { canReply, replyBlock }；canReply=false 时不要回复
 *               可选 {"semantics": {...}}：调用方/大模型对这句话的语义判定（夸/骂/敷衍…，结构体见 semantics.js），随消息一起生效
 *   POST /semantics  {...}        后补一条语义判定（大模型判完再送；消息正被卡着/在睡就先挂着，看到时生效）
 *   GET  /semantics               语义结构体说明书（可用标签、默认增减、示例）
 *   POST /directive  {...}        插入/悬挂一条「立刻去做某事」的指令（结构体见 directives.js）→ 返回处置结果
 *   GET  /directives              当前悬挂中/最近的指令
 *   POST /recall     {"query":{...}}  记忆查询：把用户的问题翻成结构体（见 recall.js）→ 返回事实卡（找回人物连贯性）
 *   GET  /recall                  记忆查询说明书（ask / day / activity / event 枚举与示例）
 *   GET  /journal?date=YYYY-MM-DD 看原始日日志（timeline / overlays / events / meta）
 *   GET  /status                  当前状态快照（含 canReply / replyBlock / 悬挂指令）
 *   GET  /events?limit=20         最近的事件
 *   GET  /stream                  SSE 实时事件流
 *   POST /reset                   重置
 */

const fs = require('fs');
const path = require('path');
const http = require('http');
const readline = require('readline');

const core = require('./physio-core');
const emo = require('./emotion');
const motive = require('./motive');
const world = require('./world');
const calendar = require('./calendar');
const planner = require('./planner');
const directives = require('./directives');
const overlays = require('./overlays');
const persona = require('./persona');
const profile = require('./profile');
const semantics = require('./semantics');
const sleep = require('./sleep');
const illness = require('./illness');
const brief = require('./brief');
const journal = require('./journal');
const recall = require('./recall');

// ── 命令行参数 ───────────────────────────────────────────────────────────────
const argv = process.argv.slice(2);
function argVal(name, def) {
  const eq = argv.find((a) => a.startsWith(`--${name}=`));
  if (eq) return eq.slice(name.length + 3);
  const i = argv.indexOf(`--${name}`);
  if (i >= 0 && argv[i + 1] !== undefined && !argv[i + 1].startsWith('--')) return argv[i + 1];
  return def;
}
const SCALE = Math.max(0.01, Number(argVal('scale', 1)) || 1);   // 时间倍速
const PORT = Number(argVal('port', 5789)) || 5789;
const RESET = argv.includes('--reset');
const START_CLOCK = argVal('clock', '');      // 仅全新开始时生效，如 --clock=10:00（演示/调试用）
const START_DATE = argVal('date', '');        // 仅全新开始时生效，如 --date=2026-07-15（决定星期/季节/天气）
const START_WEEKDAY = argVal('weekday', '');  // 仅全新开始时生效，0=周日…6=周六（没有 --date 时用，把起始日期挪到最近的该星期）
const WEATHER_OVERRIDE = argVal('weather', ''); // 仅全新开始时生效，强制天气：sunny/cloudy/overcast/rain/storm/snow/fog
const CLI_WEATHER_SEED = argVal('weatherseed', argVal('seed', '')) || ''; // 天气种子：同 seed 固定，换 seed 换一套天气
const JSON_OUT = argv.includes('--json');
const FF_MIN = Math.max(0, Number(argVal('ff', 0)) || 0);   // 快进指定心智分钟数（不等待、跑完就退出；回归/生活规律检查用）
const TICK_MS = Math.max(5, Number(argVal('tickms', 1000)) || 1000);   // 真实毫秒/tick，默认 1000；只用于压测/仿真时调快（配合 --scale）
const DT_MIN = (TICK_MS / 60000) * SCALE;     // 每个 tick 推进的心智分钟

const OUT_DIR = path.join(__dirname, 'out');
const STATE_FILE = path.join(OUT_DIR, 'mind-state.json');
const EVENTS_FILE = path.join(OUT_DIR, 'events.jsonl');
const JOURNAL_DIR = path.join(OUT_DIR, 'journal');
const CONFIG_FILE = path.join(__dirname, 'config.json');

// ── 配置（可在 mind/config.json 里覆盖）──────────────────────────────────────
// 作息（几点睡、几点上课、几点回家）不在这里，在 world.js 的 SCHEDULE 里
// 人设（内向/外向…）在 persona.js：三个旋钮推导出下面与人设相关的主动消息参数；
// config.json 里手写的同名键优先级更高（可单项微调）。
const FILE_CFG = readJson(CONFIG_FILE) || {};
const PROFILE = profile.resolve(argVal('profile', FILE_CFG.profile || ''));   // 角色档案（身份层：DeepSeek 男 / 豆包 女；自带默认人设）
const PERSONA = persona.resolve(FILE_CFG.persona != null ? FILE_CFG.persona : { preset: PROFILE.persona }, argVal('persona', ''));   // 优先级：--persona > config.persona > 档案默认人设
const cfg = Object.assign(
  {
    chatWindowMin: 12,           // 持续聊天窗口：两条用户消息间隔 ≤ 这么久算同一场聊天（开心加成递减）
    dailyCapIgnored: 1,          // 退缩后的每日上限（被连续无视 retreatAfterUnanswered 次后生效）
    boredCooldownMin: 90,        // 因无聊主动开口的冷却（与表达欲无关，固定值）
    followupAfterMin: 240,       // 被忽略后多久允许温和追问（每轮未回只一次）——人设推导会覆盖
    // 熟悉度（单一全局关系状态，不区分用户）——原型参数
    familiarityInitial: 0.2,
    familiarityGainFirstDay: 0.010,
    familiarityGainMessage: 0.002,
    familiarityGainReply: 0.006,
    familiarityDailyGainCap: 0.020,
    familiarityDecayAfterDays: 14,
    familiarityDecayPerDay: 0.001,
    familiarityMin: 0.05,
    followupMinFamiliarity: 0.35,
    familiarityEffect: true,     // 原型对照开关：false 时 familiarity 只记录不参与决策
    weatherSeed: 'default',      // 天气种子：同一个 seed 固定一条天气序列
    // 社交电量 / 满足感（原型：替代每日配额拦截）
    socialEnergyInitial: 1.0,
    socialEnergyCost: 0.30,      // 单次对外发送消耗；电量低于此值时触发条件不成立
    wakeEnergyBase: 0.45,        // 早晨按昨夜睡眠质量给当天社交电量：base + scale*quality
    wakeEnergyQualityScale: 0.50,
    satiationGain: 0.35,
    satiationTauMin: 120,
    satiationLonelinessBoost: 0.20,
    satiationBoredomBoost: 0.15,
    satiationRateDamp: 0.50,
  },
  PERSONA.derived,               // 由人设推导：
  //   minGapMin / minGapAfterUserMin / dailyCap / ignoreAfterMin / retreatAfterUnanswered /
  //   followupAfterMin / lonelinessTrigger / longingRatePerMin /
  //   shareChancePerMin / shareCooldownMin / boredThreshold / boredRatePerMin / gapBackoff
  // （没有「每天至少一条」的保底：一整天一条不发是正常的）
  FILE_CFG,                      // config.json 里手写的键覆盖（含 persona 字段，下面删掉）
);
delete cfg.persona;
delete cfg.profile;
// 原型调试用：命令行覆盖熟悉度初始值与每日上限
const CLI_FAMILIARITY = argVal('familiarity', '');
if (CLI_FAMILIARITY !== '') cfg.familiarityInitial = Number(CLI_FAMILIARITY);
const CLI_DAILY_CAP = argVal('dailycap', '');
if (CLI_DAILY_CAP !== '') cfg.dailyCap = Number(CLI_DAILY_CAP);
const CLI_FAM_EFFECT = argVal('familiarityeffect', '');
if (CLI_FAM_EFFECT !== '') cfg.familiarityEffect = CLI_FAM_EFFECT !== '0' && CLI_FAM_EFFECT !== 'false';
const WEATHER_SEED = String(CLI_WEATHER_SEED || cfg.weatherSeed || 'default');

function readJson(p) {
  try { return JSON.parse(fs.readFileSync(p, 'utf8')); } catch { return null; }
}

// ── 状态 ─────────────────────────────────────────────────────────────────────
let state = null;
let saveCounter = 0;
const sseClients = new Set();
// 原型仿真捕获（--sim 模式）
let SIM_MODE = false;
const SIM_PROACTIVE = [];

function freshState() {
  const now = new Date();
  let minuteOfDay = now.getHours() * 60 + now.getMinutes();
  if (/^\d{1,2}:\d{2}$/.test(START_CLOCK)) {
    const [hh, mm] = START_CLOCK.split(':').map(Number);
    minuteOfDay = (hh % 24) * 60 + (mm % 60);
  }
  const body = core.createBody({ clockMin: minuteOfDay });
  // 起始日期：默认今天；--date 指定；--weekday 把今天挪到最近的该星期（调试周末用）
  let cal0 = { year: now.getFullYear(), month: now.getMonth() + 1, day: now.getDate() };
  const parsedDate = calendar.parseDate(START_DATE);
  if (parsedDate) cal0 = parsedDate;
  else if (/^[0-6]$/.test(START_WEEKDAY)) {
    const target = Number(START_WEEKDAY);
    const wd = calendar.dateAt(cal0, 0).weekday;
    cal0 = calendar.shiftDate(cal0, (target - wd + 7) % 7);
  }
  return {
    version: 1,
    startedAt: new Date().toISOString(),
    mindMinutes: 0,
    cal0,                        // 起始日期 {year, month, day}：第 N 天 = cal0 + N 天，星期/季节/天气都由它算出来
    weatherOverride: calendar.WEATHERS[WEATHER_OVERRIDE] ? WEATHER_OVERRIDE : null,
    weatherSeed: WEATHER_SEED,
    weatherState: null,          // 当前生效的天气 { dateKey, id }
    body,
    emotion: emo.createEmotion(),
    sleep: sleep.createSleepState(),   // 睡眠扰动层：夜间阶段/做梦/噩梦惊醒/夜醒失眠/纠结要不要发消息/昨夜小结
    illness: illness.createIllnessState(),   // 疾病层：感冒（免疫/受寒暴露/每晚判定/病程/症状/发烧/吃药/被关心）
    timers: { lastUserAt: null, lastOutboundAt: null, lastProactiveAt: null },
    socialEnergy: clamp(Number(cfg.socialEnergyInitial != null ? cfg.socialEnergyInitial : 1.0), 0, 1),
    satiation: 0,
    relationship: {
      familiarity: clamp(Number(cfg.familiarityInitial != null ? cfg.familiarityInitial : 0.2), 0, 1),
      lastGainDay: null,
      userMsgsToday: 0,
      dailyGain: 0,
      lastInteractAt: null,
      lastDecayDay: null,
    },
    proactiveToday: 0,
    dayIndex: Math.floor(minuteOfDay / 1440),
    unanswered: 0,
    awaitingReply: false,
    awaitingSince: null,
    followupSent: false,
    world: null,                 // 当前所在：{ activityId, placeId, blockStart, blockEnd, dayType, by, why, ... }
    plan: null,                  // 自主日程：{ dateKey, today:{活动id:次数}, homeworkDone, freeBlock:{id,startMin,untilMin}, decisions }
    directives: [],              // 紧急悬挂指令队列：{ id, action, activityId, delayMin, dueMin, ttlMin, status, disposition, ... }
    dirSeq: 0,
    pendingBlockedReply: null,   // 在「不能回复」的活动里收到的用户消息：{ at, text, code, actName, atMin }
    pendingReplyCtx: null,       // 活动结束、看到消息之后：下一条 proactive 用 deferred_reply 动机
    lastShareAt: null,
    lastSickShareAt: null,       // 上次以「感冒了」为由分享（单独冷却 7 小时，别一整天都在念叨难受）
    lastBoredAt: null,           // 上次因为无聊主动开口
    shareDrive: 0,               // 分享欲 0..1：只有「有内容的小事件」（看小说/看动漫/看电视）会涨，刷手机不涨
    shareSrc: null,              // 最近一次给分享欲添柴的小事件 id（novel / anime / tv）
    chat: { startedAt: null, lastAt: null, count: 0 },   // 持续聊天窗口：一场聊天里用户连发了几条
    lastSemantic: null,          // 最近一次语义判定（semantics.view + 引擎算的 applied/at/deltas/scales）
    semanticApplied: 0,          // 一共生效过几次语义判定
    lastSemanticCause: null,     // 上一次的 cause（用来算「同一个原因连续第几次」）
    semanticCauseStreak: 0,      // 同一个 cause 连续了几次
    lastSemanticAtMin: null,     // 上次语义生效的心智分钟（隔超过 RULES.repeatResetMin 就不算连发了）
    pendingSemantic: null,       // 睡着时后补的语义判定，等醒来再生效
    seq: 0,
    events: [],
  };
}

// ── 熟悉度（原型：单一全局关系状态，不区分用户）──────────────────────────────
function ensureRelationship() {
  if (!state.relationship) {
    state.relationship = {
      familiarity: clamp(Number(cfg.familiarityInitial != null ? cfg.familiarityInitial : 0.2), 0, 1),
      lastGainDay: null, userMsgsToday: 0, dailyGain: 0, lastInteractAt: null, lastDecayDay: null,
    };
  }
  const r = state.relationship;
  if (r.familiarity == null) r.familiarity = clamp(Number(cfg.familiarityInitial != null ? cfg.familiarityInitial : 0.2), 0, 1);
  if (r.lastGainDay === undefined) r.lastGainDay = null;
  if (r.userMsgsToday == null) r.userMsgsToday = 0;
  if (r.dailyGain == null) r.dailyGain = 0;
  if (r.lastInteractAt === undefined) r.lastInteractAt = null;
  if (r.lastDecayDay === undefined) r.lastDecayDay = null;
  return r;
}

function familiarityOf() {
  return clamp(Number(ensureRelationship().familiarity), 0, 1);
}

function familiarityFactors() {
  const f = familiarityOf();
  if (!cfg.familiarityEffect) {
    return {
      familiarity: f, initiative: 1, gapScale: 1, shareScale: 1,
      lonelinessTrigger: cfg.lonelinessTrigger, boredThreshold: cfg.boredThreshold,
    };
  }
  return {
    familiarity: f,
    initiative: 0.15 + 0.85 * f,
    gapScale: 1.80 - 0.80 * f,
    shareScale: 0.15 + 0.85 * f,
    lonelinessTrigger: clamp(cfg.lonelinessTrigger + (1 - f) * 0.25, 0, 1),
    boredThreshold: clamp(cfg.boredThreshold + (1 - f) * 0.16, 0, 1),
  };
}

function bumpFamiliarity(opts = {}) {
  const r = ensureRelationship();
  const f = familiarityOf();
  const day = envNow().date.dateKey;
  if (r.lastGainDay !== day) {
    r.lastGainDay = day;
    r.userMsgsToday = 0;
    r.dailyGain = 0;
  }
  const isFirstToday = r.userMsgsToday === 0;
  let base = isFirstToday ? Number(cfg.familiarityGainFirstDay) : Number(cfg.familiarityGainMessage);
  if (opts.repliedToProactive) base += Number(cfg.familiarityGainReply);
  const remain = Math.max(0, Number(cfg.familiarityDailyGainCap) - Number(r.dailyGain || 0));
  const applied = Math.min(base, remain);
  if (applied > 0) {
    r.familiarity = clamp(f + applied * (1 - f), 0, 1);
    r.dailyGain = Number(r.dailyGain || 0) + applied;
  }
  r.userMsgsToday = Number(r.userMsgsToday || 0) + 1;
  r.lastInteractAt = state.mindMinutes;
  return r.familiarity;
}

function decayFamiliarityDaily() {
  const r = ensureRelationship();
  const day = envNow().date.dateKey;
  if (r.lastDecayDay === day) return;
  r.lastDecayDay = day;
  if (r.lastInteractAt == null) return;
  const days = (state.mindMinutes - r.lastInteractAt) / 1440;
  if (days >= Number(cfg.familiarityDecayAfterDays) && Number(r.familiarity) > Number(cfg.familiarityMin)) {
    r.familiarity = Math.max(Number(cfg.familiarityMin), Number(r.familiarity) - Number(cfg.familiarityDecayPerDay));
  }
}

function saveState() {
  if (SIM_MODE) return;
  try {
    const toSave = Object.assign({}, state, { events: state.events.slice(-60) });
    fs.writeFileSync(STATE_FILE, JSON.stringify(toSave));
  } catch (e) { console.error('[save fail]', e.message); }
}

function loadState() {
  if (RESET) return null;
  const s = readJson(STATE_FILE);
  if (!s || s.version !== 1 || !s.body || !s.emotion) return null;
  // 六个小时没跑过的旧存档：直接重启一个新鲜的（否则一堆超时判定会很奇怪）
  const ageH = (Date.now() - new Date(s.startedAt || 0).getTime()) / 3.6e6;
  if (ageH > 6) return null;
  if (!s.sleep) s.sleep = sleep.createSleepState();
  if (!s.illness) s.illness = illness.createIllnessState();
  if (s.body && s.body.inner) {
    if (s.body.inner.sleepDebt == null) s.body.inner.sleepDebt = 0;
    if (s.body.inner.sick == null) s.body.inner.sick = 0;
    if (s.body.inner.fever == null) s.body.inner.fever = 0;
  }
  return s;
}

// ── 小工具 ───────────────────────────────────────────────────────────────────
const clamp = core.clamp;
const r3 = (v) => Math.round(v * 1000) / 1000;
const round1 = (v) => Math.round(v * 10) / 10;
const pTick = (pPerMin) => 1 - Math.pow(1 - clamp(pPerMin, 0, 1), DT_MIN);

// ── 环境：日期 / 星期 / 季节 / 天气（全部由 cal0 + 第几天算出来）─────────────
function envNow() {
  const dayIdx = Math.floor(state.body.clockMin / 1440);
  return calendar.envAt(state.cal0, dayIdx, state.weatherOverride, state.weatherSeed);
}

// 新的一天（或天气变了）→ 施加天气对身体的刺激 + 发一条 weather 事件
function ensureWeather(env) {
  const prev = state.weatherState;
  if (prev && prev.dateKey === env.date.dateKey && prev.id === env.weather.id) return;
  const newDay = !prev || prev.dateKey !== env.date.dateKey;
  state.weatherState = { dateKey: env.date.dateKey, id: env.weather.id };
  const desc = world.applyWeather(state.body, env.weather);
  if (newDay) applyProfileCycle(env.date.dateKey);   // 女性角色的生理期：每天按日期算一次，给点轻微刺激
  emit({
    type: 'weather',
    date: env.date,
    season: { id: env.season.id, name: env.season.name },
    weather: env.weather,
    detail: `${env.date.dateKey} ${env.date.weekdayName} · ${env.season.name} · ${env.weather.icon}${env.weather.name} ${env.weather.tempC.low}~${env.weather.tempC.high}℃（${env.weather.note}）｜${desc}`,
    state: currentSnapshot(),
  });
}

// 角色档案：生理期（只有带 cycle 的档案会有；男性档案 cycleEffects 返回 null 什么都不做）
function applyProfileCycle(dateKey) {
  const eff = profile.cycleEffects(PROFILE, dateKey);
  if (!eff || !eff.note) return;
  const b = state.body, S = b.secretions, N = b.inner;
  const c13 = (v) => Math.max(0, Math.min(1.3, v));
  if (eff.stress) N.stress = clamp(N.stress + eff.stress, 0, 1);
  if (eff.energy) N.energy = clamp(N.energy + eff.energy, 0, 1);
  if (eff.serotonin) S.serotonin = c13(S.serotonin + eff.serotonin);
  if (eff.endorphin) S.endorphin = c13(S.endorphin + eff.endorphin);
  if (eff.dopamine) S.dopamine = c13(S.dopamine + eff.dopamine);
  state.profileCycle = { dateKey, day: profile.cycleAt(PROFILE, dateKey).day, phase: profile.cycleAt(PROFILE, dateKey).phase };
  emit({
    type: 'profile', kind: 'cycle', profile: profile.view(PROFILE, dateKey),
    detail: `🩸 ${eff.note}`, state: currentSnapshot(),
  });
}

// ── 当前所在的地方 / 正在做的事 ──────────────────────────────────────────────
function currentActivity() {
  if (!state.world || !state.world.activityId) return null;
  return world.ACTIVITIES[state.world.activityId] || null;
}

// 当前活动有多「有意思」0..1：决定无聊涨还是消（游戏/开黑/上课高，干坐着/空歇着低；副事件在跑会加分）
function stimulationNow() {
  const b = state.body;
  if (b.sleeping) return 0;
  const id = state.world && state.world.activityId;
  if (!id) return 0.4;
  const base = {
    gaming: 0.95, internet: 0.85, exercise: 0.80, hotspring: 0.70,
    class_am: 0.70, class_pm: 0.70, study: 0.65, homework: 0.60,
    walk: 0.55, breakfast: 0.50, lunch: 0.50, dinner: 0.50,
    commute_am: 0.35, commute_pm: 0.35, commute_night: 0.35,
    night_awake: 0.10,
    relax: 0.08, nap: 0.45, rest_sick: 0.12,
    cook: 0.55, laundry: 0.30, grocery: 0.50, club: 0.75, call: 0.60, hangout: 0.80,
  }[id];
  const cm = ((b.clockMin % 1440) + 1440) % 1440;
  const ov = state.world && state.world.overlay;
  const ovOn = !!(ov && cm >= ov.from && cm < ov.until);
  return clamp((base == null ? 0.45 : base) + (ovOn ? 0.20 : 0), 0, 1);
}

function overlayView(ov) {
  if (!ov) return null;
  const cm = ((state.body.clockMin % 1440) + 1440) % 1440;
  return {
    id: ov.id, name: ov.name, icon: ov.icon,
    from: core.clockString(ov.from), until: core.clockString(ov.until),
    minutes: ov.until - ov.from,
    active: cm >= ov.from && cm < ov.until,
    gain: ov.gain || null,
  };
}

// 分享欲阈值：涨过这个值，share_state 就多出一个「内容分享」候选（小说/动漫/电视）
const SHARE_DRIVE_THRESHOLD = 0.45;
const SHARE_DRIVE_TAU_MIN = 150;   // 分享欲自然消退的时间常数（分钟）：没再添柴大约 2.5 小时退到 1/e，睡前看的小说不会憋到第二天

/** 每个 tick：副事件在跑（还没到 until）就结算一小段收益，与主事件收益相加 */
function applyOverlayTick(clockMin) {
  const ov = state.world && state.world.overlay;
  if (!ov) return;
  const mins = Math.min(DT_MIN, ov.until - clockMin);
  if (mins > 0) {
    overlays.applyPerHour(state.body, ov, mins);
    if (ov.share > 0) {
      const gain = ov.share * (mins / 60);
      state.shareDrive = clamp((state.shareDrive || 0) + gain, 0, 1);
      state.shareSrc = ov.id;
    }
  }
}

function worldView() {
  if (!state.world || !state.world.activityId) return null;
  const a = currentActivity();
  return {
    dayType: state.world.dayType,                       // weekday | weekend
    place: { id: state.world.placeId, name: state.world.placeName },
    activity: {
      id: state.world.activityId,
      name: a ? a.name : state.world.activityId,
      canReply: a ? a.canReply !== false : true,
      canProactive: a ? a.canProactive !== false : true,
      by: state.world.by || null,                         // anchor | planner | directive
      gain: a ? (a.gain || null) : null,
      since: core.clockString(state.world.blockStart),
      until: core.clockString(state.world.blockEnd),
    },
    overlay: overlayView(state.world.overlay),            // 并行副事件（没有就是 null）
  };
}

// ── 回复闸门：用户发来消息时，调用方先看 canReply；false 就别回复 ───────────
// 规则来自 world.js 里当前活动的 canReply（睡觉、上课、自习、开黑、锻炼、午休、写作业……）
function replyGate() {
  const b = state.body;
  const act = currentActivity();
  if (act && act.canReply === false) {
    const now = core.clockString(b.clockMin);
    const until = core.clockString(state.world.blockEnd);
    return {
      canReply: false,
      code: act.id,
      detail: `正在${act.name}${world.PLACES[act.place] ? '（' + world.PLACES[act.place].name + '）' : ''}，${now}–${until}：${act.note || '现在不方便回消息'}；先记下，结束后补回`,
    };
  }
  if (b.sleeping) {   // 兜底：万一生理还在睡
    return { canReply: false, code: 'sleeping', detail: `正在睡觉（${core.clockString(b.clockMin)}）：收到消息也不回复，醒来再补` };
  }
  return { canReply: true, code: null, detail: null };
}

function currentSnapshot() {
  const b = state.body, e = state.emotion;
  const d = core.derive(b);
  const S = b.secretions;
  const now = state.mindMinutes;
  const gate = replyGate();
  const env = envNow();
  return {
    clock: core.clockString(b.clockMin),
    hour: r3((b.clockMin % 1440) / 60),
    sleeping: !!b.sleeping,
    date: {
      year: env.date.year, month: env.date.month, day: env.date.day,
      weekday: env.date.weekday, weekdayName: env.date.weekdayName,
      dateKey: env.date.dateKey, dayOfYear: env.date.dayOfYear,
      season: { id: env.season.id, name: env.season.name }, seasonName: env.season.name,
    },
    weather: {
      id: env.weather.id, name: env.weather.name, icon: env.weather.icon,
      tempC: env.weather.tempC, outdoor: env.weather.outdoor, okOutdoor: env.weather.okOutdoor,
      wet: env.weather.wet, note: env.weather.note,
    },
    canReply: gate.canReply,               // ← 调用方先看这个：false 就别回复这条用户消息
    replyBlock: gate.canReply ? null : { code: gate.code, detail: gate.detail },
    world: worldView(),                    // 现在在哪、在做什么、这个活动能不能回消息/能不能主动说话
    directives: (state.directives || []).filter((d) => d.status === 'pending').map(directiveView),   // 悬挂中的紧急指令
    plan: state.plan ? {
      dateKey: state.plan.dateKey,
      homeworkDone: !!state.plan.homeworkDone,
      counts: Object.assign({}, state.plan.today || {}),
      freeUntil: state.plan.freeBlock ? core.clockString(state.plan.freeBlock.untilMin) : null,
      decisions: state.plan.decisions || 0,
    } : null,
    persona: { preset: PERSONA.preset, name: PERSONA.name, dials: Object.assign({}, PERSONA.dials) },   // 人设旋钮（只读展示）
    relationship: { familiarity: r3(familiarityOf()) },
    socialEnergy: r3(state.socialEnergy != null ? state.socialEnergy : 1),
    satiation: r3(state.satiation != null ? state.satiation : 0),
    profile: profile.view(PROFILE, env.date.dateKey),   // 角色档案：名字/性别/称呼/年龄/生日/身高体重/血型/属性标签/生理期
    mood: (state.sleep && state.sleep.inNight && state.sleep.mode === 'awake')
      ? (state.sleep.wake && state.sleep.wake.sleepyAtMin != null && state.mindMinutes >= state.sleep.wake.sleepyAtMin ? '半夜醒着·很困' : '半夜醒着·睡不着')
      : emo.moodLabel(e, b),
    sleep: sleep.view(state),                         // 睡眠扰动层摘要：阶段/夜醒/做梦/昨夜小结/睡眠债
    health: illness.view(state),                      // 疾病层摘要：是否感冒/病程/症状/体温/免疫/受寒暴露/吃药/病史
    emotion: emo.snapshotEmotion(e),
    shareDrive: r3(state.shareDrive || 0),           // 分享欲 0..1（小事件攒出来的）
    shareSrc: state.shareSrc || null,
    needs: {
      hunger: r3(d.hunger), thirst: r3(d.thirst), sleepiness: r3(d.sleepiness),
      stress: r3(d.stress), energy: r3(d.energy), socialNeed: r3(d.socialNeed),
    },
    growth: { knowledge: r3(d.knowledge) },          // 收益/成长：知识（上课/自习/写作业/看小说 都会涨）
    hormones: {
      ghrelin: r3(S.ghrelin), insulin: r3(S.insulin), adrenaline: r3(S.adrenaline), cortisol: r3(S.cortisol),
      dopamine: r3(S.dopamine), serotonin: r3(S.serotonin), oxytocin: r3(S.oxytocin), endorphin: r3(S.endorphin),
      melatonin: r3(S.melatonin), saliva: r3(S.saliva), sweat: r3(S.sweat), tears: r3(S.tears),
    },
    timers: {
      minutesSinceUser: state.timers.lastUserAt == null ? null : Math.round(now - state.timers.lastUserAt),
      minutesSinceOutbound: state.timers.lastOutboundAt == null ? null : Math.round(now - state.timers.lastOutboundAt),
      unanswered: state.unanswered,
      awaitingReply: !!state.awaitingReply,             // 发出消息的等待窗口是否开着
      awaitingForMin: state.awaitingReply && state.awaitingSince != null ? Math.round(now - state.awaitingSince) : null,
      awaitingWindowMin: cfg.ignoreAfterMin,
      chat: {                                            // 持续聊天窗口
        active: state.chat.lastAt != null && now - state.chat.lastAt <= cfg.chatWindowMin,
        count: state.chat.lastAt != null && now - state.chat.lastAt <= cfg.chatWindowMin ? state.chat.count : 0,
        windowMin: cfg.chatWindowMin,
      },
      proactiveToday: state.proactiveToday,
    },
  };
}

// ── 事件输出 ─────────────────────────────────────────────────────────────────
function emit(evt) {
  state.seq = (state.seq || 0) + 1;
  const full = Object.assign({
    id: `evt-${String(state.seq).padStart(4, '0')}`,
    ts: new Date().toISOString(),
    simMinute: round1(state.mindMinutes),
    clock: core.clockString(state.body.clockMin),
  }, evt);

  state.events.push(full);
  if (state.events.length > 120) state.events.splice(0, state.events.length - 120);
  if (SIM_MODE && evt.type === 'proactive') SIM_PROACTIVE.push(full);
  if (!SIM_MODE) {
    try { journal.record(full); } catch (e) { /* 日志失败不影响引擎 */ }
    const line = JSON.stringify(full);
    try { fs.appendFileSync(EVENTS_FILE, line + '\n'); } catch { /* ignore */ }
    for (const res of sseClients) {
      try { res.write(`data: ${line}\n\n`); } catch { /* ignore */ }
    }
  }
  printEvent(full);
  if (!SIM_MODE) saveState();
  return full;
}

function printEvent(evt) {
  if (FF_MIN > 0 || SIM_MODE) return;          // 快进/仿真模式不刷屏
  if (JSON_OUT) { console.log(JSON.stringify(evt)); return; }
  const head = `[${evt.clock}]`;
  if (evt.type === 'proactive') {
    console.log(`${head} 📤 主动消息 · ${evt.reason}（想说话 ${evt.urgency}）\n    动机：${evt.motive}\n    状态：${evt.state.mood}｜孤独 ${evt.state.emotion.loneliness}｜饿 ${evt.state.needs.hunger}｜困 ${evt.state.needs.sleepiness}`);
  } else if (evt.type === 'reaction') {
    const gate = evt.canReply ? '' : '【canReply=false，不能回复】';
    console.log(`${head} 💬 用户消息（${evt.kind}）${gate}：${evt.detail}`);
  } else if (evt.type === 'activity') {
    console.log(`${head} ${evt.canReply ? '✅' : '🚫'} 事件（${evt.activityId}）${evt.activity} @ ${evt.place.name}｜能回复=${evt.canReply} 能主动=${evt.canProactive}｜${evt.detail}`);
  } else if (evt.type === 'weather') {
    console.log(`${head} 🌤 天气：${evt.detail}`);
  } else if (evt.type === 'directive') {
    const icon = evt.kind === 'started' ? '⚡' : evt.kind === 'expired' ? '⌛' : evt.kind === 'already' ? '👌' : '📌';
    console.log(`${head} ${icon} 指令（${evt.kind}${evt.disposition ? '/' + evt.disposition : ''}）：${evt.detail}`);
  } else if (evt.type === 'overlay') {
    console.log(`${head} 📱 副事件 ${evt.detail}`);
  } else if (evt.type === 'selfcare') {
    console.log(`${head} 🍚 自理（${evt.kind}）：${evt.detail}`);
  } else if (evt.type === 'disturbance') {
    console.log(`${head} 🌙 睡眠扰动（${evt.kind}）：${evt.detail}`);
  } else if (evt.type === 'illness') {
    console.log(`${head} 🤒 疾病（${evt.kind}）：${evt.detail}`);
  } else {
    console.log(`${head} 🫀 ${evt.kind}：${evt.detail}`);
  }
}

// ── 用户发来消息 ─────────────────────────────────────────────────────────────
// 语义判定生效（唯一的施加入口）：连发次数 + 人设旋钮都交给 semantics.js 算数值；
// 大模型/调用方只给了 cause（原因），这里出现的所有数字都是引擎自己算的。
function applySemantic(verdict, opts = {}) {
  if (!verdict || semantics.isNeutral(verdict)) return { applied: false, desc: '', deltas: {}, scales: null };
  const same = state.lastSemanticCause === verdict.cause
    && state.lastSemanticAtMin != null && (state.mindMinutes - state.lastSemanticAtMin) <= semantics.RULES.repeatResetMin;
  state.semanticCauseStreak = same ? (state.semanticCauseStreak || 1) + 1 : 1;
  state.lastSemanticCause = verdict.cause;
  state.lastSemanticAtMin = state.mindMinutes;
  const sv = semantics.applyVerdict(state.emotion, state.body, verdict, {
    chatCount: opts.chatCount, streak: state.semanticCauseStreak, dials: PERSONA.dials,
  });
  if (sv.applied) state.semanticApplied = (state.semanticApplied || 0) + 1;
  state.lastSemantic = Object.assign(semantics.view(verdict), {
    applied: !!sv.applied, at: core.clockString(state.body.clockMin), text: opts.text || '',
    streak: state.semanticCauseStreak, scales: sv.scales, deltas: sv.deltas,
  });
  return sv;
}
// 返回给调用方：canReply=false 时不要生成/发送回复；true 时由调用方自己组织措辞
function handleUserMessage(text, source, semRaw) {
  const b = state.body;
  const now = state.mindMinutes;
  const clean = String(text || '').replace(/\s+/g, ' ').trim().slice(0, 200);
  if (!clean) return { ok: false, error: 'empty text' };

  // 语义判定（可选）：先校验结构体，不合格直接 400 让调用方改，不丢消息也不乱改情绪
  let verdict = null;
  if (semRaw != null) {
    const parsed = semantics.normalize(semRaw);
    if (!parsed.ok) return { ok: false, error: 'semantics: ' + parsed.error };
    verdict = parsed.verdict;
  }
  const semView = verdict ? semantics.view(verdict) : null;

  const gate = replyGate();

  if (!gate.canReply) {
    // 特殊状态（当前活动 canReply=false：睡觉/上课/自习/开黑/锻炼/午休/写作业）：不能回复。
    // 只把消息记下来，情绪等这个活动结束、真正“看到”消息时再算（语义判定也一起存着，届时再施加）
    const act = currentActivity();
    state.pendingBlockedReply = {
      at: core.clockString(b.clockMin), text: clean, atMin: now,
      code: gate.code, actName: act ? act.name : '忙',
      semantics: verdict,
    };
    bumpFamiliarity({ repliedToProactive: false });
    emit({
      type: 'reaction', kind: 'blocked',
      canReply: false, replyBlock: { code: gate.code, detail: gate.detail },
      source: source || 'api', userText: clean,
      semantic: semView, semanticQueued: !!verdict && !verdict.neutral,
      detail: gate.detail, state: currentSnapshot(),
    });
    return { ok: true, canReply: false, replyBlock: { code: gate.code, detail: gate.detail }, queued: true, semantics: semView };
  }

  const wasIgnored = state.unanswered > 0 || state.emotion.dejection > 0.3;
  const repliedToProactive = (state.awaitingReply && state.awaitingSince != null) || wasIgnored;
  bumpFamiliarity({ repliedToProactive });
  const waitedMin = state.awaitingReply && state.awaitingSince != null ? now - state.awaitingSince : 0;
  if (state.pendingReplyCtx) state.pendingReplyCtx = null;   // 用户自己先开口了，就不用再“补回”了
  state.timers.lastUserAt = now;
  state.timers.lastOutboundAt = now;     // 回复算一次对外输出，刷新最短间隔
  state.awaitingReply = false;
  state.awaitingSince = null;
  state.unanswered = 0;
  state.followupSent = false;
  state.shareDrive = (state.shareDrive || 0) * 0.35;   // 用户先开口聊上了：分享欲被满足掉大半（不用再把刚看到的讲一遍）
  // 半夜醒着（睡不着）时用户来了消息：被安抚，不再纠结要不要发消息，也更快重新犯困
  if (state.sleep && state.sleep.inNight && state.sleep.mode === 'awake') sleep.noteUserReplied(state);

  // 持续聊天窗口：两条消息间隔 ≤ chatWindowMin 算同一场聊天 → 第几条；否则重新开一场
  const gapUser = state.chat.lastAt == null ? null : now - state.chat.lastAt;
  const inChatWindow = gapUser != null && gapUser <= cfg.chatWindowMin;
  state.chat.count = inChatWindow ? state.chat.count + 1 : 1;
  if (!inChatWindow) state.chat.startedAt = now;
  state.chat.lastAt = now;
  // tone：neg（辱骂/威胁/责怪/敷衍）→ 基础评价不给「来搭话」奖励，只承认有人说话了；其余照旧
  const tone = verdict ? semantics.tone(verdict.cause) : null;
  const causeLabel = verdict && verdict.cause ? semantics.view(verdict).label : null;
  const appraiseOpts = { chatCount: state.chat.count, chatMinutes: Math.round(now - state.chat.startedAt), waitedMin, tone, causeLabel };

  let desc = wasIgnored
    ? emo.appraiseUserReplied(state.emotion, b, appraiseOpts)
    : emo.appraiseUserMessage(state.emotion, b, appraiseOpts);

  // 语义判定叠加在「用户来搭话」的基础评价之后：骂就不该开心，夸才更开心
  // 调用方只给 cause，数值（基准 × 连发递减 × 人设旋钮 × 持续聊天递减）全由引擎算
  let semEffect = null;
  if (verdict) {
    const sv = applySemantic(verdict, { chatCount: state.chat.count, text: clean });
    if (sv.applied) { desc = `${desc}｜${sv.desc}`; semEffect = sv; }
  }
  // 感冒时被关心 / 示好：心里暖一点，恢复会快一点点
  let comfortDesc = null;
  if (verdict && (verdict.cause === 'care' || verdict.cause === 'affection') && illness.isSick(state)) {
    comfortDesc = illness.comfort(state, verdict.cause);
    if (comfortDesc) desc = `${desc}｜${comfortDesc}`;
  }

  const snap = currentSnapshot();
  const kind = wasIgnored ? 'user_replied' : 'user_message';

  emit({
    type: 'reaction', kind,
    canReply: true, replyBlock: null,
    source: source || 'api', userText: clean, detail: desc, state: snap,
    semantic: semView, semanticApplied: !!(semEffect && semEffect.applied), semanticDeltas: semEffect ? semEffect.deltas : null,
    comfort: comfortDesc || null,
  });
  return {
    ok: true, canReply: true, replyBlock: null,
    reaction: { kind, detail: desc },
    semantics: semView,
    comfort: comfortDesc || null,
    semanticEffect: semEffect ? { applied: true, deltas: semEffect.deltas, scales: semEffect.scales } : (verdict ? { applied: false } : null),
  };
}

// ── 睡 / 醒（生理睡饱自己醒）──────────────────────────────────────────────────
function handleWake() {
  const desc = emo.appraiseWake(state.emotion, state.body);
  if (state.sleep) state.sleep.morningWakeHandled = true;
  emit({ type: 'emotion', kind: 'wake', detail: desc, state: currentSnapshot() });
  if (state.pendingSemantic) {
    const v = state.pendingSemantic;
    state.pendingSemantic = null;
    const sv = applySemantic(v, { chatCount: 1 });
    if (sv.applied) {
      emit({
        type: 'reaction', kind: 'semantic', applied: true, queuedFrom: 'sleep',
        detail: `（睡着时后补的语义判定，醒来生效）${sv.desc}`, semantic: semantics.view(v), state: currentSnapshot(),
      });
    }
  }
}

/** POST /semantics：后补一条语义判定（大模型判完再送）。消息正被卡着/在睡 → 先挂在消息上，等看到时再生效 */
function handleSemantic(body) {
  if (!body || typeof body !== 'object') return { ok: false, error: 'body 必须是 JSON 对象（{ "semantics": {...} } 或直接给结构体）' };
  const raw = body.semantics ?? body.verdict ?? body.analysis ?? body.meaning ?? body;
  const parsed = semantics.normalize(raw);
  if (!parsed.ok) return { ok: false, error: parsed.error };
  const v = parsed.verdict;
  const semView = semantics.view(v);
  if (semantics.isNeutral(v)) return { ok: true, applied: false, neutral: true, semantics: semView };

  // ① 消息还被卡着（不能回复 / 在睡）：挂到那条待看的消息上，等活动结束看到时一起施加
  if (state.pendingBlockedReply) {
    state.pendingBlockedReply.semantics = v;
    return { ok: true, applied: false, queued: true, queue: 'pendingBlockedReply', semantics: semView };
  }
  // ② 正在睡觉但没待看消息：等醒来再生效
  if (state.body.sleeping) {
    state.pendingSemantic = v;
    return { ok: true, applied: false, queued: true, queue: 'sleep', semantics: semView };
  }
  // ③ 醒着、没卡消息：立刻施加到当前情绪
  const sv = applySemantic(v, { chatCount: state.chat.count || 1, text: String(body.text ?? '').slice(0, 200) });
  if (!sv.applied) return { ok: true, applied: false, neutral: true, semantics: semView };
  let comfortDesc = null;
  if ((v.cause === 'care' || v.cause === 'affection') && illness.isSick(state)) comfortDesc = illness.comfort(state, v.cause);
  emit({
    type: 'reaction', kind: 'semantic', applied: true,
    detail: comfortDesc ? `${sv.desc}｜${comfortDesc}` : sv.desc, semantic: semView, semanticDeltas: sv.deltas,
    source: body.source || v.source || 'api', userText: String(body.text ?? '').slice(0, 200),
    state: currentSnapshot(),
  });
  return { ok: true, applied: true, semantics: semView, effect: { deltas: sv.deltas, scales: sv.scales }, desc: sv.desc, comfort: comfortDesc || null };
}

// ── 小世界执行器：锚点（睡觉/上课）+ 其余时间由 planner 现场决定 ──────────────
function tickWorld() {
  const b = state.body;
  const dayIdx = Math.floor(b.clockMin / 1440);
  const clockMin = ((b.clockMin % 1440) + 1440) % 1440;
  const env = envNow();
  const dayType = env.dayType;          // 由星期决定
  const seasonId = env.season.id;
  const weather = env.weather;
  const w = state.world;

  // 0) 日期/天气切换：施加天气刺激 + 发 weather 事件
  ensureWeather(env);
  // 起床时间随季节变（夏天 5:40 / 冬天 6:30），交给生理层
  b.wakeHour = (360 + (env.season.wakeShift || 0)) / 60;

  // 1) 新的一天：清空「今天做过什么」
  if (!state.plan || state.plan.dateKey !== env.date.dateKey) {
    state.plan = {
      dateKey: env.date.dateKey,
      today: {}, homeworkDone: false, freeBlock: null,
      lastDone: (state.plan && state.plan.lastDone) || {},   // 活动 id → 上次做的 dayIdx（跨天冷却：社团隔天、电话不连打）
      decisions: (state.plan && state.plan.decisions) || 0,
    };
  }
  const plan = state.plan;
  const anchor = planner.anchorAt(clockMin, dayType, seasonId);

  // 1.5) 睡眠扰动层（sleep.js）：阶段/做梦/噩梦惊醒/夜醒/失眠/纠结要不要发消息
  //      只在夜间锚点里生效；返回 true = 现在处于「半夜醒着（night_awake）」，本轮不跑日程/指令
  if (state.sleep && state.sleep.inNight) {
    const wakeMin = 360 + (env.season.wakeShift || 0);
    const hold = sleep.tick(state, {
      dtMin: DT_MIN, now: state.mindMinutes, clockMin, wakeMin,
      inSleepAnchor: !!(anchor && anchor.id === 'sleeping'),
      env, dials: PERSONA.dials, nightReach: cfg.nightReach,
      emit: (evt) => emit(Object.assign({ state: currentSnapshot() }, evt)),
      enterActivity: (id, blk2, meta) => enterActivity(id, blk2, env, meta),
    });
    if (hold) return;
  }

  // 2) 紧急悬挂指令优先：到点的「立刻去做某事」此刻能执行就打断/插入；不能执行（锚点/不可打断的活动）就继续挂着
  const runDir = tickDirectives(clockMin, dayIdx, anchor, plan);

  let actId = null, blk = null, by = 'anchor', why = '';
  let altFrom = null, score = null, directiveId = null;

  if (runDir) {
    const chosen = directiveBlock(runDir, clockMin, dayType, seasonId);
    actId = chosen.actId; blk = chosen.blk; by = 'directive'; why = chosen.why; directiveId = runDir.id;
    plan.today[actId] = (plan.today[actId] || 0) + 1;
    if (actId === 'homework') plan.homeworkDone = true;
    plan.freeBlock = { id: actId, by: 'directive', startMin: blk.from, untilMin: blk.to, dayIndex: dayIdx, why, score: null, altFrom: null, minutes: blk.to - blk.from, directiveId };
    plan.decisions = (plan.decisions || 0) + 1;
    runDir.status = 'done';
    runDir.startedAtMin = state.mindMinutes;
    runDir.startedClock = core.clockString(b.clockMin);
    runDir.startedUntil = core.clockString(blk.to);
  } else if (anchor) {
    actId = anchor.id; blk = { from: anchor.from, to: anchor.to }; by = 'anchor';
    plan.freeBlock = null;
  } else {
    const fb = plan.freeBlock;
    if (fb && fb.dayIndex === dayIdx && clockMin >= fb.startMin && clockMin < fb.untilMin) {
      actId = fb.id; blk = { from: fb.startMin, to: fb.untilMin };
      by = fb.by || 'planner'; why = fb.why || ''; altFrom = fb.altFrom || null; score = fb.score; directiveId = fb.directiveId || null;
    } else {
      // 现场决定：按状态/天气/季节/今天做过什么/随机，挑一个 + 给一段时长（截断到下一个锚点之前 / 下一条悬挂指令到点之前）
      const d = core.derive(b);
      const untilNextAnchor = planner.nextAnchorStart(clockMin, dayType, seasonId);
      let capTo = untilNextAnchor - clockMin;
      const pendDue = nextPendingDirectiveDue();
      if (pendDue != null && pendDue > state.mindMinutes) capTo = Math.min(capTo, Math.max(1, Math.floor(pendDue - state.mindMinutes)));
      const decisions = plan.decisions || 0;
      const rng = planner.rngFor(env.date.dateKey, decisions);
      const ch = planner.chooseNext({
        clockMin, dayType, seasonId, weather, dateKey: env.date.dateKey,
        needs: d, emotion: state.emotion,
        today: plan.today || {}, homeworkDone: !!plan.homeworkDone,
        untilNextAnchor: clockMin + capTo, lastActivityId: w ? w.activityId : null,
        dayIndex: dayIdx, lastDone: plan.lastDone || {},
      }, rng);
      actId = ch.id; altFrom = ch.altFrom || null; why = ch.why || ''; score = ch.score;
      const minutes = Math.max(1, Math.min(ch.minutes, capTo));
      const endMin = Math.min(1440, clockMin + minutes);
      blk = { from: clockMin, to: endMin };
      plan.freeBlock = { id: actId, by: 'planner', startMin: clockMin, untilMin: endMin, dayIndex: dayIdx, why, score: ch.score, altFrom, minutes: endMin - clockMin };
      plan.decisions = decisions + 1;
      by = 'planner';
    }
    // 双保险：选到的户外活动今天天气不行 → 换室内替代
    if (world.badWeatherFor(world.ACTIVITIES[actId], weather)) {
      altFrom = actId;
      actId = world.weatherAlt(actId, weather);
    }
  }

  const act = world.ACTIVITIES[actId];
  if (!act) return;
  const same = w && w.activityId === actId && w.placeId === act.place &&
               (w.blockStart === blk.from || actId === 'sleeping');   // sleeping 跨零点算同一件事
  if (same) {
    if (actId === 'sleeping') w.blockStart = blk.from;
    w.blockEnd = blk.to;
    w.seasonId = seasonId; w.weatherId = weather.id; w.dateKey = env.date.dateKey;
    w.by = by; w.directiveId = directiveId; if (why) w.why = why;
    world.applyPerHour(b, act, DT_MIN);
    applyOverlayTick(clockMin);
    return;
  }
  // 进入新活动：记账「今天做过什么」
  if (!runDir && by === 'planner') {
    plan.today[actId] = (plan.today[actId] || 0) + 1;
    if (actId === 'homework') plan.homeworkDone = true;
    if (actId === 'cook') { const meal = clockMin < 900 ? 'lunch' : 'dinner'; plan.today[meal] = (plan.today[meal] || 0) + 1; }
    if (!plan.lastDone) plan.lastDone = {};
    plan.lastDone[actId] = dayIdx;
  }
  enterActivity(actId, blk, env, { by, why, score, altFrom, directiveId });
  if (runDir) {
    emit({
      type: 'directive', kind: 'started',
      directive: directiveView(runDir),
      detail: `执行指令 ${runDir.id}：${runDir.label}（${runDir.activityName}）→ ${core.clockString(blk.from)}–${core.clockString(blk.to)}${runDir.reason ? '｜原因：' + runDir.reason : ''}`,
      state: currentSnapshot(),
    });
  }
  world.applyPerHour(b, act, DT_MIN);
  applyOverlayTick(clockMin);
}

// ── 紧急悬挂 / 事件插入（指令）：外部（以后是大模型）让系统「立刻去做某件事」────────
// 规则：
//   · 已经在做这件事 → already，不重复插
//   · 当前能打断（没在锚点里，且当前活动 canReply !== false）→ scheduled：排到 dueMin，到点打断当前活动、插入目标活动
//   · 当前不能打断（睡觉/上课/通勤锚点，或午休/自习/开黑/锻炼/写作业）→ suspended：先挂着，等挡路的活动结束、到点且没超过 ttl 再执行
function clockAtMind(m) {
  return core.clockString(state.body.clockMin + (m - state.mindMinutes));
}

function directiveView(d) {
  const now = state.mindMinutes;
  return {
    id: d.id,
    action: d.action,
    activityId: d.activityId,
    activity: d.activityName,
    label: d.label,
    status: d.status,                       // pending | done | expired
    disposition: d.disposition,             // scheduled | suspended | already | null
    receivedAt: d.receivedClock,
    delayMin: d.delayMin,
    dueAt: clockAtMind(d.dueMin),
    dueInMin: Math.max(0, Math.round(d.dueMin - now)),
    ttlMin: d.ttlMin,
    remainingTtlMin: Math.max(0, Math.round(d.receivedAtMin + d.ttlMin - now)),
    suspendedBy: d.suspendedBy || null,
    reason: d.reason || null,
    source: d.source,
    startedAt: d.startedClock || null,
    until: d.startedUntil || null,
  };
}

function nextPendingDirectiveDue() {
  let min = null;
  for (const d of (state.directives || [])) {
    if (d.status === 'pending' && (min == null || d.dueMin < min)) min = d.dueMin;
  }
  return min;
}

/** 每个 tick 调：处理过期，返回此刻可以执行的悬挂指令（没有就 null） */
function tickDirectives(clockMin, dayIdx, anchor, plan) {
  if (!state.directives || !state.directives.length) return null;
  const now = state.mindMinutes;
  const pending = state.directives.filter((d) => d.status === 'pending');
  if (!pending.length) return null;

  // 1) 过期作废
  for (const d of pending) {
    if (now - d.receivedAtMin > d.ttlMin) {
      d.status = 'expired';
      d.resolvedAtMin = now;
      d.resolvedClock = core.clockString(state.body.clockMin);
      emit({
        type: 'directive', kind: 'expired', directive: directiveView(d),
        detail: `指令 ${d.id}（${d.label}→${d.activityName}）悬挂 ${Math.round(now - d.receivedAtMin)} 分钟仍轮不到，作废`,
        state: currentSnapshot(),
      });
    }
  }
  const list = state.directives
    .filter((d) => d.status === 'pending')
    .sort((a, b) => a.dueMin - b.dueMin || (a.id < b.id ? -1 : 1));
  if (!list.length) return null;

  // 2) 此刻在做什么 / 能不能打断
  const fb = plan.freeBlock;
  const fbValid = !!(fb && fb.dayIndex === dayIdx && clockMin >= fb.startMin && clockMin < fb.untilMin);
  const curActId = anchor ? anchor.id : (fbValid ? fb.id : null);
  const curAct = curActId ? world.ACTIVITIES[curActId] : null;
  const interruptible = !anchor && !(curAct && curAct.canReply === false) && !(fb && fb.by === 'anchor');

  for (const d of list) {
    // eat/sleep 这类指令挂了一段时间，执行时按当时的钟点重新解析（比如挂过一节课：早饭 → 午饭）
    const dyn = d.dynamic ? directives.resolveDynamic(d.action, clockMin) : null;
    const targetId = dyn ? dyn.activityId : d.activityId;
    if (curActId === targetId) {              // 已经在做这件事，不用插
      d.activityId = targetId; if (dyn) d.activityName = dyn.activityName;
      d.status = 'done'; d.disposition = 'already';
      d.resolvedAtMin = now; d.resolvedClock = core.clockString(state.body.clockMin);
      emit({
        type: 'directive', kind: 'already', directive: directiveView(d),
        detail: `指令 ${d.id}（${d.label}）：已经在「${d.activityName}」里了，不用再插`,
        state: currentSnapshot(),
      });
      return null;
    }
    if (now < d.dueMin) continue;             // 还没到点
    if (!interruptible) continue;             // 当前活动不能打断 → 继续悬挂
    return d;
  }
  return null;
}

/** 给指令算一段时长：按活动自然时长随机，截断到下一个硬锚点之前；去睡觉直接睡到明天 */
function directiveBlock(d, clockMin, dayType, seasonId) {
  const dyn = d.dynamic ? directives.resolveDynamic(d.action, clockMin) : null;
  if (dyn) { d.activityId = dyn.activityId; d.activityName = dyn.activityName; }
  const actId = d.activityId;
  const nextStart = planner.nextAnchorStart(clockMin, dayType, seasonId);
  let minutes;
  if (actId === 'sleeping') minutes = 1440 - clockMin;
  else {
    const cand = planner.CANDIDATES.find((c) => c.id === actId);
    const lo = cand ? cand.dur[0] : 30, hi = cand ? cand.dur[1] : 50;
    minutes = Math.round(lo + Math.random() * (hi - lo));
  }
  let endMin = Math.min(1440, clockMin + minutes);
  if (endMin > nextStart) endMin = nextStart;
  if (endMin <= clockMin) endMin = Math.min(1440, clockMin + 1);
  const why = `听你的，${d.label}${d.reason ? '（' + d.reason + '）' : ''}`;
  return { actId, blk: { from: clockMin, to: endMin }, why };
}

/** POST /directive：接收「立刻去做某事」的结构体，排定或悬挂，返回处置结果 */
function handleDirective(body) {
  const b = state.body;
  const now = state.mindMinutes;
  const clockMin = ((b.clockMin % 1440) + 1440) % 1440;
  const env = envNow();
  const parsed = directives.normalize(body, { clockMin });
  if (!parsed.ok) return { ok: false, error: parsed.error };
  const n = parsed.directive;

  state.dirSeq = (state.dirSeq || 0) + 1;
  const d = {
    id: `dir-${String(state.dirSeq).padStart(4, '0')}`,
    action: n.action, activityId: n.activityId, activityName: n.activityName, label: n.label, dynamic: !!n.dynamic,
    delayMin: n.delayMin, dueMin: now + n.delayMin,
    ttlMin: n.ttlMin, reason: n.reason, source: n.source,
    receivedAtMin: now, receivedClock: core.clockString(b.clockMin),
    status: 'pending', disposition: null, suspendedBy: null,
    startedAtMin: null, startedClock: null, startedUntil: null,
  };

  // 此刻的处置判断
  const anchor = planner.anchorAt(clockMin, env.dayType, env.season.id);
  const act = currentActivity();
  const curId = state.world ? state.world.activityId : null;
  if (curId === d.activityId) {
    d.status = 'done'; d.disposition = 'already';
  } else if (!anchor && !(act && act.canReply === false) && !(state.world && state.world.by === 'anchor')) {
    d.disposition = 'scheduled';
  } else {
    d.disposition = 'suspended';
    if (anchor) {
      d.suspendedBy = { kind: 'anchor', code: anchor.id, name: (world.ACTIVITIES[anchor.id] || {}).name || anchor.id, until: core.clockString(anchor.to) };
    } else if (act) {
      d.suspendedBy = { kind: 'activity', code: act.id, name: act.name, until: state.world ? core.clockString(state.world.blockEnd) : null };
    }
  }
  state.directives.push(d);
  // 只留最近 30 条已了结的（悬挂中的不管多少都留着）
  const resolved = state.directives.filter((x) => x.status !== 'pending');
  if (resolved.length > 30) {
    const drop = new Set(resolved.slice(0, resolved.length - 30).map((x) => x.id));
    state.directives = state.directives.filter((x) => !drop.has(x.id));
  }

  const view = directiveView(d);
  const dispText = d.disposition === 'already' ? `已经在「${d.activityName}」里了，不用插`
    : d.disposition === 'scheduled' ? `已排定：约 ${d.delayMin} 分钟后（${view.dueAt}）打断当前活动，${d.label}`
    : `当前在「${d.suspendedBy ? d.suspendedBy.name : '忙'}」不能打断，指令先悬挂，等结束了再执行（最多挂 ${d.ttlMin} 分钟）`;
  emit({
    type: 'directive', kind: 'accepted', disposition: d.disposition, directive: view,
    detail: `${d.id} ${d.action}→${d.activityName}｜${dispText}`,
    state: currentSnapshot(),
  });
  return {
    ok: true, accepted: true,
    directive: view,
    now: {
      clock: core.clockString(b.clockMin),
      activityId: curId,
      activity: act ? act.name : null,
      canInterrupt: d.disposition !== 'suspended',
    },
  };
}

function enterActivity(actId, blk, env, meta = {}) {
  const b = state.body;
  const act = world.ACTIVITIES[actId];
  const place = world.PLACES[act.place];
  const prev = state.world;
  const { by = 'anchor', why = '', score = null, altFrom = null, directiveId = null } = meta;
  const clockMin = ((b.clockMin % 1440) + 1440) % 1440;
  const wakeMin = 360 + (env.season.wakeShift || 0);
  const emitDist = (evt) => emit(Object.assign({ state: currentSnapshot() }, evt));

  // 0) 离开夜间流程（早上了 / 被指令拽起来）：收尾昨夜小结 + 算睡眠债（还醒着没睡回去的话补一个起床评价）
  if (state.sleep && state.sleep.inNight && actId !== 'sleeping' && actId !== 'night_awake') {
    sleep.endNight(state, { now: state.mindMinutes, clockMin, env, emit: emitDist });
    applyWakeSocialEnergy();
    if (!state.sleep.morningWakeHandled) handleWake();
  }

  // 1) 离开睡眠时如果身体还睡着 → 起床；进入睡眠 → 躺下
  if (prev && prev.activityId === 'sleeping' && actId !== 'sleeping' && b.sleeping) {
    core.applyStimulus(b, 'wake');
  }

  // 2) 进入效果
  const notes = [];
  for (const eff of (act.enter || [])) {
    if (eff === 'wake') { if (b.sleeping) { core.applyStimulus(b, 'wake'); notes.push('⏰ 起床'); } continue; }
    const n = world.applyEnter(b, eff);
    if (n) notes.push(n);
  }
  if (altFrom) {
    const fromAct = world.ACTIVITIES[altFrom];
    notes.push(`${env.weather.icon}${env.weather.name}，室外的「${fromAct ? fromAct.name : altFrom}」改成了「${act.name}」`);
  }

  // 3) 更新世界状态 + 给这段主事件挑一个并行副事件（时长 ≤ 主事件时长）
  const blockMin = blk.to - blk.from;
  // 半夜醒着（night_awake）与扰动引起的变化不叠副事件（小动作由 sleep.js 自己管）
  const ovPick = (by === 'disturbance' || actId === 'night_awake')
    ? null
    : overlays.choose(actId, blockMin, overlays.rngFor(env.date.dateKey, actId, blk.from));
  const ov = ovPick ? {
    id: ovPick.id, name: ovPick.name, icon: ovPick.icon,
    from: blk.from, until: Math.min(blk.to, blk.from + ovPick.minutes),
    gain: ovPick.gain, perHour: ovPick.perHour, share: ovPick.share || 0,
  } : null;
  state.world = {
    activityId: actId, activityName: act.name,
    placeId: place.id, placeName: place.name,
    blockStart: blk.from, blockEnd: blk.to, dayType: env.dayType,
    dateKey: env.date.dateKey, seasonId: env.season.id, weatherId: env.weather.id,
    by, why, score, directiveId,
    overlay: ov,
    sinceClock: state.mindMinutes,
  };

  // 躺下睡觉 → 通知睡眠扰动层（第一次 = 开始今夜；夜醒后又睡着 = 续睡）
  if (actId === 'sleeping' && state.sleep) {
    sleep.onEnterSleeping(state, { now: state.mindMinutes, clockMin, wakeMin, env });
  }

  const reasonNote = by === 'planner' && why ? `｜自己决定：${why}`
    : by === 'directive' && why ? `｜指令插入：${why}` : '';
  const ovNote = ov ? `｜同时${ov.icon}${ov.name}` : '';
  emit({
    type: 'activity', kind: 'start',
    by, why: why || null,
    activityId: actId, activity: act.name,
    place: { id: place.id, name: place.name },
    canReply: act.canReply !== false, canProactive: act.canProactive !== false,
    gain: act.gain || null,
    overlay: overlayView(ov),
    from: core.clockString(blk.from), until: core.clockString(blk.to),
    dateKey: env.date.dateKey, weatherId: env.weather.id, seasonId: env.season.id,
    detail: (notes.length ? notes.join('；') : '到了' + place.name) + reasonNote + ovNote + (act.note ? '（' + act.note + '）' : ''),
    state: currentSnapshot(),
  });

  // 3') 副事件事件（并行叠加：收益和主事件同时拿，时长 ≤ 主事件）
  if (ov) {
    emit({
      type: 'overlay', kind: 'start',
      overlay: overlayView(ov),
      main: { activityId: actId, activity: act.name },
      detail: `${ov.icon} 一边「${act.name}」一边「${ov.name}」（${core.clockString(ov.from)}–${core.clockString(ov.until)}，${ov.until - ov.from} 分钟）｜收益叠加：${ov.gain}`,
      state: currentSnapshot(),
    });
  }

  // 4) 之前在「不能回复」的活动里收到的消息，现在能看到了就处理
  resolvePendingReply();
}

// 挡路的活动结束：把之前不能回的消息“看到”，情绪补评，下一条 proactive 用 deferred_reply 动机
function resolvePendingReply() {
  const p = state.pendingBlockedReply;
  if (!p) return;
  const act = currentActivity();
  if (!act || act.canReply === false || state.body.sleeping) return;
  state.pendingBlockedReply = null;
  state.timers.lastUserAt = state.mindMinutes;
  state.unanswered = 0;
  state.followupSent = false;
  state.awaitingReply = false;
  state.awaitingSince = null;
  state.chat = { startedAt: state.mindMinutes, lastAt: state.mindMinutes, count: 1 };   // 这场聊天从看到消息开始算
  const d = emo.appraiseUserMessage(state.emotion, state.body, {
    chatCount: 1, waitedMin: 0,
    tone: p.semantics ? semantics.tone(p.semantics.cause) : null,
    causeLabel: p.semantics && p.semantics.cause ? semantics.view(p.semantics).label : null,
  });
  let semDesc = '';
  let semApplied = false;
  if (p.semantics) {
    const sv = applySemantic(p.semantics, { chatCount: 1, text: p.text });
    if (sv.applied) { semDesc = `｜${sv.desc}`; semApplied = true; }
  }
  // 被卡的消息里是关心/示好，而角色正感冒：补一份「被关心」的舒服
  if (p.semantics && (p.semantics.cause === 'care' || p.semantics.cause === 'affection') && illness.isSick(state)) {
    const c = illness.comfort(state, p.semantics.cause);
    if (c) semDesc += `｜${c}`;
  }
  state.pendingReplyCtx = { at: p.at, text: p.text, actName: p.actName };
  if (state.sleep && state.sleep.inNight && state.sleep.mode === 'awake') sleep.noteUserReplied(state);
  emit({
    type: 'emotion', kind: 'deferred_message_seen',
    detail: `看到了 ${p.at} 收到的消息（当时正在${p.actName}，不能回）：${d}${semDesc}`,
    semantic: p.semantics ? semantics.view(p.semantics) : null, semanticApplied: semApplied,
    state: currentSnapshot(),
  });
}

// ── 自己照顾自己（不然饿/渴会一路发散，状态就不像人了）───────────────────────
function selfCare() {
  const b = state.body;
  if (b.sleeping) return;
  const act = currentActivity();
  if (act && act.canSelfCare === false) return;   // 上课/自习/开黑/锻炼/写作业时不吃零食
  const d = core.derive(b);
  let kind = null;
  if (d.hunger >= 0.78) kind = 'eat';
  else if (d.thirst >= 0.70) kind = 'water';
  else if (d.stress >= 0.72) kind = 'hotspring';
  if (!kind) return;
  const msg = core.applyStimulus(b, kind);
  emit({
    type: 'selfcare', kind,
    detail: `自己照顾自己：${msg}（饿 ${r3(d.hunger)} / 渴 ${r3(d.thirst)} / 压力 ${r3(d.stress)}）`,
    state: currentSnapshot(),
  });
}

// ── 主动消息决策 ─────────────────────────────────────────────────────────────
function shareEligible(env) {
  const d = core.derive(state.body);
  const S = state.body.secretions;
  const e = state.emotion;
  if (S.tears > 0.30) return 'sad';
  if (illness.severityOf(state) >= 0.42) return 'sick';     // 感冒得难受：想跟人说一声
  if (d.hunger >= 0.74) return 'hungry';
  if (d.thirst >= 0.68) return 'thirsty';
  if (d.stress >= 0.68) return 'stressed';
  if (d.sleepiness >= 0.80) return 'sleepy';
  if (e.valence >= 0.75 || S.dopamine > 0.72) return 'happy';
  if (S.endorphin >= 0.60) return 'relaxed';
  // 内容分享：小事件（看小说/看动漫/看电视）把分享欲攒过阈值 → 想跟人聊聊刚看到的东西（刷手机不涨分享欲）
  if ((state.shareDrive || 0) >= SHARE_DRIVE_THRESHOLD && state.shareSrc) return state.shareSrc;
  if (env && env.weather && env.weather.share) return 'weather'; // 今天天气值得说一嘴（晴/雨/雪/雷阵雨）
  return null;
}

// 被冷落的折扣：被无视 n 次后，无聊/思念/分享的触发概率 × 1/(1+n)^3（1 次 ×0.125、2 次 ×0.037、3 次 ×0.016…）
// 没有保底，所以冷落期可能一整天一条都不发；用户一来消息 unanswered 归零，折扣立刻恢复 1
function ignoreDamp() {
  return state.unanswered >= 1 ? 1 / Math.pow(1 + state.unanswered, 3) : 1;
}

function decideProactive() {
  const act = currentActivity();
  if (state.body.sleeping) return null;                               // ① 睡觉：绝对不发
  if (act && act.canProactive === false) return null;                 // ①' 当前活动不允许主动说话（上课/自习/开黑/锻炼/午休/写作业…）

  // 社交电量：不是“今天第几条”的配额，而是角色还愿不愿意开口的生理状态。
  // 睡一觉才恢复；1.0 电量最多撑 3 次对外发送，之后触发条件自然不成立。
  const canSpeak = (state.socialEnergy != null ? state.socialEnergy : 1) >= cfg.socialEnergyCost;

  // ①'' 半夜醒着（被噩梦吓醒/失眠）：不算白天，只允许两种主动消息——
  //      补回之前没看到的消息；或者「纠结了半天没忍住想找他」（night_wake，由 sleep.js 的犹豫流程判定，高冷/内向不会走到这）
  if (state.sleep && state.sleep.inNight && state.sleep.mode === 'awake') {
    if (state.pendingReplyCtx) return canSpeak ? { reason: 'deferred_reply' } : null;
    const nd = sleep.takeNightSend(state);
    if (!nd) return null;
    if (!canSpeak) { sleep.nightSendBlocked(state); return null; }
    return nd;
  }

  if (state.pendingReplyCtx) return canSpeak ? { reason: 'deferred_reply' } : null;     // ② 挡路的活动结束了：先回之前不能回的消息

  const now = state.mindMinutes;
  const em = state.emotion;
  const fam = familiarityFactors();
  const sat = clamp(state.satiation || 0, 0, 1);
  const sinceOut = state.timers.lastOutboundAt == null ? 1e9 : now - state.timers.lastOutboundAt;
  const sinceUser = state.timers.lastUserAt == null ? 1e9 : now - state.timers.lastUserAt;

  if (!canSpeak) return null;                                            // 社交电量不足：不是额度拦截，是没有开口的冲动
  // 满足感抬高触发门槛；刚聊完不急着又找
  const lonelyTrigger = fam.lonelinessTrigger + sat * cfg.satiationLonelinessBoost;
  const boredThreshold = fam.boredThreshold + sat * cfg.satiationBoredomBoost;
  const rateDamp = 1 - cfg.satiationRateDamp * sat;
  if (sinceUser < cfg.minGapAfterUserMin * fam.gapScale * (1 + 0.4 * sat)) return null;
  if (sinceOut < cfg.minGapMin * fam.gapScale * (1 + 0.4 * sat) * (state.unanswered >= 1 ? 1 + cfg.gapBackoff : 1)) return null;

  // ⑤ 被无视后的温和追问：每轮未回只一次；刚认识时不追问
  if ((!cfg.familiarityEffect || fam.familiarity >= cfg.followupMinFamiliarity) && state.unanswered >= 1 && state.unanswered <= 2 && !state.awaitingReply && !state.followupSent && sinceOut >= cfg.followupAfterMin) {
    return { reason: 'unanswered_followup' };
  }

  // 之后全是概率事件，没有「到点必须发」的保底：条件都满足了也可能一整天不吭声
  const damp = ignoreDamp() * rateDamp;

  // ⑥' 无聊：手头的事没意思、已经无聊到阈值以上 → 概率随时间递增想找人说话
  if (!state.awaitingReply && em.boredom >= boredThreshold && now - (state.lastBoredAt ?? -1e9) >= cfg.boredCooldownMin) {
    const pPerMin = clamp((em.boredom - boredThreshold) / 0.25, 0, 1) * cfg.boredRatePerMin * damp * fam.initiative;
    if (Math.random() < pTick(pPerMin)) return { reason: 'bored' };
  }

  // ⑦ 思念：孤独越过阈值后，随超出量概率递增
  if (em.loneliness >= lonelyTrigger) {
    const pPerMin = clamp((em.loneliness - lonelyTrigger) / 0.4, 0, 1) * cfg.longingRatePerMin * damp * fam.initiative;
    if (Math.random() < pTick(pPerMin)) return { reason: 'longing' };
  }

  // ⑧ 分享体内状态（状态突出 + 冷却）——概率低于思念，是“锦上添花”
  const share = shareEligible(envNow());
  if (share && now - (state.lastShareAt ?? -1e9) >= cfg.shareCooldownMin) {
    const shareDamp = 1 - cfg.satiationRateDamp * 0.6 * sat;
    if (share === 'sick') {
      // 感冒的抱怨：单独一个更长的冷却（7 小时）+ 更低的概率，免得一整天都在念叨「我病了」
      if (now - (state.lastSickShareAt ?? -1e9) >= 420 && Math.random() < pTick(cfg.shareChancePerMin * 0.6 * damp * shareDamp * fam.shareScale)) {
        return { reason: 'share_state', shareKey: 'sick' };
      }
    } else if (Math.random() < pTick(cfg.shareChancePerMin * damp * shareDamp * fam.shareScale)) {
      return { reason: 'share_state', shareKey: share };
    }
  }
  return null;
}

function emitProactive(decision) {
  const now = state.mindMinutes;
  const b = state.body;
  const hour = (b.clockMin % 1440) / 60;
  const snap = currentSnapshot();

  const ctx = {
    snap, hour, hourStr: snap.clock,
    sinceUserMin: state.timers.lastUserAt == null ? 9999 : now - state.timers.lastUserAt,
    sinceOutMin: state.timers.lastOutboundAt == null ? 9999 : now - state.timers.lastOutboundAt,
    unanswered: state.unanswered,
    shareKey: decision.shareKey,
    shareDrive: r3(state.shareDrive || 0),
    pendingReply: state.pendingReplyCtx || null,
    lonelinessTrigger: cfg.lonelinessTrigger,
    boredom: state.emotion.boredom,
    activityName: (currentActivity() || {}).name || '发呆',
    activityMin: state.world && state.world.blockStart != null ? ((b.clockMin % 1440) + 1440) % 1440 - state.world.blockStart : 0,
    weather: snap.weather || null,
    date: snap.date || null,
    night: decision.night || null,
  };
  // 只给动机 + 强度 + 状态；说什么由调用方自己决定
  const { motive: motiveText, urgency, source: shareSource, shareKey: shareKeyOut } = motive.describe(decision.reason, ctx);
  const speakNote = emo.appraiseBotSpoke(state.emotion, b);

  const shareDriveAt = r3(state.shareDrive || 0);        // 发出去之前攒到的分享欲（下面会清空，先留底给 meta）
  const energyBefore = state.socialEnergy != null ? state.socialEnergy : 1;
  const satBefore = state.satiation || 0;
  state.timers.lastOutboundAt = now;
  state.timers.lastProactiveAt = now;
  state.proactiveToday += 1;
  state.socialEnergy = Math.max(0, energyBefore - cfg.socialEnergyCost);
  state.satiation = clamp(satBefore + cfg.satiationGain, 0, 1);
  state.awaitingReply = true;
  state.awaitingSince = now;
  if (decision.reason === 'share_state') {
    state.lastShareAt = now; state.shareDrive = 0;   // 说出来了：内容分享欲清空，要再攒得重新看
    if (decision.shareKey === 'sick') state.lastSickShareAt = now;
  }
  if (decision.reason === 'bored') state.lastBoredAt = now;
  if (decision.reason === 'unanswered_followup') state.followupSent = true;
  if (decision.reason === 'deferred_reply' || decision.reason === 'morning_reply') {
    state.pendingReplyCtx = null;
    state.pendingBlockedReply = null;
  }
  if (decision.reason === 'night_wake') sleep.markNightSent(state);

  const snapForEvent = decision.reason === 'night_wake' ? currentSnapshot() : snap;
  const nextEventId = `evt-${String((state.seq || 0) + 1).padStart(4, '0')}`;
  // 说话任务书（mind.say.v1）：给大模型看的只有 brief；其余字段是给程序/调试用的
  const sayBrief = brief.build({
    eventId: nextEventId,
    reason: decision.reason,
    shareKey: shareKeyOut || decision.shareKey || null,
    night: decision.night || null,
    pendingReply: ctx.pendingReply || null,
    urgency,
    snap: snapForEvent,
  });

  emit({
    type: 'proactive',
    reason: decision.reason,
    motive: motiveText,
    urgency,
    brief: sayBrief,                       // ← 标准「说话任务书」（mind.say.v1）：只给大模型看这一块
    shareKey: shareKeyOut || null,         // share_state 专用：body 状态名（hungry/happy/weather…）或内容名（novel/anime/tv）
    shareSource: shareSource || null,      // body = 生理/情绪/天气；content = 小事件攒的分享欲
    detail: speakNote,
    meta: {
      sinceUserMin: Math.round(ctx.sinceUserMin),
      sinceOutMin: Math.round(ctx.sinceOutMin),
      unansweredBefore: state.unanswered,
      proactiveToday: state.proactiveToday,
      minGapMin: cfg.minGapMin,
      socialEnergyBefore: r3(energyBefore),
      socialEnergy: r3(state.socialEnergy),
      satiationBefore: r3(satBefore),
      satiation: r3(state.satiation),
      persona: PERSONA.preset,
      familiarity: r3(familiarityOf()),
      familiarityFactors: {
        initiative: r3(familiarityFactors().initiative),
        gapScale: r3(familiarityFactors().gapScale),
        shareScale: r3(familiarityFactors().shareScale),
      },
      ignoreDamp: r3(ignoreDamp()),          // 被冷落折扣（未回 0 次 = 1）
      shareDrive: shareDriveAt,              // 分享欲（0..1），内容分享时说出口前攒到的量
      night: decision.night || null,         // night_wake 专用：半夜醒来的原因 / 犹豫了多久 / 噩梦片段
    },
    state: snapForEvent,
  });
}

// ── 每个 tick ────────────────────────────────────────────────────────────────
function tick() {
  try {
    tickInner();
  } catch (e) {
    console.error('[tick error]', e && e.stack || e);
  }
}

function applyWakeSocialEnergy() {
  const q = clamp((state.sleep && state.sleep.lastNight && state.sleep.lastNight.quality != null)
    ? state.sleep.lastNight.quality : 0.85, 0.25, 1);
  const awakeEnergy = clamp(cfg.wakeEnergyBase + cfg.wakeEnergyQualityScale * q, 0, 1);
  // 午夜后到起床前可能已经夜醒/补回发过消息，这些也占当天电量
  const spent = Math.max(0, state.proactiveToday || 0) * cfg.socialEnergyCost;
  state.socialEnergy = clamp(awakeEnergy - spent, 0, 1);
}

function tickInner() {
  const b = state.body;
  state.mindMinutes += DT_MIN;

  // 0) 季节化的起床时间（天亮得早/晚）先交给生理层，再推进生理
  const envPre = envNow();
  b.wakeHour = (360 + (envPre.season.wakeShift || 0)) / 60;

  // 1) 生理推进 + 检测睡醒
  const wasSleeping = b.sleeping;
  core.tickBody(b, DT_MIN);
  const dayIdx = Math.floor(b.clockMin / 1440);
  if (dayIdx !== state.dayIndex) {
    state.dayIndex = dayIdx;
    state.proactiveToday = 0;
    b.flags = {};
    state.socialEnergy = clamp(Number(cfg.socialEnergyInitial != null ? cfg.socialEnergyInitial : 1.0), 0, 1); // 跨天先满电，允许夜醒；早晨再按昨夜睡眠质量结算
    decayFamiliarityDaily();
  }
  if (wasSleeping && !b.sleeping) handleWake();

  // 2) 小世界：到点换事件（23:30 回家睡觉 → 06:00 起床早饭 → 上学 → 上课 … → 21:20 写作业 → 自由 → 睡觉）
  tickWorld();
  state.shareDrive = Math.max(0, (state.shareDrive || 0) * Math.exp(-DT_MIN / SHARE_DRIVE_TAU_MIN));   // 分享欲自然消退
  // 满足感：发完消息拉满，白天自然衰减；社交电量只在跨天整段睡眠里恢复（避免夜醒后继续睡又把电量刷满）
  state.satiation = clamp((state.satiation || 0) * Math.exp(-DT_MIN / cfg.satiationTauMin), 0, 1);

  // 2.5) 疾病层（illness.js）：免疫 / 受寒暴露 / 每晚判定 / 感冒病程 / 症状 / 发烧 / 吃药 / 小症状事件
  {
    const cmI = ((b.clockMin % 1440) + 1440) % 1440;
    const envI = envNow();
    const actI = currentActivity();
    const actIdI = state.world ? state.world.activityId : null;
    const placeIdI = state.world ? state.world.placeId : null;
    const outdoor = !!(actIdI && (placeIdI === 'road' || (actI && actI.outdoor && actIdI !== 'hotspring')));
    illness.tick(state, {
      dtMin: DT_MIN, now: state.mindMinutes, clockMin: cmI, hour: cmI / 60,
      env: envI, dateKey: envI.date.dateKey, seasonId: envI.season.id, weather: envI.weather,
      activityId: actIdI, placeId: placeIdI, outdoor,
      sleeping: !!b.sleeping,
      inNight: !!(state.sleep && state.sleep.inNight),
      emit: (evt) => emit(Object.assign({ state: currentSnapshot() }, evt)),
    });
  }

  // 3) 情感推进 + 自理（饿了吃、渴了喝、太紧绷去泡个澡）
  //    带上：当前活动多有意思（无聊）、发出消息的等待窗口进度（慢慢失望）、超时未回的时长（继续慢慢失望）
  const waitWin = cfg.ignoreAfterMin;
  const waitingMin = state.awaitingReply && state.awaitingSince != null ? state.mindMinutes - state.awaitingSince : 0;
  const silenceMin = (!state.awaitingReply && !b.sleeping && state.unanswered >= 1 && state.timers.lastOutboundAt != null)
    ? state.mindMinutes - state.timers.lastOutboundAt : null;
  emo.tickEmotion(state.emotion, b, DT_MIN, {
    sleeping: b.sleeping,
    awaitingReply: state.awaitingReply && !b.sleeping,   // 睡着了就不算在等回复
    waitingMin,
    waitWindowMin: waitWin,
    silenceMin,
    stimulation: stimulationNow(),
    sick: clamp(b.inner.sick || 0),
  });
  selfCare();

  // 4) 等回复超时 → 「被忽略」情绪评价（睡觉也照常结算：睡着前发的消息一直没回，醒来那份失落不会消失）
  const now = state.mindMinutes;
  if (state.awaitingReply && state.awaitingSince != null && now - state.awaitingSince >= cfg.ignoreAfterMin) {
    state.awaitingReply = false;
    state.unanswered += 1;
    const desc = emo.appraiseIgnored(state.emotion, b);
    emit({
      type: 'emotion', kind: 'ignored',
      detail: `发出的消息 ${cfg.ignoreAfterMin} 分钟没等到回复 → ${desc}（累计第 ${state.unanswered} 次未回）`,
      state: currentSnapshot(),
    });
  }

  // 5) 主动消息
  const decision = decideProactive();
  if (decision) emitProactive(decision);

  // 6) 定期落盘
  saveCounter += 1;
  const every = SCALE > 1 ? 5 : 15;   // 倍速调试模式下存得勤一点
  if (saveCounter >= every) { saveCounter = 0; saveState(); }
}

// ── 重置 ─────────────────────────────────────────────────────────────────────
function resetAll() {
  state = freshState();
  try { fs.writeFileSync(EVENTS_FILE, ''); } catch { /* ignore */ }
  try { journal.clearAll(); } catch { /* ignore */ }
  saveState();
}

// ── HTTP 控制口 ──────────────────────────────────────────────────────────────
function readBody(req) {
  return new Promise((resolve) => {
    let buf = '';
    req.on('data', (c) => { buf += c; if (buf.length > 1e5) req.destroy(); });
    req.on('end', () => { try { resolve(buf ? JSON.parse(buf) : {}); } catch { resolve({}); } });
    req.on('error', () => resolve({}));
  });
}

function sendJson(res, code, obj) {
  const s = JSON.stringify(obj);
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Content-Length': Buffer.byteLength(s) });
  res.end(s);
}

const server = http.createServer(async (req, res) => {
  const u = new URL(req.url, 'http://localhost');
  try {
    if (req.method === 'POST' && u.pathname === '/user') {
      const body = await readBody(req);
      const semIn = body.semantics ?? body.verdict ?? body.analysis ?? body.meaning ?? null;
      const r = handleUserMessage(body.text ?? body.message ?? '', 'http', semIn);
      return sendJson(res, r.ok === false ? 400 : 200, r);
    }
    if (req.method === 'POST' && u.pathname === '/semantics') {
      const body = await readBody(req);
      const r = handleSemantic(body);
      return sendJson(res, r.ok === false ? 400 : 200, r);
    }
    if (req.method === 'GET' && u.pathname === '/semantics') {
      return sendJson(res, 200, Object.assign({ ok: true }, semantics.schema(), {
        appliedCount: state.semanticApplied || 0,
        last: state.lastSemantic || null,
        queued: state.pendingBlockedReply && state.pendingBlockedReply.semantics ? true : !!state.pendingSemantic,
      }));
    }
    if (req.method === 'POST' && u.pathname === '/directive') {
      const body = await readBody(req);
      const r = handleDirective(body);
      return sendJson(res, r.ok === false ? 400 : 200, r);
    }
    if (req.method === 'GET' && u.pathname === '/directives') {
      return sendJson(res, 200, {
        ok: true,
        pending: state.directives.filter((d) => d.status === 'pending').map(directiveView),
        recent: state.directives.slice(-10).map(directiveView),
      });
    }
    if (req.method === 'POST' && u.pathname === '/recall') {
      const body = await readBody(req);
      const clockMin = ((state.body.clockMin % 1440) + 1440) % 1440;
      const ctx = { todayKey: envNow().date.dateKey, nowMin: clockMin, nowClock: core.clockString(state.body.clockMin), live: currentSnapshot() };
      const r = recall.handle(body, ctx);
      return sendJson(res, r.ok === false ? 400 : 200, r);
    }
    if (req.method === 'GET' && u.pathname === '/recall') {
      return sendJson(res, 200, Object.assign({ ok: true }, recall.schema(), {
        journal: { days: journal.listDays(), firstDay: journal.firstDay(), lastDay: journal.lastDay() },
      }));
    }
    if (req.method === 'GET' && u.pathname === '/journal') {
      const d = u.searchParams.get('date') || envNow().date.dateKey;
      if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) return sendJson(res, 400, { ok: false, error: 'date 必须是 YYYY-MM-DD' });
      const day = journal.loadDay(d);
      if (!day) return sendJson(res, 404, { ok: false, error: 'no_log', date: d, days: journal.listDays() });
      return sendJson(res, 200, { ok: true, day });
    }
    if (req.method === 'POST' && u.pathname === '/reset') {
      resetAll();
      return sendJson(res, 200, { ok: true });
    }
    if (req.method === 'GET' && u.pathname === '/status') {
      const snap = currentSnapshot();
      return sendJson(res, 200, {
        ok: true,
        scale: SCALE,
        timeflow: { mode: SCALE === 1 ? 'realtime' : 'accelerated', scale: SCALE, tickMs: 1000, simMinPerTick: Number(DT_MIN.toFixed(4)) },
        mindMinutes: round1(state.mindMinutes),
        canReply: snap.canReply,          // 顶层也放一份，调用方不必往下翻
        replyBlock: snap.replyBlock,
        snapshot: snap,
        counters: {
          unanswered: state.unanswered,
          awaitingReply: state.awaitingReply,
          followupSent: state.followupSent,
          proactiveToday: state.proactiveToday,
          pendingBlockedReply: state.pendingBlockedReply ? { at: state.pendingBlockedReply.at, code: state.pendingBlockedReply.code } : null,
          pendingReply: state.pendingReplyCtx ? true : false,
          pendingDirectives: (state.directives || []).filter((d) => d.status === 'pending').length,
          world: state.world ? {
            activityId: state.world.activityId, placeId: state.world.placeId, dayType: state.world.dayType,
            until: core.clockString(state.world.blockEnd),
            dateKey: snap.date.dateKey, weekdayName: snap.date.weekdayName,
            season: snap.date.seasonName, weather: snap.weather.name,
          } : null,
          dateKey: snap.date.dateKey,
          weather: snap.weather.id,
        },
        timers: state.timers,
        profile: profile.view(PROFILE, snap.date.dateKey),   // 顶层也放一份：是谁、性别、生理期
        health: illness.view(state),                        // 顶层也放一份：感冒/症状/体温/免疫
        semantics: {                                       // 语义判定（semantics.js）：最近一次 + 生效计数
          appliedCount: state.semanticApplied || 0,
          last: state.lastSemantic || null,
          queued: state.pendingBlockedReply && state.pendingBlockedReply.semantics ? true : !!state.pendingSemantic,
        },
        persona: {
          preset: PERSONA.preset, name: PERSONA.name,
          dials: PERSONA.dials,              // 三个旋钮
          derived: PERSONA.derived,          // 旋钮推导出来的主动消息参数
          presets: Object.fromEntries(Object.entries(persona.PRESETS).map(([k, v]) => [k, { name: v.name, extroversion: v.extroversion, sensitivity: v.sensitivity, expressiveness: v.expressiveness }])),
        },
        config: cfg,
      });
    }
    if (req.method === 'GET' && u.pathname === '/events') {
      const limit = Math.max(1, Math.min(120, Number(u.searchParams.get('limit') || 20)));
      const view = u.searchParams.get('view');
      let evs = state.events.slice(-limit);
      if (view === 'brief') {
        // 只吐「说话任务书」（mind.say.v1），给调用方直接喂大模型，不带任何机器状态
        const sayBriefs = evs.filter((e) => e.type === 'proactive' && e.brief).map((e) => e.brief);
        return sendJson(res, 200, { ok: true, view: 'brief', schema: brief.SCHEMA, briefs: sayBriefs });
      }
      if (view === 'proactive') evs = evs.filter((e) => e.type === 'proactive');
      return sendJson(res, 200, { ok: true, events: evs });
    }
    if (req.method === 'GET' && u.pathname === '/stream') {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream; charset=utf-8',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive',
      });
      res.write(': connected\n\n');
      sseClients.add(res);
      req.on('close', () => sseClients.delete(res));
      return;
    }
    return sendJson(res, 404, { ok: false, error: 'not found' });
  } catch (e) {
    return sendJson(res, 500, { ok: false, error: String(e && e.message || e) });
  }
});

// ── 启动 ─────────────────────────────────────────────────────────────────────
fs.mkdirSync(OUT_DIR, { recursive: true });
journal.init({ dir: JOURNAL_DIR });
const loaded = loadState();
if (loaded) {
  state = loaded;
  // 旧存档字段补齐（从上一版升级过来时）
  if (state.pendingBlockedReply === undefined) state.pendingBlockedReply = null;
  if (state.pendingReplyCtx === undefined) state.pendingReplyCtx = state.wakeReplyCtx || null;
  if (state.world === undefined) state.world = null;
  if (state.plan === undefined) state.plan = null;   // 旧存档没有自主日程，下一 tick 自动初始化
  if (!Array.isArray(state.directives)) state.directives = [];   // 旧存档没有悬挂指令队列
  if (state.dirSeq == null) state.dirSeq = 0;
  if (!state.chat) state.chat = { startedAt: null, lastAt: null, count: 0 };        // 旧存档没有持续聊天窗口
  if (state.lastBoredAt === undefined) state.lastBoredAt = null;
  if (state.shareDrive == null) state.shareDrive = 0;                               // 旧存档没有分享欲
  if (state.shareSrc === undefined) state.shareSrc = null;
  if (state.lastSickShareAt === undefined) state.lastSickShareAt = null;
  if (!state.illness) state.illness = illness.createIllnessState();                 // 旧存档没有疾病层
  if (state.body && state.body.inner) {
    if (state.body.inner.sick == null) state.body.inner.sick = 0;
    if (state.body.inner.fever == null) state.body.inner.fever = 0;
  }
  if (state.emotion.boredom == null) state.emotion.boredom = 0.10;                  // 旧存档没有无聊值
  if (state.cal0 === undefined) {
    // 旧存档没有日历：补一个「今天」
    const now = new Date();
    state.cal0 = { year: now.getFullYear(), month: now.getMonth() + 1, day: now.getDate() };
  }
  if (state.weatherOverride === undefined) state.weatherOverride = null;
  if (!state.weatherSeed) state.weatherSeed = WEATHER_SEED;
  if (state.weatherState === undefined) state.weatherState = null;
  if (state.socialEnergy == null) state.socialEnergy = clamp(Number(cfg.socialEnergyInitial != null ? cfg.socialEnergyInitial : 1.0), 0, 1);
  if (state.satiation == null) state.satiation = 0;
  ensureRelationship();
  console.log(`[mind] 从存档恢复（mindMinutes=${round1(state.mindMinutes)}，时钟 ${core.clockString(state.body.clockMin)}）`);
} else {
  state = freshState();
  try { fs.writeFileSync(EVENTS_FILE, ''); } catch { /* ignore */ }
  try { journal.clearAll(); } catch { /* ignore */ }
  const env0 = envNow();
  console.log(`[mind] 全新开始，${env0.date.dateKey} ${env0.date.weekdayName}（${env0.season.name}）${env0.weather.icon}${env0.weather.name} ${env0.weather.tempC.low}~${env0.weather.tempC.high}℃，时钟 ${core.clockString(state.body.clockMin)}`);
}

// 原型仿真模式（--sim=scenario）：同步 tick，按分钟注入用户消息，输出 JSON 到 stdout
const SIM_SCENARIO = argVal('sim', '');
if (SIM_SCENARIO) {
  SIM_MODE = true;
  const days = Math.max(1, Number(argVal('days', 7)) || 7);
  const delay = Math.max(1, Number(argVal('replydelay', 3)) || 3);
  const scenario = SIM_SCENARIO;
  const pending = [];
  const addDaily = (day, minute, text) => pending.push({ at: day * 1440 + minute, text, tag: 'user' });
  for (let d = 0; d < days; d++) {
    if (scenario === 'daily_greetings' || scenario === 'daily_reply') {
      addDaily(d, 8 * 60, '早上好');
      addDaily(d, 13 * 60, '中午好');
      addDaily(d, 22 * 60, '晚安');
    } else if (scenario === 'daily_free') {
      addDaily(d, 7 * 60, '早上好');
      addDaily(d, 12 * 60, '中午好');
      addDaily(d, 18 * 60, '晚上好');
      addDaily(d, 21 * 60, '睡前来一句');
    } else if (scenario === 'dense_chat') {
      for (let m = 9 * 60; m <= 22 * 60; m += 60) addDaily(d, m, '在忙吗，聊会儿');
    } else if (scenario === 'daily_one') {
      addDaily(d, 10 * 60, '在吗');
    }
  }
  pending.sort((a, b) => a.at - b.at);
  const SIM_INTERACTIONS = [];
  let captured = 0;
  const totalMinutes = days * 1440;
  const t0 = Date.now();
  for (let cur = 1; cur <= totalMinutes; cur++) {
    tick();
    if (scenario === 'daily_reply' || scenario === 'daily_free' || scenario === 'dense_chat' || scenario === 'instant_reply' || scenario === 'slow_reply') {
      while (captured < SIM_PROACTIVE.length) {
        const p = SIM_PROACTIVE[captured++];
        const d = scenario === 'instant_reply' ? 1 : scenario === 'slow_reply' ? 10 : delay;
        pending.push({ at: cur + d, text: '收到你的消息啦', tag: 'reply:' + p.id });
      }
    }
    let acted = true;
    while (acted) {
      acted = false;
      for (let i = 0; i < pending.length; i++) {
        if (pending[i].at <= cur) {
          const s = pending.splice(i, 1)[0];
          const resp = handleUserMessage(s.text, 'sim');
          SIM_INTERACTIONS.push({ at: cur, tag: s.tag, canReply: resp && resp.canReply, queued: resp && resp.queued, ok: resp && resp.ok });
          acted = true;
          break;
        }
      }
    }
  }
  saveState();
  const simOut = {
    scenario, days,
    weatherSeed: state.weatherSeed,
    familiarityInitial: Number(cfg.familiarityInitial),
    familiarityFinal: r3(familiarityOf()),
    dailyCap: cfg.dailyCap,
    proactive: SIM_PROACTIVE.map((e) => ({
      id: e.id, simMinute: e.simMinute, clock: e.clock, dateKey: e.state && e.state.date ? e.state.date.dateKey : null,
      reason: e.reason, meta: e.meta,
    })),
    interactions: SIM_INTERACTIONS,
  };
  process.stdout.write('__SIM_RESULT__' + JSON.stringify(simOut) + '\n');
  process.exit(0);
}

// 快进模式（--ff=分钟数）：同步把 tick 连跑 N 次，不等待、不开 HTTP，跑完退出；事件照常写 events.jsonl
if (FF_MIN > 0) {
  const n = Math.max(1, Math.floor(FF_MIN / DT_MIN));
  const t0 = Date.now();
  for (let i = 0; i < n; i++) tick();
  saveState();
  const envEnd = envNow();
  console.log(`[mind] 快进完成：${n} ticks × ${round1(DT_MIN)} 分钟 = ${round1(state.mindMinutes)} 分钟（${round1(state.mindMinutes / 1440)} 天），到 ${envEnd.date.dateKey} ${envEnd.date.weekdayName} ${core.clockString(state.body.clockMin)}，耗时 ${((Date.now() - t0) / 1000).toFixed(1)}s，事件写入 ${EVENTS_FILE}`);
  process.exit(0);
}

server.on('error', (e) => console.error('[http]', e.message));
server.listen(PORT, '127.0.0.1', () => {
  console.log(`[mind] HTTP 控制口：http://127.0.0.1:${PORT}  （POST /user 说话，GET /status 看状态，GET /events 看事件，GET /stream 实时流）`);
});
console.log(`[mind] 时间倍速 ×${SCALE}（1 现实秒 = ${round1(SCALE)} 秒心智时间），事件写入 ${EVENTS_FILE}`);
console.log(`[mind] 人设：${PERSONA.name}（${PERSONA.preset}） 外向 ${PERSONA.dials.extroversion} / 敏感 ${PERSONA.dials.sensitivity} / 表达 ${PERSONA.dials.expressiveness} → 每日上限 ${cfg.dailyCap}，最小间隔 ${cfg.minGapMin} 分，被冷落后折扣起算于未回 ${cfg.retreatAfterUnanswered} 次`);

// 交互式终端：敲一行字就是“用户说话”
if (process.stdin.isTTY) {
  const rl = readline.createInterface({ input: process.stdin });
  rl.on('line', (line) => {
    const t = line.trim();
    if (!t) return;
    if (t === '/status') { console.log(JSON.stringify(currentSnapshot(), null, 2)); return; }
    if (t === '/reset') { resetAll(); console.log('[mind] 已重置'); return; }
    handleUserMessage(t, 'stdin');   // 事件流里会带上 canReply / 情绪反应
  });
}

setInterval(tick, TICK_MS);
saveState();