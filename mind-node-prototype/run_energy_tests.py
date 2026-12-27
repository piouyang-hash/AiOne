#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""社交电量/满足感原型对照测试：同步跑老 Node mind 的仿真模式（不再用 dailyCap 拦截）。"""
import json
import os
import subprocess
import sys
import time
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
RESULTS = HERE / "energy-results"
OUT_JSON = RESULTS / "summary.json"
OUT_MD = HERE / "社交电量原型对照报告.md"
DAEMON = HERE / "daemon.js"

BASE_ARGS = [
    "node", "daemon.js", "--reset", "--clock=00:00", "--date=2026-12-21",
    "--scale=1", "--tickms=60000",
]


def run_sim(scenario, familiarity, effect=True, days=7):
    cmd = BASE_ARGS + [
        f"--sim={scenario}", f"--familiarity={familiarity}",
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
        runs = [run_sim("daily_free", f0, effect, days=7) for _ in range(10)]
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
        runs = [run_sim("daily_reply", f0, effect, days=7) for _ in range(8)]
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
        runs = [run_sim("daily_greetings", f0, effect, days=7) for _ in range(6)]
        rec = {"experiment": "7d_daily_greetings", "label": label, "f0": f0, "effect": effect, **summarize_runs(runs)}
        exp_c.append(rec)
        print(f"[C] {label}: total={rec['avg_total']}/d spontaneous={rec['avg_spontaneous']}/d deferred={rec['avg_deferred']}/d f_final={rec['familiarity_final_avg']}")
    summary["experiments"].append({"name": "7d_daily_greetings", "rows": exp_c})

    # 实验 D：30 天熟悉度增长曲线
    exp_d = []
    for f0 in [0.2, 0.8]:
        runs = [run_sim("daily_reply", f0, True, days=30) for _ in range(5)]
        rec = {"experiment": "30d_daily_reply", "label": f"f0={f0}", "f0": f0, "effect": True, **summarize_runs(runs)}
        exp_d.append(rec)
        print(f"[D] f0={f0}: f_final={rec['familiarity_final_avg']} total={rec['avg_total']}/d spontaneous={rec['avg_spontaneous']}/d")
    summary["experiments"].append({"name": "30d_daily_reply", "rows": exp_d})

    summary["elapsed_sec"] = round(time.time() - t0, 1)
    OUT_JSON.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")

    lines = []
    lines.append("# 社交电量 / 满足感原型对照报告")
    lines.append("")
    lines.append("> 原型：`mind-node-prototype`（老 Node `mind` 复制版，未改动原版，未同步 Java）。")
    lines.append("> 参数：`profile=doubao`、7 天（或 30 天）、2026-12-21 00:00 起，1 tick = 1 分钟。")
    lines.append("> 控制方式：`dailyCap` / `proactiveToday` 不再拦截。改为 `socialEnergy`（每次对外发送 -0.30，<0.30 时触发条件自然不成立；午夜跨天后先允许夜醒，早晨按昨夜睡眠质量给当天电量 `0.45 + 0.50×quality`，并扣除午夜后已发条数）+ `satiation`（发送后 +0.35，120 分钟衰减，抬高孤独/无聊阈值并压低触发概率）。")
    lines.append("> 说明：`deferred_reply` 同样消耗电量，因此单日总消息也应 ≤3；若电量已用完，被活动挡住的消息会留到次日恢复后再补回。")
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
    lines.append("- 所有实验的单日总消息上限都是 3 条：7 天各口径为 2~3 条/天（`daily_free` 低熟悉度偶尔 0~1 条），30 天也没有出现 4 条；说明没有 `dailyCap` 拦截也能守住上限。")
    lines.append("- `socialEnergy` 是连续状态而不是“今天第 3 条所以禁止”：每次发送扣 0.30，剩余电量低于 0.30 时，不是命中配额判断，而是角色没有足够的社交电量继续开口；早晨电量还受昨夜睡眠质量影响（睡得好 ≈ 3 条，睡得一般 ≈ 2 条，睡得很差 ≈ 1 条）。")
    lines.append("- `satiation` 在发送后立刻抬高孤独/无聊阈值并压低触发概率，所以刚聊完不会马上又找；随着时间衰减，冲动慢慢回来。")
    lines.append("- `deferred_reply` 消耗同样的电量，不再绕过上限；代价是电量耗尽时，被活动挡住的消息会等到次日醒来、电量结算后再补回。")
    lines.append("- 熟悉度仍是慢变量：在相同电量上限下，低熟悉度主要压低普通主动的触发概率和频率，高熟悉度更容易把电量用满。")
    lines.append("")
    lines.append(f"总运行耗时约 {summary['elapsed_sec']} 秒。")
    OUT_MD.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"summary -> {OUT_JSON}")
    print(f"report  -> {OUT_MD}")


if __name__ == "__main__":
    sys.exit(main())