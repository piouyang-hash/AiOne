'use strict';

/**
 * persona.js —— 人设旋钮：把「性格」翻译成主动消息的数值
 *
 * 设计思路（三个旋钮不是同一条线的倍数，各管一味，互不重叠）：
 *
 *   ① extroversion  外向度 0..1 —— 管「伸手的频率和力度」
 *        越外向：孤独/无聊的阈值越低（更容易想起对方）、触发速率越高、
 *        两次开口的间隔越短、每天条数上限越高、被忽略后的追问来得越早。
 *      内向的人不是「话少的外向人」，而是阈值高、节奏慢、上限低：
 *        一个人待着更久也不觉得难受，所以同样冷落 7 天，内向者更早缩到 1 条/天、
 *        之后也更容易一整天一条都不发；外向者还会时不时有思念和无聊冒出来。
 *      注意：没有「每天至少一条」的保底——所有触发都是概率事件，
 *        条件都满足也可能一整天不发（30~40% 的空天在冷落/忙人口径下是正常的）。
 *
 *   ② sensitivity   敏感度 0..1 —— 管「被冷落之后怎么缩」
 *        越高：越快把没回当成「被无视」（等待窗口短）、被无视一次后
 *        最小间隔成倍拉长（1 + 2S 倍）、玻璃心（S≥0.7）被无视一次就缩到「每天最多 1 条」
 *        （S<0.7 要连续两次才缩）。
 *      低敏感的人被无视了不太往心里去，隔得不久还会再试；
 *      高敏感的人被冷落一次就缩得更久。它不直接提高频率，只决定
 *      「碰壁后收不收手」——和外向度组合就得到两种人：
 *        外向 + 低敏感 = 大大咧咧爱找人；外向 + 高敏感 = 黏人，一被冷落就委屈但还忍不住想找。
 *
 *   ③ expressiveness 表达欲 0..1 —— 管「自我表露」（share_state）
 *        越高：饿了/累了/开心了/天气好，越想跟你说一嘴；分享冷却越短。
 *      它基本不改变总量，只改变主动消息的「内容结构」：
 *      表达欲高的人 share_state 占比高，表达欲低的人只在真的憋不住时才开口。
 *
 * 三个旋钮都可以是 0..1 之间任意小数；0.5/0.5/0.5 = 中性，出来的数值和
 * 引入人设之前完全一致（见 derive() 的注释）。
 *
 * 配置来源与优先级（daemon.js 调用 resolve）：
 *   1) 预设名（preset）：在 config.json 的 persona.preset 里写，
 *      或命令行 --persona=introvert|neutral|extrovert|aloof|clingy（也认中文名）
 *   2) 数字旋钮：在 config.json 的 persona 里直接写
 *        { "preset": "extrovert", "sensitivity": 0.9 }   → 只改敏感度，其余用外向预设
 *   3) 单项手调：config.json 顶层直接写某个推导出来的键（如 "dailyCap": 6）会覆盖人设推导结果
 */

const clamp01 = (v) => Math.max(0, Math.min(1, v));
const r1 = (v) => Math.round(v);
const r2 = (v) => Math.round(v * 100) / 100;
const r3 = (v) => Math.round(v * 1000) / 1000;

// 预设 = 三个旋钮的一组取值
const PRESETS = {
  introvert: { name: '内向', extroversion: 0.25, sensitivity: 0.70, expressiveness: 0.30 },
  neutral: { name: '中性', extroversion: 0.50, sensitivity: 0.50, expressiveness: 0.50 },
  extrovert: { name: '外向', extroversion: 0.80, sensitivity: 0.30, expressiveness: 0.75 },
  aloof: { name: '高冷', extroversion: 0.10, sensitivity: 0.30, expressiveness: 0.15 },
  clingy: { name: '黏人', extroversion: 0.82, sensitivity: 0.85, expressiveness: 0.80 },
};
const ALIASES = {
  '内向': 'introvert', '社恐': 'introvert',
  '中性': 'neutral', '平衡': 'neutral', '普通': 'neutral',
  '外向': 'extrovert', '社牛': 'extrovert',
  '高冷': 'aloof', '冷淡': 'aloof',
  '黏人': 'clingy', '粘人': 'clingy',
};
const DIALS = ['extroversion', 'sensitivity', 'expressiveness'];

function normPreset(s) {
  const k = String(s == null ? '' : s).trim();
  if (PRESETS[k]) return k;
  if (ALIASES[k]) return ALIASES[k];
  const low = k.toLowerCase();
  return PRESETS[low] ? low : null;
}

/**
 * 三个旋钮 → 主动消息参数
 * 设 e = 2*(外向-0.5)、s = 2*(敏感-0.5)；中性（0.5）时每个公式都退回原来的值：
 *   lonelinessTrigger 0.55、longingRate 0.12、boredThreshold 0.42、boredRate 0.15、
 *   dailyCap 4、minGap 100、minGapAfterUser 70、followupAfter 240、
 *   ignoreAfter 45、gapBackoff 1.0（→ 被无视后 ×(1+1)=×2）、retreatAfterUnanswered 2、
 *   shareChance 0.03、shareCooldown 150
 */
function derive(dials) {
  const E = clamp01(dials.extroversion);
  const S = clamp01(dials.sensitivity);
  const A = clamp01(dials.expressiveness);
  const e = (E - 0.5) * 2;          // -1..+1
  const s = (S - 0.5) * 2;

  return {
    // ── ① 外向度 ──────────────────────────────────────────────
    lonelinessTrigger: r2(0.55 - 0.20 * e),        // 孤独过线才想说话：外向 0.43 / 内向 0.65
    longingRatePerMin: r3(0.12 * (0.6 + 0.8 * E)), // 过线后的触发速率：外向 0.149 / 内向 0.096
    boredThreshold: r2(0.42 - 0.16 * e),           // 无聊阈值：外向 0.33 / 内向 0.50（外向的午饭 time 更坐不住）
    boredRatePerMin: r3(0.15 * (0.6 + 0.8 * E)),   // 无聊触发速率：外向 0.186 / 内向 0.120
    dailyCap: r1(2 + 4 * E),                       // 每日上限：外向 5 / 中性 4 / 内向 3 / 高冷 3（最低 2）
    minGapMin: r1(100 - 50 * e),                   // 两次开口最小间隔：外向 70 / 内向 125 分钟
    minGapAfterUserMin: r1(70 - 25 * e),           // 用户说完话多久不抢话：外向 55 / 内向 83 分钟
    followupAfterMin: r1(240 - 90 * e),            // 被忽略后多久忍不住再追问一次：外向 186（3.1h）/ 内向 285（4.75h）

    // ── ② 敏感度（只管「被冷落后的退避」）────────────────────
    ignoreAfterMin: r1(45 - 15 * s),               // 多久没回算被无视：敏感（S=.85）35 / 中性 45 / 迟钝 51
    gapBackoff: r3(2 * S),                         // 被无视过：最小间隔 ×(1+gapBackoff)；中性 1.0（×2），最高 ×3，最低 ×1
    retreatAfterUnanswered: S >= 0.7 ? 1 : 2,      // 被连续无视几次后上限缩到「每天最多 1 条」：玻璃心（S≥0.7）一次就缩，其余两次

    // ── ③ 表达欲（只管 share_state 的密度）────────────────────
    shareChancePerMin: r3(0.03 * (0.4 + 1.2 * A)), // 外向/表达欲强 0.040 / 内向 0.023
    shareCooldownMin: r1(150 * (1.4 - 0.8 * A)),   // 分享冷却：表达欲强 120 / 弱 174 分钟

    // ── ④ 夜里睡不着时，会不会动「忍不住给用户发消息」的念头（sleep.js 用）──
    // 高冷（E=0.10）、内向（E=0.25）都是 0 → 根本不会纠结，也就不会半夜发消息（高冷做这种事会很尴尬）；
    // 中性 0.27（偶尔动念，多半忍住）；外向 0.82、黏人 0.85（被噩梦吓醒大概率会犹豫半天）
    nightReach: r3(clamp01((E - 0.35) / 0.55)),
  };
}

/**
 * 解析人设配置
 * @param {Object|string} personaCfg  config.json 的 persona 字段（对象或直接写预设名字符串）
 * @param {string} cliPersona        命令行 --persona=...（最高优先级，整套换预设）
 * @returns {{preset:string, name:string, dials:Object, derived:Object}}
 */
function resolve(personaCfg, cliPersona) {
  const p = typeof personaCfg === 'string' ? { preset: personaCfg } : (personaCfg && typeof personaCfg === 'object' ? personaCfg : {});
  let preset = normPreset(p.preset) || 'neutral';
  let dials = { extroversion: PRESETS[preset].extroversion, sensitivity: PRESETS[preset].sensitivity, expressiveness: PRESETS[preset].expressiveness };
  let label = preset;

  // config.json 里手写的数字旋钮：只覆盖写了的那个
  for (const k of DIALS) {
    if (typeof p[k] === 'number' && Number.isFinite(p[k])) { dials[k] = clamp01(p[k]); label = 'custom'; }
  }

  // 命令行 --persona=xxx 一票否决：整套换成该预设（连 config.json 里的数字旋钮也不看）
  const cli = normPreset(cliPersona);
  if (cli) {
    preset = cli;
    dials = { extroversion: PRESETS[cli].extroversion, sensitivity: PRESETS[cli].sensitivity, expressiveness: PRESETS[cli].expressiveness };
    label = cli;
  }

  return {
    preset: label,                               // 'neutral' | 'extrovert' | … | 'custom'
    name: label === 'custom' ? '自定义' : PRESETS[label].name,
    dials,
    derived: derive(dials),
  };
}

module.exports = { PRESETS, DIALS, resolve, derive, normPreset };