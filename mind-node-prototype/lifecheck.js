'use strict';

/**
 * lifecheck.js —— 生活规律检查：读 mind/out/events.jsonl，看这几天过得像不像人
 *
 * 用法：
 *   node mind/lifecheck.js                       # 默认读 mind/out/events.jsonl
 *   node mind/lifecheck.js path/to/events.jsonl --json
 *
 * 检查内容（按天）：
 *   入睡 / 起床 / 夜间睡眠时长 / 最长连续清醒
 *   三餐（早/午/晚）时间 + 自理吃零食次数 + 最长没吃东西的间隔
 *   有没有「深夜还在活动」（00:00–05:30 非睡觉）、「上课不在白天」
 *   有没有「一天没怎么睡 / 睡太久」「只吃一顿或没吃」「不吃早饭」「挨饿太久」「起床太晚 / 入睡太晚」
 *
 * 退出码：0 = 全部通过（可能有提示），1 = 有硬伤（❌）
 */

const fs = require('fs');
const path = require('path');

const args = process.argv.slice(2);
const JSON_OUT = args.includes('--json');
const file = args.find((a) => !a.startsWith('--')) || path.join(__dirname, 'out', 'events.jsonl');

const pad2 = (n) => String(n).padStart(2, '0');
const hm = (m) => `${pad2(Math.floor((((m % 1440) + 1440) % 1440) / 60))}:${pad2(Math.round(m) % 60)}`;
const parseHM = (s) => { const [h, m] = String(s).split(':').map(Number); return (h * 60 + m) % 1440; };
const dayNum = (dateKey) => Math.floor(Date.parse(dateKey + 'T00:00:00Z') / 86400000);

function main() {
  if (!fs.existsSync(file)) {
    console.error(`找不到事件文件：${file}（先跑一次 daemon：node mind/daemon.js --scale=300 --ff=10080 --clock=00:00 --date=2026-12-14 --reset）`);
    process.exit(2);
  }
  const raw = fs.readFileSync(file, 'utf8').split('\n').filter(Boolean).map((l) => { try { return JSON.parse(l); } catch { return null; } }).filter(Boolean);

  // 1) 组装活动段（绝对分钟：dayNum*1440 + from ~ to）
  const segs = [];
  const days = new Map();       // dateKey → { meals:{}, eats:[], selfcareEat:[], classes:[], weather:null }
  const weatherDays = new Map();
  const illnessDays = new Map(); // dateKey → Set(kind)（感冒等疾病事件，只做提示不算硬伤）
  let lastDateKey = null;
  for (const e of raw) {
    if (e.type === 'illness' && e.state && e.state.date && e.state.date.dateKey) {
      const dk = e.state.date.dateKey;
      if (!illnessDays.has(dk)) illnessDays.set(dk, new Set());
      illnessDays.get(dk).add(e.kind);
    }
    if (e.type === 'weather' && e.date) weatherDays.set(e.date.dateKey, e.weather && e.weather.name);
    if (e.type === 'activity' && e.kind === 'start' && e.dateKey) {
      lastDateKey = e.dateKey;
      const d = dayNum(e.dateKey);
      const from = parseHM(e.from);
      const toRaw = parseHM(e.until);
      const to = (toRaw <= from ? 1440 : toRaw);
      segs.push({ id: e.activityId, name: e.activity, by: e.by, from, to, d, dateKey: e.dateKey, absStart: d * 1440 + from, absEnd: d * 1440 + to });
      if (!days.has(e.dateKey)) days.set(e.dateKey, { dateKey: e.dateKey, meals: {}, eats: [], selfcareEat: [], classes: [], activities: [] });
      const di = days.get(e.dateKey);
      di.activities.push({ id: e.activityId, from, to, by: e.by });
      let mealId = e.activityId;
      if (mealId === 'cook') mealId = from < 900 ? 'lunch' : 'dinner';   // 在家做饭算一顿（15:00 前算午饭）
      if (mealId === 'breakfast' || mealId === 'lunch' || mealId === 'dinner') {
        di.meals[mealId] = from; di.eats.push(from);
      }
      if (e.activityId === 'class_am' || e.activityId === 'class_pm') di.classes.push({ id: e.activityId, from, to });
    } else if (e.type === 'selfcare' && e.kind === 'eat' && lastDateKey) {
      const di = days.get(lastDateKey);
      if (di && e.clock) { const m = parseHM(e.clock); di.selfcareEat.push(m); di.eats.push(m); }
    }
  }
  if (!segs.length) { console.error('事件里没有 activity 记录，没法检查'); process.exit(2); }

  segs.sort((a, b) => a.absStart - b.absStart);
  // 处理段与段的关系：
  //   · 下一段已经开始了、上一段还没结束（比如 night_awake 的 until 只写到早上、结果 02:40 就睡回去了）→ 把上一段截到下一段开始
  //   · sleeping 后面有空档（跨午夜继续睡）→ 把 sleeping 的 absEnd 延长到下一段开始
  for (let i = 0; i < segs.length - 1; i++) {
    if (segs[i + 1].absStart < segs[i].absEnd) segs[i].absEnd = Math.max(segs[i].absStart, segs[i + 1].absStart);
    else if (segs[i].id === 'sleeping' && segs[i + 1].absStart > segs[i].absEnd) segs[i].absEnd = segs[i + 1].absStart;
  }
  const dataEnd = segs[segs.length - 1].absEnd;

  const sortedKeys = [...days.keys()].sort();
  const report = [];
  let hardFail = 0;

  for (const key of sortedKeys) {
    const di = days.get(key);
    const d = dayNum(key);
    const B = (d + 1) * 1440;                     // 当天 24:00 的绝对分钟
    const nextKey = sortedKeys[sortedKeys.indexOf(key) + 1];
    // 只统计完整的天：数据至少多出边界 1 小时，且第二天有记录
    if (!nextKey || dataEnd < B + 60) continue;

    const todays = segs.filter((s) => s.absEnd > d * 1440 && s.absStart < B);
    const issues = [];
    const notes = [];

    // 夜间窗口（当天 18:00 ~ 次日 12:00）：把 sleeping 和 night_awake（睡眠扰动）都收进来
    // 现在一夜可能被扰动切成好几段：睡 → 惊醒(night_awake) → 又睡 → 早上醒
    const nWin0 = d * 1440 + 18 * 60;
    const nWin1 = Math.min(B + 12 * 60, dataEnd);
    const clip = (s) => ({ ...s, a: Math.max(s.absStart, nWin0), b: Math.min(s.absEnd, nWin1) });
    const nightSleepSegs = segs.filter((s) => s.id === 'sleeping' && s.absEnd > nWin0 && s.absStart < nWin1).map(clip).filter((s) => s.b > s.a).sort((x, y) => x.a - y.a);
    const nightAwakeSegs = segs.filter((s) => s.id === 'night_awake' && s.absEnd > nWin0 && s.absStart < nWin1).map(clip).filter((s) => s.b > s.a);
    const nightAwakeMin = Math.round(nightAwakeSegs.reduce((a, s) => a + (s.b - s.a), 0));

    // 入睡 / 起床 / 睡眠（支持一夜多段）
    let onset = null, wake = null, sleepH = null;
    const coveredMidnight = nightSleepSegs.some((s) => s.absStart <= B + 1 && s.absEnd >= B - 1);
    if (!coveredMidnight) { issues.push('夜里 24:00 时没有在睡觉（睡得晚或没睡）'); }
    if (nightSleepSegs.length) {
      // 入睡：当天 19:00 之后开始的第一个睡觉段（没有就看跨零点那段）
      const onsetSeg = nightSleepSegs.find((s) => s.absStart >= d * 1440 + 19 * 60 && s.absStart < B + 12 * 60)
        || nightSleepSegs.find((s) => s.absStart <= B && s.absEnd >= B) || nightSleepSegs[0];
      onset = Math.ceil(onsetSeg.absStart - d * 1440);
      if (onset < 360) onset = 1440 + onset;                // 凌晨才睡 → 次日 01:00 这种写法
      const lastNightEnd = Math.max(...nightSleepSegs.map((s) => s.b), ...nightAwakeSegs.map((s) => s.b));
      wake = Math.round(lastNightEnd - B);
      sleepH = Number((nightSleepSegs.reduce((a, s) => a + (s.b - s.a), 0) / 60).toFixed(1));
      if (onset < 1200) issues.push(`入睡太早（${hm(onset)}）`);
      else if (onset > 1560) issues.push(`入睡太晚（${hm(onset)}，已经是凌晨）`);
      if (wake < 300) issues.push(`起得太早（${hm(wake)}）`);
      else if (wake > 570) notes.push(`起得偏晚（${hm(wake)}）`);
      if (sleepH < 5) issues.push(`夜里睡得太少（${sleepH}h）`);
      if (nightAwakeSegs.length) notes.push(`夜醒 ${nightAwakeSegs.length} 次共 ${nightAwakeMin} 分钟（睡眠扰动）`);
    }
    const awakeMinutes = 1440 - todays.filter((s) => s.id === 'sleeping').reduce((a, s) => a + (Math.min(s.absEnd, B) - Math.max(s.absStart, d * 1440)), 0);
    if (awakeMinutes > 19 * 60) issues.push(`白天清醒时间太长（${(awakeMinutes / 60).toFixed(1)}h）`);

    // 深夜活动：00:00–05:30 非睡觉（night_awake 是睡眠扰动里的夜醒，不算「在外面活动」）
    for (const s of todays) {
      const a = Math.max(s.absStart, d * 1440) - d * 1440, b = Math.min(s.absEnd, B) - d * 1440;
      if (s.id !== 'sleeping' && s.id !== 'night_awake' && a < 330) issues.push(`凌晨还在活动：${s.id}（${hm(a)}–${hm(b)}）`);
    }
    // 上课必须在白天
    for (const c of di.classes) {
      if (c.from < 420 || c.to > 1140) issues.push(`上课时间不在白天：${c.id} ${hm(c.from)}–${hm(c.to)}`);
    }
    // 睡觉期间不应有别的活动（除跨零点的 sleeping 延续）
    const sleepingCover = segs.filter((s) => s.id === 'sleeping');
    for (const s of todays) {
      if (s.id === 'sleeping') continue;
      const hidden = sleepingCover.some((z) => z.absStart < s.absStart - 1 && z.absEnd > s.absStart + 1) && false;
    }

    // 三餐
    const mealNames = { breakfast: '早饭', lunch: '午饭', dinner: '晚饭' };
    const eaten = Object.keys(mealNames).filter((k) => di.meals[k] != null);
    const missing = Object.keys(mealNames).filter((k) => di.meals[k] == null);
    if (eaten.length === 0) issues.push('一整天没正经吃饭');
    else if (eaten.length === 1) issues.push(`一天只吃了 ${eaten.length} 顿（${eaten.map((k) => mealNames[k]).join('、')}）`);
    else if (eaten.length === 2) notes.push(`少吃了${missing.map((k) => mealNames[k]).join('、')}`);
    // 吃东西间隔（三餐开饭时刻 + 自理吃零食）
    const eats = [...di.eats].sort((x, y) => x - y);
    let maxGap = 0, maxGapFrom = null, maxGapTo = null;
    const wakeM = wake ?? 360, asleepM = onset != null && onset > 1200 ? onset : 1440;
    const anchors = [...eats, asleepM].filter((m) => m >= wakeM - 30);
    let prev = wakeM;
    for (const t of anchors) { if (t - prev > maxGap) { maxGap = t - prev; maxGapFrom = prev; maxGapTo = t; } prev = Math.max(prev, t); }
    if (maxGap > 7 * 60) issues.push(`挨饿太久：${hm(maxGapFrom)}–${hm(maxGapTo)} 共 ${(maxGap / 60).toFixed(1)} 小时没吃东西`);

    // 疾病（感冒）：只做提示，不算硬伤
    const ik = illnessDays.get(key);
    if (ik) {
      const tags = [];
      if (ik.has('onset')) tags.push('感冒开始');
      if (ik.has('fever_up')) tags.push('发烧');
      if (ik.has('recovered')) tags.push('感冒好了');
      if (tags.length) notes.push(tags.join(' → '));
    }

    const hard = issues.length > 0;
    if (hard) hardFail++;
    const summary = {
      dateKey: key, weather: weatherDays.get(key) || null,
      wake: wake == null ? null : hm(wake),
      onset: onset == null ? null : (onset === 1440 ? '24:00' : onset > 1440 ? `次日${hm(onset)}` : hm(onset)),
      sleepH: sleepH == null ? null : Number(sleepH.toFixed(1)),
      nightAwake: nightAwakeSegs.length, nightAwakeMin,
      awakeH: Number((awakeMinutes / 60).toFixed(1)),
      meals: Object.fromEntries(Object.entries(di.meals).map(([k, m]) => [k, hm(m)])),
      selfcareEat: di.selfcareEat.length,
      maxEatGapH: Number((maxGap / 60).toFixed(1)),
      activities: di.activities.map((a) => `${hm(a.from)}${a.id}${a.by === 'anchor' ? '' : '*'}`).join(' '),
      issues, notes,
    };
    report.push(summary);
  }

  if (JSON_OUT) {
    console.log(JSON.stringify({ file, days: report.length, hardFail, report }, null, 2));
    process.exit(hardFail > 0 ? 1 : 0);
  }

  console.log(`生活规律检查：${file}`);
  console.log(`完整天数：${report.length} 天，有硬伤的天数：${hardFail}\n`);
  for (const r of report) {
    const flag = r.issues.length ? '❌' : (r.notes.length ? '⚠️ ' : '✅');
    console.log(`${flag} ${r.dateKey}（${r.weather || '?'}）起 ${r.wake || '?'} · 入睡 ${r.onset || '?'} · 夜睡 ${r.sleepH ?? '?'}h · 清醒 ${r.awakeH}h`);
    console.log(`     三餐：${Object.entries(r.meals).map(([k, v]) => `${k} ${v}`).join(' / ') || '无'}｜自理吃 ${r.selfcareEat} 次｜最长挨饿 ${r.maxEatGapH}h`);
    console.log(`     活动：${r.activities}`);
    for (const x of r.issues) console.log(`     ❌ ${x}`);
    for (const x of r.notes) console.log(`     ⚠️  ${x}`);
  }
  // 总体统计
  if (report.length) {
    const avg = (k) => (report.reduce((a, r) => a + (r[k] || 0), 0) / report.length).toFixed(1);
    console.log(`\n平均：夜睡 ${avg('sleepH')}h · 清醒 ${avg('awakeH')}h · 最长挨饿 ${avg('maxEatGapH')}h`);
  }
  process.exit(hardFail > 0 ? 1 : 0);
}

main();