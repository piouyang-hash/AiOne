package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of sleep.js */
public final class Sleep {
    public static final List<String> DREAMS = List.of(
            "梦到在食堂打饭，排到窗口发现饭卡不见了",
            "梦到赶去上课，走到教室才想起书包还落在家里",
            "梦到在操场上放风筝，线越放越长，风筝一直往云里钻",
            "梦到图书馆多了一只橘猫，蹲在自习桌对面看你翻书",
            "梦到家里多了一扇门，推开门外面是学校操场",
            "梦到超市货架全变成了书架，随手抽一本就下起雨来",
            "梦到给朋友打电话，号码怎么按都按不对",
            "梦到在网吧打游戏，键盘上全是棉花，怎么按都没反应",
            "梦到学校后面开了一家没见过的店，门口排着长队",
            "梦到躺在一片很软的水面上，慢慢漂，一点也不冷",
            "梦到食堂的汤桶怎么也盛不满，一勺接一勺",
            "梦到在车站等一趟不知道开往哪里的车");
    public static final List<String> NIGHTMARES = List.of(
            "一直在被什么东西追，怎么跑都跑不到学校",
            "从很高的地方一脚踩空，身体猛地一坠",
            "身边所有人都不理自己，怎么喊都没人回头",
            "教室空无一人，灯一盏一盏灭掉",
            "手机屏幕一片漆黑，怎么按都亮不起来",
            "站在空荡荡的操场中央，天忽然全黑，只剩自己一个人",
            "被锁在门外，钥匙在手里怎么都插不进锁孔",
            "考试铃响了，卷子上一个字都看不清");

    public static final Map<String, Map<String, Object>> REST_ACTIONS = new LinkedHashMap<>();

    static {
        REST_ACTIONS.put("breathe", obj("name", "深呼吸", "icon", "🌬", "detail", "翻来覆去睡不着，闭着眼慢慢深呼吸、数羊", "dur", list(5, 10), "calm", 0.35,
                "eff", obj("adrenaline", -0.10, "cortisol", -0.04, "stress", -0.03, "endorphin", 0.05)));
        REST_ACTIONS.put("blanket", obj("name", "裹紧被子", "icon", "🛌", "detail", "把被子往上拉了拉，整个人缩成一团", "dur", list(3, 7), "calm", 0.15,
                "eff", obj("cortisol", -0.02)));
        REST_ACTIONS.put("lamp", obj("name", "开小夜灯", "icon", "💡", "detail", "摸黑拧开床头的小夜灯，屋里没那么黑了", "dur", list(4, 8), "calm", 0.20,
                "eff", obj("cortisol", -0.03)));
        REST_ACTIONS.put("water", obj("name", "喝口水", "icon", "🥛", "detail", "摸黑下床倒了口温水喝，嗓子没那么干了", "dur", list(3, 6), "calm", 0.08,
                "eff", obj("hydration", 0.10)));
        REST_ACTIONS.put("toilet", obj("name", "去卫生间", "icon", "🚽", "detail", "轻手轻脚去趟卫生间，回来重新躺下", "dur", list(4, 8), "calm", 0.02, "eff", obj()));
        REST_ACTIONS.put("stare", obj("name", "发呆", "icon", "👀", "detail", "盯着天花板发呆，脑子里乱七八糟的念头停不下来", "dur", list(4, 9), "calm", -0.05,
                "eff", obj("stress", 0.02)));
        REST_ACTIONS.put("phone", obj("name", "摸过手机", "icon", "📱", "detail", "还是摸过手机看了一眼，屏幕的光刺得眼睛发酸，拇指不自觉往下滑", "dur", list(6, 14), "calm", -0.20,
                "phone", true, "eff", obj("dopamine", 0.05, "adrenaline", 0.03)));
    }

    public interface Emitter { void emit(Map<String, Object> evt); }
    public interface EnterActivity { void enter(String id, double from, double to, Map<String, Object> meta); }

    @SuppressWarnings("unchecked")
    private static Emitter emitter(Map<String, Object> ctx) { return (Emitter) ctx.get("emit"); }
    @SuppressWarnings("unchecked")
    private static EnterActivity enterActivity(Map<String, Object> ctx) { return (EnterActivity) ctx.get("enterActivity"); }

    private static void emit(Map<String, Object> ctx, Map<String, Object> evt) {
        Emitter em = emitter(ctx);
        if (em != null) em.emit(evt);
    }
    private static void enter(Map<String, Object> ctx, String id, double from, double to, Map<String, Object> meta) {
        EnterActivity en = enterActivity(ctx);
        if (en != null) en.enter(id, from, to, meta);
    }

    public static Map<String, Object> createSleepState() {
        return obj(
                "inNight", false, "nightKey", null, "mode", "awake", "phase", null,
                "asleepTotalMin", 0, "awakeTotalMin", 0, "insomniaMin", 0,
                "dreams", 0, "nightmares", 0, "awakenings", 0, "insomniaCount", 0, "resumedCount", 0,
                "willNightmare", false, "nightmareCycle", 0, "nightmareDone", false, "nightmareSeverity", 0.5,
                "willBriefWake", false, "briefAtMin", 0, "briefDone", false,
                "dreamCycles", new LinkedHashMap<String, Object>(), "wake", null, "nightMsg", "none", "pendingSend", null,
                "bedClock", null, "bedStress", 0.0, "bedDejection", 0.0, "bedCortisol", 0.0, "bedLoneliness", 0.0, "bedStorm", false,
                "targetSleepMin", 450, "tickSeq", 0, "morningWakeHandled", false, "lastNight", null);
    }

    private static double rnd(Map<String, Object> s, String tag) {
        Rand.Source src = Rand.mulberry32(Rand.hashStr(str(s, "nightKey", "") + "|sleep|" + tag));
        return src.next();
    }

    private static String pickFrom(List<String> arr, Map<String, Object> s, String tag) {
        return arr.get((int) (Math.floor(rnd(s, tag) * arr.size()) % arr.size()));
    }

    public static void beginNight(Map<String, Object> state, Map<String, Object> ctx) {
        Map<String, Object> s = asMap(state.get("sleep"));
        Map<String, Object> b = asMap(state.get("body"));
        Map<String, Object> e = asMap(state.get("emotion"));
        Map<String, Object> S = asMap(b.get("secretions"));
        Map<String, Object> N = asMap(b.get("inner"));
        double stress = clamp(num(N, "stress", 0), 0, 1);
        double dej = clamp(num(e, "dejection", 0), 0, 1);
        double cor = clamp(num(S, "cortisol", 0), 0, 1);
        double lon = clamp(num(e, "loneliness", 0), 0, 1);
        Map<String, Object> env = mget(ctx, "env");
        Map<String, Object> weather = env == null ? null : mget(env, "weather");
        boolean storm = weather != null && "storm".equals(str(weather, "id", ""));

        s.put("inNight", true);
        s.put("nightKey", mget(env, "date").get("dateKey"));
        s.put("mode", "asleep");
        s.put("phase", "falling");
        s.put("asleepTotalMin", 0.0); s.put("awakeTotalMin", 0.0); s.put("insomniaMin", 0.0);
        s.put("dreams", 0); s.put("nightmares", 0); s.put("awakenings", 0); s.put("insomniaCount", 0); s.put("resumedCount", 0);
        s.put("dreamCycles", new LinkedHashMap<String, Object>());
        s.put("wake", null);
        s.put("nightMsg", "none"); s.put("pendingSend", null);
        s.put("tickSeq", 0);
        s.put("morningWakeHandled", false);
        s.put("bedClock", Js.clockString(num(ctx, "clockMin", 0)));
        s.put("bedStress", round3(stress)); s.put("bedDejection", round3(dej)); s.put("bedCortisol", round3(cor));
        s.put("bedLoneliness", round3(lon)); s.put("bedStorm", storm);

        Map<String, Object> season = env == null ? null : mget(env, "season");
        if (season == null) season = Calendar.SEASONS.get("spring");
        s.put("targetSleepMin", round(1440 - (1410 + num(season, "sleepShift", 0)) + (360 + num(season, "wakeShift", 0))));

        double pNightmare = clamp(0.06 + stress * 0.20 + dej * 0.20 + Math.max(0, cor - 0.25) * 0.18 + (storm ? 0.10 : 0), 0.03, 0.55);
        s.put("willNightmare", rnd(s, "nm?") < pNightmare);
        s.put("nightmareDone", false);
        s.put("nightmareCycle", 1 + Math.floor(rnd(s, "nmCycle") * 2));
        s.put("nightmareSeverity", round3(clamp(0.45 + 0.30 * stress + 0.35 * dej + (storm ? 0.10 : 0) + rnd(s, "nmSev") * 0.12, 0.35, 0.95)));
        s.put("willBriefWake", rnd(s, "brief?") < 0.20);
        s.put("briefAtMin", 150 + round(rnd(s, "briefAt") * 120));
        s.put("briefDone", false);
        s.put("_plan", obj("pNightmare", round3(pNightmare)));
    }

    public static void onEnterSleeping(Map<String, Object> state, Map<String, Object> ctx) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null) return;
        if (!bool(s, "inNight")) { beginNight(state, ctx); return; }
        if (!"asleep".equals(str(s, "mode", "")) || s.get("wake") != null) {
            s.put("mode", "asleep");
            s.put("phase", "falling");
            s.put("wake", null);
        }
    }

    public static Map<String, Object> endNight(Map<String, Object> state, Map<String, Object> ctx) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null || !bool(s, "inNight")) return null;
        Map<String, Object> N = asMap(asMap(state.get("body")).get("inner"));
        Map<String, Object> S = asMap(asMap(state.get("body")).get("secretions"));
        long asleep = (long) round(num(s, "asleepTotalMin", 0));
        long awake = (long) round(num(s, "awakeTotalMin", 0));
        long insomniaMin = (long) round(num(s, "insomniaMin", 0));
        long target = (long) round(num(s, "targetSleepMin", 450));
        double quality = round3(clamp(1 - 0.10 * (awake / 30.0) - 0.10 * num(s, "nightmares", 0)
                - 0.05 * Math.max(0, num(s, "awakenings", 0) - 1), 0.25, 1));
        double debtMin = Math.max(0, target - asleep);
        Map<String, Object> lastNight = obj(
                "nightKey", s.get("nightKey"), "bedClock", s.get("bedClock"),
                "wakeClock", ctx != null ? Js.clockString(num(ctx, "clockMin", 0)) : null,
                "asleepMin", asleep, "awakeMin", awake, "insomniaMin", insomniaMin,
                "awakenings", num(s, "awakenings", 0), "nightmares", num(s, "nightmares", 0), "dreams", num(s, "dreams", 0),
                "quality", quality, "debtMin", debtMin, "nightMsg", str(s, "nightMsg", "none"),
                "bed", obj("stress", s.get("bedStress"), "dejection", s.get("bedDejection"), "cortisol", s.get("bedCortisol"), "storm", s.get("bedStorm")));
        s.put("lastNight", lastNight);
        N.put("sleepDebt", clamp(debtMin / 150 + (1 - quality) * 0.30, 0, 1));
        if (quality < 0.75) {
            N.put("stress", clamp(num(N, "stress", 0) + 0.05 * (1 - quality), 0, 1));
            S.put("cortisol", clamp(num(S, "cortisol", 0) + 0.05 * (1 - quality), 0, 1.3));
        }
        s.put("inNight", false);
        s.put("mode", "awake");
        s.put("phase", null);
        s.put("wake", null);
        s.put("pendingSend", null);

        long h = asleep / 60, m = asleep % 60;
        String nightMsg = str(lastNight, "nightMsg", "none");
        String tail = "sent".equals(nightMsg) ? "｜半夜还是没忍住给他发了消息"
                : "held".equals(nightMsg) ? "｜半夜纠结过要不要发消息，最后忍住了"
                : "deliberating".equals(nightMsg) ? "｜半夜动过要不要发消息的念头" : "";
        String detail = "📊 昨夜睡眠小结：睡着 " + h + "h" + m + "m，夜醒 " + Js.numStr(toNum(lastNight.get("awakenings"), 0)) + " 次共 " + awake
                + " 分钟（噩梦 " + Js.numStr(toNum(lastNight.get("nightmares"), 0)) + " 次、做梦 " + Js.numStr(toNum(lastNight.get("dreams"), 0)) + " 次、失眠 " + insomniaMin
                + " 分钟），质量 " + Js.numStr(quality) + " → " + (debtMin > 15 ? "欠睡 " + Js.numStr(debtMin) + " 分钟，今天会更容易犯困、午睡概率变高" : "睡得还行，今天精力正常") + tail;
        if (ctx != null) emit(ctx, obj("type", "disturbance", "kind", "sleep_report", "lastNight", lastNight, "detail", detail));
        return lastNight;
    }

    private static void wakeUp(Map<String, Object> state, Map<String, Object> ctx, String cause, double severity, Map<String, Object> extra) {
        if (extra == null) extra = new LinkedHashMap<>();
        Map<String, Object> s = asMap(state.get("sleep"));
        Map<String, Object> b = asMap(state.get("body"));
        if (bool(b, "sleeping")) PhysioCore.applyStimulus(b, "wake");
        s.put("mode", "awake");
        s.put("phase", "awake");
        s.put("awakenings", num(s, "awakenings", 0) + 1);
        double now = num(ctx, "now", 0);
        int awakenings = (int) num(s, "awakenings", 0);
        double delay = "nightmare".equals(cause)
                ? 22 + round(rnd(s, "sleepyDelay" + awakenings) * 14)
                : 4 + round(rnd(s, "sleepyDelay" + awakenings) * 8);
        Map<String, Object> w = obj(
                "at", now, "clock", Js.clockString(num(ctx, "clockMin", 0)), "cause", cause, "severity", severity,
                "scene", extra.get("scene") == null ? null : extra.get("scene"),
                "sleepyAtMin", now + delay,
                "nextActionAt", now + 2 + round(rnd(s, "actDelay" + awakenings) * 4),
                "actions", 0, "lastAction", null, "lastActionUntil", 0.0, "calm", 0, "lastPick", null,
                "insomnia", false, "deliberated", false, "deliberation", null,
                "replied", false, "repliedAt", null);
        s.put("wake", w);
        String detail = str(extra, "detail", "");
        if ("nightmare".equals(cause)) {
            String d = Emotion.appraiseNightmare(asMap(state.get("emotion")), b, severity);
            detail = detail + "｜" + d;
        }
        enter(ctx, "night_awake", num(ctx, "clockMin", 0), num(ctx, "wakeMin", 0),
                obj("by", "disturbance", "why", "nightmare".equals(cause) ? "做噩梦惊醒" : "半夜醒了"));
        emit(ctx, obj("type", "disturbance", "kind", "nightmare".equals(cause) ? "nightmare" : "wake",
                "cause", cause, "severity", severity, "phase", "awake",
                "scene", extra.get("scene") == null ? null : extra.get("scene"), "detail", detail));
    }

    private static void applyActionEffects(Map<String, Object> state, Map<String, Object> act) {
        Map<String, Object> b = asMap(state.get("body"));
        Map<String, Object> S = asMap(b.get("secretions"));
        Map<String, Object> N = asMap(b.get("inner"));
        Map<String, Object> O = asMap(b.get("organs"));
        Map<String, Object> blood = asMap(O.get("blood"));
        for (Map.Entry<String, Object> e : asMap(act.get("eff")).entrySet()) {
            String k = e.getKey();
            double v = toNum(e.getValue(), 0);
            if ("hydration".equals(k)) blood.put("hydration", clamp(num(blood, "hydration", 0) + v, 0, 1));
            else if (S.containsKey(k)) S.put(k, Math.max(0, Math.min(1.3, num(S, k, 0) + v)));
            else if (N.containsKey(k)) N.put(k, clamp(num(N, k, 0) + v, 0, 1));
        }
    }

    private static void doRestless(Map<String, Object> state, Map<String, Object> s, Map<String, Object> ctx) {
        Map<String, Object> w = asMap(s.get("wake"));
        double now = num(ctx, "now", 0);
        boolean beforeSleepy = now < num(w, "sleepyAtMin", 0);
        boolean nightmare = "nightmare".equals(str(w, "cause", ""));
        double actions = num(w, "actions", 0);
        List<Object[]> table = new ArrayList<>();
        if (nightmare) {
            table.add(new Object[]{"breathe", 0.28}); table.add(new Object[]{"blanket", 0.16}); table.add(new Object[]{"lamp", 0.14});
            table.add(new Object[]{"phone", beforeSleepy && actions < 2 ? 0.24 : 0.10});
            table.add(new Object[]{"water", 0.10}); table.add(new Object[]{"stare", 0.10});
        } else {
            table.add(new Object[]{"breathe", 0.22}); table.add(new Object[]{"water", 0.18});
            table.add(new Object[]{"phone", beforeSleepy ? 0.24 : 0.16});
            table.add(new Object[]{"toilet", 0.14}); table.add(new Object[]{"blanket", 0.12}); table.add(new Object[]{"stare", 0.10});
        }
        String lastPick = w.get("lastPick") == null ? null : str(w, "lastPick", null);
        // JS: filter out lastPick unless actions===0; actions===0 means lastPick is null anyway.
        List<Object[]> filtered = new ArrayList<>();
        for (Object[] row : table) {
            String k = (String) row[0];
            if (lastPick != null && k.equals(lastPick)) continue;
            filtered.add(row);
        }
        double total = 0;
        for (Object[] row : filtered) total += ((Number) row[1]).doubleValue();
        double r = rnd(s, "act:" + Js.numStr(num(s, "awakenings", 0)) + ":" + Js.numStr(actions)) * total;
        String key = (String) filtered.get(filtered.size() - 1)[0];
        for (Object[] row : filtered) {
            r -= ((Number) row[1]).doubleValue();
            if (r <= 0) { key = (String) row[0]; break; }
        }
        w.put("lastPick", key);
        Map<String, Object> act = REST_ACTIONS.get(key);
        w.put("actions", actions + 1);
        List<Object> dur = asArr(act.get("dur"));
        double durVal = round(toNum(dur.get(0), 0) + rnd(s, "adur:" + Js.numStr(num(s, "awakenings", 0)) + ":" + Js.numStr(num(w, "actions", 0)))
                * (toNum(dur.get(1), 0) - toNum(dur.get(0), 0)));
        w.put("nextActionAt", now + durVal + 3 + round(rnd(s, "agap:" + Js.numStr(num(s, "awakenings", 0)) + ":" + Js.numStr(num(w, "actions", 0))) * 3));
        if (bool(act, "phone")) {
            w.put("lastAction", "phone");
            w.put("lastActionUntil", now + durVal);
            w.put("sleepyAtMin", Math.max(num(w, "sleepyAtMin", 0), now + durVal + 6));
        }
        w.put("calm", clamp(num(w, "calm", 0) + num(act, "calm", 0), 0, 1.5));
        applyActionEffects(state, act);
        emit(ctx, obj("type", "disturbance", "kind", "restless", "phase", "awake", "action", key,
                "actionName", act.get("name"), "severity", w.get("severity"),
                "detail", str(act, "icon", "🌀") + " " + str(act, "detail", "")
                        + (bool(act, "phone") ? "（屏幕的光让眼睛更酸，困意被往后推了一点）" : "")));
    }

    private static void tryStartDeliberation(Map<String, Object> state, Map<String, Object> s, Map<String, Object> ctx, double nightReach) {
        Map<String, Object> w = asMap(s.get("wake"));
        Map<String, Object> e = asMap(state.get("emotion"));
        Map<String, Object> S = asMap(asMap(state.get("body")).get("secretions"));
        double now = num(ctx, "now", 0);
        String cause = null;
        double drive = 0;
        if ("nightmare".equals(str(w, "cause", "")) && num(w, "severity", 0) >= 0.35) {
            cause = "nightmare"; drive = clamp(0.45 + 0.5 * num(w, "severity", 0.5), 0, 1);
        } else if (num(e, "loneliness", 0) >= 0.50) {
            cause = "longing"; drive = clamp((num(e, "loneliness", 0) - 0.40) / 0.45, 0.2, 1);
        } else if (num(e, "dejection", 0) >= 0.45 || num(e, "valence", 0) <= 0.30) {
            cause = "special"; drive = 0.50;
        } else if (num(S, "oxytocin", 0) >= 0.72 || num(e, "valence", 0) >= 0.80) {
            cause = "special"; drive = 0.35;
        }
        if (cause == null) return;
        w.put("deliberated", true);
        Map<String, Object> dials = mget(ctx, "dials");
        double A = clamp(dials == null ? 0.5 : num(dials, "expressiveness", 0.5), 0, 1);
        double pConsider = clamp(nightReach * drive * (0.6 + 0.6 * A), 0, 0.92);
        int aw = (int) num(s, "awakenings", 0);
        if (rnd(s, "consider:" + aw) >= pConsider) return;
        Map<String, Object> deliberation = obj("startedAt", now, "resolveAt", now + 8 + round(rnd(s, "delib:" + aw) * 14),
                "cause", cause, "drive", drive, "severity", num(w, "severity", 0), "done", false);
        w.put("deliberation", deliberation);
        s.put("nightMsg", "deliberating");
        String why = "nightmare".equals(cause) ? "刚被噩梦吓醒，心里发慌" : "longing".equals(cause) ? "太想他了，翻来覆去睡不着" : "半夜里心里空落落的，说不清的情绪";
        emit(ctx, obj("type", "disturbance", "kind", "deliberation", "phase", "awake", "cause", cause,
                "detail", "💭 拿起手机又放下：" + why + "，特别想给用户发条消息——可现在是 " + Js.clockString(num(ctx, "clockMin", 0))
                        + "，他肯定睡着了吧，会不会吵到他？……犹豫着要不要发"));
    }

    private static void resolveDeliberation(Map<String, Object> state, Map<String, Object> s, Map<String, Object> ctx, double nightReach) {
        Map<String, Object> w = asMap(s.get("wake"));
        Map<String, Object> d = asMap(w.get("deliberation"));
        double now = num(ctx, "now", 0);
        d.put("done", true);
        double elapsed = Math.max(1, round(now - num(d, "startedAt", now)));
        Map<String, Object> dials = mget(ctx, "dials");
        double A = clamp(dials == null ? 0.5 : num(dials, "expressiveness", 0.5), 0, 1);
        double hm = num(ctx, "clockMin", 0) / 60;
        double timeFear = (hm >= 2 && hm < 4.5) ? 0.62 : (hm >= 4.5 ? 0.82 : 0.72);
        double pSend = nightReach * (0.50 + 0.50 * num(d, "drive", 0)) * (0.55 + 0.45 * A) * timeFear;
        if (num(state, "unanswered", 0) >= 1) pSend *= 0.35;
        pSend = clamp(pSend, 0, 0.92);
        int aw = (int) num(s, "awakenings", 0);
        String nm = str(s, "nightMsg", "none");
        boolean send = rnd(s, "send:" + aw) < pSend && !bool(w, "replied") && !"sent".equals(nm) && !"held".equals(nm);
        if (send) {
            double awakeMinRaw = num(w, "awakeMin", 0);
            long awakeMin = awakeMinRaw == 0 ? (long) round(now - num(w, "at", 0)) : (long) round(awakeMinRaw);
            s.put("pendingSend", obj("cause", d.get("cause"), "severity", num(w, "severity", 0), "drive", round3(num(d, "drive", 0)),
                    "deliberationMin", elapsed, "awakeMin", awakeMin,
                    "clock", Js.clockString(num(ctx, "clockMin", 0)), "scene", w.get("scene") == null ? null : w.get("scene")));
            s.put("nightMsg", "ready");
        } else {
            s.put("nightMsg", "held");
            String cause = str(d, "cause", "");
            String what = "nightmare".equals(cause) ? "被噩梦吓醒，真的有点想找他" : "longing".equals(cause) ? "真的太想他了" : "心里乱糟糟的";
            emit(ctx, obj("type", "disturbance", "kind", "held_back", "phase", "awake", "cause", d.get("cause"), "deliberationMin", elapsed,
                    "detail", "🤐 犹豫了 " + Js.numStr(elapsed) + " 分钟，还是没发：" + what + "，可 " + Js.clockString(num(ctx, "clockMin", 0))
                            + " 他肯定睡熟了，别吵到他——叹了口气，把手机扣在枕头边"));
        }
    }

    private static void backToSleep(Map<String, Object> state, Map<String, Object> s, Map<String, Object> ctx) {
        Map<String, Object> w = asMap(s.get("wake"));
        long awakeMin = (long) Math.max(1, round(num(ctx, "now", 0) - num(w, "at", 0)));
        String cause = str(w, "cause", "");
        s.put("mode", "asleep");
        s.put("phase", "falling");
        s.put("wake", null);
        s.put("pendingSend", null);
        s.put("resumedCount", num(s, "resumedCount", 0) + 1);
        enter(ctx, "sleeping", num(ctx, "clockMin", 0), num(ctx, "wakeMin", 0), obj("by", "disturbance", "why", "又睡着了"));
        String detail = "nightmare".equals(cause)
                ? "兜兜转转 " + awakeMin + " 分钟，眼皮实在撑不住了，总算又睡着了（" + Js.clockString(num(ctx, "clockMin", 0)) + "）"
                : "醒了 " + awakeMin + " 分钟，困意又漫上来，迷迷糊糊睡回去了（" + Js.clockString(num(ctx, "clockMin", 0)) + "）";
        emit(ctx, obj("type", "disturbance", "kind", "back_to_sleep", "phase", "falling", "awakeMin", awakeMin, "detail", detail));
    }

    private static void tickAwake(Map<String, Object> state, Map<String, Object> s, Map<String, Object> ctx) {
        Map<String, Object> w = asMap(s.get("wake"));
        if (w == null) { s.put("mode", "asleep"); return; }
        double now = num(ctx, "now", 0);
        double dt = num(ctx, "dtMin", 0);
        s.put("awakeTotalMin", num(s, "awakeTotalMin", 0) + dt);
        w.put("awakeMin", now - num(w, "at", 0));
        Map<String, Object> e = asMap(state.get("emotion"));
        Map<String, Object> S = asMap(asMap(state.get("body")).get("secretions"));

        int maxAct = "nightmare".equals(str(w, "cause", "")) ? 3 : 2;
        if (now >= num(w, "nextActionAt", 0) && num(w, "actions", 0) < maxAct && num(w, "awakeMin", 0) < 120) doRestless(state, s, ctx);

        if (!bool(w, "insomnia") && num(w, "awakeMin", 0) >= 40) {
            w.put("insomnia", true);
            s.put("insomniaCount", num(s, "insomniaCount", 0) + 1);
            e.put("irritation", clamp(num(e, "irritation", 0) + 0.08, 0, 1));
            Map<String, Object> N = asMap(asMap(state.get("body")).get("inner"));
            N.put("stress", clamp(num(N, "stress", 0) + 0.05, 0, 1));
            emit(ctx, obj("type", "disturbance", "kind", "insomnia", "phase", "awake", "awakeMin", round(num(w, "awakeMin", 0)),
                    "detail", "😵 翻来覆去 " + Js.numStr(round(num(w, "awakeMin", 0))) + " 分钟了还是睡不着（失眠）：越急越清醒，脑子里乱糟糟的，有点烦"));
        }
        if (bool(w, "insomnia")) s.put("insomniaMin", num(s, "insomniaMin", 0) + dt);

        double nightReach = toNum(ctx.get("nightReach"), 0);
        if (nightReach > 0 && !bool(w, "replied")) {
            String nm = str(s, "nightMsg", "none");
            if (!bool(w, "deliberated") && !"sent".equals(nm) && !"held".equals(nm)
                    && num(w, "awakeMin", 0) >= 4 && num(ctx, "clockMin", 0) < num(ctx, "wakeMin", 0) - 20) {
                tryStartDeliberation(state, s, ctx, nightReach);
            }
            Map<String, Object> d = mget(w, "deliberation");
            if (d != null && !bool(d, "done") && now >= num(d, "resolveAt", 0)) resolveDeliberation(state, s, ctx, nightReach);
        }

        if (now >= num(w, "sleepyAtMin", 0)) {
            double over = now - num(w, "sleepyAtMin", 0);
            double pMin = 0.032 * (1 + Math.min(1.6, over / 15));
            if ("nightmare".equals(str(w, "cause", "")))
                pMin *= 1 - 0.35 * clamp((num(w, "severity", 0) - 0.5) / 0.45, 0, 1);
            if (bool(w, "insomnia")) pMin *= 1.25;
            if (bool(w, "replied")) pMin *= 1.7;
            if ("phone".equals(str(w, "lastAction", "")) && now < num(w, "lastActionUntil", 0)) pMin *= 0.35;
            if (num(e, "arousal", 0) > 0.65) pMin *= 0.55;
            if (num(S, "cortisol", 0) > 0.55) pMin *= 0.6;
            pMin *= 1 + 0.45 * Math.min(1, num(w, "calm", 0));
            double p = 1 - Math.pow(1 - clamp(pMin, 0, 0.5), dt);
            s.put("tickSeq", num(s, "tickSeq", 0) + 1);
            if (rnd(s, "onset:" + Js.numStr(num(s, "tickSeq", 0))) < p) backToSleep(state, s, ctx);
        }
    }

    private static boolean tickSleeping(Map<String, Object> state, Map<String, Object> s, Map<String, Object> ctx) {
        s.put("asleepTotalMin", num(s, "asleepTotalMin", 0) + num(ctx, "dtMin", 0));
        double el = num(s, "asleepTotalMin", 0);
        int cyc = (int) Math.floor(el / 90);
        double pos = el % 90;
        String phase = "deep";
        if (el < 20) phase = "falling";
        else if (pos >= 70) phase = "rem";
        else if (pos >= 45) phase = "light";
        s.put("phase", phase);

        Map<String, Object> dreamCycles = asMap(s.get("dreamCycles"));
        String cycKey = String.valueOf(cyc);
        if (bool(s, "willNightmare") && !bool(s, "nightmareDone") && "rem".equals(phase)
                && cyc == (int) num(s, "nightmareCycle", 0) && pos >= 78) {
            s.put("nightmareDone", true);
            dreamCycles.put(cycKey, true);
            s.put("nightmares", num(s, "nightmares", 0) + 1);
            String scene = pickFrom(NIGHTMARES, s, "nmscene");
            Map<String, Object> extra = obj("scene", scene,
                    "detail", "😱 做噩梦了：「" + scene + "」—— 猛地惊醒，心咚咚直跳，背后一层冷汗");
            wakeUp(state, ctx, "nightmare", num(s, "nightmareSeverity", 0.5), extra);
            return true;
        }
        if ("rem".equals(phase) && !bool(dreamCycles, cycKey)) {
            dreamCycles.put(cycKey, true);
            if (num(s, "dreams", 0) < 3 && cyc != (int) num(s, "nightmareCycle", 0) && rnd(s, "dream?" + cyc) < 0.60) {
                s.put("dreams", num(s, "dreams", 0) + 1);
                String scene = pickFrom(DREAMS, s, "dreamsc" + cyc);
                emit(ctx, obj("type", "disturbance", "kind", "dream", "phase", "rem", "cycle", cyc + 1, "scene", scene,
                        "detail", "🌙 做梦（第 " + (cyc + 1) + " 个睡眠周期）：" + scene));
            }
        }
        if (bool(s, "willBriefWake") && !bool(s, "briefDone") && el >= num(s, "briefAtMin", 0)) {
            s.put("briefDone", true);
            Map<String, Object> extra = obj("detail", "🛏 睡到一半迷迷糊糊醒了一下：翻了个身，意识有点清醒，但还困得睁不开眼");
            wakeUp(state, ctx, "brief", 0.15, extra);
            return true;
        }
        return false;
    }

    public static boolean tick(Map<String, Object> state, Map<String, Object> ctx) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null || !bool(s, "inNight")) return false;
        if (!bool(ctx, "inSleepAnchor")) return false;
        if ("awake".equals(str(s, "mode", ""))) {
            tickAwake(state, s, ctx);
            return "awake".equals(str(s, "mode", ""));
        }
        tickSleeping(state, s, ctx);
        return "awake".equals(str(s, "mode", ""));
    }

    public static Map<String, Object> takeNightSend(Map<String, Object> state) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null || !"awake".equals(str(s, "mode", "")) || s.get("pendingSend") == null) return null;
        return obj("reason", "night_wake", "night", s.get("pendingSend"));
    }

    public static void markNightSent(Map<String, Object> state) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null) return;
        s.put("nightMsg", "sent");
        s.put("pendingSend", null);
        Map<String, Object> w = mget(s, "wake");
        if (w != null) w.put("deliberation", null);
    }

    public static void nightSendBlocked(Map<String, Object> state) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null) return;
        s.put("nightMsg", "held");
        s.put("pendingSend", null);
    }

    public static void noteUserReplied(Map<String, Object> state) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null || !bool(s, "inNight") || !"awake".equals(str(s, "mode", "")) || s.get("wake") == null) return;
        Map<String, Object> w = asMap(s.get("wake"));
        w.put("replied", true);
        w.put("repliedAt", state.get("mindMinutes"));
        String nm = str(s, "nightMsg", "none");
        if ("deliberating".equals(nm) || s.get("pendingSend") != null) {
            s.put("nightMsg", "held"); s.put("pendingSend", null); w.put("deliberation", null);
        }
        double mind = num(state, "mindMinutes", 0);
        w.put("sleepyAtMin", Math.min(num(w, "sleepyAtMin", 0), mind + 8));
        w.put("calm", clamp(num(w, "calm", 0) + 0.6, 0, 1.5));
    }

    public static Map<String, Object> view(Map<String, Object> state) {
        Map<String, Object> s = mget(state, "sleep");
        if (s == null) return null;
        double now = num(state, "mindMinutes", 0);
        boolean inNight = bool(s, "inNight");
        Map<String, Object> w = inNight ? mget(s, "wake") : null;
        Map<String, Object> wakeView = null;
        if (w != null) {
            Map<String, Object> d = mget(w, "deliberation");
            wakeView = obj("at", w.get("clock"), "cause", w.get("cause"), "severity", w.get("severity"),
                    "awakeMin", round(now - num(w, "at", 0)),
                    "sleepyInMin", Math.max(0, round(num(w, "sleepyAtMin", 0) - now)),
                    "insomnia", bool(w, "insomnia"),
                    "deliberating", d != null && !bool(d, "done"),
                    "replied", bool(w, "replied"));
        }
        Map<String, Object> lastNight = mget(s, "lastNight");
        String nightMsg = inNight ? str(s, "nightMsg", "none") : (lastNight != null ? str(lastNight, "nightMsg", "none") : "none");
        Map<String, Object> body = mget(state, "body");
        double debt = body != null && mget(body, "inner") != null ? round3(num(asMap(body.get("inner")), "sleepDebt", 0)) : 0;
        return obj("inNight", inNight, "nightKey", s.get("nightKey"),
                "mode", inNight ? s.get("mode") : "awake", "phase", inNight ? s.get("phase") : null,
                "asleepMin", round(num(s, "asleepTotalMin", 0)), "awakeMin", round(num(s, "awakeTotalMin", 0)),
                "awakenings", num(s, "awakenings", 0), "dreams", num(s, "dreams", 0), "nightmares", num(s, "nightmares", 0),
                "nightMsg", nightMsg,
                "sleepy", w != null && w.get("sleepyAtMin") != null && now >= num(w, "sleepyAtMin", 0),
                "wake", wakeView, "lastNight", lastNight, "debt", debt);
    }
}