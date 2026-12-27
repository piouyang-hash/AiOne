package org.myfx.controls.aione.SimulatorGameService.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Json;
import org.myfx.controls.aione.SimulatorGameService.engine.util.Rand;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.DirectoryStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/**
 * 小世界核心引擎（原 Node `daemon.js` 的 Java 移植）。
 * 负责时钟推进、状态机维护、主动事件生成、存档恢复与调试 HTTP 控制口。
 */
public final class SimulatorEngine {
    private SimulatorEngine() {}

    // ── 命令行参数 ────────────────────────────────────────────────────────────
    static String[] ARGV = new String[0];
    static double SCALE = 1;
    static int PORT = 5789;
    static boolean RESET = false;
    static String START_CLOCK = "";
    static String START_DATE = "";
    static String START_WEEKDAY = "";
    static String WEATHER_OVERRIDE = "";
    static boolean JSON_OUT = false;
    static double FF_MIN = 0;
    static double TICK_MS = 1000;
    static double DT_MIN = 1000.0 / 60000.0;

    static Path BASE_OUT_DIR;
    static Path WORLDS_DIR;
    static Path OUT_DIR;
    static Path STATE_FILE;
    static Path EVENTS_FILE;
    static Path JOURNAL_DIR;
    static Path CONFIG_FILE;

    static Map<String, Object> PROFILE;
    static Map<String, Object> PERSONA;
    static Map<String, Object> cfg;

    static Map<String, Object> state;
    static WorldIdentity activeWorld;
    static final Map<String, WorldIdentity> worldIdentities = new LinkedHashMap<>();
    static int saveCounter = 0;
    static final List<OutputStream> sseClients = Collections.synchronizedList(new ArrayList<>());
    static final List<java.util.function.Consumer<Map<String, Object>>> eventListeners = new CopyOnWriteArrayList<>();
    static final Object LOCK = new Object();

    static final double SHARE_DRIVE_THRESHOLD = 0.45;
    static final double SHARE_DRIVE_TAU_MIN = 150;
    static final double REPEAT_RESET_MIN = 30.0;

    static String argVal(String name, String def) {
        for (String a : ARGV) {
            if (a.startsWith("--" + name + "=")) return a.substring(name.length() + 3);
        }
        for (int i = 0; i < ARGV.length; i++) {
            if (ARGV[i].equals("--" + name) && i + 1 < ARGV.length && !ARGV[i + 1].startsWith("--")) return ARGV[i + 1];
        }
        return def;
    }

    static boolean hasFlag(String name) {
        for (String a : ARGV) if (a.equals("--" + name)) return true;
        return false;
    }

    static double parseNum(String s, double def) {
        try {
            if (s == null || s.isEmpty()) return def;
            double v = Double.parseDouble(s);
            return Double.isFinite(v) ? v : def;
        } catch (Exception e) { return def; }
    }

    static double r3(double v) { return round3(v); }
    static double round1(double v) { return Js.round1(v); }

    static double pTick(double pPerMin) {
        return 1 - Math.pow(1 - clamp(pPerMin, 0, 1), DT_MIN);
    }

    static Map<String, Object> withState(Map<String, Object> evt) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("state", currentSnapshot());
        out.putAll(evt);
        return out;
    }

    // ── 小世界身份 / 多世界路由 ───────────────────────────────────────────────
    static WorldIdentity activeWorld() {
        if (activeWorld == null) activeWorld = WorldIdentity.DEFAULT;
        worldIdentities.put(activeWorld.id(), activeWorld);
        return activeWorld;
    }

    static Map<String, Object> worldIdentityView(WorldIdentity id) {
        WorldIdentity w = id == null ? WorldIdentity.DEFAULT : id;
        return obj("userId", w.userId(), "roleId", w.roleId(), "seed", w.seed(),
                "key", w.id(), "dir", w.dirName());
    }

    static Map<String, Object> worldIdentityView() {
        return worldIdentityView(activeWorld());
    }

    static Path worldDir(WorldIdentity id) {
        WorldIdentity w = id == null ? WorldIdentity.DEFAULT : id;
        if (w.isDefault()) return BASE_OUT_DIR;
        return WORLDS_DIR.resolve(w.dirName());
    }

    static void configureWorldPaths(WorldIdentity id) {
        OUT_DIR = worldDir(id);
        STATE_FILE = OUT_DIR.resolve("mind-state.json");
        EVENTS_FILE = OUT_DIR.resolve("events.jsonl");
        JOURNAL_DIR = OUT_DIR.resolve("journal");
        try { Files.createDirectories(OUT_DIR); Files.createDirectories(JOURNAL_DIR); } catch (Exception ignore) {}
    }

    static void applyStateCompat() {
        if (!state.containsKey("pendingBlockedReply")) state.put("pendingBlockedReply", null);
        if (!state.containsKey("pendingReplyCtx")) state.put("pendingReplyCtx", state.get("wakeReplyCtx"));
        if (!state.containsKey("world")) state.put("world", null);
        if (!state.containsKey("plan")) state.put("plan", null);
        if (!(state.get("directives") instanceof List<?>)) state.put("directives", new ArrayList<>());
        if (state.get("dirSeq") == null) state.put("dirSeq", 0);
        if (state.get("chat") == null) state.put("chat", obj("startedAt", null, "lastAt", null, "count", 0));
        if (!state.containsKey("lastBoredAt")) state.put("lastBoredAt", null);
        if (state.get("shareDrive") == null) state.put("shareDrive", 0.0);
        if (!state.containsKey("shareSrc")) state.put("shareSrc", null);
        if (!state.containsKey("lastSickShareAt")) state.put("lastSickShareAt", null);
        if (state.get("illness") == null) state.put("illness", Illness.createIllnessState());
        Map<String, Object> body = mget(state, "body");
        if (body != null && body.get("inner") instanceof Map<?, ?>) {
            Map<String, Object> inner = asMap(body.get("inner"));
            if (inner.get("sick") == null) inner.put("sick", 0.0);
            if (inner.get("fever") == null) inner.put("fever", 0.0);
        }
        Map<String, Object> em = mget(state, "emotion");
        if (em != null && em.get("boredom") == null) em.put("boredom", 0.10);
        if (em != null && em.get("togetherness") == null) em.put("togetherness", 0.0);
        if (!state.containsKey("cal0") || state.get("cal0") == null) {
            LocalDate now = LocalDate.now();
            state.put("cal0", obj("year", now.getYear(), "month", now.getMonthValue(), "day", now.getDayOfMonth()));
        }
        if (!state.containsKey("weatherOverride")) state.put("weatherOverride", null);
        if (!state.containsKey("weatherState")) state.put("weatherState", null);
    }

    /** 世界运行时随机种子：正常由 (userId, roleId) 决定；测试可通过 -Dmind.seed 覆盖。 */
    static long runtimeSeed(WorldIdentity id) {
        String prop = System.getProperty("mind.seed");
        if (prop != null && !prop.isEmpty()) {
            try {
                long base = Long.parseLong(prop);
                if (id == null || id.isDefault()) return base;
                return WorldIdentity.deriveSeed(id.userId() ^ base, id.roleId());
            } catch (Exception ignore) {}
        }
        return (id == null ? WorldIdentity.DEFAULT : id).seed();
    }

    static void restoreWorldRng() {
        WorldIdentity id = activeWorld();
        Rand.Source src = Rand.seeded(runtimeSeed(id));
        if (src instanceof Rand.Mulberry32 m && state != null) {
            Object savedSeed = state.get("runtimeSeed");
            Object savedRng = state.get("rngState");
            if (savedSeed instanceof Number ss && savedRng instanceof Number n
                    && ss.longValue() == runtimeSeed(id)) {
                m.restore(n.intValue());
            }
        }
        state.put("runtimeSeed", runtimeSeed(id));
        Rand.use(src);
    }

    /**
     * 切换到 (userId, roleId) 对应的世界；不存在则用该身份派生的种子新建。
     * 调用方必须持有 LOCK（或处于 initRuntime 单线程启动阶段）。
     */
    static void activateWorld(WorldIdentity id, boolean forceFresh) {
        WorldIdentity target = id == null ? WorldIdentity.DEFAULT : id;
        if (!forceFresh && state != null && target.equals(activeWorld)) return;
        if (state != null && activeWorld != null && !resettingRuntime) saveState();
        activeWorld = target;
        worldIdentities.put(target.id(), target);
        configureWorldPaths(target);
        Journal.init(obj("dir", JOURNAL_DIR.toString()));

        Map<String, Object> loaded = forceFresh ? null : loadState();
        boolean created = loaded == null;
        if (loaded != null) {
            state = loaded;
            applyStateCompat();
        } else {
            state = freshState(target);
            try { Files.writeString(EVENTS_FILE, "", StandardCharsets.UTF_8); } catch (Exception ignore) {}
            try { Journal.clearAll(); } catch (Exception ignore) {}
        }
        state.put("worldIdentity", worldIdentityView(target));
        restoreWorldRng();
        if (created) saveState();
    }

    static void activateWorld(WorldIdentity id) {
        activateWorld(id, false);
    }

    static void activateWorld(long userId, int roleId) {
        activateWorld(new WorldIdentity(userId, roleId), false);
    }

    private static boolean resettingRuntime = false;

    /** 扫描存档目录，列出需要推进的世界：默认世界 + 已有 world 目录 + 当前激活世界。 */
    static List<WorldIdentity> listWorlds() {
        LinkedHashMap<String, WorldIdentity> out = new LinkedHashMap<>();
        out.put(WorldIdentity.DEFAULT.id(), WorldIdentity.DEFAULT);
        if (WORLDS_DIR != null && Files.isDirectory(WORLDS_DIR)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(WORLDS_DIR)) {
                for (Path p : ds) {
                    if (!Files.isDirectory(p)) continue;
                    String name = p.getFileName().toString();
                    Matcher m = Pattern.compile("^u(\\d+)_r(\\d+)$").matcher(name);
                    if (!m.matches()) continue;
                    try {
                        WorldIdentity id = new WorldIdentity(Long.parseLong(m.group(1)), Integer.parseInt(m.group(2)));
                        out.put(id.id(), id);
                    } catch (Exception ignore) {}
                }
            } catch (Exception ignore) {}
        }
        for (WorldIdentity id : worldIdentities.values()) out.put(id.id(), id);
        if (activeWorld != null) out.put(activeWorld.id(), activeWorld);
        return new ArrayList<>(out.values());
    }

    /** 每个 tick 推进所有已存在/激活的小世界，避免两个角色只有一个在走时间。 */
    static void tickAll() {
        for (WorldIdentity id : listWorlds()) {
            synchronized (LOCK) {
                activateWorld(id);
                tick();
                saveState();
            }
        }
    }

    // ── 状态 ─────────────────────────────────────────────────────────────────
    static Map<String, Object> freshState() {
        return freshState(activeWorld());
    }

    static Map<String, Object> freshState(WorldIdentity identity) {
        WorldIdentity id = identity == null ? WorldIdentity.DEFAULT : identity;
        LocalDateTime now = LocalDateTime.now();
        double minuteOfDay = now.getHour() * 60 + now.getMinute();
        if (START_CLOCK.matches("^\\d{1,2}:\\d{2}$")) {
            String[] parts = START_CLOCK.split(":");
            int hh = Integer.parseInt(parts[0]), mm = Integer.parseInt(parts[1]);
            minuteOfDay = (hh % 24) * 60 + (mm % 60);
        }
        Map<String, Object> body = PhysioCore.createBody(obj("clockMin", minuteOfDay));
        Map<String, Object> cal0 = obj("year", now.getYear(), "month", now.getMonthValue(), "day", now.getDayOfMonth());
        Map<String, Object> parsedDate = Calendar.parseDate(START_DATE);
        if (parsedDate != null) cal0 = parsedDate;
        else if (START_WEEKDAY.matches("^[0-6]$")) {
            int target = Integer.parseInt(START_WEEKDAY);
            int wd = (int) num(Calendar.dateAt(cal0, 0), "weekday", 0);
            cal0 = Calendar.shiftDate(cal0, (target - wd + 7) % 7);
        }
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("version", 1);
        s.put("startedAt", Instant.now().toString());
        s.put("worldIdentity", worldIdentityView(id));
        s.put("seed", id.seed());
        s.put("mindMinutes", 0.0);
        s.put("cal0", cal0);
        s.put("weatherOverride", Calendar.WEATHERS.containsKey(WEATHER_OVERRIDE) ? WEATHER_OVERRIDE : null);
        s.put("weatherState", null);
        s.put("body", body);
        s.put("emotion", Emotion.createEmotion());
        s.put("sleep", Sleep.createSleepState());
        s.put("illness", Illness.createIllnessState());
        s.put("timers", obj("lastUserAt", null, "lastOutboundAt", null, "lastProactiveAt", null));
        s.put("proactiveToday", 0);
        s.put("dayIndex", Math.floor(minuteOfDay / 1440));
        s.put("unanswered", 0);
        s.put("awaitingReply", false);
        s.put("awaitingSince", null);
        s.put("followupSent", false);
        s.put("world", null);
        s.put("plan", null);
        s.put("directives", new ArrayList<>());
        s.put("dirSeq", 0);
        s.put("pendingBlockedReply", null);
        s.put("pendingReplyCtx", null);
        s.put("lastShareAt", null);
        s.put("lastSickShareAt", null);
        s.put("lastBoredAt", null);
        s.put("shareDrive", 0.0);
        s.put("shareSrc", null);
        s.put("chat", obj("startedAt", null, "lastAt", null, "count", 0));
        s.put("lastSemantic", null);
        s.put("semanticApplied", 0);
        s.put("lastSemanticCause", null);
        s.put("semanticCauseStreak", 0);
        s.put("lastSemanticAtMin", null);
        s.put("pendingSemantic", null);
        s.put("seq", 0);
        s.put("events", new ArrayList<>());
        return s;
    }

    static void saveState() {
        try {
            if (Rand.current() instanceof Rand.Mulberry32 m) state.put("rngState", m.state());
            if (activeWorld != null) state.put("worldIdentity", worldIdentityView(activeWorld));
            Map<String, Object> toSave = new LinkedHashMap<>(state);
            List<Object> events = asArr(state.get("events"));
            int from = Math.max(0, events.size() - 60);
            toSave.put("events", new ArrayList<>(events.subList(from, events.size())));
            Json.writeFile(STATE_FILE, Json.stringify(toSave));
        } catch (Exception e) {
            System.err.println("[save fail] " + e.getMessage());
        }
    }

    static Map<String, Object> loadState() {
        try {
            if (!Files.exists(STATE_FILE)) return null;
            ObjectMapper om = Json.mapper();
            JsonNode root = om.readTree(Files.readString(STATE_FILE, StandardCharsets.UTF_8));
            if (root == null || !root.isObject()) return null;
            @SuppressWarnings("unchecked")
            Map<String, Object> s = om.convertValue(root, LinkedHashMap.class);
            Object version = s.get("version");
            if (!(version instanceof Number n) || n.intValue() != 1 || s.get("body") == null || s.get("emotion") == null) return null;
            // 多世界身份需要长期保存；这里不再按 startedAt 做 6 小时过期丢弃。
            if (!s.containsKey("sleep") || s.get("sleep") == null) s.put("sleep", Sleep.createSleepState());
            if (!s.containsKey("illness") || s.get("illness") == null) s.put("illness", Illness.createIllnessState());
            Map<String, Object> body = mget(s, "body");
            if (body.get("inner") instanceof Map<?, ?>) {
                Map<String, Object> inner = asMap(body.get("inner"));
                if (inner.get("sleepDebt") == null) inner.put("sleepDebt", 0.0);
                if (inner.get("sick") == null) inner.put("sick", 0.0);
                if (inner.get("fever") == null) inner.put("fever", 0.0);
            }
            Map<String, Object> em = mget(s, "emotion");
            if (em != null && em.get("boredom") == null) em.put("boredom", 0.10);
            if (em != null && em.get("togetherness") == null) em.put("togetherness", 0.0);
            return s;
        } catch (Exception e) {
            return null;
        }
    }

    // ── 环境 ─────────────────────────────────────────────────────────────────
    static Map<String, Object> envNow() {
        double dayIdx = Math.floor(num(mget(state, "body"), "clockMin", 0) / 1440);
        return Calendar.envAt(mget(state, "cal0"), dayIdx, state.get("weatherOverride") == null ? null : String.valueOf(state.get("weatherOverride")));
    }

    static void ensureWeather(Map<String, Object> env) {
        Map<String, Object> prev = mget(state, "weatherState");
        Map<String, Object> date = mget(env, "date");
        Map<String, Object> weather = mget(env, "weather");
        if (prev != null && Objects.equals(prev.get("dateKey"), date.get("dateKey")) && Objects.equals(prev.get("id"), weather.get("id"))) return;
        boolean newDay = prev == null || !Objects.equals(prev.get("dateKey"), date.get("dateKey"));
        state.put("weatherState", obj("dateKey", date.get("dateKey"), "id", weather.get("id")));
        String desc = World.applyWeather(mget(state, "body"), weather);
        if (newDay) applyProfileCycle(str(date, "dateKey", ""));
        Map<String, Object> season = mget(env, "season");
        Map<String, Object> tempC = mget(weather, "tempC");
        emit(obj(
                "type", "weather",
                "date", date,
                "season", obj("id", season.get("id"), "name", season.get("name")),
                "weather", weather,
                "detail", str(date, "dateKey", "") + " " + str(date, "weekdayName", "") + " · " + str(season, "name", "") + " · "
                        + str(weather, "icon", "") + str(weather, "name", "") + " " + tempC.get("low") + "~" + tempC.get("high") + "℃（" + str(weather, "note", "") + "）｜" + desc,
                "state", currentSnapshot()));
    }

    static void applyProfileCycle(String dateKey) {
        Map<String, Object> eff = Profile.cycleEffects(PROFILE, dateKey);
        if (eff == null || eff.get("note") == null) return;
        Map<String, Object> b = mget(state, "body");
        Map<String, Object> S = mget(b, "secretions");
        Map<String, Object> N = mget(b, "inner");
        if (eff.get("stress") != null) N.put("stress", clamp(num(N, "stress", 0) + toNum(eff.get("stress"), 0), 0, 1));
        if (eff.get("energy") != null) N.put("energy", clamp(num(N, "energy", 0) + toNum(eff.get("energy"), 0), 0, 1));
        if (eff.get("serotonin") != null) S.put("serotonin", clamp(num(S, "serotonin", 0) + toNum(eff.get("serotonin"), 0), 0, 1.3));
        if (eff.get("endorphin") != null) S.put("endorphin", clamp(num(S, "endorphin", 0) + toNum(eff.get("endorphin"), 0), 0, 1.3));
        if (eff.get("dopamine") != null) S.put("dopamine", clamp(num(S, "dopamine", 0) + toNum(eff.get("dopamine"), 0), 0, 1.3));
        Map<String, Object> cyc = Profile.cycleAt(PROFILE, dateKey);
        state.put("profileCycle", obj("dateKey", dateKey, "day", cyc.get("day"), "phase", cyc.get("phase")));
        emit(obj("type", "profile", "kind", "cycle", "profile", Profile.view(PROFILE, dateKey),
                "detail", "🩸 " + eff.get("note"), "state", currentSnapshot()));
    }

    static Map<String, Object> currentActivity() {
        Map<String, Object> w = mget(state, "world");
        if (w == null || w.get("activityId") == null) return null;
        return World.ACTIVITIES.get(String.valueOf(w.get("activityId")));
    }

    static double stimulationNow() {
        Map<String, Object> b = mget(state, "body");
        if (bool(b, "sleeping")) return 0;
        Map<String, Object> w = mget(state, "world");
        String id = w == null || w.get("activityId") == null ? null : String.valueOf(w.get("activityId"));
        if (id == null) return 0.4;
        Map<String, Double> base = Map.ofEntries(
                Map.entry("gaming", 0.95), Map.entry("internet", 0.85), Map.entry("exercise", 0.80), Map.entry("hotspring", 0.70),
                Map.entry("class_am", 0.70), Map.entry("class_pm", 0.70), Map.entry("study", 0.65), Map.entry("homework", 0.60),
                Map.entry("walk", 0.55), Map.entry("breakfast", 0.50), Map.entry("lunch", 0.50), Map.entry("dinner", 0.50),
                Map.entry("commute_am", 0.35), Map.entry("commute_pm", 0.35), Map.entry("commute_night", 0.35),
                Map.entry("night_awake", 0.10), Map.entry("relax", 0.08), Map.entry("nap", 0.45), Map.entry("rest_sick", 0.12),
                Map.entry("cook", 0.55), Map.entry("laundry", 0.30), Map.entry("grocery", 0.50), Map.entry("club", 0.75),
                Map.entry("call", 0.60), Map.entry("hangout", 0.80));
        double cm = mod(num(b, "clockMin", 0), 1440);
        Map<String, Object> ov = w == null ? null : mget(w, "overlay");
        boolean ovOn = ov != null && cm >= num(ov, "from", 0) && cm < num(ov, "until", 0);
        return clamp(base.getOrDefault(id, 0.45) + (ovOn ? 0.20 : 0), 0, 1);
    }

    static Map<String, Object> overlayView(Map<String, Object> ov) {
        if (ov == null) return null;
        double cm = mod(num(mget(state, "body"), "clockMin", 0), 1440);
        double from = num(ov, "from", 0), until = num(ov, "until", 0);
        return obj("id", ov.get("id"), "name", ov.get("name"), "icon", ov.get("icon"),
                "from", PhysioCore.clockString(from), "until", PhysioCore.clockString(until),
                "minutes", until - from,
                "active", cm >= from && cm < until,
                "gain", ov.get("gain") == null ? null : ov.get("gain"));
    }

    static void applyOverlayTick(double clockMin) {
        Map<String, Object> w = mget(state, "world");
        Map<String, Object> ov = w == null ? null : mget(w, "overlay");
        if (ov == null) return;
        double mins = Math.min(DT_MIN, num(ov, "until", 0) - clockMin);
        if (mins > 0) {
            Overlays.applyPerHour(mget(state, "body"), ov, mins);
            double share = num(ov, "share", 0);
            if (share > 0) {
                double gain = share * (mins / 60);
                state.put("shareDrive", clamp(num(state, "shareDrive", 0) + gain, 0, 1));
                state.put("shareSrc", ov.get("id"));
            }
        }
    }

    static Map<String, Object> worldView() {
        Map<String, Object> w = mget(state, "world");
        if (w == null || w.get("activityId") == null) return null;
        Map<String, Object> a = currentActivity();
        Map<String, Object> place = obj("id", w.get("placeId"), "name", w.get("placeName"));
        Map<String, Object> act = obj(
                "id", w.get("activityId"),
                "name", a != null ? a.get("name") : w.get("activityId"),
                "canReply", a != null ? notFalse(a.get("canReply")) : true,
                "canProactive", a != null ? notFalse(a.get("canProactive")) : true,
                "by", w.get("by") == null ? null : w.get("by"),
                "gain", a != null ? a.get("gain") : null,
                "since", PhysioCore.clockString(num(w, "blockStart", 0)),
                "until", PhysioCore.clockString(num(w, "blockEnd", 0)));
        return obj("dayType", w.get("dayType"), "place", place, "activity", act, "overlay", overlayView(mget(w, "overlay")));
    }

    static Map<String, Object> replyGate() {
        Map<String, Object> b = mget(state, "body");
        Map<String, Object> act = currentActivity();
        if (act != null && Boolean.FALSE.equals(act.get("canReply"))) {
            String now = PhysioCore.clockString(num(b, "clockMin", 0));
            String until = PhysioCore.clockString(num(mget(state, "world"), "blockEnd", 0));
            Map<String, Object> place = World.PLACES.get(str(act, "place", ""));
            return obj("canReply", false, "code", act.get("id"),
                    "detail", "正在" + act.get("name") + (place != null ? "（" + place.get("name") + "）" : "") + "，" + now + "–" + until + "："
                            + (act.get("note") != null ? act.get("note") : "现在不方便回消息") + "；先记下，结束后补回");
        }
        if (bool(b, "sleeping")) {
            return obj("canReply", false, "code", "sleeping", "detail", "正在睡觉（" + PhysioCore.clockString(num(b, "clockMin", 0)) + "）：收到消息也不回复，醒来再补");
        }
        return obj("canReply", true, "code", null, "detail", null);
    }

    static Map<String, Object> currentSnapshot() {
        Map<String, Object> b = mget(state, "body");
        Map<String, Object> e = mget(state, "emotion");
        Map<String, Object> d = PhysioCore.derive(b);
        Map<String, Object> S = mget(b, "secretions");
        double now = num(state, "mindMinutes", 0);
        Map<String, Object> gate = replyGate();
        Map<String, Object> env = envNow();
        Map<String, Object> dt = mget(env, "date");
        Map<String, Object> season = mget(env, "season");
        Map<String, Object> weather = mget(env, "weather");

        Map<String, Object> date = obj(
                "year", dt.get("year"), "month", dt.get("month"), "day", dt.get("day"),
                "weekday", dt.get("weekday"), "weekdayName", dt.get("weekdayName"),
                "dateKey", dt.get("dateKey"), "dayOfYear", dt.get("dayOfYear"),
                "season", obj("id", season.get("id"), "name", season.get("name")), "seasonName", season.get("name"));
        Map<String, Object> wOut = obj(
                "id", weather.get("id"), "name", weather.get("name"), "icon", weather.get("icon"),
                "tempC", weather.get("tempC"), "outdoor", weather.get("outdoor"), "okOutdoor", weather.get("okOutdoor"),
                "wet", weather.get("wet"), "note", weather.get("note"));

        List<Object> pendingDirs = new ArrayList<>();
        for (Object o : asArr(state.get("directives"))) {
            Map<String, Object> dm = asMap(o);
            if ("pending".equals(dm.get("status"))) pendingDirs.add(directiveView(dm));
        }

        Map<String, Object> planOut = null;
        Map<String, Object> plan = mget(state, "plan");
        if (plan != null) {
            Map<String, Object> fb = mget(plan, "freeBlock");
            planOut = obj("dateKey", plan.get("dateKey"),
                    "homeworkDone", bool(plan, "homeworkDone"),
                    "counts", new LinkedHashMap<>(asMap(plan.get("today"))),
                    "freeUntil", fb != null ? PhysioCore.clockString(num(fb, "untilMin", 0)) : null,
                    "decisions", plan.get("decisions") == null ? 0 : plan.get("decisions"));
        }

        Map<String, Object> sleep = mget(state, "sleep");
        String mood;
        if (sleep != null && bool(sleep, "inNight") && "awake".equals(str(sleep, "mode", ""))) {
            Map<String, Object> wake = mget(sleep, "wake");
            boolean sleepy = wake != null && wake.get("sleepyAtMin") != null && now >= num(wake, "sleepyAtMin", 0);
            mood = sleepy ? "半夜醒着·很困" : "半夜醒着·睡不着";
        } else {
            mood = Emotion.moodLabel(e, b);
        }

        Map<String, Object> timers = mget(state, "timers");
        Map<String, Object> chat = mget(state, "chat");
        boolean chatActive = chat.get("lastAt") != null && now - num(chat, "lastAt", 0) <= num(cfg, "chatWindowMin", 12);
        return obj(
                "worldIdentity", worldIdentityView(),
                "clock", PhysioCore.clockString(num(b, "clockMin", 0)),
                "hour", r3(mod(num(b, "clockMin", 0), 1440) / 60),
                "sleeping", bool(b, "sleeping"),
                "date", date,
                "weather", wOut,
                "canReply", gate.get("canReply"),
                "replyBlock", bool(gate, "canReply") ? null : obj("code", gate.get("code"), "detail", gate.get("detail")),
                "world", worldView(),
                "directives", pendingDirs,
                "plan", planOut,
                "persona", obj("preset", PERSONA.get("preset"), "name", PERSONA.get("name"), "dials", new LinkedHashMap<>(asMap(PERSONA.get("dials")))),
                "profile", Profile.view(PROFILE, str(dt, "dateKey", "")),
                "mood", mood,
                "sleep", Sleep.view(state),
                "health", Illness.view(state),
                "emotion", Emotion.snapshotEmotion(e),
                "togetherness", r3(num(e, "togetherness", 0)),
                "shareDrive", r3(num(state, "shareDrive", 0)),
                "shareSrc", state.get("shareSrc") == null ? null : state.get("shareSrc"),
                "needs", obj("hunger", r3(num(d, "hunger", 0)), "thirst", r3(num(d, "thirst", 0)), "sleepiness", r3(num(d, "sleepiness", 0)),
                        "stress", r3(num(d, "stress", 0)), "energy", r3(num(d, "energy", 0)), "socialNeed", r3(num(d, "socialNeed", 0))),
                "growth", obj("knowledge", r3(num(d, "knowledge", 0))),
                "hormones", obj("ghrelin", r3(num(S, "ghrelin", 0)), "insulin", r3(num(S, "insulin", 0)), "adrenaline", r3(num(S, "adrenaline", 0)),
                        "cortisol", r3(num(S, "cortisol", 0)), "dopamine", r3(num(S, "dopamine", 0)), "serotonin", r3(num(S, "serotonin", 0)),
                        "oxytocin", r3(num(S, "oxytocin", 0)), "endorphin", r3(num(S, "endorphin", 0)), "melatonin", r3(num(S, "melatonin", 0)),
                        "saliva", r3(num(S, "saliva", 0)), "sweat", r3(num(S, "sweat", 0)), "tears", r3(num(S, "tears", 0))),
                "timers", obj(
                        "minutesSinceUser", timers.get("lastUserAt") == null ? null : round(now - num(timers, "lastUserAt", 0)),
                        "minutesSinceOutbound", timers.get("lastOutboundAt") == null ? null : round(now - num(timers, "lastOutboundAt", 0)),
                        "unanswered", state.get("unanswered"),
                        "awaitingReply", bool(state, "awaitingReply"),
                        "awaitingForMin", bool(state, "awaitingReply") && state.get("awaitingSince") != null ? round(now - num(state, "awaitingSince", 0)) : null,
                        "awaitingWindowMin", num(cfg, "ignoreAfterMin", 45),
                        "chat", obj("active", chatActive,
                                "count", chatActive ? chat.get("count") : 0,
                                "windowMin", num(cfg, "chatWindowMin", 12)),
                        "proactiveToday", state.get("proactiveToday")));
    }

    // ── 事件输出 ─────────────────────────────────────────────────────────────
    static Map<String, Object> emit(Map<String, Object> evt) {
        int seq = (int) num(state, "seq", 0) + 1;
        state.put("seq", seq);
        Map<String, Object> full = new LinkedHashMap<>();
        full.put("id", "evt-" + padStart(String.valueOf(seq), 4, '0'));
        full.put("ts", Instant.now().toString());
        full.put("simMinute", round1(num(state, "mindMinutes", 0)));
        full.put("clock", PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0)));
        full.putAll(evt);
        full.putIfAbsent("worldIdentity", worldIdentityView());

        List<Object> events = asArr(state.get("events"));
        events.add(full);
        while (events.size() > 120) events.remove(0);
        try { Journal.record(full); } catch (Exception ignore) {}

        String line = Json.stringify(full);
        try { Files.writeString(EVENTS_FILE, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (Exception ignore) {}
        synchronized (sseClients) {
            Iterator<OutputStream> it = sseClients.iterator();
            while (it.hasNext()) {
                OutputStream os = it.next();
                try {
                    os.write(("data: " + line + "\n\n").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                } catch (Exception ex) { it.remove(); }
            }
        }
        for (java.util.function.Consumer<Map<String, Object>> listener : eventListeners) {
            try { listener.accept(full); } catch (Exception ex) { System.err.println("[listener error] " + ex); }
        }
        printEvent(full);
        saveState();
        return full;
    }

    static void printEvent(Map<String, Object> evt) {
        if (FF_MIN > 0) return;
        if (JSON_OUT) { System.out.println(Json.stringify(evt)); return; }
        String head = "[" + evt.get("clock") + "]";
        String type = str(evt, "type", "");
        if ("proactive".equals(type)) {
            Map<String, Object> st = asMap(evt.get("state"));
            Map<String, Object> em = asMap(st.get("emotion"));
            Map<String, Object> needs = asMap(st.get("needs"));
            System.out.println(head + " 📤 主动消息 · " + evt.get("reason") + "（想说话 " + evt.get("urgency") + "）\n    动机：" + evt.get("motive")
                    + "\n    状态：" + st.get("mood") + "｜孤独 " + em.get("loneliness") + "｜饿 " + needs.get("hunger") + "｜困 " + needs.get("sleepiness"));
        } else if ("reaction".equals(type)) {
            String gate = bool(evt, "canReply") ? "" : "【canReply=false，不能回复】";
            System.out.println(head + " 💬 用户消息（" + evt.get("kind") + "）" + gate + "：" + evt.get("detail"));
        } else if ("activity".equals(type)) {
            Map<String, Object> place = asMap(evt.get("place"));
            System.out.println(head + " " + (bool(evt, "canReply") ? "✅" : "🚫") + " 事件（" + evt.get("activityId") + "）" + evt.get("activity") + " @ " + place.get("name")
                    + "｜能回复=" + evt.get("canReply") + " 能主动=" + evt.get("canProactive") + "｜" + evt.get("detail"));
        } else if ("weather".equals(type)) {
            System.out.println(head + " 🌤 天气：" + evt.get("detail"));
        } else if ("directive".equals(type)) {
            String kind = str(evt, "kind", "");
            String icon = "started".equals(kind) ? "⚡" : "expired".equals(kind) ? "⌛" : "already".equals(kind) ? "👌" : "📌";
            System.out.println(head + " " + icon + " 指令（" + kind + (evt.get("disposition") != null ? "/" + evt.get("disposition") : "") + "）：" + evt.get("detail"));
        } else if ("overlay".equals(type)) {
            System.out.println(head + " 📱 副事件 " + evt.get("detail"));
        } else if ("selfcare".equals(type)) {
            System.out.println(head + " 🍚 自理（" + evt.get("kind") + "）：" + evt.get("detail"));
        } else if ("disturbance".equals(type)) {
            System.out.println(head + " 🌙 睡眠扰动（" + evt.get("kind") + "）：" + evt.get("detail"));
        } else if ("illness".equals(type)) {
            System.out.println(head + " 🤒 疾病（" + evt.get("kind") + "）：" + evt.get("detail"));
        } else {
            System.out.println(head + " 🫀 " + evt.get("kind") + "：" + evt.get("detail"));
        }
    }

    // ── 用户发来消息 ─────────────────────────────────────────────────────────
    static Map<String, Object> applySemantic(Map<String, Object> verdict, Map<String, Object> opts) {
        if (opts == null) opts = new LinkedHashMap<>();
        if (verdict == null || Semantics.isNeutral(verdict)) return obj("applied", false, "desc", "", "deltas", obj(), "scales", null);
        double now = num(state, "mindMinutes", 0);
        boolean same = Objects.equals(state.get("lastSemanticCause"), verdict.get("cause"))
                && state.get("lastSemanticAtMin") != null && (now - num(state, "lastSemanticAtMin", 0)) <= REPEAT_RESET_MIN;
        int streak = same ? (int) num(state, "semanticCauseStreak", 1) + 1 : 1;
        state.put("semanticCauseStreak", streak);
        state.put("lastSemanticCause", verdict.get("cause"));
        state.put("lastSemanticAtMin", now);
        Map<String, Object> sv = Semantics.applyVerdict(mget(state, "emotion"), mget(state, "body"), verdict,
                obj("chatCount", opts.get("chatCount"), "streak", streak, "dials", PERSONA.get("dials")));
        if (bool(sv, "applied")) state.put("semanticApplied", (int) num(state, "semanticApplied", 0) + 1);
        Map<String, Object> last = new LinkedHashMap<>(Semantics.view(verdict));
        last.put("applied", bool(sv, "applied"));
        last.put("at", PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0)));
        last.put("text", opts.get("text") == null ? "" : opts.get("text"));
        last.put("streak", streak);
        last.put("scales", sv.get("scales"));
        last.put("deltas", sv.get("deltas"));
        state.put("lastSemantic", last);
        return sv;
    }

    static Map<String, Object> handleUserMessage(String text, String source, Object semRaw) {
        return handleUserMessageInternal(text, source, semRaw, false);
    }

    /**
     * 真实聊天消息入口：用户发来消息就一定代表“人在身边/刚有互动”，
     * 不受小世界当前答复闸门拦截，也不会留下待补回的阻塞消息。
     */
    static Map<String, Object> handleUserChat(String text, String source, Object semRaw) {
        return handleUserMessageInternal(text, source, semRaw, true);
    }

    private static Map<String, Object> handleUserMessageInternal(String text, String source, Object semRaw, boolean bypassReplyGate) {
        Map<String, Object> b = mget(state, "body");
        double now = num(state, "mindMinutes", 0);
        String clean = (text == null ? "" : text).replaceAll("\\s+", " ").trim();
        if (clean.length() > 200) clean = clean.substring(0, 200);
        if (clean.isEmpty()) return obj("ok", false, "error", "empty text");

        Map<String, Object> verdict = null;
        if (semRaw != null) {
            Map<String, Object> parsed = Semantics.normalize(semRaw);
            if (!bool(parsed, "ok")) return obj("ok", false, "error", "semantics: " + parsed.get("error"));
            verdict = mget(parsed, "verdict");
        }
        Map<String, Object> semView = verdict != null ? Semantics.view(verdict) : null;
        Map<String, Object> gate = replyGate();

        if (!bypassReplyGate && !bool(gate, "canReply")) {
            Map<String, Object> act = currentActivity();
            state.put("pendingBlockedReply", obj("at", PhysioCore.clockString(num(b, "clockMin", 0)), "text", clean, "atMin", now,
                    "code", gate.get("code"), "actName", act != null ? act.get("name") : "忙", "semantics", verdict));
            emit(obj("type", "reaction", "kind", "blocked",
                    "canReply", false, "replyBlock", obj("code", gate.get("code"), "detail", gate.get("detail")),
                    "source", source == null ? "api" : source, "userText", clean,
                    "semantic", semView, "semanticQueued", verdict != null && !bool(verdict, "neutral"),
                    "detail", gate.get("detail"), "state", currentSnapshot()));
            return obj("ok", true, "canReply", false, "replyBlock", obj("code", gate.get("code"), "detail", gate.get("detail")),
                    "queued", true, "semantics", semView);
        }

        boolean wasAwaiting = bool(state, "awaitingReply");
        boolean wasIgnored = num(state, "unanswered", 0) > 0 || num(mget(state, "emotion"), "dejection", 0) > 0.3;
        boolean wasWaitingOrIgnored = wasAwaiting || wasIgnored;
        double waitedMin = wasAwaiting && state.get("awaitingSince") != null ? now - num(state, "awaitingSince", 0) : 0;
        // 真实聊天已经回应了用户；之前因忙碌/睡觉暂存的待补回消息不再补发，避免重复。
        if (bypassReplyGate) {
            state.put("pendingBlockedReply", null);
            state.put("pendingSemantic", null);
        }
        if (state.get("pendingReplyCtx") != null) state.put("pendingReplyCtx", null);
        Map<String, Object> timers = mget(state, "timers");
        timers.put("lastUserAt", now);
        // 注意：用户消息不刷新 lastOutboundAt。它只表示 AI 上一次真正主动发消息的时间，
        // 否则用户一说话就会把主动消息冷却时间重新顶满。
        state.put("awaitingReply", false);
        state.put("awaitingSince", null);
        state.put("unanswered", 0);
        state.put("followupSent", false);
        state.put("shareDrive", num(state, "shareDrive", 0) * 0.35);
        Map<String, Object> sleep = mget(state, "sleep");
        if (sleep != null && bool(sleep, "inNight") && "awake".equals(str(sleep, "mode", ""))) Sleep.noteUserReplied(state);

        Map<String, Object> chat = mget(state, "chat");
        Double gapUser = chat.get("lastAt") == null ? null : now - num(chat, "lastAt", 0);
        boolean inChatWindow = gapUser != null && gapUser <= num(cfg, "chatWindowMin", 12);
        int chatCount = inChatWindow ? (int) num(chat, "count", 0) + 1 : 1;
        chat.put("count", chatCount);
        if (!inChatWindow) chat.put("startedAt", now);
        chat.put("lastAt", now);
        String tone = verdict != null ? Semantics.tone(str(verdict, "cause", null)) : null;
        String causeLabel = verdict != null && verdict.get("cause") != null ? str(Semantics.view(verdict), "label", "") : null;
        Map<String, Object> appraiseOpts = obj("chatCount", chatCount, "chatMinutes", round(now - num(chat, "startedAt", 0)),
                "waitedMin", waitedMin, "tone", tone, "causeLabel", causeLabel);

        String desc = wasWaitingOrIgnored
                ? Emotion.appraiseUserReplied(mget(state, "emotion"), b, appraiseOpts)
                : Emotion.appraiseUserMessage(mget(state, "emotion"), b, appraiseOpts);

        Map<String, Object> semEffect = null;
        if (verdict != null) {
            Map<String, Object> sv = applySemantic(verdict, obj("chatCount", chatCount, "text", clean));
            if (bool(sv, "applied")) {
                desc = desc + "｜" + sv.get("desc");
                semEffect = sv;
            }
        }
        String comfortDesc = null;
        if (verdict != null && ("care".equals(verdict.get("cause")) || "affection".equals(verdict.get("cause"))) && Illness.isSick(state)) {
            comfortDesc = Illness.comfort(state, str(verdict, "cause", ""));
            if (comfortDesc != null && !comfortDesc.isEmpty()) desc = desc + "｜" + comfortDesc;
        }
        Map<String, Object> snap = currentSnapshot();
        String kind = wasWaitingOrIgnored ? "user_replied" : "user_message";
        emit(obj("type", "reaction", "kind", kind,
                "canReply", true, "replyBlock", null,
                "source", source == null ? "api" : source, "userText", clean, "detail", desc, "state", snap,
                "semantic", semView, "semanticApplied", semEffect != null && bool(semEffect, "applied"),
                "semanticDeltas", semEffect != null ? semEffect.get("deltas") : null,
                "comfort", comfortDesc));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true); out.put("canReply", true); out.put("replyBlock", null);
        out.put("reaction", obj("kind", kind, "detail", desc));
        out.put("semantics", semView);
        out.put("comfort", comfortDesc);
        if (semEffect != null) out.put("semanticEffect", obj("applied", true, "deltas", semEffect.get("deltas"), "scales", semEffect.get("scales")));
        else if (verdict != null) out.put("semanticEffect", obj("applied", false));
        else out.put("semanticEffect", null);
        return out;
    }

    // ── 睡 / 醒 ──────────────────────────────────────────────────────────────
    static void handleWake() {
        String desc = Emotion.appraiseWake(mget(state, "emotion"), mget(state, "body"));
        Map<String, Object> sleep = mget(state, "sleep");
        if (sleep != null) sleep.put("morningWakeHandled", true);
        emit(obj("type", "emotion", "kind", "wake", "detail", desc, "state", currentSnapshot()));
        if (state.get("pendingSemantic") != null) {
            Map<String, Object> v = asMap(state.get("pendingSemantic"));
            state.put("pendingSemantic", null);
            Map<String, Object> sv = applySemantic(v, obj("chatCount", 1));
            if (bool(sv, "applied")) {
                emit(obj("type", "reaction", "kind", "semantic", "applied", true, "queuedFrom", "sleep",
                        "detail", "（睡着时后补的语义判定，醒来生效）" + sv.get("desc"), "semantic", Semantics.view(v),
                        "state", currentSnapshot()));
            }
        }
    }

    static Map<String, Object> handleSemantic(Map<String, Object> body) {
        if (body == null) return obj("ok", false, "error", "body 必须是 JSON 对象（{ \"semantics\": {...} } 或直接给结构体）");
        Object raw = body.get("semantics") != null ? body.get("semantics")
                : body.get("verdict") != null ? body.get("verdict")
                : body.get("analysis") != null ? body.get("analysis")
                : body.get("meaning") != null ? body.get("meaning") : body;
        Map<String, Object> parsed = Semantics.normalize(raw);
        if (!bool(parsed, "ok")) return obj("ok", false, "error", parsed.get("error"));
        Map<String, Object> v = mget(parsed, "verdict");
        Map<String, Object> semView = Semantics.view(v);
        if (Semantics.isNeutral(v)) return obj("ok", true, "applied", false, "neutral", true, "semantics", semView);

        if (state.get("pendingBlockedReply") != null) {
            asMap(state.get("pendingBlockedReply")).put("semantics", v);
            return obj("ok", true, "applied", false, "queued", true, "queue", "pendingBlockedReply", "semantics", semView);
        }
        if (bool(mget(state, "body"), "sleeping")) {
            state.put("pendingSemantic", v);
            return obj("ok", true, "applied", false, "queued", true, "queue", "sleep", "semantics", semView);
        }
        Map<String, Object> sv = applySemantic(v, obj("chatCount", num(mget(state, "chat"), "count", 0) == 0 ? 1 : num(mget(state, "chat"), "count", 0),
                "text", body.get("text") == null ? "" : String.valueOf(body.get("text")).substring(0, Math.min(200, String.valueOf(body.get("text")).length()))));
        if (!bool(sv, "applied")) return obj("ok", true, "applied", false, "neutral", true, "semantics", semView);
        String comfortDesc = null;
        if (("care".equals(v.get("cause")) || "affection".equals(v.get("cause"))) && Illness.isSick(state)) comfortDesc = Illness.comfort(state, str(v, "cause", ""));
        String userText = body.get("text") == null ? "" : String.valueOf(body.get("text"));
        if (userText.length() > 200) userText = userText.substring(0, 200);
        emit(obj("type", "reaction", "kind", "semantic", "applied", true,
                "detail", comfortDesc != null && !comfortDesc.isEmpty() ? sv.get("desc") + "｜" + comfortDesc : sv.get("desc"),
                "semantic", semView, "semanticDeltas", sv.get("deltas"),
                "source", body.get("source") != null ? body.get("source") : (v.get("source") != null ? v.get("source") : "api"),
                "userText", userText, "state", currentSnapshot()));
        return obj("ok", true, "applied", true, "semantics", semView,
                "effect", obj("deltas", sv.get("deltas"), "scales", sv.get("scales")),
                "desc", sv.get("desc"), "comfort", comfortDesc);
    }

    // ── 小世界执行器 ─────────────────────────────────────────────────────────
    static void tickWorld() {
        Map<String, Object> b = mget(state, "body");
        double dayIdx = Math.floor(num(b, "clockMin", 0) / 1440);
        double clockMin = mod(num(b, "clockMin", 0), 1440);
        Map<String, Object> env = envNow();
        String dayType = str(env, "dayType", "");
        Map<String, Object> season = mget(env, "season");
        String seasonId = str(season, "id", "");
        Map<String, Object> weather = mget(env, "weather");
        Map<String, Object> w = mget(state, "world");

        ensureWeather(env);
        b.put("wakeHour", (360 + num(season, "wakeShift", 0)) / 60.0);

        Map<String, Object> plan = mget(state, "plan");
        String dateKey = str(mget(env, "date"), "dateKey", "");
        if (plan == null || !Objects.equals(plan.get("dateKey"), dateKey)) {
            Map<String, Object> newPlan = new LinkedHashMap<>();
            newPlan.put("dateKey", dateKey);
            newPlan.put("today", new LinkedHashMap<>());
            newPlan.put("homeworkDone", false);
            newPlan.put("freeBlock", null);
            newPlan.put("lastDone", plan != null && plan.get("lastDone") != null ? new LinkedHashMap<>(asMap(plan.get("lastDone"))) : new LinkedHashMap<>());
            newPlan.put("decisions", plan != null && plan.get("decisions") != null ? plan.get("decisions") : 0);
            state.put("plan", newPlan);
            plan = newPlan;
        }
        Map<String, Object> anchor = Planner.anchorAt(clockMin, dayType, seasonId);

        Map<String, Object> sleep = mget(state, "sleep");
        if (sleep != null && bool(sleep, "inNight")) {
            double wakeMin = 360 + num(season, "wakeShift", 0);
            boolean inSleepAnchor = anchor != null && "sleeping".equals(anchor.get("id"));
            Map<String, Object> finalEnv = env;
            Map<String, Object> ctx = obj("dtMin", DT_MIN, "now", num(state, "mindMinutes", 0), "clockMin", clockMin, "wakeMin", wakeMin,
                    "inSleepAnchor", inSleepAnchor, "env", env, "dials", PERSONA.get("dials"), "nightReach", cfg.get("nightReach"),
                    "emit", (Sleep.Emitter) evt -> emit(withState(evt)),
                    "enterActivity", (Sleep.EnterActivity) (id, from, to, meta) -> enterActivity(id, obj("from", from, "to", to), finalEnv, meta));
            boolean hold = Sleep.tick(state, ctx);
            if (hold) return;
        }

        Map<String, Object> runDir = tickDirectives(clockMin, dayIdx, anchor, plan);

        String actId = null;
        Map<String, Object> blk = null;
        String by = "anchor", why = "";
        String altFrom = null;
        Double score = null;
        String directiveId = null;

        if (runDir != null) {
            Map<String, Object> chosen = directiveBlock(runDir, clockMin, dayType, seasonId);
            actId = str(chosen, "actId", null);
            blk = mget(chosen, "blk");
            by = "directive";
            why = str(chosen, "why", "");
            directiveId = str(runDir, "id", null);
            Map<String, Object> today = mget(plan, "today");
            today.put(actId, num(today, actId, 0) + 1);
            if ("homework".equals(actId)) plan.put("homeworkDone", true);
            plan.put("freeBlock", obj("id", actId, "by", "directive", "startMin", blk.get("from"), "untilMin", blk.get("to"),
                    "dayIndex", dayIdx, "why", why, "score", null, "altFrom", null,
                    "minutes", num(blk, "to", 0) - num(blk, "from", 0), "directiveId", directiveId));
            plan.put("decisions", num(plan, "decisions", 0) + 1);
            runDir.put("status", "done");
            runDir.put("startedAtMin", num(state, "mindMinutes", 0));
            runDir.put("startedClock", PhysioCore.clockString(num(b, "clockMin", 0)));
            runDir.put("startedUntil", PhysioCore.clockString(num(blk, "to", 0)));
        } else if (anchor != null) {
            actId = str(anchor, "id", null);
            blk = obj("from", anchor.get("from"), "to", anchor.get("to"));
            by = "anchor";
            plan.put("freeBlock", null);
        } else {
            Map<String, Object> fb = mget(plan, "freeBlock");
            boolean fbValid = fb != null && fb.get("dayIndex") != null && Math.abs(num(fb, "dayIndex", -999) - dayIdx) < 1e-9
                    && clockMin >= num(fb, "startMin", 0) && clockMin < num(fb, "untilMin", 0);
            if (fbValid) {
                actId = str(fb, "id", null);
                blk = obj("from", fb.get("startMin"), "to", fb.get("untilMin"));
                by = fb.get("by") == null ? "planner" : str(fb, "by", "planner");
                why = str(fb, "why", "");
                altFrom = fb.get("altFrom") == null ? null : str(fb, "altFrom", null);
                score = fb.get("score") == null ? null : toNum(fb.get("score"), 0);
                directiveId = fb.get("directiveId") == null ? null : str(fb, "directiveId", null);
            } else {
                Map<String, Object> d = PhysioCore.derive(b);
                double untilNextAnchor = Planner.nextAnchorStart(clockMin, dayType, seasonId);
                double capTo = untilNextAnchor - clockMin;
                Double pendDue = nextPendingDirectiveDue();
                if (pendDue != null && pendDue > num(state, "mindMinutes", 0)) {
                    capTo = Math.min(capTo, Math.max(1, Math.floor(pendDue - num(state, "mindMinutes", 0))));
                }
                int decisions = (int) num(plan, "decisions", 0);
                Rand.Source rng = Planner.rngFor(dateKey, decisions);
                Map<String, Object> ch = Planner.chooseNext(obj(
                        "clockMin", clockMin, "dayType", dayType, "seasonId", seasonId, "weather", weather, "dateKey", dateKey,
                        "needs", d, "emotion", state.get("emotion"),
                        "today", plan.get("today") == null ? new LinkedHashMap<>() : plan.get("today"),
                        "homeworkDone", bool(plan, "homeworkDone"),
                        "untilNextAnchor", clockMin + capTo, "lastActivityId", w != null ? w.get("activityId") : null,
                        "dayIndex", dayIdx, "lastDone", plan.get("lastDone") == null ? new LinkedHashMap<>() : plan.get("lastDone")), rng);
                actId = str(ch, "id", null);
                altFrom = ch.get("altFrom") == null ? null : str(ch, "altFrom", null);
                why = str(ch, "why", "");
                score = ch.get("score") == null ? null : toNum(ch.get("score"), 0);
                double minutes = Math.max(1, Math.min(num(ch, "minutes", 30), capTo));
                double endMin = Math.min(1440, clockMin + minutes);
                blk = obj("from", clockMin, "to", endMin);
                plan.put("freeBlock", obj("id", actId, "by", "planner", "startMin", clockMin, "untilMin", endMin, "dayIndex", dayIdx,
                        "why", why, "score", ch.get("score"), "altFrom", altFrom, "minutes", endMin - clockMin));
                plan.put("decisions", decisions + 1);
                by = "planner";
            }
            if (World.badWeatherFor(World.ACTIVITIES.get(actId), weather)) {
                altFrom = actId;
                actId = World.weatherAlt(actId, weather);
            }
        }

        Map<String, Object> act = World.ACTIVITIES.get(actId);
        if (act == null) return;
        boolean same = w != null && Objects.equals(w.get("activityId"), actId) && Objects.equals(w.get("placeId"), act.get("place"))
                && (Objects.equals(toNum(w.get("blockStart"), -1), num(blk, "from", 0)) || "sleeping".equals(actId));
        if (same) {
            if ("sleeping".equals(actId)) w.put("blockStart", blk.get("from"));
            w.put("blockEnd", blk.get("to"));
            w.put("seasonId", seasonId);
            w.put("weatherId", weather.get("id"));
            w.put("dateKey", dateKey);
            w.put("by", by);
            w.put("directiveId", directiveId);
            if (!why.isEmpty()) w.put("why", why);
            World.applyPerHour(b, act, DT_MIN);
            applyOverlayTick(clockMin);
            return;
        }
        if (runDir == null && "planner".equals(by)) {
            Map<String, Object> today = mget(plan, "today");
            today.put(actId, num(today, actId, 0) + 1);
            if ("homework".equals(actId)) plan.put("homeworkDone", true);
            if ("cook".equals(actId)) {
                String meal = clockMin < 900 ? "lunch" : "dinner";
                today.put(meal, num(today, meal, 0) + 1);
            }
            if (!(plan.get("lastDone") instanceof Map<?, ?>)) plan.put("lastDone", new LinkedHashMap<>());
            mget(plan, "lastDone").put(actId, dayIdx);
        }
        enterActivity(actId, blk, env, obj("by", by, "why", why, "score", score, "altFrom", altFrom, "directiveId", directiveId));
        if (runDir != null) {
            emit(obj("type", "directive", "kind", "started",
                    "directive", directiveView(runDir),
                    "detail", "执行指令 " + runDir.get("id") + "：" + runDir.get("label") + "（" + runDir.get("activityName") + "）→ "
                            + PhysioCore.clockString(num(blk, "from", 0)) + "–" + PhysioCore.clockString(num(blk, "to", 0))
                            + (!str(runDir, "reason", "").isEmpty() ? "｜原因：" + runDir.get("reason") : ""),
                    "state", currentSnapshot()));
        }
        World.applyPerHour(b, act, DT_MIN);
        applyOverlayTick(clockMin);
    }

    // ── 指令 ─────────────────────────────────────────────────────────────────
    static String clockAtMind(double m) {
        return PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0) + (m - num(state, "mindMinutes", 0)));
    }

    static Map<String, Object> directiveView(Map<String, Object> d) {
        double now = num(state, "mindMinutes", 0);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", d.get("id"));
        out.put("action", d.get("action"));
        out.put("activityId", d.get("activityId"));
        out.put("activity", d.get("activityName"));
        out.put("label", d.get("label"));
        out.put("status", d.get("status"));
        out.put("disposition", d.get("disposition"));
        out.put("receivedAt", d.get("receivedClock"));
        out.put("delayMin", d.get("delayMin"));
        out.put("dueAt", clockAtMind(num(d, "dueMin", 0)));
        out.put("dueInMin", Math.max(0, round(num(d, "dueMin", 0) - now)));
        out.put("ttlMin", d.get("ttlMin"));
        out.put("remainingTtlMin", Math.max(0, round(num(d, "receivedAtMin", 0) + num(d, "ttlMin", 0) - now)));
        out.put("suspendedBy", d.get("suspendedBy") == null ? null : d.get("suspendedBy"));
        out.put("reason", (d.get("reason") == null || String.valueOf(d.get("reason")).isEmpty()) ? null : d.get("reason"));
        out.put("source", d.get("source"));
        out.put("startedAt", d.get("startedClock") == null ? null : d.get("startedClock"));
        out.put("until", d.get("startedUntil") == null ? null : d.get("startedUntil"));
        return out;
    }

    static Double nextPendingDirectiveDue() {
        Double min = null;
        for (Object o : asArr(state.get("directives"))) {
            Map<String, Object> d = asMap(o);
            if ("pending".equals(d.get("status"))) {
                double due = num(d, "dueMin", 0);
                if (min == null || due < min) min = due;
            }
        }
        return min;
    }

    static Map<String, Object> tickDirectives(double clockMin, double dayIdx, Map<String, Object> anchor, Map<String, Object> plan) {
        List<Object> dirs = asArr(state.get("directives"));
        if (dirs.isEmpty()) return null;
        double now = num(state, "mindMinutes", 0);
        List<Map<String, Object>> pending = new ArrayList<>();
        for (Object o : dirs) {
            Map<String, Object> d = asMap(o);
            if ("pending".equals(d.get("status"))) pending.add(d);
        }
        if (pending.isEmpty()) return null;

        for (Map<String, Object> d : pending) {
            if (now - num(d, "receivedAtMin", 0) > num(d, "ttlMin", 0)) {
                d.put("status", "expired");
                d.put("resolvedAtMin", now);
                d.put("resolvedClock", PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0)));
                emit(obj("type", "directive", "kind", "expired", "directive", directiveView(d),
                        "detail", "指令 " + d.get("id") + "（" + d.get("label") + "→" + d.get("activityName") + "）悬挂 "
                                + Js.numStr(round(now - num(d, "receivedAtMin", 0))) + " 分钟仍轮不到，作废",
                        "state", currentSnapshot()));
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (Object o : dirs) {
            Map<String, Object> d = asMap(o);
            if ("pending".equals(d.get("status"))) list.add(d);
        }
        if (list.isEmpty()) return null;
        list.sort((a, b) -> {
            int c = Double.compare(num(a, "dueMin", 0), num(b, "dueMin", 0));
            if (c != 0) return c;
            return str(a, "id", "").compareTo(str(b, "id", ""));
        });

        Map<String, Object> fb = plan == null ? null : mget(plan, "freeBlock");
        boolean fbValid = fb != null && fb.get("dayIndex") != null && Math.abs(num(fb, "dayIndex", -999) - dayIdx) < 1e-9
                && clockMin >= num(fb, "startMin", 0) && clockMin < num(fb, "untilMin", 0);
        String curActId = anchor != null ? str(anchor, "id", null) : (fbValid ? str(fb, "id", null) : null);
        Map<String, Object> curAct = curActId != null ? World.ACTIVITIES.get(curActId) : null;
        boolean interruptible = anchor == null && !(curAct != null && Boolean.FALSE.equals(curAct.get("canReply")))
                && !(fb != null && "anchor".equals(fb.get("by")));

        for (Map<String, Object> d : list) {
            Map<String, Object> dyn = bool(d, "dynamic") ? Directives.resolveDynamic(str(d, "action", ""), clockMin) : null;
            String targetId = dyn != null ? str(dyn, "activityId", null) : str(d, "activityId", null);
            if (Objects.equals(curActId, targetId)) {
                d.put("activityId", targetId);
                if (dyn != null) d.put("activityName", dyn.get("activityName"));
                d.put("status", "done");
                d.put("disposition", "already");
                d.put("resolvedAtMin", now);
                d.put("resolvedClock", PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0)));
                emit(obj("type", "directive", "kind", "already", "directive", directiveView(d),
                        "detail", "指令 " + d.get("id") + "（" + d.get("label") + "）：已经在「" + d.get("activityName") + "」里了，不用再插",
                        "state", currentSnapshot()));
                return null;
            }
            if (now < num(d, "dueMin", 0)) continue;
            if (!interruptible) continue;
            return d;
        }
        return null;
    }

    static Map<String, Object> directiveBlock(Map<String, Object> d, double clockMin, String dayType, String seasonId) {
        Map<String, Object> dyn = bool(d, "dynamic") ? Directives.resolveDynamic(str(d, "action", ""), clockMin) : null;
        if (dyn != null) {
            d.put("activityId", dyn.get("activityId"));
            d.put("activityName", dyn.get("activityName"));
        }
        String actId = str(d, "activityId", null);
        double nextStart = Planner.nextAnchorStart(clockMin, dayType, seasonId);
        double minutes;
        if ("sleeping".equals(actId)) minutes = 1440 - clockMin;
        else {
            Planner.Cand cand = null;
            for (Planner.Cand c : Planner.CANDIDATES) if (c.id.equals(actId)) { cand = c; break; }
            double lo = cand != null ? cand.durLo : 30, hi = cand != null ? cand.durHi : 50;
            minutes = round(lo + Rand.next() * (hi - lo));
        }
        double endMin = Math.min(1440, clockMin + minutes);
        if (endMin > nextStart) endMin = nextStart;
        if (endMin <= clockMin) endMin = Math.min(1440, clockMin + 1);
        String why = "听你的，" + d.get("label") + (!str(d, "reason", "").isEmpty() ? "（" + d.get("reason") + "）" : "");
        return obj("actId", actId, "blk", obj("from", clockMin, "to", endMin), "why", why);
    }

    static Map<String, Object> handleDirective(Map<String, Object> body) {
        Map<String, Object> b = mget(state, "body");
        double now = num(state, "mindMinutes", 0);
        double clockMin = mod(num(b, "clockMin", 0), 1440);
        Map<String, Object> env = envNow();
        Map<String, Object> parsed = Directives.normalize(body, obj("clockMin", clockMin));
        if (!bool(parsed, "ok")) return obj("ok", false, "error", parsed.get("error"));
        Map<String, Object> n = mget(parsed, "directive");

        int dirSeq = (int) num(state, "dirSeq", 0) + 1;
        state.put("dirSeq", dirSeq);
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("id", "dir-" + padStart(String.valueOf(dirSeq), 4, '0'));
        d.put("action", n.get("action"));
        d.put("activityId", n.get("activityId"));
        d.put("activityName", n.get("activityName"));
        d.put("label", n.get("label"));
        d.put("dynamic", bool(n, "dynamic"));
        d.put("delayMin", n.get("delayMin"));
        d.put("dueMin", now + num(n, "delayMin", 0));
        d.put("ttlMin", n.get("ttlMin"));
        d.put("reason", n.get("reason"));
        d.put("source", n.get("source"));
        d.put("receivedAtMin", now);
        d.put("receivedClock", PhysioCore.clockString(num(b, "clockMin", 0)));
        d.put("status", "pending");
        d.put("disposition", null);
        d.put("suspendedBy", null);
        d.put("startedAtMin", null);
        d.put("startedClock", null);
        d.put("startedUntil", null);

        Map<String, Object> anchor = Planner.anchorAt(clockMin, str(env, "dayType", ""), str(mget(env, "season"), "id", ""));
        Map<String, Object> act = currentActivity();
        Map<String, Object> w = mget(state, "world");
        String curId = w == null ? null : str(w, "activityId", null);
        if (Objects.equals(curId, d.get("activityId"))) {
            d.put("status", "done");
            d.put("disposition", "already");
        } else if (anchor == null && !(act != null && Boolean.FALSE.equals(act.get("canReply")))
                && !(w != null && "anchor".equals(w.get("by")))) {
            d.put("disposition", "scheduled");
        } else {
            d.put("disposition", "suspended");
            if (anchor != null) {
                Map<String, Object> aa = World.ACTIVITIES.get(str(anchor, "id", ""));
                d.put("suspendedBy", obj("kind", "anchor", "code", anchor.get("id"),
                        "name", aa != null ? aa.get("name") : anchor.get("id"),
                        "until", PhysioCore.clockString(num(anchor, "to", 0))));
            } else if (act != null) {
                d.put("suspendedBy", obj("kind", "activity", "code", act.get("id"), "name", act.get("name"),
                        "until", w != null ? PhysioCore.clockString(num(w, "blockEnd", 0)) : null));
            }
        }
        List<Object> dirs = asArr(state.get("directives"));
        dirs.add(d);
        List<Map<String, Object>> resolved = new ArrayList<>();
        for (Object o : dirs) {
            Map<String, Object> x = asMap(o);
            if (!"pending".equals(x.get("status"))) resolved.add(x);
        }
        if (resolved.size() > 30) {
            Set<Object> drop = new HashSet<>();
            for (int i = 0; i < resolved.size() - 30; i++) drop.add(resolved.get(i).get("id"));
            dirs.removeIf(o -> drop.contains(asMap(o).get("id")));
        }
        Map<String, Object> view = directiveView(d);
        String dispText = "already".equals(d.get("disposition")) ? "已经在「" + d.get("activityName") + "」里了，不用插"
                : "scheduled".equals(d.get("disposition")) ? "已排定：约 " + Js.numStr(toNum(d.get("delayMin"), 0)) + " 分钟后（" + view.get("dueAt") + "）打断当前活动，" + d.get("label")
                : "当前在「" + (d.get("suspendedBy") != null ? asMap(d.get("suspendedBy")).get("name") : "忙") + "」不能打断，指令先悬挂，等结束了再执行（最多挂 " + Js.numStr(toNum(d.get("ttlMin"), 0)) + " 分钟）";
        emit(obj("type", "directive", "kind", "accepted", "disposition", d.get("disposition"), "directive", view,
                "detail", d.get("id") + " " + d.get("action") + "→" + d.get("activityName") + "｜" + dispText,
                "state", currentSnapshot()));
        return obj("ok", true, "accepted", true, "directive", view,
                "now", obj("clock", PhysioCore.clockString(num(b, "clockMin", 0)), "activityId", curId,
                        "activity", act != null ? act.get("name") : null,
                        "canInterrupt", !"suspended".equals(d.get("disposition"))));
    }

    static void enterActivity(String actId, Map<String, Object> blk, Map<String, Object> env, Map<String, Object> meta) {
        if (meta == null) meta = new LinkedHashMap<>();
        Map<String, Object> b = mget(state, "body");
        Map<String, Object> act = World.ACTIVITIES.get(actId);
        if (act == null) return;
        Map<String, Object> place = World.PLACES.get(str(act, "place", ""));
        Map<String, Object> prev = mget(state, "world");
        String by = meta.get("by") == null ? "anchor" : str(meta, "by", "anchor");
        String why = str(meta, "why", "");
        Object score = meta.get("score");
        String altFrom = meta.get("altFrom") == null ? null : str(meta, "altFrom", null);
        String directiveId = meta.get("directiveId") == null ? null : str(meta, "directiveId", null);
        double clockMin = mod(num(b, "clockMin", 0), 1440);
        Map<String, Object> season = mget(env, "season");
        double wakeMin = 360 + num(season, "wakeShift", 0);
        Map<String, Object> weather = mget(env, "weather");

        Map<String, Object> sleepState = mget(state, "sleep");
        if (sleepState != null && bool(sleepState, "inNight") && !"sleeping".equals(actId) && !"night_awake".equals(actId)) {
            Sleep.endNight(state, obj("now", num(state, "mindMinutes", 0), "clockMin", clockMin, "env", env,
                    "emit", (Sleep.Emitter) evt -> emit(withState(evt))));
            if (!bool(sleepState, "morningWakeHandled")) handleWake();
        }
        if (prev != null && "sleeping".equals(prev.get("activityId")) && !"sleeping".equals(actId) && bool(b, "sleeping")) {
            PhysioCore.applyStimulus(b, "wake");
        }
        List<String> notes = new ArrayList<>();
        for (Object eff : asArr(act.get("enter"))) {
            String es = String.valueOf(eff);
            if ("wake".equals(es)) {
                if (bool(b, "sleeping")) { PhysioCore.applyStimulus(b, "wake"); notes.add("⏰ 起床"); }
                continue;
            }
            String n = World.applyEnter(b, es);
            if (n != null && !n.isEmpty()) notes.add(n);
        }
        if (altFrom != null) {
            Map<String, Object> fromAct = World.ACTIVITIES.get(altFrom);
            notes.add(str(weather, "icon", "") + str(weather, "name", "") + "，室外的「" + (fromAct != null ? fromAct.get("name") : altFrom) + "」改成了「" + act.get("name") + "」");
        }
        double blockMin = num(blk, "to", 0) - num(blk, "from", 0);
        Map<String, Object> ovPick = ("disturbance".equals(by) || "night_awake".equals(actId)) ? null
                : Overlays.choose(actId, blockMin, Overlays.rngFor(str(mget(env, "date"), "dateKey", ""), actId, num(blk, "from", 0)));
        Map<String, Object> ov = null;
        if (ovPick != null) {
            ov = obj("id", ovPick.get("id"), "name", ovPick.get("name"), "icon", ovPick.get("icon"),
                    "from", blk.get("from"), "until", Math.min(num(blk, "to", 0), num(blk, "from", 0) + num(ovPick, "minutes", 0)),
                    "gain", ovPick.get("gain"), "perHour", ovPick.get("perHour"),
                    "share", ovPick.get("share") == null ? 0.0 : ovPick.get("share"));
        }
        Map<String, Object> world = new LinkedHashMap<>();
        world.put("activityId", actId);
        world.put("activityName", act.get("name"));
        world.put("placeId", place.get("id"));
        world.put("placeName", place.get("name"));
        world.put("blockStart", blk.get("from"));
        world.put("blockEnd", blk.get("to"));
        world.put("dayType", env.get("dayType"));
        world.put("dateKey", mget(env, "date").get("dateKey"));
        world.put("seasonId", season.get("id"));
        world.put("weatherId", weather.get("id"));
        world.put("by", by);
        world.put("why", why);
        world.put("score", score);
        world.put("directiveId", directiveId);
        world.put("overlay", ov);
        world.put("sinceClock", num(state, "mindMinutes", 0));
        state.put("world", world);

        if ("sleeping".equals(actId) && sleepState != null) {
            Sleep.onEnterSleeping(state, obj("now", num(state, "mindMinutes", 0), "clockMin", clockMin, "wakeMin", wakeMin, "env", env));
        }
        String reasonNote = "planner".equals(by) && !why.isEmpty() ? "｜自己决定：" + why
                : "directive".equals(by) && !why.isEmpty() ? "｜指令插入：" + why : "";
        String ovNote = ov != null ? "｜同时" + ov.get("icon") + ov.get("name") : "";
        String detail = (notes.isEmpty() ? "到了" + place.get("name") : String.join("；", notes)) + reasonNote + ovNote
                + (act.get("note") != null ? "（" + act.get("note") + "）" : "");
        emit(obj("type", "activity", "kind", "start",
                "by", by, "why", why.isEmpty() ? null : why,
                "activityId", actId, "activity", act.get("name"),
                "place", obj("id", place.get("id"), "name", place.get("name")),
                "canReply", notFalse(act.get("canReply")), "canProactive", notFalse(act.get("canProactive")),
                "gain", act.get("gain"),
                "overlay", overlayView(ov),
                "from", PhysioCore.clockString(num(blk, "from", 0)), "until", PhysioCore.clockString(num(blk, "to", 0)),
                "dateKey", mget(env, "date").get("dateKey"), "weatherId", weather.get("id"), "seasonId", season.get("id"),
                "detail", detail, "state", currentSnapshot()));
        if (ov != null) {
            double ovFrom = num(ov, "from", 0), ovUntil = num(ov, "until", 0);
            emit(obj("type", "overlay", "kind", "start",
                    "overlay", overlayView(ov),
                    "main", obj("activityId", actId, "activity", act.get("name")),
                    "detail", ov.get("icon") + " 一边「" + act.get("name") + "」一边「" + ov.get("name") + "」（"
                            + PhysioCore.clockString(ovFrom) + "–" + PhysioCore.clockString(ovUntil) + "，" + Js.numStr(ovUntil - ovFrom) + " 分钟）｜收益叠加：" + ov.get("gain"),
                    "state", currentSnapshot()));
        }
        resolvePendingReply();
    }

    static void resolvePendingReply() {
        Map<String, Object> p = mget(state, "pendingBlockedReply");
        if (p == null) return;
        Map<String, Object> act = currentActivity();
        if (act == null || Boolean.FALSE.equals(act.get("canReply")) || bool(mget(state, "body"), "sleeping")) return;
        state.put("pendingBlockedReply", null);
        Map<String, Object> timers = mget(state, "timers");
        double now = num(state, "mindMinutes", 0);
        timers.put("lastUserAt", now);
        state.put("unanswered", 0);
        state.put("followupSent", false);
        state.put("awaitingReply", false);
        state.put("awaitingSince", null);
        state.put("chat", obj("startedAt", now, "lastAt", now, "count", 1));
        Map<String, Object> pSem = mget(p, "semantics");
        String d = Emotion.appraiseUserMessage(mget(state, "emotion"), mget(state, "body"),
                obj("chatCount", 1, "waitedMin", 0,
                        "tone", pSem != null ? Semantics.tone(str(pSem, "cause", null)) : null,
                        "causeLabel", pSem != null && pSem.get("cause") != null ? Semantics.view(pSem).get("label") : null));
        String semDesc = "";
        boolean semApplied = false;
        if (pSem != null) {
            Map<String, Object> sv = applySemantic(pSem, obj("chatCount", 1, "text", p.get("text")));
            if (bool(sv, "applied")) { semDesc = "｜" + sv.get("desc"); semApplied = true; }
        }
        if (pSem != null && ("care".equals(pSem.get("cause")) || "affection".equals(pSem.get("cause"))) && Illness.isSick(state)) {
            String c = Illness.comfort(state, str(pSem, "cause", ""));
            if (c != null && !c.isEmpty()) semDesc += "｜" + c;
        }
        state.put("pendingReplyCtx", obj("at", p.get("at"), "text", p.get("text"), "actName", p.get("actName")));
        Map<String, Object> sleep = mget(state, "sleep");
        if (sleep != null && bool(sleep, "inNight") && "awake".equals(str(sleep, "mode", ""))) Sleep.noteUserReplied(state);
        emit(obj("type", "emotion", "kind", "deferred_message_seen",
                "detail", "看到了 " + p.get("at") + " 收到的消息（当时正在" + p.get("actName") + "，不能回）：" + d + semDesc,
                "semantic", pSem != null ? Semantics.view(pSem) : null, "semanticApplied", semApplied,
                "state", currentSnapshot()));
    }

    static void selfCare() {
        Map<String, Object> b = mget(state, "body");
        if (bool(b, "sleeping")) return;
        Map<String, Object> act = currentActivity();
        if (act != null && Boolean.FALSE.equals(act.get("canSelfCare"))) return;
        Map<String, Object> d = PhysioCore.derive(b);
        String kind = null;
        if (num(d, "hunger", 0) >= 0.78) kind = "eat";
        else if (num(d, "thirst", 0) >= 0.70) kind = "water";
        else if (num(d, "stress", 0) >= 0.72) kind = "hotspring";
        if (kind == null) return;
        String msg = PhysioCore.applyStimulus(b, kind);
        emit(obj("type", "selfcare", "kind", kind,
                "detail", "自己照顾自己：" + msg + "（饿 " + Js.numStr(r3(num(d, "hunger", 0))) + " / 渴 " + Js.numStr(r3(num(d, "thirst", 0))) + " / 压力 " + Js.numStr(r3(num(d, "stress", 0))) + "）",
                "state", currentSnapshot()));
    }

    // ── 主动消息决策 ─────────────────────────────────────────────────────────
    static String shareEligible(Map<String, Object> env) {
        Map<String, Object> d = PhysioCore.derive(mget(state, "body"));
        Map<String, Object> S = mget(mget(state, "body"), "secretions");
        Map<String, Object> e = mget(state, "emotion");
        if (num(S, "tears", 0) > 0.30) return "sad";
        if (Illness.severityOf(state) >= 0.42) return "sick";
        if (num(d, "hunger", 0) >= 0.74) return "hungry";
        if (num(d, "thirst", 0) >= 0.68) return "thirsty";
        if (num(d, "stress", 0) >= 0.68) return "stressed";
        if (num(d, "sleepiness", 0) >= 0.80) return "sleepy";
        if (num(e, "valence", 0) >= 0.75 || num(S, "dopamine", 0) > 0.72) return "happy";
        if (num(S, "endorphin", 0) >= 0.60) return "relaxed";
        if (num(state, "shareDrive", 0) >= SHARE_DRIVE_THRESHOLD && state.get("shareSrc") != null) return str(state, "shareSrc", "");
        if (env != null && bool(mget(env, "weather"), "share")) return "weather";
        return null;
    }

    static double ignoreDamp() {
        int n = (int) num(state, "unanswered", 0);
        return n >= 1 ? 1 / Math.pow(1 + n, 3) : 1;
    }

    static Map<String, Object> decideProactive() {
        Map<String, Object> act = currentActivity();
        if (bool(mget(state, "body"), "sleeping")) return null;
        if (act != null && Boolean.FALSE.equals(act.get("canProactive"))) return null;
        Map<String, Object> sleep = mget(state, "sleep");
        if (sleep != null && bool(sleep, "inNight") && "awake".equals(str(sleep, "mode", ""))) {
            if (state.get("pendingReplyCtx") != null) return obj("reason", "deferred_reply");
            Map<String, Object> nd = Sleep.takeNightSend(state);
            if (nd == null) return null;
            double cap = num(state, "unanswered", 0) >= num(cfg, "retreatAfterUnanswered", 2) ? num(cfg, "dailyCapIgnored", 1) : num(cfg, "dailyCap", 4);
            if (num(state, "proactiveToday", 0) >= cap) { Sleep.nightSendBlocked(state); return null; }
            return nd;
        }
        if (state.get("pendingReplyCtx") != null) return obj("reason", "deferred_reply");
        double now = num(state, "mindMinutes", 0);
        Map<String, Object> em = mget(state, "emotion");
        Map<String, Object> timers = mget(state, "timers");
        double sinceOut = timers.get("lastOutboundAt") == null ? 1e9 : now - num(timers, "lastOutboundAt", 0);
        double sinceUser = timers.get("lastUserAt") == null ? 1e9 : now - num(timers, "lastUserAt", 0);
        double cap = num(state, "unanswered", 0) >= num(cfg, "retreatAfterUnanswered", 2) ? num(cfg, "dailyCapIgnored", 1) : num(cfg, "dailyCap", 4);
        if (num(state, "proactiveToday", 0) >= cap) return null;
        if (sinceOut < num(cfg, "minGapMin", 0) * (num(state, "unanswered", 0) >= 1 ? 1 + num(cfg, "gapBackoff", 0) : 1)) return null;
        if (num(state, "unanswered", 0) >= 1 && num(state, "unanswered", 0) <= 2 && !bool(state, "awaitingReply") && !bool(state, "followupSent")
                && sinceOut >= num(cfg, "followupAfterMin", 240)) {
            return obj("reason", "unanswered_followup");
        }
        double damp = ignoreDamp();
        if (!bool(state, "awaitingReply") && num(em, "boredom", 0) >= num(cfg, "boredThreshold", 0.3)
                && now - (state.get("lastBoredAt") == null ? -1e9 : num(state, "lastBoredAt", 0)) >= num(cfg, "boredCooldownMin", 90)) {
            double pPerMin = clamp((num(em, "boredom", 0) - num(cfg, "boredThreshold", 0.3)) / 0.25, 0, 1) * num(cfg, "boredRatePerMin", 0.1) * damp;
            if (Rand.next() < pTick(pPerMin)) return obj("reason", "bored");
        }
        if (num(em, "loneliness", 0) >= num(cfg, "lonelinessTrigger", 0.5)) {
            double pPerMin = clamp((num(em, "loneliness", 0) - num(cfg, "lonelinessTrigger", 0.5)) / 0.4, 0, 1) * num(cfg, "longingRatePerMin", 0.12) * damp;
            if (Rand.next() < pTick(pPerMin)) return obj("reason", "longing");
        }
        String share = shareEligible(envNow());
        if (share != null && now - (state.get("lastShareAt") == null ? -1e9 : num(state, "lastShareAt", 0)) >= num(cfg, "shareCooldownMin", 0)) {
            if ("sick".equals(share)) {
                if (now - (state.get("lastSickShareAt") == null ? -1e9 : num(state, "lastSickShareAt", 0)) >= 420
                        && Rand.next() < pTick(num(cfg, "shareChancePerMin", 0.01) * 0.6 * damp)) {
                    return obj("reason", "share_state", "shareKey", "sick");
                }
            } else if (Rand.next() < pTick(num(cfg, "shareChancePerMin", 0.01) * damp)) {
                return obj("reason", "share_state", "shareKey", share);
            }
        }
        return null;
    }

    static void emitProactive(Map<String, Object> decision) {
        double now = num(state, "mindMinutes", 0);
        Map<String, Object> b = mget(state, "body");
        double hour = mod(num(b, "clockMin", 0), 1440) / 60;
        Map<String, Object> snap = currentSnapshot();
        Map<String, Object> timers = mget(state, "timers");
        Map<String, Object> w = mget(state, "world");
        Map<String, Object> act = currentActivity();
        String reason = str(decision, "reason", "");
        Map<String, Object> ctx = obj(
                "snap", snap, "hour", hour, "hourStr", snap.get("clock"),
                "togetherness", r3(num(mget(state, "emotion"), "togetherness", 0)),
                "sinceUserMin", timers.get("lastUserAt") == null ? 9999.0 : now - num(timers, "lastUserAt", 0),
                "sinceOutMin", timers.get("lastOutboundAt") == null ? 9999.0 : now - num(timers, "lastOutboundAt", 0),
                "unanswered", state.get("unanswered"),
                "shareKey", decision.get("shareKey"),
                "shareDrive", r3(num(state, "shareDrive", 0)),
                "pendingReply", state.get("pendingReplyCtx"),
                "lonelinessTrigger", cfg.get("lonelinessTrigger"),
                "boredom", mget(state, "emotion").get("boredom"),
                "activityName", act != null ? act.get("name") : "发呆",
                "activityMin", w != null && w.get("blockStart") != null ? mod(num(b, "clockMin", 0), 1440) - num(w, "blockStart", 0) : 0,
                "weather", snap.get("weather"),
                "date", snap.get("date"),
                "night", decision.get("night"));
        Map<String, Object> motive = Motive.describe(reason, ctx);
        String motiveText = str(motive, "motive", "");
        Object urgency = motive.get("urgency");
        Object shareSource = motive.get("source");
        Object shareKeyOut = motive.get("shareKey");
        String speakNote = Emotion.appraiseBotSpoke(mget(state, "emotion"), b);

        double shareDriveAt = r3(num(state, "shareDrive", 0));
        timers.put("lastOutboundAt", now);
        timers.put("lastProactiveAt", now);
        state.put("proactiveToday", (int) num(state, "proactiveToday", 0) + 1);
        state.put("awaitingReply", true);
        state.put("awaitingSince", now);
        if ("share_state".equals(reason)) {
            state.put("lastShareAt", now);
            state.put("shareDrive", 0.0);
            if ("sick".equals(decision.get("shareKey"))) state.put("lastSickShareAt", now);
        }
        if ("bored".equals(reason)) state.put("lastBoredAt", now);
        if ("unanswered_followup".equals(reason)) state.put("followupSent", true);
        if ("deferred_reply".equals(reason) || "morning_reply".equals(reason)) state.put("pendingReplyCtx", null);
        if ("night_wake".equals(reason)) Sleep.markNightSent(state);

        Map<String, Object> snapForEvent = "night_wake".equals(reason) ? currentSnapshot() : snap;
        String nextEventId = "evt-" + padStart(String.valueOf((int) num(state, "seq", 0) + 1), 4, '0');
        Map<String, Object> sayBrief = Brief.build(obj(
                "eventId", nextEventId,
                "reason", reason,
                "shareKey", shareKeyOut != null && !str(shareKeyOut, "").isEmpty() ? shareKeyOut : (decision.get("shareKey") != null ? decision.get("shareKey") : null),
                "night", decision.get("night"),
                "pendingReply", ctx.get("pendingReply"),
                "urgency", urgency,
                "snap", snapForEvent));

        double unansweredBefore = num(state, "unanswered", 0);
        Map<String, Object> meta = obj(
                "sinceUserMin", Math.round(num(ctx, "sinceUserMin", 0)),
                "sinceOutMin", Math.round(num(ctx, "sinceOutMin", 0)),
                "unansweredBefore", state.get("unanswered"),
                "proactiveToday", state.get("proactiveToday"),
                "minGapMin", cfg.get("minGapMin"),
                "dailyCap", state.get("unanswered") != null && num(state, "unanswered", 0) >= num(cfg, "retreatAfterUnanswered", 2) ? cfg.get("dailyCapIgnored") : cfg.get("dailyCap"),
                "persona", PERSONA.get("preset"),
                "togetherness", r3(num(mget(state, "emotion"), "togetherness", 0)),
                "ignoreDamp", r3(ignoreDamp()),
                "shareDrive", shareDriveAt,
                "night", decision.get("night"));
        Map<String, Object> evt = new LinkedHashMap<>();
        evt.put("type", "proactive");
        evt.put("reason", reason);
        evt.put("motive", motiveText);
        evt.put("urgency", urgency);
        evt.put("brief", sayBrief);
        evt.put("shareKey", shareKeyOut != null && !str(shareKeyOut, "").isEmpty() ? shareKeyOut : null);
        evt.put("shareSource", shareSource);
        evt.put("detail", speakNote);
        evt.put("meta", meta);
        evt.put("state", snapForEvent);
        emit(evt);
    }

    // ── 每个 tick ────────────────────────────────────────────────────────────
    static void tick() {
        try { tickInner(); }
        catch (Exception e) { System.err.println("[tick error] " + e); e.printStackTrace(); }
    }

    static void tickInner() {
        Map<String, Object> b = mget(state, "body");
        state.put("mindMinutes", num(state, "mindMinutes", 0) + DT_MIN);

        Map<String, Object> envPre = envNow();
        b.put("wakeHour", (360 + num(mget(envPre, "season"), "wakeShift", 0)) / 60.0);

        boolean wasSleeping = bool(b, "sleeping");
        PhysioCore.tickBody(b, DT_MIN);
        double dayIdx = Math.floor(num(b, "clockMin", 0) / 1440);
        if (Math.abs(dayIdx - num(state, "dayIndex", 0)) > 1e-9) {
            state.put("dayIndex", dayIdx);
            state.put("proactiveToday", 0);
            b.put("flags", new LinkedHashMap<>());
        }
        if (wasSleeping && !bool(b, "sleeping")) handleWake();

        tickWorld();
        state.put("shareDrive", Math.max(0, num(state, "shareDrive", 0) * Math.exp(-DT_MIN / SHARE_DRIVE_TAU_MIN)));

        {
            double cmI = mod(num(b, "clockMin", 0), 1440);
            Map<String, Object> envI = envNow();
            Map<String, Object> actI = currentActivity();
            Map<String, Object> w = mget(state, "world");
            String actIdI = w == null ? null : str(w, "activityId", null);
            String placeIdI = w == null ? null : str(w, "placeId", null);
            boolean outdoor = actIdI != null && ("road".equals(placeIdI) || (actI != null && bool(actI, "outdoor") && !"hotspring".equals(actIdI)));
            Map<String, Object> sleepState = mget(state, "sleep");
            Illness.tick(state, obj(
                    "dtMin", DT_MIN, "now", num(state, "mindMinutes", 0), "clockMin", cmI, "hour", cmI / 60,
                    "env", envI, "dateKey", mget(envI, "date").get("dateKey"), "seasonId", mget(envI, "season").get("id"),
                    "weather", envI.get("weather"),
                    "activityId", actIdI, "placeId", placeIdI, "outdoor", outdoor,
                    "sleeping", bool(b, "sleeping"), "inNight", sleepState != null && bool(sleepState, "inNight"),
                    "emit", (Sleep.Emitter) evt -> emit(withState(evt))));
        }

        double waitWin = num(cfg, "ignoreAfterMin", 45);
        double waitingMin = bool(state, "awaitingReply") && state.get("awaitingSince") != null ? num(state, "mindMinutes", 0) - num(state, "awaitingSince", 0) : 0;
        Double silenceMin = (!bool(state, "awaitingReply") && !bool(b, "sleeping") && num(state, "unanswered", 0) >= 1 && mget(state, "timers").get("lastOutboundAt") != null)
                ? num(state, "mindMinutes", 0) - num(mget(state, "timers"), "lastOutboundAt", 0) : null;
        Emotion.tickEmotion(mget(state, "emotion"), b, DT_MIN, obj(
                "sleeping", bool(b, "sleeping"),
                "awaitingReply", bool(state, "awaitingReply") && !bool(b, "sleeping"),
                "waitingMin", waitingMin, "waitWindowMin", waitWin, "silenceMin", silenceMin,
                "stimulation", stimulationNow(),
                "sick", clamp(num(mget(b, "inner"), "sick", 0), 0, 1)));
        selfCare();

        double now = num(state, "mindMinutes", 0);
        if (bool(state, "awaitingReply") && state.get("awaitingSince") != null && now - num(state, "awaitingSince", 0) >= num(cfg, "ignoreAfterMin", 45)) {
            state.put("awaitingReply", false);
            state.put("unanswered", (int) num(state, "unanswered", 0) + 1);
            String desc = Emotion.appraiseIgnored(mget(state, "emotion"), b);
            emit(obj("type", "emotion", "kind", "ignored",
                    "detail", "发出的消息 " + Js.numStr(num(cfg, "ignoreAfterMin", 45)) + " 分钟没等到回复 → " + desc + "（累计第 " + state.get("unanswered") + " 次未回）",
                    "state", currentSnapshot()));
        }

        Map<String, Object> decision = decideProactive();
        if (decision != null) emitProactive(decision);

        saveCounter += 1;
        int every = SCALE > 1 ? 5 : 15;
        if (saveCounter >= every) { saveCounter = 0; saveState(); }
    }

    static void resetAll() {
        WorldIdentity id = activeWorld();
        state = freshState(id);
        try { Files.writeString(EVENTS_FILE, "", StandardCharsets.UTF_8); } catch (Exception ignore) {}
        try { Journal.clearAll(); } catch (Exception ignore) {}
        state.put("worldIdentity", worldIdentityView(id));
        state.put("runtimeSeed", runtimeSeed(id));
        Rand.use(Rand.seeded(runtimeSeed(id)));
        saveState();
    }

    // ── HTTP 控制口 ──────────────────────────────────────────────────────────
    static Map<String, Object> readBody(HttpExchange ex) {
        try {
            byte[] raw = ex.getRequestBody().readAllBytes();
            if (raw.length > 100000) return new LinkedHashMap<>();
            String buf = new String(raw, StandardCharsets.UTF_8).trim();
            if (buf.isEmpty()) return new LinkedHashMap<>();
            Map<String, Object> m = Json.parseMap(buf);
            return m == null ? new LinkedHashMap<>() : m;
        } catch (Exception e) { return new LinkedHashMap<>(); }
    }

    static void sendJson(HttpExchange ex, int code, Object obj) {
        try {
            String s = Json.stringify(obj);
            byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
            Headers h = ex.getResponseHeaders();
            h.set("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        } catch (Exception e) {
            try { ex.close(); } catch (Exception ignore) {}
        }
    }

    static WorldIdentity worldFromParams(Map<String, String> params) {
        if (params == null || (!params.containsKey("userId") && !params.containsKey("roleId"))) return null;
        long userId = 0L;
        int roleId = 1;
        try { if (params.get("userId") != null) userId = Long.parseLong(params.get("userId").trim()); } catch (Exception ignore) {}
        try { if (params.get("roleId") != null) roleId = Integer.parseInt(params.get("roleId").trim()); } catch (Exception ignore) {}
        return new WorldIdentity(userId, roleId);
    }

    static void handleRequest(HttpExchange ex) {
        java.net.URI uri = ex.getRequestURI();
        String path = uri.getPath();
        String method = ex.getRequestMethod();
        Map<String, String> params = new LinkedHashMap<>();
        String q = uri.getRawQuery();
        if (q != null && !q.isEmpty()) {
            for (String pair : q.split("&")) {
                int i = pair.indexOf('=');
                try {
                    if (i >= 0) params.put(java.net.URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                            java.net.URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
                    else params.put(java.net.URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
                } catch (Exception ignore) {}
            }
        }
        try {
            synchronized (LOCK) {
                if ("POST".equals(method) && "/user".equals(path)) {
                    SimulatorEngineApi.Result r = SimulatorEngineApi.user(readBody(ex));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("POST".equals(method) && "/chat".equals(path)) {
                    SimulatorEngineApi.Result r = SimulatorEngineApi.userChat(readBody(ex));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("POST".equals(method) && "/semantics".equals(path)) {
                    SimulatorEngineApi.Result r = SimulatorEngineApi.semanticsPost(readBody(ex));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("GET".equals(method) && "/semantics".equals(path)) {
                    sendJson(ex, 200, SimulatorEngineApi.semanticsGet());
                    return;
                }
                if ("POST".equals(method) && "/directive".equals(path)) {
                    SimulatorEngineApi.Result r = SimulatorEngineApi.directivePost(readBody(ex));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("GET".equals(method) && "/directives".equals(path)) {
                    sendJson(ex, 200, SimulatorEngineApi.directivesGet());
                    return;
                }
                if ("POST".equals(method) && "/recall".equals(path)) {
                    SimulatorEngineApi.Result r = SimulatorEngineApi.recallPost(readBody(ex));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("GET".equals(method) && "/recall".equals(path)) {
                    sendJson(ex, 200, SimulatorEngineApi.recallGet());
                    return;
                }
                if ("GET".equals(method) && "/journal".equals(path)) {
                    SimulatorEngineApi.Result r = SimulatorEngineApi.journal(params.get("date"));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("POST".equals(method) && "/reset".equals(path)) {
                    WorldIdentity wid = worldFromParams(params);
                    sendJson(ex, 200, wid == null ? SimulatorEngineApi.reset() : SimulatorEngineApi.reset(wid.userId(), wid.roleId()));
                    return;
                }
                if ("GET".equals(method) && "/status".equals(path)) {
                    WorldIdentity wid = worldFromParams(params);
                    sendJson(ex, 200, wid == null ? SimulatorEngineApi.status() : SimulatorEngineApi.status(wid.userId(), wid.roleId()));
                    return;
                }
                if ("GET".equals(method) && "/events".equals(path)) {
                    int limit = 20;
                    try { if (params.get("limit") != null) limit = Integer.parseInt(params.get("limit")); } catch (Exception ignore) {}
                    WorldIdentity wid = worldFromParams(params);
                    SimulatorEngineApi.Result r = wid == null ? SimulatorEngineApi.events(limit, params.get("view"))
                            : SimulatorEngineApi.events(wid.userId(), wid.roleId(), limit, params.get("view"));
                    sendJson(ex, r.status(), r.body());
                    return;
                }
                if ("GET".equals(method) && "/stream".equals(path)) {
                    Headers h = ex.getResponseHeaders();
                    h.set("Content-Type", "text/event-stream; charset=utf-8");
                    h.set("Cache-Control", "no-cache");
                    h.set("Connection", "keep-alive");
                    ex.sendResponseHeaders(200, 0);
                    OutputStream os = ex.getResponseBody();
                    os.write(": connected\n\n".getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    sseClients.add(os);
                    return;
                }
                sendJson(ex, 404, obj("ok", false, "error", "not found"));
            }
        } catch (Exception e) {
            sendJson(ex, 500, obj("ok", false, "error", String.valueOf(e.getMessage() != null ? e.getMessage() : e)));
        }
    }

    // ── 启动 ─────────────────────────────────────────────────────────────────
    static void initConfig() {
        String outArg = argVal("out", "");
        BASE_OUT_DIR = outArg.isEmpty() ? Paths.get(System.getProperty("user.dir"), "out") : Paths.get(outArg).toAbsolutePath();
        WORLDS_DIR = BASE_OUT_DIR.resolve("worlds");
        OUT_DIR = BASE_OUT_DIR;
        STATE_FILE = OUT_DIR.resolve("mind-state.json");
        EVENTS_FILE = OUT_DIR.resolve("events.jsonl");
        JOURNAL_DIR = OUT_DIR.resolve("journal");
        CONFIG_FILE = Paths.get(System.getProperty("user.dir"), "config.json");

        Map<String, Object> fileCfg = new LinkedHashMap<>();
        try {
            if (Files.exists(CONFIG_FILE)) {
                ObjectMapper om = Json.mapper();
                JsonNode root = om.readTree(Files.readString(CONFIG_FILE, StandardCharsets.UTF_8));
                if (root != null && root.isObject()) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = om.convertValue(root, LinkedHashMap.class);
                    fileCfg = m;
                }
            }
        } catch (Exception ignore) {}
        String profileArg = argVal("profile", fileCfg.get("profile") == null ? "" : String.valueOf(fileCfg.get("profile")));
        PROFILE = Profile.resolve(profileArg);
        Object personaCfg = fileCfg.get("persona") != null ? fileCfg.get("persona") : obj("preset", PROFILE.get("persona"));
        PERSONA = Persona.resolve(personaCfg, argVal("persona", ""));

        Map<String, Object> merged = new LinkedHashMap<>();
        merged.putAll(obj("chatWindowMin", 12, "dailyCapIgnored", 1, "boredCooldownMin", 90, "followupAfterMin", 240));
        merged.putAll(asMap(PERSONA.get("derived")));
        merged.putAll(fileCfg);
        merged.remove("persona");
        merged.remove("profile");
        cfg = merged;
    }

    static void parseArgs(String[] args) {
        ARGV = args == null ? new String[0] : args;
        SCALE = Math.max(0.01, parseNum(argVal("scale", "1"), 1));
        if (parseNum(argVal("scale", "1"), 0) == 0) SCALE = 1;
        PORT = (int) parseNum(argVal("port", "5789"), 5789);
        if (PORT == 0) PORT = 5789;
        RESET = hasFlag("reset");
        START_CLOCK = argVal("clock", "");
        START_DATE = argVal("date", "");
        START_WEEKDAY = argVal("weekday", "");
        WEATHER_OVERRIDE = argVal("weather", "");
        JSON_OUT = hasFlag("json");
        FF_MIN = Math.max(0, parseNum(argVal("ff", "0"), 0));
        TICK_MS = Math.max(5, parseNum(argVal("tickms", "1000"), 1000));
        if (parseNum(argVal("tickms", "1000"), 0) == 0) TICK_MS = 1000;
        DT_MIN = (TICK_MS / 60000.0) * SCALE;
    }

    static void printRuntimeBanner() {
        System.out.println("[mind] HTTP 控制口：http://127.0.0.1:" + PORT + "  （POST /user 说话，GET /status 看状态，GET /events 看事件，GET /stream 实时流）");
        System.out.println("[mind] 时间倍速 ×" + Js.numStr(round1(SCALE)) + "（1 现实秒 = " + Js.numStr(round1(SCALE)) + " 秒心智时间），事件写入 " + EVENTS_FILE);
        Map<String, Object> dials = mget(PERSONA, "dials");
        System.out.println("[mind] 人设：" + PERSONA.get("name") + "（" + PERSONA.get("preset") + "） 外向 " + dials.get("extroversion")
                + " / 敏感 " + dials.get("sensitivity") + " / 表达 " + dials.get("expressiveness") + " → 每日上限 " + Js.numStr(toNum(cfg.get("dailyCap"), 0))
                + "，最小间隔 " + Js.numStr(toNum(cfg.get("minGapMin"), 0)) + " 分，被冷落后折扣起算于未回 " + Js.numStr(toNum(cfg.get("retreatAfterUnanswered"), 0)) + " 次");
    }

    static HttpServer startHttpServer(int port) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", SimulatorEngine::handleRequest);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        return server;
    }

    /** 初始化参数、配置、目录、存档/新状态；不启动 HTTP、不进入 tick 循环、不快进。 */
    static void initRuntime(String[] args) {
        parseArgs(args);
        initConfig();
        worldIdentities.clear();
        activeWorld = null;
        state = null;
        if (RESET) deleteWorldDir(WORLDS_DIR);
        activateWorld(WorldIdentity.DEFAULT, RESET);
        Map<String, Object> env0 = envNow();
        Map<String, Object> date0 = mget(env0, "date");
        System.out.println("[mind] 世界 " + activeWorld().id() + " 初始化完成，seed=" + activeWorld().seed()
                + "，时钟 " + PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0))
                + "，日期 " + date0.get("dateKey") + "，存档 " + STATE_FILE);
    }

    static void deleteWorldDir(Path p) {
        if (p == null || !Files.exists(p)) return;
        try (java.util.stream.Stream<Path> walk = Files.walk(p)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (Exception ignore) {}
            });
        } catch (Exception ignore) {}
    }

    public static void main(String[] args) {
        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));
        initRuntime(args);

        if (FF_MIN > 0) {
            int n = (int) Math.max(1, Math.floor(FF_MIN / DT_MIN));
            long t0 = System.currentTimeMillis();
            for (int i = 0; i < n; i++) tick();
            saveState();
            Map<String, Object> envEnd = envNow();
            Map<String, Object> dateEnd = mget(envEnd, "date");
            System.out.println("[mind] 快进完成：" + n + " ticks × " + Js.numStr(round1(DT_MIN)) + " 分钟 = " + Js.numStr(round1(num(state, "mindMinutes", 0)))
                    + " 分钟（" + Js.numStr(round1(num(state, "mindMinutes", 0) / 1440)) + " 天），到 " + dateEnd.get("dateKey") + " " + dateEnd.get("weekdayName")
                    + " " + PhysioCore.clockString(num(mget(state, "body"), "clockMin", 0)) + "，耗时 "
                    + String.format(Locale.ROOT, "%.1fs", (System.currentTimeMillis() - t0) / 1000.0) + "，事件写入 " + EVENTS_FILE);
            System.exit(0);
        }

        HttpServer server;
        try {
            server = startHttpServer(PORT);
        } catch (Exception e) {
            System.err.println("[http] " + e.getMessage());
            return;
        }
        printRuntimeBanner();

        if (System.console() != null) {
            Thread t = new Thread(() -> {
                try (Scanner sc = new Scanner(System.in, StandardCharsets.UTF_8.name())) {
                    while (sc.hasNextLine()) {
                        String line = sc.nextLine().trim();
                        if (line.isEmpty()) continue;
                        synchronized (LOCK) {
                            if ("/status".equals(line)) { System.out.println(Json.pretty(currentSnapshot())); continue; }
                            if ("/reset".equals(line)) { resetAll(); System.out.println("[mind] 已重置"); continue; }
                            handleUserMessage(line, "stdin", null);
                        }
                    }
                }
            }, "mind-stdin");
            t.setDaemon(true);
            t.start();
        }

        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor();
        long tickMs = (long) TICK_MS;
        exec.scheduleAtFixedRate(() -> { synchronized (LOCK) { tick(); } }, tickMs, tickMs, TimeUnit.MILLISECONDS);
        saveState();
        try { Thread.currentThread().join(); } catch (InterruptedException ignore) {}
    }
}