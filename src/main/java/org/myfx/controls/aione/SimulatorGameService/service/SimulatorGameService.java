package org.myfx.controls.aione.SimulatorGameService.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.myfx.controls.aione.SimulatorGameService.engine.SimulatorRuntime;
import org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngineApi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 小世界 / 主动消息模拟服务（旧 Node `physio-town/mind` 引擎的 Spring 接入层）。
 *
 * 两套入口：
 * 1. 内部业务接口：本 Bean 的 public 方法，同进程注入后直接调用，不走 HTTP。
 * 2. 调试/测试控制口：内嵌引擎的 HTTP 接口（默认 127.0.0.1:5789），
 *    可用 simulator-game.http-enabled=false 关闭。
 */
@Service
public class SimulatorGameService {

    private static final Logger log = LoggerFactory.getLogger(SimulatorGameService.class);

    @Value("${simulator-game.enabled:true}")
    private boolean enabled;

    @Value("${simulator-game.http-enabled:true}")
    private boolean httpEnabled;

    @Value("${simulator-game.port:5789}")
    private int port;

    @Value("${simulator-game.tick-ms:1000}")
    private long tickMs;

    @Value("${simulator-game.scale:1.0}")
    private double scale;

    @Value("${simulator-game.out-dir:data/simulator-game}")
    private String outDir;

    @Value("${simulator-game.profile:doubao}")
    private String profile;

    @Value("${simulator-game.persona:}")
    private String persona;

    @Value("${simulator-game.initial-clock:}")
    private String initialClock;

    @Value("${simulator-game.initial-date:}")
    private String initialDate;

    @Value("${simulator-game.reset:false}")
    private boolean reset;

    @PostConstruct
    public void init() {
        if (!enabled) {
            log.info("SimulatorGameService 已禁用（simulator-game.enabled=false）");
            return;
        }
        Path outPath = Paths.get(outDir).toAbsolutePath().normalize();
        List<String> args = new ArrayList<>();
        args.add("--port=" + port);
        args.add("--tickms=" + tickMs);
        args.add("--scale=" + scale);
        args.add("--out=" + outPath);
        if (profile != null && !profile.isBlank()) args.add("--profile=" + profile.trim());
        if (persona != null && !persona.isBlank()) args.add("--persona=" + persona.trim());
        if (initialClock != null && !initialClock.isBlank()) args.add("--clock=" + initialClock.trim());
        if (initialDate != null && !initialDate.isBlank()) args.add("--date=" + initialDate.trim());
        if (reset) args.add("--reset");

        SimulatorRuntime.start(args.toArray(String[]::new), httpEnabled);
        log.info("SimulatorGameService 启动完成: http={}, 控制口={}, out={}, scale={}, tickMs={}",
                httpEnabled ? "http://127.0.0.1:" + port : "disabled", port, outPath, scale, tickMs);
    }

    @PreDestroy
    public void shutdown() {
        if (!enabled) return;
        try {
            SimulatorRuntime.stop();
            log.info("SimulatorGameService 已优雅停机并保存状态: {}", Paths.get(outDir).toAbsolutePath().normalize());
        } catch (Exception e) {
            log.error("SimulatorGameService 停机保存失败", e);
        }
    }

    private void ensureReady() {
        if (!enabled) throw new IllegalStateException("SimulatorGameService 已禁用");
        if (!SimulatorRuntime.isStarted()) throw new IllegalStateException("SimulatorGameService 尚未启动");
    }

    // ------------------------------------------------------------------ 内部业务接口

    /** 完整状态（同 GET /status）。 */
    public Map<String, Object> status() {
        ensureReady();
        return SimulatorEngineApi.status();
    }

    /** 指定用户 + 角色的世界状态；世界不存在时按身份种子新建。 */
    public Map<String, Object> status(long userId, int roleId) {
        ensureReady();
        return SimulatorEngineApi.status(userId, roleId);
    }

    /** 最近事件（同 GET /events?limit=N），view 可传 null / "proactive" / "brief"。 */
    public Map<String, Object> events(int limit, String view) {
        ensureReady();
        return SimulatorEngineApi.events(limit, view).body();
    }

    public Map<String, Object> events(long userId, int roleId, int limit, String view) {
        ensureReady();
        return SimulatorEngineApi.events(userId, roleId, limit, view).body();
    }

    /** 最近事件（同 GET /events?limit=N）。 */
    public Map<String, Object> events(int limit) {
        return events(limit, null);
    }

    /** 用户说了一句话，返回 canReply / replyBlock / queued 等（同 POST /user）。 */
    public Map<String, Object> userMessage(String text, Object semantics) {
        ensureReady();
        return SimulatorEngineApi.user(text, semantics).body();
    }

    public Map<String, Object> userMessage(String text) {
        return userMessage(text, null);
    }

    public Map<String, Object> userMessage(long userId, int roleId, String text, Object semantics) {
        ensureReady();
        return SimulatorEngineApi.user(userId, roleId, text, semantics).body();
    }

    public Map<String, Object> userMessage(long userId, int roleId, String text) {
        return userMessage(userId, roleId, text, null);
    }

    /**
     * 真实聊天消息入口：用户发消息就更新“用户在场/陪伴余温”等状态，
     * 不被小世界的忙/睡觉回复闸门拦截，也不留下待补回的阻塞消息。
     */
    public Map<String, Object> userChat(String text, Object semantics) {
        ensureReady();
        return SimulatorEngineApi.userChat(text, semantics).body();
    }

    public Map<String, Object> userChat(String text) {
        return userChat(text, null);
    }

    public Map<String, Object> userChat(long userId, int roleId, String text, Object semantics) {
        ensureReady();
        return SimulatorEngineApi.userChat(userId, roleId, text, semantics).body();
    }

    public Map<String, Object> userChat(long userId, int roleId, String text) {
        return userChat(userId, roleId, text, null);
    }

    /** 后补语义判定（同 POST /semantics）。 */
    public Map<String, Object> applySemantics(Map<String, Object> semantics) {
        ensureReady();
        return SimulatorEngineApi.semanticsPost(semantics).body();
    }

    /** 语义结构说明书（同 GET /semantics）。 */
    public Map<String, Object> semanticsSchema() {
        ensureReady();
        return SimulatorEngineApi.semanticsGet();
    }

    /** 插入/悬挂一条指令（同 POST /directive）。 */
    public Map<String, Object> submitDirective(Map<String, Object> directive) {
        ensureReady();
        return SimulatorEngineApi.directivePost(directive).body();
    }

    /** 当前悬挂/最近指令（同 GET /directives）。 */
    public Map<String, Object> directives() {
        ensureReady();
        return SimulatorEngineApi.directivesGet();
    }

    /** 记忆查询（同 POST /recall）。 */
    public Map<String, Object> recall(Map<String, Object> query) {
        ensureReady();
        return SimulatorEngineApi.recallPost(query).body();
    }

    /** 记忆查询说明书（同 GET /recall）。 */
    public Map<String, Object> recallSchema() {
        ensureReady();
        return SimulatorEngineApi.recallGet();
    }

    /** 日日志（同 GET /journal?date=YYYY-MM-DD），date 为空时取今天。 */
    public Map<String, Object> journal(String date) {
        ensureReady();
        return SimulatorEngineApi.journal(date).body();
    }

    /** 重置状态（同 POST /reset）。 */
    public void reset() {
        ensureReady();
        SimulatorEngineApi.reset();
    }

    public void reset(long userId, int roleId) {
        ensureReady();
        SimulatorEngineApi.reset(userId, roleId);
    }

    /** 监听所有新事件（包括主动消息）；返回的句柄 close() 后取消监听。 */
    public AutoCloseable addEventListener(Consumer<Map<String, Object>> listener) {
        ensureReady();
        return SimulatorEngineApi.onEvent(listener);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isHttpEnabled() {
        return httpEnabled;
    }

    public int getPort() {
        return port;
    }
}