package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of overlays.js */
public final class Overlays {
    public static final double NONE_WEIGHT = 0.45;
    public static final int MIN_OVERLAY_MIN = 4;
    public static final Map<String, Map<String, Object>> OVERLAYS = new LinkedHashMap<>();

    static {
        OVERLAYS.put("phone", obj("id", "phone", "name", "刷手机", "icon", "📱", "dur", list(5, 25), "weight", 1.0,
                "deny", strings("sleeping", "nap", "night_awake", "class_am", "class_pm", "exercise", "club", "call"),
                "perHour", obj("dopamine", 0.20, "stress", -0.04),
                "gain", "多巴胺 +0.20/小时、压力 −0.04/小时"));
        OVERLAYS.put("novel", obj("id", "novel", "name", "看小说", "icon", "📖", "dur", list(10, 40), "weight", 0.65,
                "deny", strings("sleeping", "nap", "night_awake", "exercise", "hotspring", "call"),
                "perHour", obj("knowledge", 0.02, "stress", -0.05, "dopamine", 0.04),
                "gain", "知识 +0.02/小时、压力 −0.05/小时、多巴胺 +0.04/小时、分享欲 +1.4/小时", "share", 1.4));
        OVERLAYS.put("anime", obj("id", "anime", "name", "看动漫", "icon", "🎬", "dur", list(10, 35), "weight", 0.5,
                "allow", strings("breakfast", "lunch", "dinner", "class_am", "class_pm", "relax", "rest_sick", "internet"),
                "perHour", obj("dopamine", 0.16, "stress", -0.08),
                "gain", "多巴胺 +0.16/小时、压力 −0.08/小时、分享欲 +1.1/小时", "share", 1.1));
        OVERLAYS.put("tv", obj("id", "tv", "name", "看电视", "icon", "📺", "dur", list(10, 40), "weight", 0.45,
                "allow", strings("breakfast", "lunch", "dinner", "relax", "rest_sick"),
                "perHour", obj("dopamine", 0.14, "stress", -0.07),
                "gain", "多巴胺 +0.14/小时、压力 −0.07/小时、分享欲 +0.9/小时", "share", 0.9));
        OVERLAYS.put("music", obj("id", "music", "name", "听歌", "icon", "🎧", "dur", list(10, 40), "weight", 0.75,
                "deny", strings("sleeping", "nap", "night_awake", "class_am", "class_pm", "exercise", "club", "call"),
                "perHour", obj("dopamine", 0.06, "serotonin", 0.02, "stress", -0.03),
                "gain", "多巴胺 +0.06/小时、血清素 +0.02/小时、压力 −0.03/小时、分享欲 +0.5/小时", "share", 0.5));
    }

    public static boolean allowed(Map<String, Object> o, String actId) {
        if (o.get("allow") != null) return asArr(o.get("allow")).contains(actId);
        if (o.get("deny") != null) return !asArr(o.get("deny")).contains(actId);
        return true;
    }

    public static List<String> allowedIn(String actId) {
        List<String> out = new ArrayList<>();
        for (Map<String, Object> o : OVERLAYS.values()) if (allowed(o, actId)) out.add(str(o, "id", ""));
        return out;
    }

    public static Map<String, Object> choose(String actId, double mainMinutes, Rand.Source rng) {
        if (!(mainMinutes >= MIN_OVERLAY_MIN)) return null;
        List<Map<String, Object>> pool = new ArrayList<>();
        for (Map<String, Object> o : OVERLAYS.values()) if (allowed(o, actId)) pool.add(o);
        if (pool.isEmpty()) return null;
        double total = NONE_WEIGHT;
        for (Map<String, Object> o : pool) total += num(o, "weight", 0);
        double r = rng.next() * total;
        if (r < NONE_WEIGHT) return null;
        r -= NONE_WEIGHT;
        Map<String, Object> pick = null;
        for (Map<String, Object> o : pool) {
            r -= num(o, "weight", 0);
            if (r <= 0) { pick = o; break; }
        }
        if (pick == null) pick = pool.get(pool.size() - 1);
        List<Object> dur = asArr(pick.get("dur"));
        double lo = Math.min(toNum(dur.get(0), 0), mainMinutes);
        double hi = Math.min(toNum(dur.get(1), 0), mainMinutes);
        double minutes = round(lo + rng.next() * Math.max(0, hi - lo));
        minutes = Math.max(Math.min(mainMinutes, MIN_OVERLAY_MIN), Math.min(minutes, mainMinutes));
        return obj("id", pick.get("id"), "name", pick.get("name"), "icon", pick.get("icon"),
                "minutes", minutes, "perHour", pick.get("perHour"), "gain", pick.get("gain"),
                "share", pick.get("share") == null ? 0.0 : pick.get("share"));
    }

    public static Rand.Source rngFor(String dateKey, String actId, double fromMin) {
        return Rand.mulberry32(Rand.hashStr(dateKey + "|overlay|" + actId + "|" + Js.numStr(fromMin)));
    }

    public static void applyPerHour(Map<String, Object> body, Map<String, Object> overlay, double dtMin) {
        if (overlay == null || overlay.get("perHour") == null || !(dtMin > 0)) return;
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        double h = dtMin / 60;
        for (Map.Entry<String, Object> e : asMap(overlay.get("perHour")).entrySet()) {
            String k = e.getKey();
            double v = toNum(e.getValue(), 0);
            if (S.containsKey(k)) S.put(k, Math.max(0, Math.min(1.3, toNum(S.get(k), 0) + v * h)));
            else if (N.containsKey(k)) N.put(k, Math.max(0, Math.min(1, toNum(N.get(k), 0) + v * h)));
        }
    }
}