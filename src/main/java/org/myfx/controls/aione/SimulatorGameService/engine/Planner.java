package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of planner.js */
public final class Planner {
    public static final int DAY_MIN = 1440;
    private static final Map<String, List<Map<String, Object>>> ANCHOR_CACHE = new HashMap<>();
    private static final Set<String> SICK_AVOID = Set.of("exercise", "hotspring", "gaming", "internet", "club", "hangout", "grocery", "call", "walk");

    public static class Cand {
        public final String id;
        public final double durLo, durHi;
        public final Double winLo, winHi;
        public final Predicate<Map<String, Object>> ok;
        public final ToDoubleFunction<Map<String, Object>> score;
        public final Function<Map<String, Object>, String> why;

        public Cand(String id, double durLo, double durHi, Double winLo, Double winHi,
                    Predicate<Map<String, Object>> ok, ToDoubleFunction<Map<String, Object>> score,
                    Function<Map<String, Object>, String> why) {
            this.id = id; this.durLo = durLo; this.durHi = durHi;
            this.winLo = winLo; this.winHi = winHi;
            this.ok = ok; this.score = score; this.why = why;
        }
    }

    private static double need(Map<String, Object> c, String k) {
        Map<String, Object> n = mget(c, "needs");
        return n == null ? 0 : num(n, k, 0);
    }
    private static double done(Map<String, Object> c, String id) {
        Map<String, Object> today = mget(c, "today");
        return today == null ? 0 : num(today, id, 0);
    }
    private static boolean inWin(Map<String, Object> c, double a, double b) {
        double cm = num(c, "clockMin", 0);
        return cm >= a && cm < b;
    }
    private static double daysAgo(Map<String, Object> c, String id) {
        Map<String, Object> lastDone = mget(c, "lastDone");
        if (lastDone != null && lastDone.get(id) != null && c.get("dayIndex") != null) {
            return num(c, "dayIndex", 0) - toNum(lastDone.get(id), 0);
        }
        return 999;
    }
    private static String pct(double v) { return Js.numStr(round(clamp01(v) * 100)) + "%"; }
    private static double sick(Map<String, Object> c) { return need(c, "sick"); }
    private static double socialNeed(Map<String, Object> c) { return need(c, "socialNeed"); }
    private static boolean weatherBad(Map<String, Object> c) {
        Map<String, Object> w = mget(c, "weather");
        return w != null && "bad".equals(str(w, "outdoor", ""));
    }
    private static boolean weatherSunny(Map<String, Object> c) {
        Map<String, Object> w = mget(c, "weather");
        return w != null && "sunny".equals(str(w, "id", ""));
    }
    private static String season(Map<String, Object> c) { return str(c, "seasonId", ""); }
    private static boolean weekend(Map<String, Object> c) { return "weekend".equals(str(c, "dayType", "")); }
    private static boolean weekday(Map<String, Object> c) { return "weekday".equals(str(c, "dayType", "")); }

    public static final List<Cand> CANDIDATES = new ArrayList<>();

    static {
        // breakfast
        CANDIDATES.add(new Cand("breakfast", 25, 45, 330.0, 620.0,
                c -> need(c, "hunger") >= 0.34 && done(c, "breakfast") == 0,
                c -> 0.12 + (need(c, "hunger") - 0.30) * 2.4 + (num(c, "clockMin", 0) < 480 ? 0.22 : 0),
                c -> "早上饿了（饥饿 " + pct(need(c, "hunger")) + "），在家弄点吃的"));
        // lunch
        CANDIDATES.add(new Cand("lunch", 30, 50, 660.0, 840.0,
                c -> need(c, "hunger") >= 0.34 && done(c, "lunch") == 0,
                c -> 0.10 + (need(c, "hunger") - 0.30) * 2.4 + (num(c, "clockMin", 0) >= 700 && num(c, "clockMin", 0) < 800 ? 0.28 : 0.05),
                c -> "到饭点了，饿了（饥饿 " + pct(need(c, "hunger")) + "），去食堂"));
        // dinner
        CANDIDATES.add(new Cand("dinner", 30, 55, 1020.0, 1200.0,
                c -> need(c, "hunger") >= 0.34 && done(c, "dinner") == 0,
                c -> 0.10 + (need(c, "hunger") - 0.30) * 2.4 + (num(c, "clockMin", 0) >= 1040 && num(c, "clockMin", 0) < 1160 ? 0.26 : 0.05),
                c -> "晚饭时间，饥饿 " + pct(need(c, "hunger")) + "，去食堂"));
        // nap
        CANDIDATES.add(new Cand("nap", 25, 50, 740.0, 870.0,
                c -> done(c, "nap") == 0 && (need(c, "energy") < 0.72 || need(c, "sleepiness") > 0.42),
                c -> 0.12 + Math.max(0, 0.72 - need(c, "energy")) * 1.8 + need(c, "sleepiness") * 0.5 + (num(c, "clockMin", 0) < 810 ? 0.22 : 0),
                c -> "中午犯困（精力 " + pct(need(c, "energy")) + " / 困意 " + pct(need(c, "sleepiness")) + "），眯一会儿"));
        // homework
        CANDIDATES.add(new Cand("homework", 50, 85, 1060.0, 1410.0,
                c -> weekday(c) && !bool(c, "homeworkDone"),
                c -> {
                    double late = clamp((num(c, "clockMin", 0) - 1140) / 260, 0, 1);
                    Map<String, Object> today = mget(c, "today");
                    boolean hwDone = today != null && bool(today, "homework");
                    return 0.30 + late * 1.15 + (need(c, "stress") < 0.55 ? 0.14 : 0) - (hwDone ? 0.6 : 0) - sick(c) * 0.25;
                },
                c -> num(c, "clockMin", 0) >= 1260 ? "作业还没写，再拖就要熬夜了，硬着头皮写" : "作业还没动，趁早写掉"));
        // study
        CANDIDATES.add(new Cand("study", 40, 80, 420.0, 1350.0,
                c -> need(c, "stress") < 0.82 && need(c, "energy") > 0.30,
                c -> 0.18
                        + (weekday(c) ? (num(c, "clockMin", 0) >= 1060 ? 0.24 : 0.04) : (num(c, "clockMin", 0) < 720 ? 0.30 : 0.08))
                        + (need(c, "stress") < 0.5 ? 0.10 : 0)
                        - done(c, "study") * 0.32
                        - (num(c, "clockMin", 0) >= 1320 ? 0.50 : 0)
                        - sick(c) * 0.25,
                c -> weekend(c) && num(c, "clockMin", 0) < 720 ? "周末上午脑子清楚，去图书馆坐会儿" : "想看点书，去图书馆"));
        // gaming
        CANDIDATES.add(new Cand("gaming", 50, 110, 540.0, 1380.0,
                c -> need(c, "energy") > 0.30,
                c -> 0.02
                        + Math.max(0, need(c, "stress") - 0.25) * 1.10
                        + (weekend(c) ? 0.08 : 0)
                        + (num(c, "clockMin", 0) >= 1080 ? 0.08 : 0)
                        + (weatherBad(c) ? 0.08 : 0)
                        + ("summer".equals(season(c)) ? 0.03 : 0)
                        - done(c, "gaming") * 0.45
                        - (need(c, "energy") < 0.45 ? 0.30 : 0),
                c -> need(c, "stress") >= 0.5 ? "心里烦（压力 " + pct(need(c, "stress")) + "），想开黑发泄一下" : "手痒，想去网吧打两把"));
        // internet
        CANDIDATES.add(new Cand("internet", 30, 65, 480.0, 1380.0,
                c -> need(c, "energy") > 0.25,
                c -> 0.03
                        + Math.max(0, need(c, "stress") - 0.30) * 0.70
                        + (weatherBad(c) ? 0.06 : 0)
                        + (num(c, "clockMin", 0) >= 1080 ? 0.06 : 0)
                        - done(c, "internet") * 0.50,
                c -> "不想动脑，去网吧刷会儿网页"));
        // relax
        CANDIDATES.add(new Cand("relax", 25, 60, 340.0, 1410.0,
                c -> true,
                c -> 0.14 + need(c, "stress") * 0.50
                        + (need(c, "energy") < 0.5 ? (0.5 - need(c, "energy")) * 1.5 : 0)
                        + (num(c, "clockMin", 0) >= 1320 ? 0.20 : 0)
                        + sick(c) * 0.20
                        - done(c, "relax") * 0.18,
                c -> num(c, "clockMin", 0) >= 1320 ? "快睡觉了，在家洗漱、刷会儿手机" : "没什么事，在家瘫一会儿"));
        // exercise
        CANDIDATES.add(new Cand("exercise", 35, 65, 420.0, 1120.0,
                c -> !World.badWeatherFor(World.ACTIVITIES.get("exercise"), mget(c, "weather")) && need(c, "energy") > 0.45 && need(c, "hunger") < 0.85,
                c -> 0.06 + need(c, "stress") * 0.85
                        + (num(c, "clockMin", 0) >= 960 ? 0.12 : 0)
                        + ("summer".equals(season(c)) ? 0.06 : 0)
                        - done(c, "exercise") * 0.70,
                c -> "坐了一天，想动一动（压力 " + pct(need(c, "stress")) + "）"));
        // walk
        CANDIDATES.add(new Cand("walk", 25, 55, 420.0, 1140.0,
                c -> !World.badWeatherFor(World.ACTIVITIES.get("walk"), mget(c, "weather")),
                c -> 0.06 + need(c, "stress") * 0.50
                        + (weatherSunny(c) ? 0.16 : 0.02)
                        + (weekend(c) ? 0.08 : 0)
                        + ("autumn".equals(season(c)) || "spring".equals(season(c)) ? 0.05 : 0)
                        - done(c, "walk") * 0.50,
                c -> weatherSunny(c) ? "外面出太阳了，想去操场走两圈" : "想出去透透气，沿跑道走两圈"));
        // hotspring
        CANDIDATES.add(new Cand("hotspring", 45, 80, 480.0, 1340.0,
                c -> {
                    Map<String, Object> w = mget(c, "weather");
                    if (w == null) return false;
                    String outdoor = str(w, "outdoor", "");
                    String wid = str(w, "id", "");
                    return !("bad".equals(outdoor) && !"snow".equals(wid)) && need(c, "stress") >= 0.42;
                },
                c -> (need(c, "stress") - 0.38) * 1.7
                        + ("winter".equals(season(c)) ? 0.10 : "autumn".equals(season(c)) ? 0.04 : "summer".equals(season(c)) ? -0.10 : 0)
                        + (weekend(c) ? 0.06 : 0)
                        - done(c, "hotspring") * 1.20,
                c -> "浑身紧绷（压力 " + pct(need(c, "stress")) + "），想去泡个温泉松一松"));
        // cook
        CANDIDATES.add(new Cand("cook", 30, 60, 600.0, 1180.0,
                c -> ((num(c, "clockMin", 0) >= 630 && num(c, "clockMin", 0) < 780) || (num(c, "clockMin", 0) >= 1020 && num(c, "clockMin", 0) < 1160))
                        && need(c, "hunger") >= 0.34 && done(c, "cook") == 0 && done(c, "lunch") == 0 && done(c, "dinner") == 0,
                c -> 0.10 + (need(c, "hunger") - 0.30) * 2.2
                        + (weekend(c) ? 0.20 : 0.02)
                        + (num(c, "clockMin", 0) >= 1040 && num(c, "clockMin", 0) < 1140 ? 0.10 : 0)
                        + (need(c, "stress") >= 0.45 ? 0.06 : 0),
                c -> weekend(c) ? "周末不想去食堂，家里有菜（饥饿 " + pct(need(c, "hunger")) + "），自己做一顿" : "食堂吃腻了，回家随便做点（饥饿 " + pct(need(c, "hunger")) + "）"));
        // laundry
        CANDIDATES.add(new Cand("laundry", 20, 35, 540.0, 1200.0,
                c -> done(c, "laundry") == 0 && need(c, "energy") > 0.35,
                c -> 0.08 + (weekend(c) ? 0.22 : 0.04) + (num(c, "clockMin", 0) >= 540 && num(c, "clockMin", 0) < 720 ? 0.12 : 0),
                c -> weekend(c) ? "周末把攒了一周的衣服洗了" : "换下来的衣服堆了两天，晚上洗一桶"));
        // grocery
        CANDIDATES.add(new Cand("grocery", 20, 40, 540.0, 1230.0,
                c -> done(c, "grocery") == 0 && need(c, "energy") > 0.35 && need(c, "hunger") < 0.80,
                c -> 0.06 + (weekend(c) ? 0.16 : 0.03) + (num(c, "clockMin", 0) >= 1020 ? 0.10 : 0) + (need(c, "stress") >= 0.40 ? 0.05 : 0),
                c -> num(c, "clockMin", 0) >= 1020 ? "冰箱空了，去超市补点零食和明天的菜" : "顺路去超市逛逛，买点日用品"));
        // club
        CANDIDATES.add(new Cand("club", 50, 90, 960.0, 1290.0,
                c -> daysAgo(c, "club") >= 2 && (weekend(c) ? (num(c, "clockMin", 0) >= 840 && socialNeed(c) >= 0.55) : (num(c, "clockMin", 0) >= 1020 && socialNeed(c) >= 0.55)),
                c -> (socialNeed(c) - 0.50) * 1.6
                        + (weekend(c) ? 0.12 : 0.04)
                        + (num(c, "clockMin", 0) >= 1080 ? 0.08 : 0)
                        + (need(c, "energy") > 0.5 ? 0.05 : -0.10)
                        - done(c, "club") * 1.20,
                c -> "几天没跟人好好说话了（社交需求 " + pct(socialNeed(c)) + "），今晚社团有活动"));
        // call
        CANDIDATES.add(new Cand("call", 15, 35, 480.0, 1320.0,
                c -> daysAgo(c, "call") >= 1 && socialNeed(c) >= 0.60 && need(c, "energy") > 0.30,
                c -> 0.05
                        + (socialNeed(c) - 0.55) * 1.4
                        + (num(c, "clockMin", 0) >= 1140 ? 0.12 : 0)
                        + (weekend(c) ? 0.06 : 0)
                        - done(c, "call") * 1.20,
                c -> "有点想找人聊聊（社交需求 " + pct(socialNeed(c)) + "），给朋友打个电话"));
        // hangout
        CANDIDATES.add(new Cand("hangout", 70, 120, 780.0, 1260.0,
                c -> weekend(c) && need(c, "energy") > 0.45 && socialNeed(c) >= 0.55 && done(c, "hangout") == 0,
                c -> 0.12
                        + (socialNeed(c) - 0.50) * 1.2
                        + (need(c, "stress") >= 0.35 ? 0.08 : 0)
                        + (weatherBad(c) ? 0.04 : 0),
                c -> "周末约了朋友，去咖啡馆坐坐聊聊天"));
        // rest_sick
        CANDIDATES.add(new Cand("rest_sick", 45, 90, 360.0, 1400.0,
                c -> sick(c) >= 0.25,
                c -> 0.28 + sick(c) * 1.05
                        + (need(c, "energy") < 0.5 ? (0.5 - need(c, "energy")) * 0.5 : 0)
                        - done(c, "rest_sick") * 0.12,
                c -> "感冒了难受（症状 " + pct(sick(c)) + "），在家躺着养病"));
    }

    public static List<Map<String, Object>> anchorsFor(String dayType, String seasonId) {
        String key = dayType + "|" + (seasonId == null || seasonId.isEmpty() ? "spring" : seasonId);
        if (ANCHOR_CACHE.containsKey(key)) return ANCHOR_CACHE.get(key);
        Map<String, Object> sea = Calendar.SEASONS.getOrDefault(seasonId, Calendar.SEASONS.get("spring"));
        int wakeMin = 360 + (int) num(sea, "wakeShift", 0);
        int sleepMin = Math.min(DAY_MIN, 1410 + (int) num(sea, "sleepShift", 0));
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(obj("id", "sleeping", "from", 0, "to", wakeMin));
        list.add(obj("id", "sleeping", "from", sleepMin, "to", DAY_MIN));
        if ("weekday".equals(dayType)) {
            list.add(obj("id", "commute_am", "from", 430, "to", 470));
            list.add(obj("id", "class_am", "from", 470, "to", 710));
            list.add(obj("id", "commute_pm", "from", 820, "to", 840));
            list.add(obj("id", "class_pm", "from", 840, "to", 1000));
        }
        list.sort((a, b) -> {
            int c = Double.compare(num(a, "from", 0), num(b, "from", 0));
            return c != 0 ? c : Double.compare(num(a, "to", 0), num(b, "to", 0));
        });
        ANCHOR_CACHE.put(key, list);
        return list;
    }

    public static Map<String, Object> anchorAt(double minuteOfDay, String dayType, String seasonId) {
        double m = Js.mod(Math.floor(minuteOfDay), DAY_MIN);
        for (Map<String, Object> a : anchorsFor(dayType, seasonId)) {
            if (m >= num(a, "from", 0) && m < num(a, "to", 0)) return a;
        }
        return null;
    }

    public static double nextAnchorStart(double minuteOfDay, String dayType, String seasonId) {
        double m = Js.mod(Math.floor(minuteOfDay), DAY_MIN);
        double next = DAY_MIN;
        for (Map<String, Object> a : anchorsFor(dayType, seasonId)) {
            double f = num(a, "from", 0);
            if (f > m && f < next) next = f;
        }
        return next;
    }

    public static Map<String, Object> chooseNext(Map<String, Object> ctx, Rand.Source rng) {
        double nextStart = ctx.get("untilNextAnchor") == null ? DAY_MIN : num(ctx, "untilNextAnchor", DAY_MIN);
        double cap = Math.max(15, Math.floor(nextStart - num(ctx, "clockMin", 0)));
        double sickNow = clamp(sick(ctx), 0, 1);
        List<Map<String, Object>> scores = new ArrayList<>();
        for (Cand cand : CANDIDATES) {
            if (cand.winLo != null && !inWin(ctx, cand.winLo, cand.winHi)) continue;
            if (sickNow >= 0.30 && SICK_AVOID.contains(cand.id)) continue;
            if (cand.ok != null && !cand.ok.test(ctx)) continue;
            if (cand.durLo > cap) continue;
            double base = cand.score == null ? 0 : cand.score.applyAsDouble(ctx);
            double jitter = rng != null ? rng.next() * 0.16 : 0;
            scores.add(obj("cand", cand, "score", base + jitter));
        }
        scores.sort((a, b) -> Double.compare(num(b, "score", 0), num(a, "score", 0)));
        Map<String, Object> pick = scores.isEmpty() ? null : scores.get(0);
        if (pick == null || num(pick, "score", 0) < 0.12) {
            Cand relax = CANDIDATES.stream().filter(x -> x.id.equals("relax")).findFirst().orElseThrow();
            pick = obj("cand", relax, "score", pick != null ? num(pick, "score", 0) : 0.0);
        }
        Cand cand = (Cand) pick.get("cand");
        double lo = cand.durLo, hi = cand.durHi;
        double minutes = round(lo + (rng != null ? rng.next() : 0.5) * (hi - lo));
        minutes = Math.max(10, Math.min(minutes, cap));
        String id = cand.id;
        String altFrom = null;
        if (World.badWeatherFor(World.ACTIVITIES.get(id), mget(ctx, "weather"))) {
            altFrom = id;
            id = World.weatherAlt(id, mget(ctx, "weather"));
        }
        String why = cand.why != null ? cand.why.apply(ctx) : "";
        return obj("id", id, "minutes", minutes, "score", Math.round(num(pick, "score", 0) * 1000) / 1000.0, "why", why, "altFrom", altFrom);
    }

    public static Rand.Source rngFor(String dateKey, int decisionIndex) {
        return Rand.mulberry32(Rand.hashStr(dateKey + "|plan|" + decisionIndex));
    }

    public static String clockStr(double m) {
        double mod = ((m % DAY_MIN) + DAY_MIN) % DAY_MIN;
        return Js.pad2((int) Math.floor(mod / 60)) + ":" + Js.pad2((int) Math.floor(m) % 60);
    }
}