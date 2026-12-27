package org.myfx.controls.aione.SimulatorGameService.engine;

import java.time.LocalDate;
import java.util.*;
import java.util.regex.Pattern;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of recall.js — fact-card queries over the journal. */
public final class Recall {
    public static final String SCHEMA = "mind.recall.v1";
    public static final List<String> DAY_TOKENS = List.of("today", "yesterday", "day_before", "last_night", "date");
    public static final List<String> ASKS = List.of("status_at", "timeline", "did", "happened", "sleep", "latest");
    private static final Pattern CLOCK_RE = Pattern.compile("^([01]\\d|2[0-3]):[0-5]\\d$");
    private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    public static final Map<String, Map<String, Object>> ACTIVITY_GROUPS = new LinkedHashMap<>();
    static {
        grp("class", "上课", "class_am", "class_pm"); grp("study", "自习", "study"); grp("homework", "写作业", "homework");
        grp("sleep", "睡觉", "sleeping"); grp("nap", "午休", "nap"); grp("breakfast", "吃早饭", "breakfast");
        grp("lunch", "吃午饭", "lunch"); grp("dinner", "吃晚饭", "dinner");
        grp("meal", "吃正餐", "breakfast", "lunch", "dinner"); grp("eat", "吃东西", "breakfast", "lunch", "dinner", "cook");
        grp("cook", "做饭", "cook"); grp("commute", "出门", "commute_am", "commute_pm", "commute_night");
        grp("exercise", "锻炼", "exercise"); grp("walk", "散步", "walk"); grp("gaming", "打游戏", "gaming");
        grp("internet", "上网", "internet"); grp("net", "去网吧", "gaming", "internet"); grp("relax", "在家歇着", "relax");
        grp("hotspring", "泡温泉", "hotspring"); grp("laundry", "洗衣服", "laundry"); grp("grocery", "买东西", "grocery");
        grp("club", "参加社团活动", "club"); grp("call", "打电话", "call"); grp("hangout", "和朋友出去玩", "hangout");
        grp("rest_sick", "养病", "rest_sick"); grp("night_awake", "半夜醒着", "night_awake");
    }
    private static void grp(String id, String neg, String... ids) { ACTIVITY_GROUPS.put(id, obj("neg", neg, "ids", new ArrayList<>(Arrays.asList(ids)))); }

    private static final Map<String, String> EVENT_NEG = new LinkedHashMap<>();
    static {
        EVENT_NEG.put("nightmare", "做噩梦"); EVENT_NEG.put("dream", "做梦"); EVENT_NEG.put("insomnia", "失眠");
        EVENT_NEG.put("night_wake", "半夜发消息"); EVENT_NEG.put("held_back", "半夜纠结要不要发消息");
        EVENT_NEG.put("night_awake", "半夜醒着"); EVENT_NEG.put("cold", "感冒"); EVENT_NEG.put("cold_onset", "感冒");
        EVENT_NEG.put("cold_recovered", "感冒好起来"); EVENT_NEG.put("medicine", "吃药"); EVENT_NEG.put("fever", "发烧");
        EVENT_NEG.put("selfcare", "自己照顾自己"); EVENT_NEG.put("snack", "自己弄吃的"); EVENT_NEG.put("water", "喝水");
        EVENT_NEG.put("proactive", "主动发消息"); EVENT_NEG.put("user_message", "收到用户消息");
        EVENT_NEG.put("blocked", "收到消息却不能回"); EVENT_NEG.put("ignored", "发消息没等到回复"); EVENT_NEG.put("directive", "听用户指令去做事");
    }

    private static final Map<String, List<String>> ALLOWED_KEYS = new LinkedHashMap<>();
    static {
        ALLOWED_KEYS.put("status_at", List.of("ask", "day", "date", "clock"));
        ALLOWED_KEYS.put("timeline", List.of("ask", "day", "date", "from", "to"));
        ALLOWED_KEYS.put("did", List.of("ask", "day", "date", "activity"));
        ALLOWED_KEYS.put("happened", List.of("ask", "day", "date", "event"));
        ALLOWED_KEYS.put("sleep", List.of("ask", "day", "date"));
        ALLOWED_KEYS.put("latest", List.of("ask"));
    }

    private static boolean validDate(String s) {
        if (!DATE_RE.matcher(s).matches()) return false;
        try { LocalDate.parse(s); return true; } catch (Exception e) { return false; }
    }

    private static List<Map<String, Object>> evWhere(Map<String, Object> day, java.util.function.Predicate<Map<String, Object>> pred) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (day == null) return out;
        for (Object o : asArr(day.get("events"))) {
            Map<String, Object> e = asMap(o);
            if (pred.test(e)) out.add(new LinkedHashMap<>(e));
        }
        return out;
    }

    private static List<Map<String, Object>> segItems(Map<String, Object> day, List<String> ids) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (day == null) return out;
        List<Map<String, Object>> segs = Journal.resolveSegments(day, 1440.0);
        for (Map<String, Object> s : segs) {
            if (!ids.contains(str(s, "id", ""))) continue;
            out.add(obj("clock", s.get("from"), "min", s.get("fromMin"), "type", "activity", "kind", s.get("id"),
                    "text", str(s, "name", "") + "（" + s.get("from") + "–" + s.get("to") + "）"));
        }
        return out;
    }

    private static List<Map<String, Object>> matchEvent(Map<String, Object> day, String key) {
        if (key == null) return new ArrayList<>();
        switch (key) {
            case "nightmare": return evWhere(day, e -> "disturbance".equals(str(e, "type", "")) && "nightmare".equals(str(e, "kind", "")));
            case "dream": return evWhere(day, e -> "disturbance".equals(str(e, "type", "")) && "dream".equals(str(e, "kind", "")));
            case "insomnia": return evWhere(day, e -> "disturbance".equals(str(e, "type", "")) && "insomnia".equals(str(e, "kind", "")));
            case "night_wake": return evWhere(day, e -> "proactive".equals(str(e, "type", "")) && "night_wake".equals(str(e, "reason", "")));
            case "held_back": return evWhere(day, e -> "disturbance".equals(str(e, "type", "")) && "held_back".equals(str(e, "kind", "")));
            case "night_awake": return segItems(day, List.of("night_awake"));
            case "cold": return evWhere(day, e -> "illness".equals(str(e, "type", "")) && List.of("onset", "worse", "turning", "recovered").contains(str(e, "kind", "")));
            case "cold_onset": return evWhere(day, e -> "illness".equals(str(e, "type", "")) && "onset".equals(str(e, "kind", "")));
            case "cold_recovered": return evWhere(day, e -> "illness".equals(str(e, "type", "")) && "recovered".equals(str(e, "kind", "")));
            case "medicine": return evWhere(day, e -> "illness".equals(str(e, "type", "")) && "medicine".equals(str(e, "kind", "")));
            case "fever": return evWhere(day, e -> "illness".equals(str(e, "type", "")) && "fever_up".equals(str(e, "kind", "")));
            case "selfcare": return evWhere(day, e -> "selfcare".equals(str(e, "type", "")));
            case "snack": return evWhere(day, e -> "selfcare".equals(str(e, "type", "")) && "eat".equals(str(e, "kind", "")));
            case "water": return evWhere(day, e -> "selfcare".equals(str(e, "type", "")) && "water".equals(str(e, "kind", "")));
            case "proactive": return evWhere(day, e -> "proactive".equals(str(e, "type", "")));
            case "user_message": return evWhere(day, e -> "reaction".equals(str(e, "type", "")) && ("user_message".equals(str(e, "kind", "")) || "blocked".equals(str(e, "kind", ""))));
            case "blocked": return evWhere(day, e -> "reaction".equals(str(e, "type", "")) && "blocked".equals(str(e, "kind", "")));
            case "ignored": return evWhere(day, e -> "emotion".equals(str(e, "type", "")) && "ignored".equals(str(e, "kind", "")));
            case "directive": return evWhere(day, e -> "directive".equals(str(e, "type", "")) && "started".equals(str(e, "kind", "")));
            default: return new ArrayList<>();
        }
    }

    public static Map<String, Object> validateQuery(Object q0) {
        if (q0 == null || !(q0 instanceof Map<?, ?>) || q0 instanceof List) {
            return obj("ok", false, "error", "缺少 query 对象：POST /recall {\"query\": {\"ask\": \"...\", ...}}");
        }
        Map<String, Object> q = new LinkedHashMap<>();
        for (Map.Entry<String, Object> en : asMap(q0).entrySet()) {
            String k = en.getKey(); Object v = en.getValue();
            if (v instanceof Number) return obj("ok", false, "error", "query." + k + " 不能是数字：数值归引擎管，时间请写成 \"HH:MM\" / \"YYYY-MM-DD\" 字符串");
            if (!(v instanceof String)) return obj("ok", false, "error", "query." + k + " 必须是字符串");
            q.put(k, ((String) v).trim());
        }
        String ask = str(q, "ask", "");
        if (ask.isEmpty()) return obj("ok", false, "error", "缺少 ask，可选：" + String.join(" / ", ASKS));
        if (!ASKS.contains(ask)) return obj("ok", false, "error", "未知 ask「" + ask + "」，可选：" + String.join(" / ", ASKS));
        List<String> allowed = ALLOWED_KEYS.get(ask);
        for (String k : q.keySet()) if (!allowed.contains(k)) return obj("ok", false, "error", ask + " 不接受字段「" + k + "」，只接受：" + String.join(" / ", allowed));
        for (String ck : List.of("clock", "from", "to")) {
            if (q.get(ck) != null && !CLOCK_RE.matcher(str(q, ck, "")).matches()) {
                return obj("ok", false, "error", ck + " 必须是 \"HH:MM\"（24 小时制、两位补零，例如 \"06:00\"）");
            }
        }
        if (q.get("from") != null && !str(q, "from", "").isEmpty() && q.get("to") != null && !str(q, "to", "").isEmpty()
                && Journal.toMin(q.get("from")) > Journal.toMin(q.get("to"))) {
            return obj("ok", false, "error", "from 不能晚于 to");
        }
        if (!"latest".equals(ask)) {
            if (q.get("day") != null && !DAY_TOKENS.contains(str(q, "day", ""))) {
                return obj("ok", false, "error", "day 只能是 " + String.join(" / ", DAY_TOKENS) + "，可选具体日期用 day:\"date\" + date:\"YYYY-MM-DD\"");
            }
            if (q.get("date") != null) {
                if (!"date".equals(str(q, "day", ""))) return obj("ok", false, "error", "用了 date 字段时 day 必须写 \"date\"");
                if (!validDate(str(q, "date", ""))) return obj("ok", false, "error", "date 必须是有效的 \"YYYY-MM-DD\"");
            }
            if ("date".equals(str(q, "day", "")) && (q.get("date") == null || str(q, "date", "").isEmpty())) {
                return obj("ok", false, "error", "day:\"date\" 时必须在 date 里写 \"YYYY-MM-DD\"");
            }
            if (q.get("day") == null || str(q, "day", "").isEmpty()) return obj("ok", false, "error", ask + " 需要 day 字段（today / yesterday / day_before / last_night / date）");
        }
        if ("status_at".equals(ask) && (q.get("clock") == null || str(q, "clock", "").isEmpty())) return obj("ok", false, "error", "status_at 需要 clock（\"HH:MM\"）");
        if ("did".equals(ask)) {
            String act = str(q, "activity", "");
            if (act.isEmpty()) return obj("ok", false, "error", "did 需要 activity，可选：" + String.join(" / ", ACTIVITY_GROUPS.keySet()));
            if (!ACTIVITY_GROUPS.containsKey(act)) return obj("ok", false, "error", "未知 activity「" + act + "」，可选：" + String.join(" / ", ACTIVITY_GROUPS.keySet()));
        }
        if ("happened".equals(ask)) {
            String ev = str(q, "event", "");
            if (ev.isEmpty()) return obj("ok", false, "error", "happened 需要 event，可选：" + String.join(" / ", EVENT_NEG.keySet()));
            if (!EVENT_NEG.containsKey(ev)) return obj("ok", false, "error", "未知 event「" + ev + "」，可选：" + String.join(" / ", EVENT_NEG.keySet()));
        }
        if ("sleep".equals(ask) && "today".equals(str(q, "day", ""))) {
            return obj("ok", false, "error", "sleep 的 day 用 \"last_night\"（最近一晚）或 yesterday / day_before / date 指具体哪天早上醒来的那一晚");
        }
        return obj("ok", true, "q", q);
    }

    private static String cnDate(String dateKey) {
        String[] p = dateKey.split("-");
        int m = Integer.parseInt(p[1]), d = Integer.parseInt(p[2]);
        return m + " 月 " + d + " 日" + Journal.weekdayNameOf(dateKey);
    }

    private static String wherePhrase(Map<String, Object> seg) {
        String name = str(seg, "name", "");
        String place = str(seg, "place", "");
        if (name.startsWith("在")) return "我" + name;
        if (!place.isEmpty() && name.contains(place)) return "我在" + name;
        if (!place.isEmpty()) return "我在" + place + "，" + name;
        return "我在" + name;
    }

    private static String durText(double minObj) {
        long v = (long) Math.max(0, round(toNum(minObj, 0)));
        long h = v / 60, m = v % 60;
        if (h > 0 && m > 0) return h + " 小时 " + m + " 分";
        if (h > 0) return h + " 小时";
        return m + " 分钟";
    }

    private static Map<String, Object> factOfEvent(Map<String, Object> e) {
        Map<String, Object> f = obj("kind", "event", "type", e.get("type"), "event", e.get("kind") == null || !bool(e.get("kind")) ? null : e.get("kind"),
                "clock", e.get("clock"), "text", e.get("text"));
        if (e.get("scene") != null && bool(e.get("scene"))) f.put("scene", e.get("scene"));
        if (e.get("userText") != null && bool(e.get("userText"))) f.put("userText", e.get("userText"));
        if (e.get("reason") != null && bool(e.get("reason"))) f.put("reason", e.get("reason"));
        return f;
    }

    private static Map<String, Object> baseResult(String ask, Map<String, Object> resolved) {
        return obj("ok", true, "schema", SCHEMA, "ask", ask, "resolved", resolved, "found", false,
                "headline", "", "facts", new ArrayList<Object>(), "answer", null, "missing", null, "note", null);
    }

    private static Map<String, Object> notFound(String ask, Map<String, Object> resolved, String dateKey, String missing, String extraNote) {
        Map<String, Object> r = baseResult(ask, resolved);
        r.put("missing", missing);
        r.put("headline", "没有相关记录");
        String first = Journal.firstDay();
        if ("no_log".equals(missing)) r.put("note", "日志里没有 " + dateKey + " 的记录" + (first != null ? "（日志从 " + first + " 开始）" : "（目前还没有任何日志）") + "。不要编造，直接说记不清了。");
        else if ("future".equals(missing)) r.put("note", dateKey + " 是还没到的日子，没有记录。不要编造。");
        else if ("future_time".equals(missing)) r.put("note", "今天还没到那个时间，没有记录。不要编造。");
        else if ("no_record".equals(missing)) r.put("note", "日志里 " + dateKey + " 那个时刻没有活动记录。不要编造。");
        else if ("no_sleep_data".equals(missing)) r.put("note", extraNote != null ? extraNote : dateKey + " 没有睡眠记录。不要编造。");
        else r.put("note", extraNote != null ? extraNote : "没有找到相关记录。不要编造。");
        return r;
    }

    private static boolean isSleepId(Map<String, Object> s) { String id = str(s, "id", ""); return "sleeping".equals(id) || "night_awake".equals(id); }

    private static Map<String, Object> sleepBlockAt(String dateKey, Map<String, Object> day, double min, double nowMin) {
        List<Map<String, Object>> segs = Journal.resolveSegments(day, nowMin);
        int idx = -1;
        for (int i = 0; i < segs.size(); i++) {
            if (min >= num(segs.get(i), "fromMin", 0) && min < num(segs.get(i), "toMin", 0)) { idx = i; break; }
        }
        if (idx < 0) return null;
        if (!isSleepId(segs.get(idx))) return null;
        int a = idx, b = idx;
        while (a > 0 && isSleepId(segs.get(a - 1)) && num(segs.get(a - 1), "toMin", 0) >= num(segs.get(a), "fromMin", 0) - 1) a--;
        while (b < segs.size() - 1 && isSleepId(segs.get(b + 1)) && num(segs.get(b + 1), "fromMin", 0) <= num(segs.get(b), "toMin", 0) + 1) b++;
        Map<String, Object> first = segs.get(a), last = segs.get(b);
        double blockFrom = num(first, "fromMin", 0), blockTo = num(last, "toMin", 0);
        boolean open = bool(last, "open");
        List<Map<String, Object>> evs = new ArrayList<>();
        java.util.function.Predicate<Map<String, Object>> pick = e -> {
            if ("disturbance".equals(str(e, "type", "")) && List.of("nightmare", "insomnia", "held_back", "wake").contains(str(e, "kind", ""))) return true;
            return "proactive".equals(str(e, "type", "")) && "night_wake".equals(str(e, "reason", ""));
        };
        if (blockFrom == 0 && bool(first, "carried") && first.get("since") != null && bool(first.get("since"))
                && Journal.toMin(first.get("since")) != null && Journal.toMin(first.get("since")) > 12 * 60) {
            Map<String, Object> prev = Journal.loadDay(Journal.shiftDate(dateKey, -1));
            if (prev != null) for (Object o : asArr(prev.get("events"))) {
                Map<String, Object> e = asMap(o);
                if (num(e, "min", 0) >= Journal.toMin(first.get("since")) && pick.test(e)) evs.add(e);
            }
        }
        for (Object o : asArr(day.get("events"))) {
            Map<String, Object> e = asMap(o);
            if (num(e, "min", 0) >= blockFrom && num(e, "min", 0) <= blockTo && pick.test(e)) evs.add(e);
        }
        evs.sort(Comparator.comparingDouble(e -> num(e, "min", 0)));
        List<Map<String, Object>> nightmares = new ArrayList<>();
        List<Map<String, Object>> ordered = new ArrayList<>();
        for (Map<String, Object> e : evs) {
            if ("nightmare".equals(str(e, "kind", ""))) nightmares.add(e);
            else ordered.add(e);
        }
        nightmares.addAll(ordered);
        return obj("fromMin", blockFrom, "from", Journal.fmtClock(blockFrom), "toMin", blockTo, "to", Journal.fmtClock(blockTo),
                "carried", bool(first, "carried"), "since", first.get("since") == null || !bool(first.get("since")) ? null : first.get("since"),
                "open", open, "events", nightmares);
    }

    private static Map<String, Object> answerStatusAt(Map<String, Object> q, Map<String, Object> ctx, Map<String, Object> resolved) {
        String dateKey = str(resolved, "dateKey", "");
        String ask = str(q, "ask", "status_at");
        Map<String, Object> day = Journal.loadDay(dateKey);
        if (day == null) return notFound(ask, resolved, dateKey, "no_log", null);
        int min = Journal.toMin(q.get("clock"));
        double todayMin = num(ctx, "nowMin", 0);
        String todayKey = str(ctx, "todayKey", "");
        if (dateKey.equals(todayKey) && min > todayMin) return notFound(ask, resolved, dateKey, "future_time", null);
        double nowForDay = dateKey.equals(todayKey) ? todayMin : 1440;
        Map<String, Object> seg = Journal.at(dateKey, min, nowForDay);
        if (seg == null) return notFound(ask, resolved, dateKey, "no_record", null);
        Map<String, Object> ov = Journal.overlayAt(dateKey, min);
        Map<String, Object> r = baseResult(ask, resolved);
        r.put("found", true);
        List<Object> facts = asArr(r.get("facts"));
        Map<String, Object> actFact = obj("kind", "activity", "id", seg.get("id"), "name", seg.get("name"), "place", seg.get("place"),
                "from", seg.get("from"), "to", seg.get("to"), "open", bool(seg, "open"));
        if (bool(seg, "carried")) actFact.put("carried", true);
        if (seg.get("since") != null && bool(seg.get("since"))) actFact.put("since", seg.get("since"));
        facts.add(actFact);
        if (ov != null) facts.add(obj("kind", "overlay", "id", ov.get("id"), "name", ov.get("name"), "from", ov.get("from"), "to", ov.get("to")));
        String where = wherePhrase(seg);
        String a = cnDate(dateKey) + " " + str(resolved, "clock", "") + "，" + where;
        Map<String, Object> block = sleepBlockAt(dateKey, day, min, nowForDay);
        if (block != null) {
            String bedPart = bool(block, "carried") && block.get("since") != null && bool(block.get("since"))
                    ? "前一晚 " + block.get("since") + " 睡的" : "从 " + block.get("from") + " 开始睡";
            String wakePart = bool(block, "open") ? "现在还在睡" : block.get("to") + " 醒";
            a += "（" + bedPart + "，" + wakePart + "）";
        }
        if (ov != null) a += "，顺便" + ov.get("name");
        List<Map<String, Object>> related = new ArrayList<>();
        if (block != null) for (Object o : asArr(block.get("events"))) related.add(asMap(o));
        else {
            for (Object o : asArr(day.get("events"))) {
                Map<String, Object> e = asMap(o);
                if (Math.abs(num(e, "min", 0) - min) <= 20 && !"weather".equals(str(e, "type", ""))
                        && List.of("proactive", "reaction", "selfcare", "illness", "directive", "disturbance", "emotion").contains(str(e, "type", ""))) related.add(e);
            }
        }
        related = new ArrayList<>(related.subList(0, Math.min(3, related.size())));
        if (!related.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (Map<String, Object> e : related) { facts.add(factOfEvent(e)); parts.add(e.get("clock") + " " + e.get("text")); }
            a += "。" + (block != null ? "这期间：" : "前后还发生了：") + String.join("；", parts);
        }
        a += "。";
        r.put("answer", a);
        r.put("headline", str(resolved, "clock", "") + " " + where + (ov != null ? "（顺便" + ov.get("name") + "）" : ""));
        r.put("note", "found=true，只能照 facts 里的说法回答，不要补充 facts 里没有的细节。");
        return r;
    }

    private static Map<String, Object> answerTimeline(Map<String, Object> q, Map<String, Object> ctx, Map<String, Object> resolved) {
        String dateKey = str(resolved, "dateKey", "");
        String ask = str(q, "ask", "timeline");
        Map<String, Object> day = Journal.loadDay(dateKey);
        if (day == null) return notFound(ask, resolved, dateKey, "no_log", null);
        String todayKey = str(ctx, "todayKey", "");
        double todayMin = num(ctx, "nowMin", 0);
        double nowForDay = dateKey.equals(todayKey) ? todayMin : 1440;
        double fromMin = q.get("from") != null && !str(q, "from", "").isEmpty() ? Journal.toMin(q.get("from")) : 0;
        double toMin = q.get("to") != null && !str(q, "to", "").isEmpty() ? Journal.toMin(q.get("to")) : 1440;
        if (dateKey.equals(todayKey)) toMin = Math.min(toMin, Math.max(nowForDay, fromMin));
        if (dateKey.equals(todayKey) && fromMin > todayMin) return notFound(ask, resolved, dateKey, "future_time", null);
        List<Map<String, Object>> segs = Journal.resolveSegments(day, nowForDay);
        List<Object> overlays = asArr(day.get("overlays"));
        List<Map<String, Object>> inRange = new ArrayList<>();
        for (Map<String, Object> s : segs) {
            if (num(s, "toMin", 0) > fromMin && num(s, "fromMin", 0) < toMin && num(s, "toMin", 0) > num(s, "fromMin", 0)) inRange.add(s);
        }
        if (inRange.isEmpty()) {
            Map<String, Object> r = baseResult(ask, resolved);
            r.put("found", true); r.put("yes", false); r.put("headline", "这段时间没有活动记录");
            String fr = q.get("from") != null && !str(q, "from", "").isEmpty() ? str(q, "from", "") : null;
            String to = q.get("to") != null && !str(q, "to", "").isEmpty() ? str(q, "to", "") : null;
            r.put("answer", cnDate(dateKey) + ((fr != null || to != null) ? " " + (fr != null ? fr : "00:00") + "–" + (to != null ? to : "24:00") : "") + "没有活动记录。");
            r.put("note", "found=true 但没有活动，照实说这段时间没有记录。");
            return r;
        }
        Map<String, Object> r = baseResult(ask, resolved);
        r.put("found", true); r.put("yes", true);
        List<Object> facts = asArr(r.get("facts"));
        for (Map<String, Object> s : inRange) {
            List<String> ovs = new ArrayList<>();
            for (Object oo : overlays) {
                Map<String, Object> o = asMap(oo);
                if (num(o, "fromMin", 0) < num(s, "toMin", 0) && num(o, "toMin", 0) > num(s, "fromMin", 0)) ovs.add(str(o, "name", ""));
            }
            Map<String, Object> f = obj("kind", "activity", "id", s.get("id"), "name", s.get("name"), "place", s.get("place"),
                    "from", s.get("from"), "to", s.get("to"));
            if (bool(s, "open")) f.put("open", true);
            if (!ovs.isEmpty()) f.put("overlays", ovs);
            facts.add(f);
        }
        List<Map<String, Object>> picked = new ArrayList<>();
        for (Map<String, Object> s : inRange) if (num(s, "toMin", 0) - num(s, "fromMin", 0) >= 5) picked.add(s);
        if (picked.isEmpty()) picked = new ArrayList<>(inRange);
        boolean truncated = false;
        if (picked.size() > 16) {
            picked.sort((a, b) -> Double.compare(num(b, "toMin", 0) - num(b, "fromMin", 0), num(a, "toMin", 0) - num(a, "fromMin", 0)));
            picked = new ArrayList<>(picked.subList(0, 16));
            picked.sort(Comparator.comparingDouble(s -> num(s, "fromMin", 0)));
            truncated = true;
        }
        String fr = q.get("from") != null && !str(q, "from", "").isEmpty() ? str(q, "from", "") : null;
        String to = q.get("to") != null && !str(q, "to", "").isEmpty() ? str(q, "to", "") : null;
        String rangeTxt = (fr != null || to != null) ? " " + (fr != null ? fr : "00:00") + "–" + (to != null ? to : (dateKey.equals(todayKey) ? str(ctx, "nowClock", "24:00") : "24:00")) : "";
        List<String> pieces = new ArrayList<>();
        for (Map<String, Object> s : picked) {
            String name = str(s, "name", ""), place = str(s, "place", "");
            String nm = !name.isEmpty() && !place.isEmpty() && !name.contains(place) ? name + "（" + place + "）" : name;
            pieces.add(s.get("from") + "–" + s.get("to") + " " + nm);
        }
        r.put("answer", cnDate(dateKey) + rangeTxt + "：" + String.join("，", pieces) + (truncated ? " 等" : "") + "。");
        r.put("headline", cnDate(dateKey) + "共 " + inRange.size() + " 段活动");
        r.put("note", "found=true，只能照 facts 里的时间段和活动回答，不要补充 facts 里没有的细节。");
        return r;
    }

    private static Map<String, Object> answerDid(Map<String, Object> q, Map<String, Object> ctx, Map<String, Object> resolved) {
        String dateKey = str(resolved, "dateKey", "");
        String ask = str(q, "ask", "did");
        Map<String, Object> day = Journal.loadDay(dateKey);
        if (day == null) return notFound(ask, resolved, dateKey, "no_log", null);
        Map<String, Object> group = ACTIVITY_GROUPS.get(str(q, "activity", ""));
        List<Object> ids = asArr(group.get("ids"));
        List<Map<String, Object>> segs = Journal.resolveSegments(day, 1440.0);
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Map<String, Object> s : segs) if (ids.contains(s.get("id")) && num(s, "toMin", 0) > num(s, "fromMin", 0)) matches.add(s);
        Map<String, Object> r = baseResult(ask, resolved);
        r.put("found", true); r.put("yes", !matches.isEmpty());
        List<Object> facts = asArr(r.get("facts"));
        for (Map<String, Object> m : matches) facts.add(obj("kind", "activity", "id", m.get("id"), "name", m.get("name"), "place", m.get("place"), "from", m.get("from"), "to", m.get("to")));
        String neg = str(group, "neg", "");
        if (!matches.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (Map<String, Object> m : matches) {
                String name = str(m, "name", ""), place = str(m, "place", "");
                parts.add(m.get("from") + "–" + m.get("to") + " " + name + (!place.isEmpty() && !name.contains(place) ? "（" + place + "）" : ""));
            }
            r.put("headline", "有：" + neg);
            r.put("answer", cnDate(dateKey) + "：" + neg + "了——" + String.join("、", parts) + "。");
        } else {
            r.put("headline", "没有" + neg);
            r.put("answer", "没有，" + cnDate(dateKey) + "那天没" + neg + "。");
        }
        r.put("note", "found=true：yes 就是准确答案，照 answer 说，不要改。");
        return r;
    }

    private static Map<String, Object> answerHappened(Map<String, Object> q, Map<String, Object> ctx, Map<String, Object> resolved) {
        String dateKey = str(resolved, "dateKey", "");
        String ask = str(q, "ask", "happened");
        Map<String, Object> day = Journal.loadDay(dateKey);
        if (day == null) return notFound(ask, resolved, dateKey, "no_log", null);
        String eventKey = str(q, "event", "");
        List<Map<String, Object>> items = matchEvent(day, eventKey);
        Map<String, Object> r = baseResult(ask, resolved);
        r.put("found", true); r.put("yes", !items.isEmpty());
        List<Object> facts = asArr(r.get("facts"));
        for (int i = 0; i < Math.min(8, items.size()); i++) facts.add(factOfEvent(items.get(i)));
        String neg = EVENT_NEG.getOrDefault(eventKey, "");
        if (!items.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (int i = 0; i < Math.min(4, items.size()); i++) parts.add(items.get(i).get("clock") + " " + items.get(i).get("text"));
            r.put("headline", "有：" + neg);
            r.put("answer", "有。" + cnDate(dateKey) + "：" + String.join("；", parts) + (items.size() > 4 ? "（共 " + items.size() + " 次）" : "") + "。");
        } else {
            r.put("headline", "没有" + neg);
            r.put("answer", "没有，" + cnDate(dateKey) + "那天没" + neg + "。");
        }
        r.put("note", "found=true：yes 就是准确答案，照 answer 说，不要改。");
        return r;
    }

    private static Map<String, Object> answerSleep(Map<String, Object> q, Map<String, Object> ctx, Map<String, Object> resolved) {
        String dateKey = str(resolved, "dateKey", "");
        String ask = str(q, "ask", "sleep");
        Map<String, Object> day = Journal.loadDay(dateKey);
        if (day == null) return notFound(ask, resolved, dateKey, "no_log", null);
        String todayKey = str(ctx, "todayKey", "");
        double todayMin = num(ctx, "nowMin", 0);
        Map<String, Object> si = Journal.sleepInfo(dateKey, obj("todayNowMin", dateKey.equals(todayKey) ? todayMin : 1440));
        if (si == null) {
            Map<String, Object> live = asMap(ctx.get("live"));
            Map<String, Object> world = mget(live, "world");
            Map<String, Object> act = world == null ? null : mget(world, "activity");
            if (dateKey.equals(todayKey) && act != null && ("sleeping".equals(str(act, "id", "")) || "night_awake".equals(str(act, "id", "")))) {
                Map<String, Object> r = baseResult(ask, resolved);
                r.put("found", true); r.put("yes", true);
                Object since = act.get("since") != null && bool(act.get("since")) ? act.get("since") : null;
                asArr(r.get("facts")).add(obj("kind", "sleep", "ongoing", true, "bedClock", since, "wakeClock", null));
                r.put("answer", "现在正在睡（" + (since != null ? since + " 左右开始的" : "已经睡下了") + "），还没醒，没有完整的睡眠记录。");
                r.put("headline", "还在睡，没醒");
                r.put("note", "found=true，照 answer 说，不要编睡眠数据。");
                return r;
            }
            return notFound(ask, resolved, dateKey, "no_sleep_data", null);
        }
        Map<String, Object> r = baseResult(ask, resolved);
        r.put("found", true);
        Map<String, Object> night = si.get("night") == null ? new LinkedHashMap<>() : asMap(si.get("night"));
        double asleepMin = num(si, "asleepMin", 0);
        String quality = night.get("quality") != null ? Journal.qualityText(night.get("quality"))
                : asleepMin >= 420 ? "睡得不错" : asleepMin >= 360 ? "睡得还行" : asleepMin >= 300 ? "睡得一般" : "睡得不太好";
        Map<String, Object> sleepFact = obj("kind", "sleep", "bedtime", si.get("bedClock"), "wakeTime", si.get("wakeClock"),
                "asleepText", durText(asleepMin), "asleepMin", round(asleepMin), "awakeMin", round(num(si, "awakeMin", 0)),
                "awakenings", night.get("awakenings") == null ? null : night.get("awakenings"),
                "nightmares", night.get("nightmares") == null ? null : night.get("nightmares"),
                "dreams", night.get("dreams") == null ? null : night.get("dreams"),
                "qualityText", quality, "partial", bool(si, "partial"), "ongoing", bool(si, "ongoing"));
        List<Object> facts = asArr(r.get("facts"));
        facts.add(sleepFact);
        List<Object> events = asArr(si.get("events"));
        for (int i = 0; i < Math.min(6, events.size()); i++) facts.add(factOfEvent(asMap(events.get(i))));
        String a = cnDate(dateKey) + "那晚：";
        if (bool(si, "partial")) a += "（日志从当天 00:00 才开始，入睡时刻不清楚）";
        a += (si.get("bedClock") != null ? si.get("bedClock") : "?") + " 睡的，" + (si.get("wakeClock") != null ? si.get("wakeClock") + " 醒" : "还没醒") + "，";
        a += (bool(si, "ongoing") ? "目前睡着约 " : "睡着约 ") + durText(asleepMin);
        if (num(night, "awakenings", 0) != 0) a += "，夜里醒 " + Js.numStr(num(night, "awakenings", 0)) + " 次" + (num(si, "awakeMin", 0) != 0 ? "共 " + round(num(si, "awakeMin", 0)) + " 分钟" : "");
        if (bool(si, "partial") && num(night, "insomniaMin", 0) != 0) a += "，失眠约 " + round(num(night, "insomniaMin", 0)) + " 分钟";
        List<String> mentioned = new ArrayList<>();
        for (Object oo : events) {
            if (mentioned.size() >= 3) break;
            Map<String, Object> e = asMap(oo);
            if ("nightmare".equals(str(e, "kind", ""))) mentioned.add(e.get("clock") + " 做过一次噩梦惊醒" + (e.get("scene") != null && bool(e.get("scene")) ? "（「" + e.get("scene") + "」）" : ""));
            else if ("insomnia".equals(str(e, "kind", ""))) mentioned.add(e.get("clock") + " 翻来覆去睡不着");
            else if ("proactive".equals(str(e, "type", "")) && "night_wake".equals(str(e, "reason", ""))) mentioned.add(e.get("clock") + " 半夜没忍住发了条消息");
            else if ("held_back".equals(str(e, "kind", ""))) mentioned.add(e.get("clock") + " 醒着纠结要不要发消息，最后忍住了");
        }
        if (!mentioned.isEmpty()) a += "；" + String.join("；", mentioned);
        a += "。整体" + quality + "。";
        r.put("answer", a);
        r.put("headline", "睡了约 " + durText(asleepMin) + "，" + quality);
        r.put("note", "found=true，只能照 facts 里的睡眠数据回答，不要补充 facts 里没有的细节。");
        return r;
    }

    private static Map<String, Object> answerLatest(Map<String, Object> q, Map<String, Object> ctx) {
        String todayKey = str(ctx, "todayKey", "");
        Map<String, Object> resolved = obj("dateKey", todayKey, "weekdayName", Journal.weekdayNameOf(todayKey), "clock", ctx.get("nowClock"));
        Map<String, Object> r = baseResult(str(q, "ask", "latest"), resolved);
        r.put("found", true); r.put("yes", true);
        Map<String, Object> live = asMap(ctx.get("live"));
        Map<String, Object> w = mget(live, "world");
        Map<String, Object> seg = null;
        Map<String, Object> act = w == null ? null : mget(w, "activity");
        if (act != null) {
            Map<String, Object> place = mget(w, "place");
            seg = obj("id", act.get("id"), "name", act.get("name"), "place", place != null ? str(place, "name", "") : "",
                    "from", act.get("since") != null && bool(act.get("since")) ? act.get("since") : "",
                    "to", act.get("until") != null && bool(act.get("until")) ? act.get("until") : "");
        } else {
            Map<String, Object> day = Journal.loadDay(todayKey);
            if (day != null) {
                Map<String, Object> s = Journal.at(todayKey, num(ctx, "nowMin", 0), num(ctx, "nowMin", 0));
                if (s != null) seg = obj("id", s.get("id"), "name", s.get("name"), "place", s.get("place"), "from", s.get("from"), "to", s.get("to"));
            }
        }
        List<Object> facts = asArr(r.get("facts"));
        if (seg != null) facts.add(obj("kind", "activity", "id", seg.get("id"), "name", seg.get("name"), "place", seg.get("place"), "from", seg.get("from"), "to", seg.get("to")));
        Map<String, Object> ov = w != null && w.get("overlay") != null && bool(asMap(w.get("overlay")), "active") ? asMap(w.get("overlay")) : null;
        if (ov != null) facts.add(obj("kind", "overlay", "id", ov.get("id"), "name", ov.get("name"), "from", ov.get("from"), "to", ov.get("until")));
        String a = "现在 " + str(ctx, "nowClock", "") + "，";
        if (seg != null) a += wherePhrase(seg); else a += "没在做什么特别的事";
        if (ov != null) a += "，顺便" + ov.get("name");
        a += "。";
        Map<String, Object> day = Journal.loadDay(todayKey);
        List<Map<String, Object>> recent = new ArrayList<>();
        if (day != null) {
            double nowMin = num(ctx, "nowMin", 0);
            for (Object oo : asArr(day.get("events"))) {
                Map<String, Object> e = asMap(oo);
                if (num(e, "min", 0) >= nowMin - 90 && num(e, "min", 0) <= nowMin
                        && List.of("proactive", "reaction", "selfcare", "illness", "directive").contains(str(e, "type", ""))) recent.add(e);
            }
            recent = new ArrayList<>(recent.subList(Math.max(0, recent.size() - 3), recent.size()));
        }
        for (Map<String, Object> e : recent) facts.add(factOfEvent(e));
        if (!recent.isEmpty()) {
            List<String> parts = new ArrayList<>();
            for (Map<String, Object> e : recent) parts.add(e.get("clock") + " " + e.get("text"));
            a += "刚才：" + String.join("；", parts) + "。";
        }
        r.put("answer", a);
        r.put("headline", seg != null ? "现在在" + str(seg, "place", "") + str(seg, "name", "") : "现在没事");
        r.put("note", "found=true，只能照 facts 里的现状回答，不要补充 facts 里没有的细节。");
        return r;
    }

    private static String resolveDateKey(Map<String, Object> q, Map<String, Object> ctx) {
        String day = str(q, "day", "");
        String todayKey = str(ctx, "todayKey", "");
        if ("today".equals(day)) return todayKey;
        if ("yesterday".equals(day)) return Journal.shiftDate(todayKey, -1);
        if ("day_before".equals(day)) return Journal.shiftDate(todayKey, -2);
        if ("date".equals(day)) return str(q, "date", "");
        if ("last_night".equals(day)) {
            Map<String, Object> today = Journal.loadDay(todayKey);
            Map<String, Object> meta = today == null ? null : mget(today, "meta");
            if (meta != null && meta.get("wake") != null && bool(meta.get("wake")) && meta.get("wakeMin") != null
                    && num(meta, "wakeMin", 0) <= num(ctx, "nowMin", 0)) return todayKey;
            return Journal.shiftDate(todayKey, -1);
        }
        return null;
    }

    public static Map<String, Object> handle(Map<String, Object> body, Map<String, Object> ctx) {
        Object q0 = body != null && body.containsKey("query") ? body.get("query") : null;
        Map<String, Object> v = validateQuery(q0);
        if (!bool(v, "ok")) return obj("ok", false, "schema", SCHEMA, "error", v.get("error"));
        Map<String, Object> q = asMap(v.get("q"));
        String ask = str(q, "ask", "");
        if ("latest".equals(ask)) return answerLatest(q, ctx);
        String dateKey = resolveDateKey(q, ctx);
        Map<String, Object> resolved = obj("dateKey", dateKey, "weekdayName", Journal.weekdayNameOf(dateKey));
        if (q.get("clock") != null && !str(q, "clock", "").isEmpty()) resolved.put("clock", q.get("clock"));
        String todayKey = str(ctx, "todayKey", "");
        if (dateKey == null || dateKey.compareTo(todayKey) > 0) return notFound(ask, resolved, dateKey == null ? "?" : dateKey, "future", null);
        if ("status_at".equals(ask)) return answerStatusAt(q, ctx, resolved);
        if ("timeline".equals(ask)) return answerTimeline(q, ctx, resolved);
        if ("did".equals(ask)) return answerDid(q, ctx, resolved);
        if ("happened".equals(ask)) return answerHappened(q, ctx, resolved);
        if ("sleep".equals(ask)) return answerSleep(q, ctx, resolved);
        return obj("ok", false, "schema", SCHEMA, "error", "未知 ask");
    }

    public static Map<String, Object> schema() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", obj("ask", "必填", "day", "见 dayTokens", "date", "YYYY-MM-DD（仅 day=\"date\" 时）",
                "clock", "HH:MM（status_at 必填）", "from", "HH:MM（timeline 可选）", "to", "HH:MM（timeline 可选）",
                "activity", "did 必填，见 activities", "event", "happened 必填，见 events"));
        List<Object> rules = List.of(
                "query 里不能出现数字（数量/强度/分钟数都不行），时间写成 \"HH:MM\" 字符串，日期写成 \"YYYY-MM-DD\" 字符串",
                "只能填上面列出的字段；未知 ask / 未知枚举 / 多余字段 / 非法时间 → 400",
                "拿到的 found=true 时只能照 facts 说；found=false 时直接说记不清，不要编");
        Map<String, Object> asks = obj("status_at", "某天某个时刻在做什么、在哪、顺便做什么（day + clock）",
                "timeline", "某天或某段时长的活动安排（day，可选 from/to）",
                "did", "某天有没有做过某类活动（day + activity）",
                "happened", "某天有没有发生过某类事件（day + event）",
                "sleep", "某晚睡得怎么样：几点睡、几点醒、睡多久、噩梦/失眠（day=last_night 或具体某天早上醒来的那一晚）",
                "latest", "现在 / 刚才在干嘛（不需要其它字段）");
        Map<String, Object> dayTokens = obj("today", "今天", "yesterday", "昨天", "day_before", "前天",
                "last_night", "最近一晚（今天早上已经醒了算今天，否则算昨天）", "date", "具体日期，配合 date:\"YYYY-MM-DD\"");
        Map<String, Object> activities = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> e : ACTIVITY_GROUPS.entrySet()) activities.put(e.getKey(), e.getValue().get("neg"));
        Map<String, Object> events = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : EVENT_NEG.entrySet()) events.put(e.getKey(), e.getValue());
        List<Object> examples = List.of(
                obj("query", obj("ask", "status_at", "day", "today", "clock", "06:00")),
                obj("query", obj("ask", "status_at", "day", "yesterday", "clock", "15:00")),
                obj("query", obj("ask", "timeline", "day", "today")),
                obj("query", obj("ask", "timeline", "day", "yesterday", "from", "14:00", "to", "18:00")),
                obj("query", obj("ask", "did", "day", "today", "activity", "study")),
                obj("query", obj("ask", "happened", "day", "last_night", "event", "nightmare")),
                obj("query", obj("ask", "sleep", "day", "last_night")),
                obj("query", obj("ask", "latest")),
                obj("query", obj("ask", "did", "day", "date", "date", "2026-12-10", "activity", "net")));
        Map<String, Object> result = obj("schema", SCHEMA, "ask", "原样返回", "resolved", obj("dateKey", "YYYY-MM-DD", "weekdayName", "周一", "clock", "HH:MM（有则带）"),
                "found", "true=日志里有记录；false=没记录（看 missing / note）", "yes", "did / happened 专用：到底有没有",
                "headline", "一句话结论", "facts", "结构化事实数组（kind: activity/overlay/event/sleep）",
                "answer", "引擎拼好的中文事实句（可直接用，也可照着它润色）",
                "missing", "no_log / future / future_time / no_record / no_sleep_data / null",
                "note", "给对话模型的提示（找不到时别编）");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("schema", SCHEMA); out.put("endpoint", "POST /recall"); out.put("body", body); out.put("hardRules", rules);
        out.put("asks", asks); out.put("dayTokens", dayTokens); out.put("clock", "\"HH:MM\" 24 小时制两位补零，如 \"06:00\"、\"23:30\"");
        out.put("activities", activities); out.put("events", events); out.put("examples", examples); out.put("result", result);
        return out;
    }
}