package org.myfx.controls.aione.SimulatorGameService.engine;

import com.sun.net.httpserver.HttpServer;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 小世界引擎运行时生命周期管理。
 * 负责嵌入式启动/停止、定时 tick 调度与调试 HTTP 控制口；由 {@code SimulatorGameService} 随 Spring 生命周期调用。
 */
public final class SimulatorRuntime {
    private static ScheduledExecutorService exec;
    private static HttpServer server;
    private static boolean started;

    private SimulatorRuntime() {}

    public static synchronized void start(String[] args) {
        start(args, true);
    }

    public static synchronized void start(String[] args, boolean httpEnabled) {
        if (started) throw new IllegalStateException("SimulatorRuntime already started");
        SimulatorEngine.initRuntime(args);
        if (SimulatorEngine.FF_MIN > 0) throw new IllegalArgumentException("--ff is not supported in embedded mode");
        if (httpEnabled) {
            try {
                server = SimulatorEngine.startHttpServer(SimulatorEngine.PORT);
            } catch (Exception e) {
                throw new IllegalStateException("[http] " + e.getMessage(), e);
            }
            SimulatorEngine.printRuntimeBanner();
        }

        exec = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "mind-tick");
            t.setDaemon(true);
            return t;
        });
        long tickMs = (long) SimulatorEngine.TICK_MS;
        exec.scheduleAtFixedRate(() -> SimulatorEngine.tickAll(), tickMs, tickMs, TimeUnit.MILLISECONDS);
        SimulatorEngine.saveState();
        started = true;
    }

    public static synchronized void stop() {
        if (!started) return;
        started = false;
        if (exec != null) {
            exec.shutdownNow();
            exec = null;
        }
        if (server != null) {
            server.stop(0);
            server = null;
        }
        synchronized (SimulatorEngine.LOCK) {
            SimulatorEngine.saveState();
        }
    }

    public static synchronized boolean isStarted() {
        return started;
    }
}