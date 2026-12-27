'use strict';

/**
 * semantics.js —— 「用户这句话什么意思」的结构体与规则（纯函数，不碰状态）
 *
 * 和 directives.js 是一对：
 *   directives.js  语义 → 动作：用户让角色「立刻去吃饭/去睡觉」→ 变成一条悬挂指令；
 *   semantics.js   语义 → 情绪：用户的话是夸、是骂、是撒娇、是敷衍 → 变成对情绪/激素的加减。
 *
 * 铁律（大忌）：
 *   **大模型只准返回「原因」，而且只能从下面 CAUSES 里选一个；绝对不准返回任何数字。**
 *   开心涨多少、委屈涨多少、连续第几次要不要递减、外向/高冷要不要放大缩小——
 *   全部由引擎按 CAUSES 表 + 人设旋钮 + 连发次数自己算，大模型不掌握任何数字。
 *
 * 输入结构体（调用方 / 大模型 → 系统）：
 *   { "cause": "insult" }              // 唯一必填：从 CAUSES 里选一个；等价写法也认中文（"辱骂"）或字符串本身
 *   { "cause": "none" }                // 这句话没什么特别语气 → 中性，不额外加减
 * 允许附带（可选，不参与数值）："source": "llm" | "rules"；其他非数字字段忽略并记 warnings。
 * 出现任何数字（如 intensity: 0.9、sentiment: -1、affect: {...}）→ 直接 400 拒绝，消息不处理、情绪不动。
 *
 * 送达方式（见 daemon.js）：
 *   ① 随消息一起带：POST /user { "text": "...", "semantics": { "cause": "insult" } }
 *   ② 后补：POST /semantics { "text": "...", "semantics": { "cause": "insult" } }（大模型判完再送；消息正被卡着/在睡就先挂着）
 *   不传 = 中性 = 与以前完全一致（只有原本「用户来搭话」的基础情绪反应）。
 */

const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const r3 = (v) => Math.round(v * 1000) / 1000;

const NEUTRAL_CAUSE = 'none';
const NEUTRAL = Object.freeze({ cause: null, neutral: true, source: 'none', warnings: [] });

// 原因表 → 基准增减（引擎自己的数，只在这里出现一次）：强度 = 1 时的量
// 键 = 情绪变量 / 分泌物 / 生理内量，见 AFFECT_KEYS
// kind 决定「基础评价」怎么走：neg 的语气不好 → 不给「用户来搭话」的奖励（不消委屈、不加催产素/安全感）
const CAUSES = {
  insult:    { kind: 'neg', label: '辱骂/贬低',       d: { valence: -0.28, security: -0.10, dejection: 0.22, irritation: 0.20, stress: 0.15, cortisol: 0.12, oxytocin: -0.08, serotonin: -0.05 } },
  threat:    { kind: 'neg', label: '威胁/绝交/分手',   d: { valence: -0.30, security: -0.22, dejection: 0.28, irritation: 0.12, stress: 0.22, cortisol: 0.16, tears: 0.05 } },
  blame:     { kind: 'neg', label: '责怪/抱怨',       d: { valence: -0.12, dejection: 0.12, irritation: 0.08, stress: 0.08, security: -0.05 } },
  cold:      { kind: 'neg', label: '敷衍/冷淡',       d: { valence: -0.08, dejection: 0.08, security: -0.06, oxytocin: -0.04 } },
  tease:     { kind: 'neutral', label: '调侃/玩笑',       d: { valence: 0.03, irritation: 0.05, arousal: 0.03 } },
  apology:   { kind: 'pos', label: '道歉/哄',         d: { dejection: -0.14, irritation: -0.12, security: 0.06, oxytocin: 0.05 } },
  praise:    { kind: 'pos', label: '夸奖/认可',       d: { valence: 0.12, security: 0.08, dopamine: 0.10, oxytocin: 0.06, serotonin: 0.04 } },
  affection: { kind: 'pos', label: '示好/想念/喜欢',   d: { valence: 0.14, security: 0.12, oxytocin: 0.14, dopamine: 0.08, loneliness: -0.12, dejection: -0.08 } },
  care:      { kind: 'pos', label: '关心/心疼',       d: { valence: 0.08, security: 0.12, oxytocin: 0.12, stress: -0.10, cortisol: -0.05 } },
  thanks:    { kind: 'pos', label: '感谢',           d: { valence: 0.08, security: 0.05, oxytocin: 0.06 } },
  request:   { kind: 'neutral', label: '使唤/请求',       d: { arousal: 0.04, stress: 0.02 } },
  question:  { kind: 'neutral', label: '提问',           d: { arousal: 0.02, valence: 0.01 } },
  greeting:  { kind: 'pos', label: '打招呼',          d: { valence: 0.03 } },
  smalltalk: { kind: 'neutral', label: '闲聊',           d: { valence: 0.02, oxytocin: 0.02 } },
};
/** 引擎给这个原因定的语气大类：'neg'（不好听）/ 'pos' / 'neutral'；中性返回 null */
function tone(cause) {
  const c = CAUSES[cause];
  return c && c.kind === 'neg' ? 'neg' : null;
}
// 中文/英文别名 → cause id（大模型写中文也认）
const CAUSE_ALIASES = {
  '辱骂': 'insult', '骂': 'insult', 'abuse': 'insult', 'curse': 'insult', 'insulting': 'insult',
  '威胁': 'threat', '分手': 'threat', '绝交': 'threat',
  '责怪': 'blame', '抱怨': 'blame', 'complain': 'blame', 'criticize': 'blame',
  '敷衍': 'cold', '冷淡': 'cold', 'dismissive': 'cold',
  '调侃': 'tease', '玩笑': 'tease', 'joke': 'tease', 'teasing': 'tease',
  '道歉': 'apology', '哄': 'apology', 'apologize': 'apology', 'sorry': 'apology',
  '夸奖': 'praise', '夸': 'praise', '认可': 'praise', 'compliment': 'praise',
  '示好': 'affection', '想念': 'affection', '喜欢': 'affection', '撒娇': 'affection', 'love': 'affection', 'flirt': 'affection',
  '关心': 'care', '心疼': 'care',
  '感谢': 'thanks', '谢谢': 'thanks', 'thank': 'thanks',
  '使唤': 'request', '请求': 'request', 'ask': 'request', 'command': 'request',
  '提问': 'question', '问': 'question',
  '打招呼': 'greeting', 'hello': 'greeting', 'hi': 'greeting',
  '闲聊': 'smalltalk', '聊天': 'smalltalk', 'chat': 'smalltalk',
  // 中性
  'none': NEUTRAL_CAUSE, 'neutral': NEUTRAL_CAUSE, '无': NEUTRAL_CAUSE, '中性': NEUTRAL_CAUSE, 'n/a': NEUTRAL_CAUSE, '': NEUTRAL_CAUSE,
};
const CAUSE_KEYS = ['cause', 'act', 'action', 'reason', 'label', 'tag'];   // 允许的字段名（等价，只能给一个）

// 引擎可加减的键 → 落在哪一层（以及该层的上下限）
const AFFECT_KEYS = {
  valence:      { layer: 'emotion', max: 1,   name: '开心' },
  arousal:      { layer: 'emotion', max: 1,   name: '唤醒' },
  loneliness:   { layer: 'emotion', max: 1,   name: '孤独' },
  security:     { layer: 'emotion', max: 1,   name: '安全感' },
  dejection:    { layer: 'emotion', max: 1,   name: '委屈' },
  anticipation: { layer: 'emotion', max: 1,   name: '期待' },
  irritation:   { layer: 'emotion', max: 1,   name: '小脾气' },
  boredom:      { layer: 'emotion', max: 1,   name: '无聊' },
  oxytocin:     { layer: 'secretion', key: 'oxytocin',  max: 1.3, name: '催产素' },
  dopamine:     { layer: 'secretion', key: 'dopamine',  max: 1.3, name: '多巴胺' },
  serotonin:    { layer: 'secretion', key: 'serotonin', max: 1.3, name: '血清素' },
  cortisol:     { layer: 'secretion', key: 'cortisol',  max: 1.3, name: '皮质醇' },
  endorphin:    { layer: 'secretion', key: 'endorphin', max: 1.3, name: '内啡肽' },
  tears:        { layer: 'secretion', key: 'tears',     max: 1.3, name: '泪水' },
  stress:       { layer: 'inner', key: 'stress', max: 1, name: '压力' },
  social:       { layer: 'inner', key: 'social', max: 1, name: '社交需求' },
};

// 引擎自己的数值规则（大模型看不到、也改不了）
const RULES = {
  repeatDecay: 0.30,     // 连续多次同一个原因：× 1/(1+0.30×(连续次数−1))，最低 ×0.30（夸多了会麻木，骂多了也会麻）
  repeatFloor: 0.30,
  repeatResetMin: 30,    // 同一个原因隔了超过这么久（分钟）就不算「连发」，计数归 1（由 daemon 用世界钟判断）
  personaNeg: (S) => 0.75 + 0.5 * clamp(S, 0, 1),        // 负面效果按敏感度放大/缩小：S=0.5→1.0，高冷/外向 S=0.3→0.90，黏人 0.85→1.175
  personaPos: (E) => 0.80 + 0.4 * clamp(E, 0, 1),        // 正面效果按外向度放大/缩小：E=0.5→1.0，豆包外向 0.8→1.12，高冷 0.1→0.84
  chatDecayMin: 0.2,     // 持续聊天递减（与 emotion.js 同一公式）：第 n 条 → 1/(1+0.3(n−1))，下限 0.2
};

function pickCause(s) {
  const k = String(s == null ? '' : s).trim();
  if (!k) return { ok: true, cause: null };
  if (CAUSES[k]) return { ok: true, cause: k };
  const low = k.toLowerCase();
  if (CAUSES[low]) return { ok: true, cause: low };
  if (Object.prototype.hasOwnProperty.call(CAUSE_ALIASES, k)) return { ok: true, cause: CAUSE_ALIASES[k] === NEUTRAL_CAUSE ? null : CAUSE_ALIASES[k] };
  if (Object.prototype.hasOwnProperty.call(CAUSE_ALIASES, low)) return { ok: true, cause: CAUSE_ALIASES[low] === NEUTRAL_CAUSE ? null : CAUSE_ALIASES[low] };
  return { ok: false, error: `未知的 cause「${k}」；只能从 ${Object.keys(CAUSES).join('/')} 里选一个（或 ${NEUTRAL_CAUSE} 表示中性）` };
}

/** 递归找数字：只要结构体里出现任何数字，就违反「大模型不能返回数字」 */
function findNumber(v, path) {
  if (typeof v === 'number') return path || '(根)';
  if (Array.isArray(v)) { for (let i = 0; i < v.length; i++) { const f = findNumber(v[i], `${path}[${i}]`); if (f) return f; } return null; }
  if (v && typeof v === 'object') { for (const [k, val] of Object.entries(v)) { const f = findNumber(val, path ? `${path}.${k}` : k); if (f) return f; } return null; }
  return null;
}

/**
 * 把调用方/大模型给的结构体校验、规范成「语义判定」。
 * @param {Object|string} input { cause: "insult" } 或 "insult"；null/undefined → 中性
 * @returns {{ok:true, verdict:Object} | {ok:false, error:string}}
 */
function normalize(input) {
  if (input == null) return { ok: true, verdict: Object.assign({}, NEUTRAL) };
  if (typeof input === 'string') input = { cause: input };
  if (typeof input !== 'object' || Array.isArray(input)) {
    return { ok: false, error: 'semantics 必须是 { "cause": "..." } 这样的对象（只能选一个原因，不准带数字）' };
  }

  // 铁律：任何数字 → 直接拒绝
  const numPath = findNumber(input, '');
  if (numPath) {
    return { ok: false, error: `大模型不能返回数字（发现 ${numPath}）：数值全部由引擎掌握，只准从给定原因里选一个` };
  }

  // 找原因字段（等价字段只能给一个）
  const given = CAUSE_KEYS.filter((k) => input[k] != null);
  if (given.length > 1) {
    const vals = given.map((k) => String(input[k]).trim());
    if (new Set(vals).size > 1) return { ok: false, error: `只能选一个原因，但给了 ${given.join(' / ')} 多个不同的值` };
  }
  let rawCause = null;
  for (const k of given) { if (String(input[k]).trim() !== '') { rawCause = input[k]; break; } }

  // 其余字段：只允许非数字的附带说明；不认识或带数字的都拒绝
  const allowedExtra = new Set(['source', 'note', 'warnings']);
  for (const [k, v] of Object.entries(input)) {
    if (CAUSE_KEYS.includes(k)) continue;
    if (Array.isArray(v) || (v && typeof v === 'object')) {
      return { ok: false, error: `字段 ${k} 不允许是对象/数组（只能返回 { cause } 这种纯文本结构体）` };
    }
    if (!allowedExtra.has(k)) {
      return { ok: false, error: `不允许的字段 ${k}：结构体只接受 cause（原因），可选 source/note` };
    }
  }

  const warnings = [];
  const parsed = pickCause(rawCause);
  if (!parsed.ok) return { ok: false, error: parsed.error };
  const cause = parsed.cause;
  const note = String(input.note ?? '').replace(/\s+/g, ' ').trim().slice(0, 140);
  const source = String(input.source ?? (cause ? 'llm' : 'none')).replace(/\s+/g, ' ').trim().slice(0, 32) || 'llm';

  const verdict = { cause, neutral: cause == null, note, source, warnings };
  return { ok: true, verdict };
}

function isNeutral(v) { return !v || v.neutral === true || v.cause == null; }

/** 持续聊天递减：第 n 条 → 1/(1+0.3(n-1))，下限 0.2（和 emotion.js 的 chatScale 同一公式） */
function chatScale(opts) {
  const n = Math.max(1, Number(opts && opts.chatCount) || 1);
  return Math.max(RULES.chatDecayMin, 1 / (1 + 0.3 * (n - 1)));
}
function repeatScale(streak) {
  const n = Math.max(1, Number(streak) || 1);
  return Math.max(RULES.repeatFloor, 1 / (1 + RULES.repeatDecay * (n - 1)));
}

/**
 * 把判定换算成具体增减（纯计算，不改状态）。**全部比例由引擎算**：
 *   正面：× 持续聊天递减 × 外向度系数；负面：× 敏感度系数；两者都再 × 同一原因连发递减。
 * @param {Object} verdict normalize() 的 verdict
 * @param {{chatCount?:number, streak?:number, dials?:{extroversion?:number, sensitivity?:number}}} opts
 *   chatCount：持续聊天窗口里第几条；streak：同一个 cause 连续第几次；dials：人设旋钮
 * @returns {{deltas:Object, scales:{chat:number,repeat:number,persona:number}}}
 */
function effects(verdict, opts = {}) {
  const out = {};
  if (isNeutral(verdict)) return { deltas: out, scales: { chat: 1, repeat: 1, posPersona: 1, negPersona: 1 } };
  const def = CAUSES[verdict.cause];
  if (!def) return { deltas: out, scales: { chat: 1, repeat: 1, posPersona: 1, negPersona: 1 } };
  const dials = opts.dials || {};
  const E = dials.extroversion == null ? 0.5 : dials.extroversion;
  const S = dials.sensitivity == null ? 0.5 : dials.sensitivity;
  const cs = chatScale(opts);
  const chatFactor = 0.35 + 0.65 * cs;          // 连聊第 1 条 = 1；第 10 条 ≈ 0.41
  const rs = repeatScale(opts.streak);
  const posP = RULES.personaPos(E);
  const negP = RULES.personaNeg(S);
  for (const [k, v] of Object.entries(def.d)) {
    const mul = v > 0 ? chatFactor * posP * rs : negP * rs;
    out[k] = r3(v * mul);
  }
  return { deltas: out, scales: { chat: r3(chatFactor), repeat: r3(rs), posPersona: r3(posP), negPersona: r3(negP) } };
}

/**
 * 把语义判定应用到情绪 / 生化 / 生理上（原地改 emotion 与 body）。
 * @param {Object} e  state.emotion
 * @param {Object} body state.body（physio-core）
 * @param {Object} verdict normalize() 的 verdict
 * @param {{chatCount?:number, streak?:number, dials?:Object}} opts 见 effects()
 * @returns {{applied:boolean, desc:string, deltas:Object, scales:Object}}
 */
function applyVerdict(e, body, verdict, opts = {}) {
  if (isNeutral(verdict)) return { applied: false, desc: '', deltas: {}, scales: null };
  const def = CAUSES[verdict.cause];
  if (!def) return { applied: false, desc: '', deltas: {}, scales: null };
  const { deltas, scales } = effects(verdict, opts);
  const S = body.secretions, N = body.inner;

  for (const [key, dv] of Object.entries(deltas)) {
    const kd = AFFECT_KEYS[key];
    if (!kd) continue;
    if (kd.layer === 'emotion') e[key] = clamp((e[key] == null ? 0 : e[key]) + dv, 0, kd.max);
    else if (kd.layer === 'secretion') S[kd.key] = clamp(S[kd.key] + dv, 0, kd.max);
    else N[kd.key] = clamp(N[kd.key] + dv, 0, kd.max);
  }

  const streak = Math.max(1, Number(opts.streak) || 1);
  const parts = Object.entries(deltas).filter(([, v]) => Math.abs(v) >= 0.005)
    .sort((a, b) => Math.abs(b[1]) - Math.abs(a[1]))
    .map(([key, v]) => `${AFFECT_KEYS[key].name}${v > 0 ? ' +' : ' −'}${Math.abs(v).toFixed(2)}`);
  const noteTxt = verdict.note ? `（${verdict.note}）` : '';
  const repeatTxt = streak > 1 ? `，同一原因连续第 ${streak} 次，力度 ×${scales.repeat}` : '';
  const desc = `听懂语气了：「${def.label}」${repeatTxt}｜${parts.join('、') || '无额外增减'}${noteTxt}`;
  return { applied: true, desc, deltas, scales };
}

/** 对外展示（事件 / 接口返回用）——只展示原因，不展示任何「模型给的数字」 */
function view(verdict) {
  if (!verdict) return null;
  const cause = verdict.cause || null;
  return {
    neutral: cause == null,
    cause,
    label: cause && CAUSES[cause] ? CAUSES[cause].label : '中性',
    note: verdict.note || '',
    source: verdict.source || 'llm',
    warnings: (verdict.warnings || []).slice(),
  };
}

/** 给调用方/大模型看的说明书（GET /semantics） */
function schema() {
  return {
    rule: '大模型只准返回 { "cause": "原因id" }，必须从 causes 里选一个（或 none 表示没什么特别语气）；禁止返回任何数字/强度/分数/增量，所有数值由引擎按表 + 人设旋钮 + 连发递减自己算',
    struct: { cause: `必填，从 ${Object.keys(CAUSES).join(' / ')} 里选一个，或 ${NEUTRAL_CAUSE}（中性）`, source: '可选：llm | rules', note: '可选：一句纯文字说明（不参与数值）' },
    causes: Object.fromEntries(Object.entries(CAUSES).map(([k, v]) => [k, v.label])),
    neutral: NEUTRAL_CAUSE,
    engineRules: {
      repeatDecay: '同一个 cause 连续第 n 次：× max(0.30, 1/(1+0.30×(n−1)))，夸多了会麻、骂多了也会麻；隔超过 30 分钟或换了原因就重新计数',
      tone: 'neg 类原因（insult/threat/blame/cold）不享受「用户来搭话」的基础奖励：不消委屈/小脾气、不加催产素/多巴胺/安全感、不降压，只让孤独降一点',
      chatDecay: '正面效果 × (0.35 + 0.65×chatScale)，chatScale = max(0.2, 1/(1+0.3×(条数−1)))；负面不打折',
      persona: '正面 × (0.80 + 0.4×外向度)，负面 × (0.75 + 0.5×敏感度)',
      tables: '基准增减表在 semantics.js 的 CAUSES，只属于引擎',
    },
    example: { cause: 'insult' },
    rejectedExamples: [{ intensity: 0.9, cause: 'insult' }, { cause: 'insult', sentiment: -0.8 }, { cause: 'insult', affect: { tears: 0.2 } }],
    defaultWhenAbsent: '不带 semantics 字段 / 不调用 POST /semantics = 中性，只有原本「用户来搭话」的基础情绪反应',
  };
}

module.exports = { CAUSES, AFFECT_KEYS, RULES, NEUTRAL, NEUTRAL_CAUSE, normalize, isNeutral, effects, applyVerdict, chatScale, repeatScale, view, schema, tone };