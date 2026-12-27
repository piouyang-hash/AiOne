'use strict';

/**
 * calendar.js —— 小日历：日期 / 年份 / 星期 / 季节 / 天气
 *
 * 这个文件不依赖 daemon 和 world，纯函数。给定「起始日期 cal0 + 第几天 dayIndex」，
 * 就能算出完整的环境信息：
 *
 *   date    { year, month, day, weekday(0..6), weekdayName, dateKey, dayOfYear }
 *   season  { id: spring|summer|autumn|winter, name, months, wakeShift, sleepShift, tempRange, note }
 *   weather { id, name, icon, tempC:{low,high}, outdoor:'ok'|'so-so'|'bad', okOutdoor, wet, share, note }
 *   dayType weekday | weekend   ← 由星期决定，不再单独存
 *
 * 天气是「按天气种子 + 年份 + 日期确定」的：同一个种子下同一天永远一样，重启/读档不会变；
 * 换一个天气种子，整年的天气序列就会换成另一套。默认种子是 default，可用 --weatherseed=xxx（或 --seed=xxx）指定。
 * 想调试可以 --date=YYYY-MM-DD 指定起始日期、--weather=sunny 强制某一种天气。
 *
 * 天气模型（不是真实气象，是面向角色日常的轻量随机天气）：
 *   - 以“天气形势段”为基本单位：一段持续若干天的干/阴/雨形势，段内每天再抽具体天气；
 *   - 雨段可能是短雨，也可能偶尔拖成长雨，所以有的雨可以连续下十几天；
 *   - 气温按月份做季节性平滑、再叠加快慢变化的扰动，不会出现最低温高于最高温；
 *   - 冬天只有湿日且足够冷时才转雪；春夏秋不会有雪。
 *
 * 季节影响两件事：
 *   1) 天气形势与气温背景
 *   2) 作息界限（都保证 7 小时以上夜睡）：春 06:30–23:00 / 夏 06:00–23:20 / 秋 06:30–23:10 / 冬 06:40–22:50
 *      （wakeShift / sleepShift 是相对基准「06:00 起、23:30 睡」的分钟偏移）
 */

const DOW = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
const pad2 = (n) => String(n).padStart(2, '0');

// ── 季节 ─────────────────────────────────────────────────────────────────────
// wakeShift / sleepShift：相对基准「06:00 起、23:30 睡」的分钟偏移
const SEASONS = {
  spring: {
    id: 'spring', name: '春', months: [3, 4, 5], wakeShift: 30, sleepShift: -30,
    tempRange: [13, 23], note: '回暖，风里带着湿气',
  },
  summer: {
    id: 'summer', name: '夏', months: [6, 7, 8], wakeShift: 0, sleepShift: -10,
    tempRange: [27, 35], note: '天亮得早，夜里闷热',
  },
  autumn: {
    id: 'autumn', name: '秋', months: [9, 10, 11], wakeShift: 30, sleepShift: -20,
    tempRange: [14, 24], note: '天高气爽，早晚凉',
  },
  winter: {
    id: 'winter', name: '冬', months: [12, 1, 2], wakeShift: 40, sleepShift: -40,
    tempRange: [1, 10], note: '天亮得晚，被窝最舒服',
  },
};

// 东亚温带季风气候的月均温大致范围（low=平均最低，high=平均最高）
const MONTH_CLIMATE = {
  1: { low: -1, high: 8 },
  2: { low: 1, high: 10 },
  3: { low: 6, high: 15 },
  4: { low: 12, high: 21 },
  5: { low: 17, high: 26 },
  6: { low: 22, high: 29 },
  7: { low: 26, high: 33 },
  8: { low: 25, high: 32 },
  9: { low: 20, high: 28 },
  10: { low: 14, high: 22 },
  11: { low: 7, high: 16 },
  12: { low: 1, high: 9 },
};

// ── 天气 ─────────────────────────────────────────────────────────────────────
// outdoor: ok=适合出门；so-so=凑合；bad=不适合户外活动（world.js 据此替换操场/散步/温泉）
// share: 这种天气值不值得偶尔主动分享一句
const WEATHERS = {
  sunny:    { id: 'sunny',    name: '晴',     icon: '☀️', outdoor: 'ok',    wet: false, share: true,  note: '晒得到太阳，风也舒服' },
  cloudy:   { id: 'cloudy',   name: '多云',   icon: '⛅', outdoor: 'ok',    wet: false, share: false, note: '不冷不热，正好' },
  overcast: { id: 'overcast', name: '阴',     icon: '☁️', outdoor: 'so-so', wet: false, share: false, note: '天灰蒙蒙的' },
  rain:     { id: 'rain',     name: '小雨',   icon: '🌧️', outdoor: 'bad',   wet: true,  share: true,  note: '淅淅沥沥下个不停，出门要带伞' },
  storm:    { id: 'storm',    name: '雷阵雨', icon: '⛈️', outdoor: 'bad',   wet: true,  share: true,  note: '打雷下大雨，别在外面待' },
  snow:     { id: 'snow',     name: '下雪',   icon: '🌨️', outdoor: 'bad',   wet: true,  share: true,  note: '地上白了一层，路滑' },
  fog:      { id: 'fog',      name: '雾',     icon: '🌫️', outdoor: 'so-so', wet: false, share: false, note: '能见度不高，走路慢一点' },
};

const clamp = (v, a, b) => Math.max(a, Math.min(b, v));

// ── 日期工具（全部走 UTC，避免时区/夏令时把日期算歪）──────────────────────────
function parseDate(str) {
  const m = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(String(str || '').trim());
  if (!m) return null;
  const y = Number(m[1]), mo = Number(m[2]), d = Number(m[3]);
  const dt = new Date(Date.UTC(y, mo - 1, d));
  if (dt.getUTCFullYear() !== y || dt.getUTCMonth() !== mo - 1 || dt.getUTCDate() !== d) return null;
  return { year: y, month: mo, day: d };
}

function toUTC(date) { return Date.UTC(date.year, date.month - 1, date.day); }

/** cal0 + dayIndex → 具体日期（dayIndex 从 0 开始，可以为负） */
function dateAt(cal0, dayIndex) {
  const t = toUTC(cal0) + Math.floor(dayIndex) * 86400000;
  const dt = new Date(t);
  const year = dt.getUTCFullYear(), month = dt.getUTCMonth() + 1, day = dt.getUTCDate();
  const weekday = dt.getUTCDay();
  return {
    year, month, day, weekday,
    weekdayName: DOW[weekday],
    dateKey: `${year}-${pad2(month)}-${pad2(day)}`,
    dayOfYear: Math.round((t - Date.UTC(year, 0, 1)) / 86400000) + 1,
  };
}

function shiftDate(cal0, offsetDays) {
  const d = dateAt(cal0, offsetDays);
  return { year: d.year, month: d.month, day: d.day };
}

function seasonOf(month) {
  for (const s of Object.values(SEASONS)) if (s.months.includes(month)) return s;
  return SEASONS.spring;
}

// ── 确定性随机：同一个 seed 永远算出同一套天气 ──────────────────────────────
function hashStr(s) {
  let h = 2166136261 >>> 0;
  for (let i = 0; i < s.length; i++) { h ^= s.charCodeAt(i); h = Math.imul(h, 16777619); }
  return h >>> 0;
}
function mulberry32(a) {
  return function () {
    a |= 0; a = (a + 0x6D2B79F5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
function gaussian(rnd) {
  const u = Math.max(1e-9, rnd());
  const v = rnd();
  return Math.sqrt(-2 * Math.log(u)) * Math.cos(2 * Math.PI * v);
}

// ── 天气形势（段）────────────────────────────────────────────────────────────
function regimeWeights(month) {
  if (month === 12 || month <= 2) return { dry: 44, unsettled: 37, wet: 19 }; // 冬：干冷为主，湿日少
  if (month >= 3 && month <= 5) return { dry: 31, unsettled: 32, wet: 37 };  // 春：阴雨增多，但不至于天天下
  if (month >= 6 && month <= 8) return { dry: 25, unsettled: 27, wet: 48 };  // 夏：湿热、雨段多
  return { dry: 42, unsettled: 36, wet: 22 };                                  // 秋：晴爽为主
}

function pickWeightedKey(weights, rnd) {
  const entries = Object.entries(weights).filter(([, w]) => w > 0);
  const total = entries.reduce((s, [, w]) => s + w, 0);
  let r = rnd() * total;
  let key = entries[entries.length - 1][0];
  for (const [k, w] of entries) { r -= w; if (r <= 0) { key = k; break; } }
  return key;
}

function pickRegime(rnd, month, prev) {
  const w = regimeWeights(month);
  if (prev === 'wet') w.wet *= 0.15;            // 雨段结束后更倾向先转阴/多云，不马上接下一场
  else if (prev === 'dry') w.dry *= 0.55;
  else if (prev === 'unsettled') w.unsettled *= 0.65;
  return pickWeightedKey(w, rnd);
}

function drawSpellDuration(rnd, regime, month) {
  if (regime === 'dry') return 2 + Math.floor(rnd() * 5) + (rnd() < 0.12 ? Math.floor(rnd() * 4) : 0);
  if (regime === 'unsettled') return 1 + Math.floor(rnd() * 4);
  // 雨段：普通几天，偶尔拖成长雨（8~15 天）；不是刻意锁死，只是保留这种可能
  const warmSeason = month >= 3 && month <= 8;
  const longChance = warmSeason ? 0.03 : 0.015;
  if (rnd() < longChance) return 8 + Math.floor(rnd() * 7);
  return 1 + Math.floor(rnd() * 4);
}

function pickDayWeather(rnd, regime, month) {
  const winter = month === 12 || month <= 2;
  const summer = month >= 6 && month <= 8;

  if (regime === 'wet') {
    const r = rnd();
    const stormChance = summer ? 0.12 : (month >= 3 && month <= 5 ? 0.05 : 0.01);
    if (r < stormChance) return 'storm';
    if (r < 0.86) return 'rain';
    if (r < 0.95) return 'overcast';
    return 'cloudy';
  }

  if (regime === 'unsettled') {
    const r = rnd();
    if (summer && r < 0.05) return 'storm';
    if (r < 0.22) return 'rain';
    if (r < 0.48) return 'overcast';
    if (r < 0.84) return 'cloudy';
    if (r < 0.94) return 'sunny';
    return 'fog';
  }

  const r = rnd();
  if (winter) {
    if (r < 0.34) return 'sunny';
    if (r < 0.62) return 'cloudy';
    if (r < 0.86) return 'overcast';
    return r < 0.95 ? 'fog' : 'cloudy';
  }
  if (summer) {
    if (r < 0.56) return 'sunny';
    if (r < 0.84) return 'cloudy';
    if (r < 0.95) return 'overcast';
    return 'fog';
  }
  if (r < 0.45) return 'sunny';
  if (r < 0.74) return 'cloudy';
  if (r < 0.91) return 'overcast';
  return 'fog';
}

function climateFor(date) {
  const a = MONTH_CLIMATE[date.month];
  const b = MONTH_CLIMATE[date.month === 12 ? 1 : date.month + 1];
  const daysInMonth = new Date(Date.UTC(date.year, date.month, 0)).getUTCDate();
  const t = (date.day - 1) / daysInMonth;
  return {
    low: a.low + (b.low - a.low) * t,
    high: a.high + (b.high - a.high) * t,
  };
}

const YEAR_CACHE = new Map();

function buildYearWeather(year, seed) {
  const rnd = mulberry32(hashStr(`${seed}|${year}|weather-v3`));
  const days = ((year % 4 === 0 && year % 100 !== 0) || year % 400 === 0) ? 366 : 365;
  const jan1 = { year, month: 1, day: 1 };
  const out = [];
  let regime = pickRegime(rnd, 1, null);
  let remaining = drawSpellDuration(rnd, regime, 1);
  let anomaly = gaussian(rnd) * 1.2;

  for (let i = 0; i < days; i++) {
    const date = dateAt(jan1, i);
    if (remaining <= 0) {
      regime = pickRegime(rnd, date.month, regime);
      remaining = drawSpellDuration(rnd, regime, date.month);
    }
    remaining--;
    // 气温距平是慢变量：冷空气/回暖会连续影响几天
    anomaly = clamp(0.68 * anomaly + gaussian(rnd) * 1.45, -4.5, 4.5);

    let id = pickDayWeather(rnd, regime, date.month);
    const clim = climateFor(date);
    const midBase = (clim.low + clim.high) / 2;
    const halfBase = Math.max(1.5, (clim.high - clim.low) / 2);
    const weatherAdj = { sunny: 1.2, cloudy: 0.2, overcast: -0.4, rain: -1.2, storm: -2.0, snow: -2.0, fog: -0.6 }[id] || 0;
    let mid = midBase + anomaly + weatherAdj;
    let half = halfBase;
    if (id === 'sunny') half *= 1.12;
    else if (id === 'cloudy') half *= 1.0;
    else if (id === 'overcast') half *= 0.86;
    else if (id === 'rain' || id === 'storm') half *= 0.72;
    else if (id === 'snow') half *= 0.65;
    else if (id === 'fog') half *= 0.7;
    half = Math.max(1.0, half + (rnd() - 0.5) * 0.8);

    let low = Math.round(mid - half);
    let high = Math.round(mid + half);

    // 冬天湿日足够冷才转雪；春夏秋不出现雪
    const isWinter = date.month === 12 || date.month <= 2;
    if ((id === 'rain' || id === 'storm') && isWinter && (mid <= 1.6 || high <= 2)) id = 'snow';
    if (id === 'snow') {
      const snowMid = Math.min(mid, 0.8) + (rnd() - 0.5) * 0.8;
      low = Math.round(snowMid - 1.2 - rnd() * 1.2);
      high = Math.min(2, Math.round(snowMid + 1.0 + rnd() * 0.8));
      if (low >= high) low = high - 2;
    }

    // 硬约束：不允许最低温高于或等于最高温
    if (low >= high) low = high - 1;

    out.push({ id, tempC: { low, high } });
  }
  return out;
}

function yearWeather(year, seed) {
  const key = `${seed}|${year}`;
  if (!YEAR_CACHE.has(key)) YEAR_CACHE.set(key, buildYearWeather(year, seed));
  return YEAR_CACHE.get(key);
}

/** 某天的天气（override 仅用于调试强制指定某一种天气） */
function weatherFor(date, season, override, weatherSeed) {
  const seed = String(weatherSeed == null || weatherSeed === '' ? 'default' : weatherSeed);
  const day = yearWeather(date.year, seed)[date.dayOfYear - 1];
  let id = day.id;
  if (override && WEATHERS[override]) id = override;
  let low = day.tempC.low;
  let high = day.tempC.high;
  if (id === 'snow') {
    high = Math.min(high, 2);
    if (low >= high) low = high - 2;
  }
  if (low >= high) low = high - 1;
  const base = WEATHERS[id] || WEATHERS.cloudy;
  return {
    id: base.id, name: base.name, icon: base.icon,
    tempC: { low, high },
    outdoor: base.outdoor,
    okOutdoor: base.outdoor !== 'bad',
    wet: !!base.wet,
    share: !!base.share,
    note: base.note,
  };
}

/** 环境信息：日期、星期、季节、天气、dayType */
function envAt(cal0, dayIndex, weatherOverride, weatherSeed) {
  const date = dateAt(cal0, dayIndex);
  const season = seasonOf(date.month);
  const weather = weatherFor(date, season, weatherOverride, weatherSeed);
  const dayType = (date.weekday === 0 || date.weekday === 6) ? 'weekend' : 'weekday';
  return { date, season, weather, dayType };
}

module.exports = {
  DOW, SEASONS, WEATHERS,
  parseDate, dateAt, shiftDate, seasonOf, weatherFor, envAt,
  hashStr, mulberry32,
};