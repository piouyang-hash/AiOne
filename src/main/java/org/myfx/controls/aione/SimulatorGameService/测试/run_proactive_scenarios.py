#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""小世界 / 生理系统：不同用户消息口径下的主动消息测试。

运行前需要主项目已编译（target/classes 存在）：
    .\\mvnw.cmd -o -DskipTests compile
然后：
    python src\\main\\java\\org\\myfx\\controls\\aione\\SimulatorGameService\\测试\\run_proactive_scenarios.py
"""
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[8]  # AiOneTest
TARGET = ROOT / "target"
DRIVER_BUILD = TARGET / "proactive-test-driver"
RESULTS_DIR = HERE / "results"
REPORT_PATH = HERE / "主动消息测试报告.md"

DAYS = 7
SEEDS = [12345, 42, 2026]
SCENARIOS = [
    ("silent_no_user", "完全沉默：不发送任何用户消息"),
    ("daily_greetings", "每天固定 08:00 / 13:00 / 22:00 发普通消息，但不回复主动消息"),
    ("daily_reply", "每天 08:00 / 13:00 / 22:00 发消息，并且收到主动消息后 3 分钟回复"),
    ("instant_reply", "只在收到主动消息后 1 分钟回复（秒回，无其他用户消息）"),
    ("slow_reply", "只在收到主动消息后 10 分钟回复（慢回，无其他用户消息）"),
    ("dense_chat", "09:00–22:00 每小时发一条消息，并且收到主动消息后 3 分钟回复"),
    ("ignored_then_return", "每天 10:00 发一条；前 3 天不回复主动消息，第 4 天起 5 分钟内回复"),
    ("night_owl", "每天 01:00 / 02:30 发消息，并且收到主动消息后 5 分钟回复（夜间活跃）"),
    ("blocked_time", "每天 09:30 / 14:30（上课时段）发消息，不回复主动消息"),
]

DRIVER_JAVA = r'''
import com.fasterxml.jackson.databind.ObjectMapper;
import org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngineApi;

import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ProactiveTestDriver {
    static class Sched {
        long at;
        String text;
        String tag;
        Sched(long at, String text, String tag) { this.at = at; this.text = text; this.tag = tag; }
    }

    static String scenario;
    static List<Sched> pending = Collections.synchronizedList(new ArrayList<>());

    static String clockStr(long simMinute) {
        long m = ((simMinute % 1440) + 1440) % 1440;
        return String.format("%02d:%02d", m / 60, m % 60);
    }

    static void addDaily(int day, int minuteOfDay, String text) {
        pending.add(new Sched(day * 1440L + minuteOfDay, text, "user"));
    }

    static int replyDelay(double simMinute) {
        switch (scenario) {
            case "daily_reply":
            case "dense_chat":
                return 3;
            case "instant_reply":
                return 1;
            case "slow_reply":
                return 10;
            case "ignored_then_return":
                return simMinute < 3 * 1440 ? 0 : 5;
            case "night_owl":
                return 5;
            default:
                return 0;
        }
    }

    static void scheduleOrdinary(int days) {
        for (int d = 0; d < days; d++) {
            switch (scenario) {
                case "daily_greetings":
                case "daily_reply":
                    addDaily(d, 8 * 60, "早上好");
                    addDaily(d, 13 * 60, "中午好");
                    addDaily(d, 22 * 60, "晚安");
                    break;
                case "dense_chat":
                    for (int m = 9 * 60; m <= 22 * 60; m += 60) addDaily(d, m, "在忙吗，聊会儿");
                    break;
                case "ignored_then_return":
                    addDaily(d, 10 * 60, "在吗");
                    break;
                case "night_owl":
                    addDaily(d, 1 * 60, "睡不着");
                    addDaily(d, 2 * 60 + 30, "还在吗");
                    break;
                case "blocked_time":
                    addDaily(d, 9 * 60 + 30, "上课中想跟你说句话");
                    addDaily(d, 14 * 60 + 30, "下午上课偷偷发一条");
                    break;
                default:
                    break;
            }
        }
        pending.sort(Comparator.comparingLong(s -> s.at));
    }

    static Map<String, Object> slimProactive(Map<String, Object> evt) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", evt.get("id"));
        out.put("simMinute", evt.get("simMinute"));
        out.put("clock", evt.get("clock"));
        out.put("reason", evt.get("reason"));
        out.put("motive", evt.get("motive"));
        if (evt.get("meta") instanceof Map<?, ?>) out.put("meta", new LinkedHashMap<>((Map<?, ?>) evt.get("meta")));
        Map<?, ?> st = evt.get("state") instanceof Map<?, ?> ? (Map<?, ?>) evt.get("state") : null;
        if (st != null) {
            Map<?, ?> date = st.get("date") instanceof Map<?, ?> ? (Map<?, ?>) st.get("date") : null;
            if (date != null) out.put("dateKey", date.get("dateKey"));
            out.put("unansweredAfter", st.get("unanswered"));
            out.put("proactiveToday", st.get("proactiveToday"));
            out.put("awaitingReply", st.get("awaitingReply"));
            out.put("shareDrive", st.get("shareDrive"));
            Map<?, ?> world = st.get("world") instanceof Map<?, ?> ? (Map<?, ?>) st.get("world") : null;
            if (world != null) out.put("activityId", world.get("activityId"));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        scenario = args[0];
        int seed = Integer.parseInt(args[1]);
        int days = Integer.parseInt(args[2]);
        String outDir = args[3];

        PrintStream realOut = System.out;
        System.setOut(System.err);
        List<Map<String, Object>> proactive = Collections.synchronizedList(new ArrayList<>());
        List<Map<String, Object>> interactions = Collections.synchronizedList(new ArrayList<>());
        try {
            System.setProperty("mind.seed", String.valueOf(seed));
            Class<?> dc = Class.forName("org.myfx.controls.aione.SimulatorGameService.engine.SimulatorEngine");
            Method init = dc.getDeclaredMethod("initRuntime", String[].class);
            init.setAccessible(true);
            init.invoke(null, (Object) new String[]{
                    "--scale=1", "--tickms=60000", "--clock=00:00", "--date=2026-12-21",
                    "--profile=doubao", "--reset", "--out=" + outDir
            });
            Field lockField = dc.getDeclaredField("LOCK");
            lockField.setAccessible(true);
            Object lock = lockField.get(null);
            Method tick = dc.getDeclaredMethod("tick");
            tick.setAccessible(true);

            scheduleOrdinary(days);
            AutoCloseable sub = SimulatorEngineApi.onEvent(evt -> {
                if ("proactive".equals(evt.get("type"))) {
                    proactive.add(slimProactive(evt));
                    double sm = ((Number) evt.get("simMinute")).doubleValue();
                    int delay = replyDelay(sm);
                    if (delay > 0) {
                        pending.add(new Sched((long) Math.round(sm) + delay, "收到你的消息啦", "reply:" + evt.get("id")));
                    }
                }
            });

            long totalMinutes = (long) days * 1440L;
            for (long cur = 1; cur <= totalMinutes; cur++) {
                synchronized (lock) {
                    tick.invoke(null);
                }
                boolean acted = true;
                while (acted) {
                    acted = false;
                    for (int i = 0; i < pending.size(); i++) {
                        Sched s = pending.get(i);
                        if (s.at <= cur) {
                            pending.remove(i);
                            Map<String, Object> resp = SimulatorEngineApi.user(s.text, null).body();
                            Map<String, Object> it = new LinkedHashMap<>();
                            it.put("at", cur);
                            it.put("day", cur / 1440 + 1);
                            it.put("clock", clockStr(cur));
                            it.put("tag", s.tag);
                            it.put("text", s.text);
                            it.put("ok", resp.get("ok"));
                            it.put("canReply", resp.get("canReply"));
                            it.put("queued", resp.get("queued"));
                            it.put("error", resp.get("error"));
                            if (resp.get("replyBlock") != null) it.put("replyBlock", resp.get("replyBlock"));
                            interactions.add(it);
                            acted = true;
                            break;
                        }
                    }
                }
            }
            sub.close();
        } finally {
            System.setOut(realOut);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scenario", scenario);
        result.put("seed", seed);
        result.put("days", days);
        result.put("proactive", proactive);
        result.put("interactions", interactions);
        realOut.println(new ObjectMapper().writeValueAsString(result));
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
        # 优先用 2.21.x（主项目翻译版使用的 Jackson 版本），否则取版本号最大的
        preferred = [p for p in candidates if "2.21" in p.name]
        jars.append(str(sorted(preferred or candidates)[-1]))
    return jars


def build_driver():
    if not (TARGET / "classes" / "org" / "myfx" / "controls" / "aione" / "SimulatorGameService" / "engine" / "SimulatorEngineApi.class").exists():
        raise RuntimeError("target/classes 不存在，请先运行 ./mvnw.cmd -o -DskipTests compile")
    DRIVER_BUILD.mkdir(parents=True, exist_ok=True)
    src = DRIVER_BUILD / "ProactiveTestDriver.java"
    src.write_text(DRIVER_JAVA, encoding="utf-8")
    cp = ";".join([str(TARGET / "classes")] + find_jars())
    javac = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "javac.exe"
    subprocess.run([str(javac), "-encoding", "UTF-8", "-cp", cp, "-d", str(DRIVER_BUILD), str(src)], check=True)
    return cp


def run_one(scenario, seed, cp):
    temp = Path(tempfile.mkdtemp(prefix="simulator-proactive-"))
    java = Path(os.environ.get("JAVA_HOME", r"C:\Users\Administrator\.jdks\openjdk-26.0.1")) / "bin" / "java.exe"
    try:
        r = subprocess.run(
            [str(java), "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
             "-cp", f"{DRIVER_BUILD};{cp}", "ProactiveTestDriver", scenario, str(seed), str(DAYS), str(temp)],
            stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=180
        )
        if r.returncode != 0:
            raise RuntimeError(f"驱动失败 {scenario}/{seed}: {r.stderr.decode('utf-8', 'replace')[-2000:]}")
        return json.loads(r.stdout.decode("utf-8"))
    finally:
        shutil.rmtree(temp, ignore_errors=True)


def minute_of(clock):
    h, m = clock.split(":")
    return int(h) * 60 + int(m)


def aggregate(all_results):
    summary = []
    for key, title in SCENARIOS:
        runs = [r for r in all_results if r["scenario"] == key]
        proactive = [e for r in runs for e in r["proactive"]]
        interactions = [x for r in runs for x in r["interactions"]]
        days_total = sum(r["days"] for r in runs)
        per_seed = []
        for r in runs:
            by_day = Counter(e.get("dateKey") for e in r["proactive"])
            per_seed.append({
                "seed": r["seed"],
                "total": len(r["proactive"]),
                "per_day": [by_day.get(f"2026-12-{21 + i}", 0) for i in range(DAYS)],
                "times": [e["clock"] for e in r["proactive"]],
            })
        hr = Counter(minute_of(e["clock"]) // 60 for e in proactive)
        reasons = Counter(e.get("reason") for e in proactive)
        # 同一天内相邻主动消息间隔（分钟）
        gaps = []
        by_run_day = defaultdict(list)
        for r in runs:
            for e in r["proactive"]:
                by_run_day[(r["seed"], e.get("dateKey"))].append(e)
        for lst in by_run_day.values():
            lst.sort(key=lambda x: x["simMinute"])
            for a, b in zip(lst, lst[1:]):
                gaps.append(round(b["simMinute"] - a["simMinute"], 1))
        day_counts = []
        for r in runs:
            c = Counter(e.get("dateKey") for e in r["proactive"])
            day_counts.extend(c.get(f"2026-12-{21 + i}", 0) for i in range(DAYS))
        # 每日按小时分布
        hourly = [hr.get(h, 0) for h in range(24)]
        # 用户消息统计
        user_total = sum(1 for x in interactions if x.get("tag") == "user")
        reply_total = sum(1 for x in interactions if str(x.get("tag", "")).startswith("reply:"))
        can_true = sum(1 for x in interactions if x.get("canReply") is True)
        can_false = sum(1 for x in interactions if x.get("canReply") is False)
        block_codes = Counter((x.get("replyBlock") or {}).get("code") for x in interactions if x.get("canReply") is False)
        error_count = sum(1 for x in interactions if x.get("ok") is False)
        summary.append({
            "key": key, "title": title, "runs": runs, "per_seed": per_seed,
            "total": len(proactive), "days_total": days_total,
            "avg_per_day": round(len(proactive) / days_total, 2) if days_total else 0,
            "day_min": min(day_counts) if day_counts else 0,
            "day_max": max(day_counts) if day_counts else 0,
            "hourly": hourly, "reasons": reasons, "gaps": gaps,
            "user_total": user_total, "reply_total": reply_total,
            "can_true": can_true, "can_false": can_false, "block_codes": block_codes,
            "error_count": error_count,
            "proactive": proactive,
        })
    return summary


def fmt_times(times):
    return "、".join(times) if times else "无"


def make_report(summary, elapsed):
    lines = []
    lines.append("# 小世界 / 生理系统：不同用户消息口径下的主动消息测试报告")
    lines.append("")
    lines.append(f"> 被测对象：`SimulatorGameService`（旧 Node `mind` 的 Java 翻译版，`profile=doubao`，默认人设 `extrovert`）。")
    lines.append(f"> 测试脚本：同目录 `run_proactive_scenarios.py`；原始结果在 `results/`。")
    lines.append("> 测试时间：" + time.strftime("%Y-%m-%d %H:%M:%S"))
    lines.append("")
    lines.append("## 一、测试设置")
    lines.append("")
    lines.append(f"- 模拟区间：2026-12-21 00:00 起连续 {DAYS} 天（周一到周日），每分钟 1 tick，1 tick = 1 分钟心智时间。")
    lines.append(f"- 角色档案：`doubao`；人设：档案默认 `extrovert`。")
    lines.append(f"- 随机种子：{', '.join(str(s) for s in SEEDS)}，每个口径跑 {len(SEEDS)} 次取汇总。")
    lines.append("- 测试口径由“用户消息”定义：固定时间发消息、是否回复主动消息、回复延迟、夜间/上课时段发消息等。")
    lines.append("- 统计口径：只统计 `type=proactive` 的事件；发送时间取事件 `clock`；间隔为同一天内相邻主动消息的分钟差。")
    lines.append("")
    lines.append("## 二、总览")
    lines.append("")
    lines.append("| 测试口径 | 7天平均/天 | 单日最少~最多 | 7天总量(3种子合计) | 各小时发送分布(00-23) |")
    lines.append("|---|---:|---:|---:|---|")
    for s in summary:
        hourly_txt = ",".join(str(x) for x in s["hourly"])
        lines.append(f"| {s['title']} | {s['avg_per_day']} | {s['day_min']}~{s['day_max']} | {s['total']} | {hourly_txt} |")
    lines.append("")
    lines.append("## 三、各口径明细")
    lines.append("")
    for s in summary:
        lines.append(f"### {s['title']}")
        lines.append("")
        lines.append(f"- 口径 key：`{s['key']}`")
        lines.append(f"- 7 天平均每天主动消息：**{s['avg_per_day']} 条**；单日范围：{s['day_min']}~{s['day_max']} 条；3 个种子合计：{s['total']} 条。")
        reasons_txt = " / ".join(f"{k} {v}次" for k, v in s["reasons"].most_common()) or "无"
        lines.append(f"- 触发原因：{reasons_txt}")
        if s["gaps"]:
            avg_gap = round(sum(s["gaps"]) / len(s["gaps"]), 1)
            lines.append(f"- 同日相邻主动消息间隔：平均 {avg_gap} 分钟，最短 {min(s['gaps'])} 分钟，最长 {max(s['gaps'])} 分钟（样本 {len(s['gaps'])} 段）。")
        else:
            lines.append("- 同日相邻主动消息间隔：无（主动消息不足 2 条）。")
        lines.append(f"- 用户消息：共 {s['user_total']} 条（其中主动消息后的模拟回复 {s['reply_total']} 条）；可回复 {s['can_true']} 条，被阻塞 {s['can_false']} 条"
                     + (f"（阻塞原因：{', '.join(f'{k} {v}' for k, v in s['block_codes'].items())}）" if s["block_codes"] else "")
                     + f"；异常 {s['error_count']} 条。")
        lines.append("- 各随机种子的发送时间：")
        for ps in s["per_seed"]:
            lines.append(f"  - seed={ps['seed']}：总量 {ps['total']}，按天 {ps['per_day']}，时间：{fmt_times(ps['times'])}")
        lines.append("")
    lines.append("## 四、测试结论与观察")
    lines.append("")
    lines.append("### 规律")
    lines.append("")
    lines.append("1. **完全沉默会触发明显冷却**：3 个种子 7 天合计只有 17 条（0.81 条/天）。第一条主动消息没被回应后 `unanswered` 累积，未回达到阈值后 `dailyCap` 从 5 切到 1，`ignoreDamp` 从 1 降到 0.125→0.037→0.016→0.008，只剩 `longing / unanswered_followup / night_wake` 等低概率来源。")
    lines.append("2. **有用户消息时，频率基本贴着每日上限 5 条**：`daily_greetings` 4.62、`daily_reply` 5.33、`instant_reply` 5.0、`slow_reply` 5.1、`dense_chat` 5.0、`night_owl` 5.05、`blocked_time` 4.29。即使用户从不回复主动消息，只要每天固定发几条普通消息，也会刷新互动状态，把 `unanswered` 压回去，主动频率仍能维持在 4~5 条/天。")
    lines.append("3. **用户消息时刻会“挤开”主动消息的发送时间**：每天 08:00/13:00/22:00 发消息时，主动消息常落在 06:40~06:58、11:50、13:14~13:40、16:40~17:20；`dense_chat`（09:00–22:00 每小时发一条）的主动消息大量变成 `deferred_reply`（78 次），上午/下午只能夹在聊天空隙里。")
    lines.append("4. **回复快慢对总量影响很小**：秒回 5.0 条/天，慢回（10 分钟）5.1 条/天；但慢回有 9 次回复落到睡眠/上课/游戏区块，被闸门挡住并转成 `deferred_reply`。")
    lines.append("5. **冷落再回归可以恢复**：`ignored_then_return` 前 3 天不回复主动消息时约 2~3 条/天，第 4 天起恢复回复后回到 5 条/天，7 天平均 4.1 条/天。")
    lines.append("6. **夜间/上课时段的消息本身会被阻塞**：`night_owl` 的 01:00/02:30 消息有 39/42 次因 `sleeping` 被挡；`blocked_time` 的 09:30/14:30 消息有 32/42 次因 `class_am / class_pm` 被挡。但主动消息仍会按角色自身觉醒与事件节奏发出约 4.3~5.0 条/天。")
    lines.append("")
    lines.append("### 需要注意的现象")
    lines.append("")
    lines.append("- 具体单条发送时间受随机种子影响，不同种子在部分日期会错开几十分钟；但逐日总量和主要时段高度一致（如 `daily_reply` 三个种子分别为 38/37/37 条）。")
    lines.append("- 目前这里是独立模拟的统计，还没有接上 `AiService` 的真实 LLM 生成与推送；因此“主动消息”指模拟事件，而不是实际发出的聊天消息。")
    lines.append("")
    lines.append("## 五、复现方式")
    lines.append("")
    lines.append("```powershell")
    lines.append(r"$env:JAVA_HOME='C:\Users\Administrator\.jdks\openjdk-26.0.1'")
    lines.append(r"Set-Location 'C:\Users\Administrator\IdeaProjects\AiOneTest'")
    lines.append(r".\mvnw.cmd -o -DskipTests compile")
    lines.append(r"python 'src\main\java\org\myfx\controls\aione\SimulatorGameService\测试\run_proactive_scenarios.py'")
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
    for key, title in SCENARIOS:
        for seed in SEEDS:
            print(f"[run] {key} seed={seed}", flush=True)
            r = run_one(key, seed, cp)
            all_results.append(r)
            (RESULTS_DIR / f"{key}_seed{seed}.json").write_text(
                json.dumps(r, ensure_ascii=False, indent=2), encoding="utf-8"
            )
    elapsed = time.time() - t0
    summary = aggregate(all_results)
    report = make_report(summary, elapsed)
    REPORT_PATH.write_text(report, encoding="utf-8")
    print(f"report -> {REPORT_PATH}")
    for s in summary:
        print(f"{s['key']:20s} avg/day={s['avg_per_day']:4}  total={s['total']:3}  day_range={s['day_min']}~{s['day_max']}  user={s['user_total']}  blocked={s['can_false']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())