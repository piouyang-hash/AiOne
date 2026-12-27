#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
假 AI（mock）验证会话创建 / 登录后空白状态 / 系统会话查询 / 历史会话激活逻辑。

只操作测试账号 1001001@qq.com（userId=1001），测试结束会：
1. 删除测试期间新建的会话及其消息/提示词/关键词；
2. 恢复原有会话的 status/update_time；
3. 恢复 llm.purposes.main 配置并重启后端。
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
    http_json, project_root, restart_backend_with_model,
    restore_properties, start_backend, stop_backend,
)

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


def snapshot_sessions() -> dict[str, dict]:
    rows = db_query(
        "SELECT session_uuid, session_id, status, is_system_session, update_time "
        f"FROM ai_chat_session WHERE user_id={USER_ID} ORDER BY create_time"
    )
    result = {}
    for r in rows:
        result[r[0]] = {
            "session_id": int(r[1]), "status": int(r[2]),
            "is_system": int(r[3]), "update_time": r[4],
        }
    return result


def snapshot_by_uuid(session_uuid: str) -> dict | None:
    rows = db_query(
        "SELECT session_uuid, session_id, status, is_system_session, chat_title, "
        "IFNULL(last_message_content,'') FROM ai_chat_session "
        f"WHERE user_id={USER_ID} AND session_uuid='{session_uuid}'"
    )
    if not rows:
        return None
    r = rows[0]
    return {
        "uuid": r[0], "session_id": int(r[1]), "status": int(r[2]),
        "is_system": int(r[3]), "title": r[4], "last": r[5],
    }


def user_sessions() -> list[dict]:
    rows = db_query(
        "SELECT session_uuid, session_id, status, is_system_session, chat_title "
        f"FROM ai_chat_session WHERE user_id={USER_ID} ORDER BY create_time"
    )
    return [
        {"uuid": r[0], "session_id": int(r[1]), "status": int(r[2]),
         "is_system": int(r[3]), "title": r[4]}
        for r in rows
    ]


def active_sessions() -> list[dict]:
    return [s for s in user_sessions() if s["status"] == 1]


def system_sessions() -> list[dict]:
    return [s for s in user_sessions() if s["is_system"] == 1]


def send_and_wait(ws: SimpleWebSocket, token: str, session_uuid: str, text: str, timeout: float = 20.0) -> dict:
    status, resp = http_json("POST", f"{HTTP_BASE}/ai/chat/send", {
        "sessionUuid": session_uuid,
        "message": text,
        "roleId": 1,
        "userSendTimestamp": int(time.time() * 1000),
    }, token=token, timeout=15.0)
    result = {"send_status": status, "send_code": resp.get("code"), "end": False,
              "error": False, "frames": 0}
    if status != 200 or resp.get("code") != 200:
        result["send_body"] = resp
        return result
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
        result["frames"] += 1
        if msg.get("isError"):
            result["error"] = True
        if msg.get("isEnd"):
            result["end"] = True
            break
    return result


def main() -> int:
    root = project_root()
    original_props = None
    baseline = snapshot_sessions()
    created_uuids: list[str] = []
    report: dict = {"baseline_count": len(baseline)}
    ws = None

    print(f"[INFO] 基线会话数={len(baseline)}, 基线活跃={[k for k,v in baseline.items() if v['status']==1]}, 基线系统会话={[k for k,v in baseline.items() if v['is_system']==1]}")
    try:
        original_props = restart_backend_with_model(root, "mock")

        status, login = http_json("POST", f"{HTTP_BASE}/api/user/quick-login", {
            "email": LOGIN_EMAIL, "password": LOGIN_PASSWORD,
            "appType": "AI_CHAT", "rememberMe": False,
        })
        token = (((login or {}).get("data") or {}).get("refreshTokenVO") or {}).get("accessToken")
        assert status == 200 and token, f"登录失败: {status} {login}"

        ws = SimpleWebSocket(WS_HOST, WS_PORT, WS_PATH)
        ws.send_text(f"bind|{token}|AI_CHAT")
        time.sleep(0.35)

        # 0. 登录后进入空白页：清空活跃状态，不创建任何会话
        total_before = len(user_sessions())
        st, clear0 = http_json("POST", f"{HTTP_BASE}/ai/chat/session/active/clear", token=token)
        total_after = len(user_sessions())
        report["step0_login_clear_active"] = {
            "http": st, "code": (clear0 or {}).get("code"),
            "data": (clear0 or {}).get("data"),
            "total_before": total_before, "total_after": total_after,
            "active_count": len(active_sessions()),
            "system_count": len(system_sessions()),
            "returned_session": False,
        }
        print("[STEP0]", json.dumps(report["step0_login_clear_active"], ensure_ascii=False))

        # 1. GET /system 是纯查询：返回已有系统会话，不激活、不创建
        sys_before = system_sessions()
        st, sys0 = http_json("GET", f"{HTTP_BASE}/ai/chat/session/system", token=token)
        sys0_uuid = ((sys0 or {}).get("data") or {}).get("sessionUuid")
        s_sys0 = snapshot_by_uuid(sys0_uuid) if sys0_uuid else None
        report["step1_get_system_is_query"] = {
            "http": st, "code": (sys0 or {}).get("code"),
            "returned_uuid": sys0_uuid,
            "matches_existing_system": sys0_uuid in {x["uuid"] for x in sys_before},
            "returned_status": s_sys0["status"] if s_sys0 else None,
            "active_count": len(active_sessions()),
            "system_count": len(system_sessions()),
        }
        print("[STEP1]", json.dumps(report["step1_get_system_is_query"], ensure_ascii=False))

        # 2. 空白页第一条消息创建新对话 A：A 成为唯一活跃会话
        u1 = str(uuid.uuid4())
        res1 = send_and_wait(ws, token, u1, "测试空白页创建会话A")
        created_uuids.append(u1)
        s1 = snapshot_by_uuid(u1)
        old_system_now = snapshot_by_uuid(sys0_uuid) if sys0_uuid else None
        report["step2_send_creates_A"] = {
            "send": res1,
            "new_session": s1,
            "old_system_status_after": old_system_now["status"] if old_system_now else None,
            "active_uuids": [x["uuid"] for x in active_sessions()],
            "active_count": len(active_sessions()),
            "system_session_count": len(system_sessions()),
        }
        print("[STEP2]", json.dumps(report["step2_send_creates_A"], ensure_ascii=False))

        # 3. A 激活时调用 /system：仍只返回原系统会话，A 保持活跃
        st, sys1 = http_json("GET", f"{HTTP_BASE}/ai/chat/session/system", token=token)
        sys1_uuid = ((sys1 or {}).get("data") or {}).get("sessionUuid")
        s1_after_system = snapshot_by_uuid(u1)
        report["step3_get_system_does_not_switch"] = {
            "http": st, "code": (sys1 or {}).get("code"),
            "returned_uuid": sys1_uuid,
            "returned_is_same_system": sys1_uuid == sys0_uuid,
            "A_status_after": s1_after_system["status"] if s1_after_system else None,
            "active_count": len(active_sessions()),
            "system_session_count": len(system_sessions()),
        }
        print("[STEP3]", json.dumps(report["step3_get_system_does_not_switch"], ensure_ascii=False))

        # 4. 模拟下一次登录：清空活跃状态，A 关闭，不创建系统会话
        st, clear1 = http_json("POST", f"{HTTP_BASE}/ai/chat/session/active/clear", token=token)
        s1_after_clear = snapshot_by_uuid(u1)
        report["step4_next_login_clear"] = {
            "http": st, "code": (clear1 or {}).get("code"),
            "A_status_after": s1_after_clear["status"] if s1_after_clear else None,
            "active_count": len(active_sessions()),
            "system_session_count": len(system_sessions()),
            "total_count": len(user_sessions()),
        }
        print("[STEP4]", json.dumps(report["step4_next_login_clear"], ensure_ascii=False))

        # 5. 再次发送第一条消息创建新对话 B：B 活跃，A 仍关闭
        u2 = str(uuid.uuid4())
        res2 = send_and_wait(ws, token, u2, "测试下次登录再创建会话B")
        created_uuids.append(u2)
        s2 = snapshot_by_uuid(u2)
        s1_after_b = snapshot_by_uuid(u1)
        report["step5_send_creates_B"] = {
            "send": res2,
            "B_status": s2["status"] if s2 else None,
            "A_status_after_B": s1_after_b["status"] if s1_after_b else None,
            "active_count": len(active_sessions()),
            "active_uuids": [x["uuid"] for x in active_sessions()],
            "system_session_count": len(system_sessions()),
        }
        print("[STEP5]", json.dumps(report["step5_send_creates_B"], ensure_ascii=False))

        # 6. 点击历史会话 A：显式 activate，A 活跃，B 关闭，系统会话不增加
        st, act_a = http_json("POST", f"{HTTP_BASE}/ai/chat/session/{u1}/activate", token=token)
        s1_back = snapshot_by_uuid(u1)
        s2_back = snapshot_by_uuid(u2)
        report["step6_enter_history_A"] = {
            "http": st, "code": (act_a or {}).get("code"),
            "A_status": s1_back["status"] if s1_back else None,
            "B_status_after": s2_back["status"] if s2_back else None,
            "active_count": len(active_sessions()),
            "system_session_count": len(system_sessions()),
        }
        print("[STEP6]", json.dumps(report["step6_enter_history_A"], ensure_ascii=False))

        # 7. 显式进入系统会话“萌芽”：系统会话活跃，A 关闭，仍然只有一条系统会话
        st, act_sys = http_json("POST", f"{HTTP_BASE}/ai/chat/session/{sys0_uuid}/activate", token=token)
        s_sys1 = snapshot_by_uuid(sys0_uuid)
        s1_after_sys = snapshot_by_uuid(u1)
        report["step7_enter_system_history"] = {
            "http": st, "code": (act_sys or {}).get("code"),
            "system_status": s_sys1["status"] if s_sys1 else None,
            "A_status_after": s1_after_sys["status"] if s1_after_sys else None,
            "active_count": len(active_sessions()),
            "system_session_count": len(system_sessions()),
        }
        print("[STEP7]", json.dumps(report["step7_enter_system_history"], ensure_ascii=False))

        print("\n==== SUMMARY ====")
        print(json.dumps(report, ensure_ascii=False, indent=2))
        out_path = root / "autotest" / "session_activation_test_result.json"
        out_path.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        return 0
    except Exception as e:
        print(f"[ERROR] {type(e).__name__}: {e}")
        return 2
    finally:
        if ws is not None:
            try:
                ws.close()
            except Exception:
                pass
        try:
            for su in created_uuids:
                rows = db_query(f"SELECT session_id FROM ai_chat_session WHERE user_id={USER_ID} AND session_uuid='{su}'")
                for r in rows:
                    sid = int(r[0])
                    db_exec(
                        f"DELETE FROM ai_chat_message WHERE user_id={USER_ID} AND session_id={sid};"
                        f"DELETE FROM ai_chat_session_system_prompt WHERE user_id={USER_ID} AND session_id={sid};"
                        f"DELETE FROM ai_chat_keyword WHERE user_id={USER_ID} AND session_id={sid};"
                        f"DELETE FROM ai_chat_session WHERE user_id={USER_ID} AND session_id={sid};"
                    )
            for su, info in baseline.items():
                db_exec(
                    f"UPDATE ai_chat_session SET status={info['status']}, update_time='{info['update_time']}' "
                    f"WHERE user_id={USER_ID} AND session_uuid='{su}';"
                )
            print(f"[CLEANUP] deleted_new_sessions={len(created_uuids)}, restored_baseline={len(baseline)}")
        except Exception as e:
            print(f"[WARN] cleanup failed: {e}")

        if original_props is not None:
            try:
                stop_backend(root)
                restore_properties(root, original_props)
                start_backend(root)
                print("[BACKEND] restored original config and restarted")
            except Exception as e:
                print(f"[WARN] restore backend failed: {e}")


if __name__ == "__main__":
    sys.exit(main())