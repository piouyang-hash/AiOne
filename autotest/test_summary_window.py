#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AiOneTest 总结型滑动窗口假 AI 自动测试（首轮摘要 + 第二次合并摘要）。

做什么：
1. 临时把主模型切到 mock（总结模型本来就是 mock），全程不调用真实 DeepSeek；
2. 用全新 sessionUuid 连续发送 17 轮消息（34 条消息）；
3. 第 11 轮后检查首条摘要（serial=1）是否落库、是否进入第 12/13 轮 Prompt；
4. 第 16 轮后检查第二条摘要（serial=2）是否合并旧摘要并落库：
   - 第 16 轮前把 mock 回复标记从 A 切成 B，区分 serial=1 与 serial=2；
   - 检查第 16 轮总结请求的 Prompt 是否包含 `已有历史摘要：...A` + `新增对话：`（第 6~10 轮）；
   - 检查第 17 轮最终 Prompt 里的 `<聊天历史摘要>：` 是否切换成 B；
5. 结束后恢复 application.properties 与 mock-ai-reply.txt，并停止后端。

依赖：仅 Python 标准库；数据库查询通过 autotest/MysqlQuery.java + 本机 Maven 仓库里的
mysql-connector-j 完成。

用法：
    python autotest/test_summary_window.py
"""

from __future__ import annotations

import json
import os
import re
import subprocess
import sys
import time
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import test_chat_fullchain as full  # noqa: E402

DEFAULT_JAVA_HOME = r"C:\Users\Administrator\.jdks\openjdk-26.0.1"
MOCK_REPLY_MARKER_A = "MOCK-SUMMARY-WINDOW-20261223-A"
MOCK_REPLY_MARKER_B = "MOCK-SUMMARY-WINDOW-20261223-B"
LOGIN_EMAIL = full.LOGIN_EMAIL
LOGIN_PASSWORD = full.LOGIN_PASSWORD


def load_properties(root: Path) -> dict[str, str]:
    path = full.properties_path(root)
    props: dict[str, str] = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        props[key.strip()] = value.strip()
    return props


def set_main_model_bytes(root: Path, model: str) -> bytes:
    path = full.properties_path(root)
    original = path.read_bytes()
    pattern = re.compile(rb"(?m)^(llm\.purposes\.main=)([^\r\n]*)")
    match = pattern.search(original)
    if not match:
        raise RuntimeError(f"找不到 llm.purposes.main 配置: {path}")
    path.write_bytes(original[:match.start(2)] + model.encode("ascii") + original[match.end(2):])
    return original


def find_mysql_jar() -> Path:
    repo = Path.home() / ".m2" / "repository" / "com" / "mysql" / "mysql-connector-j"
    jars = [
        p for p in repo.rglob("mysql-connector-j-*.jar")
        if "sources" not in p.name and "javadoc" not in p.name
    ]
    if not jars:
        raise RuntimeError(f"找不到 mysql-connector-j jar: {repo}")
    return sorted(jars)[-1]


def java_exe() -> Path:
    home = Path(DEFAULT_JAVA_HOME)
    if home.exists():
        return home / "bin" / "java.exe"
    env_home = os.environ.get("JAVA_HOME")
    if env_home:
        candidate = Path(env_home) / "bin" / "java.exe"
        if candidate.exists():
            return candidate
    raise RuntimeError("找不到可用的 Java（需要运行 MysqlQuery.java）")


def mysql_query(root: Path, props: dict[str, str], sql: str) -> list[dict]:
    jar = find_mysql_jar()
    helper = root / "autotest" / "MysqlQuery.java"
    cmd = [
        str(java_exe()),
        "-Dfile.encoding=UTF-8",
        "-Dstdout.encoding=UTF-8",
        "-cp", str(jar),
        str(helper),
        props["spring.datasource.url"],
        props["spring.datasource.username"],
        props["spring.datasource.password"],
        sql,
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", timeout=30)
    if proc.returncode != 0:
        raise RuntimeError(f"数据库查询失败: {proc.stderr.strip() or proc.stdout.strip()}")
    return json.loads(proc.stdout.strip() or "[]")


def read_log_segment(log_path: Path, start_offset: int, end_offset: int | None = None) -> str:
    with open(log_path, "rb") as f:
        f.seek(start_offset)
        remaining = None if end_offset is None else max(0, end_offset - start_offset)
        data = f.read() if remaining is None else f.read(remaining)
    return data.decode("utf-8", errors="replace")


def extract_prompt_blocks(segment: str) -> list[str]:
    start_marker = "==================== 完整提示词内容 START ===================="
    end_marker = "==================== 完整提示词内容 END ===================="
    blocks: list[str] = []
    pos = 0
    while True:
        s = segment.find(start_marker, pos)
        if s < 0:
            break
        s += len(start_marker)
        e = segment.find(end_marker, s)
        if e < 0:
            break
        blocks.append(segment[s:e].strip())
        pos = e + len(end_marker)
    return blocks


def extract_mock_call_blocks(full_log: str) -> list[str]:
    start_marker = "【MockChatModel】call 提示词 START"
    end_marker = "【MockChatModel】call 提示词 END"
    blocks: list[str] = []
    pos = 0
    while True:
        s = full_log.find(start_marker, pos)
        if s < 0:
            break
        s += len(start_marker)
        e = full_log.find(end_marker, s)
        if e < 0:
            break
        blocks.append(full_log[s:e].strip())
        pos = e + len(end_marker)
    return blocks


def extract_summary_from_prompt(prompt_block: str) -> str | None:
    match = re.search(r"<聊天历史摘要>：([^\r\n]+)", prompt_block)
    return match.group(1).strip() if match else None


def login() -> str:
    status, login_resp = full.http_json("POST", f"{full.HTTP_BASE}/api/user/quick-login", {
        "email": LOGIN_EMAIL,
        "password": LOGIN_PASSWORD,
        "appType": "AI_CHAT",
        "rememberMe": False,
    })
    token = (((login_resp or {}).get("data") or {}).get("refreshTokenVO") or {}).get("accessToken")
    if status != 200 or not token:
        raise RuntimeError(f"登录失败 status={status} body={login_resp}")
    return token


def connect_ws(token: str) -> full.SimpleWebSocket:
    ws = full.SimpleWebSocket(full.WS_HOST, full.WS_PORT, full.WS_PATH)
    ws.send_text(f"bind|{token}|AI_CHAT")
    time.sleep(0.35)
    return ws


def send_one_round(ws: full.SimpleWebSocket, token: str, session_uuid: str,
                   round_no: int, timeout: float = 25.0) -> dict:
    message = f"摘要窗口假AI测试第{round_no}轮：请回复固定测试文本。"
    payload = {
        "sessionUuid": session_uuid,
        "message": message,
        "roleId": 1,
        "userSendTimestamp": int(time.time() * 1000),
    }
    t0 = time.perf_counter()
    status, body = full.http_json("POST", f"{full.HTTP_BASE}/ai/chat/send", payload, token=token)
    if status != 200 or body.get("code") != 200:
        raise RuntimeError(f"第{round_no}轮发送失败 status={status} body={body}")

    deadline = time.time() + timeout
    frames: list[dict] = []
    while time.time() < deadline:
        try:
            raw = ws.recv_text(timeout=min(2.0, max(0.1, deadline - time.time())))
        except OSError:
            continue
        except full.WebSocketClosed as e:
            raise RuntimeError(f"第{round_no}轮 WebSocket 提前关闭: {e}")
        try:
            obj = json.loads(raw)
        except json.JSONDecodeError:
            continue
        if obj.get("msgType") != "AI_PUSH":
            continue
        msg = obj.get("message") or {}
        arrived_ms = (time.perf_counter() - t0) * 1000.0
        text = full.extract_content(msg) if not (msg.get("isEnd") or msg.get("isError")) else ""
        frames.append({
            "arrived_ms": arrived_ms,
            "isFirst": bool(msg.get("isFirst")),
            "isEnd": bool(msg.get("isEnd")),
            "isError": bool(msg.get("isError")),
            "text": text,
            "sessionUuid": msg.get("sessionUuid"),
        })
        if msg.get("isEnd") or msg.get("isError"):
            break
    if not frames or not frames[-1]["isEnd"] or frames[-1]["isError"]:
        raise RuntimeError(f"第{round_no}轮未正常结束: {frames[-3:]}")
    content = "".join(f["text"] for f in frames)
    return {
        "round": round_no,
        "message": message,
        "frames": len(frames),
        "content_frames": len([f for f in frames if f["text"]]),
        "elapsed_ms": frames[-1]["arrived_ms"],
        "content": content,
    }


def inspect_call_prompt(prompt_text: str, marker_a: str, marker_b: str) -> dict:
    prev_idx = prompt_text.find("已有历史摘要：")
    new_idx = prompt_text.find("新增对话：")
    snippet = ""
    if prev_idx >= 0:
        snippet = prompt_text[max(0, prev_idx - 20):prev_idx + 260]
    return {
        "length": len(prompt_text),
        "has_previous_summary_header": prev_idx >= 0,
        "has_new_dialogue_header": new_idx >= 0,
        "has_marker_a": marker_a in prompt_text,
        "has_marker_b": marker_b in prompt_text,
        "has_round_1": "摘要窗口假AI测试第1轮" in prompt_text,
        "has_round_5": "摘要窗口假AI测试第5轮" in prompt_text,
        "has_round_6": "摘要窗口假AI测试第6轮" in prompt_text,
        "has_round_10": "摘要窗口假AI测试第10轮" in prompt_text,
        "has_round_11": "摘要窗口假AI测试第11轮" in prompt_text,
        "source_preview": prompt_text[:500],
        "previous_summary_snippet": snippet,
    }


def main() -> int:
    root = full.project_root()
    props_path = full.properties_path(root)
    reply_path = Path(load_properties(root)["llm.models.mock.reply-file"])
    log_path = root / "backend-run.log"

    props_text = props_path.read_text(encoding="utf-8")
    if "llm.purposes.summary=mock" not in props_text.replace("\r\n", "\n"):
        print("[FAIL] llm.purposes.summary 不是 mock，拒绝执行以避免消耗真实 API", flush=True)
        return 2
    props = load_properties(root)
    window_max_round = int(next(v for k, v in props.items()
                                if k.endswith("sliding.window.summary.window-max-round")))
    summary_round = int(next(v for k, v in props.items()
                             if k.endswith("sliding.window.summary.summary-round")))
    first_trigger_round = window_max_round + 1
    first_verify_rounds = [first_trigger_round + 1, first_trigger_round + 2]
    second_trigger_round = window_max_round + summary_round + 1
    second_verify_round = second_trigger_round + 1
    total_rounds = second_verify_round
    prompt_rounds = [first_trigger_round, *first_verify_rounds, second_trigger_round, second_verify_round]

    print(f"[INFO] 项目目录: {root}")
    print(f"[INFO] 滑动窗口配置: window-max-round={window_max_round}, summary-round={summary_round}")
    print(f"[INFO] 预计第{first_trigger_round}轮后生成首条摘要（1~5轮），"
          f"第{second_trigger_round}轮后生成第二条合并摘要（旧摘要+6~10轮），"
          f"第{prompt_rounds[-1]}轮检查摘要切换为 B", flush=True)

    original_props_bytes: bytes | None = None
    original_reply_bytes: bytes | None = None
    backend_started = False
    ws: full.SimpleWebSocket | None = None
    result: dict = {
        "checks": {},
        "rounds": [],
        "summary_rows": [],
        "prompt_evidence": {},
        "mock_call_evidence": {},
        "summary_log_lines": [],
        "db_counts": {},
        "marker_a": MOCK_REPLY_MARKER_A,
        "marker_b": MOCK_REPLY_MARKER_B,
    }
    try:
        if reply_path.exists():
            original_reply_bytes = reply_path.read_bytes()
        reply_path.write_text(MOCK_REPLY_MARKER_A, encoding="utf-8")

        # 明确覆盖当前 shell 的 JAVA_HOME（本机默认可能是 JDK 17，项目需要 JDK 26）
        if Path(DEFAULT_JAVA_HOME).exists():
            os.environ["JAVA_HOME"] = DEFAULT_JAVA_HOME
        full.stop_backend(root)
        original_props_bytes = set_main_model_bytes(root, "mock")
        print("[BACKEND] 已临时将 llm.purposes.main=mock，启动后端...", flush=True)
        full.start_backend(root)
        backend_started = True
        print("[BACKEND] 后端已就绪（8080 / 8094）", flush=True)

        token = login()
        print("[PASS] 测试账号 1001 登录成功", flush=True)
        ws = connect_ws(token)

        session_uuid = str(uuid.uuid4())
        print(f"[INFO] 新建会话 sessionUuid={session_uuid}", flush=True)
        log_offsets: dict[int, int] = {}
        round_results: dict[int, dict] = {}
        first_send_at: float | None = None

        for r in range(1, total_rounds + 1):
            # 第 16 轮前切换 mock 回复标记 A -> B，用于区分第二次总结前后的摘要内容
            if r == second_trigger_round:
                reply_path.write_text(MOCK_REPLY_MARKER_B, encoding="utf-8")
                print(f"[INFO] 第{r}轮前已将 mock 回复标记切换为 B: {MOCK_REPLY_MARKER_B}", flush=True)

            # /ai/chat/send 限流：同 IP 同方法 60 秒最多 10 次，第 11 次前等待当前窗口过期
            if r == 11:
                wait_s = max(0.0, (first_send_at or time.time()) + 62.0 - time.time())
                if wait_s > 0:
                    print(f"[WAIT] 触发 /ai/chat/send 10次/60秒限流保护，等待 {wait_s:.1f}s（期间重连 WS 避免空闲断开）...", flush=True)
                    try:
                        ws.close()
                    except Exception:
                        pass
                    time.sleep(wait_s)
                    ws = connect_ws(token)

            log_offsets[r] = log_path.stat().st_size if log_path.exists() else 0
            attempt = 0
            while True:
                attempt += 1
                try:
                    info = send_one_round(ws, token, session_uuid, r)
                    break
                except Exception as e:
                    if attempt == 1 and ("访问太频繁" in str(e) or "Expecting value" in str(e)):
                        print(f"[WAIT] 第{r}轮被限流，等待 62s 后重试...", flush=True)
                        time.sleep(62.0)
                        continue
                    raise
            if first_send_at is None:
                first_send_at = time.time()
            round_results[r] = info
            result["rounds"].append({
                "round": r,
                "frames": info["frames"],
                "content_frames": info["content_frames"],
                "elapsed_ms": round(info["elapsed_ms"], 1),
                "content": info["content"],
            })
            print(f"[ROUND {r:>2}] 分片={info['content_frames']:>2} 耗时={info['elapsed_ms']:.1f}ms "
                  f"回复前32字={info['content'][:32]!r}", flush=True)
            if r in (first_trigger_round, second_trigger_round):
                time.sleep(1.0)

        # 等待日志落盘并解析关键轮次的 Prompt
        time.sleep(0.5)
        for r in prompt_rounds:
            end_offset = log_offsets.get(r + 1)
            if end_offset is None:
                end_offset = log_path.stat().st_size
            segment = read_log_segment(log_path, log_offsets[r], end_offset)
            blocks = extract_prompt_blocks(segment)
            block = blocks[-1] if blocks else ""
            has_history_section = "历史对话背景：" in block
            has_summary_wrapper = "<聊天历史摘要>：" in block
            summary_in_prompt = extract_summary_from_prompt(block)
            has_round_message = f"摘要窗口假AI测试第{r}轮" in block
            summary_idx = block.find("<聊天历史摘要>：")
            summary_snippet = (block[max(0, summary_idx - 30):summary_idx + 150]
                               if summary_idx >= 0 else "")
            result["prompt_evidence"][str(r)] = {
                "blocks": len(blocks),
                "has_history_section": has_history_section,
                "has_summary_wrapper": has_summary_wrapper,
                "summary_in_prompt": summary_in_prompt,
                "has_round_message": has_round_message,
                "summary_snippet": summary_snippet,
                "block_preview": block[:1800],
            }
            print(f"[PROMPT 第{r}轮] blocks={len(blocks)} 历史对话背景={has_history_section} "
                  f"摘要={summary_in_prompt!r} 本轮用户消息={has_round_message}", flush=True)

        # 查数据库
        session_rows = mysql_query(
            root, props,
            f"SELECT session_id FROM ai_chat_session WHERE session_uuid='{session_uuid}'")
        if not session_rows:
            raise RuntimeError("数据库中未找到测试会话")
        session_id = str(session_rows[0]["session_id"])
        result["session_id"] = session_id
        result["session_uuid"] = session_uuid

        summary_rows = mysql_query(
            root, props,
            f"SELECT serial_number, system_prompt FROM ai_chat_session_system_prompt "
            f"WHERE user_id=1001 AND session_id={session_id} ORDER BY serial_number")
        result["summary_rows"] = summary_rows
        print(f"[DB] 摘要行数={len(summary_rows)}", flush=True)
        for row in summary_rows:
            print(f"     serial={row['serial_number']} prompt={row['system_prompt']!r}", flush=True)

        count_rows = mysql_query(
            root, props,
            f"SELECT COUNT(*) AS total, "
            f"SUM(CASE WHEN is_temp=1 THEN 1 ELSE 0 END) AS temp_count "
            f"FROM ai_chat_message WHERE user_id=1001 AND session_id={session_id}")
        result["db_counts"] = count_rows[0] if count_rows else {}
        print(f"[DB] 消息统计={result['db_counts']}", flush=True)

        log_full = log_path.read_text(encoding="utf-8", errors="replace")

        # 解析 MockChatModel.call() 实际收到的总结提示词（仅本测试会话的两次总结调用）
        all_call_blocks = extract_mock_call_blocks(log_full)
        test_call_blocks = [b for b in all_call_blocks if "摘要窗口假AI测试" in b]
        call_evidences = [
            inspect_call_prompt(b, MOCK_REPLY_MARKER_A, MOCK_REPLY_MARKER_B)
            for b in test_call_blocks
        ]
        result["mock_call_evidence"]["all_call_blocks"] = len(all_call_blocks)
        result["mock_call_evidence"]["test_call_blocks"] = len(test_call_blocks)
        result["mock_call_evidence"]["calls"] = call_evidences
        print(f"[MOCK CALL] 总 call 日志={len(all_call_blocks)}，本会话总结调用={len(test_call_blocks)}", flush=True)
        for idx, ev in enumerate(call_evidences, 1):
            print(f"     call#{idx}: previousSummary={ev['has_previous_summary_header']} "
                  f"newDialogue={ev['has_new_dialogue_header']} markerA={ev['has_marker_a']} "
                  f"round1={ev['has_round_1']} round5={ev['has_round_5']} "
                  f"round6={ev['has_round_6']} round10={ev['has_round_10']} "
                  f"round11={ev['has_round_11']}", flush=True)
            if ev["previous_summary_snippet"]:
                print(f"       snippet={ev['previous_summary_snippet']!r}", flush=True)

        summary_done_lines = [
            line.strip() for line in log_full.splitlines()
            if "【滑动窗口总结】总结完成" in line and f"sessionId:{session_id}" in line
        ]
        result["summary_log_lines"] = summary_done_lines
        print(f"[LOG] 总结完成日志条数={len(summary_done_lines)}", flush=True)
        for line in summary_done_lines:
            print("     " + line, flush=True)

        trigger_ev = result["prompt_evidence"][str(first_trigger_round)]
        first_verify1_ev = result["prompt_evidence"][str(first_verify_rounds[0])]
        first_verify2_ev = result["prompt_evidence"][str(first_verify_rounds[1])]
        second_trigger_ev = result["prompt_evidence"][str(second_trigger_round)]
        second_verify_ev = result["prompt_evidence"][str(second_verify_round)]

        summary_serials = [str(row.get("serial_number", "")).strip() for row in summary_rows]
        summary_contents = [row.get("system_prompt", "").strip() for row in summary_rows]
        first_call = call_evidences[0] if len(call_evidences) >= 1 else {}
        second_call = call_evidences[1] if len(call_evidences) >= 2 else {}

        checks = {
            f"{total_rounds}轮均收到正常流式结束": len(round_results) == total_rounds,
            "第11轮 Prompt 尚未带摘要（对照组）": (
                not trigger_ev["has_history_section"]
                and trigger_ev["summary_in_prompt"] is None
            ),
            f"第{first_verify_rounds[0]}/{first_verify_rounds[1]}轮 Prompt 带入首条摘要 A": (
                first_verify1_ev["summary_in_prompt"] == MOCK_REPLY_MARKER_A
                and first_verify2_ev["summary_in_prompt"] == MOCK_REPLY_MARKER_A
            ),
            "摘要表写入两条：serial=1 为 A，serial=2 为 B": (
                summary_serials == ["1", "2"]
                and summary_contents == [MOCK_REPLY_MARKER_A, MOCK_REPLY_MARKER_B]
            ),
            "首次总结调用未带旧摘要，且总结第1~5轮": (
                len(call_evidences) >= 1
                and not first_call.get("has_previous_summary_header")
                and not first_call.get("has_new_dialogue_header")
                and first_call.get("has_round_1") and first_call.get("has_round_5")
                and not first_call.get("has_round_6") and not first_call.get("has_round_11")
            ),
            "第二次总结调用带旧摘要 A + 新增对话，且总结第6~10轮": (
                len(call_evidences) >= 2
                and second_call.get("has_previous_summary_header")
                and second_call.get("has_new_dialogue_header")
                and second_call.get("has_marker_a")
                and not second_call.get("has_marker_b")
                and second_call.get("has_round_6") and second_call.get("has_round_10")
                and not second_call.get("has_round_1") and not second_call.get("has_round_11")
            ),
            f"第{second_trigger_round}轮（第二次总结前）Prompt 仍用旧摘要 A": (
                second_trigger_ev["summary_in_prompt"] == MOCK_REPLY_MARKER_A
            ),
            f"第{second_verify_round}轮（第二次总结后）Prompt 切换为新摘要 B": (
                second_verify_ev["has_history_section"]
                and second_verify_ev["summary_in_prompt"] == MOCK_REPLY_MARKER_B
            ),
            "总结完成日志 2 条，且第二条 hasPreviousSummary=true": (
                len(summary_done_lines) >= 2
                and "是否有旧摘要:false" in summary_done_lines[0]
                and "是否有旧摘要:true" in summary_done_lines[1]
            ),
            f"消息总数={total_rounds * 2} 条": (
                int(result["db_counts"].get("total") or 0) == total_rounds * 2
            ),
        }
        result["checks"] = checks
        print("\n================ 校验结果 ================", flush=True)
        for name, ok in checks.items():
            print(f"[{'PASS' if ok else 'FAIL'}] {name}", flush=True)
        all_pass = all(checks.values())
        print("\n判定:", "PASS" if all_pass else "FAIL", flush=True)

        report = root / "autotest" / "summary_window_test_result.json"
        report.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
        print(f"[INFO] 结果 JSON: {report}", flush=True)
        return 0 if all_pass else 1
    except Exception as e:
        print(f"[FAIL] 测试异常: {type(e).__name__}: {e}", flush=True)
        return 2
    finally:
        try:
            if ws is not None:
                ws.close()
        except Exception:
            pass
        try:
            if backend_started:
                full.stop_backend(root)
        except Exception as e:
            print(f"[WARN] 停止后端失败: {e}", flush=True)
        try:
            if original_props_bytes is not None:
                props_path.write_bytes(original_props_bytes)
        except Exception as e:
            print(f"[WARN] 恢复 application.properties 失败: {e}", flush=True)
        try:
            if original_reply_bytes is not None:
                reply_path.write_bytes(original_reply_bytes)
        except Exception as e:
            print(f"[WARN] 恢复 mock-ai-reply.txt 失败: {e}", flush=True)
        print("[CLEANUP] 已恢复配置与 mock 回复文件，后端保持停止状态", flush=True)


if __name__ == "__main__":
    sys.exit(main())