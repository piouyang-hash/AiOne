'use strict';

/**
 * illness.js —— 疾病层 v1：感冒（common cold）
 *
 * 思路和 sleep.js（睡眠扰动）一样：给一个原本「一刀切」的状态加上内部过程和扰动。
 * 这次的新东西是「病」——它跨天、有起因、有发展、有好转、会被照顾影响、也会自己好。
 *
 * 一、怎么得上的（原因 → 暴露 → 每晚判定）
 *   exposure（受寒暴露 0..1.5）：清醒且在户外时按天气累积 ——
 *      雷阵雨 0.30 / 小雨 0.22 / 下雪 0.14 / 雾 0.05 / 阴 0.03 / 晴多云 0.02（单位：每小时）
 *      干冷天（平均气温 ≤8℃）额外按低温加一点；锻炼出汗再吹风 ×1.35；半小时到一天慢慢散发（τ=30h）
 *   免疫 immunity（0.15..0.95，基线 0.72）：往基线慢慢回；欠睡（sleepDebt>0.2）、长期压力（stress>0.45）、
 *      受寒（exposure>0.2）、正在生病都会往下拉
 *   每晚睡着后掷一次（用当天日期播种，可复现）：
 *      p = clamp(0.012 + exposure×(0.62−0.28×immunity) + max(0,0.55−immunity)×0.14 + 冬天 0.005, 0.003, 0.55)
 *   掷中了先不发作，第二天早上醒来才「发病」（昨天吹了风/没睡好 → 今早嗓子发干）；
 *   病好后 12 天内不再判定（病后免疫），避免刚好就连着再来一次。
 *
 * 二、病程（onset → peak → recovering → 好了）
 *   总时长 3–5 天（依免疫/睡眠债略有波动），进度受这些影响加减速：
 *      睡着 ×1.28、在家养病（rest_sick）×1.12、被关心过（最多 3 次，每次 +5%）、
 *      吃了感冒药 +6%、免疫高于 0.5 更快、受寒超过 0.25 会拖慢
 *   症状（0..1）：流鼻涕 / 打喷嚏 / 咳嗽 / 嗓子疼（刚发作最明显）/ 头疼 / 没力气 / 没胃口
 *   发烧：发病时掷 feverMax（免疫越低、越缺觉越容易烧），病程中段烧到最高、夜里再高一点，
 *      退烧药能临时压下去；体温 36.5 + 2.2×feverLevel（≥37.8 发「烧起来了」，降回 37.2 发「退烧了」）。
 *   写到 body.inner.sick / body.inner.fever，由 physio-core 换算成身体负担：
 *      白天困意涨得快、精力上限低、疲劳高、压力/皮质醇略高、心率快一点、水分流失快、胃口差一点。
 *
 * 三、行为和情绪
 *   planner：感冒（sick≥0.30）时不运动、不泡温泉、不去网吧开黑/上网/社团/咖啡馆/超市/打电话/散步，
 *      会选新活动 rest_sick（在家养病：恢复更快、压力降一点）；自习/写作业分数略降。
 *   吃药：病中在家醒着时，自己会吃感冒药（8–11 小时一次，缓症状 5 小时），发烧超过 37.9℃ 会吃退烧药。
 *   小症状事件（kind=fit）：打喷嚏 / 咳嗽 / 擤鼻涕，按症状权重随机（越接近高峰期越密）。
 *   情绪：发病时一点烦+一点脆弱（小脾气、安全感微降）；病中更容易委屈/烦躁一点；
 *      用户发来「关心 / 示好」语义 → 舒服一点、好得快一点（careBonus）。
 *   主动消息：病得明显（severity≥0.42）时 shareEligible 返回 'sick'，
 *      说一次「感冒了难受」要管 7 小时，不会一整天都在念叨。
 *
 * 四、给 daemon 的接口
 *   每个 tick 调 illness.tick(state, ctx)；
 *   ctx = { dtMin, now, clockMin, hour, env, dateKey, seasonId, weather, activityId, placeId, outdoor,
 *           sleeping, inNight, emit(evt) }
 *   state.illness 由 createIllnessState() 创建；view(state) 给 /status 与 snapshot.health；
 *   comfort(state) 在用户关心时调用；isSick / severityOf 给别的模块判断。
 */

const core = require('./physio-core');
const emo = require('./emotion');
const calendar = require('./calendar');

const clamp = (v, a = 0, b = 1) => Math.max(a, Math.min(b, v));
const toward = core.toward;
const r3 = (v) => Math.round(v * 1000) / 1000;
const round1 = (v) => Math.round(v * 10) / 10;
const lerp = (a, b, t) => a + (b - a) * clamp(t);
const pad2 = (n) => String(n).padStart(2, '0');
const clockStr = (m) => `${pad2(Math.floor((((m % 1440) + 1440) % 1440) / 60))}:${pad2(Math.floor(m) % 60)}`;

const COLD = {
  name: '感冒',
  minDays: 3, maxDays: 5,
  minGapDays: 12,           // 病好后 12 天内不再判定（病后免疫）
};

// 受寒暴露速率（0..1 / 小时，只算清醒且在户外的时段）
const EXPOSURE_RATE = {
  storm: 0.30, rain: 0.22, snow: 0.14, fog: 0.05,
  overcast: 0.03, cloudy: 0.02, sunny: 0.02,
};

const PHASE_NAME = { onset: '刚发作', peak: '最难受的时候', recovering: '在好转' };

// 小症状事件的文案（纯模板随机；只写进事件 detail）
const FIT_LINES = {
  sneeze: [
    '鼻子一痒，忍不住「阿嚏」打了个喷嚏，眼泪都震出来了',
    '连着打了两个喷嚏，赶紧揉了揉发酸的鼻子',
    '鼻子突然发痒，「阿嚏——」一声，把旁边的人都吓了一跳',
    '打了个喷嚏，鼻涕跟着下来了，慌忙去摸纸巾',
  ],
  cough: [
    '嗓子发痒，咳了两声，胸口有点闷',
    '忍不住干咳了几下，喉咙火辣辣的',
    '咳了好一会儿才缓过来，嗓子更哑了',
    '喉咙里像有东西挠，压着声音咳了几下',
  ],
  nose: [
    '鼻子堵得慌，抽了张纸巾擤了半天鼻涕',
    '鼻涕止不住地往下流，纸巾一连用了好几张',
    '鼻子塞得只能用嘴呼吸，头有点发沉',
    '一边吸鼻子一边找纸巾，鼻子都擦红了',
  ],
};

// ── 状态 ─────────────────────────────────────────────────────────────────────
function createIllnessState() {
  return {
    immunity: 0.72,          // 免疫 0.15..0.95
    exposure: 0,             // 受寒暴露 0..1.5（持续累积、慢慢散发）
    checkedNight: null,      // 已经在哪个 dateKey 的夜里做过「会不会感冒」判定
    lastRecoveredAtMin: null,
    active: null,            // 当前这次感冒（对象见 makeActive）
    pending: null,           // 昨晚受凉了：等天亮醒了再发作
    seq: 0,
    history: [],             // 历次感冒记录（最近 8 次）
  };
}

function ro(a, tag) {
  return calendar.mulberry32(calendar.hashStr(`${a.seed}|${tag}`))();
}

// ── 免疫 / 受寒暴露 ───────────────────────────────────────────────────────────
function updateImmunityExposure(state, st, ctx) {
  const N = state.body.inner;
  const dt = ctx.dtMin;
  const days = dt / 1440;

  // 暴露：慢慢散发（τ=30h）
  st.exposure *= Math.exp(-dt / (60 * 30));

  // 清醒在户外：按天气累积
  if (!ctx.sleeping && !ctx.inNight && ctx.outdoor && ctx.weather) {
    const w = ctx.weather;
    let rate = EXPOSURE_RATE[w.id] || 0;
    if (w.id !== 'snow' && w.id !== 'rain' && w.id !== 'storm' && w.id !== 'fog') {
      const mid = w.tempC ? (w.tempC.low + w.tempC.high) / 2 : 15;
      if (mid <= 8) rate += 0.035 + (8 - mid) * 0.006;      // 干冷天在户外也会受寒
    }
    if (ctx.activityId === 'exercise') rate *= 1.35;        // 锻炼出汗吹风
    st.exposure = clamp(st.exposure + rate * (dt / 60), 0, 1.5);
  }

  // 免疫：往基线 0.72 回；欠睡 / 长期压力 / 受寒 / 正在生病会消耗
  let d = (0.72 - st.immunity) * days * 0.6;
  const debt = N.sleepDebt || 0;
  if (debt > 0.2) d -= (debt - 0.2) * 0.55 * days;
  if ((N.stress || 0) > 0.45) d -= (N.stress - 0.45) * 0.45 * days;
  if (st.exposure > 0.2) d -= (st.exposure - 0.2) * 0.25 * days;
  if (st.active) d -= 0.22 * days;
  st.immunity = clamp(st.immunity + d, 0.15, 0.95);
}

// ── 每晚判定：今晚会不会着凉 ───────────────────────────────────────────────────
function maybeCatchCold(state, st, ctx) {
  const now = ctx.now;
  if (st.lastRecoveredAtMin != null && now - st.lastRecoveredAtMin < COLD.minGapDays * 1440) return;
  const winter = ctx.seasonId === 'winter';
  const p = clamp(
    0.012 + st.exposure * (0.62 - 0.28 * st.immunity) + Math.max(0, 0.55 - st.immunity) * 0.14 + (winter ? 0.005 : 0),
    0.003, 0.55,
  );
  const r = calendar.mulberry32(calendar.hashStr(ctx.dateKey + '|illness|cold'))();
  if (r < p) {
    st.pending = { dateKey: ctx.dateKey, atMin: now, p: r3(p), exposure: r3(st.exposure), immunity: r3(st.immunity) };
  }
}

// ── 发病 ─────────────────────────────────────────────────────────────────────
function makeActive(state, st, ctx) {
  const pend = st.pending;
  st.pending = null;
  st.seq = (st.seq || 0) + 1;
  const seed = `${pend.dateKey}|cold|${st.seq}`;
  const r = (tag) => calendar.mulberry32(calendar.hashStr(seed + '|' + tag))();

  const N = state.body.inner;
  const immunity = st.immunity;
  const sleepDebt = N.sleepDebt || 0;
  const days = COLD.minDays + r('dur') * (COLD.maxDays - COLD.minDays);
  const peakSeverity = r3(clamp(0.52 + 0.35 * (1 - immunity) + 0.18 * sleepDebt + 0.14 * r('sev'), 0.42, 0.95));
  const feverMax = r3(clamp(0.08 + 0.45 * r('fever') + 0.55 * (1 - immunity) + 0.25 * sleepDebt, 0.08, 1));
  const hasFever = feverMax >= 0.30;

  return {
    id: `cold-${st.seq}`, seed,
    startMin: ctx.now, startDateKey: ctx.dateKey, startClock: clockStr(ctx.clockMin),
    durationMin: Math.round(days * 1440),
    progressMin: 0,
    phase: 'onset',
    severity: 0.16,
    peakSeverity, feverMax, hasFever,
    feverLevel: 0, tempC: 36.5, feverWasUp: false, lastFeverDownAt: null,
    symptoms: { runnyNose: 0, sneeze: 0, cough: 0, soreThroat: 0, headache: 0, fatigue: 0, appetiteLoss: 0 },
    meds: {
      coldCount: 0, lastColdAt: null, nextColdAt: ctx.now + 20 + Math.round(r('med0') * 30),
      feverCount: 0, lastFeverAt: null, nextFeverAt: 0,
      reliefUntil: 0, feverReliefUntil: 0,
    },
    careBonus: 0, comfortCount: 0,
    fits: 0, fitDay: null, fitToday: 0, nextFitAt: ctx.now + 15 + Math.round(r('fit0') * 30),
    peakLogged: false, turnLogged: false,
    onsetP: pend.p, onsetExposure: pend.exposure, onsetImmunity: pend.immunity,
  };
}

function startCold(state, st, ctx) {
  const a = makeActive(state, st, ctx);
  st.active = a;
  const d = emo.appraiseColdOnset(state.emotion, state.body, 0.25);
  const why = [];
  if (a.onsetExposure >= 0.12) why.push('这两天在外面吹了风、受了凉');
  else if ((state.body.inner.sleepDebt || 0) >= 0.3) why.push('前两天没睡好，抵抗力差');
  else if (ctx.seasonId === 'winter') why.push('冬天病毒活跃');
  const guess = why.length ? `（大概是${why[0]}）` : '';
  ctx.emit({
    type: 'illness', kind: 'onset', illness: 'cold', coldId: a.id, day: 1, severity: a.severity,
    expectedDays: round1(a.durationMin / 1440), feverExpected: a.hasFever,
    detail: `🤧 早上起来嗓子发干、鼻子有点堵，头也沉沉的——感冒了${guess}｜${d}`,
    meta: { exposure: a.onsetExposure, immunity: a.onsetImmunity },
  });
}

// ── 病程曲线 ─────────────────────────────────────────────────────────────────
function coldPhase(a) {
  const u = a.progressMin / a.durationMin;
  if (u < 0.08) return 'onset';
  if (u < 0.50) return 'peak';
  if (u < 1) return 'recovering';
  return 'recovered';
}

function severityAt(a) {
  const u = a.progressMin / a.durationMin;
  if (u < 0.08) return lerp(0.16, a.peakSeverity * 0.55, u / 0.08);
  if (u < 0.22) return lerp(a.peakSeverity * 0.55, a.peakSeverity, (u - 0.08) / 0.14);
  if (u < 0.50) return a.peakSeverity;
  if (u < 1) return lerp(a.peakSeverity, 0.08, (u - 0.50) / 0.50);
  return 0;
}

function symptomsAt(a, sev, phase, now) {
  const relief = now < a.meds.reliefUntil ? 0.55 : 0;        // 感冒药把症状压一半左右
  const soften = 1 - 0.45 * relief;
  return {
    runnyNose: clamp(0.85 * sev * soften),
    sneeze: clamp(0.62 * sev * (1 - 0.30 * relief)),
    cough: clamp((phase === 'recovering' ? 0.60 : 0.45) * sev * (1 - 0.35 * relief) + (phase === 'recovering' ? 0.06 : 0)),
    soreThroat: clamp(sev * (phase === 'onset' ? 0.85 : 0.32) * (1 - 0.35 * relief)),
    headache: clamp(0.42 * sev * (1 - 0.40 * relief)),
    fatigue: clamp(0.78 * sev),
    appetiteLoss: clamp(0.60 * sev * (1 - 0.35 * relief)),
  };
}

// ── 小症状事件 ───────────────────────────────────────────────────────────────
function doFit(state, a, ctx, sev) {
  const now = ctx.now;
  a.fits += 1; a.fitToday += 1;
  const s = a.symptoms;
  const weights = [['sneeze', s.sneeze + 0.02], ['cough', s.cough + 0.02], ['nose', s.runnyNose + 0.01]];
  const total = weights.reduce((x, [, w]) => x + w, 0);
  let r = ro(a, 'fit:' + a.fits) * total;
  let key = 'sneeze';
  for (const [k, w] of weights) { r -= w; if (r <= 0) { key = k; break; } }
  const lines = FIT_LINES[key];
  const line = lines[Math.floor(ro(a, 'fitline:' + a.fits) * lines.length) % lines.length];
  const b = state.body;
  if (key === 'sneeze') b.secretions.sweat = clamp((b.secretions.sweat || 0) + 0.02, 0, 1.2);
  else if (key === 'cough') b.inner.stress = clamp(b.inner.stress + 0.01);
  ctx.emit({
    type: 'illness', kind: 'fit', symptom: key, severity: r3(sev),
    detail: `${key === 'sneeze' ? '🤧' : key === 'cough' ? '😮‍💨' : '🧻'} ${line}`,
  });
  const gap = a.phase === 'peak' ? [40, 85] : a.phase === 'onset' ? [60, 120] : [70, 130];
  const g = gap[0] + Math.round(ro(a, 'fitgap:' + a.fits) * (gap[1] - gap[0]));
  a.nextFitAt = now + g;
}

// ── 好转 ─────────────────────────────────────────────────────────────────────
function recoverCold(state, st, ctx) {
  const a = st.active;
  st.active = null;
  st.lastRecoveredAtMin = ctx.now;
  st.immunity = clamp(st.immunity + 0.06, 0.15, 0.9);       // 病后免疫略高一点
  state.body.inner.sick = 0;
  state.body.inner.fever = 0;
  const days = round1(Math.round((ctx.now - a.startMin) / 144) / 10);
  const rec = {
    id: a.id, startDateKey: a.startDateKey, endDateKey: ctx.dateKey,
    days, peakSeverity: a.peakSeverity, feverMax: a.feverMax, hadFever: a.hasFever,
    meds: a.meds.coldCount + a.meds.feverCount, comfortCount: a.comfortCount || 0,
  };
  st.history.push(rec);
  if (st.history.length > 8) st.history.splice(0, st.history.length - 8);
  const d = emo.appraiseColdRecovered(state.emotion, state.body);
  ctx.emit({
    type: 'illness', kind: 'recovered', illness: 'cold', coldId: a.id, days,
    detail: `🌈 感冒好了：这次折腾了 ${days} 天（${a.hasFever ? '发过烧，' : ''}吃了 ${rec.meds} 次药${rec.comfortCount ? '，被关心了 ' + rec.comfortCount + ' 次' : ''}），鼻子通了、嗓子也不疼了，整个人轻快起来｜${d}`,
    meta: rec,
  });
}

// ── 主循环 ───────────────────────────────────────────────────────────────────
function tick(state, ctx) {
  const st = state.illness;
  if (!st || !(ctx.dtMin > 0)) return;
  const b = state.body, N = b.inner;
  const dt = ctx.dtMin;
  const now = ctx.now;

  updateImmunityExposure(state, st, ctx);

  // 每晚睡着后判定一次「今晚会不会着凉」
  if (ctx.sleeping && !st.active && !st.pending && st.checkedNight !== ctx.dateKey) {
    st.checkedNight = ctx.dateKey;
    maybeCatchCold(state, st, ctx);
  }

  // 昨晚受凉 → 第二天醒着的时候发作（不能在夜里/睡觉时突然开始打喷嚏）
  if (st.pending && !ctx.sleeping && !ctx.inNight && ctx.activityId !== 'night_awake') {
    startCold(state, st, ctx);
  }

  const a = st.active;
  if (!a) {
    N.sick = toward(N.sick || 0, 0, dt, 45);
    N.fever = toward(N.fever || 0, 0, dt, 30);
    return;
  }

  // 1) 病程推进（睡着 / 养病 / 被关心 / 吃药 / 免疫 都会让它快一点）
  const sleeping = !!ctx.sleeping;
  let speed = 1;
  if (sleeping) speed *= 1.28;
  if (ctx.activityId === 'rest_sick') speed *= 1.12;
  speed *= 1 + 0.05 * Math.min(3, a.careBonus || 0);
  speed *= 1 + 0.10 * (st.immunity - 0.5);
  if (now < a.meds.reliefUntil) speed *= 1.06;
  if (st.exposure > 0.25) speed *= clamp(1 - 0.20 * Math.min(1, st.exposure), 0.70, 1);
  a.progressMin += dt * speed;

  const phase = coldPhase(a);
  if (phase === 'recovered') {
    // 别在半夜睡着时突然发「病好了」：卡在 99.9%，等白天醒着再收尾
    if (sleeping || ctx.inNight) { a.progressMin = a.durationMin - 1; return; }
    recoverCold(state, st, ctx); return;
  }
  const prevPhase = a.phase;
  a.phase = phase;

  // 2) 症状 / 体温
  const sev = severityAt(a);
  a.severity = r3(sev);
  a.symptoms = symptomsAt(a, sev, phase, now);

  if (a.hasFever) {
    const u = a.progressMin / a.durationMin;
    let curve = 0;
    if (u < 0.05) curve = (u / 0.05) * 0.55;
    else if (u < 0.40) curve = 1;
    else if (u < 0.56) curve = lerp(1, 0, (u - 0.40) / 0.16);
    let fTarget = 0;
    if (curve > 0) {
      fTarget = a.feverMax * curve + ((ctx.hour >= 21 || ctx.hour < 5) ? 0.06 * curve : 0);   // 夜里烧得更高一点
      if (now < a.meds.feverReliefUntil) fTarget *= 0.35;                                    // 退烧药压下去
    }
    a.feverLevel = clamp(toward(a.feverLevel, clamp(fTarget, 0, 1.1), dt, 35), 0, 1.1);
  } else {
    a.feverLevel = 0;
  }
  a.tempC = round1(36.5 + 2.2 * a.feverLevel);

  // 3) 写到生理层（physio-core 会用 sick/fever 调整精力、疲劳、困意、压力、心率、水分、胃口）
  N.sick = toward(N.sick || 0, sev, dt, 12);
  N.fever = toward(N.fever || 0, clamp(a.feverLevel), dt, 12);

  // 4) 阶段提示
  if (phase === 'peak' && !a.peakLogged) {
    a.peakLogged = true;
    ctx.emit({
      type: 'illness', kind: 'worse', severity: a.severity, tempC: a.tempC,
      detail: `🤒 感冒到最难受的时候了：${symptomSummary(view(state)) || '浑身不对劲'}，整个人像被抽了力气`,
    });
  }
  if (phase === 'recovering' && prevPhase === 'peak' && !a.turnLogged) {
    a.turnLogged = true;
    ctx.emit({
      type: 'illness', kind: 'turning', severity: a.severity,
      detail: `🌤 感冒开始好转了：鼻子没那么堵了、嗓子也没那么疼，就剩一点咳嗽和鼻涕`,
    });
  }

  // 5) 发烧 / 退烧（退烧药压下去又反弹时，6 小时内不重复播报「又烧起来了」）
  if (!a.feverWasUp && a.tempC >= 37.8 && (a.lastFeverDownAt == null || now - a.lastFeverDownAt >= 360)) {
    a.feverWasUp = true;
    ctx.emit({
      type: 'illness', kind: 'fever_up', tempC: a.tempC, severity: a.severity,
      detail: `🌡 烧起来了：体温 ${a.tempC}℃，头晕乎乎的，身上一阵冷一阵热`,
    });
  } else if (a.feverWasUp && a.tempC < 37.2) {
    a.feverWasUp = false;
    a.lastFeverDownAt = now;
    ctx.emit({
      type: 'illness', kind: 'fever_down', tempC: a.tempC,
      detail: `🌡 退烧了：体温回到 ${a.tempC}℃，人没那么烫了`,
    });
  }

  // 6) 在家吃药：感冒药（8–11 小时一次）/ 退烧药（发烧时才吃）
  if (ctx.placeId === 'home' && !sleeping && !ctx.inNight && sev >= 0.25) {
    if (!a.meds.lastColdAt || now >= a.meds.nextColdAt) {
      if (a.meds.coldCount < 14) {
        a.meds.coldCount += 1;
        a.meds.lastColdAt = now;
        a.meds.nextColdAt = now + 480 + Math.round(ro(a, 'medgap:' + a.meds.coldCount) * 180);
        a.meds.reliefUntil = now + 300;
        b.organs.blood.hydration = clamp(b.organs.blood.hydration + 0.15);
        N.stress = clamp(N.stress - 0.03);
        ctx.emit({
          type: 'illness', kind: 'medicine', med: 'cold', count: a.meds.coldCount,
          detail: `💊 找出抽屉里的感冒药，就着温水吃了一粒（鼻涕和咳嗽能缓一阵，人有点犯困）`,
        });
      }
    }
    if (a.tempC >= 37.9 || a.feverLevel >= 0.5) {
      if (!a.meds.lastFeverAt || now >= a.meds.nextFeverAt) {
        if (a.meds.feverCount < 10) {
          a.meds.feverCount += 1;
          a.meds.lastFeverAt = now;
          a.meds.nextFeverAt = now + 480 + Math.round(ro(a, 'fevergap:' + a.meds.feverCount) * 120);
          a.meds.feverReliefUntil = now + 240;
          b.organs.blood.hydration = clamp(b.organs.blood.hydration + 0.20);
          ctx.emit({
            type: 'illness', kind: 'medicine', med: 'antipyretic', count: a.meds.feverCount,
            detail: `💊 烧得有点晕，翻出一片退烧药吃了，又灌了半杯温水`,
          });
        }
      }
    }
  }

  // 7) 小症状事件（醒着、白天；一天最多 6 次，越到高峰期越密）
  if (a.fitDay !== ctx.dateKey) {
    a.fitDay = ctx.dateKey;
    a.fitToday = 0;
    a.nextFitAt = Math.max(a.nextFitAt || 0, now + 10 + Math.round(ro(a, 'fitgap:new') * 25));
  }
  if (!sleeping && !ctx.inNight && sev >= 0.12 && now >= a.nextFitAt && a.fitToday < 6) {
    doFit(state, a, ctx, sev);
  }
}

// ── 被用户关心 ───────────────────────────────────────────────────────────────
function comfort(state, cause) {
  const st = state.illness;
  if (!st || !st.active) return null;
  const a = st.active, b = state.body, e = state.emotion, S = b.secretions, N = b.inner;
  a.comfortCount = (a.comfortCount || 0) + 1;
  a.careBonus = Math.min(3, (a.careBonus || 0) + 1);
  N.stress = clamp(N.stress - 0.08);
  S.cortisol = Math.max(0, S.cortisol - 0.06);
  S.oxytocin = clamp(S.oxytocin + 0.10, 0, 1.3);
  e.security = clamp(e.security + 0.08);
  e.irritation = clamp(e.irritation - 0.08);
  e.valence = clamp(e.valence + 0.05);
  return `生病时被关心了一下：心里暖了点，人好像也有劲了一点（催产素 +0.10、压力 −0.08，恢复会快一点点）`;
}

// ── 小接口 / 摘要 ─────────────────────────────────────────────────────────────
function isSick(state) { return !!(state.illness && state.illness.active); }
function severityOf(state) { return (state.illness && state.illness.active && state.illness.active.severity) || 0; }

/** 把症状说成人话：'流鼻涕、打喷嚏、低烧 37.9℃、没力气' */
function symptomSummary(h) {
  if (!h || !h.sick) return '';
  const s = h.symptoms || {};
  const out = [];
  if (s.runnyNose >= 0.25) out.push('流鼻涕');
  if (s.sneeze >= 0.25) out.push('打喷嚏');
  if (s.cough >= 0.22) out.push('咳嗽');
  if (s.soreThroat >= 0.25) out.push('嗓子疼');
  if (s.headache >= 0.25) out.push('头疼');
  if (h.fever && h.fever.on) out.push(h.fever.tempC >= 38 ? `发烧 ${h.fever.tempC}℃` : `低烧 ${h.fever.tempC}℃`);
  if (s.fatigue >= 0.35) out.push('没力气');
  if (s.appetiteLoss >= 0.30) out.push('没胃口');
  return out.join('、');
}

function view(state) {
  const st = state.illness;
  if (!st) return null;
  const a = st.active;
  const base = {
    sick: !!a,
    immunity: r3(st.immunity),
    exposure: r3(st.exposure),
    lastRecovered: st.history.length ? st.history[st.history.length - 1] : null,
    history: st.history.slice(-5),
    incubating: !!st.pending,
  };
  if (!a) return base;
  const day = Math.min(99, Math.floor((state.mindMinutes - a.startMin) / 1440) + 1);
  return Object.assign(base, {
    id: a.id, name: COLD.name,
    phase: a.phase, phaseName: PHASE_NAME[a.phase] || a.phase, day,
    severity: r3(a.severity),
    expectedDays: round1(a.durationMin / 1440),
    symptoms: {
      runnyNose: r3(a.symptoms.runnyNose), sneeze: r3(a.symptoms.sneeze), cough: r3(a.symptoms.cough),
      soreThroat: r3(a.symptoms.soreThroat), headache: r3(a.symptoms.headache),
      fatigue: r3(a.symptoms.fatigue), appetiteLoss: r3(a.symptoms.appetiteLoss),
    },
    fever: { on: a.tempC >= 37.3, tempC: a.tempC, level: r3(a.feverLevel), hasFever: a.hasFever },
    meds: { cold: a.meds.coldCount, antipyretic: a.meds.feverCount, lastAt: a.meds.lastColdAt || a.meds.lastFeverAt || null },
    comforted: a.comfortCount || 0,
    since: a.startClock, startDateKey: a.startDateKey,
  });
}

module.exports = {
  COLD, EXPOSURE_RATE, createIllnessState, tick, comfort,
  isSick, severityOf, symptomSummary, view,
};