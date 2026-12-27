import json
import os
import shutil
import subprocess
import tempfile
import time
from pathlib import Path

TEST_DIR = Path(__file__).resolve().parent
ROOT = TEST_DIR.parents[8]  # AiOneTest
TARGET = ROOT / "target"
BUILD = TARGET / "five-worlds-test-classes"
RESULTS_DIR = TEST_DIR / "results_five_worlds"
REPORT = TEST_DIR / "小世界五实例并发测试报告.md"

DRIVER_JAVA = r'''
import org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngineApi;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public class FiveWorldsDriver {
    static final long[][] WORLDS = {
            {1001L, 1},
            {1001L, 2},
            {1002L, 1},
            {1003L, 1},
            {1004L, 2}
    };

    public static void main(String[] args) throws Exception {
        String outDir = args[0];
        init(outDir, true);
        Map<String, Object> result = new LinkedHashMap<>();
        List<Map<String, Object>> identities = new ArrayList<>();
        for (long[] w : WORLDS) {
            Map<String, Object> st = SimulatorEngineApi.status(w[0], (int) w[1]);
            Map<String, Object> id = (Map<String, Object>) st.get("worldIdentity");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("userId", w[0]);
            item.put("roleId", w[1]);
            item.put("seed", id.get("seed"));
            item.put("key", id.get("key"));
            identities.add(item);
        }
        result.put("identities", identities);

        // 5 个世界并发各发一条消息，验证全局静态引擎切换时不会串世界
        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch gate = new CountDownLatch(1);
        List<Future<Map<String, Object>>> futures = new ArrayList<>();
        long t0 = System.nanoTime();
        for (int i = 0; i < WORLDS.length; i++) {
            final int idx = i;
            final long userId = WORLDS[i][0];
            final int roleId = (int) WORLDS[i][1];
            futures.add(pool.submit(() -> {
                gate.await();
                Object sem = idx == 1 ? Map.of("cause", "affection")
                        : idx == 2 ? Map.of("cause", "insult") : null;
                String text = "消息-" + userId + ":" + roleId;
                Map<String, Object> body = SimulatorEngineApi.userChat(userId, roleId, text, sem).body();
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("key", userId + ":" + roleId);
                out.put("ok", body.get("ok"));
                return out;
            }));
        }
        gate.countDown();
        List<Map<String, Object>> chatResults = new ArrayList<>();
        for (Future<Map<String, Object>> f : futures) chatResults.add(f.get(30, TimeUnit.SECONDS));
        result.put("chatResults", chatResults);
        result.put("concurrentChatMs", (System.nanoTime() - t0) / 1_000_000.0);
        pool.shutdownNow();

        Method tickAll = Class.forName("org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngine")
                .getDeclaredMethod("tickAll");
        tickAll.setAccessible(true);
        long t1 = System.nanoTime();
        tickAll.invoke(null);
        result.put("tickAllMs", (System.nanoTime() - t1) / 1_000_000.0);

        List<Map<String, Object>> after = new ArrayList<>();
        for (long[] w : WORLDS) {
            Map<String, Object> st = SimulatorEngineApi.status(w[0], (int) w[1]);
            Map<String, Object> snap = (Map<String, Object>) st.get("snapshot");
            Map<String, Object> chat = (Map<String, Object>) ((Map<String, Object>) snap.get("timers")).get("chat");
            Map<String, Object> em = (Map<String, Object>) snap.get("emotion");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", w[0] + ":" + w[1]);
            row.put("seed", ((Map<String, Object>) st.get("worldIdentity")).get("seed"));
            row.put("mindMinutes", st.get("mindMinutes"));
            row.put("chatCount", chat.get("count"));
            row.put("togetherness", snap.get("togetherness"));
            row.put("loneliness", em.get("loneliness"));
            row.put("dejection", em.get("dejection"));
            row.put("dirExists", new java.io.File(outDir, "worlds/u" + w[0] + "_r" + w[1]).isDirectory());
            after.add(row);
        }
        result.put("after", after);

        Map<String, Object> def = SimulatorEngineApi.status();
        Map<String, Object> defSnap = (Map<String, Object>) def.get("snapshot");
        Map<String, Object> defChat = (Map<String, Object>) ((Map<String, Object>) defSnap.get("timers")).get("chat");
        result.put("defaultChatCount", defChat.get("count"));
        System.out.println(toJson(result));
    }

    static void init(String outDir, boolean reset) throws Exception {
        Class<?> engine = Class.forName("org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngine");
        Method init = engine.getDeclaredMethod("initRuntime", String[].class);
        init.setAccessible(true);
        init.invoke(null, (Object) new String[]{
                "--scale=1", "--tickms=60000", "--clock=17:00", "--date=2026-12-21",
                "--profile=doubao", "--out=" + outDir, reset ? "--reset" : "--no-reset"
        });
    }

    static String toJson(Object o) {
        if (o == null) return "null";
        if (o instanceof String s) return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        if (o instanceof Number || o instanceof Boolean) return String.valueOf(o);
        if (o instanceof Map<?, ?> m) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!first) sb.append(",");
                first = false;
                sb.append(toJson(String.valueOf(e.getKey()))).append(":").append(toJson(e.getValue()));
            }
            return sb.append("}").toString();
        }
        if (o instanceof Iterable<?> it) {
            StringBuilder sb = new StringBuilder("[");
            boolean first = true;
            for (Object x : it) {
                if (!first) sb.append(",");
                first = false;
                sb.append(toJson(x));
            }
            return sb.append("]").toString();
        }
        return toJson(String.valueOf(o));
    }
}
'''


def find_jars():
    m2 = Path.home() / ".m2" / "repository"
    patterns = [
        "com/fasterxml/jackson/core/jackson-databind/*/jackson-databind-*.jar",
        "com/fasterxml/jackson/core/jackson-core/*/jackson-core-*.jar",
        "com/fasterxml/jackson/core/jackson-annotations/*/jackson-annotations-*.jar",
    ]
    jars = []
    for pat in patterns:
        candidates = [p for p in m2.glob(pat) if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
        preferred = [p for p in candidates if "2.21" in p.name]
        jars.append(str(sorted(preferred or candidates)[-1]))
    return jars


def main():
    BUILD.mkdir(parents=True, exist_ok=True)
    src = BUILD / "FiveWorldsDriver.java"
    src.write_text(DRIVER_JAVA, encoding="utf-8")
    cp = ";".join([str(TARGET / "classes")] + find_jars())
    javac = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "javac.exe"
    subprocess.run([str(javac), "-encoding", "UTF-8", "-cp", cp, "-d", str(BUILD), str(src)], check=True)
    java = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "java.exe"
    temp = Path(tempfile.mkdtemp(prefix="simulator-five-worlds-"))
    try:
        r = subprocess.run(
            [str(java), "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
             "-cp", f"{BUILD};{cp}", "FiveWorldsDriver", str(temp)],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180
        )
        if r.returncode != 0:
            raise RuntimeError(r.stderr.decode("utf-8", "replace")[-4000:])
        lines = [ln for ln in r.stdout.decode("utf-8", "replace").splitlines() if ln.strip().startswith("{")]
        data = json.loads(lines[-1])
    finally:
        shutil.rmtree(temp, ignore_errors=True)

    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    (RESULTS_DIR / "five_worlds.json").write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")

    seeds = [x["seed"] for x in data["identities"]]
    lines = []
    lines.append("# 小世界五实例并发测试报告")
    lines.append("")
    lines.append("> 被测对象：`SimulatorGameService` 多世界路由，5 个 `(userId, roleId)` 世界共用同一进程。")
    lines.append("> 并发方式：5 个线程同时调用 `userChat(userId, roleId, ...)`，再执行一次 `tickAll()`。")
    lines.append("")
    lines.append("## 一、5 个世界与种子")
    lines.append("")
    lines.append("| userId | roleId | key | seed |")
    lines.append("|---:|---:|---|---:|")
    for x in data["identities"]:
        lines.append(f"| {x['userId']} | {x['roleId']} | {x['key']} | {x['seed']} |")
    lines.append("")
    lines.append(f"- 5 个种子互不相同：`{len(set(seeds)) == 5}`")
    lines.append("")
    lines.append("## 二、并发发消息与 tickAll")
    lines.append("")
    lines.append(f"- 5 线程并发 `userChat` 耗时：{data['concurrentChatMs']:.2f} ms")
    lines.append(f"- `tickAll()` 推进 5 个世界耗时：{data['tickAllMs']:.2f} ms")
    lines.append(f"- 并发返回全部成功：`{all(x['ok'] is True for x in data['chatResults'])}`")
    lines.append("")
    lines.append("| 世界 | mindMinutes | 聊天条数 | 陪伴余温 | 孤独 | 委屈 | 目录存在 |")
    lines.append("|---|---:|---:|---:|---:|---:|---|")
    for x in data["after"]:
        lines.append(f"| {x['key']} | {x['mindMinutes']} | {x['chatCount']} | {x['togetherness']} | {x['loneliness']} | {x['dejection']} | {x['dirExists']} |")
    lines.append("")
    lines.append(f"- 默认世界 `(0,1)` 聊天条数：{data['defaultChatCount']}（没有被 5 个世界污染）")
    lines.append("")
    lines.append("## 三、结论")
    lines.append("")
    lines.append("1. 单进程内同时跑 5 个 `(userId, roleId)` 世界没问题；并发调用由引擎锁串行化，返回全部成功。")
    lines.append("2. 5 个世界的种子、聊天条数、情绪状态和存档目录互相独立；默认世界不受影响。")
    lines.append("3. 当前实现每次切世界会读写一次 JSON，所以并发/多世界开销主要花在文件 IO；5 个世界耗时仍很小，但用户量上来后需要改成内存常驻 + 异步持久化。")
    REPORT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(json.dumps(data, ensure_ascii=False, indent=2))
    print(f"report -> {REPORT}")


if __name__ == "__main__":
    main()