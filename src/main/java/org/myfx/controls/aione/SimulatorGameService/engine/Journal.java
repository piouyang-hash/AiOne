package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Json;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of journal.js — daily narrative memory (out/journal/YYYY-MM-DD.json). */
public final class Journal {
    public static final String SCHEMA = "mind.journal.v1";
    private static final String[] DAY_NAMES = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
    private static Path DIR = null;
    private static final Map<String, Map<String, Object>> cache = new LinkedHashMap<>();
    private static final Pattern CLOCK = Pattern.compile("^(\\d{1,2}):(\\d{2})$");

    public static String normClock(Object sObj) {
        String s = sObj == null ? "" : String.valueOf(sObj).trim();
        Matcher m = CLOCK.matcher(s);
        if (!m.matches()) return null;
        int h = Integer.parseInt(m.group(1));
        int mi = Integer.parseInt(m.group(2));
        if (h < 0 || h > 24 || mi < 0 || mi > 59) return null;
        return pad2(h) + ":" + pad2(mi);
    }

    public static Integer toMin(Object clock) {
        String c = normClock(clock);
        if (c == null) return null;
        String[] p = c.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }

    public static String fmtClock(Object minObj) {
        double raw = toNum(minObj, 0);
        int v = (int) Math.max(0, Math.min(1440, round(raw)));
        if (v >= 1440) return "24:00";
        return pad2(v / 60) + ":" + pad2(v % 60);
    }

    public static String weekdayNameOf(String dateKey) {
        try {
            String[] p = dateKey.split("-");
            LocalDate d = LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            return DAY_NAMES[(d.getDayOfWeek().getValue() % 7)];
        } catch (Exception e) { return ""; }
    }

    private static String dateKeyOf(Map<String, Object> evt) {
        if (evt == null) return null;
        String dk = str(evt, "dateKey", "");
        if (!dk.isEmpty()) return dk;
        if ("weather".equals(str(evt, "type", ""))) {
            Map<String, Object> d = mget(evt, "date");
            if (d != null && d.get("dateKey") != null) return str(d, "dateKey", null);
        }
        Map<String, Object> st = mget(evt, "state");
        if (st != null) {
            Map<String, Object> d = mget(st, "date");
            if (d != null && d.get("dateKey") != null) return str(d, "dateKey", null);
        }
        Map<String, Object> d = mget(evt, "date");
        if (d != null && d.get("dateKey") != null) return str(d, "dateKey", null);
        return null;
    }

    public static void init(Map<String, Object> opts) {
        String dir = opts != null ? str(opts, "dir", "") : "";
        DIR = Paths.get(dir.isEmpty() ? "out/journal" : dir);
        try { Files.createDirectories(DIR); } catch (Exception ignored) {}
        cache.clear();
    }

    public static String dirPath() { return DIR == null ? null : DIR.toString(); }
    private static Path dayFile(String dateKey) { return DIR.resolve(dateKey + ".json"); }

    public static void clearAll() {
        if (DIR == null) return;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(DIR)) {
            for (Path p : ds) if (p.getFileName().toString().matches("^\\d{4}-\\d{2}-\\d{2}\\.json$")) {
                try { Files.deleteIfExists(p); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        cache.clear();
    }

    private static Map<String, Object> newDay(String dateKey, Map<String, Object> evt, Integer min) {
        Map<String, Object> st = evt == null ? new LinkedHashMap<>() : asMap(evt.get("state"));
        Map<String, Object> stDate = mget(st, "date");
        Map<String, Object> evtDate = mget(evt, "date");
        Map<String, Object> stSeason = stDate == null ? null : mget(stDate, "season");
        Map<String, Object> evtSeason = mget(evt, "season");
        Map<String, Object> stWeather = mget(st, "weather");
        Map<String, Object> evtWeather = mget(evt, "weather");
        Map<String, Object> stWorld = mget(st, "world");
        Map<String, Object> day = obj("schema", SCHEMA, "dateKey", dateKey,
                "weekdayName", firstNonEmpty(stDate == null ? null : stDate.get("weekdayName"), evtDate == null ? null : evtDate.get("weekdayName"), weekdayNameOf(dateKey)),
                "season", firstNonEmpty(stSeason == null ? null : stSeason.get("name"), evtSeason == null ? null : evtSeason.get("name"), ""),
                "weather", firstNonEmpty(stWeather == null ? null : stWeather.get("name"), evtWeather == null ? null : evtWeather.get("name"), ""),
                "dayType", stWorld != null ? str(stWorld, "dayType", "") : "",
                "timeline", new ArrayList<Object>(), "overlays", new ArrayList<Object>(), "events", new ArrayList<Object>(),
                "meta", obj("wake", null, "wakeMin", null, "night", null));
        Map<String, Object> act = stWorld == null ? null : mget(stWorld, "activity");
        if (act != null && act.get("id") != null) {
            String since = normClock(act.get("since"));
            if (since != null && (!"00:00".equals(since) || (min != null && min > 0))) {
                boolean overnight = since.compareTo("18:00") >= 0 || (min != null && min <= 300);
                int fromMin = overnight ? 0 : Math.min(min != null ? min : 0, toMin(since) == null ? 0 : toMin(since));
                String until = normClock(act.get("until"));
                Integer untilMin = until != null && !"00:00".equals(until) ? toMin(until) : null;
                Map<String, Object> place = mget(stWorld, "place");
                Map<String, Object> seg = obj("id", act.get("id"), "name", act.get("name"),
                        "placeId", place != null ? place.get("id") : null, "place", place != null ? place.get("name") : "",
                        "fromMin", fromMin, "toMin", null, "from", fmtClock(fromMin), "to", null,
                        "planTo", untilMin != null ? until : null, "planToMin", untilMin,
                        "by", act.get("by") != null && bool(act.get("by")) ? act.get("by") : "carry",
                        "why", null, "canReply", notFalse(act.get("canReply")),
                        "carried", true, "since", !"00:00".equals(since) ? since : null);
                asArr(day.get("timeline")).add(seg);
            }
        }
        return day;
    }

    private static Object firstNonEmpty(Object a, Object b, Object c) {
        if (a != null && !String.valueOf(a).isEmpty()) return a;
        if (b != null && !String.valueOf(b).isEmpty()) return b;
        return c;
    }

    public static void saveDay(Map<String, Object> day) {
        if (DIR == null || day == null) return;
        try { Files.writeString(dayFile(str(day, "dateKey", "")), Json.stringify(day)); } catch (Exception ignored) {}
    }

    public static Map<String, Object> loadDay(String dateKey) {
        if (dateKey == null || !dateKey.matches("^\\d{4}-\\d{2}-\\d{2}$")) return null;
        if (cache.containsKey(dateKey)) return cache.get(dateKey);
        if (DIR == null) return null;
        try {
            String raw = Files.readString(dayFile(dateKey));
            Map<String, Object> d = Json.parseMap(raw);
            if (d == null || !SCHEMA.equals(d.get("schema"))) return null;
            cache.put(dateKey, d);
            return d;
        } catch (Exception e) { return null; }
    }

    private static Map<String, Object> ensureDay(String dateKey, Map<String, Object> evt, Integer min) {
        Map<String, Object> got = loadDay(dateKey);
        if (got != null) return got;
        for (String k : new ArrayList<>(cache.keySet())) {
            if (k.compareTo(dateKey) < 0) {
                Map<String, Object> prev = cache.get(k);
                List<Object> tl = asArr(prev.get("timeline"));
                Map<String, Object> last = tl.isEmpty() ? null : asMap(tl.get(tl.size() - 1));
                if (last != null && last.get("toMin") == null) {
                    last.put("toMin", 1440); last.put("to", "24:00");
                    List<Object> ovs = asArr(prev.get("overlays"));
                    if (!ovs.isEmpty()) {
                        Map<String, Object> lastOv = asMap(ovs.get(ovs.size() - 1));
                        if (num(lastOv, "toMin", 0) > 1440) lastOv.put("toMin", 1440);
                    }
                    saveDay(prev);
                }
            }
        }
        Map<String, Object> day = newDay(dateKey, evt, min);
        cache.put(dateKey, day);
        return day;
    }

    public static List<String> listDays() {
        if (DIR == null) return new ArrayList<>();
        try (Stream<Path> s = Files.list(DIR)) {
            return s.map(p -> p.getFileName().toString())
                    .filter(f -> f.matches("^\\d{4}-\\d{2}-\\d{2}\\.json$"))
                    .map(f -> f.substring(0, 10)).sorted().collect(Collectors.toList());
        } catch (Exception e) { return new ArrayList<>(); }
    }
    public static String firstDay() { List<String> l = listDays(); return l.isEmpty() ? null : l.get(0); }
    public static String lastDay() { List<String> l = listDays(); return l.isEmpty() ? null : l.get(l.size() - 1); }

    private static final Map<String, Object> REASON_TEXT = obj("longing", "想对方了", "bored", "有点无聊",
            "unanswered_followup", "没等到回复，又追问了一次", "share_state", "想分享此刻的状态",
            "deferred_reply", "补回之前没来得及回的话", "night_wake", "半夜醒着没忍住");
    private static final Map<String, Object> MED_TEXT = obj("cold", "感冒药", "antipyretic", "退烧药");
    private static final Map<String, Object> SYMPTOM_TEXT = obj("sneeze", "打了个喷嚏", "cough", "咳了几声", "nose", "鼻子堵得厉害，擤了擤鼻涕");

    private static String actNameOf(Map<String, Object> evt) {
        Map<String, Object> st = evt == null ? null : mget(evt, "state");
        Map<String, Object> w = st == null ? null : mget(st, "world");
        Map<String, Object> act = w == null ? null : mget(w, "activity");
        return act == null ? "" : str(act, "name", "");
    }

    private static Map<String, Object> narrate(Map<String, Object> evt) {
        String t = str(evt, "type", ""), k = str(evt, "kind", "");
        if ("disturbance".equals(t)) {
            if ("dream".equals(k)) return obj("type", t, "kind", k, "text", "做梦：" + (evt.get("scene") != null && bool(evt.get("scene")) ? evt.get("scene") : "做了个梦"));
            if ("nightmare".equals(k)) return obj("type", t, "kind", k, "text", "做噩梦惊醒「" + (evt.get("scene") != null && bool(evt.get("scene")) ? evt.get("scene") : "") + "」", "scene", evt.get("scene") != null && bool(evt.get("scene")) ? evt.get("scene") : "");
            if ("wake".equals(k)) return obj("type", t, "kind", k, "text", "半夜迷迷糊糊醒了一下");
            if ("insomnia".equals(k)) return obj("type", t, "kind", k, "text", "翻来覆去睡不着（失眠）");
            if ("back_to_sleep".equals(k)) return obj("type", t, "kind", k, "text", "困意又上来，睡着了");
            if ("held_back".equals(k)) return obj("type", t, "kind", k, "text", "半夜拿着手机纠结要不要发消息，最后还是忍住了");
            return null;
        }
        if ("illness".equals(t)) {
            if ("onset".equals(k)) return obj("type", t, "kind", k, "text", "感冒了，嗓子干、鼻子堵");
            if ("worse".equals(k)) return obj("type", t, "kind", k, "text", "感冒最难受的时候，流鼻涕还低烧");
            if ("turning".equals(k)) return obj("type", t, "kind", k, "text", "感冒开始好转了");
            if ("recovered".equals(k)) return obj("type", t, "kind", k, "text", "感冒好了");
            if ("fever_up".equals(k)) return obj("type", t, "kind", k, "text", "发烧了", "tempC", evt.get("tempC"));
            if ("fever_down".equals(k)) return obj("type", t, "kind", k, "text", "退烧了", "tempC", evt.get("tempC"));
            if ("medicine".equals(k)) return obj("type", t, "kind", k, "text", "吃了" + MED_TEXT.getOrDefault(str(evt, "med", ""), "药"), "med", evt.get("med") == null ? null : evt.get("med"));
            if ("fit".equals(k)) return obj("type", t, "kind", k, "text", SYMPTOM_TEXT.getOrDefault(str(evt, "symptom", ""), "感冒不舒服"), "symptom", evt.get("symptom") == null ? null : evt.get("symptom"));
            return null;
        }
        if ("selfcare".equals(t)) {
            if ("eat".equals(k)) return obj("type", t, "kind", k, "text", "自己弄了点吃的");
            if ("water".equals(k)) return obj("type", t, "kind", k, "text", "喝了杯水");
            if ("hotspring".equals(k)) return obj("type", t, "kind", k, "text", "去泡了温泉放松一下");
            return null;
        }
        if ("proactive".equals(t)) {
            return obj("type", t, "kind", "proactive", "text", "主动发了条消息（" + REASON_TEXT.getOrDefault(str(evt, "reason", ""), "想说话") + "）", "reason", evt.get("reason") == null ? null : evt.get("reason"));
        }
        if ("reaction".equals(t)) {
            String txt = str(evt, "userText", "");
            if (txt.length() > 60) txt = txt.substring(0, 60);
            if ("blocked".equals(k)) {
                String a = actNameOf(evt);
                return obj("type", t, "kind", "blocked", "text", "用户发来消息「" + txt + "」，当时正在" + (a.isEmpty() ? "忙" : a) + "，不能回", "userText", txt, "canReply", false);
            }
            if ("user_message".equals(k) || "user_replied".equals(k)) {
                return obj("type", t, "kind", "user_message", "text", "回复了用户的消息「" + txt + "」", "userText", txt, "canReply", true);
            }
            return null;
        }
        if ("directive".equals(t)) {
            Map<String, Object> d = asMap(evt.get("directive"));
            String label = str(d, "label", "");
            if (label.isEmpty()) label = str(d, "activity", "");
            if ("accepted".equals(k)) return obj("type", t, "kind", k, "text", "用户让我" + (label.isEmpty() ? "去做事" : label), "directiveLabel", label);
            if ("started".equals(k)) return obj("type", t, "kind", k, "text", "听用户的，去" + (d.get("activity") != null && bool(d.get("activity")) ? d.get("activity") : (!label.isEmpty() ? label : "做事")), "directiveLabel", !label.isEmpty() ? label : str(d, "activity", ""));
            return null;
        }
        if ("emotion".equals(t)) {
            if ("ignored".equals(k)) return obj("type", t, "kind", k, "text", "发出去的消息一直没等到回复");
            if ("deferred_message_seen".equals(k)) {
                String a = actNameOf(evt);
                return obj("type", t, "kind", k, "text", "看到了之前" + (!a.isEmpty() ? "在" + a + "时" : "") + "没来得及看的消息");
            }
            return null;
        }
        return null;
    }

    public static void record(Map<String, Object> evt) {
        if (DIR == null || evt == null || evt.get("type") == null || str(evt, "type", "").isEmpty()) return;
        String dateKey = dateKeyOf(evt);
        if (dateKey == null) return;
        String clock = normClock(evt.get("clock"));
        if (clock == null) clock = "00:00";
        Integer min = toMin(clock);
        Map<String, Object> day = ensureDay(dateKey, evt, min);
        Map<String, Object> st = asMap(evt.get("state"));
        Map<String, Object> stDate = mget(st, "date");
        Map<String, Object> stSeason = stDate == null ? null : mget(stDate, "season");
        if (stSeason != null && stSeason.get("name") != null && bool(stSeason.get("name"))) day.put("season", stSeason.get("name"));
        if (stDate != null && stDate.get("weekdayName") != null && bool(stDate.get("weekdayName"))) day.put("weekdayName", stDate.get("weekdayName"));
        Map<String, Object> stWeather = mget(st, "weather");
        if (stWeather != null && stWeather.get("name") != null && bool(stWeather.get("name"))) day.put("weather", stWeather.get("name"));
        Map<String, Object> stWorld = mget(st, "world");
        if (stWorld != null && stWorld.get("dayType") != null && bool(stWorld.get("dayType"))) day.put("dayType", stWorld.get("dayType"));

        String type = str(evt, "type", "");
        if ("weather".equals(type)) {
            Map<String, Object> season = mget(evt, "season");
            Map<String, Object> weather = mget(evt, "weather");
            if (season != null && season.get("name") != null && bool(season.get("name"))) day.put("season", season.get("name"));
            if (weather != null && weather.get("name") != null && bool(weather.get("name"))) day.put("weather", weather.get("name"));
            Map<String, Object> date = mget(evt, "date");
            if (date != null && date.get("weekdayName") != null && bool(date.get("weekdayName"))) day.put("weekdayName", date.get("weekdayName"));
            saveDay(day);
            return;
        }
        if ("profile".equals(type)) return;

        if ("activity".equals(type)) {
            String fromC = normClock(evt.get("from"));
            if (fromC == null) fromC = clock;
            int fromMin = Math.max(0, Math.min(1440, toMin(fromC)));
            String untilC = evt.get("until") != null && bool(evt.get("until")) ? normClock(evt.get("until")) : null;
            Integer planToMin = null;
            if (untilC != null) {
                planToMin = toMin(untilC);
                if (planToMin <= fromMin) planToMin = planToMin == 0 ? 1440 : null;
            }
            List<Object> timeline = asArr(day.get("timeline"));
            Map<String, Object> last = timeline.isEmpty() ? null : asMap(timeline.get(timeline.size() - 1));
            Map<String, Object> place = mget(evt, "place");
            Map<String, Object> seg = obj("id", evt.get("activityId"), "name", evt.get("activity"),
                    "placeId", place != null ? place.get("id") : null, "place", place != null ? place.get("name") : "",
                    "fromMin", fromMin, "toMin", null, "from", fmtClock(fromMin), "to", null,
                    "planTo", untilC, "planToMin", planToMin,
                    "by", evt.get("by") == null || !bool(evt.get("by")) ? null : evt.get("by"),
                    "why", evt.get("why") == null || !bool(evt.get("why")) ? null : evt.get("why"),
                    "canReply", notFalse(evt.get("canReply")));
            if (last != null && fromMin < num(last, "fromMin", 0)) {
                if (last.get("toMin") == null && Objects.equals(last.get("id"), seg.get("id")) && planToMin != null) {
                    last.put("planTo", seg.get("planTo")); last.put("planToMin", planToMin);
                }
                saveDay(day);
                return;
            }
            if (last != null && last.get("toMin") == null && fromMin == num(last, "fromMin", -1)) {
                if (Objects.equals(last.get("id"), seg.get("id")) && bool(last, "carried")) {
                    seg.put("carried", true);
                    if (last.get("since") != null && bool(last.get("since"))) seg.put("since", last.get("since"));
                }
                timeline.set(timeline.size() - 1, seg);
            } else {
                if (last != null && last.get("toMin") == null) { last.put("toMin", fromMin); last.put("to", fmtClock(fromMin)); }
                timeline.add(seg);
            }
            saveDay(day);
            return;
        }

        if ("overlay".equals(type)) {
            Map<String, Object> ov = mget(evt, "overlay");
            if (ov == null || ov.get("id") == null || !bool(ov.get("id"))) return;
            String fromC = normClock(ov.get("from"));
            if (fromC == null) fromC = clock;
            int fromMin = Math.max(0, Math.min(1440, toMin(fromC)));
            String normUntil = normClock(ov.get("until"));
            int toMinV = normUntil != null ? toMin(normUntil) : fromMin + (int) toNum(ov.get("minutes"), 0);
            if (toMinV <= fromMin) toMinV += 1440;
            toMinV = Math.min(1440, toMinV);
            if (toMinV <= fromMin) return;
            List<Object> overlays = asArr(day.get("overlays"));
            if (!overlays.isEmpty()) {
                Map<String, Object> lastOv = asMap(overlays.get(overlays.size() - 1));
                if (Objects.equals(lastOv.get("id"), ov.get("id")) && num(lastOv, "fromMin", -1) == fromMin) return;
            }
            Map<String, Object> main = mget(evt, "main");
            overlays.add(obj("id", ov.get("id"), "name", ov.get("name"), "fromMin", fromMin, "toMin", toMinV,
                    "from", fmtClock(fromMin), "to", fmtClock(toMinV), "minutes", round(toMinV - fromMin),
                    "main", main != null && main.get("activityId") != null ? main.get("activityId") : null));
            saveDay(day);
            return;
        }

        if ("disturbance".equals(type) && "sleep_report".equals(str(evt, "kind", ""))) {
            Map<String, Object> ln = asMap(evt.get("lastNight"));
            Map<String, Object> meta = asMap(day.get("meta"));
            meta.put("night", obj("bedClock", ln.get("bedClock") == null ? null : ln.get("bedClock"),
                    "wakeClock", ln.get("wakeClock") == null ? null : ln.get("wakeClock"),
                    "asleepMin", ln.get("asleepMin") == null ? null : ln.get("asleepMin"),
                    "awakeMin", ln.get("awakeMin") == null ? null : ln.get("awakeMin"),
                    "insomniaMin", ln.get("insomniaMin") == null ? null : ln.get("insomniaMin"),
                    "awakenings", ln.get("awakenings") == null ? null : ln.get("awakenings"),
                    "nightmares", ln.get("nightmares") == null ? null : ln.get("nightmares"),
                    "dreams", ln.get("dreams") == null ? null : ln.get("dreams"),
                    "quality", ln.get("quality") == null ? null : ln.get("quality")));
            if (ln.get("wakeClock") != null && bool(ln.get("wakeClock"))) {
                meta.put("wake", ln.get("wakeClock")); meta.put("wakeMin", toMin(ln.get("wakeClock")));
            }
            saveDay(day);
            return;
        }
        if ("emotion".equals(type) && "wake".equals(str(evt, "kind", ""))) {
            Map<String, Object> meta = asMap(day.get("meta"));
            if (meta.get("wake") == null || !bool(meta.get("wake"))) { meta.put("wake", clock); meta.put("wakeMin", min); }
        }
        Map<String, Object> item = narrate(evt);
        if (item == null) return;
        item.put("clock", clock);
        item.put("min", min);
        asArr(day.get("events")).add(item);
        saveDay(day);
    }

    public static List<Map<String, Object>> resolveSegments(Map<String, Object> day, Double nowMin) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (day == null) return out;
        double end = nowMin != null ? nowMin : 1440;
        for (Object o : asArr(day.get("timeline"))) {
            Map<String, Object> s0 = asMap(o);
            Map<String, Object> s = new LinkedHashMap<>(s0);
            Double to = s.get("toMin") == null ? null : toNum(s.get("toMin"), 0);
            if (to == null) {
                double fromMin = num(s, "fromMin", 0);
                double plan = s.get("planToMin") == null ? end : Math.min(end, Math.max(num(s, "planToMin", 0), end));
                to = Math.max(fromMin, plan);
            }
            s.put("toMin", to);
            s.put("to", fmtClock(to));
            s.put("open", s0.get("toMin") == null);
            out.add(s);
        }
        return out;
    }

    public static List<Map<String, Object>> timeline(String dateKey, Double nowMin) {
        Map<String, Object> day = loadDay(dateKey);
        if (day == null) return null;
        return resolveSegments(day, nowMin);
    }

    public static Map<String, Object> at(String dateKey, double min, Double nowMin) {
        List<Map<String, Object>> segs = timeline(dateKey, nowMin);
        if (segs == null) return null;
        for (Map<String, Object> s : segs) {
            if (min >= num(s, "fromMin", 0) && min < num(s, "toMin", 0)) return s;
        }
        for (int i = segs.size() - 1; i >= 0; i--) {
            Map<String, Object> s = segs.get(i);
            if (min >= num(s, "fromMin", 0) && min <= num(s, "toMin", 0)) return s;
        }
        return null;
    }

    public static Map<String, Object> overlayAt(String dateKey, double min) {
        Map<String, Object> day = loadDay(dateKey);
        if (day == null) return null;
        List<Object> list = asArr(day.get("overlays"));
        for (Object o : list) {
            Map<String, Object> ov = asMap(o);
            if (min >= num(ov, "fromMin", 0) && min < num(ov, "toMin", 0)) return ov;
        }
        return null;
    }

    public static List<Object> eventsOf(String dateKey) {
        Map<String, Object> day = loadDay(dateKey);
        return day == null ? null : asArr(day.get("events"));
    }

    public static String qualityText(Object qObj) {
        if (qObj == null) return "";
        double q = toNum(qObj, 0);
        if (q >= 0.8) return "睡得不错";
        if (q >= 0.6) return "睡得还行";
        if (q >= 0.4) return "睡得一般";
        return "睡得不太好";
    }

    private static final Set<String> SLEEP_IDS = Set.of("sleeping", "night_awake");

    public static Map<String, Object> sleepInfo(String dateKey, Map<String, Object> opts) {
        Map<String, Object> day = loadDay(dateKey);
        if (day == null) return null;
        String prevKey = shiftDate(dateKey, -1);
        Map<String, Object> prev = loadDay(prevKey);
        Map<String, Object> meta = asMap(day.get("meta"));
        Double todayNow = opts != null && opts.get("todayNowMin") != null ? toNum(opts.get("todayNowMin"), 1440) : 1440.0;
        List<Map<String, Object>> segsToday = resolveSegments(day, todayNow);
        List<Map<String, Object>> segsPrev = prev != null ? resolveSegments(prev, 1440.0) : new ArrayList<>();
        List<Map<String, Object>> morning = new ArrayList<>();
        for (Map<String, Object> s : segsToday) {
            double prevTo = morning.isEmpty() ? 0 : num(morning.get(morning.size() - 1), "toMin", 0);
            if (SLEEP_IDS.contains(str(s, "id", "")) && num(s, "fromMin", 0) <= prevTo + 1) morning.add(s);
            else break;
        }
        boolean startedWithSleep = !morning.isEmpty() && num(morning.get(0), "fromMin", -1) == 0;
        List<Map<String, Object>> evening = new ArrayList<>();
        if (startedWithSleep && !segsPrev.isEmpty()) {
            for (int i = segsPrev.size() - 1; i >= 0; i--) {
                Map<String, Object> s = segsPrev.get(i);
                if (!SLEEP_IDS.contains(str(s, "id", ""))) break;
                if (num(s, "fromMin", 0) < 12 * 60 && evening.isEmpty()) break;
                evening.add(0, s);
                if (num(s, "fromMin", 0) < 12 * 60) break;
            }
            if (!evening.isEmpty() && num(evening.get(0), "fromMin", 0) < 12 * 60) evening = new ArrayList<>();
        }
        List<Map<String, Object>> block = new ArrayList<>(evening);
        block.addAll(morning);
        boolean ongoing = startedWithSleep && !morning.isEmpty() && bool(morning.get(morning.size() - 1), "open") && meta.get("wake") == null;
        if (block.isEmpty() && meta.get("wake") == null) return null;
        String bedClock = null;
        boolean partial = false;
        if (!evening.isEmpty()) bedClock = str(evening.get(0), "from", "");
        else if (!morning.isEmpty()) {
            Map<String, Object> first = morning.get(0);
            bedClock = str(first, "from", "");
            partial = num(first, "fromMin", -1) == 0 && !bool(first, "carried");
            if (bool(first, "carried") && first.get("since") != null && bool(first.get("since"))) { bedClock = str(first, "since", ""); partial = false; }
            else if (bool(first, "carried") && (first.get("since") == null || !bool(first.get("since")))) partial = true;
        }
        String wake = meta.get("wake") != null && bool(meta.get("wake")) ? str(meta, "wake", null)
                : (ongoing ? null : (!morning.isEmpty() ? str(morning.get(morning.size() - 1), "to", null) : null));
        Integer wakeMin = wake != null ? toMin(wake) : null;
        double asleepMin = 0, awakeMin = 0;
        for (Map<String, Object> s : block) {
            double dur = Math.max(0, num(s, "toMin", 0) - num(s, "fromMin", 0));
            if ("sleeping".equals(str(s, "id", ""))) asleepMin += dur; else awakeMin += dur;
        }
        Map<String, Object> night = mget(meta, "night");
        double asl = asleepMin, awk = awakeMin;
        if (partial && night != null && night.get("asleepMin") != null) asl = num(night, "asleepMin", 0);
        if (partial && night != null && night.get("awakeMin") != null) awk = num(night, "awakeMin", 0);
        Set<String> nightKinds = Set.of("nightmare", "insomnia", "held_back", "wake");
        List<Map<String, Object>> evs = new ArrayList<>();
        Integer bedMin = bedClock != null ? toMin(bedClock) : null;
        if (prev != null && bedMin != null && bedMin > 720) {
            for (Object o : asArr(prev.get("events"))) {
                Map<String, Object> e = asMap(o);
                if (num(e, "min", 0) < bedMin) continue;
                if ("disturbance".equals(str(e, "type", "")) && nightKinds.contains(str(e, "kind", ""))) evs.add(e);
                if ("proactive".equals(str(e, "type", "")) && "night_wake".equals(str(e, "reason", ""))) evs.add(e);
            }
        }
        for (Object o : asArr(day.get("events"))) {
            Map<String, Object> e = asMap(o);
            if (wakeMin != null && num(e, "min", 0) > wakeMin) continue;
            if ("disturbance".equals(str(e, "type", "")) && nightKinds.contains(str(e, "kind", ""))) evs.add(e);
            if ("proactive".equals(str(e, "type", "")) && "night_wake".equals(str(e, "reason", ""))) evs.add(e);
        }
        evs.sort(Comparator.comparingDouble(e -> num(e, "min", 0)));
        return obj("dateKey", dateKey, "bedClock", bedClock, "wakeClock", wake, "wakeMin", wakeMin,
                "asleepMin", asl, "awakeMin", awk, "partial", partial, "ongoing", ongoing,
                "night", night, "events", evs);
    }

    public static String shiftDate(String dateKey, int n) {
        String[] p = dateKey.split("-");
        LocalDate d = LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])).plusDays(n);
        return d.toString();
    }
}