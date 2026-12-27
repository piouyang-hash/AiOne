'use strict';

/**
 * profile.js —— 角色档案（身份层）
 *
 * 管「这个人是谁」：名字、性别、称呼、年龄、生日、身高体重、血型、性格标签；
 * 女性角色额外带一个很轻的生理期（按日期算周期，经期/经前/排卵期给身体一点轻微刺激）。
 *
 * 身份层带一个默认人设（persona）：档案决定「默认是什么性格」——persona.js 的预设名。--persona 或 config 里手写 persona 可以覆盖它；心跳节奏本身仍由 persona.js 推导。
 *   deepseek → aloof 高冷
 *   doubao   → extrovert 外向
 * 当前两个档案：
 *   deepseek   DeepSeek AI，男
 *   doubao     豆包 AI，女（带 28 天生理期）
 *
 * 切换：--profile=deepseek|doubao（也认中文「豆包 / 深度求索 / ds / db」），或 config.json 的 "profile"。
 * 默认 doubao。档案不写进存档，换启动参数立刻生效。
 */

const PROFILES = {
  deepseek: {
    id: 'deepseek',
    name: 'DeepSeek',
    displayName: 'DeepSeek AI',
    gender: 'male',
    genderLabel: '男',
    pronouns: { third: '他', possessive: '他的' },
    age: 26,
    birthday: '2000-03-14',
    heightCm: 178,
    weightKg: 66,
    bloodType: 'O',
    traits: ['理性', '话少', '爱钻研'],
    persona: 'aloof',
    personaLabel: '高冷',
    cycle: null,                                   // 男性没有生理期
  },
  doubao: {
    id: 'doubao',
    name: '豆包',
    displayName: '豆包 AI',
    gender: 'female',
    genderLabel: '女',
    pronouns: { third: '她', possessive: '她的' },
    age: 24,
    birthday: '2002-08-08',
    heightCm: 165,
    weightKg: 50,
    bloodType: 'A',
    traits: ['温和', '好奇', '爱吃'],
    persona: 'extrovert',
    personaLabel: '外向',
    // 很轻的生理期：28 天一个周期，前 5 天经期；anchorDate = 周期第 1 天（来月经第一天）
    cycle: { cycleDays: 28, periodDays: 5, anchorDate: '2026-12-01' },
  },
};

const ALIASES = {
  deepseek: 'deepseek', ds: 'deepseek', '深度求索': 'deepseek', 'deepseek ai': 'deepseek', 'deepseekai': 'deepseek',
  doubao: 'doubao', db: 'doubao', '豆包': 'doubao', '豆包 ai': 'doubao', '豆包ai': 'doubao',
};
const DEFAULT_ID = 'doubao';

/** 把命令行/config 里的写法解析成档案对象；认不出就用默认（豆包） */
function resolve(input) {
  let key = input;
  if (input && typeof input === 'object') key = input.id || input.profile || input.preset;
  const k = String(key == null ? '' : key).trim().toLowerCase();
  return PROFILES[ALIASES[k]] || PROFILES[DEFAULT_ID];
}

// ── 生理期（纯日期计算，无状态）────────────────────────────────────────────────
const PHASE_LABEL = {
  menstrual: '经期',
  follicular: '卵泡期',
  ovulation: '排卵期',
  luteal: '黄体期',
  premenstrual: '经前',
};

function dayNumber(dateKey) {
  return Math.floor(Date.parse(dateKey + 'T00:00:00Z') / 86400000);
}

/** 某一天的生理期状态：{ day, cycleDays, periodDays, phase, phaseLabel, isPeriod }；没有 cycle 返回 null */
function cycleAt(profile, dateKey) {
  const c = profile && profile.cycle;
  if (!c || !dateKey) return null;
  const raw = (((dayNumber(dateKey) - dayNumber(c.anchorDate)) % c.cycleDays) + c.cycleDays) % c.cycleDays;
  const day = raw + 1;
  let phase = 'follicular';
  if (day <= c.periodDays) phase = 'menstrual';
  else if (day >= c.cycleDays - 2) phase = 'premenstrual';
  else if (day >= 13 && day <= 16) phase = 'ovulation';
  else if (day > 16) phase = 'luteal';
  return { day, cycleDays: c.cycleDays, periodDays: c.periodDays, phase, phaseLabel: PHASE_LABEL[phase], isPeriod: phase === 'menstrual' };
}

/** 生理期对身体的轻微刺激（每天一次）：返回 { stress, serotonin, endorphin, dopamine, energy, note }；无影响返回 null */
function cycleEffects(profile, dateKey) {
  const cy = cycleAt(profile, dateKey);
  if (!cy) return null;
  if (cy.phase === 'menstrual') {
    return {
      stress: 0.05, serotonin: -0.05, endorphin: -0.03, energy: -0.02, dopamine: 0,
      note: `${profile.pronouns.third}在经期第 ${cy.day} 天：有点乏，情绪偏低，容易想吃甜的`,
    };
  }
  if (cy.phase === 'premenstrual') {
    return {
      stress: 0.03, serotonin: -0.03, endorphin: 0, energy: 0, dopamine: 0,
      note: `${profile.pronouns.third}经期前（第 ${cy.day} 天）：容易烦躁、耐心差一点`,
    };
  }
  if (cy.phase === 'ovulation') {
    return {
      stress: 0, serotonin: 0.02, endorphin: 0, energy: 0, dopamine: 0.03,
      note: `${profile.pronouns.third}在排卵期（第 ${cy.day} 天）：精神不错，心情亮一点`,
    };
  }
  return null;
}

/** 对外展示的档案（cycle 按今天算出来） */
function view(profile, dateKey) {
  return {
    id: profile.id,
    name: profile.name,
    displayName: profile.displayName,
    gender: profile.gender,             // 'male' | 'female'
    genderLabel: profile.genderLabel,   // '男' | '女'
    pronouns: Object.assign({}, profile.pronouns),
    age: profile.age,
    birthday: profile.birthday,
    heightCm: profile.heightCm,
    weightKg: profile.weightKg,
    bloodType: profile.bloodType,
    traits: profile.traits.slice(),
    persona: profile.persona,
    personaLabel: profile.personaLabel,
    cycle: cycleAt(profile, dateKey),
  };
}

module.exports = { PROFILES, DEFAULT_ID, resolve, cycleAt, cycleEffects, view };