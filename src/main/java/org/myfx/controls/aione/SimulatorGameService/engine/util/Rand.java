package org.myfx.controls.aione.SimulatorGameService.engine.util;

/** Global Math.random replacement, optionally seedable for exact Java/Node parity tests. */
public final class Rand {
    public interface Source { double next(); }

    /** 可保存/恢复内部状态的 mulberry32 随机源；每个小世界各持有一个，切换世界时不会串号。 */
    public static final class Mulberry32 implements Source {
        private int state;

        public Mulberry32(int seed) { this.state = seed; }

        @Override
        public double next() {
            state = state + 0x6D2B79F5;
            int t = (state ^ (state >>> 15)) * (state | 1);
            t = (t + (t ^ (t >>> 7)) * (t | 61)) ^ t;
            int x = t ^ (t >>> 14);
            return (x & 0xFFFFFFFFL) / 4294967296.0;
        }

        public int state() { return state; }
        public void restore(int s) { this.state = s; }
    }

    private static Source source = Math::random;

    private Rand() {}

    /** 兼容旧测试：直接替换全局随机源为指定种子的 mulberry32。 */
    public static void seed(long seed) {
        source = seeded(seed);
    }

    /** 用完整 64 位种子构造一个独立的 mulberry32 随机源。 */
    public static Source seeded(long seed) {
        return new Mulberry32((int) (seed ^ (seed >>> 32)));
    }

    public static void use(Source s) { source = s == null ? Math::random : s; }
    public static Source current() { return source; }

    public static double next() { return source.next(); }

    /** Same algorithm as calendar.js hashStr. */
    public static int hashStr(String s) {
        int h = (int) 2166136261L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 16777619;
        }
        return h;
    }

    public static Source mulberry32(int seed) {
        return new Mulberry32(seed);
    }
}