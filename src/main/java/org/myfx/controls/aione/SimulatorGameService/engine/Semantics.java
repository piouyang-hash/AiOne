package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import java.util.*;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/** Faithful port of semantics.js — LLM returns only a cause id; all numbers live in the engine. */
public final class Semantics {
    public static final String NEUTRAL_CAUSE = "none";
    public static final double REPEAT_DECAY = 0.30;
    public static final double REPEAT_FLOOR = 0.30;
    public static final double CHAT_DECAY_MIN = 0.2;

    public static final Map<String, Map<String, Object>> CAUSES = new LinkedHashMap<>();
    static {
        CAUSES.put("insult", obj("kind", "neg", "label", "辱骂/贬低", "d", obj("valence", -0.28, "security", -0.10, "dejection", 0.22, "irritation", 0.20, "stress", 0.15, "cortisol", 0.12, "oxytocin", -0.08, "serotonin", -0.05)));
        CAUSES.put("threat", obj("kind", "neg", "label", "威胁/绝交/分手", "d", obj("valence", -0.30, "security", -0.22, "dejection", 0.28, "irritation", 0.12, "stress", 0.22, "cortisol", 0.16, "tears", 0.05)));
        CAUSES.put("blame", obj("kind", "neg", "label", "责怪/抱怨", "d", obj("valence", -0.12, "dejection", 0.12, "irritation", 0.08, "stress", 0.08, "security", -0.05)));
        CAUSES.put("cold", obj("kind", "neg", "label", "敷衍/冷淡", "d", obj("valence", -0.08, "dejection", 0.08, "security", -0.06, "oxytocin", -0.04)));
        CAUSES.put("tease", obj("kind", "neutral", "label", "调侃/玩笑", "d", obj("valence", 0.03, "irritation", 0.05, "arousal", 0.03)));
        CAUSES.put("apology", obj("kind", "pos", "label", "道歉/哄", "d", obj("dejection", -0.14, "irritation", -0.12, "security", 0.06, "oxytocin", 0.05)));
        CAUSES.put("praise", obj("kind", "pos", "label", "夸奖/认可", "d", obj("valence", 0.12, "security", 0.08, "dopamine", 0.10, "oxytocin", 0.06, "serotonin", 0.04)));
        CAUSES.put("affection", obj("kind", "pos", "label", "示好/想念/喜欢", "d", obj("valence", 0.14, "security", 0.12, "oxytocin", 0.14, "dopamine", 0.08, "loneliness", -0.12, "dejection", -0.08)));
        CAUSES.put("care", obj("kind", "pos", "label", "关心/心疼", "d", obj("valence", 0.08, "security", 0.12, "oxytocin", 0.12, "stress", -0.10, "cortisol", -0.05)));
        CAUSES.put("thanks", obj("kind", "pos", "label", "感谢", "d", obj("valence", 0.08, "security", 0.05, "oxytocin", 0.06)));
        CAUSES.put("request", obj("kind", "neutral", "label", "使唤/请求", "d", obj("arousal", 0.04, "stress", 0.02)));
        CAUSES.put("question", obj("kind", "neutral", "label", "提问", "d", obj("arousal", 0.02, "valence", 0.01)));
        CAUSES.put("greeting", obj("kind", "pos", "label", "打招呼", "d", obj("valence", 0.03)));
        CAUSES.put("smalltalk", obj("kind", "neutral", "label", "闲聊", "d", obj("valence", 0.02, "oxytocin", 0.02)));
    }

    public static String tone(String cause) {
        Map<String, Object> c = cause == null ? null : CAUSES.get(cause);
        return c != null && "neg".equals(c.get("kind")) ? "neg" : null;
    }

    private static final Map<String, String> CAUSE_ALIASES = new LinkedHashMap<>();
    static {
        putAliases("insult", "辱骂", "骂", "abuse", "curse", "insulting");
        putAliases("threat", "威胁", "分手", "绝交");
        putAliases("blame", "责怪", "抱怨", "complain", "criticize");
        putAliases("cold", "敷衍", "冷淡", "dismissive");
        putAliases("tease", "调侃", "玩笑", "joke", "teasing");
        putAliases("apology", "道歉", "哄", "apologize", "sorry");
        putAliases("praise", "夸奖", "夸", "认可", "compliment");
        putAliases("affection", "示好", "想念", "喜欢", "撒娇", "love", "flirt");
        putAliases("care", "关心", "心疼");
        putAliases("thanks", "感谢", "谢谢", "thank");
        putAliases("request", "使唤", "请求", "ask", "command");
        putAliases("question", "提问", "问");
        putAliases("greeting", "打招呼", "hello", "hi");
        putAliases("smalltalk", "闲聊", "聊天", "chat");
        putAliases(NEUTRAL_CAUSE, "none", "neutral", "无", "中性", "n/a", "");
    }
    private static void putAliases(String target, String... keys) { for (String k : keys) CAUSE_ALIASES.put(k, target); }

    private static final List<String> CAUSE_KEYS = List.of("cause", "act", "action", "reason", "label", "tag");

    public static final Map<String, Map<String, Object>> AFFECT_KEYS = new LinkedHashMap<>();
    static {
        for (String k : List.of("valence", "arousal", "loneliness", "security", "dejection", "anticipation", "irritation", "boredom"))
            AFFECT_KEYS.put(k, obj("layer", "emotion", "max", 1.0, "name", Map.of(
                    "valence", "开心", "arousal", "唤醒", "loneliness", "孤独", "security", "安全感",
                    "dejection", "委屈", "anticipation", "期待", "irritation", "小脾气", "boredom", "无聊").get(k)));
        for (String k : List.of("oxytocin", "dopamine", "serotonin", "cortisol", "endorphin", "tears"))
            AFFECT_KEYS.put(k, obj("layer", "secretion", "key", k, "max", 1.3, "name", Map.of(
                    "oxytocin", "催产素", "dopamine", "多巴胺", "serotonin", "血清素", "cortisol", "皮质醇", "endorphin", "内啡肽", "tears", "泪水").get(k)));
        AFFECT_KEYS.put("stress", obj("layer", "inner", "key", "stress", "max", 1.0, "name", "压力"));
        AFFECT_KEYS.put("social", obj("layer", "inner", "key", "social", "max", 1.0, "name", "社交需求"));
    }

    public static double personaNeg(double S) { return 0.75 + 0.5 * clamp(S, 0, 1); }
    public static double personaPos(double E) { return 0.80 + 0.4 * clamp(E, 0, 1); }

    private static Map<String, Object> pickCause(Object sObj) {
        String k = (sObj == null ? "" : String.valueOf(sObj)).trim();
        if (k.isEmpty()) return obj("ok", true, "cause", null);
        if (CAUSES.containsKey(k)) return obj("ok", true, "cause", k);
        String low = k.toLowerCase(Locale.ROOT);
        if (CAUSES.containsKey(low)) return obj("ok", true, "cause", low);
        if (CAUSE_ALIASES.containsKey(k)) {
            String c = CAUSE_ALIASES.get(k);
            return obj("ok", true, "cause", NEUTRAL_CAUSE.equals(c) ? null : c);
        }
        if (CAUSE_ALIASES.containsKey(low)) {
            String c = CAUSE_ALIASES.get(low);
            return obj("ok", true, "cause", NEUTRAL_CAUSE.equals(c) ? null : c);
        }
        return obj("ok", false, "error", "未知的 cause「" + k + "」；只能从 " + String.join("/", CAUSES.keySet()) + " 里选一个（或 " + NEUTRAL_CAUSE + " 表示中性）");
    }

    private static String findNumber(Object v, String path) {
        if (v instanceof Number) return path == null || path.isEmpty() ? "(根)" : path;
        if (v instanceof List<?> l) {
            for (int i = 0; i < l.size(); i++) {
                String f = findNumber(l.get(i), path + "[" + i + "]");
                if (f != null) return f;
            }
            return null;
        }
        if (v instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                String k = String.valueOf(e.getKey());
                String f = findNumber(e.getValue(), (path == null || path.isEmpty()) ? k : path + "." + k);
                if (f != null) return f;
            }
        }
        return null;
    }

    public static Map<String, Object> normalize(Object input) {
        if (input == null) return obj("ok", true, "verdict", obj("cause", null, "neutral", true, "source", "none", "warnings", new ArrayList<>()));
        if (input instanceof String s) input = obj("cause", s);
        if (!(input instanceof Map<?, ?>)) {
            return obj("ok", false, "error", "semantics 必须是 { \"cause\": \"...\" } 这样的对象（只能选一个原因，不准带数字）");
        }
        Object inputObj = input;
        Map<String, Object> in = asMap(inputObj);
        String numPath = findNumber(in, "");
        if (numPath != null) {
            return obj("ok", false, "error", "大模型不能返回数字（发现 " + numPath + "）：数值全部由引擎掌握，只准从给定原因里选一个");
        }
        List<String> given = new ArrayList<>();
        for (String k : CAUSE_KEYS) if (in.get(k) != null) given.add(k);
        if (given.size() > 1) {
            Set<String> vals = new LinkedHashSet<>();
            for (String k : given) vals.add(String.valueOf(in.get(k)).trim());
            if (vals.size() > 1) return obj("ok", false, "error", "只能选一个原因，但给了 " + String.join(" / ", given) + " 多个不同的值");
        }
        Object rawCause = null;
        for (String k : given) {
            if (!String.valueOf(in.get(k)).trim().isEmpty()) { rawCause = in.get(k); break; }
        }
        Set<String> allowedExtra = Set.of("source", "note", "warnings");
        for (Map.Entry<String, Object> en : in.entrySet()) {
            String k = en.getKey();
            Object v = en.getValue();
            if (CAUSE_KEYS.contains(k)) continue;
            if (v instanceof List || v instanceof Map) {
                return obj("ok", false, "error", "字段 " + k + " 不允许是对象/数组（只能返回 { cause } 这种纯文本结构体）");
            }
            if (!allowedExtra.contains(k)) return obj("ok", false, "error", "不允许的字段 " + k + "：结构体只接受 cause（原因），可选 source/note");
        }
        List<Object> warnings = new ArrayList<>();
        Map<String, Object> parsed = pickCause(rawCause);
        if (!bool(parsed, "ok")) return obj("ok", false, "error", parsed.get("error"));
        String cause = parsed.get("cause") == null ? null : String.valueOf(parsed.get("cause"));
        String note = in.get("note") == null ? "" : String.valueOf(in.get("note"));
        note = note.replaceAll("\\s+", " ").trim();
        if (note.length() > 140) note = note.substring(0, 140);
        Object srcObj = in.get("source");
        String source = srcObj == null ? (cause != null ? "llm" : "none") : String.valueOf(srcObj);
        source = source.replaceAll("\\s+", " ").trim();
        if (source.length() > 32) source = source.substring(0, 32);
        if (source.isEmpty()) source = "llm";
        Map<String, Object> verdict = obj("cause", cause, "neutral", cause == null, "note", note, "source", source, "warnings", warnings);
        return obj("ok", true, "verdict", verdict);
    }

    public static boolean isNeutral(Map<String, Object> v) {
        return v == null || bool(v, "neutral") || v.get("cause") == null;
    }

    public static double chatScale(Map<String, Object> opts) {
        double n = Math.max(1, opts == null || toNum(opts.get("chatCount"), 0) == 0 ? 1 : toNum(opts.get("chatCount"), 1));
        return Math.max(CHAT_DECAY_MIN, 1 / (1 + 0.3 * (n - 1)));
    }

    public static double repeatScale(double streak) {
        double n = Math.max(1, streak == 0 ? 1 : streak);
        return Math.max(REPEAT_FLOOR, 1 / (1 + REPEAT_DECAY * (n - 1)));
    }

    public static Map<String, Object> effects(Map<String, Object> verdict, Map<String, Object> opts) {
        if (opts == null) opts = new LinkedHashMap<>();
        Map<String, Object> out = new LinkedHashMap<>();
        if (isNeutral(verdict)) return obj("deltas", out, "scales", obj("chat", 1.0, "repeat", 1.0, "posPersona", 1.0, "negPersona", 1.0));
        String cause = str(verdict, "cause", "");
        Map<String, Object> def = CAUSES.get(cause);
        if (def == null) return obj("deltas", out, "scales", obj("chat", 1.0, "repeat", 1.0, "posPersona", 1.0, "negPersona", 1.0));
        Map<String, Object> dials = asMap(opts.get("dials"));
        double E = dials.get("extroversion") == null ? 0.5 : num(dials, "extroversion", 0.5);
        double S = dials.get("sensitivity") == null ? 0.5 : num(dials, "sensitivity", 0.5);
        double cs = chatScale(opts);
        double chatFactor = 0.35 + 0.65 * cs;
        double rs = repeatScale(toNum(opts.get("streak"), 1));
        double posP = personaPos(E);
        double negP = personaNeg(S);
        for (Map.Entry<String, Object> en : asMap(def.get("d")).entrySet()) {
            double v = toNum(en.getValue(), 0);
            double mul = v > 0 ? chatFactor * posP * rs : negP * rs;
            out.put(en.getKey(), round3(v * mul));
        }
        return obj("deltas", out, "scales", obj("chat", round3(chatFactor), "repeat", round3(rs), "posPersona", round3(posP), "negPersona", round3(negP)));
    }

    public static Map<String, Object> applyVerdict(Map<String, Object> e, Map<String, Object> body, Map<String, Object> verdict, Map<String, Object> opts) {
        if (opts == null) opts = new LinkedHashMap<>();
        Map<String, Object> none = obj("applied", false, "desc", "", "deltas", new LinkedHashMap<>(), "scales", null);
        if (isNeutral(verdict)) return none;
        String cause = str(verdict, "cause", "");
        Map<String, Object> def = CAUSES.get(cause);
        if (def == null) return none;
        Map<String, Object> eff = effects(verdict, opts);
        Map<String, Object> deltas = asMap(eff.get("deltas"));
        Map<String, Object> scales = asMap(eff.get("scales"));
        Map<String, Object> S = asMap(body.get("secretions"));
        Map<String, Object> N = asMap(body.get("inner"));
        for (Map.Entry<String, Object> en : deltas.entrySet()) {
            String key = en.getKey();
            double dv = toNum(en.getValue(), 0);
            Map<String, Object> kd = AFFECT_KEYS.get(key);
            if (kd == null) continue;
            if ("emotion".equals(kd.get("layer"))) e.put(key, clamp((e.get(key) == null ? 0 : num(e, key, 0)) + dv, 0, num(kd, "max", 1)));
            else if ("secretion".equals(kd.get("layer"))) {
                String kk = str(kd, "key", key);
                S.put(kk, clamp(num(S, kk, 0) + dv, 0, num(kd, "max", 1.3)));
            } else {
                String kk = str(kd, "key", key);
                N.put(kk, clamp(num(N, kk, 0) + dv, 0, num(kd, "max", 1)));
            }
        }
        double streak = Math.max(1, toNum(opts.get("streak"), 0) == 0 ? 1 : toNum(opts.get("streak"), 1));
        List<Map.Entry<String, Object>> parts = new ArrayList<>();
        for (Map.Entry<String, Object> en : deltas.entrySet()) if (Math.abs(toNum(en.getValue(), 0)) >= 0.005) parts.add(en);
        parts.sort((a, b) -> Double.compare(Math.abs(toNum(b.getValue(), 0)), Math.abs(toNum(a.getValue(), 0))));
        List<String> pstr = new ArrayList<>();
        for (Map.Entry<String, Object> en : parts) {
            double v = toNum(en.getValue(), 0);
            Map<String, Object> kd = AFFECT_KEYS.get(en.getKey());
            pstr.add(str(kd, "name", en.getKey()) + (v > 0 ? " +" : " −") + Js.toFixed(Math.abs(v), 2));
        }
        String note = str(verdict, "note", "");
        String noteTxt = note.isEmpty() ? "" : "（" + note + "）";
        String repeatTxt = streak > 1 ? "，同一原因连续第 " + String.format(Locale.ROOT, "%.0f", streak) + " 次，力度 ×" + str(scales, "repeat", "1") : "";
        String desc = "听懂语气了：「" + str(def, "label", "") + "」" + repeatTxt + "｜" + (!pstr.isEmpty() ? String.join("、", pstr) : "无额外增减") + noteTxt;
        return obj("applied", true, "desc", desc, "deltas", deltas, "scales", scales);
    }

    public static Map<String, Object> view(Map<String, Object> verdict) {
        if (verdict == null) return null;
        Object cObj = verdict.get("cause");
        String cause = cObj == null ? null : String.valueOf(cObj);
        Map<String, Object> def = cause == null ? null : CAUSES.get(cause);
        List<Object> warnings = new ArrayList<>(asArr(verdict.get("warnings")));
        return obj("neutral", cause == null, "cause", cause, "label", def != null ? def.get("label") : "中性",
                "note", str(verdict, "note", ""), "source", str(verdict, "source", "llm"), "warnings", warnings);
    }

    public static Map<String, Object> schema() {
        Map<String, Object> causes = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> en : CAUSES.entrySet()) causes.put(en.getKey(), en.getValue().get("label"));
        Map<String, Object> struct = new LinkedHashMap<>();
        struct.put("cause", "必填，从 " + String.join(" / ", CAUSES.keySet()) + " 里选一个，或 " + NEUTRAL_CAUSE + "（中性）");
        struct.put("source", "可选：llm | rules");
        struct.put("note", "可选：一句纯文字说明（不参与数值）");
        Map<String, Object> engineRules = new LinkedHashMap<>();
        engineRules.put("repeatDecay", "同一个 cause 连续第 n 次：× max(0.30, 1/(1+0.30×(n−1)))，夸多了会麻、骂多了也会麻；隔超过 30 分钟或换了原因就重新计数");
        engineRules.put("tone", "neg 类原因（insult/threat/blame/cold）不享受「用户来搭话」的基础奖励：不消委屈/小脾气、不加催产素/多巴胺/安全感、不降压，只让孤独降一点");
        engineRules.put("chatDecay", "正面效果 × (0.35 + 0.65×chatScale)，chatScale = max(0.2, 1/(1+0.3×(条数−1)))；负面不打折");
        engineRules.put("persona", "正面 × (0.80 + 0.4×外向度)，负面 × (0.75 + 0.5×敏感度)");
        engineRules.put("tables", "基准增减表在 semantics.js 的 CAUSES，只属于引擎");
        Map<String, Object> example = new LinkedHashMap<>();
        example.put("cause", "insult");
        List<Object> rejected = List.of(obj("intensity", 0.9, "cause", "insult"), obj("cause", "insult", "sentiment", -0.8), obj("cause", "insult", "affect", obj("tears", 0.2)));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rule", "大模型只准返回 { \"cause\": \"原因id\" }，必须从 causes 里选一个（或 none 表示没什么特别语气）；禁止返回任何数字/强度/分数/增量，所有数值由引擎按表 + 人设旋钮 + 连发递减自己算");
        out.put("struct", struct);
        out.put("causes", causes);
        out.put("neutral", NEUTRAL_CAUSE);
        out.put("engineRules", engineRules);
        out.put("example", example);
        out.put("rejectedExamples", rejected);
        out.put("defaultWhenAbsent", "不带 semantics 字段 / 不调用 POST /semantics = 中性，只有原本「用户来搭话」的基础情绪反应");
        return out;
    }
}