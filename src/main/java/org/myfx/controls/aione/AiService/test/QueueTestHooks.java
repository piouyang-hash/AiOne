package org.myfx.controls.aione.AiService.test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 仅实验项目使用：把队列消费者退出/解锁的竞态窗口人为拉长，用于稳定复现和验证丢唤醒问题。
 * 默认延迟均为 0，不影响正常行为。
 */
public final class QueueTestHooks {

    private static final AtomicLong EXIT_DELAY_MS = new AtomicLong(0);
    private static final AtomicLong UNLOCK_DELAY_MS = new AtomicLong(0);
    private static final AtomicBoolean EXIT_DELAY_ACTIVE = new AtomicBoolean(false);
    private static final AtomicBoolean UNLOCK_DELAY_ACTIVE = new AtomicBoolean(false);

    private QueueTestHooks() {
    }

    public static long getExitDelayMs() {
        return EXIT_DELAY_MS.get();
    }

    public static long getUnlockDelayMs() {
        return UNLOCK_DELAY_MS.get();
    }

    public static void setDelays(long exitDelayMs, long unlockDelayMs) {
        EXIT_DELAY_MS.set(Math.max(0, exitDelayMs));
        UNLOCK_DELAY_MS.set(Math.max(0, unlockDelayMs));
    }

    public static void enterExitDelay() {
        EXIT_DELAY_ACTIVE.set(true);
    }

    public static void leaveExitDelay() {
        EXIT_DELAY_ACTIVE.set(false);
    }

    public static void enterUnlockDelay() {
        UNLOCK_DELAY_ACTIVE.set(true);
    }

    public static void leaveUnlockDelay() {
        UNLOCK_DELAY_ACTIVE.set(false);
    }

    public static Map<String, Object> snapshot() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("exitDelayMs", EXIT_DELAY_MS.get());
        map.put("unlockDelayMs", UNLOCK_DELAY_MS.get());
        map.put("exitDelayActive", EXIT_DELAY_ACTIVE.get());
        map.put("unlockDelayActive", UNLOCK_DELAY_ACTIVE.get());
        return map;
    }
}