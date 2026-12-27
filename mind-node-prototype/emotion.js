'use strict';

/**
 * emotion.js —— 情感系统（在生理 / 激素之上的一层社交情绪）
 *
 * 和生理层的分工：
 *   - 生理层（physio-core）：器官 → 分泌物池 → 需求（饿/渴/困/压力…）
 *   - 情感层（本文件）：由「和用户的关系事件」驱动的情绪变量，并反向被激素调制
 *
 * 变量（全部 0..1）：
 *   valence      效价：此刻有多开心
 *   arousal      唤醒：有多紧张 / 激动（由肾上腺素、压力、期待推起来）
 *   loneliness   孤独 / 想念：越久没收到用户消息越高（睡觉时爬得慢）
 *   security     安全感：被冷落会掉，被回应会回来，慢慢回落到基线
 *   dejection    委屈 / 失落：发出的消息没被回 → 拉高，随时间慢慢消
 *   anticipation 期待：刚发出消息时拉满，等到回复或超时落空后归零
 *   irritation   小脾气：被连续无视会冒出来，慢慢消
 *   boredom      无聊：正在做的事情没意思就慢慢涨（由 daemon 传入当前活动的 stimulation），
 *                用户来消息 / 干有意思的事就消；涨过阈值会触发 bored 主动消息
 *
 * 两个窗口：
 *   发出消息的等待窗口（ctx.awaitingReply + waitingMin / waitWindowMin）：
 *     等得越久，期待一点点落、委屈一点点涨、安全感一点点掉（慢慢失望，不是到点才一次性受伤）；
 *     窗口过了还没回（ctx.silenceMin），委屈继续随时间慢慢加深。
 *   持续聊天窗口（opts.chatCount，由 daemon 维护同一会话里第几条）：
 *     同一个窗口里连续聊，每条消息的开心加成按 1/(1+0.3*(count-1)) 递减，聊久了也不会把开心刷爆。
 *
 * 评价事件（appraisal）：
 *   applyUserMessage   用户主动来说话        → 孤独骤降、催产素/多巴胺↑（连续聊会递减）
 *   appraiseBotSpoke   自己发出一条消息      → 期待拉高
 *   appraiseIgnored    发出去超时没回        → 委屈↑ 安全感↓ 小脾气↑ 期待落空
 *   appraiseUserReplied 等到了回复（之前被无视过）→ 委屈消散、开心/安心↑
 *   appraiseWake       睡醒                   → 情绪回一点，精神恢复
 */

const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const toward = (v, target, dt, tau) => v + (target - v) * (1 - Math.exp(-dt / Math.max(1e-6, tau)));

function createEmotion() {
  return {
    valence: 0.58,
    arousal: 0.30,
    loneliness: 0.15,
    security: 0.62,
    dejection: 0.0,
    anticipation: 0.10,
    irritation: 0.0,
    boredom: 0.10,
  };
}

/**
 * 每分钟（心智时间）推进一步
 * @param {Object} e   emotion 对象（原地修改）
 * @param {Object} body physio-core 的 body
 * @param {number} dtMin 推进的心智分钟
 * @param {{sleeping?:boolean, awaitingReply?:boolean, waitingMin?:number, waitWindowMin?:number,
 *          silenceMin?:number|null, stimulation?:number}} ctx
 *   stimulation   0..1：当前活动多有意思（游戏/开黑/上课高，发呆/空歇着低），决定无聊涨还是消
 *   waitingMin    已经等了多久回复（发出消息的等待窗口内）
 *   silenceMin    窗口已过、还没回：距上一条发出的分钟数（不在窗口里也继续慢慢失望）
 */
function tickEmotion(e, body, dtMin, ctx = {}) {
  const S = body.secretions, N = body.inner;
  const sleeping = !!ctx.sleeping;
  const stim = clamp(ctx.stimulation == null ? 0.5 : ctx.stimulation);
  if (e.boredom == null) e.boredom = 0.10;

  // 无聊：手头的事没意思就慢慢涨，有意思就很快消；睡觉清空
  if (sleeping) e.boredom = toward(e.boredom, 0, dtMin, 30);
  else {
    const boredTarget = clamp(0.82 - 0.78 * stim, 0.04, 0.85);
    e.boredom = toward(e.boredom, boredTarget, dtMin, boredTarget > e.boredom ? 25 : 14);
  }

  // 孤独 / 想念：只要没人说话就会一直慢慢涨（睡觉时 tau 放大，涨得慢）
  e.loneliness = toward(e.loneliness, 0.95, dtMin, sleeping ? 480 : 200);

  // 被冷落（委屈 / 小脾气）：默认慢慢消（睡觉时消得慢，气不会一觉全忘）；下面两种情况会把它顶起来
  let dejTarget = 0, dejTau = sleeping ? 480 : 110;
  let irrTarget = 0, irrTau = sleeping ? 480 : 220;

  // 安全感：默认慢慢回到基线 0.62（等回复 / 被无视时回得慢、且目标更低）
  let securityTarget = 0.62, securityTau = sleeping ? 900 : 540;
  const win = Math.max(1, ctx.waitWindowMin || 45);

  if (!sleeping && ctx.awaitingReply) {
    // ① 发出消息的等待窗口：期待先拉高、随等待一点点落；委屈只涨不落（带着上一轮的气等）；安全感一点点掉
    const prog = clamp((ctx.waitingMin || 0) / win);
    e.anticipation = toward(e.anticipation, 0.80 - 0.45 * prog, dtMin, 6);
    dejTarget = Math.max(e.dejection, 0.32 * prog); dejTau = 8;
    securityTarget = 0.62 - 0.16 * prog; securityTau = 90;
  } else if (!sleeping && ctx.silenceMin != null && ctx.silenceMin > 0) {
    // ② 窗口过了还没回：失望继续慢慢加深（从 0.42 起，几个小时里一点点爬到 0.80）
    const over = Math.max(0, ctx.silenceMin - win);
    dejTarget = clamp(0.42 + (over / 180) * 0.38, 0, 0.82); dejTau = 100;
    irrTarget = clamp((over / 300) * 0.35, 0, 0.35); irrTau = 180;
    e.anticipation = toward(e.anticipation, 0.05, dtMin, 25);
    securityTarget = 0.62 - 0.22 * clamp(over / 300); securityTau = 240;
  } else {
    e.anticipation = toward(e.anticipation, 0.06, dtMin, 25);
  }
  // 生病（ctx.sick 0..1，来自 illness.js）：人更脆弱、更容易委屈/烦躁一点，安全感低一点
  const sick = clamp(ctx.sick == null ? 0 : ctx.sick);
  if (sick > 0) {
    dejTarget = Math.max(dejTarget, 0.09 * sick);
    irrTarget = Math.max(irrTarget, 0.14 * sick);
    securityTarget = securityTarget - 0.07 * sick;
  }
  e.dejection = toward(e.dejection, dejTarget, dtMin, dejTau);
  e.irritation = toward(e.irritation, irrTarget, dtMin, irrTau);
  e.security = toward(e.security, securityTarget, dtMin, securityTau);

  // 唤醒度
  const arousalTarget = clamp(0.20 + S.adrenaline * 0.42 + N.stress * 0.15 + e.anticipation * 0.25 + e.irritation * 0.15 + e.dejection * 0.08 + sick * 0.05);
  e.arousal = toward(e.arousal, arousalTarget, dtMin, 6);

  // 效价：激素 + 社交情绪一起决定（无聊也拉低一点）
  const valenceTarget = clamp(
    0.50 + 0.16 * (S.dopamine - 0.5) + 0.12 * (S.serotonin - 0.5) + 0.12 * (S.oxytocin - 0.45)
    - 0.22 * (S.cortisol - 0.25) - 0.32 * e.dejection - 0.14 * e.loneliness
    + 0.10 * (e.security - 0.5) - 0.18 * e.irritation - 0.12 * e.boredom - 0.12 * sick,
  );
  e.valence = toward(e.valence, valenceTarget, dtMin, 20);
}

// ── 事件评价 ─────────────────────────────────────────────────────────────────
// 每个函数返回一句中文描述，写进事件的 reasonText / detail 里
// opts.chatCount：这是当前「持续聊天窗口」里的第几条用户消息（第 1 条 = 1），
// 同一窗口里连续聊，开心类加成按 1/(1+0.3*(count-1)) 递减（下限 0.2），聊久了不会刷爆。

function chatScale(opts) {
  const n = Math.max(1, Number(opts && opts.chatCount) || 1);
  return Math.max(0.2, 1 / (1 + 0.3 * (n - 1)));
}
// 聊天带来的催产素 / 多巴胺有天花板：连续聊得再久也顶到 1.10（不会冲到激素上限 1.30「爆满」）
const CHAT_CEIL = 1.10;

function appraiseUserMessage(e, body, opts = {}) {
  const S = body.secretions, N = body.inner;
  const n = Math.max(1, Number(opts.chatCount) || 1);
  // 语气不好的消息（语义判定为 neg：辱骂/威胁/责怪/敷衍）不享受「来搭话」的奖励：
  // 不消委屈/小脾气、不加催产素/多巴胺/安全感/不降压，只承认「有人说话了」孤独降一点。
  if (opts.tone === 'neg') {
    e.loneliness *= 0.5;
    if (e.boredom != null) e.boredom *= 0.4;
    return `用户来消息了${opts.causeLabel ? '（' + opts.causeLabel + '）' : ''}，但话不好听：孤独降了一点，没被哄好（不加开心/催产素/安全感，委屈小脾气也不消）`;
  }
  const k = chatScale(opts);
  e.loneliness *= 0.25;
  e.dejection *= 0.30;
  e.irritation *= 0.50;
  if (e.boredom != null) e.boredom *= 0.25;      // 有人来说话，一下子就不无聊了
  e.security = clamp(e.security + 0.10 * Math.max(0.5, k));
  e.anticipation = 0.10;
  S.oxytocin = clamp(S.oxytocin + 0.22 * k, 0, CHAT_CEIL);
  S.dopamine = clamp(S.dopamine + 0.15 * k, 0, CHAT_CEIL);
  S.serotonin = clamp(S.serotonin + 0.02 * k, 0, 1.3);
  N.stress = clamp(N.stress - 0.10);
  N.social = clamp(N.social + 0.30 * Math.max(0.4, k));
  const note = n > 1 ? `（连续聊天第 ${n} 条，开心加成 ×${k.toFixed(2)}，聊久了会递减）` : '';
  return `用户来搭话了：孤独骤降，无聊消散，催产素+${(0.22 * k).toFixed(2)}，多巴胺+${(0.15 * k).toFixed(2)}，安全感+${(0.10 * Math.max(0.5, k)).toFixed(2)}${note}`;
}

function appraiseBotSpoke(e, body) {
  e.anticipation = 0.85;
  body.secretions.oxytocin = clamp(body.secretions.oxytocin + 0.04, 0, 1.3);
  return '把话发出去了，开始期待对方的回复';
}

// 等待窗口到点仍没回：一次性补一刀（之前窗口里已经慢慢涨过委屈了，所以这一下不重）
function appraiseIgnored(e, body) {
  const S = body.secretions, N = body.inner;
  e.dejection = clamp(e.dejection + 0.18);
  e.security = clamp(e.security - 0.10);
  e.irritation = clamp(e.irritation + 0.12);
  e.anticipation = 0.02;
  S.oxytocin = clamp(S.oxytocin - 0.05);
  S.cortisol = clamp(S.cortisol + 0.04, 0, 1.3);
  N.stress = clamp(N.stress + 0.05);
  return '等待窗口到点还是没回：委屈又沉了一点（+0.18），安全感−0.10，小脾气+0.12，期待落空';
}

function appraiseUserReplied(e, body, opts = {}) {
  const S = body.secretions, N = body.inner;
  const waited = Math.max(0, Number(opts.waitedMin) || 0);
  // 等到的回复语气不好（neg）：委屈小脾气不消、安心开心不加，只承认「终于有人回了」
  if (opts.tone === 'neg') {
    e.loneliness *= 0.5;
    if (e.boredom != null) e.boredom *= 0.4;
    const wnote = waited > 0 ? `（让人等了 ${Math.round(waited)} 分钟）` : '';
    return `等到了回复${wnote}，但${opts.causeLabel ? '是' + opts.causeLabel : '语气不好'}：委屈没消，也没觉得安心`;
  }
  const k = chatScale(opts);
  const n = Math.max(1, Number(opts.chatCount) || 1);
  e.dejection *= 0.20;
  e.irritation *= 0.30;
  e.loneliness *= 0.25;
  if (e.boredom != null) e.boredom *= 0.25;
  e.security = clamp(e.security + 0.15);
  e.anticipation = 0.10;
  S.oxytocin = clamp(S.oxytocin + 0.25 * k, 0, CHAT_CEIL);
  S.dopamine = clamp(S.dopamine + 0.20 * k, 0, CHAT_CEIL);
  S.serotonin = clamp(S.serotonin + 0.03 * k, 0, 1.3);
  N.stress = clamp(N.stress - 0.12);
  N.social = clamp(N.social + 0.35 * Math.max(0.4, k));
  const wnote = waited > 0 ? `（让人等了 ${Math.round(waited)} 分钟）` : '';
  const cnote = n > 1 ? `，连续聊天第 ${n} 条（开心加成 ×${k.toFixed(2)}）` : '';
  return `等到了回复${wnote}：委屈消散，安心和开心一起上来（催产素+${(0.25 * k).toFixed(2)}，多巴胺+${(0.20 * k).toFixed(2)}${cnote}）`;
}

function appraiseWake(e, body) {
  e.anticipation = 0.10;
  e.dejection *= 0.7;
  body.inner.energy = clamp(body.inner.energy + 0.1);
  return '睡醒了，精神恢复了一些';
}

// 被噩梦吓醒：急性应激（肾上腺素/皮质醇/压力↑）＋安全感/开心掉一点；吓得很重会带出一点泪
function appraiseNightmare(e, body, severity) {
  const S = body.secretions, N = body.inner;
  const k = clamp(severity == null ? 0.6 : severity, 0.2, 1);
  S.adrenaline = clamp(S.adrenaline + 0.45 * k, 0, 1.3);
  S.cortisol = clamp(S.cortisol + 0.10 * k, 0, 1.3);
  S.sweat = clamp(S.sweat + 0.20 * k, 0, 1.2);
  if (k >= 0.78) S.tears = clamp(S.tears + 0.06, 0, 1.2);
  N.stress = clamp(N.stress + 0.08 * k);
  N.threat = clamp(N.threat + 0.25 * k, 0, 1);
  e.arousal = clamp(e.arousal + 0.22 * k);
  e.security = clamp(e.security - 0.10 * k);
  e.valence = clamp(e.valence - 0.12 * k);
  return `被噩梦吓醒：肾上腺素 +${(0.45 * k).toFixed(2)}、皮质醇 +${(0.10 * k).toFixed(2)}、安全感 −${(0.10 * k).toFixed(2)}，心咚咚直跳`;
}

// 感冒了：一点烦 + 一点脆弱（小脾气、安全感微降，皮质醇略升）
function appraiseColdOnset(e, body, severity) {
  const S = body.secretions, N = body.inner;
  const k = clamp(severity == null ? 0.4 : severity, 0.1, 1);
  e.valence = clamp(e.valence - 0.08 - 0.06 * k);
  e.irritation = clamp(e.irritation + 0.08);
  e.security = clamp(e.security - 0.05);
  N.stress = clamp(N.stress + 0.05);
  S.cortisol = clamp(S.cortisol + 0.04, 0, 1.3);
  return `感冒了：有点烦、有点脆弱（效价 −${(0.08 + 0.06 * k).toFixed(2)}、小脾气 +0.08、安全感 −0.05）`;
}

// 病好了：整个人轻快起来
function appraiseColdRecovered(e, body) {
  e.valence = clamp(e.valence + 0.12);
  e.security = clamp(e.security + 0.06);
  e.irritation = clamp(e.irritation - 0.08);
  return '病好了：整个人轻快了（效价 +0.12、安全感 +0.06、小脾气 −0.08）';
}

function moodLabel(e, body) {
  const S = body.secretions;
  if (body.sleeping) return '睡着了';
  if ((body.inner.fever || 0) >= 0.45) return '发烧难受';
  if (S.tears > 0.30) return '难过';
  if (e.dejection > 0.45) return '委屈';
  if (e.irritation > 0.45) return '有点小脾气';
  if (e.loneliness > 0.65) return '想念';
  if ((e.boredom || 0) > 0.55 && e.valence < 0.7) return '无聊';
  if (e.valence >= 0.72) return '开心';
  if (e.valence >= 0.58) return '平静';
  if (e.valence >= 0.42) return '有点低落';
  return '低落';
}

function snapshotEmotion(e) {
  return {
    valence: round3(e.valence),
    arousal: round3(e.arousal),
    loneliness: round3(e.loneliness),
    security: round3(e.security),
    dejection: round3(e.dejection),
    anticipation: round3(e.anticipation),
    irritation: round3(e.irritation),
    boredom: round3(e.boredom == null ? 0 : e.boredom),
  };
}

function round3(v) { return Math.round(v * 1000) / 1000; }

module.exports = {
  createEmotion, tickEmotion, moodLabel, snapshotEmotion,
  appraiseUserMessage, appraiseBotSpoke, appraiseIgnored, appraiseUserReplied, appraiseWake, appraiseNightmare,
  appraiseColdOnset, appraiseColdRecovered,
};