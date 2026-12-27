package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of profile.js */
public final class Profile {
    public static final Map<String, Map<String, Object>> PROFILES = new LinkedHashMap<>();
    public static final String DEFAULT_ID = "doubao";
    private static final Map<String, String> ALIASES = new HashMap<>();
    private static final Map<String, String> PHASE_LABEL = Map.of(
            "menstrual", "经期", "follicular", "卵泡期", "ovulation", "排卵期",
            "luteal", "黄体期", "premenstrual", "经前");

    static {
        PROFILES.put("deepseek", obj(
                "id", "deepseek", "name", "DeepSeek", "displayName", "DeepSeek AI",
                "gender", "male", "genderLabel", "男",
                "pronouns", obj("third", "他", "possessive", "他的"),
                "age", 26, "birthday", "2000-03-14", "heightCm", 178, "weightKg", 66,
                "bloodType", "O", "traits", strings("理性", "话少", "爱钻研"),
                "persona", "aloof", "personaLabel", "高冷", "cycle", null));
        PROFILES.put("doubao", obj(
                "id", "doubao", "name", "豆包", "displayName", "豆包 AI",
                "gender", "female", "genderLabel", "女",
                "pronouns", obj("third", "她", "possessive", "她的"),
                "age", 24, "birthday", "2002-08-08", "heightCm", 165, "weightKg", 50,
                "bloodType", "A", "traits", strings("温和", "好奇", "爱吃"),
                "persona", "extrovert", "personaLabel", "外向",
                "cycle", obj("cycleDays", 28, "periodDays", 5, "anchorDate", "2026-12-01")));
        String[][] aliasPairs = {
                {"deepseek", "deepseek"}, {"ds", "deepseek"}, {"深度求索", "deepseek"},
                {"deepseek ai", "deepseek"}, {"deepseekai", "deepseek"},
                {"doubao", "doubao"}, {"db", "doubao"}, {"豆包", "doubao"},
                {"豆包 ai", "doubao"}, {"豆包ai", "doubao"},
        };
        for (String[] p : aliasPairs) ALIASES.put(p[0], p[1]);
    }

    public static Map<String, Object> resolve(Object input) {
        Object key = input;
        if (input instanceof Map<?, ?> m) {
            Map<String, Object> mm = asMap(m);
            key = mm.containsKey("id") ? mm.get("id") : mm.containsKey("profile") ? mm.get("profile") : mm.get("preset");
        }
        String k = str(key, "").trim().toLowerCase();
        String id = ALIASES.get(k);
        return PROFILES.get(id != null ? id : DEFAULT_ID);
    }

    public static Long dayNumber(String dateKey) {
        return Js.epochDay(dateKey);
    }

    public static Map<String, Object> cycleAt(Map<String, Object> profile, String dateKey) {
        Map<String, Object> c = mget(profile, "cycle");
        if (c == null || dateKey == null) return null;
        int cycleDays = (int) num(c, "cycleDays", 28);
        int periodDays = (int) num(c, "periodDays", 5);
        double raw = Js.mod(dayNumber(dateKey) - dayNumber(str(c, "anchorDate", "")), cycleDays);
        int day = (int) raw + 1;
        String phase = "follicular";
        if (day <= periodDays) phase = "menstrual";
        else if (day >= cycleDays - 2) phase = "premenstrual";
        else if (day >= 13 && day <= 16) phase = "ovulation";
        else if (day > 16) phase = "luteal";
        return obj("day", day, "cycleDays", cycleDays, "periodDays", periodDays,
                "phase", phase, "phaseLabel", PHASE_LABEL.get(phase), "isPeriod", "menstrual".equals(phase));
    }

    public static Map<String, Object> cycleEffects(Map<String, Object> profile, String dateKey) {
        Map<String, Object> cy = cycleAt(profile, dateKey);
        if (cy == null) return null;
        String phase = str(cy, "phase", "");
        Map<String, Object> pronouns = mget(profile, "pronouns");
        String third = str(pronouns, "third", "她");
        int day = (int) num(cy, "day", 1);
        if ("menstrual".equals(phase)) {
            return obj("stress", 0.05, "serotonin", -0.05, "endorphin", -0.03, "energy", -0.02, "dopamine", 0.0,
                    "note", third + "在经期第 " + day + " 天：有点乏，情绪偏低，容易想吃甜的");
        }
        if ("premenstrual".equals(phase)) {
            return obj("stress", 0.03, "serotonin", -0.03, "endorphin", 0.0, "energy", 0.0, "dopamine", 0.0,
                    "note", third + "经期前（第 " + day + " 天）：容易烦躁、耐心差一点");
        }
        if ("ovulation".equals(phase)) {
            return obj("stress", 0.0, "serotonin", 0.02, "endorphin", 0.0, "energy", 0.0, "dopamine", 0.03,
                    "note", third + "在排卵期（第 " + day + " 天）：精神不错，心情亮一点");
        }
        return null;
    }

    public static Map<String, Object> view(Map<String, Object> profile, String dateKey) {
        return obj(
                "id", profile.get("id"), "name", profile.get("name"), "displayName", profile.get("displayName"),
                "gender", profile.get("gender"), "genderLabel", profile.get("genderLabel"),
                "pronouns", new LinkedHashMap<>(asMap(profile.get("pronouns"))),
                "age", profile.get("age"), "birthday", profile.get("birthday"),
                "heightCm", profile.get("heightCm"), "weightKg", profile.get("weightKg"),
                "bloodType", profile.get("bloodType"), "traits", new ArrayList<>(asArr(profile.get("traits"))),
                "persona", profile.get("persona"), "personaLabel", profile.get("personaLabel"),
                "cycle", cycleAt(profile, dateKey));
    }
}