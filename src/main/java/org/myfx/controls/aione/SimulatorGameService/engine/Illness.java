package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of illness.js */
public final class Illness {
    public static final Map<String, Object> COLD = obj("name", "感冒", "minDays", 3, "maxDays", 5, "minGapDays", 12);
    public static final Map<String, Object> EXPOSURE_RATE = obj("storm", 0.30, "rain", 0.22, "snow", 0.14, "fog", 0.05,
            "overcast", 0.03, "cloudy", 0.02, "sunny", 0.02);
    private static final Map<String, String> PHASE_NAME = Map.of("onset", "刚发作", "peak", "最难受的时候", "recovering", "在好转");
    private static final Map<String, List<String>> FIT_LINES = new LinkedHashMap<>();
    static {
        FIT_LINES.put("sneeze", List.of(
                "鼻子一痒，忍不住「阿嚏」打了个喷嚏，眼泪都震出来了",
                "连着打了两个喷嚏，赶紧揉了揉发酸的鼻子",
                "鼻子突然发痒，「阿嚏——」一声，把旁边的人都吓了一跳",
                "打了个喷嚏，鼻涕跟着下来了，慌忙去摸纸巾"));
        FIT_LINES.put("cough", List.of(
                "嗓子发痒，咳了两声，胸口有点闷",
                "忍不住干咳了几下，喉咙火辣辣的",
                "咳了好一会儿才缓过来，嗓子更哑了",
                "喉咙里像有东西挠，压着声音咳了几下"));
        FIT_LINES.put("nose", List.of(
                "鼻子堵得慌，抽了张纸巾擤了半天鼻涕",
                "鼻涕止不住地往下流，纸巾一连用了好几张",
                "鼻子塞得只能用嘴呼吸，头有点发沉",
                "一边吸鼻子一边找纸巾，鼻子都擦红了"));
    }

    public static Map<String, Object> createIllnessState() {
        return obj("immunity", 0.72, "exposure", 0.0, "checkedNight", null, "lastRecoveredAtMin", null,
                "active", null, "pending", null, "seq", 0, "history", new ArrayList<Object>());
    }

    private static double ro(Map<String, Object> a, String tag) {
        Rand.Source src = Rand.mulberry32(Rand.hashStr(str(a, "seed", "") + "|" + tag));
        return src.next();
    }

    private static double lerp(double a, double b, double t) { return a + (b - a) * clamp(t, 0, 1); }

    private static void updateImmunityExposure(Map<String, Object> state, Map<String, Object> st, Map<String, Object> ctx) {
        Map<String, Object> N = asMap(asMap(state.get("body")).get("inner"));
        double dt = num(ctx, "dtMin", 0);
        double days = dt / 1440;
        st.put("exposure", num(st, "exposure", 0) * Math.exp(-dt / (60 * 30)));
        Map<String, Object> w = mget(ctx, "weather");
        if (!bool(ctx, "sleeping") && !bool(ctx, "inNight") && bool(ctx, "outdoor") && w != null) {
            String wid = str(w, "id", "");
            double rate = num(EXPOSURE_RATE, wid, 0);
            if (!"snow".equals(wid) && !"rain".equals(wid) && !"storm".equals(wid) && !"fog".equals(wid)) {
                Map<String, Object> tc = mget(w, "tempC");
                double mid = tc != null ? (num(tc, "low", 15) + num(tc, "high", 15)) / 2 : 15;
                if (mid <= 8) rate += 0.035 + (8 - mid) * 0.006;
            }
            if ("exercise".equals(str(ctx, "activityId", ""))) rate *= 1.35;
            st.put("exposure", clamp(num(st, "exposure", 0) + rate * (dt / 60), 0, 1.5));
        }
        double d = (0.72 - num(st, "immunity", 0.72)) * days * 0.6;
        double debt = num(N, "sleepDebt", 0);
        if (debt > 0.2) d -= (debt - 0.2) * 0.55 * days;
        double stress = num(N, "stress", 0);
        if (stress > 0.45) d -= (stress - 0.45) * 0.45 * days;
        if (num(st, "exposure", 0) > 0.2) d -= (num(st, "exposure", 0) - 0.2) * 0.25 * days;
        if (st.get("active") != null) d -= 0.22 * days;
        st.put("immunity", clamp(num(st, "immunity", 0.72) + d, 0.15, 0.95));
    }

    private static void maybeCatchCold(Map<String, Object> st, Map<String, Object> ctx) {
        double now = num(ctx, "now", 0);
        if (st.get("lastRecoveredAtMin") != null && now - num(st, "lastRecoveredAtMin", now) < num(COLD, "minGapDays", 12) * 1440) return;
        boolean winter = "winter".equals(str(ctx, "seasonId", ""));
        double immunity = num(st, "immunity", 0.72);
        double p = clamp(0.012 + num(st, "exposure", 0) * (0.62 - 0.28 * immunity)
                + Math.max(0, 0.55 - immunity) * 0.14 + (winter ? 0.005 : 0), 0.003, 0.55);
        String dateKey = str(ctx, "dateKey", "");
        double r = Rand.mulberry32(Rand.hashStr(dateKey + "|illness|cold")).next();
        if (r < p) {
            st.put("pending", obj("dateKey", dateKey, "atMin", now, "p", round3(p),
                    "exposure", round3(num(st, "exposure", 0)), "immunity", round3(immunity)));
        }
    }

    private static Map<String, Object> makeActive(Map<String, Object> state, Map<String, Object> st, Map<String, Object> ctx) {
        Map<String, Object> pend = asMap(st.get("pending"));
        st.put("pending", null);
        st.put("seq", num(st, "seq", 0) + 1);
        String seed = str(pend, "dateKey", "") + "|cold|" + Js.numStr(num(st, "seq", 0));
        final String fseed = seed;
        java.util.function.Function<String, Double> rr = tag -> Rand.mulberry32(Rand.hashStr(fseed + "|" + tag)).next();
        Map<String, Object> N = asMap(asMap(state.get("body")).get("inner"));
        double immunity = num(st, "immunity", 0.72);
        double sleepDebt = num(N, "sleepDebt", 0);
        double days = num(COLD, "minDays", 3) + rr.apply("dur") * (num(COLD, "maxDays", 5) - num(COLD, "minDays", 3));
        double peakSeverity = round3(clamp(0.52 + 0.35 * (1 - immunity) + 0.18 * sleepDebt + 0.14 * rr.apply("sev"), 0.42, 0.95));
        double feverMax = round3(clamp(0.08 + 0.45 * rr.apply("fever") + 0.55 * (1 - immunity) + 0.25 * sleepDebt, 0.08, 1));
        boolean hasFever = feverMax >= 0.30;
        double now = num(ctx, "now", 0);
        Map<String, Object> meds = obj("coldCount", 0, "lastColdAt", null, "nextColdAt", now + 20 + round(rr.apply("med0") * 30),
                "feverCount", 0, "lastFeverAt", null, "nextFeverAt", 0.0, "reliefUntil", 0.0, "feverReliefUntil", 0.0);
        return obj("id", "cold-" + Js.numStr(num(st, "seq", 0)), "seed", seed,
                "startMin", now, "startDateKey", ctx.get("dateKey"), "startClock", Js.clockString(num(ctx, "clockMin", 0)),
                "durationMin", round(days * 1440), "progressMin", 0.0, "phase", "onset", "severity", 0.16,
                "peakSeverity", peakSeverity, "feverMax", feverMax, "hasFever", hasFever,
                "feverLevel", 0.0, "tempC", 36.5, "feverWasUp", false, "lastFeverDownAt", null,
                "symptoms", obj("runnyNose", 0, "sneeze", 0, "cough", 0, "soreThroat", 0, "headache", 0, "fatigue", 0, "appetiteLoss", 0),
                "meds", meds, "careBonus", 0, "comfortCount", 0,
                "fits", 0, "fitDay", null, "fitToday", 0, "nextFitAt", now + 15 + round(rr.apply("fit0") * 30),
                "peakLogged", false, "turnLogged", false,
                "onsetP", pend.get("p"), "onsetExposure", pend.get("exposure"), "onsetImmunity", pend.get("immunity"));
    }

    private static void startCold(Map<String, Object> state, Map<String, Object> st, Map<String, Object> ctx) {
        Map<String, Object> a = makeActive(state, st, ctx);
        st.put("active", a);
        String d = Emotion.appraiseColdOnset(asMap(state.get("emotion")), asMap(state.get("body")), 0.25);
        List<String> why = new ArrayList<>();
        if (num(a, "onsetExposure", 0) >= 0.12) why.add("这两天在外面吹了风、受了凉");
        else if (num(asMap(asMap(state.get("body")).get("inner")), "sleepDebt", 0) >= 0.3) why.add("前两天没睡好，抵抗力差");
        else if ("winter".equals(str(ctx, "seasonId", ""))) why.add("冬天病毒活跃");
        String guess = !why.isEmpty() ? "（大概是" + why.get(0) + "）" : "";
        Map<String, Object> emit = obj("type", "illness", "kind", "onset", "illness", "cold", "coldId", a.get("id"), "day", 1,
                "severity", a.get("severity"), "expectedDays", round1(num(a, "durationMin", 0) / 1440), "feverExpected", a.get("hasFever"),
                "detail", "🤧 早上起来嗓子发干、鼻子有点堵，头也沉沉的——感冒了" + guess + "｜" + d,
                "meta", obj("exposure", a.get("onsetExposure"), "immunity", a.get("onsetImmunity")));
        emit(ctx, emit);
    }

    private static String coldPhase(Map<String, Object> a) {
        double u = num(a, "progressMin", 0) / num(a, "durationMin", 1);
        if (u < 0.08) return "onset";
        if (u < 0.50) return "peak";
        if (u < 1) return "recovering";
        return "recovered";
    }

    private static double severityAt(Map<String, Object> a) {
        double u = num(a, "progressMin", 0) / num(a, "durationMin", 1);
        double peak = num(a, "peakSeverity", 0.5);
        if (u < 0.08) return lerp(0.16, peak * 0.55, u / 0.08);
        if (u < 0.22) return lerp(peak * 0.55, peak, (u - 0.08) / 0.14);
        if (u < 0.50) return peak;
        if (u < 1) return lerp(peak, 0.08, (u - 0.50) / 0.50);
        return 0;
    }

    private static Map<String, Object> symptomsAt(Map<String, Object> a, double sev, String phase, double now) {
        Map<String, Object> meds = asMap(a.get("meds"));
        double relief = now < num(meds, "reliefUntil", 0) ? 0.55 : 0;
        double soften = 1 - 0.45 * relief;
        return obj(
                "runnyNose", clamp(0.85 * sev * soften, 0, 1),
                "sneeze", clamp(0.62 * sev * (1 - 0.30 * relief), 0, 1),
                "cough", clamp(("recovering".equals(phase) ? 0.60 : 0.45) * sev * (1 - 0.35 * relief) + ("recovering".equals(phase) ? 0.06 : 0), 0, 1),
                "soreThroat", clamp(sev * ("onset".equals(phase) ? 0.85 : 0.32) * (1 - 0.35 * relief), 0, 1),
                "headache", clamp(0.42 * sev * (1 - 0.40 * relief), 0, 1),
                "fatigue", clamp(0.78 * sev, 0, 1),
                "appetiteLoss", clamp(0.60 * sev * (1 - 0.35 * relief), 0, 1));
    }

    private static void emit(Map<String, Object> ctx, Map<String, Object> evt) {
        Object em = ctx.get("emit");
        if (em instanceof Sleep.Emitter e) e.emit(evt);
    }

    private static void doFit(Map<String, Object> state, Map<String, Object> a, Map<String, Object> ctx, double sev) {
        double now = num(ctx, "now", 0);
        a.put("fits", num(a, "fits", 0) + 1);
        a.put("fitToday", num(a, "fitToday", 0) + 1);
        Map<String, Object> s = asMap(a.get("symptoms"));
        Object[][] weights = {
                {"sneeze", num(s, "sneeze", 0) + 0.02},
                {"cough", num(s, "cough", 0) + 0.02},
                {"nose", num(s, "runnyNose", 0) + 0.01}};
        double total = 0;
        for (Object[] w : weights) total += ((Number) w[1]).doubleValue();
        double r = ro(a, "fit:" + Js.numStr(num(a, "fits", 0))) * total;
        String key = "sneeze";
        for (Object[] w : weights) {
            r -= ((Number) w[1]).doubleValue();
            if (r <= 0) { key = (String) w[0]; break; }
        }
        List<String> lines = FIT_LINES.get(key);
        String line = lines.get((int) (Math.floor(ro(a, "fitline:" + Js.numStr(num(a, "fits", 0))) * lines.size()) % lines.size()));
        Map<String, Object> b = asMap(state.get("body"));
        if ("sneeze".equals(key)) {
            Map<String, Object> sec = asMap(b.get("secretions"));
            sec.put("sweat", clamp(num(sec, "sweat", 0) + 0.02, 0, 1.2));
        } else if ("cough".equals(key)) {
            Map<String, Object> inner = asMap(b.get("inner"));
            inner.put("stress", clamp(num(inner, "stress", 0) + 0.01, 0, 1));
        }
        emit(ctx, obj("type", "illness", "kind", "fit", "symptom", key, "severity", round3(sev),
                "detail", ("sneeze".equals(key) ? "🤧" : "cough".equals(key) ? "😮‍💨" : "🧻") + " " + line));
        String phase = str(a, "phase", "onset");
        double[] gap = "peak".equals(phase) ? new double[]{40, 85} : "onset".equals(phase) ? new double[]{60, 120} : new double[]{70, 130};
        double g = gap[0] + round(ro(a, "fitgap:" + Js.numStr(num(a, "fits", 0))) * (gap[1] - gap[0]));
        a.put("nextFitAt", now + g);
    }

    private static void recoverCold(Map<String, Object> state, Map<String, Object> st, Map<String, Object> ctx) {
        Map<String, Object> a = asMap(st.get("active"));
        st.put("active", null);
        double now = num(ctx, "now", 0);
        st.put("lastRecoveredAtMin", now);
        st.put("immunity", clamp(num(st, "immunity", 0.72) + 0.06, 0.15, 0.9));
        Map<String, Object> body = asMap(state.get("body"));
        Map<String, Object> inner = asMap(body.get("inner"));
        inner.put("sick", 0);
        inner.put("fever", 0);
        double days = round1(round((now - num(a, "startMin", now)) / 144) / 10);
        Map<String, Object> meds = asMap(a.get("meds"));
        Map<String, Object> rec = obj("id", a.get("id"), "startDateKey", a.get("startDateKey"), "endDateKey", ctx.get("dateKey"),
                "days", days, "peakSeverity", a.get("peakSeverity"), "feverMax", a.get("feverMax"), "hadFever", a.get("hasFever"),
                "meds", num(meds, "coldCount", 0) + num(meds, "feverCount", 0), "comfortCount", num(a, "comfortCount", 0));
        List<Object> history = asArr(st.get("history"));
        history.add(rec);
        if (history.size() > 8) {
            List<Object> trimmed = new ArrayList<>(history.subList(history.size() - 8, history.size()));
            st.put("history", trimmed);
        }
        String d = Emotion.appraiseColdRecovered(asMap(state.get("emotion")), body);
        long recMeds = (long) round(num(meds, "coldCount", 0) + num(meds, "feverCount", 0));
        double comfortCount = num(a, "comfortCount", 0);
        String detail = "🌈 感冒好了：这次折腾了 " + Js.numStr(days) + " 天（" + (bool(a, "hasFever") ? "发过烧，" : "")
                + "吃了 " + recMeds + " 次药" + (comfortCount > 0 ? "，被关心了 " + Js.numStr(comfortCount) + " 次" : "")
                + "），鼻子通了、嗓子也不疼了，整个人轻快起来｜" + d;
        emit(ctx, obj("type", "illness", "kind", "recovered", "illness", "cold", "coldId", a.get("id"), "days", days,
                "detail", detail, "meta", rec));
    }

    public static void tick(Map<String, Object> state, Map<String, Object> ctx) {
        Map<String, Object> st = mget(state, "illness");
        if (st == null || !(num(ctx, "dtMin", 0) > 0)) return;
        Map<String, Object> b = asMap(state.get("body"));
        Map<String, Object> N = asMap(b.get("inner"));
        double dt = num(ctx, "dtMin", 0);
        double now = num(ctx, "now", 0);
        updateImmunityExposure(state, st, ctx);

        String dateKey = str(ctx, "dateKey", "");
        if (bool(ctx, "sleeping") && st.get("active") == null && st.get("pending") == null
                && !Objects.equals(str(st, "checkedNight", null), dateKey)) {
            st.put("checkedNight", dateKey);
            maybeCatchCold(st, ctx);
        }
        if (st.get("pending") != null && !bool(ctx, "sleeping") && !bool(ctx, "inNight")
                && !"night_awake".equals(str(ctx, "activityId", ""))) {
            startCold(state, st, ctx);
        }
        Map<String, Object> a = mget(st, "active");
        if (a == null) {
            N.put("sick", PhysioCore.toward(num(N, "sick", 0), 0, dt, 45));
            N.put("fever", PhysioCore.toward(num(N, "fever", 0), 0, dt, 30));
            return;
        }
        boolean sleeping = bool(ctx, "sleeping");
        double speed = 1;
        if (sleeping) speed *= 1.28;
        if ("rest_sick".equals(str(ctx, "activityId", ""))) speed *= 1.12;
        speed *= 1 + 0.05 * Math.min(3, num(a, "careBonus", 0));
        double immunity = num(st, "immunity", 0.72);
        speed *= 1 + 0.10 * (immunity - 0.5);
        Map<String, Object> meds = asMap(a.get("meds"));
        if (now < num(meds, "reliefUntil", 0)) speed *= 1.06;
        if (num(st, "exposure", 0) > 0.25) speed *= clamp(1 - 0.20 * Math.min(1, num(st, "exposure", 0)), 0.70, 1);
        a.put("progressMin", num(a, "progressMin", 0) + dt * speed);

        String phase = coldPhase(a);
        if ("recovered".equals(phase)) {
            if (sleeping || bool(ctx, "inNight")) { a.put("progressMin", num(a, "durationMin", 1) - 1); return; }
            recoverCold(state, st, ctx); return;
        }
        String prevPhase = str(a, "phase", "onset");
        a.put("phase", phase);

        double sev = severityAt(a);
        a.put("severity", round3(sev));
        a.put("symptoms", symptomsAt(a, sev, phase, now));
        if (bool(a, "hasFever")) {
            double u = num(a, "progressMin", 0) / num(a, "durationMin", 1);
            double curve = 0;
            if (u < 0.05) curve = (u / 0.05) * 0.55;
            else if (u < 0.40) curve = 1;
            else if (u < 0.56) curve = lerp(1, 0, (u - 0.40) / 0.16);
            double fTarget = 0;
            if (curve > 0) {
                double hour = num(ctx, "hour", 0);
                fTarget = num(a, "feverMax", 0) * curve + ((hour >= 21 || hour < 5) ? 0.06 * curve : 0);
                if (now < num(meds, "feverReliefUntil", 0)) fTarget *= 0.35;
            }
            a.put("feverLevel", clamp(PhysioCore.toward(num(a, "feverLevel", 0), clamp(fTarget, 0, 1.1), dt, 35), 0, 1.1));
        } else {
            a.put("feverLevel", 0.0);
        }
        a.put("tempC", round1(36.5 + 2.2 * num(a, "feverLevel", 0)));

        N.put("sick", PhysioCore.toward(num(N, "sick", 0), sev, dt, 12));
        N.put("fever", PhysioCore.toward(num(N, "fever", 0), clamp(num(a, "feverLevel", 0), 0, 1), dt, 12));

        if ("peak".equals(phase) && !bool(a, "peakLogged")) {
            a.put("peakLogged", true);
            String sum = symptomSummary(view(state));
            emit(ctx, obj("type", "illness", "kind", "worse", "severity", a.get("severity"), "tempC", a.get("tempC"),
                    "detail", "🤒 感冒到最难受的时候了：" + (sum.isEmpty() ? "浑身不对劲" : sum) + "，整个人像被抽了力气"));
        }
        if ("recovering".equals(phase) && "peak".equals(prevPhase) && !bool(a, "turnLogged")) {
            a.put("turnLogged", true);
            emit(ctx, obj("type", "illness", "kind", "turning", "severity", a.get("severity"),
                    "detail", "🌤 感冒开始好转了：鼻子没那么堵了、嗓子也没那么疼，就剩一点咳嗽和鼻涕"));
        }

        double tempC = num(a, "tempC", 36.5);
        if (!bool(a, "feverWasUp") && tempC >= 37.8
                && (a.get("lastFeverDownAt") == null || now - num(a, "lastFeverDownAt", 0) >= 360)) {
            a.put("feverWasUp", true);
            emit(ctx, obj("type", "illness", "kind", "fever_up", "tempC", tempC, "severity", a.get("severity"),
                    "detail", "🌡 烧起来了：体温 " + Js.numStr(tempC) + "℃，头晕乎乎的，身上一阵冷一阵热"));
        } else if (bool(a, "feverWasUp") && tempC < 37.2) {
            a.put("feverWasUp", false);
            a.put("lastFeverDownAt", now);
            emit(ctx, obj("type", "illness", "kind", "fever_down", "tempC", tempC,
                    "detail", "🌡 退烧了：体温回到 " + Js.numStr(tempC) + "℃，人没那么烫了"));
        }

        if ("home".equals(str(ctx, "placeId", "")) && !sleeping && !bool(ctx, "inNight") && sev >= 0.25) {
            if (meds.get("lastColdAt") == null || now >= num(meds, "nextColdAt", 0)) {
                if (num(meds, "coldCount", 0) < 14) {
                    meds.put("coldCount", num(meds, "coldCount", 0) + 1);
                    meds.put("lastColdAt", now);
                    meds.put("nextColdAt", now + 480 + round(ro(a, "medgap:" + Js.numStr(num(meds, "coldCount", 0))) * 180));
                    meds.put("reliefUntil", now + 300);
                    Map<String, Object> blood = asMap(asMap(b.get("organs")).get("blood"));
                    blood.put("hydration", clamp(num(blood, "hydration", 0) + 0.15, 0, 1));
                    N.put("stress", clamp(num(N, "stress", 0) - 0.03, 0, 1));
                    emit(ctx, obj("type", "illness", "kind", "medicine", "med", "cold", "count", meds.get("coldCount"),
                            "detail", "💊 找出抽屉里的感冒药，就着温水吃了一粒（鼻涕和咳嗽能缓一阵，人有点犯困）"));
                }
            }
            if (tempC >= 37.9 || num(a, "feverLevel", 0) >= 0.5) {
                if (meds.get("lastFeverAt") == null || now >= num(meds, "nextFeverAt", 0)) {
                    if (num(meds, "feverCount", 0) < 10) {
                        meds.put("feverCount", num(meds, "feverCount", 0) + 1);
                        meds.put("lastFeverAt", now);
                        meds.put("nextFeverAt", now + 480 + round(ro(a, "fevergap:" + Js.numStr(num(meds, "feverCount", 0))) * 120));
                        meds.put("feverReliefUntil", now + 240);
                        Map<String, Object> blood = asMap(asMap(b.get("organs")).get("blood"));
                        blood.put("hydration", clamp(num(blood, "hydration", 0) + 0.20, 0, 1));
                        emit(ctx, obj("type", "illness", "kind", "medicine", "med", "antipyretic", "count", meds.get("feverCount"),
                                "detail", "💊 烧得有点晕，翻出一片退烧药吃了，又灌了半杯温水"));
                    }
                }
            }
        }

        if (!Objects.equals(str(a, "fitDay", null), dateKey)) {
            a.put("fitDay", dateKey);
            a.put("fitToday", 0);
            a.put("nextFitAt", Math.max(num(a, "nextFitAt", 0), now + 10 + round(ro(a, "fitgap:new") * 25)));
        }
        if (!sleeping && !bool(ctx, "inNight") && sev >= 0.12 && now >= num(a, "nextFitAt", 0) && num(a, "fitToday", 0) < 6) {
            doFit(state, a, ctx, sev);
        }
    }

    public static String comfort(Map<String, Object> state, String cause) { return comfort(state); }

    public static String comfort(Map<String, Object> state) {
        Map<String, Object> st = mget(state, "illness");
        if (st == null || st.get("active") == null) return null;
        Map<String, Object> a = asMap(st.get("active"));
        Map<String, Object> b = asMap(state.get("body"));
        Map<String, Object> e = asMap(state.get("emotion"));
        Map<String, Object> S = asMap(b.get("secretions"));
        Map<String, Object> N = asMap(b.get("inner"));
        a.put("comfortCount", num(a, "comfortCount", 0) + 1);
        a.put("careBonus", Math.min(3, num(a, "careBonus", 0) + 1));
        N.put("stress", clamp(num(N, "stress", 0) - 0.08, 0, 1));
        S.put("cortisol", Math.max(0, num(S, "cortisol", 0) - 0.06));
        S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.10, 0, 1.3));
        e.put("security", clamp(num(e, "security", 0) + 0.08, 0, 1));
        e.put("irritation", clamp(num(e, "irritation", 0) - 0.08, 0, 1));
        e.put("valence", clamp(num(e, "valence", 0) + 0.05, 0, 1));
        return "生病时被关心了一下：心里暖了点，人好像也有劲了一点（催产素 +0.10、压力 −0.08，恢复会快一点点）";
    }

    public static boolean isSick(Map<String, Object> state) {
        Map<String, Object> st = mget(state, "illness");
        return st != null && st.get("active") != null;
    }

    public static double severityOf(Map<String, Object> state) {
        Map<String, Object> st = mget(state, "illness");
        if (st == null || st.get("active") == null) return 0;
        return num(asMap(st.get("active")), "severity", 0);
    }

    public static String symptomSummary(Map<String, Object> h) {
        if (h == null || !bool(h, "sick")) return "";
        Map<String, Object> s = asMap(h.get("symptoms"));
        Map<String, Object> fever = mget(h, "fever");
        List<String> out = new ArrayList<>();
        if (num(s, "runnyNose", 0) >= 0.25) out.add("流鼻涕");
        if (num(s, "sneeze", 0) >= 0.25) out.add("打喷嚏");
        if (num(s, "cough", 0) >= 0.22) out.add("咳嗽");
        if (num(s, "soreThroat", 0) >= 0.25) out.add("嗓子疼");
        if (num(s, "headache", 0) >= 0.25) out.add("头疼");
        if (fever != null && bool(fever, "on")) {
            double tempC = num(fever, "tempC", 0);
            out.add(tempC >= 38 ? "发烧 " + Js.numStr(tempC) + "℃" : "低烧 " + Js.numStr(tempC) + "℃");
        }
        if (num(s, "fatigue", 0) >= 0.35) out.add("没力气");
        if (num(s, "appetiteLoss", 0) >= 0.30) out.add("没胃口");
        return String.join("、", out);
    }

    public static Map<String, Object> view(Map<String, Object> state) {
        Map<String, Object> st = mget(state, "illness");
        if (st == null) return null;
        Map<String, Object> a = mget(st, "active");
        List<Object> history = asArr(st.get("history"));
        Map<String, Object> base = obj("sick", a != null, "immunity", round3(num(st, "immunity", 0.72)),
                "exposure", round3(num(st, "exposure", 0)),
                "lastRecovered", !history.isEmpty() ? history.get(history.size() - 1) : null,
                "history", new ArrayList<>(history.subList(Math.max(0, history.size() - 5), history.size())),
                "incubating", st.get("pending") != null);
        if (a == null) return base;
        double day = Math.min(99, Math.floor((num(state, "mindMinutes", 0) - num(a, "startMin", 0)) / 1440) + 1);
        Map<String, Object> s = asMap(a.get("symptoms"));
        Map<String, Object> meds = asMap(a.get("meds"));
        Map<String, Object> out = new LinkedHashMap<>(base);
        out.putAll(obj("id", a.get("id"), "name", COLD.get("name"), "phase", a.get("phase"),
                "phaseName", PHASE_NAME.getOrDefault(str(a, "phase", ""), str(a, "phase", "")), "day", day,
                "severity", round3(num(a, "severity", 0)), "expectedDays", round1(num(a, "durationMin", 0) / 1440),
                "symptoms", obj("runnyNose", round3(num(s, "runnyNose", 0)), "sneeze", round3(num(s, "sneeze", 0)),
                        "cough", round3(num(s, "cough", 0)), "soreThroat", round3(num(s, "soreThroat", 0)),
                        "headache", round3(num(s, "headache", 0)), "fatigue", round3(num(s, "fatigue", 0)),
                        "appetiteLoss", round3(num(s, "appetiteLoss", 0))),
                "fever", obj("on", num(a, "tempC", 36.5) >= 37.3, "tempC", a.get("tempC"),
                        "level", round3(num(a, "feverLevel", 0)), "hasFever", a.get("hasFever")),
                "meds", obj("cold", meds.get("coldCount"), "antipyretic", meds.get("feverCount"),
                        "lastAt", meds.get("lastColdAt") != null && bool(meds.get("lastColdAt")) ? meds.get("lastColdAt")
                                : (meds.get("lastFeverAt") != null && bool(meds.get("lastFeverAt")) ? meds.get("lastFeverAt") : null)),
                "comforted", num(a, "comfortCount", 0), "since", a.get("startClock"), "startDateKey", a.get("startDateKey")));
        return out;
    }
}