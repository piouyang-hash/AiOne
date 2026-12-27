package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of motive.js */
public final class Motive {
    private static String j(Object o) {
        return o instanceof Number n ? Js.numStr(n.doubleValue()) : String.valueOf(o);
    }

    public static String fmtMin(double min) {
        long m = Math.max(0, (long) Math.floor(min + 0.5));
        if (m < 60) return m + " 分钟";
        long h = m / 60, mm = m % 60;
        return mm != 0 ? h + " 小时 " + mm + " 分钟" : h + " 小时";
    }

    public static Map<String, Object> describe(String reason, Map<String, Object> ctx) {
        Map<String, Object> snap = mget(ctx, "snap");
        Map<String, Object> e = asMap(snap == null ? null : snap.get("emotion"));
        Map<String, Object> needs = asMap(snap == null ? null : snap.get("needs"));
        Map<String, Object> hor = asMap(snap == null ? null : snap.get("hormones"));
        reason = reason == null ? "" : reason;
        switch (reason) {
            case "bored":
                return obj("motive",
                        "有点无聊：正在" + str(ctx, "activityName", "发呆") + "（已经 " + fmtMin(num(ctx, "activityMin", 0)) + "），手头这事没什么意思，想找他随便说两句（无聊值 "
                                + (ctx.get("boredom") != null ? j(ctx.get("boredom")) : "?") + "）",
                        "urgency", clamp(0.30 + toNum(ctx.get("boredom"), 0.5) * 0.5, 0.3, 0.9));
            case "longing":
                return obj("motive",
                        "想找他说话：已经 " + fmtMin(num(ctx, "sinceUserMin", 0)) + " 没有互动，孤独值 " + j(e.get("loneliness"))
                                + " 超过阈值 " + j(ctx.get("lonelinessTrigger")) + "（安全感 " + j(e.get("security")) + " / 委屈 " + j(e.get("dejection")) + "）",
                        "urgency", clamp(toNum(e.get("loneliness"), 0), 0, 1));
            case "share_state": {
                String key = str(ctx, "shareKey", "any");
                if (key.isEmpty()) key = "any";
                String text;
                double urg;
                double shareDrive = num(ctx, "shareDrive", 0);
                switch (key) {
                    case "hungry":
                        text = "饥饿 " + j(round(toNum(needs.get("hunger"), 0) * 100)) + "%（饥饿素 " + j(hor.get("ghrelin")) + "）";
                        urg = num(needs, "hunger", 0); break;
                    case "sleepy":
                        text = "困意 " + j(round(toNum(needs.get("sleepiness"), 0) * 100)) + "%（褪黑素 " + j(hor.get("melatonin")) + "）";
                        urg = num(needs, "sleepiness", 0); break;
                    case "happy":
                        text = "心情很好（效价 " + j(e.get("valence")) + "，多巴胺 " + j(hor.get("dopamine")) + "）";
                        urg = num(e, "valence", 0); break;
                    case "sad":
                        text = "在哭（泪 " + j(hor.get("tears")) + "，委屈 " + j(e.get("dejection")) + "）";
                        urg = 0.8; break;
                    case "relaxed":
                        text = "很放松（内啡肽 " + j(hor.get("endorphin")) + "）";
                        urg = 0.6; break;
                    case "thirsty":
                        text = "口渴 " + j(round(toNum(needs.get("thirst"), 0) * 100)) + "%（唾液 " + j(hor.get("saliva")) + "）";
                        urg = num(needs, "thirst", 0); break;
                    case "stressed":
                        text = "压力 " + j(round(toNum(needs.get("stress"), 0) * 100)) + "%（皮质醇 " + j(hor.get("cortisol")) + "）";
                        urg = num(needs, "stress", 0); break;
                    case "weather": {
                        Map<String, Object> w = asMap(snap == null ? null : snap.get("weather"));
                        Map<String, Object> tc = mget(w, "tempC");
                        String t = tc != null ? " " + j(tc.get("low")) + "~" + j(tc.get("high")) + "℃" : "";
                        text = "外面" + str(w, "icon", "") + str(w, "name", "天气变了") + t + "（" + str(w, "note", "") + "）";
                        urg = 0.5; break;
                    }
                    case "novel":
                        text = "刚在看小说，看到一段有意思的内容（分享欲 " + j(round(shareDrive * 100)) + "%），想跟他聊聊";
                        urg = 0.42 + 0.35 * shareDrive; break;
                    case "anime":
                        text = "刚在看动漫，有段剧情挺想讲的（分享欲 " + j(round(shareDrive * 100)) + "%），想跟他聊聊";
                        urg = 0.40 + 0.35 * shareDrive; break;
                    case "tv":
                        text = "刚在看电视，看到一个不错的节目（分享欲 " + j(round(shareDrive * 100)) + "%），想跟他聊聊";
                        urg = 0.38 + 0.35 * shareDrive; break;
                    case "music":
                        text = "刚在听歌，有首歌特别想分享给他（分享欲 " + j(round(shareDrive * 100)) + "%）";
                        urg = 0.36 + 0.35 * shareDrive; break;
                    case "sick": {
                        Map<String, Object> h = asMap(snap == null ? null : snap.get("health"));
                        String sym = Illness.symptomSummary(h);
                        String phase = str(h, "phase", "");
                        String ph = switch (phase) {
                            case "onset" -> "刚发作";
                            case "peak" -> "最难受的时候";
                            case "recovering" -> "在好转";
                            default -> "";
                        };
                        text = "感冒了（" + (sym.isEmpty() ? "不太舒服" : sym) + "，病程第 " + j(h.get("day") != null ? h.get("day") : 1)
                                + " 天" + (ph.isEmpty() ? "" : "，" + ph) + "），人昏昏沉沉的，想跟他说说难受";
                        urg = 0.42 + 0.40 * (h.get("severity") != null ? toNum(h.get("severity"), 0.5) : 0.5);
                        break;
                    }
                    case "any":
                        text = "心情 " + j(snap == null ? null : snap.get("mood"));
                        urg = 0.5; break;
                    default:
                        text = "状态有变化";
                        urg = 0.5; break;
                }
                Map<String, Object> out = obj("motive", "想把此刻的状态分享出去：" + text,
                        "urgency", clamp(urg == 0 ? 0.5 : urg, 0, 1),
                        "source", List.of("novel", "anime", "tv", "music").contains(key) ? "content" : "body",
                        "shareKey", key);
                return out;
            }
            case "unanswered_followup":
                return obj("motive",
                        "上一条主动消息发出 " + fmtMin(num(ctx, "sinceOutMin", 0)) + " 没有回复（累计第 " + j(ctx.get("unanswered")) + " 次未回），委屈 "
                                + j(e.get("dejection")) + " / 小脾气 " + j(e.get("irritation")) + "，但还是想再温和地试探一次",
                        "urgency", 0.4);
            case "deferred_reply":
            case "morning_reply": {
                Map<String, Object> p = asMap(ctx.get("pendingReply"));
                String where = p.get("actName") != null && !str(p, "actName", "").isEmpty() ? "正在" + p.get("actName") : "在忙";
                String at = p.get("at") != null ? str(p, "at", "") : str(ctx, "pendingWakeAt", "");
                return obj("motive", "之前 " + at + " 用户来过消息，当时" + where + "，没法回；现在结束了，想回他",
                        "urgency", 0.85);
            }
            case "night_wake": {
                Map<String, Object> n = asMap(ctx.get("night"));
                String cause = str(n, "cause", "");
                String what;
                if ("nightmare".equals(cause)) {
                    String scene = str(n, "scene", "");
                    what = "做噩梦惊醒了" + (scene.isEmpty() ? "" : "（「" + scene + "」）") + "，心里发慌、缓不过来";
                } else if ("longing".equals(cause)) {
                    what = "半夜醒了，翻来覆去睡不着，突然特别想他";
                } else {
                    what = "半夜醒着，心里有说不清的情绪，特别想找他说句话";
                }
                double sev = n.get("severity") != null ? toNum(n.get("severity"), 0.5) : 0.5;
                return obj("motive", what + "；看了一眼时间（" + (n.get("clock") != null ? str(n, "clock", "") : str(ctx, "hourStr", ""))
                                + "），犹豫了 " + fmtMin(num(n, "deliberationMin", 0)) + "，怕吵醒他，最后还是没忍住想发条消息",
                        "urgency", Math.round((0.45 + 0.5 * sev) * 100) / 100.0);
            }
            default:
                return obj("motive", "默认动机", "urgency", 0.5);
        }
    }
}