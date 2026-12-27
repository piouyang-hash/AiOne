package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import java.time.LocalDate;
import java.util.*;
import java.util.regex.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of calendar.js */
public final class Calendar {
    public static final String[] DOW = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
    public static final Map<String, Map<String, Object>> SEASONS = new LinkedHashMap<>();
    public static final Map<String, Map<String, Object>> WEATHERS = new LinkedHashMap<>();

    static {
        SEASONS.put("spring", obj("id", "spring", "name", "春", "months", list(3, 4, 5),
                "wakeShift", 30, "sleepShift", -30, "tempRange", list(13, 23), "note", "回暖，风里带着湿气",
                "weights", obj("sunny", 3.0, "cloudy", 3.0, "overcast", 2.0, "rain", 2.5, "storm", 0.4, "snow", 0.02, "fog", 0.5)));
        SEASONS.put("summer", obj("id", "summer", "name", "夏", "months", list(6, 7, 8),
                "wakeShift", 0, "sleepShift", -10, "tempRange", list(27, 35), "note", "天亮得早，夜里闷热",
                "weights", obj("sunny", 4.0, "cloudy", 2.0, "overcast", 1.0, "rain", 2.8, "storm", 1.2, "snow", 0.0, "fog", 0.1)));
        SEASONS.put("autumn", obj("id", "autumn", "name", "秋", "months", list(9, 10, 11),
                "wakeShift", 30, "sleepShift", -20, "tempRange", list(14, 24), "note", "天高气爽，早晚凉",
                "weights", obj("sunny", 4.0, "cloudy", 3.0, "overcast", 2.0, "rain", 1.4, "storm", 0.2, "snow", 0.05, "fog", 0.8)));
        SEASONS.put("winter", obj("id", "winter", "name", "冬", "months", list(12, 1, 2),
                "wakeShift", 40, "sleepShift", -40, "tempRange", list(1, 10), "note", "天亮得晚，被窝最舒服",
                "weights", obj("sunny", 2.5, "cloudy", 2.0, "overcast", 3.0, "rain", 0.5, "storm", 0.05, "snow", 2.5, "fog", 0.8)));

        WEATHERS.put("sunny", obj("id", "sunny", "name", "晴", "icon", "☀️", "outdoor", "ok", "wet", false, "share", true, "tempAdj", 2.5, "note", "晒得到太阳，风也舒服"));
        WEATHERS.put("cloudy", obj("id", "cloudy", "name", "多云", "icon", "⛅", "outdoor", "ok", "wet", false, "share", false, "tempAdj", 0.5, "note", "不冷不热，正好"));
        WEATHERS.put("overcast", obj("id", "overcast", "name", "阴", "icon", "☁️", "outdoor", "so-so", "wet", false, "share", false, "tempAdj", -0.5, "note", "天灰蒙蒙的"));
        WEATHERS.put("rain", obj("id", "rain", "name", "小雨", "icon", "🌧️", "outdoor", "bad", "wet", true, "share", true, "tempAdj", -1.5, "note", "淅淅沥沥下个不停，出门要带伞"));
        WEATHERS.put("storm", obj("id", "storm", "name", "雷阵雨", "icon", "⛈️", "outdoor", "bad", "wet", true, "share", true, "tempAdj", -2.5, "note", "打雷下大雨，别在外面待"));
        WEATHERS.put("snow", obj("id", "snow", "name", "下雪", "icon", "🌨️", "outdoor", "bad", "wet", true, "share", true, "tempAdj", -2.0, "note", "地上白了一层，路滑"));
        WEATHERS.put("fog", obj("id", "fog", "name", "雾", "icon", "🌫️", "outdoor", "so-so", "wet", false, "share", false, "tempAdj", -1.0, "note", "能见度不高，走路慢一点"));
    }

    private static final Pattern DATE_RE = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$");

    public static Map<String, Object> parseDate(String str) {
        Matcher m = DATE_RE.matcher(str == null ? "" : str.trim());
        if (!m.matches()) return null;
        int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
        try {
            LocalDate ld = LocalDate.of(y, mo, d);
            return obj("year", ld.getYear(), "month", ld.getMonthValue(), "day", ld.getDayOfMonth());
        } catch (Exception e) { return null; }
    }

    public static Map<String, Object> dateAt(Map<String, Object> cal0, double dayIndex) {
        LocalDate base = LocalDate.of((int) num(cal0, "year", 2026), (int) num(cal0, "month", 1), (int) num(cal0, "day", 1));
        LocalDate dt = base.plusDays((long) Math.floor(dayIndex));
        int weekday = dt.getDayOfWeek().getValue() % 7; // Sunday = 0
        int dayOfYear = dt.getDayOfYear();
        return obj("year", dt.getYear(), "month", dt.getMonthValue(), "day", dt.getDayOfMonth(),
                "weekday", weekday, "weekdayName", DOW[weekday],
                "dateKey", String.format("%04d-%02d-%02d", dt.getYear(), dt.getMonthValue(), dt.getDayOfMonth()),
                "dayOfYear", dayOfYear);
    }

    public static Map<String, Object> shiftDate(Map<String, Object> cal0, double offsetDays) {
        Map<String, Object> d = dateAt(cal0, offsetDays);
        return obj("year", d.get("year"), "month", d.get("month"), "day", d.get("day"));
    }

    public static Map<String, Object> seasonOf(int month) {
        for (Map<String, Object> s : SEASONS.values()) {
            for (Object mo : asArr(s.get("months"))) {
                if (((Number) mo).intValue() == month) return s;
            }
        }
        return SEASONS.get("spring");
    }

    public static Map<String, Object> weatherFor(Map<String, Object> date, Map<String, Object> season, String override) {
        String id = (override != null && WEATHERS.containsKey(override)) ? override : null;
        if (id == null) {
            Rand.Source rnd = Rand.mulberry32(Rand.hashStr(str(date, "dateKey", "") + "|weather"));
            Map<String, Object> weights = mget(season, "weights");
            List<Map.Entry<String, Object>> entries = new ArrayList<>();
            double total = 0;
            for (Map.Entry<String, Object> e : weights.entrySet()) {
                double w = toNum(e.getValue(), 0);
                if (w > 0) { entries.add(e); total += w; }
            }
            double r = rnd.next() * total;
            id = entries.get(entries.size() - 1).getKey();
            for (Map.Entry<String, Object> e : entries) {
                r -= toNum(e.getValue(), 0);
                if (r <= 0) { id = e.getKey(); break; }
            }
        }
        Map<String, Object> base = WEATHERS.get(id);
        Rand.Source rndTemp = Rand.mulberry32(Rand.hashStr(str(date, "dateKey", "") + "|temp"));
        List<Object> tr = asArr(season.get("tempRange"));
        double t = toNum(tr.get(0), 0) + rndTemp.next() * (toNum(tr.get(1), 0) - toNum(tr.get(0), 0)) + num(base, "tempAdj", 0);
        int low = (int) round(t - 3), high = (int) round(t + 3.5);
        if ("snow".equals(id)) high = Math.min(high, 2);
        String outdoor = str(base, "outdoor", "");
        return obj("id", base.get("id"), "name", base.get("name"), "icon", base.get("icon"),
                "tempC", obj("low", low, "high", high),
                "outdoor", outdoor, "okOutdoor", !"bad".equals(outdoor),
                "wet", bool(base.get("wet")), "share", bool(base.get("share")), "note", base.get("note"));
    }

    public static Map<String, Object> envAt(Map<String, Object> cal0, double dayIndex, String weatherOverride) {
        Map<String, Object> date = dateAt(cal0, dayIndex);
        Map<String, Object> season = seasonOf((int) num(date, "month", 1));
        Map<String, Object> weather = weatherFor(date, season, weatherOverride);
        int wd = (int) num(date, "weekday", 0);
        String dayType = (wd == 0 || wd == 6) ? "weekend" : "weekday";
        return obj("date", date, "season", season, "weather", weather, "dayType", dayType);
    }

    public static int hashStr(String s) { return Rand.hashStr(s); }
}