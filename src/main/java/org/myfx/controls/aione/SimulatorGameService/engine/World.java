package org.myfx.controls.aione.SimulatorGameService.engine;

import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of world.js */
public final class World {
    public static final String[] DOW = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
    public static final int DAY_MIN = 1440;
    public static final Map<String, Map<String, Object>> PLACES = new LinkedHashMap<>();
    public static final Map<String, Map<String, Object>> ACTIVITIES = new LinkedHashMap<>();

    static {
        PLACES.put("home", obj("id", "home", "name", "家", "kind", "home", "x", 20, "y", 82, "things", strings("床", "书桌", "台灯", "冰箱", "锅", "洗衣机")));
        PLACES.put("school", obj("id", "school", "name", "学校", "kind", "school", "x", 15, "y", 15, "things", strings("课桌", "黑板", "讲台", "粉笔", "书包")));
        PLACES.put("canteen", obj("id", "canteen", "name", "食堂", "kind", "food", "x", 38, "y", 18, "things", strings("打饭窗口", "餐盘", "汤桶", "长桌", "筷子")));
        PLACES.put("playground", obj("id", "playground", "name", "操场", "kind", "sport", "x", 55, "y", 45, "things", strings("跑道", "篮球架", "单杠", "看台")));
        PLACES.put("library", obj("id", "library", "name", "图书馆", "kind", "study", "x", 20, "y", 45, "things", strings("书架", "阅览桌", "台灯", "借书机")));
        PLACES.put("netcafe", obj("id", "netcafe", "name", "网吧", "kind", "fun", "x", 82, "y", 78, "things", strings("电脑", "耳机", "沙发", "泡面", "快乐水")));
        PLACES.put("hotspring", obj("id", "hotspring", "name", "温泉", "kind", "rest", "x", 88, "y", 22, "things", strings("温泉池", "毛巾", "躺椅", "淋浴")));
        PLACES.put("road", obj("id", "road", "name", "路上", "kind", "transit", "x", 50, "y", 92, "things", strings("行道树", "小卖部", "共享单车", "红绿灯")));
        PLACES.put("supermarket", obj("id", "supermarket", "name", "超市", "kind", "shop", "x", 62, "y", 66, "things", strings("货架", "购物车", "收银台", "冰柜", "生鲜区")));
        PLACES.put("club", obj("id", "club", "name", "社团活动室", "kind", "social", "x", 40, "y", 30, "things", strings("长桌", "白板", "投影仪", "音箱", "沙发")));
        PLACES.put("cafe", obj("id", "cafe", "name", "咖啡馆", "kind", "fun", "x", 72, "y", 52, "things", strings("吧台", "卡座", "咖啡机", "蛋糕柜", "落地窗")));

        ACTIVITIES.put("sleeping", obj("id", "sleeping", "name", "在家睡觉", "place", "home", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("sleep"), "gain", "精力回满、睡眠压力清空、压力往下掉", "note", "睡觉期间收到消息不回复、也不主动发消息"));
        ACTIVITIES.put("night_awake", obj("id", "night_awake", "name", "半夜醒着", "place", "home", "canReply", true, "canProactive", true, "canSelfCare", false,
                "gain", "睡不着很困（由 sleep.js 的夜醒流程接管：缓神/翻身/看手机/纠结要不要发消息，缓过来再睡回去）",
                "note", "半夜醒着：算醒着能回消息，但只允许「补回消息」或「半夜忍不住想找他」两种主动消息；不会去吃饭/泡温泉"));
        ACTIVITIES.put("breakfast", obj("id", "breakfast", "name", "在家吃早饭", "place", "home", "canReply", true, "canProactive", true, "enter", strings("eat"),
                "gain", "饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08"));
        ACTIVITIES.put("commute_am", obj("id", "commute_am", "name", "去学校路上", "place", "road", "canReply", true, "canProactive", true, "gain", "换地点（家 → 学校）"));
        ACTIVITIES.put("class_am", obj("id", "class_am", "name", "上午上课", "place", "school", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("class"), "perHour", obj("knowledge", 0.008, "stress", 0.03, "dopamine", -0.02),
                "gain", "知识 +0.008/小时、压力 +0.03/小时", "note", "上课中：不能回消息、不会主动发"));
        ACTIVITIES.put("lunch", obj("id", "lunch", "name", "食堂吃午饭", "place", "canteen", "canReply", true, "canProactive", true, "enter", strings("eat", "water"),
                "gain", "饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08、水分 +"));
        ACTIVITIES.put("nap", obj("id", "nap", "name", "回家午休", "place", "home", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("nap"), "gain", "精力 +0.15、睡眠压力 −0.15、压力 −0.08", "note", "午休中：不能回消息、不会主动发"));
        ACTIVITIES.put("commute_pm", obj("id", "commute_pm", "name", "去学校路上", "place", "road", "canReply", true, "canProactive", true, "gain", "换地点（家 → 学校）"));
        ACTIVITIES.put("class_pm", obj("id", "class_pm", "name", "下午上课", "place", "school", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("class"), "perHour", obj("knowledge", 0.008, "stress", 0.03, "dopamine", -0.02),
                "gain", "知识 +0.008/小时、压力 +0.03/小时", "note", "上课中：不能回消息、不会主动发"));
        ACTIVITIES.put("exercise", obj("id", "exercise", "name", "操场锻炼", "place", "playground", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("exercise"), "outdoor", true, "badWeatherAlt", "study", "perHour", obj("endorphin", 0.04),
                "gain", "内啡肽 +0.18、多巴胺 +0.10、压力 −0.12、精力 −0.08，之后每小时内啡肽 +0.04", "note", "锻炼中（手机放包里）：不能回消息、不会主动发"));
        ACTIVITIES.put("dinner", obj("id", "dinner", "name", "食堂吃晚饭", "place", "canteen", "canReply", true, "canProactive", true, "enter", strings("eat", "water"),
                "gain", "饱腹 +0.8、血糖 +0.16、多巴胺 +0.10、压力 −0.08、水分 +"));
        ACTIVITIES.put("study", obj("id", "study", "name", "图书馆自习", "place", "library", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("study"), "perHour", obj("knowledge", 0.006, "stress", 0.015, "serotonin", 0.02),
                "gain", "知识 +0.006/小时、血清素 +0.02/小时、压力 +0.015/小时", "note", "自习中（手机静音）：不能回消息、不会主动发"));
        ACTIVITIES.put("gaming", obj("id", "gaming", "name", "网吧打游戏", "place", "netcafe", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("gaming"), "perHour", obj("dopamine", 0.30, "endorphin", 0.10, "stress", -0.12, "energy", -0.04),
                "gain", "多巴胺 +0.30/小时、内啡肽 +0.10/小时、压力 −0.12/小时、精力 −0.04/小时", "note", "开黑中：不能回消息、不会主动发"));
        ACTIVITIES.put("internet", obj("id", "internet", "name", "网吧上网", "place", "netcafe", "canReply", true, "canProactive", true, "enter", strings("gamingLight"),
                "perHour", obj("dopamine", 0.12, "stress", -0.06), "gain", "多巴胺 +0.12/小时、压力 −0.06/小时"));
        ACTIVITIES.put("homework", obj("id", "homework", "name", "在家写作业", "place", "home", "canReply", false, "canProactive", false, "canSelfCare", false,
                "perHour", obj("knowledge", 0.007, "stress", 0.02), "gain", "知识 +0.007/小时、压力 +0.02/小时", "note", "写作业中：不能回消息、不会主动发"));
        ACTIVITIES.put("relax", obj("id", "relax", "name", "在家自由时间", "place", "home", "canReply", true, "canProactive", true,
                "perHour", obj("dopamine", 0.03, "stress", -0.03), "gain", "多巴胺 +0.03/小时、压力 −0.03/小时"));
        ACTIVITIES.put("rest_sick", obj("id", "rest_sick", "name", "在家养病", "place", "home", "canReply", true, "canProactive", true,
                "perHour", obj("stress", -0.03), "gain", "躺着养病：恢复加快一点、压力 −0.03/小时", "note", "感冒了，在家裹着被子躺着"));
        ACTIVITIES.put("walk", obj("id", "walk", "name", "操场散步", "place", "playground", "canReply", true, "canProactive", true, "enter", strings("walk"),
                "outdoor", true, "badWeatherAlt", "relax", "perHour", obj("endorphin", 0.03, "stress", -0.04),
                "gain", "内啡肽 +0.06、之后每小时内啡肽 +0.03、压力 −0.04/小时"));
        ACTIVITIES.put("hotspring", obj("id", "hotspring", "name", "泡温泉", "place", "hotspring", "canReply", true, "canProactive", true, "enter", strings("hotspring"),
                "outdoor", true, "badWeatherAlt", "relax", "gain", "内啡肽 +0.35、皮质醇 −0.30、压力 −0.35、催产素 +0.20、多巴胺 +0.10"));
        ACTIVITIES.put("commute_night", obj("id", "commute_night", "name", "回家路上", "place", "road", "canReply", true, "canProactive", true, "gain", "换地点（学校/外面 → 家）"));
        ACTIVITIES.put("cook", obj("id", "cook", "name", "在家做饭", "place", "home", "canReply", true, "canProactive", true, "enter", strings("cook"),
                "gain", "饱腹 +0.88、血糖 +0.17、多巴胺 +0.14、压力 −0.10、催产素 +0.04"));
        ACTIVITIES.put("laundry", obj("id", "laundry", "name", "在家洗衣服", "place", "home", "canReply", true, "canProactive", true, "enter", strings("laundry"),
                "perHour", obj("stress", -0.02), "gain", "压力 −0.04、血清素 +0.02、多巴胺 +0.02/小时（换洗衣服清爽了）"));
        ACTIVITIES.put("grocery", obj("id", "grocery", "name", "超市买东西", "place", "supermarket", "canReply", true, "canProactive", true, "enter", strings("shop"),
                "perHour", obj("stress", -0.02), "gain", "多巴胺 +0.08、压力 −0.05；顺手买了点零食"));
        ACTIVITIES.put("club", obj("id", "club", "name", "社团活动", "place", "club", "canReply", false, "canProactive", false, "canSelfCare", false,
                "enter", strings("club"), "perHour", obj("oxytocin", 0.06, "dopamine", 0.03),
                "gain", "社交 +0.35、催产素 +0.18、多巴胺 +0.10、压力 −0.10，之后每小时催产素 +0.06", "note", "社团活动中：大家在一间屋里，不太方便一直看手机，不能回消息、不会主动发"));
        ACTIVITIES.put("call", obj("id", "call", "name", "给朋友打电话", "place", "home", "canReply", false, "canProactive", false,
                "enter", strings("call"), "perHour", obj("oxytocin", 0.05, "stress", -0.03),
                "gain", "社交 +0.30、催产素 +0.15、压力 −0.10、多巴胺 +0.04", "note", "打电话中：手机占着，不能回消息、不会主动发"));
        ACTIVITIES.put("hangout", obj("id", "hangout", "name", "和朋友去咖啡馆", "place", "cafe", "canReply", true, "canProactive", true, "enter", strings("hangout"),
                "perHour", obj("dopamine", 0.05, "stress", -0.04, "oxytocin", 0.04),
                "gain", "社交 +0.40、催产素 +0.20、多巴胺 +0.14、压力 −0.12，之后每小时多巴胺 +0.05"));
    }

    private static double clamp13(double v) { return clamp(v, 0, 1.3); }

    public static boolean badWeatherFor(Map<String, Object> act, Map<String, Object> weather) {
        if (act == null || !bool(act, "outdoor") || weather == null) return false;
        if (!"bad".equals(str(weather, "outdoor", ""))) return false;
        if ("snow".equals(str(weather, "id", "")) && "hotspring".equals(str(act, "id", ""))) return false;
        return true;
    }

    public static String weatherAlt(String actId, Map<String, Object> weather) {
        Map<String, Object> a = ACTIVITIES.get(actId);
        return a != null && a.get("badWeatherAlt") != null ? str(a, "badWeatherAlt", "relax") : "relax";
    }

    public static String applyWeather(Map<String, Object> body, Map<String, Object> w) {
        if (body == null || w == null) return "";
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        switch (str(w, "id", "")) {
            case "sunny":
                S.put("serotonin", clamp13(num(S, "serotonin", 0) + 0.06));
                S.put("dopamine", clamp13(num(S, "dopamine", 0) + 0.04));
                return "☀️ 大晴天：血清素和多巴胺都涨了一点，心情跟着亮起来";
            case "cloudy":
                S.put("serotonin", clamp13(num(S, "serotonin", 0) + 0.02));
                return "⛅ 多云：不冷不热，还算舒服";
            case "overcast":
                S.put("serotonin", clamp(num(S, "serotonin", 0) - 0.03, 0, 1.3));
                N.put("stress", clamp(num(N, "stress", 0) + 0.02, 0, 1));
                return "☁️ 天阴下来了：情绪被压了一点";
            case "rain":
                S.put("serotonin", clamp(num(S, "serotonin", 0) - 0.04, 0, 1.3));
                N.put("stress", clamp(num(N, "stress", 0) + 0.03, 0, 1));
                return "🌧️ 下小雨了：有点闷，不太想出门";
            case "storm":
                S.put("serotonin", clamp(num(S, "serotonin", 0) - 0.05, 0, 1.3));
                N.put("stress", clamp(num(N, "stress", 0) + 0.06, 0, 1));
                S.put("cortisol", clamp13(num(S, "cortisol", 0) + 0.05));
                return "⛈️ 打雷下大雨：心里有点发紧，今天别在外面待";
            case "snow":
                S.put("endorphin", clamp13(num(S, "endorphin", 0) + 0.03));
                S.put("dopamine", clamp13(num(S, "dopamine", 0) + 0.03));
                N.put("stress", clamp(num(N, "stress", 0) + 0.02, 0, 1));
                return "🌨️ 下雪了：冷，但有点想拍张照";
            case "fog":
                S.put("serotonin", clamp(num(S, "serotonin", 0) - 0.02, 0, 1.3));
                return "🌫️ 起雾了：能见度不高，走路慢一点";
            default:
                return "";
        }
    }

    private static void addS(Map<String, Object> S, String k, double delta) {
        S.put(k, clamp(toNum(S.get(k), 0) + delta, 0, 1.3));
    }

    private static void addN(Map<String, Object> N, String k, double delta) {
        N.put(k, clamp(toNum(N.get(k), 0) + delta, 0, 1));
    }

    public static String applyEnter(Map<String, Object> body, String eff) {
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        Map<String, Object> O = asMap(body.get("organs"));
        Map<String, Object> stomach = asMap(O.get("stomach"));
        Map<String, Object> blood = asMap(O.get("blood"));
        switch (eff == null ? "" : eff) {
            case "sleep":
                if (!bool(body, "sleeping")) { body.put("sleeping", true); return "😴 躺下睡觉"; }
                return "";
            case "wake":
                if (bool(body, "sleeping")) { body.put("sleeping", false); return "⏰ 起床"; }
                return "";
            case "eat":
                stomach.put("fullness", clamp(toNum(stomach.get("fullness"), 0) + 0.80, 0, 1));
                blood.put("glucose", clamp(toNum(blood.get("glucose"), 0) + 0.16, 0, 1.2));
                addS(S, "insulin", 0.28); addS(S, "ghrelin", -0.45); addS(S, "dopamine", 0.10);
                S.put("saliva", clamp(toNum(S.get("saliva"), 0) + 0.12, 0, 1.2));
                addN(N, "stress", -0.08);
                return "🍚 吃饭：胃被填满，血糖上来";
            case "water":
                blood.put("hydration", clamp(toNum(blood.get("hydration"), 0) + 0.42, 0, 1));
                S.put("saliva", clamp(toNum(S.get("saliva"), 0) + 0.22, 0, 1.2));
                return "💧 顺手喝了杯水";
            case "nap":
                addN(N, "energy", 0.15); addN(N, "sleepPressure", -0.15); addN(N, "stress", -0.08);
                return "😌 午休一会儿，精神回来一点";
            case "exercise":
                addS(S, "adrenaline", 0.15); addS(S, "endorphin", 0.18); addS(S, "dopamine", 0.10);
                addN(N, "stress", -0.12); addN(N, "energy", -0.08);
                S.put("sweat", clamp(toNum(S.get("sweat"), 0) + 0.25, 0, 1.2));
                return "🏃 开始锻炼：内啡肽和肾上腺素一起上来，出了点汗";
            case "class":
                return "📖 上课铃响，坐好";
            case "study":
                addN(N, "stress", 0.04);
                return "📚 摊开书开始自习";
            case "gaming":
                addS(S, "dopamine", 0.10); addN(N, "stress", -0.06);
                return "🎮 坐下开黑，耳机一戴";
            case "gamingLight":
                addS(S, "dopamine", 0.06);
                return "💻 找了台机子坐下";
            case "walk":
                addS(S, "endorphin", 0.06);
                return "🚶 沿着跑道慢慢走两圈";
            case "hotspring":
                addS(S, "endorphin", 0.35);
                S.put("cortisol", clamp(toNum(S.get("cortisol"), 0) - 0.30, 0, 1.3));
                addN(N, "stress", -0.35);
                addS(S, "oxytocin", 0.20);
                S.put("sweat", clamp(toNum(S.get("sweat"), 0) + 0.45, 0, 1.2));
                addS(S, "dopamine", 0.10);
                return "♨️ 泡进温泉里";
            case "cook":
                stomach.put("fullness", clamp(toNum(stomach.get("fullness"), 0) + 0.88, 0, 1));
                blood.put("glucose", clamp(toNum(blood.get("glucose"), 0) + 0.17, 0, 1.2));
                addS(S, "insulin", 0.30); addS(S, "ghrelin", -0.45); addS(S, "dopamine", 0.14);
                S.put("saliva", clamp(toNum(S.get("saliva"), 0) + 0.14, 0, 1.2));
                addS(S, "oxytocin", 0.04); addN(N, "stress", -0.10);
                return "🍳 自己下厨：油烟、香味，出锅比食堂吃得舒服";
            case "laundry":
                addN(N, "stress", -0.04); addS(S, "serotonin", 0.02); addS(S, "dopamine", 0.02);
                return "🧺 把脏衣服丢进洗衣机";
            case "shop":
                addS(S, "dopamine", 0.08); addN(N, "stress", -0.05);
                return "🛒 推着购物车在超市转";
            case "club":
                addN(N, "social", 0.35); addS(S, "oxytocin", 0.18); addS(S, "dopamine", 0.10);
                addN(N, "stress", -0.10);
                addN(N, "energy", -0.03);
                return "🤝 社团活动室热闹起来，大家凑一桌";
            case "call":
                addN(N, "social", 0.30); addS(S, "oxytocin", 0.15); addN(N, "stress", -0.10); addS(S, "dopamine", 0.04);
                return "📞 拨通了朋友的电话，聊起来";
            case "hangout":
                addN(N, "social", 0.40); addS(S, "oxytocin", 0.20); addS(S, "dopamine", 0.14);
                addN(N, "stress", -0.12); addN(N, "energy", -0.05);
                return "☕ 和朋友在咖啡馆坐下，聊得很开心";
            default:
                return "";
        }
    }

    public static void applyPerHour(Map<String, Object> body, Map<String, Object> act, double dtMin) {
        if (act == null || act.get("perHour") == null) return;
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        double h = dtMin / 60;
        for (Map.Entry<String, Object> e : asMap(act.get("perHour")).entrySet()) {
            String k = e.getKey();
            double v = toNum(e.getValue(), 0);
            if (S.containsKey(k)) S.put(k, clamp(toNum(S.get(k), 0) + v * h, 0, 1.3));
            else if (N.containsKey(k)) N.put(k, clamp(toNum(N.get(k), 0) + v * h, 0, 1));
        }
    }

    public static Map<String, Object> placeOf(String actId) {
        Map<String, Object> a = ACTIVITIES.get(actId);
        return a == null ? null : PLACES.get(str(a, "place", ""));
    }
}