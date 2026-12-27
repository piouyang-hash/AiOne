#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""连续发送抢占队列截断测试（假 AI / MockChatModel）。

验证场景：
1. T1 正在回复时，用户快速连发 U1、U2、U3：
   - T1 收到取消信号后，按取消收尾规则再输出最多 2 句后截断；
   - U1、U2 排队期间已被更新的消息顶掉，各自最多输出 2 个内容分片后截断；
   - U3 是最后一条消息，完整输出。
2. 假 AI 回复本身只有 2 句时，被顶掉的 U1 输出 2 句自然结束，按完整回复处理。
3. 单条消息正常完整输出，不提前截断。

全程只使用 mock 模型，不调用真实 DeepSeek。测试结束后恢复 mock-ai-reply.txt 并清理测试会话。
"""

import os
from __future__ import annotations

import argparse
import json
import re
import socket
import subprocess
import sys
import time
import uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from test_chat_fullchain import (  # noqa: E402
    HTTP_BASE, WS_HOST, WS_PORT, WS_PATH,
    SimpleWebSocket, WebSocketClosed,
    http_json, project_root, start_backend, stop_backend,
)

ROOT = project_root()
MOCK_REPLY_FILE = ROOT / "mock-ai-reply.txt"
RESULT_FILE = ROOT / "autotest" / "superseded_queue_truncation_test_result.json"
LOGIN_EMAIL = "1001001@qq.com"
LOGIN_PASSWORD = "123456"
USER_ID = 1001

LONG_REPLY = (
    "第一句是专门用来验证排队任务被顶掉后只输出前两句就停止的测试内容。"
    "第二句同样保持足够长度确保切句器单独切分并且可以清楚计数。"
    "第三句继续输出用于区分截断回复和完整回复的内容长度。"
    "第四句表示后续还有更多内容所以前两条任务必须在这一句之前被截断。"
    "第五句是完整回复应该包含的倒数第二句测试文本。"
    "第六句作为最后一句确认完整回复完整输出并且正常结束。"
)
SHORT_REPLY = (
    "第一句长度足够用来触发切句器单独生成第一条内容分片。"
    "第二句表示这段假模型回复到这里就已经全部自然结束。"
)
LONG_MARKERS = ["第一句", "第二句", "第三句", "第四句", "第五句", "第六句"]
SHORT_MARKERS = ["第一句", "第二句"]


def db_query(sql: str) -> list[list[str]]:
    cmd = [
        "docker", "exec", "mysql-piouyang-new", "mysql",
        "-uroot", "-p" + os.environ.get("MYSQL_ROOT_PASSWORD", ""), "--default-character-set=utf8mb4",
        "--batch", "--raw", "-N",
        "-e", f"USE ai_chat_application_db_test; {sql}",
    ]
    out = subprocess.check_output(cmd, text=True, encoding="utf-8", stderr=subprocess.DEVNULL)
    return [line.split("\t") for line in out.strip().splitlines() if line.strip()]


def db_exec(sql: str) -> None:
    cmd = [
        "docker", "exec", "mysql-piouyang-new", "mysql",
        "-uroot", "-p" + os.environ.get("MYSQL_ROOT_PASSWORD", ""), "--default-character-set=utf8mb4",
        "-e", f"USE ai_chat_application_db_test; {sql}",
    ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def get_messages(session_uuid: str) -> list[dict]:
    rows = db_query(
        "SELECT message_id, role, IFNULL(parent_msg_id,0), IFNULL(task_id,''), "
        "HEX(content), is_temp "
        "FROM ai_chat_message "
        f"WHERE user_id={USER_ID} AND session_id=("
        f"SELECT session_id FROM ai_chat_session WHERE user_id={USER_ID} "
        f"AND session_uuid='{session_uuid}') ORDER BY message_id"
    )
    result = []
    for r in rows:
        result.append({
            "message_id": r[0],
            "role": int(r[1]),
            "parent_msg_id": r[2],
            "task_id": r[3],
            "content": bytes.fromhex(r[4]).decode("utf-8", errors="replace"),
            "is_temp": int(r[5]),
        })
    return result


def cleanup_sessions(session_uuids: list[str]) -> None:
    if not session_uuids:
        return
    for su in session_uuids:
        rows = db_query(
            f"SELECT session_id FROM ai_chat_session WHERE user_id={USER_ID} "
            f"AND session_uuid='{su}'"
        )
        if not rows:
            continue
        sid = int(rows[0][0])
        db_exec(
            f"DELETE FROM ai_chat_message WHERE user_id={USER_ID} AND session_id={sid};"
            f"DELETE FROM ai_chat_session_system_prompt WHERE user_id={USER_ID} AND session_id={sid};"
            f"DELETE FROM ai_chat_keyword WHERE user_id={USER_ID} AND session_id={sid};"
            f"DELETE FROM ai_chat_session WHERE user_id={USER_ID} AND session_id={sid};"
        )


def normalize_content(text: str) -> str:
    """忽略句末标点差异：WS 分片是清洗后的句子，数据库完整回复保留原文标点。"""
    return re.sub(r"[,，。.!！?？]", "", text or "")


def extract_text(msg: dict) -> str:
    if msg.get("isEnd") or msg.get("isError"):
        return ""
    content = msg.get("content")
    if isinstance(content, str):
        return content
    if isinstance(content, dict):
        text = content.get("aiReplyContent")
        return text if isinstance(text, str) else ""
    return ""


def extract_task_id(msg: dict) -> str:
    content = msg.get("content")
    if isinstance(content, dict):
        task_id = content.get("taskId")
        return str(task_id) if task_id else ""
    if msg.get("isEnd") and isinstance(content, str):
        return content
    return ""


def bind_ws(token: str) -> SimpleWebSocket:
    ws = SimpleWebSocket(WS_HOST, WS_PORT, WS_PATH)
    ws.send_text(f"bind|{token}|AI_CHAT")
    time.sleep(0.35)
    return ws


def send_message(token: str, session_uuid: str, message: str) -> str:
    status, body = http_json("POST", f"{HTTP_BASE}/ai/chat/send", {
        "sessionUuid": session_uuid,
        "message": message,
        "roleId": 1,
        "userSendTimestamp": int(time.time() * 1000),
    }, token=token, timeout=15.0)
    if status != 200 or body.get("code") != 200:
        raise RuntimeError(f"/ai/chat/send 失败 status={status} body={body}")
    data = str(body.get("data") or "")
    parts = data.split(":")
    if len(parts) != 3:
        raise RuntimeError(f"/ai/chat/send 返回格式异常: {data}")
    return parts[1]


def read_ws_until(ws: SimpleWebSocket, predicate, timeout: float):
    """读取 WS 帧直到 predicate(task_id, msg) 为真；返回 (已读帧列表, 触发帧)。"""
    frames: list[dict] = []
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            raw = ws.recv_text(timeout=min(0.5, max(0.05, deadline - time.time())))
        except socket.timeout:
            continue
        except WebSocketClosed:
            break
        try:
            obj = json.loads(raw)
        except Exception:
            continue
        if obj.get("msgType") != "AI_PUSH":
            continue
        msg = obj.get("message") or {}
        frames.append({
            "rel_ms": (time.perf_counter() - SEND_START[0]) * 1000.0,
            "msg": msg,
            "task_id": extract_task_id(msg),
        })
        task_id = frames[-1]["task_id"]
        if predicate(task_id, msg):
            return frames, frames[-1]
    return frames, None


SEND_START = [time.perf_counter()]


def group_frames(frames: list[dict]) -> dict[str, dict]:
    grouped: dict[str, dict] = {}
    for f in frames:
        tid = f["task_id"]
        if not tid:
            continue
        g = grouped.setdefault(tid, {
            "chunks": [], "texts": [], "end": False, "error": False,
            "first_ms": None, "end_ms": None, "frames": [],
        })
        g["frames"].append(f)
        msg = f["msg"]
        if g["first_ms"] is None:
            g["first_ms"] = f["rel_ms"]
        if msg.get("isError"):
            g["error"] = True
        if msg.get("isEnd"):
            g["end"] = True
            g["end_ms"] = f["rel_ms"]
        else:
            text = extract_text(msg)
            if text:
                g["texts"].append(text)
                g["chunks"].append(text)
    return grouped


def assert_check(results: list[dict], name: str, ok: bool, detail=None) -> None:
    results.append({"name": name, "ok": bool(ok), "detail": detail})
    print(f"[{'PASS' if ok else 'FAIL'}] {name}" + (f" | {detail}" if detail is not None else ""), flush=True)


def check_scenario1(token: str, results: list[dict], session_uuids: list[str]) -> None:
    MOCK_REPLY_FILE.write_text(LONG_REPLY, encoding="utf-8")
    session_uuid = str(uuid.uuid4())
    session_uuids.append(session_uuid)
    ws = bind_ws(token)
    SEND_START[0] = time.perf_counter()
    try:
        t1 = send_message(token, session_uuid, "T1 正在回复时连续发来三条新消息")
        frames, first_content = read_ws_until(
            ws,
            lambda tid, msg: tid == t1 and not msg.get("isEnd") and bool(extract_text(msg)),
            timeout=20.0,
        )
        assert_check(results, "场景1_收到T1首个内容分片", first_content is not None,
                     f"T1 taskId={t1}")
        if first_content is None:
            return
        # 等 T1 已经进入流式后，立刻连续发送 U1、U2、U3
        u_tasks = []
        send_times = []
        for text in ["U1 第一条新消息", "U2 第二条新消息", "U3 第三条新消息"]:
            before = time.perf_counter()
            u_tasks.append(send_message(token, session_uuid, text))
            send_times.append(round((time.perf_counter() - before) * 1000.0, 1))
        # T1 在触发 U1 前已经收到 1 个内容分片；取消信号生效后，代码允许再输出最多 2 句收尾
        t1_chunks_before_trigger = sum(
            1 for f in frames if f["task_id"] == t1 and extract_text(f["msg"])
        )
        all_tasks = [t1] + u_tasks
        # 继续收帧直到 4 个任务全部收到 END（或超时）
        deadline = time.time() + 40.0
        end_seen = set()
        for f in frames:
            if f["task_id"] == t1 and f["msg"].get("isEnd"):
                end_seen.add(t1)
        collected = list(frames)
        while time.time() < deadline and len(end_seen) < len(all_tasks):
            try:
                raw = ws.recv_text(timeout=min(0.5, max(0.05, deadline - time.time())))
            except socket.timeout:
                continue
            except WebSocketClosed:
                break
            try:
                obj = json.loads(raw)
            except Exception:
                continue
            if obj.get("msgType") != "AI_PUSH":
                continue
            msg = obj.get("message") or {}
            entry = {
                "rel_ms": (time.perf_counter() - SEND_START[0]) * 1000.0,
                "msg": msg,
                "task_id": extract_task_id(msg),
            }
            collected.append(entry)
            if entry["task_id"] in all_tasks and msg.get("isEnd"):
                end_seen.add(entry["task_id"])
        grouped = group_frames(collected)
        t1_group = grouped.get(t1, {})
        u1_group = grouped.get(u_tasks[0], {})
        u2_group = grouped.get(u_tasks[1], {})
        u3_group = grouped.get(u_tasks[2], {})
        full_chunks = u3_group.get("chunks", [])

        print("\n===== 场景1：T1 流式中连发 U1/U2/U3 =====", flush=True)
        print(f"发送耗时: U1/U2/U3 HTTP 返回分别 {send_times} ms", flush=True)
        for name, tid, g in [
            ("T1", t1, t1_group), ("U1", u_tasks[0], u1_group),
            ("U2", u_tasks[1], u2_group), ("U3", u_tasks[2], u3_group),
        ]:
            print(f"{name} taskId={tid} chunks={len(g.get('chunks', []))} "
                  f"end={g.get('end')} content={''.join(g.get('chunks', []))[:100]}", flush=True)

        assert_check(results, "场景1_四个任务全部收到结束帧",
                     len(end_seen) == 4, f"end_seen={len(end_seen)}/4")
        assert_check(results, "场景1_无错误帧",
                     not any(g.get("error") for g in grouped.values()),
                     [k for k, g in grouped.items() if g.get("error")])
        assert_check(results, "场景1_U3完整输出6个内容分片",
                     len(full_chunks) == 6 and all(m in "".join(full_chunks) for m in LONG_MARKERS),
                     f"chunks={len(full_chunks)}")
        assert_check(results, "场景1_U1最多输出2句且等于完整回复前2句",
                     u1_group.get("chunks") == full_chunks[:2],
                     {"u1": u1_group.get("chunks"), "expected": full_chunks[:2]})
        assert_check(results, "场景1_U2最多输出2句且等于完整回复前2句",
                     u2_group.get("chunks") == full_chunks[:2],
                     {"u2": u2_group.get("chunks"), "expected": full_chunks[:2]})
        t1_chunks = t1_group.get("chunks", [])
        expected_t1_chunks = min(len(full_chunks), t1_chunks_before_trigger + 2)
        assert_check(results, "场景1_T1取消后最多再输出2句并截断",
                     len(t1_chunks) == expected_t1_chunks
                     and t1_chunks == full_chunks[:len(t1_chunks)]
                     and len(t1_chunks) < len(full_chunks),
                     {"before_cancel": t1_chunks_before_trigger,
                      "t1_chunks": len(t1_chunks),
                      "expected": expected_t1_chunks,
                      "t1": t1_chunks})
        assert_check(results, "场景1_T1结束早于U1首个分片",
                     t1_group.get("end_ms") is not None and u1_group.get("first_ms") is not None
                     and t1_group["end_ms"] <= u1_group["first_ms"],
                     {"t1_end_ms": t1_group.get("end_ms"), "u1_first_ms": u1_group.get("first_ms")})
        assert_check(results, "场景1_U1结束早于U2首个分片",
                     u1_group.get("end_ms") is not None and u2_group.get("first_ms") is not None
                     and u1_group["end_ms"] <= u2_group["first_ms"],
                     {"u1_end_ms": u1_group.get("end_ms"), "u2_first_ms": u2_group.get("first_ms")})
        assert_check(results, "场景1_U2结束早于U3首个分片",
                     u2_group.get("end_ms") is not None and u3_group.get("first_ms") is not None
                     and u2_group["end_ms"] <= u3_group["first_ms"],
                     {"u2_end_ms": u2_group.get("end_ms"), "u3_first_ms": u3_group.get("first_ms")})

        # 落库校验
        time.sleep(0.5)
        msgs = get_messages(session_uuid)
        ai_by_task = {m["task_id"]: m for m in msgs if m["role"] == 2}
        user_msgs = [m for m in msgs if m["role"] == 1]
        expected_contents = {
            t1: "".join(t1_chunks),
            u_tasks[0]: "".join(u1_group.get("chunks", [])),
            u_tasks[1]: "".join(u2_group.get("chunks", [])),
            u_tasks[2]: "".join(u3_group.get("chunks", [])),
        }
        assert_check(results, "场景1_数据库有4条用户消息和4条AI消息",
                     len(user_msgs) == 4 and len(ai_by_task) == 4,
                     {"user": len(user_msgs), "ai": len(ai_by_task)})
        assert_check(results, "场景1_数据库AI内容与前端实收内容一致（忽略句末标点差异）",
                     all(normalize_content(ai_by_task.get(tid, {}).get("content"))
                         == normalize_content(content)
                         for tid, content in expected_contents.items()),
                     {tid: (ai_by_task.get(tid, {}).get("content"), content)
                      for tid, content in expected_contents.items()})
        assert_check(results, "场景1_数据库AI消息均非临时占位",
                     all(ai_by_task.get(tid, {}).get("is_temp") == 0 for tid in all_tasks),
                     {tid: ai_by_task.get(tid, {}).get("is_temp") for tid in all_tasks})
    finally:
        ws.close()


def check_scenario2_short_reply(token: str, results: list[dict], session_uuids: list[str]) -> None:
    MOCK_REPLY_FILE.write_text(SHORT_REPLY, encoding="utf-8")
    session_uuid = str(uuid.uuid4())
    session_uuids.append(session_uuid)
    ws = bind_ws(token)
    SEND_START[0] = time.perf_counter()
    try:
        t1 = send_message(token, session_uuid, "短回复场景：T1 正在回复")
        frames, first_content = read_ws_until(
            ws,
            lambda tid, msg: tid == t1 and not msg.get("isEnd") and bool(extract_text(msg)),
            timeout=20.0,
        )
        assert_check(results, "场景2_收到T1首个内容分片", first_content is not None, f"T1={t1}")
        if first_content is None:
            return
        u1 = send_message(token, session_uuid, "短回复场景：U1")
        u2 = send_message(token, session_uuid, "短回复场景：U2")
        all_tasks = [t1, u1, u2]
        deadline = time.time() + 30.0
        collected = list(frames)
        end_seen = {f["task_id"] for f in frames if f["task_id"] == t1 and f["msg"].get("isEnd")}
        while time.time() < deadline and len(end_seen) < 3:
            try:
                raw = ws.recv_text(timeout=min(0.5, max(0.05, deadline - time.time())))
            except socket.timeout:
                continue
            except WebSocketClosed:
                break
            try:
                obj = json.loads(raw)
            except Exception:
                continue
            if obj.get("msgType") != "AI_PUSH":
                continue
            msg = obj.get("message") or {}
            entry = {
                "rel_ms": (time.perf_counter() - SEND_START[0]) * 1000.0,
                "msg": msg,
                "task_id": extract_task_id(msg),
            }
            collected.append(entry)
            if entry["task_id"] in all_tasks and msg.get("isEnd"):
                end_seen.add(entry["task_id"])
        grouped = group_frames(collected)
        u1_group = grouped.get(u1, {})
        u2_group = grouped.get(u2, {})
        full_chunks = u2_group.get("chunks", [])
        print("\n===== 场景2：假 AI 只有两句（被顶掉的 U1 自然完成） =====", flush=True)
        print(f"U1 chunks={len(u1_group.get('chunks', []))}, U2 chunks={len(full_chunks)}", flush=True)
        assert_check(results, "场景2_三个任务全部结束", len(end_seen) == 3, f"end={len(end_seen)}/3")
        assert_check(results, "场景2_短回复共2个内容分片",
                     len(full_chunks) == 2 and all(m in "".join(full_chunks) for m in SHORT_MARKERS),
                     full_chunks)
        assert_check(results, "场景2_被顶掉的U1输出完整两句",
                     u1_group.get("chunks") == full_chunks,
                     {"u1": u1_group.get("chunks"), "full": full_chunks})
    finally:
        ws.close()


def check_scenario3_single(token: str, results: list[dict], session_uuids: list[str]) -> None:
    MOCK_REPLY_FILE.write_text(LONG_REPLY, encoding="utf-8")
    session_uuid = str(uuid.uuid4())
    session_uuids.append(session_uuid)
    ws = bind_ws(token)
    SEND_START[0] = time.perf_counter()
    try:
        tid = send_message(token, session_uuid, "单条消息正常输出")
        collected: list[dict] = []
        deadline = time.time() + 30.0
        done = False
        while time.time() < deadline and not done:
            try:
                raw = ws.recv_text(timeout=min(0.5, max(0.05, deadline - time.time())))
            except socket.timeout:
                continue
            except WebSocketClosed:
                break
            try:
                obj = json.loads(raw)
            except Exception:
                continue
            if obj.get("msgType") != "AI_PUSH":
                continue
            msg = obj.get("message") or {}
            entry = {
                "rel_ms": (time.perf_counter() - SEND_START[0]) * 1000.0,
                "msg": msg,
                "task_id": extract_task_id(msg),
            }
            collected.append(entry)
            if entry["task_id"] == tid and msg.get("isEnd"):
                done = True
        grouped = group_frames(collected)
        g = grouped.get(tid, {})
        print("\n===== 场景3：单条消息完整输出 =====", flush=True)
        print(f"chunks={len(g.get('chunks', []))}", flush=True)
        assert_check(results, "场景3_单条消息完整输出6句",
                     g.get("end") and len(g.get("chunks", [])) == 6
                     and all(m in "".join(g.get("chunks", [])) for m in LONG_MARKERS),
                     f"chunks={len(g.get('chunks', []))} end={g.get('end')}")
    finally:
        ws.close()


def main() -> int:
    parser = argparse.ArgumentParser(description="连续发送抢占队列截断测试（假 AI）")
    parser.add_argument("--no-restart", action="store_true",
                        help="不重启后端，直接测试当前已运行的后端（需已是 mock 且已加载最新代码）")
    args = parser.parse_args()

    original_mock = MOCK_REPLY_FILE.read_bytes() if MOCK_REPLY_FILE.exists() else None
    results: list[dict] = []
    session_uuids: list[str] = []
    try:
        if not args.no_restart:
            print("[BACKEND] 重启后端以加载最新编译代码...", flush=True)
            stop_backend(ROOT)
            start_backend(ROOT)
            print("[BACKEND] 后端已就绪（8080 / 8094）", flush=True)

        status, login = http_json("POST", f"{HTTP_BASE}/api/user/quick-login", {
            "email": LOGIN_EMAIL, "password": LOGIN_PASSWORD,
            "appType": "AI_CHAT", "rememberMe": False,
        })
        token = (((login or {}).get("data") or {}).get("refreshTokenVO") or {}).get("accessToken")
        if status != 200 or not token:
            raise RuntimeError(f"登录失败 status={status} body={login}")
        print("[PASS] 测试账号登录成功", flush=True)

        check_scenario1(token, results, session_uuids)
        check_scenario2_short_reply(token, results, session_uuids)
        check_scenario3_single(token, results, session_uuids)
    except Exception as e:
        results.append({"name": "test_exception", "ok": False,
                        "detail": f"{type(e).__name__}: {e}"})
        print(f"[FAIL] 测试异常: {type(e).__name__}: {e}", flush=True)
    finally:
        if original_mock is not None:
            MOCK_REPLY_FILE.write_bytes(original_mock)
        try:
            cleanup_sessions(session_uuids)
            print(f"[CLEANUP] 已清理测试会话 {len(session_uuids)} 个", flush=True)
        except Exception as e:
            print(f"[WARN] 清理测试会话失败: {e}", flush=True)

    passed = bool(results) and all(r["ok"] for r in results)
    RESULT_FILE.write_text(json.dumps({
        "passed": passed,
        "total": len(results),
        "passed_count": sum(1 for r in results if r["ok"]),
        "failed_count": sum(1 for r in results if not r["ok"]),
        "results": results,
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"\n===== 汇总：{sum(1 for r in results if r['ok'])}/{len(results)} 项通过，"
          f"结果写入 {RESULT_FILE} =====", flush=True)
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main())