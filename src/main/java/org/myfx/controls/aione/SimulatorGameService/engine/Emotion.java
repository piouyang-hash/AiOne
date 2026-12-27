package org.myfx.controls.aione.SimulatorGameService.engine;

import java.util.*;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of emotion.js */
public final class Emotion {
    private static final double CHAT_CEIL = 1.10;
    /** 陪伴余温每分钟衰减量：满值约 40 分钟心智时间归零，用来表达用户离开后的自然过渡。 */
    private static final double TOGETHERNESS_DECAY_PER_MIN = 0.025;

    public static Map<String, Object> createEmotion() {
        return obj("valence", 0.58, "arousal", 0.30, "loneliness", 0.15, "security", 0.62,
                "dejection", 0.0, "anticipation", 0.10, "irritation", 0.0, "boredom", 0.10,
                "togetherness", 0.0);
    }

    private static void bumpTogetherness(Map<String, Object> e, double k, double rate) {
        double cur = num(e, "togetherness", 0);
        double add = (1 - cur) * rate * Math.max(0.5, k);
        e.put("togetherness", clamp(cur + add, 0, 1));
    }

    private static double toward(double v, double target, double dt, double tau) {
        return v + (target - v) * (1 - Math.exp(-dt / Math.max(1e-6, tau)));
    }

    public static void tickEmotion(Map<String, Object> e, Map<String, Object> body, double dtMin, Map<String, Object> ctx) {
        if (ctx == null) ctx = new LinkedHashMap<>();
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        boolean sleeping = bool(ctx, "sleeping");
        double stim = clamp(ctx.get("stimulation") == null ? 0.5 : toNum(ctx.get("stimulation"), 0.5), 0, 1);
        if (e.get("boredom") == null) e.put("boredom", 0.10);
        e.put("togetherness", clamp(num(e, "togetherness", 0) - TOGETHERNESS_DECAY_PER_MIN * dtMin, 0, 1));

        if (sleeping) {
            e.put("boredom", toward(num(e, "boredom", 0), 0, dtMin, 30));
        } else {
            double boredTarget = clamp(0.82 - 0.78 * stim, 0.04, 0.85);
            e.put("boredom", toward(num(e, "boredom", 0), boredTarget, dtMin, boredTarget > num(e, "boredom", 0) ? 25 : 14));
        }
        e.put("loneliness", toward(num(e, "loneliness", 0), 0.95, dtMin, sleeping ? 480 : 200));

        double dejTarget = 0, dejTau = sleeping ? 480 : 110;
        double irrTarget = 0, irrTau = sleeping ? 480 : 220;
        double securityTarget = 0.62, securityTau = sleeping ? 900 : 540;
        double win = Math.max(1, toNum(ctx.get("waitWindowMin"), 0) == 0 ? 45 : toNum(ctx.get("waitWindowMin"), 45));

        if (!sleeping && bool(ctx, "awaitingReply")) {
            double prog = clamp(toNum(ctx.get("waitingMin"), 0) / win, 0, 1);
            e.put("anticipation", toward(num(e, "anticipation", 0), 0.80 - 0.45 * prog, dtMin, 6));
            dejTarget = Math.max(num(e, "dejection", 0), 0.32 * prog);
            dejTau = 8;
            securityTarget = 0.62 - 0.16 * prog;
            securityTau = 90;
        } else if (!sleeping && ctx.get("silenceMin") != null && toNum(ctx.get("silenceMin"), 0) > 0) {
            double over = Math.max(0, toNum(ctx.get("silenceMin"), 0) - win);
            dejTarget = clamp(0.42 + (over / 180) * 0.38, 0, 0.82);
            dejTau = 100;
            irrTarget = clamp((over / 300) * 0.35, 0, 0.35);
            irrTau = 180;
            e.put("anticipation", toward(num(e, "anticipation", 0), 0.05, dtMin, 25));
            securityTarget = 0.62 - 0.22 * clamp(over / 300, 0, 1);
            securityTau = 240;
        } else {
            e.put("anticipation", toward(num(e, "anticipation", 0), 0.06, dtMin, 25));
        }
        double sick = clamp(ctx.get("sick") == null ? 0 : toNum(ctx.get("sick"), 0), 0, 1);
        if (sick > 0) {
            dejTarget = Math.max(dejTarget, 0.09 * sick);
            irrTarget = Math.max(irrTarget, 0.14 * sick);
            securityTarget = securityTarget - 0.07 * sick;
        }
        e.put("dejection", toward(num(e, "dejection", 0), dejTarget, dtMin, dejTau));
        e.put("irritation", toward(num(e, "irritation", 0), irrTarget, dtMin, irrTau));
        e.put("security", toward(num(e, "security", 0), securityTarget, dtMin, securityTau));

        double arousalTarget = clamp(0.20 + num(S, "adrenaline", 0) * 0.42 + num(N, "stress", 0) * 0.15 + num(e, "anticipation", 0) * 0.25
                + num(e, "irritation", 0) * 0.15 + num(e, "dejection", 0) * 0.08 + sick * 0.05, 0, 1);
        e.put("arousal", toward(num(e, "arousal", 0), arousalTarget, dtMin, 6));

        double valenceTarget = clamp(0.50 + 0.16 * (num(S, "dopamine", 0) - 0.5) + 0.12 * (num(S, "serotonin", 0) - 0.5)
                + 0.12 * (num(S, "oxytocin", 0) - 0.45) - 0.22 * (num(S, "cortisol", 0) - 0.25) - 0.32 * num(e, "dejection", 0)
                - 0.14 * num(e, "loneliness", 0) + 0.10 * (num(e, "security", 0) - 0.5) - 0.18 * num(e, "irritation", 0)
                - 0.12 * num(e, "boredom", 0) - 0.12 * sick, 0, 1);
        e.put("valence", toward(num(e, "valence", 0), valenceTarget, dtMin, 20));
    }

    private static double chatScale(Map<String, Object> opts) {
        double n = Math.max(1, opts == null ? 1 : (toNum(opts.get("chatCount"), 0) == 0 ? 1 : toNum(opts.get("chatCount"), 1)));
        return Math.max(0.2, 1 / (1 + 0.3 * (n - 1)));
    }

    private static String f2(double v) { return Js.toFixed(v, 2); }

    public static String appraiseUserMessage(Map<String, Object> e, Map<String, Object> body, Map<String, Object> opts) {
        if (opts == null) opts = new LinkedHashMap<>();
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        double n = Math.max(1, toNum(opts.get("chatCount"), 0) == 0 ? 1 : toNum(opts.get("chatCount"), 1));
        double k = chatScale(opts);
        String tone = str(opts, "tone", "");
        if ("neg".equals(tone)) {
            bumpTogetherness(e, k, 0.40);
            e.put("loneliness", num(e, "loneliness", 0) * 0.25);
            if (e.get("boredom") != null) e.put("boredom", num(e, "boredom", 0) * 0.4);
            String causeLabel = str(opts, "causeLabel", "");
            return "用户来消息了" + (causeLabel.isEmpty() ? "" : "（" + causeLabel + "）")
                    + "，但话不好听：孤独降下来了，没被哄好（不加开心/催产素/安全感，委屈小脾气也不消）";
        }
        bumpTogetherness(e, k, 0.55);
        e.put("loneliness", num(e, "loneliness", 0) * 0.25);
        e.put("dejection", num(e, "dejection", 0) * 0.30);
        e.put("irritation", num(e, "irritation", 0) * 0.50);
        if (e.get("boredom") != null) e.put("boredom", num(e, "boredom", 0) * 0.25);
        e.put("security", clamp(num(e, "security", 0) + 0.10 * Math.max(0.5, k), 0, 1));
        e.put("anticipation", 0.10);
        S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.22 * k, 0, CHAT_CEIL));
        S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.15 * k, 0, CHAT_CEIL));
        S.put("serotonin", clamp(num(S, "serotonin", 0) + 0.02 * k, 0, 1.3));
        N.put("stress", clamp(num(N, "stress", 0) - 0.10, 0, 1));
        N.put("social", clamp(num(N, "social", 0) + 0.30 * Math.max(0.4, k), 0, 1));
        String note = n > 1 ? "（连续聊天第 " + Js.numStr(n) + " 条，开心加成 ×" + f2(k) + "，聊久了会递减）" : "";
        return "用户来搭话了：孤独骤降，无聊消散，催产素+" + f2(0.22 * k) + "，多巴胺+" + f2(0.15 * k)
                + "，安全感+" + f2(0.10 * Math.max(0.5, k)) + note;
    }

    public static String appraiseBotSpoke(Map<String, Object> e, Map<String, Object> body) {
        e.put("anticipation", 0.85);
        Map<String, Object> S = asMap(body.get("secretions"));
        S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.04, 0, 1.3));
        return "把话发出去了，开始期待对方的回复";
    }

    public static String appraiseIgnored(Map<String, Object> e, Map<String, Object> body) {
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        e.put("dejection", clamp(num(e, "dejection", 0) + 0.18, 0, 1));
        e.put("security", clamp(num(e, "security", 0) - 0.10, 0, 1));
        e.put("irritation", clamp(num(e, "irritation", 0) + 0.12, 0, 1));
        e.put("anticipation", 0.02);
        S.put("oxytocin", clamp(num(S, "oxytocin", 0) - 0.05, 0, 1));
        S.put("cortisol", clamp(num(S, "cortisol", 0) + 0.04, 0, 1.3));
        N.put("stress", clamp(num(N, "stress", 0) + 0.05, 0, 1));
        return "等待窗口到点还是没回：委屈又沉了一点（+0.18），安全感−0.10，小脾气+0.12，期待落空";
    }

    public static String appraiseUserReplied(Map<String, Object> e, Map<String, Object> body, Map<String, Object> opts) {
        if (opts == null) opts = new LinkedHashMap<>();
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        double waited = Math.max(0, toNum(opts.get("waitedMin"), 0));
        String tone = str(opts, "tone", "");
        String causeLabel = str(opts, "causeLabel", "");
        double k = chatScale(opts);
        double n = Math.max(1, toNum(opts.get("chatCount"), 0) == 0 ? 1 : toNum(opts.get("chatCount"), 1));
        if ("neg".equals(tone)) {
            bumpTogetherness(e, k, 0.40);
            e.put("loneliness", num(e, "loneliness", 0) * 0.25);
            if (e.get("boredom") != null) e.put("boredom", num(e, "boredom", 0) * 0.4);
            String wnote = waited > 0 ? "（让人等了 " + round(waited) + " 分钟）" : "";
            return "等到了回复" + wnote + "，但" + (causeLabel.isEmpty() ? "语气不好" : "是" + causeLabel) + "：委屈没消，也没觉得安心";
        }
        bumpTogetherness(e, k, 0.60);
        e.put("dejection", num(e, "dejection", 0) * 0.20);
        e.put("irritation", num(e, "irritation", 0) * 0.30);
        e.put("loneliness", num(e, "loneliness", 0) * 0.25);
        if (e.get("boredom") != null) e.put("boredom", num(e, "boredom", 0) * 0.25);
        e.put("security", clamp(num(e, "security", 0) + 0.15, 0, 1));
        e.put("anticipation", 0.10);
        S.put("oxytocin", clamp(num(S, "oxytocin", 0) + 0.25 * k, 0, CHAT_CEIL));
        S.put("dopamine", clamp(num(S, "dopamine", 0) + 0.20 * k, 0, CHAT_CEIL));
        S.put("serotonin", clamp(num(S, "serotonin", 0) + 0.03 * k, 0, 1.3));
        N.put("stress", clamp(num(N, "stress", 0) - 0.12, 0, 1));
        N.put("social", clamp(num(N, "social", 0) + 0.35 * Math.max(0.4, k), 0, 1));
        String wnote = waited > 0 ? "（让人等了 " + round(waited) + " 分钟）" : "";
        String cnote = n > 1 ? "，连续聊天第 " + Js.numStr(n) + " 条（开心加成 ×" + f2(k) + "）" : "";
        return "等到了回复" + wnote + "：委屈消散，安心和开心一起上来（催产素+" + f2(0.25 * k) + "，多巴胺+" + f2(0.20 * k) + cnote + "）";
    }

    public static String appraiseWake(Map<String, Object> e, Map<String, Object> body) {
        e.put("anticipation", 0.10);
        e.put("dejection", num(e, "dejection", 0) * 0.7);
        Map<String, Object> N = asMap(body.get("inner"));
        N.put("energy", clamp(num(N, "energy", 0) + 0.1, 0, 1));
        return "睡醒了，精神恢复了一些";
    }

    public static String appraiseNightmare(Map<String, Object> e, Map<String, Object> body, Double severity) {
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        double k = clamp(severity == null ? 0.6 : severity, 0.2, 1);
        S.put("adrenaline", clamp(num(S, "adrenaline", 0) + 0.45 * k, 0, 1.3));
        S.put("cortisol", clamp(num(S, "cortisol", 0) + 0.10 * k, 0, 1.3));
        S.put("sweat", clamp(num(S, "sweat", 0) + 0.20 * k, 0, 1.2));
        if (k >= 0.78) S.put("tears", clamp(num(S, "tears", 0) + 0.06, 0, 1.2));
        N.put("stress", clamp(num(N, "stress", 0) + 0.08 * k, 0, 1));
        N.put("threat", clamp(num(N, "threat", 0) + 0.25 * k, 0, 1));
        e.put("arousal", clamp(num(e, "arousal", 0) + 0.22 * k, 0, 1));
        e.put("security", clamp(num(e, "security", 0) - 0.10 * k, 0, 1));
        e.put("valence", clamp(num(e, "valence", 0) - 0.12 * k, 0, 1));
        return "被噩梦吓醒：肾上腺素 +" + f2(0.45 * k) + "、皮质醇 +" + f2(0.10 * k) + "、安全感 −" + f2(0.10 * k) + "，心咚咚直跳";
    }

    public static String appraiseColdOnset(Map<String, Object> e, Map<String, Object> body, Double severity) {
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        double k = clamp(severity == null ? 0.4 : severity, 0.1, 1);
        e.put("valence", clamp(num(e, "valence", 0) - 0.08 - 0.06 * k, 0, 1));
        e.put("irritation", clamp(num(e, "irritation", 0) + 0.08, 0, 1));
        e.put("security", clamp(num(e, "security", 0) - 0.05, 0, 1));
        N.put("stress", clamp(num(N, "stress", 0) + 0.05, 0, 1));
        S.put("cortisol", clamp(num(S, "cortisol", 0) + 0.04, 0, 1.3));
        return "感冒了：有点烦、有点脆弱（效价 −" + f2(0.08 + 0.06 * k) + "、小脾气 +0.08、安全感 −0.05）";
    }

    public static String appraiseColdRecovered(Map<String, Object> e, Map<String, Object> body) {
        e.put("valence", clamp(num(e, "valence", 0) + 0.12, 0, 1));
        e.put("security", clamp(num(e, "security", 0) + 0.06, 0, 1));
        e.put("irritation", clamp(num(e, "irritation", 0) - 0.08, 0, 1));
        return "病好了：整个人轻快了（效价 +0.12、安全感 +0.06、小脾气 −0.08）";
    }

    public static String moodLabel(Map<String, Object> e, Map<String, Object> body) {
        Map<String, Object> S = asMap(body.get("secretions"));
        if (bool(body, "sleeping")) return "睡着了";
        if (num(asMap(body.get("inner")), "fever", 0) >= 0.45) return "发烧难受";
        if (num(S, "tears", 0) > 0.30) return "难过";
        if (num(e, "dejection", 0) > 0.45) return "委屈";
        if (num(e, "irritation", 0) > 0.45) return "有点小脾气";
        if (num(e, "loneliness", 0) > 0.65) return "想念";
        if (num(e, "boredom", 0) > 0.55 && num(e, "valence", 0) < 0.7) return "无聊";
        if (num(e, "valence", 0) >= 0.72) return "开心";
        if (num(e, "valence", 0) >= 0.58) return "平静";
        if (num(e, "valence", 0) >= 0.42) return "有点低落";
        return "低落";
    }

    public static Map<String, Object> snapshotEmotion(Map<String, Object> e) {
        return obj("valence", round3(num(e, "valence", 0)), "arousal", round3(num(e, "arousal", 0)),
                "loneliness", round3(num(e, "loneliness", 0)), "security", round3(num(e, "security", 0)),
                "dejection", round3(num(e, "dejection", 0)), "anticipation", round3(num(e, "anticipation", 0)),
                "irritation", round3(num(e, "irritation", 0)), "boredom", round3(e.get("boredom") == null ? 0 : num(e, "boredom", 0)),
                "togetherness", round3(num(e, "togetherness", 0)));
    }
}