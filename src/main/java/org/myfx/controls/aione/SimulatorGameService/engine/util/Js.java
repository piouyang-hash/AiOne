package org.myfx.controls.aione.SimulatorGameService.engine.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

/** Small helpers to keep the JavaScript data/state model faithful in Java. */
public final class Js {
    private Js() {}

    public static Map<String, Object> obj(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    public static List<Object> list(Object... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    public static List<String> strings(String... items) {
        return new ArrayList<>(Arrays.asList(items));
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object o) {
        if (o instanceof Map<?, ?> m) return (Map<String, Object>) m;
        return null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Object o) {
        if (o instanceof List<?> l) return (List<Object>) l;
        return null;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object o) {
        if (o instanceof Map<?, ?> m) return (Map<String, Object>) m;
        return new LinkedHashMap<>();
    }

    @SuppressWarnings("unchecked")
    public static List<Object> asArr(Object o) {
        if (o instanceof List<?> l) return (List<Object>) l;
        return new ArrayList<>();
    }

    public static Map<String, Object> mget(Map<String, Object> m, String key) {
        if (m == null) return null;
        Object v = m.get(key);
        return v instanceof Map<?, ?> ? map(v) : null;
    }

    public static List<Object> lget(Map<String, Object> m, String key) {
        if (m == null) return null;
        Object v = m.get(key);
        return v instanceof List<?> ? arr(v) : null;
    }

    public static Object get(Map<String, Object> m, String key) {
        return m == null ? null : m.get(key);
    }

    public static boolean has(Map<String, Object> m, String key) {
        return m != null && m.containsKey(key);
    }

    public static String str(Object o, String def) {
        if (o == null) return def;
        return String.valueOf(o);
    }

    public static String str(Map<String, Object> m, String key, String def) {
        return str(m == null ? null : m.get(key), def);
    }

    public static double toNum(Object o, double def) {
        if (o == null) return def;
        if (o instanceof Number n) return n.doubleValue();
        if (o instanceof Boolean b) return b ? 1 : 0;
        if (o instanceof String s) {
            if (s.isBlank()) return def;
            try { return Double.parseDouble(s.trim()); } catch (Exception e) { return def; }
        }
        return def;
    }

    public static double num(Map<String, Object> m, String key, double def) {
        return toNum(m == null ? null : m.get(key), def);
    }

    /** JS `x ?? def` semantics: only null/undefined fall back. */
    public static double numNull(Map<String, Object> m, String key, double def) {
        Object v = m == null ? null : m.get(key);
        return v == null ? def : toNum(v, def);
    }

    public static Double numOrNull(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.doubleValue();
        if (o instanceof String s) {
            try { return Double.parseDouble(s); } catch (Exception e) { return null; }
        }
        return null;
    }

    public static boolean bool(Object o) {
        if (o == null) return false;
        if (o instanceof Boolean b) return b;
        if (o instanceof Number n) {
            double d = n.doubleValue();
            return d != 0 && !Double.isNaN(d);
        }
        if (o instanceof String s) return !s.isEmpty();
        // In JS [] and {} are truthy.
        return true;
    }

    public static boolean bool(Map<String, Object> m, String key) {
        return bool(m == null ? null : m.get(key));
    }

    /** `m[key] !== false` (undefined counts as true). */
    public static boolean notFalse(Object o) {
        if (o == null) return true;
        if (o instanceof Boolean b) return b;
        return true;
    }

    public static boolean notFalse(Map<String, Object> m, String key) {
        return notFalse(m == null ? null : m.get(key));
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static double clamp01(double v) {
        return Math.max(0, Math.min(1, v));
    }

    public static double round(double v) {
        return Math.floor(v + 0.5);
    }

    public static double round1(double v) {
        return round(v * 10) / 10;
    }

    public static double round2(double v) {
        return round(v * 100) / 100;
    }

    public static double round3(double v) {
        return round(v * 1000) / 1000;
    }

    public static long roundLong(double v) {
        return (long) Math.floor(v + 0.5);
    }

    public static String pad2(int n) {
        return String.format("%02d", n);
    }

    public static String padStart(String s, int len, char ch) {
        StringBuilder sb = new StringBuilder();
        while (sb.length() + s.length() < len) sb.append(ch);
        sb.append(s);
        return sb.toString();
    }

    public static String clockString(double clockMin) {
        double m = ((clockMin % 1440) + 1440) % 1440;
        int total = (int) Math.floor(m);
        return pad2(total / 60) + ":" + pad2(total % 60);
    }

    public static String clockString(int clockMin) {
        return clockString((double) clockMin);
    }

    public static long epochDay(String dateKey) {
        return LocalDate.parse(dateKey).toEpochDay();
    }

    public static String dateKeyFromEpochDay(long day) {
        return LocalDate.ofEpochDay(day).toString();
    }

    public static String weekdayName(String dateKey) {
        String[] names = {"周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        LocalDate d = LocalDate.parse(dateKey);
        return names[d.getDayOfWeek().getValue() - 1];
    }

    public static String isoNow() {
        return java.time.OffsetDateTime.now(ZoneOffset.ofHours(8)).toString();
    }

    public static String toJsonString(Object o) {
        if (o == null) return "null";
        if (o instanceof String s) return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        return String.valueOf(o);
    }

    /** JS String(number): integral doubles have no trailing .0. */
    public static String numStr(double v) {
        if (Double.isFinite(v) && v == Math.rint(v) && Math.abs(v) < 1e15) return Long.toString((long) v);
        return Double.toString(v);
    }

    /** JS Number.toFixed: rounds the exact binary double, not its decimal string. */
    public static String toFixed(double v, int digits) {
        if (!Double.isFinite(v)) return numStr(v);
        return new BigDecimal(v).setScale(digits, RoundingMode.HALF_UP).toPlainString();
    }

    public static double mod(double a, double b) {
        return ((a % b) + b) % b;
    }
}