package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of directives.js */
public final class Directives {
    public static final Map<String, Object> DEFAULTS = obj("delayMinRange", list(1, 6), "ttlMin", 120, "delayMinMax", 240, "ttlMinMax", 720);
    public static final Map<String, Map<String, Object>> ACTIONS = new LinkedHashMap<>();

    static {
        ACTIONS.put("eat", obj("label", "去吃饭", "dynamic", true, "resolver", "eat"));
        ACTIONS.put("sleep", obj("label", "去睡觉", "dynamic", true, "resolver", "sleep"));
        ACTIONS.put("class", obj("label", "去上课", "resolver", "class"));
        ACTIONS.put("study", obj("label", "去自习", "resolver", "study"));
        ACTIONS.put("homework", obj("label", "去写作业", "resolver", "homework"));
        ACTIONS.put("relax", obj("label", "回家歇着", "resolver", "relax"));
        ACTIONS.put("gaming", obj("label", "去打游戏", "resolver", "gaming"));
        ACTIONS.put("internet", obj("label", "去上网", "resolver", "internet"));
        ACTIONS.put("exercise", obj("label", "去锻炼", "resolver", "exercise"));
        ACTIONS.put("walk", obj("label", "去散步", "resolver", "walk"));
        ACTIONS.put("hotspring", obj("label", "去泡温泉", "resolver", "hotspring"));
        for (String id : List.of("breakfast", "lunch", "dinner")) {
            Map<String, Object> act = World.ACTIVITIES.get(id);
            String nm = str(act, "name", "");
            String stripped = nm.replaceFirst("^.*吃", "");
            ACTIONS.put(id, obj("label", "去吃" + stripped, "resolver", id));
        }
    }

    private static String resolveAction(String resolver, double clockMin) {
        return switch (resolver) {
            case "eat" -> clockMin < 600 ? "breakfast" : clockMin < 900 ? "lunch" : "dinner";
            case "sleep" -> (clockMin >= 1200 || clockMin < 360) ? "sleeping" : "nap";
            case "class" -> clockMin < 720 ? "class_am" : "class_pm";
            case "study", "homework", "relax", "gaming", "internet", "exercise", "walk", "hotspring" -> resolver;
            case "breakfast", "lunch", "dinner" -> resolver;
            default -> null;
        };
    }

    public static Map<String, Object> normalize(Map<String, Object> input, Map<String, Object> ctx) {
        if (input == null) return obj("ok", false, "error", "directive 必须是 JSON 对象");
        double clockMin = ctx != null && ctx.get("clockMin") instanceof Number ? num(ctx, "clockMin", 0) : 0;
        String rawAct = input.get("activityId") instanceof String s ? s.trim()
                : input.get("activity") instanceof String s2 ? s2.trim() : "";
        Object actionVal = input.containsKey("action") ? input.get("action")
                : input.containsKey("intent") ? input.get("intent") : input.containsKey("type") ? input.get("type") : "";
        String rawAction = (actionVal == null ? "" : String.valueOf(actionVal)).trim().toLowerCase();

        String activityId = null;
        String label = "";
        Map<String, Object> def = null;
        if (!rawAct.isEmpty()) {
            if (!World.ACTIVITIES.containsKey(rawAct)) return obj("ok", false, "error", "未知的 activityId: " + rawAct);
            activityId = rawAct;
            label = switch (rawAct) {
                case "dinner" -> "去吃晚饭";
                case "lunch" -> "去吃午饭";
                case "breakfast" -> "去吃早饭";
                default -> str(World.ACTIVITIES.get(rawAct), "name", "");
            };
        } else {
            def = ACTIONS.get(rawAction);
            if (def == null) {
                String avail = String.join("/", ACTIONS.keySet());
                return obj("ok", false, "error", "未知的 action: " + (rawAction.isEmpty() ? "(空)" : rawAction) + "；可用：" + avail + "，或直接给 activityId");
            }
            activityId = resolveAction(str(def, "resolver", ""), clockMin);
            if (!World.ACTIVITIES.containsKey(activityId)) {
                return obj("ok", false, "error", "action " + rawAction + " 解析到了不存在的活动 " + activityId);
            }
            label = str(def, "label", "");
        }

        double delayMin;
        if (!input.containsKey("delayMin") || input.get("delayMin") == null) {
            List<Object> range = asArr(DEFAULTS.get("delayMinRange"));
            int lo = ((Number) range.get(0)).intValue(), hi = ((Number) range.get(1)).intValue();
            delayMin = lo + Math.floor(Rand.next() * (hi - lo + 1));
        } else {
            Object dv = input.get("delayMin");
            Double n = numOrNull(dv);
            if (n == null || !Double.isFinite(n) || n < 0) return obj("ok", false, "error", "delayMin 必须是非负数（分钟）");
            delayMin = Math.min(num(DEFAULTS, "delayMinMax", 240), round(n));
        }

        double ttlRaw = input.get("ttlMin") == null ? num(DEFAULTS, "ttlMin", 120) : toNum(input.get("ttlMin"), Double.NaN);
        if (!Double.isFinite(ttlRaw) || ttlRaw <= 0) return obj("ok", false, "error", "ttlMin 必须是正数（分钟）");
        double ttlMin = Math.min(num(DEFAULTS, "ttlMinMax", 720), round(ttlRaw));

        Object rv = input.containsKey("reason") ? input.get("reason") : input.get("note");
        String reason = (rv == null ? "" : String.valueOf(rv)).replaceAll("\\s+", " ").trim();
        if (reason.length() > 140) reason = reason.substring(0, 140);
        Object sv = input.containsKey("source") ? input.get("source") : "external";
        String source = (sv == null ? "external" : String.valueOf(sv)).replaceAll("\\s+", " ").trim();
        if (source.length() > 32) source = source.substring(0, 32);
        if (source.isEmpty()) source = "external";

        Map<String, Object> act = World.ACTIVITIES.get(activityId);
        return obj("ok", true, "directive", obj(
                "action", rawAction.isEmpty() ? activityId : rawAction,
                "activityId", activityId,
                "activityName", act.get("name"),
                "label", label,
                "dynamic", rawAct.isEmpty() && def != null && bool(def, "dynamic"),
                "delayMin", delayMin, "ttlMin", ttlMin, "reason", reason, "source", source));
    }

    public static Map<String, Object> resolveDynamic(String action, double clockMin) {
        Map<String, Object> def = ACTIONS.get(action);
        if (def == null || !bool(def, "dynamic")) return null;
        String id = resolveAction(str(def, "resolver", ""), clockMin);
        if (!World.ACTIVITIES.containsKey(id)) return null;
        return obj("activityId", id, "activityName", World.ACTIVITIES.get(id).get("name"), "label", def.get("label"));
    }

    public static boolean canInterruptActivity(String actId) {
        Map<String, Object> a = World.ACTIVITIES.get(actId);
        if (a == null) return true;
        return notFalse(a.get("canReply"));
    }
}