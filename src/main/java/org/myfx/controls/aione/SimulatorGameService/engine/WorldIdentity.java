package org.myfx.controls.aione.SimulatorGameService.engine;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * 一个小世界的身份：userId + roleId。
 * 这两个字段同时决定状态隔离键和确定性随机种子；同一个用户、同一个角色重建时得到相同的种子。
 */
public final class WorldIdentity {
    public static final WorldIdentity DEFAULT = new WorldIdentity(0L, 1);

    private final long userId;
    private final int roleId;
    private final long seed;

    public WorldIdentity(long userId, int roleId) {
        this.userId = Math.max(0L, userId);
        this.roleId = roleId <= 0 ? 1 : roleId;
        this.seed = deriveSeed(this.userId, this.roleId);
    }

    public long userId() { return userId; }
    public int roleId() { return roleId; }
    public long seed() { return seed; }

    /** 带角色前缀的固定目录名，例如 u1001_r2。 */
    public String dirName() { return "u" + userId + "_r" + roleId; }

    /** 对外展示的身份字符串，例如 1001:2。 */
    public String id() { return userId + ":" + roleId; }

    public boolean isDefault() { return userId == 0L && roleId == 1; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof WorldIdentity other)) return false;
        return userId == other.userId && roleId == other.roleId;
    }

    @Override
    public int hashCode() { return Objects.hash(userId, roleId); }

    @Override
    public String toString() { return id(); }

    /**
     * FNV-1a 64 位哈希 + splitmix64 搅拌，跨 JVM 稳定且不依赖 Java String.hashCode。
     * 输入包含版本盐，避免以后修改算法时与旧种子撞车；要改算法必须升版本。
     */
    public static long deriveSeed(long userId, int roleId) {
        byte[] bytes = ("aione-world-v1|" + Math.max(0L, userId) + "|" + (roleId <= 0 ? 1 : roleId))
                .getBytes(StandardCharsets.UTF_8);
        long h = 0xcbf29ce484222325L;
        for (byte b : bytes) {
            h ^= (b & 0xffL);
            h *= 0x100000001b3L;
        }
        h ^= (h >>> 30);
        h *= 0xbf58476d1ce4e5b9L;
        h ^= (h >>> 27);
        h *= 0x94d049bb133111ebL;
        h ^= (h >>> 31);
        return h;
    }
}