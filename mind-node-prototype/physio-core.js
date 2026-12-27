'use strict';

/**
 * physio-core.js —— 「器官 + 分泌物」生理模拟核心（给 2D 小镇角色用）
 *
 * 模型来源与致谢：
 *   - 内环境 / 神经调质（多巴胺、血清素、催产素、皮质醇…）框架改编自
 *     ai-companion-dashboard (MIT) 的 src/intero.mjs、src/chem.mjs、
 *     src/body.mjs（仓库见 vendor/ai-companion-dashboard）
 *   - 需求随时间衰减 / 低于阈值触发行为的做法参考 Humanoid Agents (EMNLP 2023)
 *
 * 三层结构：
 *   器官（生产者） → 分泌物池（带半衰期、饱和上限） → 需求/驱力 → 行为 & 台词
 *
 * 时间单位：游戏分钟。由插件按固定真实时间步推进（默认 1 真实秒 = 2 游戏分钟）。
 */

const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const toward = (v, target, dt, tau) => v + (target - v) * (1 - Math.exp(-dt / Math.max(1e-6, tau)));
const tauOf = (halfLifeMin) => halfLifeMin / Math.LN2;

// ── 分泌物字典：来源器官、半衰期（游戏分钟）、颜色（给前端用）──────────────
const SECRETIONS = [
  { key: 'ghrelin',    name: '饥饿素',   organ: '胃',     halfLife: 45,  color: '#f6a23c', desc: '胃空了就分泌，催你去吃饭' },
  { key: 'insulin',    name: '胰岛素',   organ: '胰岛',   halfLife: 25,  color: '#6fc7ff', desc: '进食后分泌，把血糖收进细胞和肝' },
  { key: 'adrenaline', name: '肾上腺素', organ: '肾上腺', halfLife: 15,  color: '#ff5f6d', desc: '受惊 / 紧张时飙升，心率跟着上去' },
  { key: 'cortisol',   name: '皮质醇',   organ: '肾上腺', halfLife: 300, color: '#c76bff', desc: '慢性压力激素，消得慢' },
  { key: 'dopamine',   name: '多巴胺',   organ: '脑',     halfLife: 40,  color: '#7dff9b', desc: '吃到好吃的、被夸、玩到就涨' },
  { key: 'serotonin',  name: '血清素',   organ: '脑',     halfLife: 600, color: '#ffe066', desc: '情绪基线，低了就低落' },
  { key: 'oxytocin',   name: '催产素',   organ: '垂体',   halfLife: 120, color: '#ff9ecb', desc: '被摸头、被陪、聊天就涨，让人黏人' },
  { key: 'endorphin',  name: '内啡肽',   organ: '垂体',   halfLife: 60,  color: '#9be6c8', desc: '泡温泉、放松时的舒适与镇痛' },
  { key: 'melatonin',  name: '褪黑素',   organ: '松果体', halfLife: 120, color: '#8f9bff', desc: '天黑了才分泌，催困' },
  { key: 'saliva',     name: '唾液',     organ: '唾液腺', halfLife: 14,  color: '#a8e6ff', desc: '越渴分泌越少，嘴里发干' },
  { key: 'sweat',      name: '汗',       organ: '皮肤',   halfLife: 35,  color: '#b7f0ff', desc: '紧张、受惊、泡温泉时分泌' },
  { key: 'tears',      name: '泪',       organ: '泪腺',   halfLife: 10,  color: '#74b9ff', desc: '又累又难过到顶就止不住' },
];
const SEC_META = Object.fromEntries(SECRETIONS.map((s) => [s.key, s]));

// 器官面板（key 是前端展示用的，value 由分泌物的浓度反推）
function organSpecs(b) {
  const S = b.secretions, O = b.organs;
  const n = (v) => `${Math.round(clamp(v) * 100)}%`;
  return [
    { key: 'stomach',  name: '胃',     state: `饱腹 ${n(O.stomach.fullness)}`, value: O.stomach.fullness,      secretes: ['ghrelin'] },
    { key: 'blood',    name: '血液',   state: `血糖 ${n(O.blood.glucose)} · 水合 ${n(O.blood.hydration)}`, value: O.blood.glucose, secretes: [] },
    { key: 'liver',    name: '肝',     state: `糖原 ${n(O.liver.glycogen)}`, value: O.liver.glycogen,        secretes: [] },
    { key: 'pancreas', name: '胰腺',   state: `胰岛素 ${n(S.insulin)}`, value: S.insulin,                    secretes: ['insulin'] },
    { key: 'adrenal',  name: '肾上腺', state: `应激 ${n(S.adrenaline * 0.55 + S.cortisol * 0.45)}`, value: S.adrenaline * 0.55 + S.cortisol * 0.45, secretes: ['adrenaline', 'cortisol'] },
    { key: 'thyroid',  name: '甲状腺', state: `代谢 ×${(0.5 + O.thyroid.rate).toFixed(2)}`, value: O.thyroid.rate, secretes: [] },
    { key: 'brain',    name: '脑',     state: `多巴胺 ${n(S.dopamine)} · 血清素 ${n(S.serotonin)}`, value: S.dopamine, secretes: ['dopamine', 'serotonin'] },
    { key: 'pituitary',name: '垂体',   state: `催产素 ${n(S.oxytocin)} · 内啡肽 ${n(S.endorphin)}`, value: (S.oxytocin + S.endorphin) / 2, secretes: ['oxytocin', 'endorphin'] },
    { key: 'pineal',   name: '松果体', state: `褪黑素 ${n(S.melatonin)}`, value: S.melatonin,                secretes: ['melatonin'] },
    { key: 'heart',    name: '心脏',   state: `${Math.round(O.heart.rate)} bpm`, value: clamp((O.heart.rate - 45) / 100), secretes: [] },
    { key: 'salivary', name: '唾液腺', state: `唾液 ${n(S.saliva)}`, value: S.saliva,                      secretes: ['saliva'] },
    { key: 'skin',     name: '皮肤',   state: `出汗 ${n(S.sweat)}`, value: S.sweat,                        secretes: ['sweat'] },
    { key: 'lacrimal', name: '泪腺',   state: `泪 ${n(S.tears)}`, value: S.tears,                          secretes: ['tears'] },
  ];
}

// ── 初始状态 ────────────────────────────────────────────────────────────────
function createBody(opts = {}) {
  const s = {
    ghrelin: 0.32, insulin: 0.15, adrenaline: 0.15, cortisol: 0.25,
    dopamine: 0.55, serotonin: 0.55, oxytocin: 0.45, endorphin: 0.35,
    melatonin: 0.08, saliva: 0.70, sweat: 0.02, tears: 0.0,
  };
  const b = {
    id: opts.id || 'npc',
    seed: opts.seed || {},
    clockMin: opts.clockMin ?? 8 * 60,     // 从早上 08:00 开始（单调递增的游戏分钟）
    sleeping: false,
    organs: {
      stomach: { fullness: 0.65 },
      liver:   { glycogen: 0.60 },
      blood:   { glucose: 0.55, hydration: 0.72 },
      thyroid: { rate: 0.50 },
      heart:   { rate: 68 },
      skin:    { wet: 0.03 },
    },
    inner: {
      energy: 0.72, fatigue: 0.28, stress: 0.22, threat: 0.08,
      pain: 0.01, social: 0.60, sleepPressure: 0.22, circ: 0.5,
      knowledge: 0.10,          // 收益/成长：学到的知识（上课/自习/写作业 +，看小说也涨一点；0~1，不会自己掉）
      sleepDebt: 0,             // 睡眠债 0..1：昨夜没睡够/睡碎了 → 白天困意涨得快、精力上限低、午睡更容易被选中；睡着时慢慢还掉
      sick: 0,                  // 生病（感冒）程度 0..1：由 illness.js 写入 → 更累、更困、压力高、心率快、胃口差
      fever: 0,                 // 发烧程度 0..1：由 illness.js 写入 → 心率快、水分流失快、更累
    },
    secretions: s,
    flags: {},       // 事件节流 / 一次性标记
    log: [],         // { t: 游戏分钟, text, level }
  };

  // 角色差异：seed 里可以给每个角色一点初始偏移，避免三个 NPC 完全同步
  const seed = b.seed || {};
  for (const [k, v] of Object.entries(seed)) {
    if (k in b.secretions) b.secretions[k] = clamp(Number(v), 0, 1.3);
    else if (k in b.inner) b.inner[k] = clamp(Number(v));
    else if (k === 'fullness') b.organs.stomach.fullness = clamp(Number(v));
  }
  return b;
}

function clockString(clockMin) {
  const m = ((Math.floor(clockMin) % 1440) + 1440) % 1440;
  return `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
}

function pushLog(b, text, level = 'info') {
  b.log.push({ t: b.clockMin, text, level });
  if (b.log.length > 80) b.log.splice(0, b.log.length - 80);
}

// 节流：同一 key 至少间隔 gapMin 游戏分钟才再记一次
function once(b, key, gapMin, fn) {
  const fk = 'once:' + key;
  const last = b.flags[fk];
  if (last === undefined || b.clockMin - last >= gapMin || b.clockMin < last) {
    b.flags[fk] = b.clockMin;
    fn();
  }
}

// ── 每步推进 ────────────────────────────────────────────────────────────────
function tickBody(b, dtMin) {
  if (!(dtMin > 0)) return;
  const O = b.organs, N = b.inner, S = b.secretions;
  const sick = clamp(N.sick || 0), fever = clamp(N.fever || 0);

  b.clockMin += dtMin;
  const hour = (b.clockMin % 1440) / 60;
  const night = hour >= 23 || hour < 6;
  N.circ = clamp(0.5 + 0.5 * Math.cos(((hour - 14) / 24) * Math.PI * 2));

  // ── 睡觉：恢复 / 醒来 ──────────────────────────────────────────────
  if (b.sleeping) {
    N.sleepPressure = clamp(N.sleepPressure - dtMin / 300);      // 约 5 游戏小时睡饱
    N.energy = toward(N.energy, clamp(0.95 - 0.14 * sick), dtMin, 60);   // 带着病睡：回得没那么满
    N.fatigue = toward(N.fatigue, clamp(0.10 + 0.10 * sick), dtMin, 60);
    N.stress = toward(N.stress, 0.14, dtMin, 100);
    N.threat = toward(N.threat, 0.05, dtMin, 40);
    N.sleepDebt = toward(N.sleepDebt || 0, 0, dtMin, 240);       // 睡着时慢慢还睡眠债
    // 起床时间之后才醒（默认 6 点，b.wakeHour 由季节给：夏 5:40 / 冬 6:30），睡饱或睡眠压力低到 0.32 以下，避免半夜睡够就爬起来
    const wakeHour = b.wakeHour == null ? 6 : b.wakeHour;
    if (hour >= wakeHour && (N.sleepPressure <= 0.08 || (hour < wakeHour + 3 && N.sleepPressure < 0.32))) {
      b.sleeping = false;
      pushLog(b, '☀️ 睡醒了：精力回满，睡眠压力清空', 'good');
    }
  } else {
    const debt = N.sleepDebt || 0;
    N.sleepPressure = clamp(N.sleepPressure + (dtMin / 1080) * (night ? 1.25 : 0.85) * (1 + 0.55 * debt + 0.30 * sick)); // 约 18 游戏小时醒透；欠睡/生病时困意涨得更快
    N.energy = toward(N.energy, clamp(0.82 - N.sleepPressure * 0.42 - N.fatigue * 0.2 - 0.16 * debt - 0.14 * sick + O.stomach.fullness * 0.06), dtMin, 120);
    N.fatigue = toward(N.fatigue, clamp(0.12 + N.sleepPressure * 0.62 + (N.energy < 0.35 ? 0.18 : 0) + 0.14 * debt + 0.16 * sick), dtMin, 120);
    N.sleepDebt = toward(debt, 0, dtMin, 420);                   // 醒着时睡眠债慢慢缓，但一整个白天缓不完
  }

  // ── 胃：排空 → 饥饿素 ─────────────────────────────────────────────
  const burn = 0.5 + O.thyroid.rate;
  O.stomach.fullness = clamp(O.stomach.fullness - (dtMin / 230) * burn * (b.sleeping ? 0.5 : 1) * (1 - 0.18 * sick));
  S.ghrelin = toward(S.ghrelin, clamp((0.06 + Math.pow(1 - O.stomach.fullness, 1.45)) * (1 - 0.22 * sick)), dtMin, tauOf(SEC_META.ghrelin.halfLife));

  // ── 血糖 / 胰岛素 / 肝糖原 ────────────────────────────────────────
  const absorb = (dtMin / 60) * 0.035 * O.stomach.fullness;
  const clear = (dtMin / 60) * S.insulin * Math.max(0, O.blood.glucose - 0.42) * 0.55;
  O.blood.glucose = clamp(O.blood.glucose + absorb - clear, 0, 1.2);
  if (O.blood.glucose < 0.40 && O.liver.glycogen > 0.01) {
    const rel = Math.min(O.liver.glycogen, (dtMin / 60) * 0.14);
    O.liver.glycogen = clamp(O.liver.glycogen - rel);
    O.blood.glucose = clamp(O.blood.glucose + rel * 0.9, 0, 1.2);
  } else if (O.blood.glucose > 0.62) {
    O.liver.glycogen = clamp(O.liver.glycogen + (dtMin / 60) * 0.06);
  }
  S.insulin = toward(S.insulin, clamp(0.12 + Math.max(0, O.blood.glucose - 0.5) * 1.9), dtMin, tauOf(SEC_META.insulin.halfLife));

  // ── 水合 → 口渴 → 唾液 ────────────────────────────────────────────
  O.blood.hydration = clamp(O.blood.hydration - (dtMin / (b.sleeping ? 1900 : 950)) * (1 + 0.7 * fever));
  const thirst = clamp(1 - O.blood.hydration);
  S.saliva = toward(S.saliva, clamp(0.82 - thirst * 0.78), dtMin, tauOf(SEC_META.saliva.halfLife));

  const hunger = clamp(0.55 * (1 - O.stomach.fullness) + 0.5 * S.ghrelin);

  // ── 压力 / 威胁 / 疼痛 ────────────────────────────────────────────
  const stressTarget = clamp(
    0.15 + N.sleepPressure * 0.16 + thirst * 0.12 + Math.max(0, hunger - 0.6) * 0.3 +
    (N.social < 0.3 ? (0.3 - N.social) * 0.4 : 0) + (O.blood.glucose < 0.36 ? 0.10 : 0) + (N.sleepDebt || 0) * 0.06
    + sick * 0.07 + fever * 0.05,
  );
  N.stress = toward(N.stress, stressTarget, dtMin, 150);
  N.threat = toward(N.threat, 0.07, dtMin, 50);
  N.pain = toward(N.pain, 0.01, dtMin, 90);

  // 社交：没人说话会慢慢掉
  if (!b.sleeping) N.social = clamp(N.social - (dtMin / 2880) * (night ? 0.5 : 1));   // 醒着约 48 小时才会从满跌到 0（社交活动现在能补回来）

  // ── 内分泌：压力 / 威胁 → 肾上腺素、皮质醇 ────────────────────────
  S.adrenaline = toward(S.adrenaline, clamp(0.15 + N.threat * 0.8 + N.stress * 0.22 + N.pain * 0.5), dtMin, tauOf(SEC_META.adrenaline.halfLife));
  S.cortisol = toward(S.cortisol, clamp(0.18 + N.stress * 0.55 + N.threat * 0.22 + N.pain * 0.2 + (N.energy < 0.3 ? 0.06 : 0) + sick * 0.05), dtMin, tauOf(SEC_META.cortisol.halfLife));

  // ── 奖赏 / 情绪基线 ───────────────────────────────────────────────
  S.dopamine = toward(S.dopamine, clamp(0.42 + (0.5 - N.stress) * 0.12 + O.stomach.fullness * 0.08), dtMin, tauOf(SEC_META.dopamine.halfLife));
  S.serotonin = toward(S.serotonin, clamp(0.50 + (0.5 - N.stress) * 0.22 + (N.social - 0.5) * 0.18 + (night ? -0.04 : 0.03)), dtMin, tauOf(SEC_META.serotonin.halfLife));
  S.oxytocin = toward(S.oxytocin, clamp(0.40 + Math.max(0, N.social - 0.35) * 0.5), dtMin, tauOf(SEC_META.oxytocin.halfLife));
  S.endorphin = toward(S.endorphin, clamp(0.30 + (0.5 - N.stress) * 0.22), dtMin, tauOf(SEC_META.endorphin.halfLife));

  // ── 松果体：褪黑素（晚上 / 睡觉时分泌）───────────────────────────
  S.melatonin = toward(S.melatonin, (night || b.sleeping) ? 0.80 : 0.04, dtMin, b.sleeping ? 40 : tauOf(SEC_META.melatonin.halfLife));

  // ── 皮肤：汗；泪腺：泪 ────────────────────────────────────────────
  const sweatTarget = clamp(0.03 + Math.max(0, N.stress - 0.45) * 0.9 + Math.max(0, S.adrenaline - 0.5) * 0.4);
  S.sweat = toward(S.sweat, sweatTarget, dtMin, tauOf(SEC_META.sweat.halfLife));
  O.skin.wet = S.sweat;
  const cryTarget = (N.stress > 0.72 && S.serotonin < 0.36) ? clamp(0.5 + (N.stress - 0.72) * 1.5) : 0;
  S.tears = toward(S.tears, cryTarget, dtMin, tauOf(SEC_META.tears.halfLife));

  // ── 甲状腺：代谢率慢慢漂 ──────────────────────────────────────────
  O.thyroid.rate = toward(O.thyroid.rate, clamp(0.5 + (S.adrenaline - 0.2) * 0.12, 0.35, 0.70), dtMin, 300);

  // ── 心脏：心率（展示用）───────────────────────────────────────────
  const hrTarget = clamp(66 + S.adrenaline * 55 + S.cortisol * 10 + N.stress * 10 + fever * 15 - (b.sleeping ? 12 : 0), 48, 150);
  O.heart.rate = toward(O.heart.rate, hrTarget, dtMin, 4);

  // ── 关键事件提示（节流，别刷屏）───────────────────────────────────
  if (!b.sleeping) {
    if (hunger >= 0.66) once(b, 'hungry', 180, () => pushLog(b, '🟠 胃空了：饥饿素上升，肚子咕咕叫', 'warn'));
    if (hunger >= 0.90) once(b, 'starve', 120, () => pushLog(b, '🔴 饿过头了：血糖偏低、开始冒虚汗', 'bad'));
    if (thirst >= 0.55) once(b, 'thirsty', 180, () => pushLog(b, '🟠 口渴：唾液分泌变少，嘴巴发干', 'warn'));
    if (S.melatonin >= 0.45 && N.sleepPressure >= 0.62) once(b, 'sleepy', 240, () => pushLog(b, '🟣 褪黑素上来了：困', 'info'));
    if (S.tears >= 0.35) once(b, 'cry', 120, () => pushLog(b, '💧 又累又难过到顶：泪腺止不住，哭了', 'bad'));
    if (O.blood.glucose < 0.34) once(b, 'hypo', 120, () => pushLog(b, '⚠️ 低血糖：心慌、手抖、烦躁', 'bad'));
  }
}

// ── 外部刺激（玩家 / 行为触发）──────────────────────────────────────────────
// 返回一句给日志/前端看的短说明
function applyStimulus(b, kind) {
  const O = b.organs, N = b.inner, S = b.secretions;
  switch (kind) {
    case 'eat':
      O.stomach.fullness = clamp(O.stomach.fullness + 0.80);
      O.blood.glucose = clamp(O.blood.glucose + 0.16, 0, 1.2);
      S.insulin = clamp(S.insulin + 0.28, 0, 1.3);
      S.ghrelin = clamp(S.ghrelin - 0.45);
      S.dopamine = clamp(S.dopamine + 0.10, 0, 1.3);
      S.saliva = clamp(S.saliva + 0.12, 0, 1.2);
      N.stress = clamp(N.stress - 0.08);
      pushLog(b, '🍜 进食：胃被填满，血糖上升，胰岛素开始分泌', 'good');
      return '🍜 吃了一碗面';
    case 'snack':
      O.blood.glucose = clamp(O.blood.glucose + 0.22, 0, 1.2);
      S.insulin = clamp(S.insulin + 0.30, 0, 1.3);
      S.dopamine = clamp(S.dopamine + 0.22, 0, 1.3);
      S.oxytocin = clamp(S.oxytocin + 0.05, 0, 1.3);
      pushLog(b, '🍰 吃了甜点：血糖和胰岛素一起冲上去，多巴胺 +', 'good');
      return '🍰 吃了块点心';
    case 'water':
      O.blood.hydration = clamp(O.blood.hydration + 0.45);
      S.saliva = clamp(S.saliva + 0.25, 0, 1.2);
      pushLog(b, '💧 喝了水：血容量回升，唾液腺重新开工', 'good');
      return '💧 喝了一杯水';
    case 'comfort':
      S.oxytocin = clamp(S.oxytocin + 0.30, 0, 1.3);
      S.cortisol = clamp(S.cortisol - 0.25);
      S.serotonin = clamp(S.serotonin + 0.08, 0, 1.3);
      S.dopamine = clamp(S.dopamine + 0.05, 0, 1.3);
      N.stress = clamp(N.stress - 0.30);
      N.threat = clamp(N.threat - 0.20);
      pushLog(b, '🤚 被摸了摸头：催产素上来，皮质醇往下掉', 'good');
      return '🤚 被摸了摸头';
    case 'play':
      S.dopamine = clamp(S.dopamine + 0.28, 0, 1.3);
      S.endorphin = clamp(S.endorphin + 0.22, 0, 1.3);
      S.oxytocin = clamp(S.oxytocin + 0.16, 0, 1.3);
      N.social = clamp(N.social + 0.35);
      N.stress = clamp(N.stress - 0.08);
      N.energy = clamp(N.energy - 0.05);
      pushLog(b, '🎾 玩了一会儿：内啡肽和多巴胺都涨了', 'good');
      return '🎾 玩了一会儿';
    case 'scare':
      N.threat = clamp(N.threat + 0.65, 0, 1.5);
      S.adrenaline = clamp(S.adrenaline + 0.60, 0, 1.5);
      S.cortisol = clamp(S.cortisol + 0.15, 0, 1.3);
      N.stress = clamp(N.stress + 0.30, 0, 1.2);
      S.tears = clamp(S.tears + 0.10, 0, 1.2);
      pushLog(b, '⚡ 被吓了一跳：肾上腺素飙升，心跳加快', 'warn');
      return '⚡ 被吓了一跳';
    case 'hotspring':
      S.endorphin = clamp(S.endorphin + 0.35, 0, 1.3);
      S.cortisol = clamp(S.cortisol - 0.30);
      N.stress = clamp(N.stress - 0.35);
      S.oxytocin = clamp(S.oxytocin + 0.20, 0, 1.3);
      S.sweat = clamp(S.sweat + 0.45, 0, 1.2);
      S.dopamine = clamp(S.dopamine + 0.10, 0, 1.3);
      pushLog(b, '♨️ 泡了温泉：内啡肽上来，皮质醇被压下去，出了一身汗', 'good');
      return '♨️ 泡了温泉';
    case 'sleep':
      if (!b.sleeping) {
        b.sleeping = true;
        pushLog(b, '😴 躺下了：开始睡觉', 'info');
      }
      return '😴 躺下睡觉';
    case 'wake':
      b.sleeping = false;
      pushLog(b, '⏰ 被叫醒了', 'info');
      return '⏰ 醒来';
    default:
      return '';
  }
}

// ── 派生需求 / 情绪 ─────────────────────────────────────────────────────────
function derive(b) {
  const O = b.organs, N = b.inner, S = b.secretions;
  const hunger = clamp(0.55 * (1 - O.stomach.fullness) + 0.50 * S.ghrelin);
  const thirst = clamp(1 - O.blood.hydration);
  const sleepiness = clamp(N.sleepPressure * 0.72 + S.melatonin * 0.38);
  const stress = clamp(N.stress);
  const socialNeed = clamp(1 - N.social);
  const energy = clamp(N.energy);
  const knowledge = clamp(N.knowledge == null ? 0 : N.knowledge);
  const mood = clamp(
    0.5 + 0.22 * (S.dopamine - 0.5) + 0.20 * (S.serotonin - 0.5) + 0.14 * (S.oxytocin - 0.45) - 0.25 * (S.cortisol - 0.25),
  );

  let moodLabel = '平静';
  if (mood >= 0.72) moodLabel = '开心';
  else if (mood >= 0.60) moodLabel = '不错';
  else if (mood >= 0.44) moodLabel = '平静';
  else if (mood >= 0.32) moodLabel = '有点低落';
  else moodLabel = '低落';
  if (S.tears > 0.30) moodLabel = '在哭';
  else if (sleepiness > 0.72) moodLabel = '困倦';
  else if (stress > 0.62) moodLabel = '烦躁';
  else if (hunger > 0.62) moodLabel = '饿得慌';
  if ((N.fever || 0) >= 0.45) moodLabel = '发烧难受';
  else if ((N.sick || 0) >= 0.52) moodLabel = '感冒难受';

  const hour = (b.clockMin % 1440) / 60;
  return {
    hunger, thirst, sleepiness, stress, socialNeed, energy, mood, moodLabel,
    knowledge,
    sick: clamp(N.sick || 0),
    fever: clamp(N.fever || 0),
    sleepPressure: N.sleepPressure,
    heartRate: Math.round(O.heart.rate),
    clock: clockString(b.clockMin),
    night: hour >= 23 || hour < 6,
    sleeping: b.sleeping,
  };
}

// 角色此刻最想说的话（没词时返回 null，调用方用自己的闲聊语料）
const sayRnd = (arr) => arr[Math.floor(Math.random() * arr.length)];
function speak(b) {
  if (b.sleeping) return null;
  const d = derive(b), S = b.secretions;
  if (S.tears > 0.30) return sayRnd(['呜……有点绷不住了……', '……别看我，我只是有点累。']);
  if (d.hunger > 0.72) return sayRnd(['好饿……肚子一直在咕咕叫。', '胃里空空的，走路都没力气……']);
  if (d.sleepiness > 0.72) return sayRnd(['困死了，眼皮好沉……', '哈啊——（打了个大哈欠）']);
  if (d.stress > 0.60) return sayRnd(['心里乱糟糟的，想找个地方静一静。', '总觉得心里悬着点什么……']);
  if (d.thirst > 0.55) return sayRnd(['嘴巴好干，得喝口水了。', '嗓子冒烟了……']);
  if (S.dopamine > 0.68) return sayRnd(['感觉今天做什么都带劲！', '心情不错，想四处逛逛～']);
  if (S.oxytocin > 0.68) return sayRnd(['今天有人陪着，心里暖暖的～', '和大家在一起真好。']);
  if (S.cortisol > 0.55) return sayRnd(['最近好像一直绷着，慢慢缓一缓吧。', '肩膀好紧，得放松一下。']);
  if (S.serotonin < 0.34) return sayRnd(['今天说不上来为什么有点提不起劲……', '唉……有点丧。']);
  return null;
}

// 给 API / 前端面板用的完整快照
function summarize(b) {
  const d = derive(b);
  return {
    id: b.id,
    ...d,
    organs: organSpecs(b).map((o) => ({ ...o, value: Number(clamp(o.value).toFixed(3)) })),
    secretions: SECRETIONS.map((m) => ({
      key: m.key, name: m.name, organ: m.organ, color: m.color, desc: m.desc,
      value: Number(clamp(b.secretions[m.key], 0, 1.2).toFixed(3)),
    })),
    log: b.log.slice(-28).reverse().map((e) => ({ time: clockString(e.t), text: e.text, level: e.level })),
  };
}

module.exports = {
  SECRETIONS, SEC_META,
  createBody, tickBody, applyStimulus, derive, speak, summarize,
  clockString, clamp, toward,
};