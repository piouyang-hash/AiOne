package org.myfx.controls.aione.SimulatorGameService.engine;

import org.myfx.controls.aione.SimulatorGameService.engine.util.Js;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.myfx.controls.aione.SimulatorGameService.engine.util.Js.*;

/**
 * 小世界引擎业务接口（进程内调用）。
 * 提供状态、事件、用户消息、语义、指令、记忆、日志、重置等操作，返回值与原 Node 控制口 JSON 对齐。
 */
public final class SimulatorEngineApi {
    private SimulatorEngineApi() {}

    public record Result(int status, Map<String, Object> body) {}

    public static Result user(Map<String, Object> body) {
        WorldIdentity id = worldFrom(body);
        return withWorld(id == null ? WorldIdentity.DEFAULT : id, () -> userRaw(body));
    }

    public static Result user(long userId, int roleId, Map<String, Object> body) {
        return withWorld(new WorldIdentity(userId, roleId), () -> userRaw(body));
    }

    private static Result userRaw(Map<String, Object> body) {
        synchronized (SimulatorEngine.LOCK) {
            Object semIn = body.get("semantics") != null ? body.get("semantics")
                    : body.get("verdict") != null ? body.get("verdict")
                    : body.get("analysis") != null ? body.get("analysis")
                    : body.get("meaning") != null ? body.get("meaning") : null;
            String text = body.get("text") != null ? String.valueOf(body.get("text"))
                    : body.get("message") != null ? String.valueOf(body.get("message")) : "";
            Map<String, Object> r = SimulatorEngine.handleUserMessage(text, "http", semIn);
            return new Result(Boolean.FALSE.equals(r.get("ok")) ? 400 : 200, r);
        }
    }

    public static Result user(String text, Object semantics) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        if (semantics != null) body.put("semantics", semantics);
        return user(body);
    }

    public static Result user(long userId, int roleId, String text, Object semantics) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        if (semantics != null) body.put("semantics", semantics);
        return user(userId, roleId, body);
    }

    /**
     * 真实聊天消息入口：用户发消息就会更新“用户在场/陪伴余温”等状态，
     * 不受小世界当前忙/睡觉的回复闸门拦截，也不会生成待补回的阻塞消息。
     */
    public static Result userChat(Map<String, Object> body) {
        WorldIdentity id = worldFrom(body);
        return withWorld(id == null ? WorldIdentity.DEFAULT : id, () -> userChatRaw(body));
    }

    public static Result userChat(long userId, int roleId, Map<String, Object> body) {
        return withWorld(new WorldIdentity(userId, roleId), () -> userChatRaw(body));
    }

    private static Result userChatRaw(Map<String, Object> body) {
        synchronized (SimulatorEngine.LOCK) {
            Object semIn = body.get("semantics") != null ? body.get("semantics")
                    : body.get("verdict") != null ? body.get("verdict")
                    : body.get("analysis") != null ? body.get("analysis")
                    : body.get("meaning") != null ? body.get("meaning") : null;
            String text = body.get("text") != null ? String.valueOf(body.get("text"))
                    : body.get("message") != null ? String.valueOf(body.get("message")) : "";
            Map<String, Object> r = SimulatorEngine.handleUserChat(text, "chat", semIn);
            return new Result(Boolean.FALSE.equals(r.get("ok")) ? 400 : 200, r);
        }
    }

    public static Result userChat(String text, Object semantics) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        if (semantics != null) body.put("semantics", semantics);
        return userChat(body);
    }

    public static Result userChat(long userId, int roleId, String text, Object semantics) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text);
        if (semantics != null) body.put("semantics", semantics);
        return userChat(userId, roleId, body);
    }

    private static WorldIdentity worldFrom(Map<String, Object> body) {
        if (body == null) return null;
        Object u = body.get("userId");
        Object r = body.get("roleId");
        if (u == null && r == null) return null;
        long userId = 0L;
        int roleId = 1;
        try { if (u != null) userId = Long.parseLong(String.valueOf(u).trim()); } catch (Exception ignore) {}
        try { if (r != null) roleId = Integer.parseInt(String.valueOf(r).trim()); } catch (Exception ignore) {}
        return new WorldIdentity(userId, roleId);
    }

    private static <T> T withWorld(WorldIdentity id, java.util.function.Supplier<T> action) {
        synchronized (SimulatorEngine.LOCK) {
            SimulatorEngine.activateWorld(id == null ? WorldIdentity.DEFAULT : id);
            return action.get();
        }
    }

    public static Map<String, Object> useWorld(long userId, int roleId) {
        synchronized (SimulatorEngine.LOCK) {
            SimulatorEngine.activateWorld(new WorldIdentity(userId, roleId));
            return obj("ok", true, "worldIdentity", SimulatorEngine.worldIdentityView());
        }
    }

    public static Result semanticsPost(Map<String, Object> body) {
        synchronized (SimulatorEngine.LOCK) {
            Map<String, Object> r = SimulatorEngine.handleSemantic(body);
            return new Result(Boolean.FALSE.equals(r.get("ok")) ? 400 : 200, r);
        }
    }

    public static Map<String, Object> semanticsGet() {
        synchronized (SimulatorEngine.LOCK) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.putAll(Semantics.schema());
            out.put("appliedCount", SimulatorEngine.state.get("semanticApplied") == null ? 0 : SimulatorEngine.state.get("semanticApplied"));
            out.put("last", SimulatorEngine.state.get("lastSemantic"));
            Map<String, Object> pbr = mget(SimulatorEngine.state, "pendingBlockedReply");
            out.put("queued", (pbr != null && pbr.get("semantics") != null) || SimulatorEngine.state.get("pendingSemantic") != null);
            return out;
        }
    }

    public static Result directivePost(Map<String, Object> body) {
        synchronized (SimulatorEngine.LOCK) {
            Map<String, Object> r = SimulatorEngine.handleDirective(body);
            return new Result(Boolean.FALSE.equals(r.get("ok")) ? 400 : 200, r);
        }
    }

    public static Map<String, Object> directivesGet() {
        synchronized (SimulatorEngine.LOCK) {
            List<Object> pending = new ArrayList<>(), recent = new ArrayList<>();
            List<Object> dirs = asArr(SimulatorEngine.state.get("directives"));
            for (Object o : dirs) {
                Map<String, Object> d = asMap(o);
                if ("pending".equals(d.get("status"))) pending.add(SimulatorEngine.directiveView(d));
            }
            int from = Math.max(0, dirs.size() - 10);
            for (int i = from; i < dirs.size(); i++) recent.add(SimulatorEngine.directiveView(asMap(dirs.get(i))));
            return obj("ok", true, "pending", pending, "recent", recent);
        }
    }

    public static Result recallPost(Map<String, Object> body) {
        synchronized (SimulatorEngine.LOCK) {
            double clockMin = mod(num(mget(SimulatorEngine.state, "body"), "clockMin", 0), 1440);
            Map<String, Object> ctx = obj("todayKey", mget(SimulatorEngine.envNow(), "date").get("dateKey"), "nowMin", clockMin,
                    "nowClock", PhysioCore.clockString(num(mget(SimulatorEngine.state, "body"), "clockMin", 0)), "live", SimulatorEngine.currentSnapshot());
            Map<String, Object> r = Recall.handle(body, ctx);
            return new Result(Boolean.FALSE.equals(r.get("ok")) ? 400 : 200, r);
        }
    }

    public static Map<String, Object> recallGet() {
        synchronized (SimulatorEngine.LOCK) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.putAll(Recall.schema());
            out.put("journal", obj("days", Journal.listDays(), "firstDay", Journal.firstDay(), "lastDay", Journal.lastDay()));
            return out;
        }
    }

    public static Result journal(String date) {
        synchronized (SimulatorEngine.LOCK) {
            String d = date;
            if (d == null || d.isEmpty()) d = str(mget(SimulatorEngine.envNow(), "date"), "dateKey", "");
            if (!d.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                return new Result(400, obj("ok", false, "error", "date 必须是 YYYY-MM-DD"));
            }
            Map<String, Object> day = Journal.loadDay(d);
            if (day == null) {
                return new Result(404, obj("ok", false, "error", "no_log", "date", d, "days", Journal.listDays()));
            }
            return new Result(200, obj("ok", true, "day", day));
        }
    }

    public static Map<String, Object> reset() {
        return withWorld(WorldIdentity.DEFAULT, () -> resetRaw());
    }

    public static Map<String, Object> reset(long userId, int roleId) {
        return withWorld(new WorldIdentity(userId, roleId), () -> resetRaw());
    }

    private static Map<String, Object> resetRaw() {
        synchronized (SimulatorEngine.LOCK) {
            SimulatorEngine.resetAll();
            return obj("ok", true, "worldIdentity", SimulatorEngine.worldIdentityView());
        }
    }

    public static Map<String, Object> status() {
        return withWorld(WorldIdentity.DEFAULT, () -> statusRaw());
    }

    public static Map<String, Object> status(long userId, int roleId) {
        return withWorld(new WorldIdentity(userId, roleId), () -> statusRaw());
    }

    private static Map<String, Object> statusRaw() {
        synchronized (SimulatorEngine.LOCK) {
            Map<String, Object> snap = SimulatorEngine.currentSnapshot();
            Map<String, Object> counters = new LinkedHashMap<>();
            counters.put("unanswered", SimulatorEngine.state.get("unanswered"));
            counters.put("awaitingReply", SimulatorEngine.state.get("awaitingReply"));
            counters.put("followupSent", SimulatorEngine.state.get("followupSent"));
            counters.put("proactiveToday", SimulatorEngine.state.get("proactiveToday"));
            Map<String, Object> pbr = mget(SimulatorEngine.state, "pendingBlockedReply");
            counters.put("pendingBlockedReply", pbr != null ? obj("at", pbr.get("at"), "code", pbr.get("code")) : null);
            counters.put("pendingReply", SimulatorEngine.state.get("pendingReplyCtx") != null);
            int pendingDirs = 0;
            for (Object o : asArr(SimulatorEngine.state.get("directives"))) if ("pending".equals(asMap(o).get("status"))) pendingDirs++;
            counters.put("pendingDirectives", pendingDirs);
            Map<String, Object> w = mget(SimulatorEngine.state, "world");
            Map<String, Object> date = mget(snap, "date");
            Map<String, Object> weatherSnap = mget(snap, "weather");
            counters.put("world", w != null ? obj("activityId", w.get("activityId"), "placeId", w.get("placeId"), "dayType", w.get("dayType"),
                    "until", PhysioCore.clockString(num(w, "blockEnd", 0)),
                    "dateKey", date.get("dateKey"), "weekdayName", date.get("weekdayName"),
                    "season", date.get("seasonName"), "weather", weatherSnap.get("name")) : null);
            counters.put("dateKey", date.get("dateKey"));
            counters.put("weather", weatherSnap.get("id"));

            Map<String, Object> presets = new LinkedHashMap<>();
            for (Map.Entry<String, Map<String, Object>> en : Persona.PRESETS.entrySet()) {
                Map<String, Object> v = en.getValue();
                presets.put(en.getKey(), obj("name", v.get("name"), "extroversion", v.get("extroversion"),
                        "sensitivity", v.get("sensitivity"), "expressiveness", v.get("expressiveness")));
            }
            Map<String, Object> bodyOut = new LinkedHashMap<>();
            bodyOut.put("ok", true);
            bodyOut.put("worldIdentity", SimulatorEngine.worldIdentityView());
            bodyOut.put("scale", SimulatorEngine.SCALE);
            bodyOut.put("timeflow", obj("mode", SimulatorEngine.SCALE == 1 ? "realtime" : "accelerated", "scale", SimulatorEngine.SCALE, "tickMs", 1000,
                    "simMinPerTick", Double.parseDouble(Js.toFixed(SimulatorEngine.DT_MIN, 4))));
            bodyOut.put("mindMinutes", round1(num(SimulatorEngine.state, "mindMinutes", 0)));
            bodyOut.put("canReply", snap.get("canReply"));
            bodyOut.put("replyBlock", snap.get("replyBlock"));
            bodyOut.put("snapshot", snap);
            bodyOut.put("counters", counters);
            bodyOut.put("timers", SimulatorEngine.state.get("timers"));
            bodyOut.put("profile", Profile.view(SimulatorEngine.PROFILE, str(date, "dateKey", "")));
            bodyOut.put("health", Illness.view(SimulatorEngine.state));
            bodyOut.put("semantics", obj("appliedCount", SimulatorEngine.state.get("semanticApplied") == null ? 0 : SimulatorEngine.state.get("semanticApplied"),
                    "last", SimulatorEngine.state.get("lastSemantic"),
                    "queued", (pbr != null && pbr.get("semantics") != null) || SimulatorEngine.state.get("pendingSemantic") != null));
            bodyOut.put("persona", obj("preset", SimulatorEngine.PERSONA.get("preset"), "name", SimulatorEngine.PERSONA.get("name"),
                    "dials", SimulatorEngine.PERSONA.get("dials"), "derived", SimulatorEngine.PERSONA.get("derived"), "presets", presets));
            bodyOut.put("config", SimulatorEngine.cfg);
            return bodyOut;
        }
    }

    public static Result events(int limit, String view) {
        return withWorld(WorldIdentity.DEFAULT, () -> eventsRaw(limit, view));
    }

    public static Result events(long userId, int roleId, int limit, String view) {
        return withWorld(new WorldIdentity(userId, roleId), () -> eventsRaw(limit, view));
    }

    private static Result eventsRaw(int limit, String view) {
        synchronized (SimulatorEngine.LOCK) {
            limit = Math.max(1, Math.min(120, limit));
            List<Object> events = asArr(SimulatorEngine.state.get("events"));
            List<Object> evs = new ArrayList<>(events.subList(Math.max(0, events.size() - limit), events.size()));
            if ("brief".equals(view)) {
                List<Object> briefs = new ArrayList<>();
                for (Object o : evs) {
                    Map<String, Object> e = asMap(o);
                    if ("proactive".equals(e.get("type")) && e.get("brief") != null) briefs.add(e.get("brief"));
                }
                return new Result(200, obj("ok", true, "view", "brief", "schema", Brief.SCHEMA, "briefs", briefs));
            }
            if ("proactive".equals(view)) evs.removeIf(o -> !"proactive".equals(asMap(o).get("type")));
            return new Result(200, obj("ok", true, "events", evs));
        }
    }

    public static AutoCloseable onEvent(Consumer<Map<String, Object>> listener) {
        SimulatorEngine.eventListeners.add(listener);
        return () -> SimulatorEngine.eventListeners.remove(listener);
    }
}