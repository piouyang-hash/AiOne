#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""后端“重新生成”链路 mock AI 实测。

测试账号：1001001@qq.com（userId=1001），不调用真实 DeepSeek。
测试结束清理新建会话/消息，恢复原有会话状态和 mock-ai-reply.txt。
"""

from __future__ import annotations

import os
import json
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
    http_json,
)

ROOT = Path(r"C:\Users\Administrator\IdeaProjects\AiOneTest")
MOCK_REPLY_FILE = ROOT / "mock-ai-reply.txt"
BACKEND_LOG = ROOT / "backend-run.log"
RESULT_FILE = ROOT / "autotest" / "regenerate_test_result.json"
LOGIN_EMAIL = "1001001@qq.com"
LOGIN_PASSWORD = "123456"
USER_ID = 1001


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


def snapshot_session_status() -> dict[str, dict]:
    rows = db_query(
        "SELECT session_uuid, status, update_time FROM ai_chat_session "
        f"WHERE user_id={USER_ID} ORDER BY create_time"
    )
    return {r[0]: {"status": r[1], "update_time": r[2]} for r in rows}


def get_session_id(session_uuid: str) -> int | None:
    rows = db_query(
        f"SELECT session_id FROM ai_chat_session WHERE user_id={USER_ID} AND session_uuid='{session_uuid}'"
    )
    return int(rows[0][0]) if rows else None


def get_messages(session_id: int) -> list[dict]:
    rows = db_query(
        "SELECT message_id, role, IFNULL(parent_msg_id,0), IFNULL(task_id,''), "
        "HEX(content), is_temp, sort_timestamp "
        f"FROM ai_chat_message WHERE user_id={USER_ID} AND session_id={session_id} ORDER BY message_id"
    )
    result = []
    for r in rows:
        result.append({
            "message_id": r[0], "role": int(r[1]), "parent_msg_id": r[2],
            "task_id": r[3], "content": bytes.fromhex(r[4]).decode("utf-8", errors="replace"),
            "is_temp": int(r[5]), "sort_timestamp": r[6],
        })
    return result


def get_session_last(session_id: int) -> str:
    rows = db_query(
        f"SELECT HEX(IFNULL(last_message_content,'')) FROM ai_chat_session WHERE session_id={session_id}"
    )
    return bytes.fromhex(rows[0][0]).decode("utf-8", errors="replace") if rows else ""


def ws_collect_until_end(ws: SimpleWebSocket, timeout: float = 30.0) -> dict:
    frames = []
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            raw = ws.recv_text(timeout=min(2.0, max(0.1, deadline - time.time())))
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
        frames.append(msg)
        if msg.get("isEnd"):
            break
    return {
        "frame_count": len(frames),
        "frames": frames,
        "end_received": bool(frames and frames[-1].get("isEnd")),
        "error_received": any(f.get("isError") for f in frames),
    }


def post_regenerate(token: str, session_uuid: str, assistant_message_id: str):
    return http_json("POST", f"{HTTP_BASE}/ai/chat/regenerate", {
        "sessionUuid": session_uuid,
        "assistantMessageId": assistant_message_id,
    }, token=token, timeout=15.0)


def set_mock_reply(text: str) -> None:
    MOCK_REPLY_FILE.write_text(text, encoding="utf-8")


def read_log_from(offset: int) -> str:
    if not BACKEND_LOG.exists():
        return ""
    data = BACKEND_LOG.read_bytes()
    return data[offset:].decode("utf-8", errors="replace")


def main() -> int:
    original_reply = MOCK_REPLY_FILE.read_bytes() if MOCK_REPLY_FILE.exists() else None
    baseline_status = snapshot_session_status()
    report: dict = {"steps": [], "checks": []}
    created_uuids: list[str] = []
    ws = None
    token = None

    def add_step(name: str, data: dict) -> None:
        report["steps"].append({"name": name, **data})
        print(f"[{name}]", json.dumps(data, ensure_ascii=False)[:1200], flush=True)

    def check(name: str, condition: bool, detail: object = None) -> None:
        item = {"name": name, "pass": bool(condition)}
        if detail is not None:
            item["detail"] = detail
        report["checks"].append(item)
        print(f"[CHECK] {'PASS' if condition else 'FAIL'} {name}" + (f" | {detail}" if detail is not None and not condition else ""), flush=True)
        if not condition:
            raise AssertionError(f"CHECK FAILED: {name} | {detail}")

    try:
        status, login = http_json("POST", f"{HTTP_BASE}/api/user/quick-login", {
            "email": LOGIN_EMAIL, "password": LOGIN_PASSWORD,
            "appType": "AI_CHAT", "rememberMe": False,
        })
        token = (((login or {}).get("data") or {}).get("refreshTokenVO") or {}).get("accessToken")
        check("login", status == 200 and bool(token), {"status": status, "body": login})

        ws = SimpleWebSocket(WS_HOST, WS_PORT, WS_PATH)
        ws.send_text(f"bind|{token}|AI_CHAT")
        time.sleep(0.35)

        session_uuid = str(uuid.uuid4())
        created_uuids.append(session_uuid)
        question1 = "请给我一个测试回答"
        reply1 = "原始回答：这是第一轮的正常回复。"
        reply2 = "重新生成的回答：内容已经更新，用于验证覆盖旧回答。"
        set_mock_reply(reply1)

        # 1. 普通发送建立第一轮问答
        st, send_resp = http_json("POST", f"{HTTP_BASE}/ai/chat/send", {
            "sessionUuid": session_uuid,
            "message": question1,
            "roleId": 1,
            "userSendTimestamp": int(time.time() * 1000),
        }, token=token, timeout=15.0)
        check("send_http_200", st == 200 and (send_resp or {}).get("code") == 200, {"status": st, "body": send_resp})
        send_data = str((send_resp or {}).get("data") or "")
        send_parts = send_data.split(":")
        task1 = send_parts[1] if len(send_parts) >= 3 else None
        normal_stream = ws_collect_until_end(ws)
        check("normal_send_end", normal_stream["end_received"] and not normal_stream["error_received"], normal_stream)
        add_step("normal_send", {"data": send_data, "stream": normal_stream})

        session_id = get_session_id(session_uuid)
        check("session_created", session_id is not None, session_uuid)
        msgs0 = get_messages(session_id)
        check("first_round_two_messages", len(msgs0) == 2, msgs0)
        user_msg = next(m for m in msgs0 if m["role"] == 1)
        ai_msg = next(m for m in msgs0 if m["role"] == 2)
        check("first_reply_saved", ai_msg["content"].strip() == reply1.strip(), ai_msg)
        check("first_user_message_saved", user_msg["content"].strip() == question1, user_msg)
        check("first_round_same_parent", user_msg["parent_msg_id"] == ai_msg["parent_msg_id"], msgs0)

        # 2. 正常重新生成
        set_mock_reply(reply2)
        log_offset = BACKEND_LOG.stat().st_size if BACKEND_LOG.exists() else 0
        st, regen_resp = post_regenerate(token, session_uuid, ai_msg["message_id"])
        check("regen_http_200", st == 200 and (regen_resp or {}).get("code") == 200, {"status": st, "body": regen_resp})
        regen_data = str((regen_resp or {}).get("data") or "")
        regen_parts = regen_data.split(":")
        check("regen_response_shape", len(regen_parts) == 3 and regen_parts[0] == session_uuid
              and regen_parts[2] == user_msg["message_id"], regen_data)
        new_task_id = regen_parts[1] if len(regen_parts) >= 3 else None
        check("regen_new_task_id", new_task_id and new_task_id != task1, {"new": new_task_id, "old": task1})
        regen_stream = ws_collect_until_end(ws)
        add_step("regenerate_stream", {"response": regen_resp, "stream": regen_stream})
        check("regen_end_received", regen_stream["end_received"], regen_stream)
        check("regen_no_error_frame", not regen_stream["error_received"], regen_stream)

        frames = regen_stream["frames"]
        meta = frames[0].get("content") if frames else None
        check("regen_first_frame_is_meta", isinstance(meta, dict), frames[:1])
        check("regen_meta_task_id", str((meta or {}).get("taskId")) == new_task_id, meta)
        check("regen_meta_ai_message_id", str((meta or {}).get("aiMessageId")) == ai_msg["message_id"], meta)
        check("regen_meta_user_message_id", str((meta or {}).get("userMessageId")) == user_msg["message_id"], meta)
        check("regen_meta_regenerate_flag", (meta or {}).get("regenerate") is True, meta)
        check("regen_meta_original_question", (meta or {}).get("userMessage") == question1, meta)

        msgs1 = get_messages(session_id)
        check("regen_no_new_messages", len(msgs1) == 2, msgs1)
        ai_after = next(m for m in msgs1 if m["role"] == 2)
        check("regen_same_message_id", ai_after["message_id"] == ai_msg["message_id"], ai_after)
        check("regen_same_parent", ai_after["parent_msg_id"] == ai_msg["parent_msg_id"], ai_after)
        check("regen_same_round_task_id", ai_after["task_id"] == ai_msg["task_id"], ai_after)
        check("regen_content_updated", ai_after["content"].strip() == reply2.strip(), ai_after)
        check("regen_is_temp_zero", ai_after["is_temp"] == 0, ai_after)
        check("regen_sort_timestamp_updated", int(ai_after["sort_timestamp"]) > int(ai_msg["sort_timestamp"]),
              {"before": ai_msg["sort_timestamp"], "after": ai_after["sort_timestamp"]})
        last_msg = get_session_last(session_id)
        check("regen_session_last_message_updated", "重新生成" in last_msg or "更新" in last_msg, last_msg)

        # 最新消息接口回放
        st, latest_resp = http_json("GET", f"{HTTP_BASE}/ai/chat/message/latest/{session_uuid}", token=token)
        latest_data = (latest_resp or {}).get("data") or []
        add_step("latest_after_regenerate", {"http": st, "code": (latest_resp or {}).get("code"),
                                             "count": len(latest_data),
                                             "ai_content": latest_data[-1].get("content") if latest_data else None})
        check("latest_api_only_two_messages", st == 200 and len(latest_data) == 2, latest_resp)
        check("latest_api_has_new_reply", latest_data and reply2[:6] in str(latest_data[-1].get("content")), latest_data)

        # 提示词日志：重新生成的上下文不应包含旧回答
        log_delta = read_log_from(log_offset)
        check("prompt_excludes_old_reply", reply1 not in log_delta, "旧回答出现在重新生成相关日志中")
        check("prompt_contains_current_question", question1 in log_delta, "提示词日志里未找到当前问题")

        # 3. 接口校验
        st, body = post_regenerate(token, session_uuid, "")
        add_step("validate_missing_message_id", {"http": st, "body": body})
        check("missing_message_id_400", st == 400 and (body or {}).get("code") == 400, {"http": st, "body": body})

        st, body = http_json("POST", f"{HTTP_BASE}/ai/chat/regenerate", {"assistantMessageId": ai_msg["message_id"]}, token=token)
        add_step("validate_missing_session_uuid", {"http": st, "body": body})
        check("missing_session_uuid_400", st == 400 and (body or {}).get("code") == 400, {"http": st, "body": body})

        st, body = post_regenerate(token, session_uuid, "not-a-number")
        add_step("validate_bad_message_id", {"http": st, "body": body})
        check("bad_message_id_400", st == 400 and (body or {}).get("code") == 400, {"http": st, "body": body})

        st, body = post_regenerate(token, str(uuid.uuid4()), ai_msg["message_id"])
        add_step("validate_session_not_found", {"http": st, "body": body})
        check("session_not_found_404", st == 404 and (body or {}).get("code") == 404, {"http": st, "body": body})

        st, body = post_regenerate(token, session_uuid, "999999999999999999")
        add_step("validate_message_not_found", {"http": st, "body": body})
        check("message_not_found_404", st == 404 and (body or {}).get("code") == 404, {"http": st, "body": body})

        st, body = post_regenerate(token, session_uuid, user_msg["message_id"])
        add_step("validate_target_is_user_message", {"http": st, "body": body})
        check("target_user_message_400", st == 400 and (body or {}).get("code") == 400, {"http": st, "body": body})

        # 4. 第二轮普通发送：验证普通发送回归 + 第二轮重新生成 + 非最后一轮拦截
        question2 = "第二个问题"
        reply3 = "第二轮原始回答：用于验证多轮对话。"
        reply4 = "第二轮重新生成的回答：验证最新一轮也可以重新生成。"
        set_mock_reply(reply3)
        st, send2 = http_json("POST", f"{HTTP_BASE}/ai/chat/send", {
            "sessionUuid": session_uuid, "message": question2, "roleId": 1,
            "userSendTimestamp": int(time.time() * 1000),
        }, token=token, timeout=15.0)
        check("second_send_http_200", st == 200 and (send2 or {}).get("code") == 200, {"status": st, "body": send2})
        normal2_stream = ws_collect_until_end(ws)
        check("second_send_end", normal2_stream["end_received"] and not normal2_stream["error_received"], normal2_stream)
        msgs2 = get_messages(session_id)
        check("second_round_four_messages", len(msgs2) == 4, msgs2)
        ai2_msg = [m for m in msgs2 if m["role"] == 2][-1]
        check("second_reply_saved", ai2_msg["content"].strip() == reply3.strip(), ai2_msg)

        # 对第一轮（非最后）重新生成应 400
        st, body = post_regenerate(token, session_uuid, ai_msg["message_id"])
        add_step("validate_not_last_round", {"http": st, "body": body})
        check("not_last_round_400", st == 400 and (body or {}).get("code") == 400, {"http": st, "body": body})

        # 对第二轮（最后）重新生成
        set_mock_reply(reply4)
        log_offset2 = BACKEND_LOG.stat().st_size if BACKEND_LOG.exists() else 0
        st, regen2_resp = post_regenerate(token, session_uuid, ai2_msg["message_id"])
        check("regen2_http_200", st == 200 and (regen2_resp or {}).get("code") == 200, {"status": st, "body": regen2_resp})
        regen2_stream = ws_collect_until_end(ws)
        add_step("regenerate_second_round_stream", {"response": regen2_resp, "frame_count": regen2_stream["frame_count"],
                                                    "end_received": regen2_stream["end_received"],
                                                    "error_received": regen2_stream["error_received"]})
        check("regen2_end", regen2_stream["end_received"] and not regen2_stream["error_received"], regen2_stream)
        msgs3 = get_messages(session_id)
        check("regen2_still_four_messages", len(msgs3) == 4, msgs3)
        ai2_after = [m for m in msgs3 if m["message_id"] == ai2_msg["message_id"]][0]
        first_after = [m for m in msgs3 if m["message_id"] == ai_msg["message_id"]][0]
        check("regen2_content_updated", ai2_after["content"].strip() == reply4.strip(), ai2_after)
        check("regen2_first_round_untouched", first_after["content"].strip() == reply2.strip(), first_after)
        log_delta2 = read_log_from(log_offset2)
        check("prompt2_keeps_prior_round_new_answer", reply2[:6] in log_delta2, "第二轮重新生成上下文缺少第一轮新回答")
        check("prompt2_excludes_old_second_reply", reply3 not in log_delta2, "第二轮重新生成上下文仍包含旧回答")

        # 5. 并发/连点：会话正在重新生成时再点一次，应 409
        set_mock_reply("__START_DELAY__ 延迟重新生成回答，用于测试并发拦截。")
        st, busy_first = post_regenerate(token, session_uuid, ai2_msg["message_id"])
        check("busy_first_http_200", st == 200 and (busy_first or {}).get("code") == 200, {"status": st, "body": busy_first})
        time.sleep(0.15)
        st2, busy_second = post_regenerate(token, session_uuid, ai2_msg["message_id"])
        add_step("busy_second_request", {"http": st2, "body": busy_second})
        check("busy_second_409", st2 == 409 and (busy_second or {}).get("code") == 409, {"http": st2, "body": busy_second})
        busy_stream = ws_collect_until_end(ws, timeout=30.0)
        check("busy_first_completes", busy_stream["end_received"] and not busy_stream["error_received"], busy_stream)
        msgs4 = get_messages(session_id)
        ai2_delayed = [m for m in msgs4 if m["message_id"] == ai2_msg["message_id"]][0]
        check("busy_first_content_saved", "延迟重新生成回答" in ai2_delayed["content"], ai2_delayed)

        # 6. 模型异常：旧回答保留
        before_error_content = ai2_delayed["content"]
        set_mock_reply("__ERROR__")
        st, err_resp = post_regenerate(token, session_uuid, ai2_msg["message_id"])
        check("error_req_http_200", st == 200 and (err_resp or {}).get("code") == 200, {"status": st, "body": err_resp})
        err_stream = ws_collect_until_end(ws)
        add_step("model_error_stream", {"frame_count": err_stream["frame_count"],
                                        "end_received": err_stream["end_received"],
                                        "error_received": err_stream["error_received"]})
        check("error_frame_received", err_stream["error_received"] and err_stream["end_received"], err_stream)
        msgs5 = get_messages(session_id)
        ai2_after_error = [m for m in msgs5 if m["message_id"] == ai2_msg["message_id"]][0]
        check("error_keeps_old_answer", ai2_after_error["content"] == before_error_content, ai2_after_error)

        # 7. 空回复：旧回答保留
        set_mock_reply("__EMPTY__")
        st, empty_resp = post_regenerate(token, session_uuid, ai2_msg["message_id"])
        check("empty_req_http_200", st == 200 and (empty_resp or {}).get("code") == 200, {"status": st, "body": empty_resp})
        empty_stream = ws_collect_until_end(ws)
        add_step("empty_stream", {"frame_count": empty_stream["frame_count"],
                                  "end_received": empty_stream["end_received"],
                                  "error_received": empty_stream["error_received"]})
        check("empty_end_received", empty_stream["end_received"], empty_stream)
        msgs6 = get_messages(session_id)
        ai2_after_empty = [m for m in msgs6 if m["message_id"] == ai2_msg["message_id"]][0]
        check("empty_keeps_old_answer", ai2_after_empty["content"] == before_error_content, ai2_after_empty)

        report["passed"] = True
        return 0
    except Exception as e:
        report["passed"] = False
        report["error"] = f"{type(e).__name__}: {e}"
        print(f"[ERROR] {report['error']}", flush=True)
        return 2
    finally:
        if ws is not None:
            try:
                ws.close()
            except Exception:
                pass
        # 清理测试会话
        try:
            for su in created_uuids:
                sid = get_session_id(su)
                if sid is not None:
                    db_exec(
                        f"DELETE FROM ai_chat_message WHERE user_id={USER_ID} AND session_id={sid};"
                        f"DELETE FROM ai_chat_session_system_prompt WHERE user_id={USER_ID} AND session_id={sid};"
                        f"DELETE FROM ai_chat_keyword WHERE user_id={USER_ID} AND session_id={sid};"
                        f"DELETE FROM ai_chat_session WHERE user_id={USER_ID} AND session_id={sid};"
                    )
            # 恢复原有会话状态/更新时间
            for su, info in baseline_status.items():
                db_exec(
                    f"UPDATE ai_chat_session SET status={info['status']}, update_time='{info['update_time']}' "
                    f"WHERE user_id={USER_ID} AND session_uuid='{su}';"
                )
            print(f"[CLEANUP] deleted_sessions={len(created_uuids)}, restored={len(baseline_status)}", flush=True)
        except Exception as e:
            print(f"[WARN] cleanup failed: {e}", flush=True)
        # 恢复 mock 回复文件
        try:
            if original_reply is not None:
                MOCK_REPLY_FILE.write_bytes(original_reply)
                print("[CLEANUP] mock-ai-reply.txt restored", flush=True)
        except Exception as e:
            print(f"[WARN] restore mock file failed: {e}", flush=True)
        RESULT_FILE.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        print("[RESULT_FILE]", str(RESULT_FILE), flush=True)


if __name__ == "__main__":
    sys.exit(main())