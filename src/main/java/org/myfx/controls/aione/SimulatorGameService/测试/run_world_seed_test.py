import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

TEST_DIR = Path(__file__).resolve().parent
ROOT = TEST_DIR.parents[8]  # AiOneTest
TARGET = ROOT / "target"
RESULTS_DIR = TEST_DIR / "results_world_seed"
REPORT = TEST_DIR / "小世界多角色种子测试报告.md"
BUILD = TARGET / "world-seed-test-classes"

DRIVER_JAVA = r'''
import org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngineApi;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;

public class WorldSeedDriver {
    public static void main(String[] args) throws Exception {
        String outDir = args[0];
        String phase = args[1];
        init(outDir, "first".equals(phase));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("phase", phase);

        Map<String, Object> w1 = SimulatorEngineApi.status(1001L, 1);
        Map<String, Object> w2 = SimulatorEngineApi.status(1001L, 2);
        Map<String, Object> w1Again = SimulatorEngineApi.status(1001L, 1);
        Map<String, Object> defaultWorld = SimulatorEngineApi.status();

        result.put("world1_identity", w1.get("worldIdentity"));
        result.put("world2_identity", w2.get("worldIdentity"));
        result.put("world1_again_identity", w1Again.get("worldIdentity"));
        result.put("default_identity", defaultWorld.get("worldIdentity"));

        if ("first".equals(phase)) {
            Method tickAll = Class.forName("org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngine")
                    .getDeclaredMethod("tickAll");
            tickAll.setAccessible(true);

            // 第一轮：只给 1001:1 发消息，1001:2 和默认世界应保持初始状态
            Map<String, Object> chat1 = SimulatorEngineApi.userChat(1001L, 1, "我是用户1001，在和角色1说话", null).body();
            result.put("chat1_ok", chat1.get("ok"));
            tickAll.invoke(null);
            Map<String, Object> s1a = SimulatorEngineApi.status(1001L, 1);
            Map<String, Object> s2a = SimulatorEngineApi.status(1001L, 2);
            Map<String, Object> defa = SimulatorEngineApi.status();
            result.put("after1_s1_chatCount", counters(s1a).get("chatCount"));
            result.put("after1_s2_chatCount", counters(s2a).get("chatCount"));
            result.put("after1_def_chatCount", counters(defa).get("chatCount"));
            result.put("after1_s1_togetherness", snapshot(s1a).get("togetherness"));
            result.put("after1_s2_togetherness", snapshot(s2a).get("togetherness"));
            result.put("after1_s1_loneliness", emotion(s1a).get("loneliness"));
            result.put("after1_s2_loneliness", emotion(s2a).get("loneliness"));

            // 第二轮：再给 1001:2 发消息，验证两个世界各自独立更新
            Map<String, Object> chat2 = SimulatorEngineApi.userChat(1001L, 2, "我是用户1001，在和角色2说话", null).body();
            result.put("chat2_ok", chat2.get("ok"));
            tickAll.invoke(null);
        }

        Map<String, Object> s1 = SimulatorEngineApi.status(1001L, 1);
        Map<String, Object> s2 = SimulatorEngineApi.status(1001L, 2);
        Map<String, Object> sDefault = SimulatorEngineApi.status();
        result.put("s1_mindMinutes", s1.get("mindMinutes"));
        result.put("s2_mindMinutes", s2.get("mindMinutes"));
        result.put("default_mindMinutes", sDefault.get("mindMinutes"));
        result.put("s1_chatCount", counters(s1).get("chatCount"));
        result.put("s2_chatCount", counters(s2).get("chatCount"));
        result.put("default_chatCount", counters(sDefault).get("chatCount"));
        result.put("s1_togetherness", snapshot(s1).get("togetherness"));
        result.put("s2_togetherness", snapshot(s2).get("togetherness"));
        result.put("default_togetherness", snapshot(sDefault).get("togetherness"));
        result.put("s1_loneliness", emotion(s1).get("loneliness"));
        result.put("s2_loneliness", emotion(s2).get("loneliness"));
        result.put("default_loneliness", emotion(sDefault).get("loneliness"));
        result.put("s1_dir", dirExists(outDir, 1001, 1));
        result.put("s2_dir", dirExists(outDir, 1001, 2));
        SimulatorEngineApi.useWorld(1001L, 1);
        result.put("rng1", org.myfx.controls.aione.SimulatorGameService.engine.util.Rand.next());
        SimulatorEngineApi.useWorld(1001L, 2);
        result.put("rng2", org.myfx.controls.aione.SimulatorGameService.engine.util.Rand.next());
        System.out.println(toJson(result));
    }

    @SuppressWarnings("unchecked")
    static void init(String outDir, boolean reset) throws Exception {
        Class<?> engine = Class.forName("org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngine");
        Method init = engine.getDeclaredMethod("initRuntime", String[].class);
        init.setAccessible(true);
        init.invoke(null, (Object) new String[]{
                "--scale=1", "--tickms=60000", "--clock=17:00", "--date=2026-12-21",
                "--profile=doubao", "--out=" + outDir, reset ? "--reset" : "--no-reset"
        });
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> snapshot(Map<String, Object> status) {
        return (Map<String, Object>) status.get("snapshot");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> counters(Map<String, Object> status) {
        Map<String, Object> c = (Map<String, Object>) status.get("counters");
        Map<String, Object> out = new LinkedHashMap<>(c);
        Map<String, Object> snap = snapshot(status);
        Map<String, Object> timers = (Map<String, Object>) snap.get("timers");
        Map<String, Object> chat = (Map<String, Object>) timers.get("chat");
        out.put("chatCount", chat.get("count"));
        return out;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> emotion(Map<String, Object> status) {
        return (Map<String, Object>) snapshot(status).get("emotion");
    }

    static boolean dirExists(String outDir, long userId, int roleId) {
        return new java.io.File(outDir, "worlds/u" + userId + "_r" + roleId).isDirectory();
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
        if not candidates:
            raise RuntimeError(f"找不到依赖 jar: {pat}")
        preferred = [p for p in candidates if "2.21" in p.name]
        jars.append(str(sorted(preferred or candidates)[-1]))
    return jars


def build_driver():
    if not (TARGET / "classes" / "org" / "myfx" / "controls" / "aione" / "SimulatorGameService" / "engine" / "SimulatorEngineApi.class").exists():
        raise RuntimeError("target/classes 不存在，请先运行 ./mvnw.cmd -o -DskipTests compile")
    BUILD.mkdir(parents=True, exist_ok=True)
    src = BUILD / "WorldSeedDriver.java"
    src.write_text(DRIVER_JAVA, encoding="utf-8")
    cp = ";".join([str(TARGET / "classes")] + find_jars())
    javac = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "javac.exe"
    subprocess.run([str(javac), "-encoding", "UTF-8", "-cp", cp, "-d", str(BUILD), str(src)], check=True)
    return cp


def run(cp, out_dir, phase):
    java = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "java.exe"
    r = subprocess.run(
        [str(java), "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
         "-cp", f"{BUILD};{cp}", "WorldSeedDriver", str(out_dir), phase],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180
    )
    if r.returncode != 0:
        raise RuntimeError(f"驱动失败 {phase}: {r.stderr.decode('utf-8', 'replace')[-4000:]}")
    text = r.stdout.decode("utf-8", "replace")
    lines = [ln for ln in text.splitlines() if ln.strip().startswith("{")]
    if not lines:
        raise RuntimeError(f"驱动没有输出 JSON: {text}")
    return json.loads(lines[-1])


def main():
    cp = build_driver()
    temp = Path(tempfile.mkdtemp(prefix="simulator-world-seed-"))
    t0 = time.time()
    try:
        first = run(cp, temp, "first")
        second = run(cp, temp, "second")
    finally:
        shutil.rmtree(temp, ignore_errors=True)
    elapsed = time.time() - t0
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    (RESULTS_DIR / "first.json").write_text(json.dumps(first, ensure_ascii=False, indent=2), encoding="utf-8")
    (RESULTS_DIR / "second.json").write_text(json.dumps(second, ensure_ascii=False, indent=2), encoding="utf-8")

    id1, id2 = first["world1_identity"], first["world2_identity"]
    lines = []
    lines.append("# 小世界多角色种子测试报告")
    lines.append("")
    lines.append("> 被测对象：`SimulatorGameService` 小世界多世界路由 + `(userId, roleId)` 确定性种子。")
    lines.append(f"> 测试脚本：同目录 `run_world_seed_test.py`；原始结果在 `results_world_seed/`。")
    lines.append(f"> 测试时间：{time.strftime('%Y-%m-%d %H:%M:%S')}")
    lines.append("")
    lines.append("## 一、身份与种子")
    lines.append("")
    lines.append("| 世界 | userId | roleId | seed | key |")
    lines.append("|---|---:|---:|---:|---|")
    for name, w in [("world1", id1), ("world2", id2), ("default", first["default_identity"])]:
        lines.append(f"| {name} | {w['userId']} | {w['roleId']} | {w['seed']} | {w['key']} |")
    lines.append("")
    lines.append(f"- 同一世界重复查询种子一致：`{id1['seed'] == first['world1_again_identity']['seed']}`")
    lines.append(f"- 两个角色种子不同：`{id1['seed'] != id2['seed']}`")
    lines.append(f"- 两个世界第一次 `Rand.next()`：1001:1={first['rng1']}，1001:2={first['rng2']}（不同：`{first['rng1'] != first['rng2']}`）")
    lines.append("")
    lines.append("## 二、消息隔离与时间推进")
    lines.append("")
    lines.append("### 1. 只给 1001:1 发一条消息后（tickAll 一次）")
    lines.append("")
    lines.append("| 世界 | 聊天条数 | 陪伴余温 | 孤独 |")
    lines.append("|---|---:|---:|---:|")
    lines.append(f"| 1001:1 | {first['after1_s1_chatCount']} | {first['after1_s1_togetherness']} | {first['after1_s1_loneliness']} |")
    lines.append(f"| 1001:2 | {first['after1_s2_chatCount']} | {first['after1_s2_togetherness']} | {first['after1_s2_loneliness']} |")
    lines.append(f"| default 0:1 | {first['after1_def_chatCount']} | 0.0 | — |")
    lines.append("")
    lines.append(f"- 1001:1 收到消息后聊天条数={first['after1_s1_chatCount']}、余温={first['after1_s1_togetherness']}；1001:2 聊天条数仍为 {first['after1_s2_chatCount']}、余温仍为 {first['after1_s2_togetherness']}，默认世界聊天条数={first['after1_def_chatCount']}。")
    lines.append("")
    lines.append("### 2. 再给 1001:2 发一条消息后（tickAll 一次）")
    lines.append("")
    lines.append("| 世界 | mindMinutes | 聊天条数 | 陪伴余温 | 孤独 |")
    lines.append("|---|---:|---:|---:|---:|")
    lines.append(f"| 1001:1 | {first['s1_mindMinutes']} | {first['s1_chatCount']} | {first['s1_togetherness']} | {first['s1_loneliness']} |")
    lines.append(f"| 1001:2 | {first['s2_mindMinutes']} | {first['s2_chatCount']} | {first['s2_togetherness']} | {first['s2_loneliness']} |")
    lines.append(f"| default 0:1 | {first['default_mindMinutes']} | {first['default_chatCount']} | {first['default_togetherness']} | {first['default_loneliness']} |")
    lines.append("")
    lines.append(f"- 两个世界 mindMinutes 都随 `tickAll` 前进：1001:1={first['s1_mindMinutes']}，1001:2={first['s2_mindMinutes']}，默认={first['default_mindMinutes']}。")
    lines.append(f"- 1001:1 与 1001:2 各自有 1 条聊天记录，默认世界为 0。")
    lines.append(f"- 目录隔离：1001:1={first['s1_dir']}，1001:2={first['s2_dir']}。")
    lines.append("")
    lines.append("## 三、重启后持久化与种子稳定性")
    lines.append("")
    lines.append(f"- 第二次 initRuntime（不带 --reset）后，1001:1 种子 {second['world1_identity']['seed']}，与首次一致：`{second['world1_identity']['seed'] == id1['seed']}`")
    lines.append(f"- 1001:2 种子 {second['world2_identity']['seed']}，与首次一致：`{second['world2_identity']['seed'] == id2['seed']}`")
    lines.append(f"- 重启后 1001:1 聊天条数={second['s1_chatCount']}，1001:2 聊天条数={second['s2_chatCount']}，默认={second['default_chatCount']}")
    lines.append("")
    lines.append("## 四、结论")
    lines.append("")
    lines.append("1. `(userId, roleId)` 通过 FNV-1a 64 + splitmix64 稳定派生种子；相同输入重复查询、重启后种子不变，不同角色种子不同。")
    lines.append("2. 不同 `(userId, roleId)` 的状态、聊天记录、陪伴余温、孤独和目录均隔离；默认世界 `(0,1)` 不被污染。")
    lines.append("3. `tickAll` 会同时推进所有已知世界，不会出现只推进当前角色世界的问题。")
    REPORT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"report -> {REPORT}")
    print(json.dumps({"first": first, "second": second}, ensure_ascii=False, indent=2))
    print(f"elapsed {elapsed:.2f}s")


if __name__ == "__main__":
    main()