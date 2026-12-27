package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of physio-core.js */
public final class PhysioCore {
    public static final double LN2 = Math.log(2);
    public static final List<Map<String, Object>> SECRETIONS = new ArrayList<>();
    public static final Map<String, Map<String, Object>> SEC_META = new LinkedHashMap<>();

    static {
        addSec("ghrelin", "饥饿素", "胃", 45, "#f6a23c", "胃空了就分泌，催你去吃饭");
        addSec("insulin", "胰岛素", "胰岛", 25, "#6fc7ff", "进食后分泌，把血糖收进细胞和肝");
        addSec("adrenaline", "肾上腺素", "肾上腺", 15, "#ff5f6d", "受惊 / 紧张时飙升，心率跟着上去");
        addSec("cortisol", "皮质醇", "肾上腺", 300, "#c76bff", "慢性压力激素，消得慢");
        addSec("dopamine", "多巴胺", "脑", 40, "#7dff9b", "吃到好吃的、被夸、玩到就涨");
        addSec("serotonin", "血清素", "脑", 600, "#ffe066", "情绪基线，低了就低落");
        addSec("oxytocin", "催产素", "垂体", 120, "#ff9ecb", "被摸头、被陪、聊天就涨，让人黏人");
        addSec("endorphin", "内啡肽", "垂体", 60, "#9be6c8", "泡温泉、放松时的舒适与镇痛");
        addSec("melatonin", "褪黑素", "松果体", 120, "#8f9bff", "天黑了才分泌，催困");
        addSec("saliva", "唾液", "唾液腺", 14, "#a8e6ff", "越渴分泌越少，嘴里发干");
        addSec("sweat", "汗", "皮肤", 35, "#b7f0ff", "紧张、受惊、泡温泉时分泌");
        addSec("tears", "泪", "泪腺", 10, "#74b9ff", "又累又难过到顶就止不住");
    }

    private static void addSec(String key, String name, String organ, double halfLife, String color, String desc) {
        Map<String, Object> m = obj("key", key, "name", name, "organ", organ, "halfLife", halfLife, "color", color, "desc", desc);
        SECRETIONS.add(m);
        SEC_META.put(key, m);
    }

    public static double toward(double v, double target, double dt, double tau) {
        return v + (target - v) * (1 - Math.exp(-dt / Math.max(1e-6, tau)));
    }

    public static double tauOf(String secKey) {
        return num(SEC_META.get(secKey), "halfLife", 1) / LN2;
    }

    private static double clamp(double v, double a, double b) { return Math.max(a, Math.min(b, v)); }
    private static double clamp13(double v) { return clamp(v, 0, 1.3); }
    private static double S(Map<String, Object> body, String k) { return num(asMap(body.get("secretions")), k, 0); }
    private static void setS(Map<String, Object> body, String k, double v) { asMap(body.get("secretions")).put(k, v); }
    private static double N(Map<String, Object> body, String k) { return num(asMap(body.get("inner")), k, 0); }
    private static void setN(Map<String, Object> body, String k, double v) { asMap(body.get("inner")).put(k, v); }
    private static Map<String, Object> O(Map<String, Object> body, String k) { return asMap(asMap(body.get("organs")).get(k)); }

    public static Map<String, Object> createBody(Map<String, Object> opts) {
        if (opts == null) opts = new LinkedHashMap<>();
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("ghrelin", 0.32); s.put("insulin", 0.15); s.put("adrenaline", 0.15); s.put("cortisol", 0.25);
        s.put("dopamine", 0.55); s.put("serotonin", 0.55); s.put("oxytocin", 0.45); s.put("endorphin", 0.35);
        s.put("melatonin", 0.08); s.put("saliva", 0.70); s.put("sweat", 0.02); s.put("tears", 0.0);
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("id", opts.get("id") == null ? "npc" : opts.get("id"));
        b.put("seed", opts.get("seed") == null ? new LinkedHashMap<>() : new LinkedHashMap<>(asMap(opts.get("seed"))));
        b.put("clockMin", opts.get("clockMin") == null ? 8 * 60.0 : num(opts, "clockMin", 480));
        b.put("sleeping", false);
        b.put("organs", obj(
                "stomach", obj("fullness", 0.65),
                "liver", obj("glycogen", 0.60),
                "blood", obj("glucose", 0.55, "hydration", 0.72),
                "thyroid", obj("rate", 0.50),
                "heart", obj("rate", 68),
                "skin", obj("wet", 0.03)));
        b.put("inner", obj(
                "energy", 0.72, "fatigue", 0.28, "stress", 0.22, "threat", 0.08,
                "pain", 0.01, "social", 0.60, "sleepPressure", 0.22, "circ", 0.5,
                "knowledge", 0.10, "sleepDebt", 0.0, "sick", 0.0, "fever", 0.0));
        b.put("secretions", s);
        b.put("flags", new LinkedHashMap<>());
        b.put("log", new ArrayList<>());
        Map<String, Object> seed = asMap(b.get("seed"));
        Map<String, Object> inner = asMap(b.get("inner"));
        for (Map.Entry<String, Object> e : seed.entrySet()) {
            String k = e.getKey();
            double v = toNum(e.getValue(), 0);
            if (s.containsKey(k)) s.put(k, clamp(v, 0, 1.3));
            else if (inner.containsKey(k)) inner.put(k, clamp(v, 0, 1));
            else if ("fullness".equals(k)) O(b, "stomach").put("fullness", clamp(v, 0, 1));
        }
        return b;
    }

    public static String clockString(double clockMin) {
        return Js.clockString(clockMin);
    }

    public static void pushLog(Map<String, Object> b, String text, String level) {
        List<Object> log = asArr(b.get("log"));
        log.add(obj("t", b.get("clockMin"), "text", text, "level", level == null ? "info" : level));
        if (log.size() > 80) log.subList(0, log.size() - 80).clear();
    }

    public static void once(Map<String, Object> b, String key, double gapMin, Runnable fn) {
        String fk = "once:" + key;
        Map<String, Object> flags = asMap(b.get("flags"));
        double clock = num(b, "clockMin", 0);
        Object lastObj = flags.get(fk);
        if (lastObj == null || clock - toNum(lastObj, 0) >= gapMin || clock < toNum(lastObj, 0)) {
            flags.put(fk, clock);
            fn.run();
        }
    }

    public static void tickBody(Map<String, Object> b, double dtMin) {
        if (!(dtMin > 0)) return;
        Map<String, Object> O = asMap(b.get("organs"));
        Map<String, Object> N = asMap(b.get("inner"));
        Map<String, Object> S = asMap(b.get("secretions"));
        Map<String, Object> stomach = asMap(O.get("stomach"));
        Map<String, Object> liver = asMap(O.get("liver"));
        Map<String, Object> blood = asMap(O.get("blood"));
        Map<String, Object> thyroid = asMap(O.get("thyroid"));
        Map<String, Object> heart = asMap(O.get("heart"));
        Map<String, Object> skin = asMap(O.get("skin"));

        double sick = clamp(num(N, "sick", 0), 0, 1);
        double fever = clamp(num(N, "fever", 0), 0, 1);
        b.put("clockMin", num(b, "clockMin", 0) + dtMin);
        double hour = (num(b, "clockMin", 0) % 1440) / 60;
        boolean night = hour >= 23 || hour < 6;
        N.put("circ", clamp(0.5 + 0.5 * Math.cos(((hour - 14) / 24) * Math.PI * 2), 0, 1));
        boolean sleeping = bool(b, "sleeping");

        if (sleeping) {
            N.put("sleepPressure", clamp(num(N, "sleepPressure", 0) - dtMin / 300, 0, 1));
            N.put("energy", toward(num(N, "energy", 0), clamp(0.95 - 0.14 * sick, 0, 1), dtMin, 60));
            N.put("fatigue", toward(num(N, "fatigue", 0), clamp(0.10 + 0.10 * sick, 0, 1), dtMin, 60));
            N.put("stress", toward(num(N, "stress", 0), 0.14, dtMin, 100));
            N.put("threat", toward(num(N, "threat", 0), 0.05, dtMin, 40));
            N.put("sleepDebt", toward(num(N, "sleepDebt", 0), 0, dtMin, 240));
            double wakeHour = b.get("wakeHour") == null ? 6 : num(b, "wakeHour", 6);
            double sp = num(N, "sleepPressure", 0);
            if (hour >= wakeHour && (sp <= 0.08 || (hour < wakeHour + 3 && sp < 0.32))) {
                b.put("sleeping", false);
                pushLog(b, "☀️ 睡醒了：精力回满，睡眠压力清空", "good");
            }
        } else {
            double debt = num(N, "sleepDebt", 0);
            N.put("sleepPressure", clamp(num(N, "sleepPressure", 0) + (dtMin / 1080) * (night ? 1.25 : 0.85) * (1 + 0.55 * debt + 0.30 * sick), 0, 1));
            double energyTarget = clamp(0.82 - num(N, "sleepPressure", 0) * 0.42 - num(N, "fatigue", 0) * 0.2 - 0.16 * debt - 0.14 * sick + num(stomach, "fullness", 0) * 0.06, 0, 1);
            N.put("energy", toward(num(N, "energy", 0), energyTarget, dtMin, 120));
            double fatigueTarget = clamp(0.12 + num(N, "sleepPressure", 0) * 0.62 + (num(N, "energy", 0) < 0.35 ? 0.18 : 0) + 0.14 * debt + 0.16 * sick, 0, 1);
            N.put("fatigue", toward(num(N, "fatigue", 0), fatigueTarget, dtMin, 120));
            N.put("sleepDebt", toward(debt, 0, dtMin, 420));
        }

        double burn = 0.5 + num(thyroid, "rate", 0);
        stomach.put("fullness", clamp(num(stomach, "fullness", 0) - (dtMin / 230) * burn * (bool(b, "sleeping") ? 0.5 : 1) * (1 - 0.18 * sick), 0, 1));
        double ghrelinTarget = clamp((0.06 + Math.pow(1 - num(stomach, "fullness", 0), 1.45)) * (1 - 0.22 * sick), 0, 1);
        S.put("ghrelin", toward(num(S, "ghrelin", 0), ghrelinTarget, dtMin, tauOf("ghrelin")));

        double absorb = (dtMin / 60) * 0.035 * num(stomach, "fullness", 0);
        double clear = (dtMin / 60) * num(S, "insulin", 0) * Math.max(0, num(blood, "glucose", 0) - 0.42) * 0.55;
        blood.put("glucose", clamp(num(blood, "glucose", 0) + absorb - clear, 0, 1.2));
        if (num(blood, "glucose", 0) < 0.40 && num(liver, "glycogen", 0) > 0.01) {
            double rel = Math.min(num(liver, "glycogen", 0), (dtMin / 60) * 0.14);
            liver.put("glycogen", clamp(num(liver, "glycogen", 0) - rel, 0, 1));
            blood.put("glucose", clamp(num(blood, "glucose", 0) + rel * 0.9, 0, 1.2));
        } else if (num(blood, "glucose", 0) > 0.62) {
            liver.put("glycogen", clamp(num(liver, "glycogen", 0) + (dtMin / 60) * 0.06, 0, 1));
        }
        S.put("insulin", toward(num(S, "insulin", 0), clamp(0.12 + Math.max(0, num(blood, "glucose", 0) - 0.5) * 1.9, 0, 1), dtMin, tauOf("insulin")));

        blood.put("hydration", clamp(num(blood, "hydration", 0) - (dtMin / (bool(b, "sleeping") ? 1900 : 950)) * (1 + 0.7 * fever), 0, 1));
        double thirst = clamp(1 - num(blood, "hydration", 0), 0, 1);
        S.put("saliva", toward(num(S, "saliva", 0), clamp(0.82 - thirst * 0.78, 0, 1), dtMin, tauOf("saliva")));
        double hunger = clamp(0.55 * (1 - num(stomach, "fullness", 0)) + 0.5 * num(S, "ghrelin", 0), 0, 1);

        double stressTarget = clamp(0.15 + num(N, "sleepPressure", 0) * 0.16 + thirst * 0.12 + Math.max(0, hunger - 0.6) * 0.3
                + (num(N, "social", 0) < 0.3 ? (0.3 - num(N, "social", 0)) * 0.4 : 0) + (num(blood, "glucose", 0) < 0.36 ? 0.10 : 0)
                + num(N, "sleepDebt", 0) * 0.06 + sick * 0.07 + fever * 0.05, 0, 1);
        N.put("stress", toward(num(N, "stress", 0), stressTarget, dtMin, 150));
        N.put("threat", toward(num(N, "threat", 0), 0.07, dtMin, 50));
        N.put("pain", toward(num(N, "pain", 0), 0.01, dtMin, 90));

        if (!bool(b, "sleeping")) N.put("social", clamp(num(N, "social", 0) - (dtMin / 2880) * (night ? 0.5 : 1), 0, 1));

        S.put("adrenaline", toward(num(S, "adrenaline", 0), clamp(0.15 + num(N, "threat", 0) * 0.8 + num(N, "stress", 0) * 0.22 + num(N, "pain", 0) * 0.5, 0, 1), dtMin, tauOf("adrenaline")));
        S.put("cortisol", toward(num(S, "cortisol", 0), clamp(0.18 + num(N, "stress", 0) * 0.55 + num(N, "threat", 0) * 0.22 + num(N, "pain", 0) * 0.2 + (num(N, "energy", 0) < 0.3 ? 0.06 : 0) + sick * 0.05, 0, 1), dtMin, tauOf("cortisol")));
        S.put("dopamine", toward(num(S, "dopamine", 0), clamp(0.42 + (0.5 - num(N, "stress", 0)) * 0.12 + num(stomach, "fullness", 0) * 0.08, 0, 1), dtMin, tauOf("dopamine")));
        S.put("serotonin", toward(num(S, "serotonin", 0), clamp(0.50 + (0.5 - num(N, "stress", 0)) * 0.22 + (num(N, "social", 0) - 0.5) * 0.18 + (night ? -0.04 : 0.03), 0, 1), dtMin, tauOf("serotonin")));
        S.put("oxytocin", toward(num(S, "oxytocin", 0), clamp(0.40 + Math.max(0, num(N, "social", 0) - 0.35) * 0.5, 0, 1), dtMin, tauOf("oxytocin")));
        S.put("endorphin", toward(num(S, "endorphin", 0), clamp(0.30 + (0.5 - num(N, "stress", 0)) * 0.22, 0, 1), dtMin, tauOf("endorphin")));

        S.put("melatonin", toward(num(S, "melatonin", 0), (night || bool(b, "sleeping")) ? 0.80 : 0.04, dtMin, bool(b, "sleeping") ? 40 : tauOf("melatonin")));

        double sweatTarget = clamp(0.03 + Math.max(0, num(N, "stress", 0) - 0.45) * 0.9 + Math.max(0, num(S, "adrenaline", 0) - 0.5) * 0.4, 0, 1);
        S.put("sweat", toward(num(S, "sweat", 0), sweatTarget, dtMin, tauOf("sweat")));
        skin.put("wet", num(S, "sweat", 0));
        double cryTarget = (num(N, "stress", 0) > 0.72 && num(S, "serotonin", 0) < 0.36) ? clamp(0.5 + (num(N, "stress", 0) - 0.72) * 1.5, 0, 1) : 0;
        S.put("tears", toward(num(S, "tears", 0), cryTarget, dtMin, tauOf("tears")));

        thyroid.put("rate", toward(num(thyroid, "rate", 0), clamp(0.5 + (num(S, "adrenaline", 0) - 0.2) * 0.12, 0.35, 0.70), dtMin, 300));
        double hrTarget = clamp(66 + num(S, "adrenaline", 0) * 55 + num(S, "cortisol", 0) * 10 + num(N, "stress", 0) * 10 + fever * 15 - (bool(b, "sleeping") ? 12 : 0), 48, 150);
        heart.put("rate", toward(num(heart, "rate", 68), hrTarget, dtMin, 4));

        if (!bool(b, "sleeping")) {
            if (hunger >= 0.66) once(b, "hungry", 180, () -> pushLog(b, "🟠 胃空了：饥饿素上升，肚子咕咕叫", "warn"));
            if (hunger >= 0.90) once(b, "starve", 120, () -> pushLog(b, "🔴 饿过头了：血糖偏低、开始冒虚汗", "bad"));
            if (thirst >= 0.55) once(b, "thirsty", 180, () -> pushLog(b, "🟠 口渴：唾液分泌变少，嘴巴发干", "warn"));
            if (num(S, "melatonin", 0) >= 0.45 && num(N, "sleepPressure", 0) >= 0.62) once(b, "sleepy", 240, () -> pushLog(b, "🟣 褪黑素上来了：困", "info"));
            if (num(S, "tears", 0) >= 0.35) once(b, "cry", 120, () -> pushLog(b, "💧 又累又难过到顶：泪腺止不住，哭了", "bad"));
            if (num(blood, "glucose", 0) < 0.34) once(b, "hypo", 120, () -> pushLog(b, "⚠️ 低血糖：心慌、手抖、烦躁", "bad"));
        }
    }

    public static String applyStimulus(Map<String, Object> b, String kind) {
        Map<String, Object> O = asMap(b.get("organs"));
        Map<String, Object> N = asMap(b.get("inner"));
        Map<String, Object> S = asMap(b.get("secretions"));
        Map<String, Object> stomach = asMap(O.get("stomach"));
        Map<String, Object> blood = asMap(O.get("blood"));
        switch (kind == null ? "" : kind) {
            case "eat":
                stomach.put("fullness", clamp(num(stomach, "fullness", 0) + 0.80, 0, 1));
                blood.put("glucose", clamp(num(blood, "glucose", 0) + 0.16, 0, 1.2));
                S.put("insulin", clamp(num(S, "insulin", 0) + 0.28, 0, 1.3));
                S.put("ghrelin", clamp(num(S, "ghrelin", 0) - 0.45, 0, 1));
                S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.10, 0, 1.3));
                S.put("saliva", clamp(num(S, "saliva", 0) + 0.12, 0, 1.2));
                N.put("stress", clamp(num(N, "stress", 0) - 0.08, 0, 1));
                pushLog(b, "🍜 进食：胃被填满，血糖上升，胰岛素开始分泌", "good");
                return "🍜 吃了一碗面";
            case "snack":
                blood.put("glucose", clamp(num(blood, "glucose", 0) + 0.22, 0, 1.2));
                S.put("insulin", clamp(num(S, "insulin", 0) + 0.30, 0, 1.3));
                S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.22, 0, 1.3));
                S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.05, 0, 1.3));
                pushLog(b, "🍰 吃了甜点：血糖和胰岛素一起冲上去，多巴胺 +", "good");
                return "🍰 吃了块点心";
            case "water":
                blood.put("hydration", clamp(num(blood, "hydration", 0) + 0.45, 0, 1));
                S.put("saliva", clamp(num(S, "saliva", 0) + 0.25, 0, 1.2));
                pushLog(b, "💧 喝了水：血容量回升，唾液腺重新开工", "good");
                return "💧 喝了一杯水";
            case "comfort":
                S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.30, 0, 1.3));
                S.put("cortisol", clamp(num(S, "cortisol", 0) - 0.25, 0, 1));
                S.put("serotonin", clamp(num(S, "serotonin", 0) + 0.08, 0, 1.3));
                S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.05, 0, 1.3));
                N.put("stress", clamp(num(N, "stress", 0) - 0.30, 0, 1));
                N.put("threat", clamp(num(N, "threat", 0) - 0.20, 0, 1));
                pushLog(b, "🤚 被摸了摸头：催产素上来，皮质醇往下掉", "good");
                return "🤚 被摸了摸头";
            case "play":
                S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.28, 0, 1.3));
                S.put("endorphin", clamp(num(S, "endorphin", 0) + 0.22, 0, 1.3));
                S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.16, 0, 1.3));
                N.put("social", clamp(num(N, "social", 0) + 0.35, 0, 1));
                N.put("stress", clamp(num(N, "stress", 0) - 0.08, 0, 1));
                N.put("energy", clamp(num(N, "energy", 0) - 0.05, 0, 1));
                pushLog(b, "🎾 玩了一会儿：内啡肽和多巴胺都涨了", "good");
                return "🎾 玩了一会儿";
            case "scare":
                N.put("threat", clamp(num(N, "threat", 0) + 0.65, 0, 1.5));
                S.put("adrenaline", clamp(num(S, "adrenaline", 0) + 0.60, 0, 1.5));
                S.put("cortisol", clamp(num(S, "cortisol", 0) + 0.15, 0, 1.3));
                N.put("stress", clamp(num(N, "stress", 0) + 0.30, 0, 1.2));
                S.put("tears", clamp(num(S, "tears", 0) + 0.10, 0, 1.2));
                pushLog(b, "⚡ 被吓了一跳：肾上腺素飙升，心跳加快", "warn");
                return "⚡ 被吓了一跳";
            case "hotspring":
                S.put("endorphin", clamp(num(S, "endorphin", 0) + 0.35, 0, 1.3));
                S.put("cortisol", clamp(num(S, "cortisol", 0) - 0.30, 0, 1));
                N.put("stress", clamp(num(N, "stress", 0) - 0.35, 0, 1));
                S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.20, 0, 1.3));
                S.put("sweat", clamp(num(S, "sweat", 0) + 0.45, 0, 1.2));
                S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.10, 0, 1.3));
                pushLog(b, "♨️ 泡了温泉：内啡肽上来，皮质醇被压下去，出了一身汗", "good");
                return "♨️ 泡了温泉";
            case "sleep":
                if (!bool(b, "sleeping")) { b.put("sleeping", true); pushLog(b, "😴 躺下了：开始睡觉", "info"); }
                return "😴 躺下睡觉";
            case "wake":
                b.put("sleeping", false);
                pushLog(b, "⏰ 被叫醒了", "info");
                return "⏰ 醒来";
            default:
                return "";
        }
    }

    public static Map<String, Object> derive(Map<String, Object> b) {
        Map<String, Object> O = asMap(b.get("organs"));
        Map<String, Object> N = asMap(b.get("inner"));
        Map<String, Object> S = asMap(b.get("secretions"));
        double hunger = clamp(0.55 * (1 - num(asMap(O.get("stomach")), "fullness", 0)) + 0.50 * num(S, "ghrelin", 0), 0, 1);
        double thirst = clamp(1 - num(asMap(O.get("blood")), "hydration", 0), 0, 1);
        double sleepiness = clamp(num(N, "sleepPressure", 0) * 0.72 + num(S, "melatonin", 0) * 0.38, 0, 1);
        double stress = clamp(num(N, "stress", 0), 0, 1);
        double socialNeed = clamp(1 - num(N, "social", 0), 0, 1);
        double energy = clamp(num(N, "energy", 0), 0, 1);
        double knowledge = clamp(num(N, "knowledge", 0), 0, 1);
        double mood = clamp(0.5 + 0.22 * (num(S, "dopamine", 0) - 0.5) + 0.20 * (num(S, "serotonin", 0) - 0.5)
                + 0.14 * (num(S, "oxytocin", 0) - 0.45) - 0.25 * (num(S, "cortisol", 0) - 0.25), 0, 1);
        String moodLabel = "平静";
        if (mood >= 0.72) moodLabel = "开心";
        else if (mood >= 0.60) moodLabel = "不错";
        else if (mood >= 0.44) moodLabel = "平静";
        else if (mood >= 0.32) moodLabel = "有点低落";
        else moodLabel = "低落";
        if (num(S, "tears", 0) > 0.30) moodLabel = "在哭";
        else if (sleepiness > 0.72) moodLabel = "困倦";
        else if (stress > 0.62) moodLabel = "烦躁";
        else if (hunger > 0.62) moodLabel = "饿得慌";
        if (num(N, "fever", 0) >= 0.45) moodLabel = "发烧难受";
        else if (num(N, "sick", 0) >= 0.52) moodLabel = "感冒难受";
        double hour = (num(b, "clockMin", 0) % 1440) / 60;
        return obj("hunger", hunger, "thirst", thirst, "sleepiness", sleepiness, "stress", stress,
                "socialNeed", socialNeed, "energy", energy, "mood", mood, "moodLabel", moodLabel,
                "knowledge", knowledge, "sick", clamp(num(N, "sick", 0), 0, 1), "fever", clamp(num(N, "fever", 0), 0, 1),
                "sleepPressure", num(N, "sleepPressure", 0), "heartRate", round(num(asMap(O.get("heart")), "rate", 0)),
                "clock", clockString(num(b, "clockMin", 0)), "night", hour >= 23 || hour < 6, "sleeping", bool(b, "sleeping"));
    }

    private static String sayRnd(String... arr) {
        return arr[(int) Math.floor(Rand.next() * arr.length)];
    }

    public static String speak(Map<String, Object> b) {
        if (bool(b, "sleeping")) return null;
        Map<String, Object> d = derive(b);
        Map<String, Object> S = asMap(b.get("secretions"));
        if (num(S, "tears", 0) > 0.30) return sayRnd("呜……有点绷不住了……", "……别看我，我只是有点累。");
        if (num(d, "hunger", 0) > 0.72) return sayRnd("好饿……肚子一直在咕咕叫。", "胃里空空的，走路都没力气……");
        if (num(d, "sleepiness", 0) > 0.72) return sayRnd("困死了，眼皮好沉……", "哈啊——（打了个大哈欠）");
        if (num(d, "stress", 0) > 0.60) return sayRnd("心里乱糟糟的，想找个地方静一静。", "总觉得心里悬着点什么……");
        if (num(d, "thirst", 0) > 0.55) return sayRnd("嘴巴好干，得喝口水了。", "嗓子冒烟了……");
        if (num(S, "dopamine", 0) > 0.68) return sayRnd("感觉今天做什么都带劲！", "心情不错，想四处逛逛～");
        if (num(S, "oxytocin", 0) > 0.68) return sayRnd("今天有人陪着，心里暖暖的～", "和大家在一起真好。");
        if (num(S, "cortisol", 0) > 0.55) return sayRnd("最近好像一直绷着，慢慢缓一缓吧。", "肩膀好紧，得放松一下。");
        if (num(S, "serotonin", 0) < 0.34) return sayRnd("今天说不上来为什么有点提不起劲……", "唉……有点丧。");
        return null;
    }

    public static Map<String, Object> summarize(Map<String, Object> b) {
        Map<String, Object> d = derive(b);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", b.get("id"));
        out.putAll(d);
        List<Object> organs = new ArrayList<>();
        for (Map<String, Object> o : organSpecs(b)) {
            Map<String, Object> m = new LinkedHashMap<>(o);
            m.put("value", roundTo(clamp(toNum(o.get("value"), 0), 0, 1), 3));
            organs.add(m);
        }
        out.put("organs", organs);
        List<Object> secs = new ArrayList<>();
        for (Map<String, Object> m : SECRETIONS) {
            Map<String, Object> sm = obj("key", m.get("key"), "name", m.get("name"), "organ", m.get("organ"),
                    "color", m.get("color"), "desc", m.get("desc"));
            sm.put("value", roundTo(clamp(toNum(asMap(b.get("secretions")).get(str(m, "key", "")), 0), 0, 1.2), 3));
            secs.add(sm);
        }
        out.put("secretions", secs);
        List<Object> log = asArr(b.get("log"));
        List<Object> logs = new ArrayList<>();
        for (int i = log.size() - 1; i >= Math.max(0, log.size() - 28); i--) {
            Map<String, Object> e = asMap(log.get(i));
            logs.add(obj("time", clockString(num(e, "t", 0)), "text", e.get("text"), "level", e.get("level")));
        }
        out.put("log", logs);
        return out;
    }

    public static double roundTo(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }

    private static List<Map<String, Object>> organSpecs(Map<String, Object> b) {
        Map<String, Object> S = asMap(b.get("secretions"));
        Map<String, Object> O = asMap(b.get("organs"));
        Map<String, Object> stomach = asMap(O.get("stomach"));
        Map<String, Object> blood = asMap(O.get("blood"));
        Map<String, Object> liver = asMap(O.get("liver"));
        Map<String, Object> thyroid = asMap(O.get("thyroid"));
        Map<String, Object> heart = asMap(O.get("heart"));
        java.util.function.DoubleFunction<String> n = v -> round(clamp(v, 0, 1) * 100) + "%";
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(obj("key", "stomach", "name", "胃", "state", "饱腹 " + n.apply(num(stomach, "fullness", 0)), "value", num(stomach, "fullness", 0), "secretes", strings("ghrelin")));
        out.add(obj("key", "blood", "name", "血液", "state", "血糖 " + n.apply(num(blood, "glucose", 0)) + " · 水合 " + n.apply(num(blood, "hydration", 0)), "value", num(blood, "glucose", 0), "secretes", strings()));
        out.add(obj("key", "liver", "name", "肝", "state", "糖原 " + n.apply(num(liver, "glycogen", 0)), "value", num(liver, "glycogen", 0), "secretes", strings()));
        out.add(obj("key", "pancreas", "name", "胰腺", "state", "胰岛素 " + n.apply(num(S, "insulin", 0)), "value", num(S, "insulin", 0), "secretes", strings("insulin")));
        double adr = num(S, "adrenaline", 0) * 0.55 + num(S, "cortisol", 0) * 0.45;
        out.add(obj("key", "adrenal", "name", "肾上腺", "state", "应激 " + n.apply(adr), "value", adr, "secretes", strings("adrenaline", "cortisol")));
        out.add(obj("key", "thyroid", "name", "甲状腺", "state", "代谢 ×" + Js.toFixed(0.5 + num(thyroid, "rate", 0), 2), "value", num(thyroid, "rate", 0), "secretes", strings()));
        out.add(obj("key", "brain", "name", "脑", "state", "多巴胺 " + n.apply(num(S, "dopamine", 0)) + " · 血清素 " + n.apply(num(S, "serotonin", 0)), "value", num(S, "dopamine", 0), "secretes", strings("dopamine", "serotonin")));
        out.add(obj("key", "pituitary", "name", "垂体", "state", "催产素 " + n.apply(num(S, "oxytocin", 0)) + " · 内啡肽 " + n.apply(num(S, "endorphin", 0)), "value", (num(S, "oxytocin", 0) + num(S, "endorphin", 0)) / 2, "secretes", strings("oxytocin", "endorphin")));
        out.add(obj("key", "pineal", "name", "松果体", "state", "褪黑素 " + n.apply(num(S, "melatonin", 0)), "value", num(S, "melatonin", 0), "secretes", strings("melatonin")));
        out.add(obj("key", "heart", "name", "心脏", "state", round(num(heart, "rate", 0)) + " bpm", "value", clamp((num(heart, "rate", 0) - 45) / 100, 0, 1), "secretes", strings()));
        out.add(obj("key", "salivary", "name", "唾液腺", "state", "唾液 " + n.apply(num(S, "saliva", 0)), "value", num(S, "saliva", 0), "secretes", strings("saliva")));
        out.add(obj("key", "skin", "name", "皮肤", "state", "出汗 " + n.apply(num(S, "sweat", 0)), "value", num(S, "sweat", 0), "secretes", strings("sweat")));
        out.add(obj("key", "lacrimal", "name", "泪腺", "state", "泪 " + n.apply(num(S, "tears", 0)), "value", num(S, "tears", 0), "secretes", strings("tears")));
        return out;
    }
}