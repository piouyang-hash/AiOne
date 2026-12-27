'use strict';

/**
 * recall.js —— 记忆查询（人物连贯性 v1 的「翻日志」接口）
 *
 * 和 directives（事件悬挂）、semantics（语义判定）同构：大模型只负责把用户的话翻成一个「查询结构体」，
 * 然后 POST /recall 把这个结构体打给引擎；引擎校验 → 去 journal 里查 → 返回一张「事实卡」。
 * 大模型不碰日志、不编答案：found=true 时只能照着 facts 说；found=false 时说记不清。
 *
 * 请求（POST /recall）：
 *   { "query": { "ask": "status_at", "day": "today", "clock": "06:00" } }
 *   ask 六种（v1）：
 *     status_at —— 某天某个时刻在做什么     必填：day + clock
 *     timeline  —— 某天 / 某段时间的活动表   必填：day；可选：from / to
 *     did       —— 某天有没有做过某类活动    必填：day + activity（枚举）
 *     happened  —— 某天有没有发生过某类事件  必填：day + event（枚举）
 *     sleep     —— 某晚睡得怎么样            必填：day（last_night / yesterday / day_before / date）
 *     latest    —— 现在 / 刚才在干嘛         不需要别的字段
 *   day：today / yesterday / day_before / last_night / date（用 date 时另给 "date":"YYYY-MM-DD"）
 *   clock / from / to："HH:MM"（24 小时制，两位补零）
 *   不允许出现数字、不允许多余字段、不允许未知枚举 → 400（数值全部归引擎）
 *
 * 返回（schema: mind.recall.v1）：
 *   { ok, schema, ask, resolved:{dateKey,weekdayName,clock}, found, yes?, headline,
 *     facts:[…], answer, missing, note }
 */

const journal = require('./journal');

const SCHEMA = 'mind.recall.v1';
const DAY_TOKENS = ['today', 'yesterday', 'day_before', 'last_night', 'date'];
const ASKS = ['status_at', 'timeline', 'did', 'happened', 'sleep', 'latest'];
const CLOCK_RE = /^([01]\d|2[0-3]):[0-5]\d$/;
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

// ── 枚举：活动（did）─────────────────────────────────────────────────────────
const ACTIVITY_GROUPS = {
  class: { neg: '上课', ids: ['class_am', 'class_pm'] },
  study: { neg: '自习', ids: ['study'] },
  homework: { neg: '写作业', ids: ['homework'] },
  sleep: { neg: '睡觉', ids: ['sleeping'] },
  nap: { neg: '午休', ids: ['nap'] },
  breakfast: { neg: '吃早饭', ids: ['breakfast'] },
  lunch: { neg: '吃午饭', ids: ['lunch'] },
  dinner: { neg: '吃晚饭', ids: ['dinner'] },
  meal: { neg: '吃正餐', ids: ['breakfast', 'lunch', 'dinner'] },
  eat: { neg: '吃东西', ids: ['breakfast', 'lunch', 'dinner', 'cook'] },
  cook: { neg: '做饭', ids: ['cook'] },
  commute: { neg: '出门', ids: ['commute_am', 'commute_pm', 'commute_night'] },
  exercise: { neg: '锻炼', ids: ['exercise'] },
  walk: { neg: '散步', ids: ['walk'] },
  gaming: { neg: '打游戏', ids: ['gaming'] },
  internet: { neg: '上网', ids: ['internet'] },
  net: { neg: '去网吧', ids: ['gaming', 'internet'] },
  relax: { neg: '在家歇着', ids: ['relax'] },
  hotspring: { neg: '泡温泉', ids: ['hotspring'] },
  laundry: { neg: '洗衣服', ids: ['laundry'] },
  grocery: { neg: '买东西', ids: ['grocery'] },
  club: { neg: '参加社团活动', ids: ['club'] },
  call: { neg: '打电话', ids: ['call'] },
  hangout: { neg: '和朋友出去玩', ids: ['hangout'] },
  rest_sick: { neg: '养病', ids: ['rest_sick'] },
  night_awake: { neg: '半夜醒着', ids: ['night_awake'] },
};

// ── 枚举：事件（happened）────────────────────────────────────────────────────
function evWhere(day, pred) {
  return ((day && day.events) || []).filter(pred).map((e) => Object.assign({}, e));
}
function segItems(day, ids) {
  if (!day) return [];
  const segs = journal.resolveSegments(day, 1440);
  return segs.filter((s) => ids.includes(s.id)).map((s) => ({
    clock: s.from, min: s.fromMin, type: 'activity', kind: s.id,
    text: `${s.name}（${s.from}–${s.to}）`,
  }));
}

const EVENT_KINDS = {
  nightmare: { neg: '做噩梦', match: (day) => evWhere(day, (e) => e.type === 'disturbance' && e.kind === 'nightmare') },
  dream: { neg: '做梦', match: (day) => evWhere(day, (e) => e.type === 'disturbance' && e.kind === 'dream') },
  insomnia: { neg: '失眠', match: (day) => evWhere(day, (e) => e.type === 'disturbance' && e.kind === 'insomnia') },
  night_wake: { neg: '半夜发消息', match: (day) => evWhere(day, (e) => e.type === 'proactive' && e.reason === 'night_wake') },
  held_back: { neg: '半夜纠结要不要发消息', match: (day) => evWhere(day, (e) => e.type === 'disturbance' && e.kind === 'held_back') },
  night_awake: { neg: '半夜醒着', match: (day) => segItems(day, ['night_awake']) },
  cold: { neg: '感冒', match: (day) => evWhere(day, (e) => e.type === 'illness' && ['onset', 'worse', 'turning', 'recovered'].includes(e.kind)) },
  cold_onset: { neg: '感冒', match: (day) => evWhere(day, (e) => e.type === 'illness' && e.kind === 'onset') },
  cold_recovered: { neg: '感冒好起来', match: (day) => evWhere(day, (e) => e.type === 'illness' && e.kind === 'recovered') },
  medicine: { neg: '吃药', match: (day) => evWhere(day, (e) => e.type === 'illness' && e.kind === 'medicine') },
  fever: { neg: '发烧', match: (day) => evWhere(day, (e) => e.type === 'illness' && e.kind === 'fever_up') },
  selfcare: { neg: '自己照顾自己', match: (day) => evWhere(day, (e) => e.type === 'selfcare') },
  snack: { neg: '自己弄吃的', match: (day) => evWhere(day, (e) => e.type === 'selfcare' && e.kind === 'eat') },
  water: { neg: '喝水', match: (day) => evWhere(day, (e) => e.type === 'selfcare' && e.kind === 'water') },
  proactive: { neg: '主动发消息', match: (day) => evWhere(day, (e) => e.type === 'proactive') },
  user_message: { neg: '收到用户消息', match: (day) => evWhere(day, (e) => e.type === 'reaction' && (e.kind === 'user_message' || e.kind === 'blocked')) },
  blocked: { neg: '收到消息却不能回', match: (day) => evWhere(day, (e) => e.type === 'reaction' && e.kind === 'blocked') },
  ignored: { neg: '发消息没等到回复', match: (day) => evWhere(day, (e) => e.type === 'emotion' && e.kind === 'ignored') },
  directive: { neg: '听用户指令去做事', match: (day) => evWhere(day, (e) => e.type === 'directive' && e.kind === 'started') },
};

// ── 校验 ─────────────────────────────────────────────────────────────────────
const ALLOWED_KEYS = {
  status_at: ['ask', 'day', 'date', 'clock'],
  timeline: ['ask', 'day', 'date', 'from', 'to'],
  did: ['ask', 'day', 'date', 'activity'],
  happened: ['ask', 'day', 'date', 'event'],
  sleep: ['ask', 'day', 'date'],
  latest: ['ask'],
};

function validDate(s) {
  if (!DATE_RE.test(s)) return false;
  const [y, m, d] = s.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return dt.getUTCFullYear() === y && dt.getUTCMonth() === m - 1 && dt.getUTCDate() === d;
}

function validateQuery(q0) {
  if (q0 == null || typeof q0 !== 'object' || Array.isArray(q0)) {
    return { ok: false, error: '缺少 query 对象：POST /recall {"query": {"ask": "...", ...}}' };
  }
  const q = {};
  for (const k of Object.keys(q0)) {
    const v = q0[k];
    if (typeof v === 'number') return { ok: false, error: `query.${k} 不能是数字：数值归引擎管，时间请写成 "HH:MM" / "YYYY-MM-DD" 字符串` };
    if (typeof v !== 'string') return { ok: false, error: `query.${k} 必须是字符串` };
    q[k] = v.trim();
  }
  if (!q.ask) return { ok: false, error: `缺少 ask，可选：${ASKS.join(' / ')}` };
  if (!ASKS.includes(q.ask)) return { ok: false, error: `未知 ask「${q.ask}」，可选：${ASKS.join(' / ')}` };

  const allowed = ALLOWED_KEYS[q.ask];
  for (const k of Object.keys(q)) {
    if (!allowed.includes(k)) return { ok: false, error: `${q.ask} 不接受字段「${k}」，只接受：${allowed.join(' / ')}` };
  }

  for (const ck of ['clock', 'from', 'to']) {
    if (q[ck] !== undefined && !CLOCK_RE.test(q[ck])) {
      return { ok: false, error: `${ck} 必须是 "HH:MM"（24 小时制、两位补零，例如 "06:00"）` };
    }
  }
  if (q.from && q.to && journal.toMin(q.from) > journal.toMin(q.to)) {
    return { ok: false, error: 'from 不能晚于 to' };
  }

  if (q.ask !== 'latest') {
    if (q.day !== undefined && !DAY_TOKENS.includes(q.day)) {
      return { ok: false, error: `day 只能是 ${DAY_TOKENS.join(' / ')}，可选具体日期用 day:"date" + date:"YYYY-MM-DD"` };
    }
    if (q.date !== undefined) {
      if (q.day !== 'date') return { ok: false, error: '用了 date 字段时 day 必须写 "date"' };
      if (!validDate(q.date)) return { ok: false, error: 'date 必须是有效的 "YYYY-MM-DD"' };
    }
    if (q.day === 'date' && !q.date) return { ok: false, error: 'day:"date" 时必须在 date 里写 "YYYY-MM-DD"' };
    if (!q.day) return { ok: false, error: `${q.ask} 需要 day 字段（today / yesterday / day_before / last_night / date）` };
  }

  if (q.ask === 'status_at' && !q.clock) return { ok: false, error: 'status_at 需要 clock（"HH:MM"）' };
  if (q.ask === 'did') {
    if (!q.activity) return { ok: false, error: `did 需要 activity，可选：${Object.keys(ACTIVITY_GROUPS).join(' / ')}` };
    if (!ACTIVITY_GROUPS[q.activity]) return { ok: false, error: `未知 activity「${q.activity}」，可选：${Object.keys(ACTIVITY_GROUPS).join(' / ')}` };
  }
  if (q.ask === 'happened') {
    if (!q.event) return { ok: false, error: `happened 需要 event，可选：${Object.keys(EVENT_KINDS).join(' / ')}` };
    if (!EVENT_KINDS[q.event]) return { ok: false, error: `未知 event「${q.event}」，可选：${Object.keys(EVENT_KINDS).join(' / ')}` };
  }
  if (q.ask === 'sleep' && q.day === 'today') {
    return { ok: false, error: 'sleep 的 day 用 "last_night"（最近一晚）或 yesterday / day_before / date 指具体哪天早上醒来的那一晚' };
  }
  return { ok: true, q };
}

// ── 小工具 ───────────────────────────────────────────────────────────────────
function cnDate(dateKey) {
  const [, m, d] = dateKey.split('-').map(Number);
  return `${m} 月 ${d} 日${journal.weekdayNameOf(dateKey)}`;
}
function wherePhrase(seg) {
  const name = seg.name || '';
  const place = seg.place || '';
  if (name.startsWith('在')) return '我' + name;
  if (place && name.includes(place)) return '我在' + name;
  if (place) return '我在' + place + '，' + name;
  return '我在' + name;
}
function durText(min) {
  const v = Math.max(0, Math.round(min || 0));
  const h = Math.floor(v / 60), m = v % 60;
  if (h && m) return `${h} 小时 ${m} 分`;
  if (h) return `${h} 小时`;
  return `${m} 分钟`;
}
function factOfEvent(e) {
  const f = { kind: 'event', type: e.type, event: e.kind || null, clock: e.clock, text: e.text };
  if (e.scene) f.scene = e.scene;
  if (e.userText) f.userText = e.userText;
  if (e.reason) f.reason = e.reason;
  return f;
}
function baseResult(ask, resolved) {
  return { ok: true, schema: SCHEMA, ask, resolved, found: false, headline: '', facts: [], answer: null, missing: null, note: null };
}
function notFound(ask, resolved, dateKey, missing, extraNote) {
  const r = baseResult(ask, resolved);
  r.missing = missing;
  r.headline = '没有相关记录';
  const first = journal.firstDay();
  if (missing === 'no_log') {
    r.note = `日志里没有 ${dateKey} 的记录${first ? `（日志从 ${first} 开始）` : '（目前还没有任何日志）'}。不要编造，直接说记不清了。`;
  } else if (missing === 'future') {
    r.note = `${dateKey} 是还没到的日子，没有记录。不要编造。`;
  } else if (missing === 'future_time') {
    r.note = `今天还没到那个时间，没有记录。不要编造。`;
  } else if (missing === 'no_record') {
    r.note = `日志里 ${dateKey} 那个时刻没有活动记录。不要编造。`;
  } else if (missing === 'no_sleep_data') {
    r.note = extraNote || `${dateKey} 没有睡眠记录。不要编造。`;
  } else {
    r.note = extraNote || `没有找到相关记录。不要编造。`;
  }
  return r;
}

// 睡眠块（连续 sleeping / night_awake）：给 status_at 说「前一晚 X 睡的，Y 醒」用
function sleepBlockAt(dateKey, day, min, nowMin) {
  const segs = journal.resolveSegments(day, nowMin);
  let idx = -1;
  for (let i = 0; i < segs.length; i++) {
    if (min >= segs[i].fromMin && min < segs[i].toMin) { idx = i; break; }
  }
  if (idx < 0) return null;
  const isSleep = (s) => s.id === 'sleeping' || s.id === 'night_awake';
  if (!isSleep(segs[idx])) return null;
  let a = idx, b = idx;
  while (a > 0 && isSleep(segs[a - 1]) && segs[a - 1].toMin >= segs[a].fromMin - 1) a--;
  while (b < segs.length - 1 && isSleep(segs[b + 1]) && segs[b + 1].fromMin <= segs[b].toMin + 1) b++;
  const first = segs[a], last = segs[b];
  const blockFrom = first.fromMin, blockTo = last.toMin;
  const open = !!last.open;

  const evs = [];
  const pick = (e) => {
    if (e.type === 'disturbance' && ['nightmare', 'insomnia', 'held_back', 'wake'].includes(e.kind)) return true;
    if (e.type === 'proactive' && e.reason === 'night_wake') return true;
    return false;
  };
  if (blockFrom === 0 && first.carried && first.since && journal.toMin(first.since) > 12 * 60) {
    const prev = journal.loadDay(journal.shiftDate(dateKey, -1));
    if (prev) for (const e of prev.events || []) if (e.min >= journal.toMin(first.since) && pick(e)) evs.push(e);
  }
  for (const e of day.events || []) if (e.min >= blockFrom && e.min <= blockTo && pick(e)) evs.push(e);
  evs.sort((x, y) => x.min - y.min);
  const nightmares = evs.filter((e) => e.kind === 'nightmare');
  const ordered = nightmares.concat(evs.filter((e) => e.kind !== 'nightmare'));

  return {
    fromMin: blockFrom, from: journal.fmtClock(blockFrom),
    toMin: blockTo, to: journal.fmtClock(blockTo),
    carried: !!first.carried, since: first.since || null,
    open, events: ordered,
  };
}

// ── 六种 ask ─────────────────────────────────────────────────────────────────
function answerStatusAt(q, ctx, resolved) {
  const { dateKey } = resolved;
  const day = journal.loadDay(dateKey);
  if (!day) return notFound(q.ask, resolved, dateKey, 'no_log');
  const min = journal.toMin(q.clock);
  if (dateKey === ctx.todayKey && min > ctx.nowMin) return notFound(q.ask, resolved, dateKey, 'future_time');
  const nowForDay = dateKey === ctx.todayKey ? ctx.nowMin : 1440;
  const seg = journal.at(dateKey, min, nowForDay);
  if (!seg) return notFound(q.ask, resolved, dateKey, 'no_record');
  const ov = journal.overlayAt(dateKey, min);

  const r = baseResult(q.ask, resolved);
  r.found = true;
  r.facts.push({
    kind: 'activity', id: seg.id, name: seg.name, place: seg.place,
    from: seg.from, to: seg.to, open: !!seg.open,
    ...(seg.carried ? { carried: true } : {}), ...(seg.since ? { since: seg.since } : {}),
  });
  if (ov) r.facts.push({ kind: 'overlay', id: ov.id, name: ov.name, from: ov.from, to: ov.to });

  let where = wherePhrase(seg);
  let a = `${cnDate(dateKey)} ${resolved.clock}，${where}`;
  const block = sleepBlockAt(dateKey, day, min, nowForDay);
  if (block) {
    const bedPart = block.carried && block.since ? `前一晚 ${block.since} 睡的` : `从 ${block.from} 开始睡`;
    const wakePart = block.open ? '现在还在睡' : `${block.to} 醒`;
    a += `（${bedPart}，${wakePart}）`;
  }
  if (ov) a += `，顺便${ov.name}`;

  let related = [];
  if (block) related = block.events;
  else {
    related = (day.events || []).filter((e) => Math.abs(e.min - min) <= 20 && e.type !== 'weather' &&
      ['proactive', 'reaction', 'selfcare', 'illness', 'directive', 'disturbance', 'emotion'].includes(e.type));
  }
  related = related.slice(0, 3);
  if (related.length) {
    for (const e of related) r.facts.push(factOfEvent(e));
    a += '。' + (block ? '这期间：' : '前后还发生了：') + related.map((e) => `${e.clock} ${e.text}`).join('；');
  }
  a += '。';
  r.answer = a;
  r.headline = `${resolved.clock} ${where}${ov ? '（顺便' + ov.name + '）' : ''}`;
  r.note = 'found=true，只能照 facts 里的说法回答，不要补充 facts 里没有的细节。';
  return r;
}

function answerTimeline(q, ctx, resolved) {
  const { dateKey } = resolved;
  const day = journal.loadDay(dateKey);
  if (!day) return notFound(q.ask, resolved, dateKey, 'no_log');
  const nowForDay = dateKey === ctx.todayKey ? ctx.nowMin : 1440;
  let fromMin = q.from ? journal.toMin(q.from) : 0;
  let toMin = q.to ? journal.toMin(q.to) : 1440;
  if (dateKey === ctx.todayKey) toMin = Math.min(toMin, Math.max(nowForDay, fromMin));
  if (dateKey === ctx.todayKey && fromMin > ctx.nowMin) return notFound(q.ask, resolved, dateKey, 'future_time');

  const segs = journal.resolveSegments(day, nowForDay);
  const overlays = day.overlays || [];
  const inRange = segs.filter((s) => s.toMin > fromMin && s.fromMin < toMin && s.toMin > s.fromMin);
  if (!inRange.length) {
    const r = baseResult(q.ask, resolved);
    r.found = true; r.yes = false; r.headline = '这段时间没有活动记录';
    r.answer = `${cnDate(dateKey)}${q.from || q.to ? ` ${q.from || '00:00'}–${q.to || '24:00'}` : ''}没有活动记录。`;
    r.note = 'found=true 但没有活动，照实说这段时间没有记录。';
    return r;
  }

  const r = baseResult(q.ask, resolved);
  r.found = true; r.yes = true;
  for (const s of inRange) {
    const ovs = overlays.filter((o) => o.fromMin < s.toMin && o.toMin > s.fromMin).map((o) => o.name);
    r.facts.push({
      kind: 'activity', id: s.id, name: s.name, place: s.place,
      from: s.from, to: s.to, ...(s.open ? { open: true } : {}),
      ...(ovs.length ? { overlays: ovs } : {}),
    });
  }
  const piece = (s) => {
    const nm = s.name && s.place && !s.name.includes(s.place) ? `${s.name}（${s.place}）` : s.name;
    return `${s.from}–${s.to} ${nm}`;
  };
  let picked = inRange.filter((s) => s.toMin - s.fromMin >= 5);
  if (!picked.length) picked = inRange;
  let truncated = false;
  if (picked.length > 16) {
    picked = picked.slice().sort((a, b) => (b.toMin - b.fromMin) - (a.toMin - a.fromMin)).slice(0, 16).sort((a, b) => a.fromMin - b.fromMin);
    truncated = true;
  }
  const rangeTxt = q.from || q.to ? ` ${q.from || '00:00'}–${q.to || (dateKey === ctx.todayKey ? ctx.nowClock : '24:00')}` : '';
  r.answer = `${cnDate(dateKey)}${rangeTxt}：` + picked.map(piece).join('，') + (truncated ? ' 等' : '') + '。';
  r.headline = `${cnDate(dateKey)}共 ${inRange.length} 段活动`;
  r.note = 'found=true，只能照 facts 里的时间段和活动回答，不要补充 facts 里没有的细节。';
  return r;
}

function answerDid(q, ctx, resolved) {
  const { dateKey } = resolved;
  const day = journal.loadDay(dateKey);
  if (!day) return notFound(q.ask, resolved, dateKey, 'no_log');
  const group = ACTIVITY_GROUPS[q.activity];
  const segs = journal.resolveSegments(day, 1440);
  const matches = segs.filter((s) => group.ids.includes(s.id) && s.toMin > s.fromMin);
  const r = baseResult(q.ask, resolved);
  r.found = true;
  r.yes = matches.length > 0;
  for (const m of matches) {
    r.facts.push({ kind: 'activity', id: m.id, name: m.name, place: m.place, from: m.from, to: m.to });
  }
  if (matches.length) {
    r.headline = `有：${group.neg}`;
    r.answer = `${cnDate(dateKey)}：${group.neg}了——` + matches.map((m) => `${m.from}–${m.to} ${m.name}${m.place && !m.name.includes(m.place) ? '（' + m.place + '）' : ''}`).join('、') + '。';
  } else {
    r.headline = `没有${group.neg}`;
    r.answer = `没有，${cnDate(dateKey)}那天没${group.neg}。`;
  }
  r.note = 'found=true：yes 就是准确答案，照 answer 说，不要改。';
  return r;
}

function answerHappened(q, ctx, resolved) {
  const { dateKey } = resolved;
  const day = journal.loadDay(dateKey);
  if (!day) return notFound(q.ask, resolved, dateKey, 'no_log');
  const spec = EVENT_KINDS[q.event];
  const items = spec.match(day);
  const r = baseResult(q.ask, resolved);
  r.found = true;
  r.yes = items.length > 0;
  for (const e of items.slice(0, 8)) r.facts.push(factOfEvent(e));
  if (items.length) {
    r.headline = `有：${spec.neg}`;
    r.answer = `有。${cnDate(dateKey)}：` + items.slice(0, 4).map((e) => `${e.clock} ${e.text}`).join('；') +
      (items.length > 4 ? `（共 ${items.length} 次）` : '') + '。';
  } else {
    r.headline = `没有${spec.neg}`;
    r.answer = `没有，${cnDate(dateKey)}那天没${spec.neg}。`;
  }
  r.note = 'found=true：yes 就是准确答案，照 answer 说，不要改。';
  return r;
}

function answerSleep(q, ctx, resolved) {
  const { dateKey } = resolved;
  const day = journal.loadDay(dateKey);
  if (!day) return notFound(q.ask, resolved, dateKey, 'no_log');
  const si = journal.sleepInfo(dateKey, {
    todayNowMin: dateKey === ctx.todayKey ? ctx.nowMin : 1440,
  });
  if (!si) {
    // 今晚正在睡（还没醒）时给个当前状态
    if (dateKey === ctx.todayKey && ctx.live && ctx.live.world && ctx.live.world.activity &&
        (ctx.live.world.activity.id === 'sleeping' || ctx.live.world.activity.id === 'night_awake')) {
      const r = baseResult(q.ask, resolved);
      r.found = true;
      r.yes = true;
      const act = ctx.live.world.activity;
      r.facts.push({ kind: 'sleep', ongoing: true, bedClock: act.since || null, wakeClock: null });
      r.answer = `现在正在睡（${act.since ? act.since + ' 左右开始的' : '已经睡下了'}），还没醒，没有完整的睡眠记录。`;
      r.headline = '还在睡，没醒';
      r.note = 'found=true，照 answer 说，不要编睡眠数据。';
      return r;
    }
    return notFound(q.ask, resolved, dateKey, 'no_sleep_data');
  }
  const r = baseResult(q.ask, resolved);
  r.found = true;
  const night = si.night || {};
  const quality = night.quality != null ? journal.qualityText(night.quality)
    : si.asleepMin >= 420 ? '睡得不错' : si.asleepMin >= 360 ? '睡得还行' : si.asleepMin >= 300 ? '睡得一般' : '睡得不太好';
  const sleepFact = {
    kind: 'sleep', bedtime: si.bedClock, wakeTime: si.wakeClock,
    asleepText: durText(si.asleepMin), asleepMin: Math.round(si.asleepMin),
    awakeMin: Math.round(si.awakeMin),
    awakenings: night.awakenings != null ? night.awakenings : null,
    nightmares: night.nightmares != null ? night.nightmares : null,
    dreams: night.dreams != null ? night.dreams : null,
    qualityText: quality, partial: !!si.partial, ongoing: !!si.ongoing,
  };
  r.facts.push(sleepFact);
  for (const e of si.events.slice(0, 6)) r.facts.push(factOfEvent(e));

  let a = `${cnDate(dateKey)}那晚：`;
  if (si.partial) a += '（日志从当天 00:00 才开始，入睡时刻不清楚）';
  a += `${si.bedClock || '?'} 睡的，${si.wakeClock ? si.wakeClock + ' 醒' : '还没醒'}，`;
  a += si.ongoing ? '目前睡着约 ' + durText(si.asleepMin) : '睡着约 ' + durText(si.asleepMin);
  if (night.awakenings) a += `，夜里醒 ${night.awakenings} 次` + (si.awakeMin ? `共 ${Math.round(si.awakeMin)} 分钟` : '');
  if (si.partial && night.insomniaMin) a += `，失眠约 ${Math.round(night.insomniaMin)} 分钟`;
  const mentioned = [];
  for (const e of si.events) {
    if (mentioned.length >= 3) break;
    if (e.kind === 'nightmare') mentioned.push(`${e.clock} 做过一次噩梦惊醒${e.scene ? `（「${e.scene}」）` : ''}`);
    else if (e.kind === 'insomnia') mentioned.push(`${e.clock} 翻来覆去睡不着`);
    else if (e.type === 'proactive' && e.reason === 'night_wake') mentioned.push(`${e.clock} 半夜没忍住发了条消息`);
    else if (e.kind === 'held_back') mentioned.push(`${e.clock} 醒着纠结要不要发消息，最后忍住了`);
  }
  if (mentioned.length) a += '；' + mentioned.join('；');
  a += `。整体${quality}。`;
  r.answer = a;
  r.headline = `睡了约 ${durText(si.asleepMin)}，${quality}`;
  r.note = 'found=true，只能照 facts 里的睡眠数据回答，不要补充 facts 里没有的细节。';
  return r;
}

function answerLatest(q, ctx) {
  const resolved = { dateKey: ctx.todayKey, weekdayName: journal.weekdayNameOf(ctx.todayKey), clock: ctx.nowClock };
  const r = baseResult(q.ask, resolved);
  r.found = true; r.yes = true;
  const live = ctx.live || {};
  const w = live.world;
  let seg = null;
  if (w && w.activity) {
    seg = {
      id: w.activity.id, name: w.activity.name, place: (w.place && w.place.name) || '',
      from: w.activity.since || '', to: w.activity.until || '',
    };
  } else {
    const day = journal.loadDay(ctx.todayKey);
    if (day) {
      const s = journal.at(ctx.todayKey, ctx.nowMin, ctx.nowMin);
      if (s) seg = { id: s.id, name: s.name, place: s.place, from: s.from, to: s.to };
    }
  }
  if (seg) {
    r.facts.push({ kind: 'activity', id: seg.id, name: seg.name, place: seg.place, from: seg.from, to: seg.to });
  }
  const ov = w && w.overlay && w.overlay.active ? w.overlay : null;
  if (ov) r.facts.push({ kind: 'overlay', id: ov.id, name: ov.name, from: ov.from, to: ov.until });

  let a = `现在 ${ctx.nowClock}，`;
  if (seg) a += wherePhrase(seg);
  else a += '没在做什么特别的事';
  if (ov) a += `，顺便${ov.name}`;
  a += '。';

  const day = journal.loadDay(ctx.todayKey);
  let recent = [];
  if (day) {
    recent = (day.events || []).filter((e) => e.min >= ctx.nowMin - 90 && e.min <= ctx.nowMin &&
      ['proactive', 'reaction', 'selfcare', 'illness', 'directive'].includes(e.type));
    recent = recent.slice(-3);
  }
  for (const e of recent) r.facts.push(factOfEvent(e));
  if (recent.length) a += '刚才：' + recent.map((e) => `${e.clock} ${e.text}`).join('；') + '。';
  r.answer = a;
  r.headline = seg ? `现在在${seg.place ? seg.place : ''}${seg.name}` : '现在没事';
  r.note = 'found=true，只能照 facts 里的现状回答，不要补充 facts 里没有的细节。';
  return r;
}

// ── 日期换算 ─────────────────────────────────────────────────────────────────
function resolveDateKey(q, ctx) {
  if (q.day === 'today') return ctx.todayKey;
  if (q.day === 'yesterday') return journal.shiftDate(ctx.todayKey, -1);
  if (q.day === 'day_before') return journal.shiftDate(ctx.todayKey, -2);
  if (q.day === 'date') return q.date;
  if (q.day === 'last_night') {
    const today = journal.loadDay(ctx.todayKey);
    if (today && today.meta && today.meta.wake && today.meta.wakeMin != null && today.meta.wakeMin <= ctx.nowMin) return ctx.todayKey;
    return journal.shiftDate(ctx.todayKey, -1);
  }
  return null;
}

// ── 入口 ─────────────────────────────────────────────────────────────────────
function handle(body, ctx) {
  const q0 = body && typeof body === 'object' && body.query !== undefined ? body.query : null;
  const v = validateQuery(q0);
  if (!v.ok) return { ok: false, schema: SCHEMA, error: v.error };
  const q = v.q;

  if (q.ask === 'latest') return answerLatest(q, ctx);

  const dateKey = resolveDateKey(q, ctx);
  const resolved = {
    dateKey,
    weekdayName: journal.weekdayNameOf(dateKey),
    ...(q.clock ? { clock: q.clock } : {}),
  };
  if (!dateKey || dateKey > ctx.todayKey) return notFound(q.ask, resolved, dateKey || '?', 'future');

  if (q.ask === 'status_at') return answerStatusAt(q, ctx, resolved);
  if (q.ask === 'timeline') return answerTimeline(q, ctx, resolved);
  if (q.ask === 'did') return answerDid(q, ctx, resolved);
  if (q.ask === 'happened') return answerHappened(q, ctx, resolved);
  if (q.ask === 'sleep') return answerSleep(q, ctx, resolved);
  return { ok: false, schema: SCHEMA, error: '未知 ask' };
}

/** GET /recall 说明书（给调用方 / 大模型看） */
function schema() {
  return {
    schema: SCHEMA,
    endpoint: 'POST /recall',
    body: { query: { ask: '必填', day: '见 dayTokens', date: 'YYYY-MM-DD（仅 day="date" 时）', clock: 'HH:MM（status_at 必填）', from: 'HH:MM（timeline 可选）', to: 'HH:MM（timeline 可选）', activity: 'did 必填，见 activities', event: 'happened 必填，见 events' } },
    hardRules: [
      'query 里不能出现数字（数量/强度/分钟数都不行），时间写成 "HH:MM" 字符串，日期写成 "YYYY-MM-DD" 字符串',
      '只能填上面列出的字段；未知 ask / 未知枚举 / 多余字段 / 非法时间 → 400',
      '拿到的 found=true 时只能照 facts 说；found=false 时直接说记不清，不要编',
    ],
    asks: {
      status_at: '某天某个时刻在做什么、在哪、顺便做什么（day + clock）',
      timeline: '某天或某段时长的活动安排（day，可选 from/to）',
      did: '某天有没有做过某类活动（day + activity）',
      happened: '某天有没有发生过某类事件（day + event）',
      sleep: '某晚睡得怎么样：几点睡、几点醒、睡多久、噩梦/失眠（day=last_night 或具体某天早上醒来的那一晚）',
      latest: '现在 / 刚才在干嘛（不需要其它字段）',
    },
    dayTokens: {
      today: '今天', yesterday: '昨天', day_before: '前天',
      last_night: '最近一晚（今天早上已经醒了算今天，否则算昨天）', date: '具体日期，配合 date:"YYYY-MM-DD"',
    },
    clock: '"HH:MM" 24 小时制两位补零，如 "06:00"、"23:30"',
    activities: Object.fromEntries(Object.entries(ACTIVITY_GROUPS).map(([k, v]) => [k, v.neg])),
    events: Object.fromEntries(Object.entries(EVENT_KINDS).map(([k, v]) => [k, v.neg])),
    examples: [
      { query: { ask: 'status_at', day: 'today', clock: '06:00' } },
      { query: { ask: 'status_at', day: 'yesterday', clock: '15:00' } },
      { query: { ask: 'timeline', day: 'today' } },
      { query: { ask: 'timeline', day: 'yesterday', from: '14:00', to: '18:00' } },
      { query: { ask: 'did', day: 'today', activity: 'study' } },
      { query: { ask: 'happened', day: 'last_night', event: 'nightmare' } },
      { query: { ask: 'sleep', day: 'last_night' } },
      { query: { ask: 'latest' } },
      { query: { ask: 'did', day: 'date', date: '2026-12-10', activity: 'net' } },
    ],
    result: {
      schema: SCHEMA, ask: '原样返回', resolved: { dateKey: 'YYYY-MM-DD', weekdayName: '周一', clock: 'HH:MM（有则带）' },
      found: 'true=日志里有记录；false=没记录（看 missing / note）', yes: 'did / happened 专用：到底有没有',
      headline: '一句话结论', facts: '结构化事实数组（kind: activity/overlay/event/sleep）',
      answer: '引擎拼好的中文事实句（可直接用，也可照着它润色）',
      missing: 'no_log / future / future_time / no_record / no_sleep_data / null',
      note: '给对话模型的提示（找不到时别编）',
    },
  };
}

module.exports = { SCHEMA, ASKS, DAY_TOKENS, ACTIVITY_GROUPS, EVENT_KINDS, validateQuery, handle, schema };