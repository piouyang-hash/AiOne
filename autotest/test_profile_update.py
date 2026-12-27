#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""UserService 个人资料修改链路实测。

覆盖：资料查询、资料更新、边界值、越权、非法头像、合法头像上传、头像静态访问、旧头像接口。
仅使用 Python 标准库；测试前记录账号 1001 的原始资料，测试后恢复数据库和本轮新增文件。
"""

from __future__ import annotations

import os
import base64
import json
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

BACKEND_HOST = "127.0.0.1"
HTTP_BASE = "http://127.0.0.1:8080"
LOGIN_EMAIL = "1001001@qq.com"
LOGIN_PASSWORD = "123456"
APP_TYPE = "AI_CHAT"
USER_ID = 1001
OTHER_USER_ID = 2
MYSQL_CONTAINER = "mysql-piouyang-new"
DB_NAME = "ai_chat_application_db_test"
AVATAR_OLD_DIR = Path("D:/my-user-db/avatars")
AVATAR_NEW_DIR = Path("D:/SpringBoot/MonolithApp/user-avatar")
RESULT_FILE = Path(__file__).with_name("profile_update_test_result.json")
PNG_1X1 = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
)

_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def http_json(method: str, path: str, payload: dict | None = None, token: str | None = None,
              timeout: float = 15.0) -> tuple[int, dict | str]:
    url = path if path.startswith("http") else HTTP_BASE + path
    body = None
    headers = {"Accept": "application/json"}
    if payload is not None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with _OPENER.open(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            try:
                return resp.status, json.loads(raw) if raw.strip() else {}
            except Exception:
                return resp.status, raw
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, raw


def http_raw(method: str, path: str, token: str | None = None, timeout: float = 15.0) -> tuple[int, dict, bytes]:
    url = path if path.startswith("http") else HTTP_BASE + path
    headers = {"Accept": "*/*"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, headers=headers, method=method)
    try:
        with _OPENER.open(req, timeout=timeout) as resp:
            data = resp.read(2048)
            return resp.status, {k.lower(): v for k, v in resp.headers.items()}, data
    except urllib.error.HTTPError as e:
        data = e.read(2048)
        return e.code, {k.lower(): v for k, v in e.headers.items()}, data
    except Exception as e:
        return -1, {"error": repr(e)}, b""


def post_multipart(path: str, token: str, profile: dict, file_name: str | None = None,
                   file_bytes: bytes | None = None, file_content_type: str = "image/png",
                   timeout: float = 20.0) -> tuple[int, dict | str]:
    boundary = "----AiOneTestBoundary" + str(int(time.time() * 1000))
    parts: list[bytes] = []

    def add_part(disposition: str, content_type: str | None, data: bytes) -> None:
        lines = [f"--{boundary}".encode(), f"Content-Disposition: {disposition}".encode()]
        if content_type:
            lines.append(f"Content-Type: {content_type}".encode())
        lines.append(b"")
        parts.append(b"\r\n".join(lines) + b"\r\n" + data + b"\r\n")

    add_part('form-data; name="userProfile"; filename="userProfile.json"', "application/json",
             json.dumps(profile, ensure_ascii=False).encode("utf-8"))
    if file_bytes is not None:
        add_part(
            f'form-data; name="file"; filename="{file_name or "upload.png"}"',
            file_content_type,
            file_bytes,
        )
    parts.append(f"--{boundary}--\r\n".encode())
    body = b"".join(parts)
    headers = {
        "Accept": "application/json",
        "Content-Type": f"multipart/form-data; boundary={boundary}",
        "Authorization": "Bearer " + token,
    }
    req = urllib.request.Request(HTTP_BASE + path, data=body, headers=headers, method="POST")
    try:
        with _OPENER.open(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            try:
                return resp.status, json.loads(raw) if raw.strip() else {}
            except Exception:
                return resp.status, raw
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, raw


def mysql_query(sql: str) -> str:
    proc = subprocess.run(
        ["docker", "exec", "-i", MYSQL_CONTAINER, "mysql", "-uroot", "-p" + os.environ.get("MYSQL_ROOT_PASSWORD", ""),
         "--default-character-set=utf8mb4", "--batch", "--raw", "--skip-column-names", DB_NAME],
        input=("SET NAMES utf8mb4;\n" + sql + "\n").encode("utf-8"),
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=20,
    )
    if proc.returncode != 0:
        raise RuntimeError("mysql failed: " + proc.stderr.decode("utf-8", errors="replace"))
    return proc.stdout.decode("utf-8", errors="replace")


def db_profile_row(user_id: int = USER_ID) -> dict | None:
    out = mysql_query(
        "SELECT id, user_id, app_type, HEX(nickname), HEX(bio), IFNULL(HEX(avatar_url),'NULL') "
        f"FROM user_profile WHERE user_id={user_id} LIMIT 1;"
    ).strip()
    if not out:
        return None
    cols = out.split("\t")
    def dec(h: str) -> str | None:
        return None if h == "NULL" else bytes.fromhex(h).decode("utf-8", errors="replace")
    return {
        "id": int(cols[0]), "user_id": int(cols[1]), "app_type": int(cols[2]),
        "nickname": dec(cols[3]), "bio": dec(cols[4]), "avatar_url": dec(cols[5]),
        "nickname_hex": cols[3], "bio_hex": cols[4], "avatar_url_hex": cols[5],
    }


def avatar_files() -> dict[str, list[str]]:
    def names(d: Path) -> list[str]:
        return sorted(p.name for p in d.glob("*")) if d.exists() else []
    return {"old": names(AVATAR_OLD_DIR), "new": names(AVATAR_NEW_DIR)}


def summarize_resp(status: int, body: object) -> dict:
    if isinstance(body, dict):
        return {"http": status, "code": body.get("code"), "message": body.get("message") or body.get("msg"), "data": body.get("data")}
    return {"http": status, "raw": str(body)[:500]}


def main() -> int:
    result: dict[str, object] = {"started_at": time.strftime("%Y-%m-%d %H:%M:%S"), "steps": [], "restore": {}}
    steps: list[dict] = result["steps"]  # type: ignore[assignment]
    baseline = db_profile_row(USER_ID)
    other_baseline = db_profile_row(OTHER_USER_ID)
    files_before = avatar_files()
    result["baseline"] = baseline
    result["other_baseline"] = other_baseline
    result["files_before"] = files_before
    print("BASELINE", json.dumps(baseline, ensure_ascii=False), flush=True)
    created_files: list[Path] = []
    token: str | None = None

    def record(name: str, status: int, body: object, extra: dict | None = None) -> None:
        item = {"name": name, **summarize_resp(status, body)}
        if extra:
            item.update(extra)
        steps.append(item)
        print(f"[{name}] HTTP={item['http']} code={item.get('code')} msg={item.get('message')} data={item.get('data')} extra={extra}", flush=True)

    try:
        # 0. 登录
        st, login = http_json("POST", "/api/user/quick-login", {
            "email": LOGIN_EMAIL, "password": LOGIN_PASSWORD, "appType": APP_TYPE, "rememberMe": False,
        })
        token = (((login or {}).get("data") or {}).get("refreshTokenVO") or {}).get("accessToken") if isinstance(login, dict) else None
        record("login", st, {"code": 200 if token else None, "message": "登录成功" if token else "登录失败", "data": None} if token else login)
        if not token:
            return 1

        # 1. 查询当前资料
        st, body = http_json("GET", "/user-profile/api/profile", token=token)
        record("get_profile_baseline", st, body)

        # 2. 正常更新昵称和简介（无文件）
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "nickname": "资料测试昵称", "bio": "资料测试简介",
        })
        record("update_basic", st, body)
        after_basic = db_profile_row()
        record("db_after_basic", 0, {"code": 0, "message": "db", "data": after_basic})
        st, body = http_json("GET", "/user-profile/api/profile", token=token)
        record("get_profile_after_basic", st, body)

        # 3. bio 可以传空字符串清空
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "bio": "",
        })
        record("update_bio_empty", st, body)
        record("db_after_bio_empty", 0, {"code": 0, "message": "db", "data": db_profile_row()})

        # 4. 昵称传空字符串：期望不更新
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "nickname": "",
        })
        record("update_nickname_empty_string", st, body)
        record("db_after_nickname_empty", 0, {"code": 0, "message": "db", "data": db_profile_row()})

        # 5. 昵称传全空格：检查是否被当作有效昵称
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "nickname": "   ",
        })
        record("update_nickname_spaces", st, body)
        record("db_after_nickname_spaces", 0, {"code": 0, "message": "db", "data": db_profile_row()})

        # 先恢复成一个非空昵称，避免影响后面的头像用例
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "nickname": "资料测试昵称", "bio": "资料测试简介",
        })
        record("reset_before_avatar", st, body)

        # 6. 越权修改他人资料
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": OTHER_USER_ID, "nickname": "越权修改",
        })
        record("update_other_user_forbidden", st, body)
        record("db_other_after_forbidden", 0, {"code": 0, "message": "db", "data": db_profile_row(OTHER_USER_ID)})

        # 7. 缺少 userId
        st, body = post_multipart("/user-profile/api/update", token, {"nickname": "缺少ID"})
        record("update_missing_user_id", st, body)

        # 8. 上传合法 1x1 PNG 头像并同时更新资料
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "nickname": "头像测试昵称", "bio": "头像测试简介",
        }, file_name="profile_test.png", file_bytes=PNG_1X1, file_content_type="image/png")
        record("update_with_valid_png", st, body)
        avatar_url = ((body.get("data") or {}).get("avatarUrl") if isinstance(body, dict) else None)
        db_after_avatar = db_profile_row()
        record("db_after_valid_png", 0, {"code": 0, "message": "db", "data": db_after_avatar})
        files_after_upload = avatar_files()
        for key in ("old", "new"):
            for n in files_after_upload[key]:
                if n not in files_before[key] and n not in [p.name for p in created_files]:
                    created_files.append((AVATAR_OLD_DIR if key == "old" else AVATAR_NEW_DIR) / n)
        record("files_after_valid_png", 0, {"code": 0, "message": "files", "data": {
            "new_files_old_dir": [p.name for p in created_files if p.parent == AVATAR_OLD_DIR],
            "new_files_new_dir": [p.name for p in created_files if p.parent == AVATAR_NEW_DIR],
            "old_dir_total": len(files_after_upload["old"]),
            "new_dir_total": len(files_after_upload["new"]),
        }})

        # 9. 静态资源访问返回的 avatarUrl
        static_checks = []
        if isinstance(avatar_url, str) and avatar_url:
            for label, url_path in [("raw", avatar_url), ("quoted", urllib.parse.quote(avatar_url, safe="/:"))]:
                st, headers, data = http_raw("GET", url_path, timeout=10)
                static_checks.append({
                    "label": label, "path": url_path, "http": st,
                    "content_type": headers.get("content-type"),
                    "bytes": len(data), "body_head": data[:120].decode("utf-8", errors="replace"),
                })
        record("static_avatar_url_checks", 0, {"code": 0, "message": "static", "data": {"avatarUrl": avatar_url, "checks": static_checks}})

        # 10. 非法文件上传（文本伪装 png）应被拒绝
        st, body = post_multipart("/user-profile/api/update", token, {
            "userId": USER_ID, "nickname": "不应生效",
        }, file_name="fake.png", file_bytes=b"this is not an image", file_content_type="image/png")
        record("update_with_invalid_file", st, body)
        record("db_after_invalid_file", 0, {"code": 0, "message": "db", "data": db_profile_row()})

        # 11. 头像列表接口与旧头像按文件名接口
        st, body = http_json("GET", "/user-profile/api/avatars/list", token=token)
        list_summary = list(body.get("data") or []) if isinstance(body, dict) and isinstance(body.get("data"), list) else []
        record("avatar_list", st, {
            **(body if isinstance(body, dict) else {}),
            "data": {"count": len(list_summary), "all_absolute": all(isinstance(x, str) and (":\\" in x or ":/" in x) for x in list_summary), "sample": list_summary[:3]},
        })
        if list_summary:
            # list 返回的是绝对路径；按文档约定的纯文件名请求旧接口
            file_name_only = Path(str(list_summary[0]).replace("\\", "/")).name
            st, headers, data = http_raw("GET", "/user-profile/api/avatar?fileName=" + urllib.parse.quote(file_name_only), token=token)
            record("old_avatar_by_filename", st, {"code": st, "message": "raw", "data": {
                "fileName": file_name_only, "content_type": headers.get("content-type"),
                "bytes": len(data), "body_head": data[:200].decode("utf-8", errors="replace"),
            }})

        # 12. 改后 GET 查询
        st, body = http_json("GET", "/user-profile/api/profile", token=token)
        record("get_profile_final_before_restore", st, body)

    finally:
        # 清理本轮新增文件
        for p in created_files:
            try:
                if p.exists():
                    p.unlink()
                    result.setdefault("cleanup", []).append(f"deleted {p}")
            except Exception as e:
                result.setdefault("cleanup", []).append(f"delete failed {p}: {e}")

        # 恢复数据库原值（按 HEX 原样恢复，避免中文/历史编码变化）
        if baseline:
            if baseline["avatar_url_hex"] == "NULL":
                avatar_sql = "NULL"
            else:
                avatar_sql = f"UNHEX('{baseline['avatar_url_hex']}')"
            restore_sql = (
                f"UPDATE user_profile SET nickname=UNHEX('{baseline['nickname_hex']}'), "
                f"bio=UNHEX('{baseline['bio_hex']}'), avatar_url={avatar_sql} "
                f"WHERE id={baseline['id']} AND user_id={USER_ID};"
            )
            try:
                mysql_query(restore_sql)
                result["restore"]["profile"] = "ok"
                result["restore"]["after"] = db_profile_row(USER_ID)
                result["restore"]["other_equal_baseline"] = (db_profile_row(OTHER_USER_ID) == other_baseline)
                result["restore"]["files_after"] = avatar_files()
            except Exception as e:
                result["restore"]["error"] = repr(e)
        result["finished_at"] = time.strftime("%Y-%m-%d %H:%M:%S")
        RESULT_FILE.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
        print("RESTORE", json.dumps(result.get("restore"), ensure_ascii=False), flush=True)
        print("RESULT_FILE", str(RESULT_FILE), flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())