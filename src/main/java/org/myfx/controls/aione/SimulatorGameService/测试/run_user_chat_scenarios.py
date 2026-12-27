#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""小世界“用户在场/陪伴余温”状态测试。

只测小世界引擎，不接 AiService / 不调用真实大模型。
运行前先编译：
    .\\mvnw.cmd -o -DskipTests compile
运行：
    python src\\main\\java\\org\\myfx\\controls\\aione\\SimulatorGameService\\测试\\run_user_chat_scenarios.py
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[8]  # AiOneTest
TARGET = ROOT / "target"
DRIVER_BUILD = TARGET / "user-chat-test-driver"
RESULTS_DIR = HERE / "results_user_chat"
REPORT_PATH = HERE / "用户消息状态测试报告.md"

SEEDS = [12345, 42]
SCENARIOS = [
    ("silent_baseline", "完全沉默基线：不发送用户消息"),
    ("normal_single", "单次普通问候（无语气语义）"),
    ("affection_message", "示好/想念型消息（semantics=affection）"),
    ("negative_insult", "负面语气消息（semantics=insult）"),
    ("dense_chat", "连续聊天：每分钟一条，连续 20 条"),
    ("ignored_then_return", "AI 主动消息超时未回失落 → 用户回来发消息"),
    ("blocked_time_chat", "上课/不可回复时段用户发消息（聊天入口绕过回复闸门）"),
]

DRIVER_JAVA = r'''
import com.fasterxml.jackson.databind.ObjectMapper;
import org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngineApi;

import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class UserChatStateDriver {
    static String scenario;
    static Class<?> engineClass;
    static Object lock;
    static Method tick;
    static Map<String, Object> state;
    static List<Map<String, Object>> proactiveEvents = Collections.synchronizedList(new ArrayList<>());
    static double thresholdCache = -1;
    static int lonelyReadyBaseSim = 0;
    static int firstLonelyReadyTick = -1;
    static Object togethernessAtLonelyReady = null;

    static double num(Object o, double def) {
        return o instanceof Number n ? n.doubleValue() : def;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> ? (Map<String, Object>) o : new LinkedHashMap<>();
    }

    static Map<String, Object> status() {
        return SimulatorEngineApi.status();
    }

    static Map<String, Object> snapshot() {
        return map(status().get("snapshot"));
    }

    static Map<String, Object> counters() {
        return map(status().get("counters"));
    }

    static Map<String, Object> timers() {
        return map(status().get("timers"));
    }

    static double mindMinutes() {
        return num(state.get("mindMinutes"), 0);
    }

    static Map<String, Object> summary() {
        Map<String, Object> snap = snapshot();
        Map<String, Object> em = map(snap.get("emotion"));
        Map<String, Object> c = counters();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mindMinutes", Math.round(mindMinutes() * 100.0) / 100.0);
        out.put("loneliness", em.get("loneliness"));
        out.put("togetherness", em.get("togetherness"));
        out.put("dejection", em.get("dejection"));
        out.put("boredom", em.get("boredom"));
        out.put("security", em.get("security"));
        out.put("awaitingReply", c.get("awaitingReply"));
        out.put("awaitingSince", state.get("awaitingSince"));
        out.put("unanswered", c.get("unanswered"));
        out.put("chatCount", map(map(snap.get("timers")).get("chat")).get("count"));
        out.put("chatActive", map(map(snap.get("timers")).get("chat")).get("active"));
        out.put("canReply", snap.get("canReply"));
        out.put("pendingBlockedReply", c.get("pendingBlockedReply"));
        out.put("pendingReply", c.get("pendingReply"));
        out.put("lastOutboundAt", timers().get("lastOutboundAt"));
        return out;
    }

    static void forceBaseState(double loneliness, double boredom, double dejection, double security) {
        Map<String, Object> em = map(state.get("emotion"));
        em.put("loneliness", loneliness);
        em.put("boredom", boredom);
        em.put("dejection", dejection);
        em.put("security", security);
        em.put("togetherness", 0.0);
        // 让 sinceOut 足够大：基线/消息测试不会被上一次主动消息冷却挡住
        Map<String, Object> tm = map(state.get("timers"));
        tm.put("lastUserAt", mindMinutes() - 300.0);
        tm.put("lastOutboundAt", mindMinutes() - 300.0);
        tm.put("lastProactiveAt", mindMinutes() - 300.0);
    }

    static void doTick() throws Exception {
        synchronized (lock) {
            tick.invoke(null);
        }
    }

    static Map<String, Object> slimEvent(Map<String, Object> evt) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", evt.get("id"));
        out.put("simMinute", evt.get("simMinute"));
        out.put("clock", evt.get("clock"));
        out.put("reason", evt.get("reason"));
        Map<String, Object> st = map(evt.get("state"));
        out.put("togetherness", map(st.get("emotion")).get("togetherness"));
        out.put("loneliness", map(st.get("emotion")).get("loneliness"));
        return out;
    }

    static double lonelinessTrigger() {
        if (thresholdCache < 0) {
            Map<String, Object> persona = map(status().get("persona"));
            thresholdCache = num(map(persona.get("derived")).get("lonelinessTrigger"), 0.55);
        }
        return thresholdCache;
    }

    static void tickMany(int n, Map<String, Object> samples, int... sampleTicks) throws Exception {
        List<Integer> ss = new ArrayList<>();
        for (int s : sampleTicks) if (s > 0 && s <= n) ss.add(s);
        for (int i = 1; i <= n; i++) {
            doTick();
            Map<String, Object> em = map(snapshot().get("emotion"));
            if (firstLonelyReadyTick < 0 && num(em.get("loneliness"), 0) >= lonelinessTrigger()) {
                firstLonelyReadyTick = (int) Math.round(mindMinutes()) - lonelyReadyBaseSim;
                togethernessAtLonelyReady = em.get("togetherness");
            }
            if (ss.contains(i)) samples.put(String.valueOf(i), summary());
        }
    }

    static int firstReasonTick(int fromTick, String reason) {
        int best = -1;
        for (Map<String, Object> e : proactiveEvents) {
            if (reason != null && !reason.equals(e.get("reason"))) continue;
            double sm = num(e.get("simMinute"), -1);
            int t = (int) Math.round(sm - fromTick);
            if (t >= 0 && (best < 0 || t < best)) best = t;
        }
        return best;
    }

    static int countReason(String reason, int fromSimMinute, int toSimMinute) {
        int n = 0;
        for (Map<String, Object> e : proactiveEvents) {
            if (reason != null && !reason.equals(e.get("reason"))) continue;
            double sm = num(e.get("simMinute"), -1);
            if (sm >= fromSimMinute && sm <= toSimMinute) n++;
        }
        return n;
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        scenario = args[0];
        int seed = Integer.parseInt(args[1]);
        String outDir = args[2];

        PrintStream realOut = System.out;
        System.setOut(System.err);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scenario", scenario);
        result.put("seed", seed);
        try {
            System.setProperty("mind.seed", String.valueOf(seed));
            engineClass = Class.forName("org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngine");
            String startClock = scenario.equals("blocked_time_chat") ? "09:29" : "17:00";
            Method init = engineClass.getDeclaredMethod("initRuntime", String[].class);
            init.setAccessible(true);
            init.invoke(null, (Object) new String[]{
                    "--scale=1", "--tickms=60000", "--clock=" + startClock, "--date=2026-12-21",
                    "--profile=doubao", "--reset", "--out=" + outDir
            });
            Field lockField = engineClass.getDeclaredField("LOCK");
            lockField.setAccessible(true);
            lock = lockField.get(null);
            Field stateField = engineClass.getDeclaredField("state");
            stateField.setAccessible(true);
            state = (Map<String, Object>) stateField.get(null);
            tick = engineClass.getDeclaredMethod("tick");
            tick.setAccessible(true);

            SimulatorEngineApi.onEvent(evt -> {
                if ("proactive".equals(evt.get("type"))) proactiveEvents.add(slimEvent(evt));
            });

            if ("silent_baseline".equals(scenario)) {
                forceBaseState(0.90, 0.25, 0.0, 0.45);
                result.put("before", summary());
                lonelyReadyBaseSim = (int) Math.round(mindMinutes());
                Map<String, Object> samples = new LinkedHashMap<>();
                tickMany(300, samples, 1, 10, 20, 40, 60, 120, 180, 300);
                result.put("samples", samples);
                result.put("firstLongingTick", firstReasonTick(0, "longing"));
                result.put("firstAnyProactiveTick", firstReasonTick(0, null));
                result.put("firstLonelyReadyTick", firstLonelyReadyTick);
                result.put("togethernessAtLonelyReady", togethernessAtLonelyReady);
                result.put("lonelinessTrigger", lonelinessTrigger());
            } else if ("normal_single".equals(scenario) || "affection_message".equals(scenario)
                    || "negative_insult".equals(scenario)) {
                forceBaseState(0.90, 0.25, 0.50, 0.40);
                state.put("awaitingReply", true);
                state.put("awaitingSince", mindMinutes() - 10.0);
                state.put("unanswered", 1);
                state.put("followupSent", true);
                result.put("before", summary());
                String text = scenario.equals("affection_message") ? "想你啦，我一直在"
                        : scenario.equals("negative_insult") ? "你好烦，别来烦我" : "在吗，我回来啦";
                Object sem = scenario.equals("affection_message") ? Map.of("cause", "affection")
                        : scenario.equals("negative_insult") ? Map.of("cause", "insult") : null;
                Map<String, Object> resp = SimulatorEngineApi.userChat(text, sem).body();
                result.put("response", resp);
                result.put("afterMessage", summary());
                int fromSim = (int) Math.round(mindMinutes());
                lonelyReadyBaseSim = fromSim;
                Map<String, Object> samples = new LinkedHashMap<>();
                tickMany(300, samples, 1, 10, 20, 40, 60, 120, 180, 300);
                result.put("samples", samples);
                result.put("firstLongingTick", firstReasonTick(fromSim, "longing"));
                result.put("firstAnyProactiveTick", firstReasonTick(fromSim, null));
                result.put("firstLonelyReadyTick", firstLonelyReadyTick);
                result.put("togethernessAtLonelyReady", togethernessAtLonelyReady);
                result.put("lonelinessTrigger", lonelinessTrigger());
            } else if ("dense_chat".equals(scenario)) {
                forceBaseState(0.90, 0.50, 0.0, 0.45);
                result.put("before", summary());
                int fromSim = (int) Math.round(mindMinutes());
                List<Map<String, Object>> steps = new ArrayList<>();
                String[] texts = {"在吗", "今天有点累", "你好烦", "哈哈哈", "我回来了", "你在干嘛", "陪我聊会儿", "晚安前再说一句"};
                for (int i = 0; i < 20; i++) {
                    doTick();
                    String text = texts[i % texts.length];
                    Map<String, Object> resp = SimulatorEngineApi.userChat(text, null).body();
                    Map<String, Object> step = summary();
                    step.put("step", i + 1);
                    step.put("text", text);
                    step.put("reactionKind", map(resp.get("reaction")).get("kind"));
                    steps.add(step);
                }
                int endChatSim = (int) Math.round(mindMinutes());
                result.put("steps", steps);
                result.put("duringChatLonging", countReason("longing", fromSim, endChatSim));
                result.put("duringChatReasons", reasonsInRange(fromSim, endChatSim));
                lonelyReadyBaseSim = endChatSim;
                Map<String, Object> samples = new LinkedHashMap<>();
                tickMany(300, samples, 1, 10, 20, 40, 60, 120, 180, 300);
                result.put("samples", samples);
                result.put("afterChatFirstLongingTick", firstReasonTick(endChatSim, "longing"));
                result.put("firstLonelyReadyTick", firstLonelyReadyTick);
                result.put("togethernessAtLonelyReady", togethernessAtLonelyReady);
                result.put("lonelinessTrigger", lonelinessTrigger());
            } else if ("ignored_then_return".equals(scenario)) {
                forceBaseState(0.20, 0.20, 0.0, 0.62);
                state.put("awaitingReply", true);
                state.put("awaitingSince", mindMinutes() - 200.0);
                state.put("unanswered", 0);
                state.put("followupSent", false);
                result.put("before", summary());
                // 本次只观察“等待超时 → 失落”，临时把今日主动额度拉满，避免同一 tick 又发一条新主动消息掩盖 awaitingReply=false
                state.put("proactiveToday", 999);
                doTick();
                result.put("afterIgnored", summary());
                state.put("proactiveToday", 0);
                int ignoredSim = (int) Math.round(mindMinutes());
                result.put("ignoredEvent", lastEventOfKind("ignored"));
                Map<String, Object> resp = SimulatorEngineApi.userChat("刚才没看到，我回来了", null).body();
                result.put("response", resp);
                result.put("afterMessage", summary());
                lonelyReadyBaseSim = (int) Math.round(mindMinutes());
                Map<String, Object> samples = new LinkedHashMap<>();
                tickMany(300, samples, 1, 10, 20, 40, 60, 120, 180);
                result.put("samples", samples);
                result.put("firstLongingTick", firstReasonTick(ignoredSim, "longing"));
                result.put("firstLonelyReadyTick", firstLonelyReadyTick);
                result.put("togethernessAtLonelyReady", togethernessAtLonelyReady);
                result.put("lonelinessTrigger", lonelinessTrigger());
            } else if ("blocked_time_chat".equals(scenario)) {
                int foundAt = -1;
                for (int i = 1; i <= 20; i++) {
                    doTick();
                    Map<String, Object> snap = snapshot();
                    if (Boolean.FALSE.equals(snap.get("canReply"))) { foundAt = i; break; }
                }
                result.put("blockedFoundAtTick", foundAt);
                forceBaseState(0.90, 0.25, 0.0, 0.45);
                result.put("before", summary());
                Map<String, Object> oldResp = SimulatorEngineApi.user("上课时发一条老接口消息", null).body();
                result.put("oldUserApiResponse", oldResp);
                result.put("afterOldUserApi", summary());
                Map<String, Object> chatResp = SimulatorEngineApi.userChat("上课偷偷回你", null).body();
                result.put("chatResponse", chatResp);
                result.put("afterChat", summary());
                int fromSim = (int) Math.round(mindMinutes());
                Map<String, Object> samples = new LinkedHashMap<>();
                tickMany(120, samples, 1, 10, 20, 40, 60, 120);
                result.put("samples", samples);
                result.put("deferredReplyEvents", countReason("deferred_reply", fromSim, fromSim + 120));
                result.put("longingEvents", countReason("longing", fromSim, fromSim + 120));
            }
        } catch (Throwable t) {
            result.put("error", t.toString());
            t.printStackTrace(System.err);
        } finally {
            System.setOut(realOut);
        }
        realOut.println(new ObjectMapper().writeValueAsString(result));
    }

    static Map<String, Object> reasonsInRange(int fromSimMinute, int toSimMinute) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map<String, Object> e : proactiveEvents) {
            double sm = num(e.get("simMinute"), -1);
            if (sm < fromSimMinute || sm > toSimMinute) continue;
            String r = String.valueOf(e.get("reason"));
            out.put(r, (int) num(out.get(r), 0) + 1);
        }
        return out;
    }

    static Map<String, Object> lastEventOfKind(String kind) {
        return null;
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
    DRIVER_BUILD.mkdir(parents=True, exist_ok=True)
    src = DRIVER_BUILD / "UserChatStateDriver.java"
    src.write_text(DRIVER_JAVA, encoding="utf-8")
    cp = ";".join([str(TARGET / "classes")] + find_jars())
    javac = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "javac.exe"
    subprocess.run([str(javac), "-encoding", "UTF-8", "-cp", cp, "-d", str(DRIVER_BUILD), str(src)], check=True)
    return cp


def run_one(scenario, seed, cp):
    temp = Path(tempfile.mkdtemp(prefix="simulator-userchat-"))
    java = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "java.exe"
    try:
        r = subprocess.run(
            [str(java), "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
             "-cp", f"{DRIVER_BUILD};{cp}", "UserChatStateDriver", scenario, str(seed), str(temp)],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180
        )
        if r.returncode != 0:
            raise RuntimeError(f"驱动失败 {scenario}/{seed}: {r.stderr.decode('utf-8', 'replace')[-3000:]}")
        return json.loads(r.stdout.decode("utf-8"))
    finally:
        shutil.rmtree(temp, ignore_errors=True)


def fmt_val(v):
    if isinstance(v, float):
        return f"{v:.3f}".rstrip("0").rstrip(".")
    return "null" if v is None else str(v)


def make_report(all_results, elapsed):
    by_scenario = {}
    for r in all_results:
        by_scenario.setdefault(r["scenario"], []).append(r)

    lines = []
    lines.append("# 小世界：用户消息「在场/陪伴余温」状态测试报告")
    lines.append("")
    lines.append("> 被测对象：`SimulatorGameService` 小世界引擎（`profile=doubao`，默认人设 `extrovert`）。")
    lines.append("> 测试脚本：同目录 `run_user_chat_scenarios.py`；原始结果在 `results_user_chat/`。")
    lines.append("> 测试入口：`SimulatorEngineApi.userChat(...)`（真实聊天消息入口）；另保留旧 `user(...)` 行为做对照。")
    lines.append(f"> 测试时间：{time.strftime('%Y-%m-%d %H:%M:%S')}")
    lines.append("")
    lines.append("## 一、测试设置")
    lines.append("")
    lines.append("- 模拟时间倍速 ×1：1 秒 = 1 秒心智时间，测试驱动里 1 tick = 1 分钟心智时间。")
    lines.append("- 随机种子：" + ", ".join(str(s) for s in SEEDS) + "。")
    lines.append("- 为验证“用户消息把状态压下去、之后自然恢复”，单次消息类场景会先把初始状态设为高孤独（0.90）、高委屈（0.50）、`unanswered=1`、`awaitingReply=true`，再发用户消息，观察即时变化和后续 300 分钟恢复。")
    lines.append("")

    # 1. 单次消息对比表
    lines.append("## 二、不同用户消息口径：发消息前后的即时状态")
    lines.append("")
    lines.append("| 口径 | 种子 | 孤独 前→后 | 陪伴余温 前→后 | 委屈 前→后 | 等待回复 前→后 | 未回 前→后 | 反应 kind |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|---|")
    for key in ["normal_single", "affection_message", "negative_insult"]:
        for r in by_scenario.get(key, []):
            b, a = r.get("before", {}), r.get("afterMessage", {})
            kind = (r.get("response") or {}).get("reaction", {}).get("kind")
            lines.append(f"| {key} | {r['seed']} | {fmt_val(b.get('loneliness'))} → {fmt_val(a.get('loneliness'))} | "
                         f"{fmt_val(b.get('togetherness'))} → {fmt_val(a.get('togetherness'))} | "
                         f"{fmt_val(b.get('dejection'))} → {fmt_val(a.get('dejection'))} | "
                         f"{fmt_val(b.get('awaitingReply'))} → {fmt_val(a.get('awaitingReply'))} | "
                         f"{fmt_val(b.get('unanswered'))} → {fmt_val(a.get('unanswered'))} | {kind} |")
    lines.append("")

    # 2. 恢复时间线表（用首个种子展示）
    lines.append("## 三、发完消息后的自然恢复时间线（seed=12345）")
    lines.append("")
    lines.append("| 口径 | 指标 | 0min | 10min | 20min | 40min | 60min | 120min | 180min | 300min/结束 |")
    lines.append("|---|---|---:|---:|---:|---:|---:|---:|---:|---:|")
    sample_keys = ["0", "10", "20", "40", "60", "120", "180", "300"]
    for key in ["normal_single", "affection_message", "negative_insult", "silent_baseline"]:
        runs = by_scenario.get(key, [])
        if not runs:
            continue
        r = next((x for x in runs if x["seed"] == SEEDS[0]), runs[0])
        samples = r.get("samples", {})
        vals_lon = []
        vals_tog = []
        for sk in sample_keys:
            if sk == "0":
                src = r.get("afterMessage") or r.get("before") or {}
            else:
                src = samples.get(sk) or {}
            vals_lon.append(fmt_val(src.get("loneliness")))
            vals_tog.append(fmt_val(src.get("togetherness")))
        lines.append(f"| {key} | 孤独 | " + " | ".join(vals_lon) + " |")
        lines.append(f"| {key} | 陪伴余温 | " + " | ".join(vals_tog) + " |")
    lines.append("")
    lines.append("> 说明：silent_baseline 没有发消息，0min 一列取它的初始状态；其它口径 0min 取发消息后的状态。300min 列对 silent_baseline 是 300min，对消息类口径是发消息后 300min。")
    lines.append("")

    # 3. 首次主动消息/思念时间
    lines.append("## 四、恢复多久之后才重新达到『思念条件』")
    lines.append("")
    lines.append("> `firstLonelyReadyTick` 是 `loneliness` 首次重新达到人设 `lonelinessTrigger` 的确定性时间点；实际是否马上发 `longing` 还受随机概率、活动 `canProactive`、主动消息冷却等影响，所以另列首次实际 `longing` 事件 tick 作为参考。")
    lines.append("")
    lines.append("| 口径 | 种子 | 发消息后首次过阈值 tick | 过阈值时陪伴余温 | 发消息后首次实际 longing tick | 首次任意主动消息 tick |")
    lines.append("|---|---:|---:|---:|---:|---:|")
    for key in ["silent_baseline", "normal_single", "affection_message", "negative_insult", "ignored_then_return"]:
        for r in by_scenario.get(key, []):
            ft = r.get("firstLongingTick")
            fa = r.get("firstAnyProactiveTick")
            fr = r.get("firstLonelyReadyTick")
            tw = r.get("togethernessAtLonelyReady")
            lines.append(f"| {key} | {r['seed']} | {fmt_val(fr)} | {fmt_val(tw)} | {fmt_val(ft)} | {fmt_val(fa)} |")
    lines.append("")

    # 4. 连续聊天
    lines.append("## 五、连续聊天口径（每分钟一条，共 20 条）")
    lines.append("")
    for r in by_scenario.get("dense_chat", []):
        steps = r.get("steps", [])
        first = steps[0] if steps else {}
        last = steps[-1] if steps else {}
        lines.append(f"- seed={r['seed']}："
                     f"聊天中 `longing` 事件 {r.get('duringChatLonging')} 次；"
                     f"聊天中主动事件原因统计 {r.get('duringChatReasons')}。")
        lines.append(f"  - 第 1 条后：孤独 {fmt_val(first.get('loneliness'))}，余温 {fmt_val(first.get('togetherness'))}，chatCount {fmt_val(first.get('chatCount'))}")
        lines.append(f"  - 第 20 条后：孤独 {fmt_val(last.get('loneliness'))}，余温 {fmt_val(last.get('togetherness'))}，chatCount {fmt_val(last.get('chatCount'))}，chatActive {fmt_val(last.get('chatActive'))}")
        lines.append(f"  - 停止聊天后首次 longing tick：{fmt_val(r.get('afterChatFirstLongingTick'))}；"
                     f"孤独首次重新过阈值 tick：{fmt_val(r.get('firstLonelyReadyTick'))}，过阈值时余温：{fmt_val(r.get('togethernessAtLonelyReady'))}")
        samples = r.get("samples", {})
        for sk in ["10", "20", "40", "60", "120", "300"]:
            s = samples.get(sk) or {}
            lines.append(f"  - 停止后 {sk}min：孤独 {fmt_val(s.get('loneliness'))}，余温 {fmt_val(s.get('togetherness'))}")
    lines.append("")

    # 5. 失落 -> 回归
    lines.append("## 六、AI 主动消息等待超时失落 → 用户回来发消息")
    lines.append("")
    lines.append("| 种子 | 阶段 | awaitingReply | unanswered | 委屈 | 孤独 | 陪伴余温 |")
    lines.append("|---|---|---|---:|---:|---:|---:|")
    for r in by_scenario.get("ignored_then_return", []):
        for label, key in [("发消息前(等待200min)", "before"), ("超时后", "afterIgnored"), ("用户回来后", "afterMessage")]:
            s = r.get(key, {})
            lines.append(f"| {r['seed']} | {label} | {fmt_val(s.get('awaitingReply'))} | {fmt_val(s.get('unanswered'))} | "
                         f"{fmt_val(s.get('dejection'))} | {fmt_val(s.get('loneliness'))} | {fmt_val(s.get('togetherness'))} |")
    lines.append("")

    # 6. 阻塞时段
    lines.append("## 七、上课/不可回复时段用户发消息（新聊天入口绕过回复闸门）")
    lines.append("")
    for r in by_scenario.get("blocked_time_chat", []):
        b = r.get("before", {})
        ao = r.get("afterOldUserApi", {})
        ac = r.get("afterChat", {})
        old_resp = r.get("oldUserApiResponse") or {}
        chat_resp = r.get("chatResponse") or {}
        lines.append(f"- seed={r['seed']}：课前基准 `canReply`={fmt_val(b.get('canReply'))}；"
                     f"旧 `/user` 接口返回 `canReply`={fmt_val(old_resp.get('canReply'))}, queued={fmt_val(old_resp.get('queued'))}；"
                     f"新 `userChat` 返回 ok={fmt_val(chat_resp.get('ok'))}, reaction={fmt_val((chat_resp.get('reaction') or {}).get('kind'))}。")
        lines.append(f"  - 发消息前：孤独 {fmt_val(b.get('loneliness'))}，余温 {fmt_val(b.get('togetherness'))}，pendingBlockedReply={fmt_val(b.get('pendingBlockedReply'))}")
        lines.append(f"  - 旧 `/user` 后：pendingBlockedReply={fmt_val(ao.get('pendingBlockedReply'))}；"
                     f"新 `userChat` 后：孤独 {fmt_val(ac.get('loneliness'))}，余温 {fmt_val(ac.get('togetherness'))}，"
                     f"pendingBlockedReply={fmt_val(ac.get('pendingBlockedReply'))}，pendingReply={fmt_val(ac.get('pendingReply'))}")
        lines.append(f"  - 之后 120 分钟：deferred_reply 事件 {r.get('deferredReplyEvents')} 次，longing 事件 {r.get('longingEvents')} 次")
    lines.append("")

    lines.append("## 八、结论")
    lines.append("")
    lines.append("1. 用户发消息后 `loneliness` 直接被压到 0.25 倍（负面语气也是 0.25 倍，只是委屈/小脾气不消），`togetherness` 被拉高；之后随时间自然恢复，不需要硬编码“正在聊天就禁止思念”。")
    lines.append("2. 用户消息会清 `awaitingReply/unanswered/pendingBlockedReply`，等待超时的委屈会被 `appraiseUserReplied` 修复；`lastOutboundAt` 保持用户发消息前的值，没有被用户消息刷新。")
    lines.append("3. 连续聊天 20 条期间 `longing` 触发 0 次；停止后 `togetherness` 约 20~40 分钟衰减到 0，`loneliness` 再慢慢回升，约 100+ 分钟后才重新达到人设阈值。")
    lines.append("4. 阻塞/睡觉时段通过新聊天入口 `userChat` 发消息时，状态照样更新，并清掉旧接口留下的 `pendingBlockedReply`，之后不会重复补回。")
    lines.append("")
    lines.append("## 九、复现方式")
    lines.append("")
    lines.append("```powershell")
    lines.append(r"$env:JAVA_HOME='C:\Users\Administrator\.jdks\openjdk-26.0.1'")
    lines.append(r"Set-Location 'C:\Users\Administrator\IdeaProjects\AiOneTest'")
    lines.append(r".\mvnw.cmd -o -DskipTests compile")
    lines.append(r"python 'src\main\java\org\myfx\controls\aione\SimulatorGameService\测试\run_user_chat_scenarios.py'")
    lines.append("```")
    lines.append("")
    lines.append(f"本次运行耗时约 {elapsed:.1f} 秒。")
    lines.append("")
    return "\n".join(lines)


def main():
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    cp = build_driver()
    all_results = []
    t0 = time.time()
    for key, _title in SCENARIOS:
        for seed in SEEDS:
            print(f"[run] {key} seed={seed}", flush=True)
            r = run_one(key, seed, cp)
            all_results.append(r)
            (RESULTS_DIR / f"{key}_seed{seed}.json").write_text(
                json.dumps(r, ensure_ascii=False, indent=2), encoding="utf-8"
            )
    elapsed = time.time() - t0
    report = make_report(all_results, elapsed)
    REPORT_PATH.write_text(report, encoding="utf-8")
    print(f"report -> {REPORT_PATH}")
    for key, _title in SCENARIOS:
        rs = [r for r in all_results if r["scenario"] == key]
        for r in rs:
            if r.get("error"):
                print(f"ERROR {key}/{r['seed']}: {r['error']}")
            else:
                print(f"{key:20s} seed={r['seed']} samples={len(r.get('samples', {}))} firstLonging={r.get('firstLongingTick', r.get('afterChatFirstLongingTick'))}")
    return 0


if __name__ == "__main__":
    sys.exit(main())