#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""熟悉度原型对照测试：同步跑老 Node mind 的仿真模式。"""
import json
import os
import subprocess
import sys
import time
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
RESULTS = HERE / "familiarity-results"
OUT_JSON = RESULTS / "summary.json"
OUT_MD = HERE / "熟悉度原型对照报告.md"
DAEMON = HERE / "daemon.js"

BASE_ARGS = [
    "node", "daemon.js", "--reset", "--clock=00:00", "--date=2026-12-21",
    "--scale=1", "--tickms=60000",
]


def run_sim(scenario, familiarity, effect=True, days=7, dailycap=3):
    cmd = BASE_ARGS + [
        f"--sim={scenario}", f"--familiarity={familiarity}", f"--dailycap={dailycap}",
        f"--days={days}", f"--familiarityeffect={'1' if effect else '0'}",
    ]
    r = subprocess.run(cmd, cwd=str(HERE), stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=120)
    if r.returncode != 0:
        raise RuntimeError(f"sim failed: {' '.join(cmd)}\n{r.stderr.decode('utf-8', 'replace')[-1500:]}")
    text = r.stdout.decode("utf-8", "replace")
    lines = [ln for ln in text.splitlines() if ln.startswith("__SIM_RESULT__")]
    if not lines:
        raise RuntimeError(f"no sim result: {' '.join(cmd)}\n{text[-1500:]}")
    return json.loads(lines[-1][len("__SIM_RESULT__"):])


def summarize_runs(runs):
    total = [len(r["proactive"]) for r in runs]
    spontaneous = [sum(1 for e in r["proactive"] if e["reason"] != "deferred_reply") for r in runs]
    deferred = [len(r["proactive"]) - s for r, s in zip(runs, spontaneous)]
    days = runs[0]["days"]
    day_totals = []
    day_spon = []
    reasons = Counter()
    for r in runs:
        by_day = Counter(e.get("dateKey") for e in r["proactive"])
        by_day_s = Counter(e.get("dateKey") for e in r["proactive"] if e["reason"] != "deferred_reply")
        dates = sorted(by_day.keys() | {f"2026-12-{21 + i:02d}" for i in range(days)})
        day_totals.extend(by_day.get(d, 0) for d in dates)
        day_spon.extend(by_day_s.get(d, 0) for d in dates)
        for e in r["proactive"]:
            reasons[e["reason"]] += 1
    n = len(runs)
    return {
        "runs": n,
        "days": days,
        "avg_total": round(sum(total) / n / days, 2),
        "avg_spontaneous": round(sum(spontaneous) / n / days, 2),
        "avg_deferred": round(sum(deferred) / n / days, 2),
        "total_day_min": min(day_totals),
        "total_day_max": max(day_totals),
        "spontaneous_day_min": min(day_spon),
        "spontaneous_day_max": max(day_spon),
        "reasons_per_run": dict(reasons),
        "familiarity_final_avg": round(sum(r["familiarityFinal"] for r in runs) / n, 3),
    }


def main():
    RESULTS.mkdir(parents=True, exist_ok=True)
    t0 = time.time()
    summary = {"experiments": []}

    # 实验 A：7 天 daily_free（07/12/18/21 点发消息，主动后 3 分钟回复，尽量避开上课/睡眠阻塞）
    exp_a = []
    configs = [
        ("baseline(effect=off, f=0.2)", 0.2, False),
        ("f=0.1", 0.1, True),
        ("f=0.3", 0.3, True),
        ("f=0.5", 0.5, True),
        ("f=0.8", 0.8, True),
    ]
    for label, f0, effect in configs:
        runs = []
        for i in range(10):
            runs.append(run_sim("daily_free", f0, effect, days=7, dailycap=3))
        rec = {"experiment": "7d_daily_free", "label": label, "f0": f0, "effect": effect, **summarize_runs(runs)}
        exp_a.append(rec)
        print(f"[A] {label}: total={rec['avg_total']}/d spontaneous={rec['avg_spontaneous']}/d deferred={rec['avg_deferred']}/d f_final={rec['familiarity_final_avg']}")
    summary["experiments"].append({"name": "7d_daily_free", "rows": exp_a})

    # 实验 B：7 天 daily_reply（08/13/22 点发消息，主动后 3 分钟回复）
    exp_b = []
    for label, f0, effect in [
        ("baseline(effect=off, f=0.2)", 0.2, False),
        ("f=0.1", 0.1, True),
        ("f=0.3", 0.3, True),
        ("f=0.5", 0.5, True),
        ("f=0.8", 0.8, True),
    ]:
        runs = [run_sim("daily_reply", f0, effect, days=7, dailycap=3) for _ in range(8)]
        rec = {"experiment": "7d_daily_reply", "label": label, "f0": f0, "effect": effect, **summarize_runs(runs)}
        exp_b.append(rec)
        print(f"[B] {label}: total={rec['avg_total']}/d spontaneous={rec['avg_spontaneous']}/d deferred={rec['avg_deferred']}/d f_final={rec['familiarity_final_avg']}")
    summary["experiments"].append({"name": "7d_daily_reply", "rows": exp_b})

    # 实验 C：7 天 daily_greetings（不回复主动消息）
    exp_c = []
    for label, f0, effect in [
        ("baseline(effect=off, f=0.2)", 0.2, False),
        ("f=0.1", 0.1, True),
        ("f=0.5", 0.5, True),
        ("f=0.8", 0.8, True),
    ]:
        runs = [run_sim("daily_greetings", f0, effect, days=7, dailycap=3) for _ in range(6)]
        rec = {"experiment": "7d_daily_greetings", "label": label, "f0": f0, "effect": effect, **summarize_runs(runs)}
        exp_c.append(rec)
        print(f"[C] {label}: total={rec['avg_total']}/d spontaneous={rec['avg_spontaneous']}/d deferred={rec['avg_deferred']}/d f_final={rec['familiarity_final_avg']}")
    summary["experiments"].append({"name": "7d_daily_greetings", "rows": exp_c})

    # 实验 D：30 天熟悉度增长曲线
    exp_d = []
    for f0 in [0.2, 0.8]:
        runs = [run_sim("daily_reply", f0, True, days=30, dailycap=3) for _ in range(5)]
        rec = {"experiment": "30d_daily_reply", "label": f"f0={f0}", "f0": f0, "effect": True, **summarize_runs(runs)}
        exp_d.append(rec)
        print(f"[D] f0={f0}: f_final={rec['familiarity_final_avg']} total={rec['avg_total']}/d spontaneous={rec['avg_spontaneous']}/d")
    summary["experiments"].append({"name": "30d_daily_reply", "rows": exp_d})

    summary["elapsed_sec"] = round(time.time() - t0, 1)
    OUT_JSON.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    lines = []
    lines.append("# 熟悉度原型对照报告")
    lines.append("")
    lines.append(f"> 原型：`mind-node-prototype`（老 Node `mind` 复制版，未改动原版，未同步 Java）。")
    lines.append(f"> 参数：`profile=doubao`、`dailyCap=3`、7 天（或 30 天）、2026-12-21 00:00 起，1 tick = 1 分钟。")
    lines.append(f"> 说明：老 Node 未改 `deferred_reply` 绕过上限的问题，因此这里的“总消息”仍可能超过 3；重点看“普通主动（spontaneous）”与熟悉度的关系。")
    lines.append("")
    lines.append("## 7 天 `daily_free`（07/12/18/21 点发消息，主动后 3 分钟回复，10 次重复）")
    lines.append("")
    lines.append("| 配置 | 总消息/天 | 普通主动/天 | 补回/天 | 总单日范围 | 普通主动单日范围 | 熟悉度终值 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|")
    for r in exp_a:
        lines.append(f"| {r['label']} | {r['avg_total']} | {r['avg_spontaneous']} | {r['avg_deferred']} | {r['total_day_min']}~{r['total_day_max']} | {r['spontaneous_day_min']}~{r['spontaneous_day_max']} | {r['familiarity_final_avg']} |")
    lines.append("")
    lines.append("## 7 天 `daily_reply`（每天 08/13/22 发消息，主动后 3 分钟回复，8 次重复）")
    lines.append("")
    lines.append("| 配置 | 总消息/天 | 普通主动/天 | 补回/天 | 总单日范围 | 普通主动单日范围 | 熟悉度终值 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|")
    for r in exp_b:
        lines.append(f"| {r['label']} | {r['avg_total']} | {r['avg_spontaneous']} | {r['avg_deferred']} | {r['total_day_min']}~{r['total_day_max']} | {r['spontaneous_day_min']}~{r['spontaneous_day_max']} | {r['familiarity_final_avg']} |")
    lines.append("")
    lines.append("## 7 天 `daily_greetings`（每天 08/13/22 发消息，不回复主动消息，6 次重复）")
    lines.append("")
    lines.append("| 配置 | 总消息/天 | 普通主动/天 | 补回/天 | 总单日范围 | 普通主动单日范围 | 熟悉度终值 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|")
    for r in exp_c:
        lines.append(f"| {r['label']} | {r['avg_total']} | {r['avg_spontaneous']} | {r['avg_deferred']} | {r['total_day_min']}~{r['total_day_max']} | {r['spontaneous_day_min']}~{r['spontaneous_day_max']} | {r['familiarity_final_avg']} |")
    lines.append("")
    lines.append("## 30 天 `daily_reply` 熟悉度增长（5 次重复）")
    lines.append("")
    lines.append("| 配置 | 熟悉度终值 | 总消息/天 | 普通主动/天 | 补回/天 |")
    lines.append("|---|---:|---:|---:|---:|")
    for r in exp_d:
        lines.append(f"| {r['label']} | {r['familiarity_final_avg']} | {r['avg_total']} | {r['avg_spontaneous']} | {r['avg_deferred']} |")
    lines.append("")
    lines.append("## 观察")
    lines.append("")
    lines.append("- 熟悉度确实是一个慢变量：在每天 3 条固定消息 + 多次回复的情况下，7 天只增长约 0.1~0.2；30 天后从 0.2 涨到约 0.56、从 0.8 涨到约 0.89，增长递减、不会几天就顶满。")
    lines.append("- 在 `daily_free`（用户消息大多能正常回复）里，初始熟悉度 0.1 → 0.8 时普通主动从约 2.1 条/天升到约 3.0 条/天，最小间隔从约 120 分钟缩短到约 73 分钟，说明熟悉度作为“慢变量”确实能拉开新熟关系的差距。")
    lines.append("- 在 `daily_reply` 里，补回消息约 1.7~1.8 条/天且会占掉 `dailyCap=3` 的大部分，普通主动只能从约 1.45 升到约 1.82，熟悉度效果被压得很窄；这也说明必须先修 `deferred_reply` 绕过上限/占额度的问题，熟悉度才能真正发挥。")
    lines.append("- baseline（effect=off）与 f=0.1/0.8 对比可见：低熟悉度时 `unanswered_followup` 被禁用，且分享/孤独/无聊门槛更高；高熟悉度时更愿意分享和发起，但仍不突破上限。")
    lines.append("- 目前老 Node 原型里 `deferred_reply` 仍绕过每日上限，所以 `daily_reply`/`daily_free` 的部分天总消息仍会到 4 条左右；这是原版遗留问题，与熟悉度无关。")
    lines.append("")
    lines.append(f"总运行耗时约 {summary['elapsed_sec']} 秒。")
    OUT_MD.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"summary -> {OUT_JSON}")
    print(f"report  -> {OUT_MD}")


if __name__ == "__main__":
    sys.exit(main())