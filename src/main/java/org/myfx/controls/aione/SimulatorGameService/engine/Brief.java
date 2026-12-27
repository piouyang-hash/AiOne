package org.myfx.controls.aione.SimulatorGameService.engine;

import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of brief.js (mind.say.v1 speech brief). */
public final class Brief {
    public static final String SCHEMA = "mind.say.v1";

    private static String periodOf(double hour) {
        if (hour < 5) return "凌晨";
        if (hour < 8) return "清晨";
        if (hour < 11) return "上午";
        if (hour < 13) return "中午";
        if (hour < 17) return "下午";
        if (hour < 19) return "傍晚";
        if (hour < 22) return "晚上";
        return "深夜";
    }

    private static String urgeOf(Object u) {
        if (u == null) return "normal";
        double v = toNum(u, 0.5);
        if (v < 0.45) return "low";
        if (v < 0.7) return "normal";
        return "high";
    }

    private static final Map<String, Object> STYLE_BY_PRESET = obj(
            "aloof", "高冷：话少、克制、不黏人，不轻易示弱或撒娇",
            "introvert", "内向：慢热、说话留余地，不主动黏人",
            "neutral", "中性：自然平和，像普通朋友",
            "extrovert", "外向：主动、话多、情绪藏不住，想到什么说什么",
            "clingy", "黏人：亲昵、爱撒娇、存在感强，容易想对方");

    private static String stripComma(String s) {
        int i = s.indexOf('，');
        return i >= 0 ? s.substring(0, i) : s;
    }

    private static String describeBody(Map<String, Object> n) {
        List<String> out = new ArrayList<>();
        double hunger = num(n, "hunger", 0), thirst = num(n, "thirst", 0), sleepiness = num(n, "sleepiness", 0);
        double energy = num(n, "energy", 0), stress = num(n, "stress", 0), socialNeed = num(n, "socialNeed", 0);
        if (hunger >= 0.78) out.add("饿得厉害"); else if (hunger >= 0.55) out.add("有点饿"); else out.add("不饿");
        if (thirst >= 0.7) out.add("挺渴"); else if (thirst >= 0.45) out.add("有点口渴");
        if (sleepiness >= 0.75) out.add("很困"); else if (sleepiness >= 0.5) out.add("有点困"); else out.add("不困");
        if (energy >= 0.65) out.add("精力不错"); else if (energy >= 0.4) out.add("精力一般"); else out.add("有点累");
        if (stress >= 0.68) out.add("压力挺大"); else if (stress >= 0.42) out.add("有点紧绷"); else out.add("还算放松");
        if (socialNeed >= 0.6) out.add("有点想找人陪");
        return String.join("、", out);
    }

    private static String describeFeelings(Map<String, Object> e) {
        List<String> out = new ArrayList<>();
        double valence = num(e, "valence", 0), loneliness = num(e, "loneliness", 0), dejection = num(e, "dejection", 0);
        double irritation = num(e, "irritation", 0), boredom = num(e, "boredom", 0), security = num(e, "security", 0);
        if (valence >= 0.82) out.add("心情很好");
        else if (valence >= 0.65) out.add("心情不错");
        else if (valence >= 0.45) out.add("心情平静");
        else if (valence >= 0.25) out.add("有点低落");
        else out.add("心情不太好");
        if (loneliness >= 0.6) out.add("挺孤单的"); else if (loneliness >= 0.43) out.add("有点想念人");
        if (dejection >= 0.5) out.add("有点委屈"); else if (dejection >= 0.25) out.add("有点失落");
        if (irritation >= 0.55) out.add("有点烦躁"); else if (irritation >= 0.3) out.add("有点小情绪");
        if (boredom >= 0.55) out.add("挺无聊"); else if (boredom >= 0.35) out.add("有点无聊");
        if (security < 0.4) out.add("心里有点不踏实");
        return String.join("、", out);
    }

    private static String describeHealth(Map<String, Object> h) {
        if (h == null || !bool(h, "sick")) return "健康";
        List<String> sym = new ArrayList<>();
        Map<String, Object> s = asMap(h.get("symptoms"));
        if (num(s, "runnyNose", 0) >= 0.25) sym.add("流鼻涕");
        if (num(s, "sneeze", 0) >= 0.25) sym.add("打喷嚏");
        if (num(s, "cough", 0) >= 0.22) sym.add("咳嗽");
        if (num(s, "soreThroat", 0) >= 0.25) sym.add("嗓子疼");
        if (num(s, "headache", 0) >= 0.25) sym.add("头疼");
        if (num(s, "fatigue", 0) >= 0.35) sym.add("没力气");
        if (num(s, "appetiteLoss", 0) >= 0.3) sym.add("没胃口");
        String fever = "";
        Map<String, Object> f = mget(h, "fever");
        if (f != null && bool(f, "on")) fever = num(f, "tempC", 0) >= 38 ? "发烧" : "有点低烧";
        String phase = str(h, "phaseName", "刚发作");
        double day = num(h, "day", 0);
        String dayTxt = day >= 3 ? "好几天了" : day == 2 ? "第 2 天" : "刚发作";
        List<String> parts = new ArrayList<>();
        if (!fever.isEmpty()) parts.add(fever);
        parts.addAll(sym);
        List<String> what = parts.subList(0, Math.min(4, parts.size()));
        String ws = String.join("、", what);
        return "感冒（" + dayTxt + "，" + phase + "）" + (!ws.isEmpty() ? "：" + ws : "");
    }

    private static String weatherPhrase(Map<String, Object> w) {
        if (w == null) return "";
        String name = str(w, "name", str(w, "id", ""));
        Map<String, Object> t = mget(w, "tempC");
        String feel = "";
        if (t != null && t.get("low") instanceof Number && t.get("high") instanceof Number) {
            double mid = (num(t, "low", 0) + num(t, "high", 0)) / 2;
            if (mid <= 2) feel = "，挺冷的"; else if (mid <= 9) feel = "，有点冷";
            else if (mid >= 30) feel = "，挺热的"; else if (mid >= 25) feel = "，有点热"; else feel = "，温度舒服";
        }
        return name + feel;
    }

    private static final Map<String, Object> SHARE_LABELS = obj(
            "sick", "感冒了，想说说难受", "hungry", "饿了，想念叨一句", "thirsty", "口渴了", "stressed", "有点压力，想吐吐槽",
            "sleepy", "困得不行", "sad", "心里难受，想找人说说话", "happy", "心情不错，想分享", "relaxed", "很放松，想分享",
            "weather", "天气值得说一嘴", "novel", "刚看小说，看到有意思的，想聊聊", "anime", "刚看动漫，有段剧情想讲讲",
            "tv", "刚看电视，有个片段想说说", "music", "刚在听歌，有首曲子想分享");

    private static final Map<String, Object> SHARE_WHY = obj(
            "novel", "刚在看小说，碰到一段挺有意思的内容，有点想跟他聊聊",
            "anime", "刚在看动漫，有段剧情挺想跟他讲讲",
            "tv", "刚在看电视，有个片段挺想跟他说说",
            "music", "刚在听歌，有首曲子挺想分享给他");

    private static final Map<String, Object> TOPIC_LABEL = obj(
            "sick", "感冒了", "hungry", "饿了", "thirsty", "口渴了", "stressed", "压力大", "sleepy", "困了",
            "sad", "心里难受", "happy", "心情不错", "relaxed", "很放松", "weather", "天气",
            "novel", "看小说", "anime", "看动漫", "tv", "看电视", "music", "听歌");

    private static final Map<String, Object> SHARE_KIND = obj("weather", "weather", "novel", "content", "anime", "content", "tv", "content", "music", "content");

    private static Map<String, Object> triggerOf(String reason, Map<String, Object> opts) {
        Map<String, Object> snap = asMap(opts.get("snap"));
        String shareKey = str(opts, "shareKey", "");
        Map<String, Object> night = mget(opts, "night");
        Map<String, Object> pendingReply = mget(opts, "pendingReply");
        Map<String, Object> health = mget(opts, "health");
        switch (reason) {
            case "longing":
                return obj("reason", reason, "label", "想他了", "why", "已经有一阵子没和对方说上话了，心里空落落的，想找他聊两句");
            case "bored":
                return obj("reason", reason, "label", "无聊了", "why", "手头的事有点没意思，坐不太住，想找人说说话");
            case "unanswered_followup":
                return obj("reason", reason, "label", "没等到回复", "why", "之前发出去的消息一直没等到回复，有点放不下，想再轻轻问一句");
            case "share_state": {
                String label = String.valueOf(SHARE_LABELS.getOrDefault(shareKey, "想分享一下此刻的状态"));
                String why;
                if ("sick".equals(shareKey)) {
                    Map<String, Object> fever = health == null ? null : mget(health, "fever");
                    why = "正感冒难受" + (fever != null && bool(fever, "on") ? "，还有点烧" : "") + "，人昏昏沉沉的，想跟对方说一声";
                } else if ("hungry".equals(shareKey) || "thirsty".equals(shareKey) || "sleepy".equals(shareKey)) {
                    why = "此刻" + stripComma(label) + "，没多想就想到他了";
                } else if ("weather".equals(shareKey)) {
                    why = "外面" + weatherPhrase(mget(snap, "weather")) + "，想顺嘴跟他提一句";
                } else if (SHARE_WHY.containsKey(shareKey)) {
                    why = String.valueOf(SHARE_WHY.get(shareKey));
                } else why = label;
                return obj("reason", reason, "label", label, "why", why);
            }
            case "deferred_reply": {
                String at = pendingReply != null ? str(pendingReply, "at", "") : "";
                String act = pendingReply != null ? str(pendingReply, "actName", "") : "";
                if (act.isEmpty()) act = "忙别的事";
                String why = !at.isEmpty()
                        ? "之前在忙（" + act + "），没顾上回对方 " + at + " 发来的消息，现在空下来了，心里惦记着，想补上"
                        : "之前没顾上回对方的消息，现在空下来了，想补上";
                return obj("reason", reason, "label", "补回之前没回的消息", "why", why);
            }
            case "night_wake": {
                Map<String, Object> n = night == null ? new LinkedHashMap<>() : night;
                String cause = str(n, "cause", "");
                String why;
                if ("nightmare".equals(cause)) {
                    why = "半夜被噩梦惊醒，心里发慌、缓不过来" + (n.get("scene") != null ? "（梦见" + n.get("scene") + "）" : "") + "，怕吵到对方又忍不住想找他";
                } else if ("insomnia".equals(cause)) {
                    why = "半夜翻来覆去睡不着，有点不安，忍不住想找他";
                } else {
                    why = "半夜醒着，心里空落落的，犹豫了一阵还是想找他";
                }
                return obj("reason", reason, "label", "半夜没忍住", "why", why);
            }
            default:
                return obj("reason", reason, "label", "想说话", "why", "此刻就是想找人说句话");
        }
    }

    private static Map<String, Object> topicOf(String shareKey, Map<String, Object> snap, Map<String, Object> health) {
        if (shareKey == null || shareKey.isEmpty()) return null;
        String kind = String.valueOf(SHARE_KIND.getOrDefault(shareKey, "weather".equals(shareKey) ? "weather" : "body"));
        String label = String.valueOf(TOPIC_LABEL.getOrDefault(shareKey, stripComma(String.valueOf(SHARE_LABELS.getOrDefault(shareKey, shareKey)))));
        List<String> points = new ArrayList<>();
        if ("content".equals(kind)) {
            String what = Map.of("novel", "小说", "anime", "动漫", "tv", "电视", "music", "歌").getOrDefault(shareKey, "刚看的东西");
            double drive = num(snap, "shareDrive", 0);
            points.add("刚在" + ("music".equals(shareKey) ? "听" : "看") + what + "，碰到一段挺有意思的内容，想跟对方聊聊"
                    + (drive >= 0.7 ? "（憋了一会儿，挺想说的）" : ""));
        } else if ("weather".equals(shareKey)) {
            points.add("外面" + weatherPhrase(mget(snap, "weather")));
        } else if ("sick".equals(shareKey) && health != null && bool(health, "sick")) {
            points.add(describeHealth(health));
            points.add("人有点昏沉，想跟对方说一声自己不舒服");
        } else {
            Map<String, Object> e = asMap(snap.get("emotion"));
            switch (shareKey) {
                case "hungry": points.add("肚子有点饿了"); break;
                case "thirsty": points.add("有点口渴"); break;
                case "sleepy": points.add("困得睁不开眼"); break;
                case "stressed": points.add("压力有点大，心里绷着"); break;
                case "sad": points.add("心里有点难受，想找人说说话"); break;
                case "happy": points.add("心情不错，遇到点开心的事"); break;
                case "relaxed": points.add("整个人很放松，舒服得想分享"); break;
                default: points.add(describeFeelings(e));
            }
        }
        List<String> filtered = new ArrayList<>();
        for (String p : points) if (p != null && !p.isEmpty()) filtered.add(p);
        return obj("key", shareKey, "kind", kind, "label", label, "points", filtered);
    }

    private static Map<String, Object> replyContextOf(Map<String, Object> pendingReply) {
        if (pendingReply == null) return null;
        return obj("userText", str(pendingReply, "text", ""),
                "sentAt", pendingReply.get("at") == null ? null : pendingReply.get("at"),
                "whileDoing", pendingReply.get("actName") == null ? null : pendingReply.get("actName"),
                "note", "这条消息当时被卡住了没回，现在可以补回");
    }

    private static Map<String, Object> nightOf(Map<String, Object> night) {
        if (night == null) return null;
        String causeLabel = Map.of("nightmare", "噩梦惊醒", "insomnia", "失眠", "wake", "半夜醒来").getOrDefault(str(night, "cause", ""), "半夜醒来");
        return obj("cause", causeLabel, "scene", night.get("scene") == null ? null : night.get("scene"),
                "hesitated", "一阵", "note", "深夜，对方大概率在睡觉，消息要轻一点、别吵人");
    }

    private static String leadOf(Map<String, Object> who, Map<String, Object> where) {
        String name = str(who, "name", "TA");
        String place = str(where, "place", "");
        String doing = str(where, "doing", "");
        if (place.isEmpty()) return name + doing;
        if (doing.startsWith("在")) return name + doing;
        String tail = doing.startsWith(place) ? doing : place + doing;
        return name + "在" + tail;
    }

    private static String situationOf(Map<String, Object> p) {
        Map<String, Object> at = asMap(p.get("at"));
        Map<String, Object> who = asMap(p.get("who"));
        Map<String, Object> where = asMap(p.get("where"));
        Map<String, Object> trigger = asMap(p.get("trigger"));
        Map<String, Object> self = asMap(p.get("self"));
        String also = where.get("also") != null ? "，顺便" + where.get("also") : "";
        String healthShort = "健康".equals(str(self, "health", "")) ? "" : "，身体不太舒服：" + str(self, "health", "").replaceAll("：.*", "");
        String feel = str(self, "feelings", "") + healthShort;
        return str(at, "period", "") + "，" + leadOf(who, where) + also + "；人" + feel + "；" + str(trigger, "why", "") + "。";
    }

    public static Map<String, Object> build(Map<String, Object> input) {
        if (input == null) input = new LinkedHashMap<>();
        Map<String, Object> snap = asMap(input.get("snap"));
        String reason = str(input, "reason", "longing");
        Map<String, Object> health = mget(snap, "health");
        Map<String, Object> profile = asMap(snap.get("profile"));
        Map<String, Object> persona = asMap(snap.get("persona"));
        Map<String, Object> date = asMap(snap.get("date"));
        String clock = str(snap, "clock", "");
        double hour = snap.get("hour") instanceof Number ? num(snap, "hour", 0)
                : (toNum(clock.split(":")[0], 0));
        Map<String, Object> world = asMap(snap.get("world"));
        Map<String, Object> dateSeason = mget(date, "season");
        Map<String, Object> at = obj("clock", clock, "period", periodOf(hour),
                "date", date.get("dateKey") == null ? null : date.get("dateKey"),
                "weekday", date.get("weekdayName") == null ? null : date.get("weekdayName"),
                "dayType", "weekend".equals(str(world, "dayType", "")) ? "周末" : "工作日",
                "season", dateSeason != null && dateSeason.get("name") != null ? dateSeason.get("name")
                        : (date.get("seasonName") == null ? null : date.get("seasonName")),
                "weather", weatherPhrase(mget(snap, "weather")));
        String whoName = str(profile, "name", "");
        if (whoName.isEmpty()) whoName = str(profile, "displayName", "");
        if (whoName.isEmpty()) whoName = str(persona, "name", "TA");
        String preset = str(persona, "preset", "");
        Map<String, Object> who = obj("name", whoName, "gender", str(profile, "genderLabel", ""),
                "temperament", !preset.isEmpty() ? (persona.get("name") != null ? persona.get("name") : preset) : "",
                "style", STYLE_BY_PRESET.getOrDefault(preset, ""));
        Map<String, Object> place = mget(world, "place");
        Map<String, Object> activity = mget(world, "activity");
        Map<String, Object> overlay = mget(world, "overlay");
        String doing = activity != null ? str(activity, "name", "发呆") : "发呆";
        if (doing.isEmpty()) doing = "发呆";
        String also = overlay != null && bool(overlay, "active") ? str(overlay, "name", null) : null;
        Map<String, Object> where = obj("place", place != null ? str(place, "name", "") : "", "doing", doing, "also", also);
        Map<String, Object> self = obj("mood", str(snap, "mood", ""), "body", describeBody(asMap(snap.get("needs"))),
                "feelings", !describeFeelings(asMap(snap.get("emotion"))).isEmpty() ? describeFeelings(asMap(snap.get("emotion"))) : "心情还算平静",
                "health", describeHealth(health));
        Map<String, Object> trigOpts = obj("snap", snap, "shareKey", input.get("shareKey"),
                "night", input.get("night"), "pendingReply", input.get("pendingReply"), "health", health);
        Map<String, Object> trigger = triggerOf(reason, trigOpts);
        trigger.put("urge", urgeOf(input.get("urgency")));
        Map<String, Object> brief = obj("schema", SCHEMA, "eventId", input.get("eventId") == null ? null : input.get("eventId"),
                "at", at, "who", who, "where", where, "trigger", trigger, "self", self, "situation", "",
                "topic", topicOf(input.get("shareKey") == null ? null : String.valueOf(input.get("shareKey")), snap, health),
                "replyContext", replyContextOf(mget(input, "pendingReply")),
                "night", nightOf(mget(input, "night")),
                "style", obj("voice", "像随手发的一条消息，口语、自然、有活人味", "length", "短，一两句就够",
                        "avoid", list("报数值或身体指标（如「孤独值 0.6」）", "提到系统、引擎、规则这类词", "像在汇报身体状况")));
        brief.put("situation", situationOf(brief));
        return brief;
    }
}