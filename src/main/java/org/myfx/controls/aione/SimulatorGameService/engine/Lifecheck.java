package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Json;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of lifecheck.js — checks that daily routines in events.jsonl look human. */
public final class Lifecheck {
    private static class Seg {
        String id, name, by, dateKey;
        double from, to, d, absStart, absEnd;
    }

    private static String pad2(int n) { return String.format("%02d", n); }
    private static String hm(double m) {
        double mm = ((m % 1440) + 1440) % 1440;
        return pad2((int) Math.floor(mm / 60)) + ":" + pad2((int) Math.round(m) % 60);
    }
    private static double parseHM(String s) {
        String[] p = String.valueOf(s).split(":");
        double h = toNum(p[0], 0), m = p.length > 1 ? toNum(p[1], 0) : 0;
        return (h * 60 + m) % 1440;
    }
    private static long dayNum(String dateKey) { return LocalDate.parse(dateKey).toEpochDay(); }
    private static String fixed1(double v) { return Js.toFixed(v, 1); }

    @SuppressWarnings("unchecked")
    public static int run(String file, boolean jsonOut) {
        Path path = Paths.get(file);
        if (!Files.exists(path)) {
            System.err.println("找不到事件文件：" + file + "（请先启动一次小世界引擎生成事件文件）");
            return 2;
        }
        List<Map<String, Object>> raw = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(path)) {
                if (line.isBlank()) continue;
                try { Map<String, Object> m = Json.parseMap(line); if (m != null) raw.add(m); } catch (Exception ignored) {}
            }
        } catch (Exception e) { System.err.println(e.getMessage()); return 2; }

        List<Seg> segs = new ArrayList<>();
        Map<String, Map<String, Object>> days = new LinkedHashMap<>();
        Map<String, String> weatherDays = new LinkedHashMap<>();
        Map<String, Set<String>> illnessDays = new LinkedHashMap<>();
        String lastDateKey = null;
        for (Map<String, Object> e : raw) {
            String type = str(e, "type", "");
            Map<String, Object> state = mget(e, "state");
            Map<String, Object> stDate = state == null ? null : mget(state, "date");
            if ("illness".equals(type) && stDate != null && stDate.get("dateKey") != null) {
                String dk = str(stDate, "dateKey", "");
                illnessDays.computeIfAbsent(dk, k -> new LinkedHashSet<>()).add(str(e, "kind", ""));
            }
            if ("weather".equals(type) && e.get("date") != null) {
                Map<String, Object> d = asMap(e.get("date"));
                if (d.get("dateKey") != null) weatherDays.put(str(d, "dateKey", ""), e.get("weather") == null ? null : str(asMap(e.get("weather")), "name", ""));
            }
            String dateKey = e.get("dateKey") == null ? "" : str(e, "dateKey", "");
            if ("activity".equals(type) && "start".equals(str(e, "kind", "")) && !dateKey.isEmpty()) {
                lastDateKey = dateKey;
                long d = dayNum(dateKey);
                double from = parseHM(str(e, "from", ""));
                double toRaw = parseHM(str(e, "until", ""));
                double to = toRaw <= from ? 1440 : toRaw;
                Seg s = new Seg();
                s.id = str(e, "activityId", ""); s.name = str(e, "activity", ""); s.by = str(e, "by", "");
                s.from = from; s.to = to; s.d = d; s.dateKey = dateKey;
                s.absStart = d * 1440 + from; s.absEnd = d * 1440 + to;
                segs.add(s);
                Map<String, Object> di = days.computeIfAbsent(dateKey, k -> {
                    Map<String, Object> m = obj("dateKey", k, "meals", new LinkedHashMap<String, Object>(), "eats", new ArrayList<Object>(),
                            "selfcareEat", new ArrayList<Object>(), "classes", new ArrayList<Object>(), "activities", new ArrayList<Object>());
                    return m;
                });
                asArr(di.get("activities")).add(obj("id", s.id, "from", from, "to", to, "by", s.by));
                String mealId = s.id;
                if ("cook".equals(mealId)) mealId = from < 900 ? "lunch" : "dinner";
                if ("breakfast".equals(mealId) || "lunch".equals(mealId) || "dinner".equals(mealId)) {
                    asMap(di.get("meals")).put(mealId, from); asArr(di.get("eats")).add(from);
                }
                if ("class_am".equals(s.id) || "class_pm".equals(s.id)) asArr(di.get("classes")).add(obj("id", s.id, "from", from, "to", to));
            } else if ("selfcare".equals(type) && "eat".equals(str(e, "kind", "")) && lastDateKey != null) {
                Map<String, Object> di = days.get(lastDateKey);
                if (di != null && e.get("clock") != null && bool(e.get("clock"))) {
                    double m = parseHM(str(e, "clock", ""));
                    asArr(di.get("selfcareEat")).add(m); asArr(di.get("eats")).add(m);
                }
            }
        }
        if (segs.isEmpty()) { System.err.println("事件里没有 activity 记录，没法检查"); return 2; }
        segs.sort(Comparator.comparingDouble(s -> s.absStart));
        for (int i = 0; i < segs.size() - 1; i++) {
            Seg cur = segs.get(i), next = segs.get(i + 1);
            if (next.absStart < cur.absEnd) cur.absEnd = Math.max(cur.absStart, next.absStart);
            else if ("sleeping".equals(cur.id) && next.absStart > cur.absEnd) cur.absEnd = next.absStart;
        }
        double dataEnd = segs.get(segs.size() - 1).absEnd;
        List<String> sortedKeys = new ArrayList<>(days.keySet()); Collections.sort(sortedKeys);
        List<Map<String, Object>> report = new ArrayList<>();
        int hardFail = 0;
        for (int ki = 0; ki < sortedKeys.size(); ki++) {
            String key = sortedKeys.get(ki);
            Map<String, Object> di = days.get(key);
            double d = dayNum(key);
            double B = (d + 1) * 1440;
            String nextKey = ki + 1 < sortedKeys.size() ? sortedKeys.get(ki + 1) : null;
            if (nextKey == null || dataEnd < B + 60) continue;
            List<Seg> todays = segs.stream().filter(s -> s.absEnd > d * 1440 && s.absStart < B).collect(Collectors.toList());
            List<String> issues = new ArrayList<>();
            List<String> notes = new ArrayList<>();
            double nWin0 = d * 1440 + 18 * 60;
            double nWin1 = Math.min(B + 12 * 60, dataEnd);
            List<Map<String, Object>> nightSleepSegs = new ArrayList<>();
            for (Seg s : segs) {
                if ("sleeping".equals(s.id) && s.absEnd > nWin0 && s.absStart < nWin1) {
                    double a = Math.max(s.absStart, nWin0), b = Math.min(s.absEnd, nWin1);
                    if (b > a) nightSleepSegs.add(obj("id", s.id, "from", s.from, "to", s.to, "absStart", s.absStart, "absEnd", s.absEnd, "a", a, "b", b, "carried", false, "since", null));
                }
            }
            // Note: unlike JS clip() (which lost absStart/absEnd in the copied object), we keep both for checks below.
            nightSleepSegs.sort(Comparator.comparingDouble(o -> num(o, "a", 0)));
            List<Map<String, Object>> nightAwakeSegs = new ArrayList<>();
            for (Seg s : segs) {
                if ("night_awake".equals(s.id) && s.absEnd > nWin0 && s.absStart < nWin1) {
                    double a = Math.max(s.absStart, nWin0), b = Math.min(s.absEnd, nWin1);
                    if (b > a) nightAwakeSegs.add(obj("a", a, "b", b));
                }
            }
            long nightAwakeMin = (long) round(nightAwakeSegs.stream().mapToDouble(o -> num(o, "b", 0) - num(o, "a", 0)).sum());
            // JS clip() dropped absStart/absEnd, so coveredMidnight checks on those fields were always false in JS.
            boolean coveredMidnight = false;
            for (Map<String, Object> s : nightSleepSegs) {
                if (s.get("absStart") == null || s.get("absEnd") == null) { coveredMidnight = false; break; }
                if (num(s, "absStart", 0) <= B + 1 && num(s, "absEnd", 0) >= B - 1) { coveredMidnight = true; break; }
            }
            // Actually JS map(clip) returns {...s, a, b} preserving absStart/absEnd! (spread s copies all fields)
            if (!nightSleepSegs.isEmpty()) {
                coveredMidnight = false;
                for (Map<String, Object> s : nightSleepSegs) {
                    double absS = num(s, "absStart", 0), absE = num(s, "absEnd", 0);
                    if (absS <= B + 1 && absE >= B - 1) { coveredMidnight = true; break; }
                }
            }
            if (!coveredMidnight) issues.add("夜里 24:00 时没有在睡觉（睡得晚或没睡）");
            Double onset = null, wake = null, sleepH = null;
            if (!nightSleepSegs.isEmpty()) {
                double absStartD = d * 1440 + 19 * 60;
                Map<String, Object> onsetSeg = null;
                for (Map<String, Object> s : nightSleepSegs) {
                    double as = num(s, "absStart", 0);
                    if (as >= absStartD && as < B + 12 * 60) { onsetSeg = s; break; }
                }
                if (onsetSeg == null) for (Map<String, Object> s : nightSleepSegs) {
                    double as = num(s, "absStart", 0), ae = num(s, "absEnd", 0);
                    if (as <= B && ae >= B) { onsetSeg = s; break; }
                }
                if (onsetSeg == null) onsetSeg = nightSleepSegs.get(0);
                double on = Math.ceil(num(onsetSeg, "absStart", 0) - d * 1440);
                if (on < 360) on = 1440 + on;
                onset = on;
                double lastNightEnd = 0;
                for (Map<String, Object> s : nightSleepSegs) lastNightEnd = Math.max(lastNightEnd, num(s, "b", 0));
                for (Map<String, Object> s : nightAwakeSegs) lastNightEnd = Math.max(lastNightEnd, num(s, "b", 0));
                wake = round(lastNightEnd - B);
                sleepH = toNum(fixed1(round1(nightSleepSegs.stream().mapToDouble(o -> num(o, "b", 0) - num(o, "a", 0)).sum() / 60)), 0);
                if (onset < 1200) issues.add("入睡太早（" + hm(onset) + "）");
                else if (onset > 1560) issues.add("入睡太晚（" + hm(onset) + "，已经是凌晨）");
                if (wake < 300) issues.add("起得太早（" + hm(wake) + "）");
                else if (wake > 570) notes.add("起得偏晚（" + hm(wake) + "）");
                if (sleepH < 5) issues.add("夜里睡得太少（" + sleepH + "h）");
                if (!nightAwakeSegs.isEmpty()) notes.add("夜醒 " + nightAwakeSegs.size() + " 次共 " + Js.numStr(nightAwakeMin) + " 分钟（睡眠扰动）");
            }
            double sleepToday = 0;
            for (Seg s : todays) if ("sleeping".equals(s.id)) sleepToday += Math.min(s.absEnd, B) - Math.max(s.absStart, d * 1440);
            double awakeMinutes = 1440 - sleepToday;
            if (awakeMinutes > 19 * 60) issues.add("白天清醒时间太长（" + fixed1(awakeMinutes / 60) + "h）");
            for (Seg s : todays) {
                double a = Math.max(s.absStart, d * 1440) - d * 1440, b = Math.min(s.absEnd, B) - d * 1440;
                if (!"sleeping".equals(s.id) && !"night_awake".equals(s.id) && a < 330) issues.add("凌晨还在活动：" + s.id + "（" + hm(a) + "–" + hm(b) + "）");
            }
            for (Object co : asArr(di.get("classes"))) {
                Map<String, Object> c = asMap(co);
                double cf = num(c, "from", 0), ct = num(c, "to", 0);
                if (cf < 420 || ct > 1140) issues.add("上课时间不在白天：" + c.get("id") + " " + hm(cf) + "–" + hm(ct));
            }
            Map<String, String> mealNames = new LinkedHashMap<>();
            mealNames.put("breakfast", "早饭"); mealNames.put("lunch", "午饭"); mealNames.put("dinner", "晚饭");
            Map<String, Object> meals = asMap(di.get("meals"));
            List<String> eaten = mealNames.keySet().stream().filter(k -> meals.get(k) != null).collect(Collectors.toList());
            List<String> missing = mealNames.keySet().stream().filter(k -> meals.get(k) == null).collect(Collectors.toList());
            if (eaten.isEmpty()) issues.add("一整天没正经吃饭");
            else if (eaten.size() == 1) issues.add("一天只吃了 " + eaten.size() + " 顿（" + eaten.stream().map(mealNames::get).collect(Collectors.joining("、")) + "）");
            else if (eaten.size() == 2) notes.add("少吃了" + missing.stream().map(mealNames::get).collect(Collectors.joining("、")));
            List<Double> eats = asArr(di.get("eats")).stream().map(o -> toNum(o, 0)).sorted().collect(Collectors.toList());
            double maxGap = 0, maxGapFrom = 0, maxGapTo = 0;
            double wakeM = wake != null ? wake : 360, asleepM = onset != null && onset > 1200 ? onset : 1440;
            List<Double> anchors = new ArrayList<>();
            for (double m : eats) if (m >= wakeM - 30) anchors.add(m);
            if (asleepM >= wakeM - 30) anchors.add(asleepM);
            double prev = wakeM;
            for (double t : anchors) {
                if (t - prev > maxGap) { maxGap = t - prev; maxGapFrom = prev; maxGapTo = t; }
                prev = Math.max(prev, t);
            }
            if (maxGap > 7 * 60) issues.add("挨饿太久：" + hm(maxGapFrom) + "–" + hm(maxGapTo) + " 共 " + fixed1(maxGap / 60) + " 小时没吃东西");
            Set<String> ik = illnessDays.get(key);
            if (ik != null) {
                List<String> tags = new ArrayList<>();
                if (ik.contains("onset")) tags.add("感冒开始");
                if (ik.contains("fever_up")) tags.add("发烧");
                if (ik.contains("recovered")) tags.add("感冒好了");
                if (!tags.isEmpty()) notes.add(String.join(" → ", tags));
            }
            boolean hard = !issues.isEmpty();
            if (hard) hardFail++;
            Map<String, Object> mealsOut = new LinkedHashMap<>();
            for (Map.Entry<String, Object> me : meals.entrySet()) mealsOut.put(me.getKey(), hm(toNum(me.getValue(), 0)));
            String onsetOut = onset == null ? null : (onset == 1440 ? "24:00" : onset > 1440 ? "次日" + hm(onset) : hm(onset));
            String wakeOut = wake == null ? null : hm(wake);
            List<String> actOut = new ArrayList<>();
            for (Object ao : asArr(di.get("activities"))) {
                Map<String, Object> a = asMap(ao);
                actOut.add(hm(num(a, "from", 0)) + a.get("id") + ("anchor".equals(str(a, "by", "")) ? "" : "*"));
            }
            Map<String, Object> summary = obj("dateKey", key, "weather", weatherDays.get(key), "wake", wakeOut, "onset", onsetOut,
                    "sleepH", sleepH, "nightAwake", nightAwakeSegs.size(), "nightAwakeMin", nightAwakeMin,
                    "awakeH", toNum(fixed1(awakeMinutes / 60), 0), "meals", mealsOut, "selfcareEat", asArr(di.get("selfcareEat")).size(),
                    "maxEatGapH", toNum(fixed1(maxGap / 60), 0), "activities", String.join(" ", actOut), "issues", issues, "notes", notes);
            report.add(summary);
        }
        if (jsonOut) {
            System.out.println(Json.pretty(obj("file", file, "days", report.size(), "hardFail", hardFail, "report", report)));
            return hardFail > 0 ? 1 : 0;
        }
        System.out.println("生活规律检查：" + file);
        System.out.println("完整天数：" + report.size() + " 天，有硬伤的天数：" + hardFail + "\n");
        for (Map<String, Object> r : report) {
            List<Object> is = asArr(r.get("issues")), ns = asArr(r.get("notes"));
            String flag = !is.isEmpty() ? "❌" : (!ns.isEmpty() ? "⚠️ " : "✅");
            System.out.println(flag + " " + r.get("dateKey") + "（" + (r.get("weather") != null ? r.get("weather") : "?") + "）起 " + (r.get("wake") != null ? r.get("wake") : "?")
                    + " · 入睡 " + (r.get("onset") != null ? r.get("onset") : "?") + " · 夜睡 " + (r.get("sleepH") != null ? Js.numStr(toNum(r.get("sleepH"), 0)) : "?") + "h · 清醒 " + Js.numStr(toNum(r.get("awakeH"), 0)) + "h");
            List<String> ml = new ArrayList<>();
            for (Map.Entry<String, Object> me : asMap(r.get("meals")).entrySet()) ml.add(me.getKey() + " " + me.getValue());
            System.out.println("     三餐：" + (ml.isEmpty() ? "无" : String.join(" / ", ml)) + "｜自理吃 " + r.get("selfcareEat") + " 次｜最长挨饿 " + Js.numStr(toNum(r.get("maxEatGapH"), 0)) + "h");
            System.out.println("     活动：" + r.get("activities"));
            for (Object x : is) System.out.println("     ❌ " + x);
            for (Object x : ns) System.out.println("     ⚠️  " + x);
        }
        if (!report.isEmpty()) {
            java.util.function.Function<String, String> avg = k -> fixed1(report.stream().mapToDouble(r -> toNum(r.get(k), 0)).sum() / report.size());
            System.out.println("\n平均：夜睡 " + avg.apply("sleepH") + "h · 清醒 " + avg.apply("awakeH") + "h · 最长挨饿 " + avg.apply("maxEatGapH") + "h");
        }
        return hardFail > 0 ? 1 : 0;
    }

    public static void main(String[] args) {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));
        boolean json = Arrays.asList(args).contains("--json");
        String file = null;
        for (String a : args) if (!a.startsWith("--")) { file = a; break; }
        if (file == null) file = Paths.get("out", "events.jsonl").toString();
        int code = run(file, json);
        if (code != 0) System.exit(code);
    }
}