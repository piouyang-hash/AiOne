'use strict';

/**
 * journal.js —— 人物日志（人物连贯性 v1 的「记忆底账」）
 *
 * 引擎每发一条事件就调 record(evt)，按天记成 out/journal/YYYY-MM-DD.json：
 *   timeline —— 当天实际的主活动区间（分钟精度，覆盖 00:00–24:00；跨午夜睡眠记 carried + since）
 *   overlays —— 副事件区间（一边吃饭一边看动漫…）
 *   events   —— 小事件摘要（噩梦 / 失眠 / 吃药 / 主动消息 / 用户消息…），只写「人话」文本，不存身体数值
 *   meta     —— 当天作息的少量事实（起床、昨夜睡眠小结）
 *
 * 只记「发生过什么」，不做语义判断、不存 state 快照、不存激素/数值。
 * 查询层在 recall.js：journal 只提供读日志的小工具（at / timeline / events / sleepInfo）。
 *
 * 日文件结构（schema: mind.journal.v1）：
 * {
 *   schema, dateKey, weekdayName, season, weather, dayType,
 *   timeline: [{ id, name, placeId, place, fromMin, toMin, from, to, planTo, planToMin, by, why, canReply, carried?, since? }],
 *   overlays: [{ id, name, fromMin, toMin, from, to, minutes, main }],
 *   events:   [{ clock, min, type, kind, text, ...(userText/scene/reason/…) }],
 *   meta:     { wake, wakeMin, season, weather, night: { bedClock, wakeClock, asleepMin, awakeMin, insomniaMin, awakenings, nightmares, dreams, quality } }
 * }
 * timeline 的 toMin 为 null 表示「这一段还开着」（当前活动）；下一个活动开始时收口。
 */

const fs = require('fs');
const path = require('path');

const SCHEMA = 'mind.journal.v1';
const DAY_NAMES = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];

let DIR = null;
const cache = {};      // dateKey -> day 对象
const dirty = {};      // 不单独追踪，直接 saveDay

// ── 时间小工具 ────────────────────────────────────────────────────────────────
function pad2(n) { return String(n).padStart(2, '0'); }
function normClock(s) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(String(s == null ? '' : s).trim());
  if (!m) return null;
  const h = Number(m[1]), mi = Number(m[2]);
  if (h < 0 || h > 24 || mi < 0 || mi > 59) return null;
  return pad2(h) + ':' + pad2(mi);
}
function toMin(clock) {
  const c = normClock(clock);
  if (!c) return null;
  const [h, m] = c.split(':').map(Number);
  return h * 60 + m;
}
function fmtClock(min) {
  const v = Math.max(0, Math.min(1440, Math.round(Number(min) || 0)));
  if (v >= 1440) return '24:00';
  return pad2(Math.floor(v / 60)) + ':' + pad2(v % 60);
}
function weekdayNameOf(dateKey) {
  const [y, m, d] = String(dateKey).split('-').map(Number);
  if (!y || !m || !d) return '';
  return DAY_NAMES[new Date(Date.UTC(y, m - 1, d)).getUTCDay()] || '';
}
function dateKeyOf(evt) {
  if (!evt) return null;
  if (evt.dateKey) return evt.dateKey;
  if (evt.type === 'weather' && evt.date && evt.date.dateKey) return evt.date.dateKey;
  if (evt.state && evt.state.date && evt.state.date.dateKey) return evt.state.date.dateKey;
  if (evt.date && evt.date.dateKey) return evt.date.dateKey;
  return null;
}

// ── 初始化 / 清空 ────────────────────────────────────────────────────────────
function init(opts) {
  const dir = (opts && opts.dir) || path.join(__dirname, 'out', 'journal');
  DIR = dir;
  try { fs.mkdirSync(DIR, { recursive: true }); } catch { /* ignore */ }
  for (const k of Object.keys(cache)) delete cache[k];
}
function dirPath() { return DIR; }
function dayFile(dateKey) { return path.join(DIR, dateKey + '.json'); }

function clearAll() {
  if (!DIR) return;
  try {
    for (const f of fs.readdirSync(DIR)) {
      if (/^\d{4}-\d{2}-\d{2}\.json$/.test(f)) { try { fs.unlinkSync(path.join(DIR, f)); } catch { /* ignore */ } }
    }
  } catch { /* ignore */ }
  for (const k of Object.keys(cache)) delete cache[k];
}

// ── 读写 ─────────────────────────────────────────────────────────────────────
function newDay(dateKey, evt, min) {
  const st = (evt && evt.state) || {};
  const day = {
    schema: SCHEMA,
    dateKey,
    weekdayName: (st.date && st.date.weekdayName) || (evt && evt.date && evt.date.weekdayName) || weekdayNameOf(dateKey),
    season: (st.date && st.date.season && st.date.season.name) || (evt && evt.season && evt.season.name) || '',
    weather: (st.weather && st.weather.name) || (evt && evt.weather && evt.weather.name) || '',
    dayType: (st.world && st.world.dayType) || '',
    timeline: [],
    overlays: [],
    events: [],
    meta: { wake: null, wakeMin: null, night: null },
  };
  // 跨午夜：00:00 时上一晚的活动还在继续（通常是 sleeping，since 是昨晚入睡时刻）
  const w = st.world;
  const act = w && w.activity;
  if (act && act.id) {
    const since = normClock(act.since);
    if (since && (since !== '00:00' || (min != null && min > 0))) {
      const overnight = since >= '18:00' || (min != null && min <= 300);
      const fromMin = overnight ? 0 : Math.min(min != null ? min : 0, toMin(since) || 0);
      const until = normClock(act.until);
      const untilMin = until && until !== '00:00' ? toMin(until) : null;
      day.timeline.push({
        id: act.id, name: act.name,
        placeId: w.place ? w.place.id : null, place: w.place ? w.place.name : '',
        fromMin, toMin: null, from: fmtClock(fromMin), to: null,
        planTo: untilMin != null ? until : null, planToMin: untilMin,
        by: act.by || 'carry', why: null, canReply: act.canReply !== false,
        carried: true, since: since !== '00:00' ? since : null,
      });
    }
  }
  return day;
}

function saveDay(day) {
  if (!DIR || !day) return;
  try { fs.writeFileSync(dayFile(day.dateKey), JSON.stringify(day)); } catch { /* ignore */ }
}

function loadDay(dateKey) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(String(dateKey || ''))) return null;
  if (cache[dateKey]) return cache[dateKey];
  if (!DIR) return null;
  try {
    const raw = fs.readFileSync(dayFile(dateKey), 'utf8');
    const d = JSON.parse(raw);
    if (!d || d.schema !== SCHEMA) return null;
    cache[dateKey] = d;
    return d;
  } catch { return null; }
}

function ensureDay(dateKey, evt, min) {
  const got = loadDay(dateKey);
  if (got) return got;
  // 新建这一天：先把缓存里更早、还开着的天收口到 24:00
  for (const k of Object.keys(cache)) {
    if (k < dateKey) {
      const prev = cache[k];
      const last = prev.timeline[prev.timeline.length - 1];
      if (last && last.toMin == null) {
        last.toMin = 1440; last.to = '24:00';
        const lastOv = prev.overlays[prev.overlays.length - 1];
        if (lastOv && lastOv.toMin > 1440) lastOv.toMin = 1440;
        saveDay(prev);
      }
    }
  }
  const day = newDay(dateKey, evt, min);
  cache[dateKey] = day;
  return day;
}

function listDays() {
  if (!DIR) return [];
  try {
    return fs.readdirSync(DIR)
      .filter((f) => /^\d{4}-\d{2}-\d{2}\.json$/.test(f))
      .map((f) => f.slice(0, 10))
      .sort();
  } catch { return []; }
}
function firstDay() { const l = listDays(); return l.length ? l[0] : null; }
function lastDay() { const l = listDays(); return l.length ? l[l.length - 1] : null; }

// ── 事件 → 日志文本（只写人话，不复用带数值/emoji 的 detail）────────────────────
const REASON_TEXT = {
  longing: '想对方了',
  bored: '有点无聊',
  unanswered_followup: '没等到回复，又追问了一次',
  share_state: '想分享此刻的状态',
  deferred_reply: '补回之前没来得及回的话',
  night_wake: '半夜醒着没忍住',
};
const MED_TEXT = { cold: '感冒药', antipyretic: '退烧药' };
const SYMPTOM_TEXT = { sneeze: '打了个喷嚏', cough: '咳了几声', nose: '鼻子堵得厉害，擤了擤鼻涕' };

function actNameOf(evt) {
  const w = evt && evt.state && evt.state.world;
  return (w && w.activity && w.activity.name) || '';
}

/** 把一条引擎事件压成小事件 {type, kind, text, ...}；返回 null 表示不记（天气/生理期/纯噪声） */
function narrate(evt) {
  const t = evt.type, k = evt.kind;
  if (t === 'disturbance') {
    if (k === 'dream') return { type: t, kind: k, text: `做梦：${evt.scene || '做了个梦'}` };
    if (k === 'nightmare') return { type: t, kind: k, text: `做噩梦惊醒「${evt.scene || ''}」`, scene: evt.scene || '' };
    if (k === 'wake') return { type: t, kind: k, text: '半夜迷迷糊糊醒了一下' };
    if (k === 'insomnia') return { type: t, kind: k, text: '翻来覆去睡不着（失眠）' };
    if (k === 'back_to_sleep') return { type: t, kind: k, text: '困意又上来，睡着了' };
    if (k === 'held_back') return { type: t, kind: k, text: '半夜拿着手机纠结要不要发消息，最后还是忍住了' };
    return null; // restless / deliberation / sleep_report 不入事件流
  }
  if (t === 'illness') {
    if (k === 'onset') return { type: t, kind: k, text: '感冒了，嗓子干、鼻子堵' };
    if (k === 'worse') return { type: t, kind: k, text: '感冒最难受的时候，流鼻涕还低烧' };
    if (k === 'turning') return { type: t, kind: k, text: '感冒开始好转了' };
    if (k === 'recovered') return { type: t, kind: k, text: '感冒好了' };
    if (k === 'fever_up') return { type: t, kind: k, text: '发烧了', tempC: evt.tempC };
    if (k === 'fever_down') return { type: t, kind: k, text: '退烧了', tempC: evt.tempC };
    if (k === 'medicine') return { type: t, kind: k, text: `吃了${MED_TEXT[evt.med] || '药'}`, med: evt.med || null };
    if (k === 'fit') return { type: t, kind: k, text: SYMPTOM_TEXT[evt.symptom] || '感冒不舒服', symptom: evt.symptom || null };
    return null;
  }
  if (t === 'selfcare') {
    if (k === 'eat') return { type: t, kind: k, text: '自己弄了点吃的' };
    if (k === 'water') return { type: t, kind: k, text: '喝了杯水' };
    if (k === 'hotspring') return { type: t, kind: k, text: '去泡了温泉放松一下' };
    return null;
  }
  if (t === 'proactive') {
    return { type: t, kind: 'proactive', text: `主动发了条消息（${REASON_TEXT[evt.reason] || '想说话'}）`, reason: evt.reason || null };
  }
  if (t === 'reaction') {
    const txt = String(evt.userText || '').slice(0, 60);
    if (k === 'blocked') {
      const a = actNameOf(evt);
      return { type: t, kind: 'blocked', text: `用户发来消息「${txt}」，当时正在${a || '忙'}，不能回`, userText: txt, canReply: false };
    }
    if (k === 'user_message' || k === 'user_replied') {
      return { type: t, kind: 'user_message', text: `回复了用户的消息「${txt}」`, userText: txt, canReply: true };
    }
    return null; // semantic 后补判定不单列
  }
  if (t === 'directive') {
    const d = evt.directive || {};
    const label = d.label || d.activity || '';
    if (k === 'accepted') return { type: t, kind: k, text: `用户让我${label || '去做事'}`, directiveLabel: label };
    if (k === 'started') return { type: t, kind: k, text: `听用户的，去${d.activity || label || '做事'}`, directiveLabel: label || d.activity || '' };
    return null;
  }
  if (t === 'emotion') {
    if (k === 'ignored') return { type: t, kind: k, text: '发出去的消息一直没等到回复' };
    if (k === 'deferred_message_seen') {
      const a = actNameOf(evt);
      return { type: t, kind: k, text: `看到了之前${a ? '在' + a + '时' : ''}没来得及看的消息` };
    }
    return null; // wake 交给 sleep_report 的 meta.wake
  }
  return null;
}

// ── 记录入口：daemon.emit 里统一调这里 ───────────────────────────────────────
function record(evt) {
  if (!DIR || !evt || !evt.type) return;
  const dateKey = dateKeyOf(evt);
  if (!dateKey) return;
  const clock = normClock(evt.clock) || '00:00';
  const min = toMin(clock);
  const day = ensureDay(dateKey, evt, min);
  const st = evt.state || {};
  if (st.date && st.date.season && st.date.season.name) day.season = st.date.season.name;
  if (st.date && st.date.weekdayName) day.weekdayName = st.date.weekdayName;
  if (st.weather && st.weather.name) day.weather = st.weather.name;
  if (st.world && st.world.dayType) day.dayType = st.world.dayType;

  if (evt.type === 'weather') {
    day.season = (evt.season && evt.season.name) || day.season;
    day.weather = (evt.weather && evt.weather.name) || day.weather;
    if (evt.date && evt.date.weekdayName) day.weekdayName = evt.date.weekdayName;
    saveDay(day);
    return;
  }
  if (evt.type === 'profile') return;

  if (evt.type === 'activity') {
    const fromC = normClock(evt.from) || clock;
    const fromMin = Math.max(0, Math.min(1440, toMin(fromC)));
    const untilC = evt.until ? normClock(evt.until) : null;
    let planToMin = null;
    if (untilC) {
      planToMin = toMin(untilC);
      if (planToMin <= fromMin) planToMin = planToMin === 0 ? 1440 : null;
    }
    const last = day.timeline[day.timeline.length - 1];
    const seg = {
      id: evt.activityId, name: evt.activity,
      placeId: evt.place ? evt.place.id : null, place: evt.place ? evt.place.name : '',
      fromMin, toMin: null, from: fmtClock(fromMin), to: null,
      planTo: untilC, planToMin,
      by: evt.by || null, why: evt.why || null, canReply: evt.canReply !== false,
    };
    if (last && fromMin < last.fromMin) {
      // 迟到的重复锚点（例如过了午夜才补发的睡眠锚点 from=00:00）：当前段已经在走，不往回改
      if (last.toMin == null && last.id === seg.id && seg.planToMin != null) {
        last.planTo = seg.planTo; last.planToMin = seg.planToMin;
      }
      saveDay(day);
      return;
    }
    if (last && last.toMin == null && fromMin === last.fromMin) {
      // 同一时刻的重复起始（例如 00:00 的睡眠锚点覆盖 cross-midnight 的 carried 段）
      if (last.id === seg.id) {
        if (last.carried) { seg.carried = true; if (last.since) seg.since = last.since; }
        day.timeline[day.timeline.length - 1] = seg;
      } else {
        day.timeline[day.timeline.length - 1] = seg;
      }
    } else {
      if (last && last.toMin == null) { last.toMin = fromMin; last.to = fmtClock(fromMin); }
      day.timeline.push(seg);
    }
    saveDay(day);
    return;
  }

  if (evt.type === 'overlay') {
    const ov = evt.overlay;
    if (!ov || !ov.id) return;
    const fromC = normClock(ov.from) || clock;
    const fromMin = Math.max(0, Math.min(1440, toMin(fromC)));
    let toMinV = normClock(ov.until) != null ? toMin(normClock(ov.until)) : fromMin + (Number(ov.minutes) || 0);
    if (toMinV <= fromMin) toMinV += 1440;
    toMinV = Math.min(1440, toMinV);
    if (toMinV <= fromMin) return;
    const lastOv = day.overlays[day.overlays.length - 1];
    if (lastOv && lastOv.id === ov.id && lastOv.fromMin === fromMin) return;
    day.overlays.push({
      id: ov.id, name: ov.name,
      fromMin, toMin: toMinV, from: fmtClock(fromMin), to: fmtClock(toMinV),
      minutes: Math.round(toMinV - fromMin),
      main: (evt.main && evt.main.activityId) || null,
    });
    saveDay(day);
    return;
  }

  if (evt.type === 'disturbance' && evt.kind === 'sleep_report') {
    const ln = evt.lastNight || {};
    day.meta.night = {
      bedClock: ln.bedClock || null, wakeClock: ln.wakeClock || null,
      asleepMin: ln.asleepMin != null ? ln.asleepMin : null,
      awakeMin: ln.awakeMin != null ? ln.awakeMin : null,
      insomniaMin: ln.insomniaMin != null ? ln.insomniaMin : null,
      awakenings: ln.awakenings != null ? ln.awakenings : null,
      nightmares: ln.nightmares != null ? ln.nightmares : null,
      dreams: ln.dreams != null ? ln.dreams : null,
      quality: ln.quality != null ? ln.quality : null,
    };
    if (ln.wakeClock) { day.meta.wake = ln.wakeClock; day.meta.wakeMin = toMin(ln.wakeClock); }
    saveDay(day);
    return;
  }
  if (evt.type === 'emotion' && evt.kind === 'wake') {
    if (!day.meta.wake) { day.meta.wake = clock; day.meta.wakeMin = min; }
  }

  const item = narrate(evt);
  if (!item) return;
  item.clock = clock;
  item.min = min;
  day.events.push(item);
  saveDay(day);
}

// ── 读日志的小工具（recall 用）────────────────────────────────────────────────
/** 把区间解析成带确定 to 的列表：还开着的段用 nowMin（默认 1440）收口 */
function resolveSegments(day, nowMin) {
  if (!day) return [];
  const end = nowMin != null ? nowMin : 1440;
  return day.timeline.map((s) => {
    let to = s.toMin;
    if (to == null) to = Math.max(s.fromMin, s.planToMin != null ? Math.min(end, Math.max(s.planToMin, end)) : end);
    return Object.assign({}, s, { toMin: to, to: fmtClock(to), open: s.toMin == null });
  });
}
function timeline(dateKey, nowMin) {
  const day = loadDay(dateKey);
  if (!day) return null;
  return resolveSegments(day, nowMin);
}
function at(dateKey, min, nowMin) {
  const segs = timeline(dateKey, nowMin);
  if (!segs) return null;
  for (let i = 0; i < segs.length; i++) {
    const s = segs[i];
    if (min >= s.fromMin && min < s.toMin) return s;
  }
  // 边界：正好落在最后一段末尾
  for (let i = segs.length - 1; i >= 0; i--) {
    const s = segs[i];
    if (min >= s.fromMin && min <= s.toMin) return s;
  }
  return null;
}
function overlayAt(dateKey, min) {
  const day = loadDay(dateKey);
  if (!day) return null;
  const list = day.overlays || [];
  for (let i = 0; i < list.length; i++) {
    const o = list[i];
    if (min >= o.fromMin && min < o.toMin) return o;
  }
  return null;
}
function eventsOf(dateKey) {
  const day = loadDay(dateKey);
  return day ? day.events || [] : null;
}

function qualityText(q) {
  if (q == null) return '';
  if (q >= 0.8) return '睡得不错';
  if (q >= 0.6) return '睡得还行';
  if (q >= 0.4) return '睡得一般';
  return '睡得不太好';
}

/**
 * 某一早（dateKey 这一天的早上）的睡眠小结：
 * 从「昨晚入睡 → 今天醒来」的连续睡眠块算：入睡时刻（可能落在昨天）、睡着总时长、夜醒时长、夜里的小事件。
 * 返回 null 表示没有睡眠数据。
 */
function sleepInfo(dateKey, opts) {
  const day = loadDay(dateKey);
  if (!day) return null;
  const prevKey = shiftDate(dateKey, -1);
  const prev = loadDay(prevKey);
  const segsToday = resolveSegments(day, opts && opts.todayNowMin != null ? opts.todayNowMin : 1440);
  const segsPrev = prev ? resolveSegments(prev, 1440) : [];

  // 今早的睡眠块：从 00:00 起连续的 sleeping / night_awake
  const sleepIds = { sleeping: 1, night_awake: 1 };
  let morning = [];
  for (const s of segsToday) {
    if (sleepIds[s.id] && s.fromMin <= (morning.length ? morning[morning.length - 1].toMin : 0) + 1) morning.push(s);
    else break;
  }
  const startedWithSleep = morning.length > 0 && morning[0].fromMin === 0;

  // 昨天傍晚之后接上的连续睡眠（跨午夜）
  let evening = [];
  if (startedWithSleep && segsPrev.length) {
    for (let i = segsPrev.length - 1; i >= 0; i--) {
      const s = segsPrev[i];
      if (!sleepIds[s.id]) break;
      if (s.fromMin < 12 * 60 && evening.length === 0) break;
      evening.unshift(s);
      if (s.fromMin < 12 * 60) break;
    }
    // 只保留 12:00 之后开始的（更早的是午休/前一晚）
    if (evening.length && evening[0].fromMin < 12 * 60) evening = [];
  }

  const block = evening.concat(morning);
  const ongoing = startedWithSleep && morning.length > 0 && morning[morning.length - 1].open && day.meta.wake == null;
  if (!block.length && !(day.meta.wake != null)) return null;

  let bedClock = null, partial = false;
  if (evening.length) bedClock = evening[0].from;
  else if (morning.length) {
    bedClock = morning[0].from;
    partial = morning[0].fromMin === 0 && !morning[0].carried;
    if (morning[0].carried && morning[0].since) { bedClock = morning[0].since; partial = false; }
    else if (morning[0].carried && !morning[0].since) partial = true;
  }

  const wake = day.meta.wake || (ongoing ? null : (morning.length ? morning[morning.length - 1].to : null));
  const wakeMin = wake ? toMin(wake) : null;

  let asleepMin = 0, awakeMin = 0;
  for (const s of block) {
    const dur = Math.max(0, s.toMin - s.fromMin);
    if (s.id === 'sleeping') asleepMin += dur; else awakeMin += dur;
  }
  // 日志缺失导致入睡觉估算不出来时，用 sleep_report 里的 asleepMin 兜底
  let asl = asleepMin;
  if (partial && day.meta.night && day.meta.night.asleepMin != null) asl = day.meta.night.asleepMin;
  let awk = awakeMin;
  if (partial && day.meta.night && day.meta.night.awakeMin != null) awk = day.meta.night.awakeMin;

  // 夜里的关键小事件：昨天入睡后（若在昨天）+ 今天醒来前
  const nightKinds = { nightmare: 1, insomnia: 1, held_back: 1, wake: 1 };
  const evs = [];
  if (prev && bedClock && toMin(bedClock) != null && toMin(bedClock) > 720) {
    const bedOnPrev = toMin(bedClock);
    for (const e of (prev.events || [])) {
      if (e.min < bedOnPrev) continue;
      if (e.type === 'disturbance' && nightKinds[e.kind]) evs.push(e);
      if (e.type === 'proactive' && e.reason === 'night_wake') evs.push(e);
    }
  }
  for (const e of (day.events || [])) {
    if (wakeMin != null && e.min > wakeMin) continue;
    if (e.type === 'disturbance' && nightKinds[e.kind]) evs.push(e);
    if (e.type === 'proactive' && e.reason === 'night_wake') evs.push(e);
  }
  evs.sort((a, b) => a.min - b.min);

  return {
    dateKey,
    bedClock, wakeClock: wake, wakeMin,
    asleepMin: asl, awakeMin: awk,
    partial, ongoing,
    night: day.meta.night || null,
    events: evs,
  };
}

function shiftDate(dateKey, n) {
  const [y, m, d] = String(dateKey).split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d) + n * 86400000);
  return `${dt.getUTCFullYear()}-${pad2(dt.getUTCMonth() + 1)}-${pad2(dt.getUTCDate())}`;
}

module.exports = {
  SCHEMA,
  init, clearAll, dirPath,
  record, loadDay, saveDay, listDays, firstDay, lastDay,
  timeline, resolveSegments, at, overlayAt, eventsOf, sleepInfo,
  // 工具
  normClock, toMin, fmtClock, weekdayNameOf, shiftDate, qualityText,
};