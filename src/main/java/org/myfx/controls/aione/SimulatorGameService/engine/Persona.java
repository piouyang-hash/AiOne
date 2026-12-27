package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of persona.js */
public final class Persona {
    public static final Map<String, Map<String, Object>> PRESETS = new LinkedHashMap<>();
    public static final List<String> DIALS = List.of("extroversion", "sensitivity", "expressiveness");
    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("内向", "introvert"), Map.entry("社恐", "introvert"),
            Map.entry("中性", "neutral"), Map.entry("平衡", "neutral"), Map.entry("普通", "neutral"),
            Map.entry("外向", "extrovert"), Map.entry("社牛", "extrovert"),
            Map.entry("高冷", "aloof"), Map.entry("冷淡", "aloof"),
            Map.entry("黏人", "clingy"), Map.entry("粘人", "clingy"));

    static {
        PRESETS.put("introvert", obj("name", "内向", "extroversion", 0.25, "sensitivity", 0.70, "expressiveness", 0.30));
        PRESETS.put("neutral", obj("name", "中性", "extroversion", 0.50, "sensitivity", 0.50, "expressiveness", 0.50));
        PRESETS.put("extrovert", obj("name", "外向", "extroversion", 0.80, "sensitivity", 0.30, "expressiveness", 0.75));
        PRESETS.put("aloof", obj("name", "高冷", "extroversion", 0.10, "sensitivity", 0.30, "expressiveness", 0.15));
        PRESETS.put("clingy", obj("name", "黏人", "extroversion", 0.82, "sensitivity", 0.85, "expressiveness", 0.80));
    }

    public static String normPreset(Object s) {
        String k = str(s, "").trim();
        if (PRESETS.containsKey(k)) return k;
        if (ALIASES.containsKey(k)) return ALIASES.get(k);
        String low = k.toLowerCase();
        return PRESETS.containsKey(low) ? low : null;
    }

    public static Map<String, Object> derive(Map<String, Object> dials) {
        double E = clamp01(num(dials, "extroversion", 0.5));
        double S = clamp01(num(dials, "sensitivity", 0.5));
        double A = clamp01(num(dials, "expressiveness", 0.5));
        double e = (E - 0.5) * 2;
        double s = (S - 0.5) * 2;
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("lonelinessTrigger", round2(0.55 - 0.20 * e));
        d.put("longingRatePerMin", round3(0.12 * (0.6 + 0.8 * E)));
        d.put("boredThreshold", round2(0.42 - 0.16 * e));
        d.put("boredRatePerMin", round3(0.15 * (0.6 + 0.8 * E)));
        d.put("dailyCap", round(2 + 4 * E));
        d.put("minGapMin", round(100 - 50 * e));
        d.put("minGapAfterUserMin", round(70 - 25 * e));
        d.put("followupAfterMin", round(240 - 90 * e));
        d.put("ignoreAfterMin", round(45 - 15 * s));
        d.put("gapBackoff", round3(2 * S));
        d.put("retreatAfterUnanswered", S >= 0.7 ? 1 : 2);
        d.put("shareChancePerMin", round3(0.03 * (0.4 + 1.2 * A)));
        d.put("shareCooldownMin", round(150 * (1.4 - 0.8 * A)));
        d.put("nightReach", round3(clamp01((E - 0.35) / 0.55)));
        return d;
    }

    public static Map<String, Object> resolve(Object personaCfg, String cliPersona) {
        Map<String, Object> p;
        if (personaCfg instanceof String) p = obj("preset", personaCfg);
        else if (personaCfg instanceof Map<?, ?>) p = asMap(personaCfg);
        else p = new LinkedHashMap<>();

        String preset = normPreset(p.get("preset"));
        if (preset == null) preset = "neutral";
        Map<String, Object> pre = PRESETS.get(preset);
        Map<String, Object> dials = new LinkedHashMap<>();
        for (String k : DIALS) dials.put(k, pre.get(k));
        String label = preset;

        for (String k : DIALS) {
            Object v = p.get(k);
            if (v instanceof Number n && Double.isFinite(n.doubleValue())) {
                dials.put(k, clamp01(n.doubleValue()));
                label = "custom";
            }
        }
        String cli = normPreset(cliPersona);
        if (cli != null) {
            preset = cli;
            Map<String, Object> cp = PRESETS.get(cli);
            for (String k : DIALS) dials.put(k, cp.get(k));
            label = cli;
        }
        String name = "custom".equals(label) ? "自定义" : str(PRESETS.get(label), "name", label);
        return obj("preset", label, "name", name, "dials", dials, "derived", derive(dials));
    }
}