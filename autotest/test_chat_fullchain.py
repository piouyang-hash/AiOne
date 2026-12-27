#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
AiOneTest 聊天全链路自动测试（假 AI / MockChatModel）

验证链路：登录 -> WebSocket 绑定 -> 发送聊天消息 -> 接收流式分片 -> 结束帧。
重点统计：每个分片到达前端的毫秒时间戳、相邻分片间隔，确认切分后的消息是分时到达，而不是最后一把塞给前端。

依赖：仅 Python 标准库（urllib + socket 手写 WebSocket 客户端），无需 pip 安装。

默认行为：
1. 自动把 application.properties 的 llm.purposes.main 临时改成 mock；
2. 重启后端，等待 8080/8094 就绪；
3. 以测试账号 1001 登录、发消息、接收并校验 WebSocket 分片间隔；
4. 无论成功失败，最后都会恢复原来的模型配置并重启后端。

用法：
    python autotest/test_chat_fullchain.py
    python autotest/test_chat_fullchain.py --no-restart   # 后端已经是 mock 时只跑测试，不重启
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import re
import socket
import struct
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

BACKEND_HOST = "127.0.0.1"
HTTP_BASE = "http://127.0.0.1:8080"
WS_HOST = "127.0.0.1"
WS_PORT = 8094
WS_PATH = "/ws"
FRONTEND_URL = "http://127.0.0.1:5175/"
LOGIN_EMAIL = "1001001@qq.com"
LOGIN_PASSWORD = "123456"
DEFAULT_JAVA_HOME = r"C:\Users\Administrator\.jdks\openjdk-26.0.1"


# ---------------------------------------------------------------- HTTP
_OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def http_json(method: str, url: str, payload: dict | None = None,
              token: str | None = None, timeout: float = 10.0) -> tuple[int, dict]:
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
            return resp.status, json.loads(raw) if raw.strip() else {}
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        try:
            return e.code, json.loads(raw)
        except Exception:
            return e.code, {"raw": raw}


def check_frontend(timeout: float = 2.0) -> tuple[bool, str]:
    try:
        req = urllib.request.Request(FRONTEND_URL, method="GET")
        with _OPENER.open(req, timeout=timeout) as resp:
            return True, f"HTTP {resp.status}"
    except Exception as e:
        return False, str(e)


# ---------------------------------------------------------------- WebSocket 客户端（标准库）
class WebSocketClosed(Exception):
    pass


class SimpleWebSocket:
    def __init__(self, host: str, port: int, path: str = "/", timeout: float = 10.0):
        self.sock = socket.create_connection((host, port), timeout=timeout)
        key = base64.b64encode(os.urandom(16)).decode("ascii")
        request = (
            f"GET {path} HTTP/1.1\r\n"
            f"Host: {host}:{port}\r\n"
            "Upgrade: websocket\r\n"
            "Connection: Upgrade\r\n"
            f"Sec-WebSocket-Key: {key}\r\n"
            "Sec-WebSocket-Version: 13\r\n"
            "\r\n"
        )
        self.sock.sendall(request.encode("ascii"))
        buf = b""
        while b"\r\n\r\n" not in buf:
            chunk = self.sock.recv(4096)
            if not chunk:
                raise ConnectionError("WebSocket 握手时连接被关闭")
            buf += chunk
        head, extra = buf.split(b"\r\n\r\n", 1)
        status_line = head.split(b"\r\n", 1)[0].decode("latin-1", errors="replace")
        if " 101 " not in status_line:
            raise ConnectionError(f"WebSocket 握手失败: {status_line}")
        self._buf = bytearray(extra)

    def _read_exact(self, n: int) -> bytes:
        while len(self._buf) < n:
            chunk = self.sock.recv(max(4096, n - len(self._buf)))
            if not chunk:
                raise WebSocketClosed("WebSocket 连接已关闭")
            self._buf.extend(chunk)
        out = bytes(self._buf[:n])
        del self._buf[:n]
        return out

    def _send_frame(self, opcode: int, payload: bytes) -> None:
        mask = os.urandom(4)
        header = bytearray([0x80 | opcode])
        length = len(payload)
        if length < 126:
            header.append(0x80 | length)
        elif length <= 0xFFFF:
            header.append(0x80 | 126)
            header.extend(struct.pack("!H", length))
        else:
            header.append(0x80 | 127)
            header.extend(struct.pack("!Q", length))
        masked = bytes(b ^ mask[i % 4] for i, b in enumerate(payload))
        self.sock.sendall(bytes(header) + mask + masked)

    def send_text(self, text: str) -> None:
        self._send_frame(0x1, text.encode("utf-8"))

    def recv_text(self, timeout: float) -> str:
        """读取一条完整文本消息；超时抛出 socket.timeout。"""
        self.sock.settimeout(timeout)
        fragments: list[bytes] = []
        while True:
            b0, b1 = self._read_exact(2)
            fin = bool(b0 & 0x80)
            opcode = b0 & 0x0F
            masked = bool(b1 & 0x80)
            length = b1 & 0x7F
            if length == 126:
                length = struct.unpack("!H", self._read_exact(2))[0]
            elif length == 127:
                length = struct.unpack("!Q", self._read_exact(8))[0]
            mask_key = self._read_exact(4) if masked else None
            payload = self._read_exact(length)
            if mask_key:
                payload = bytes(b ^ mask_key[i % 4] for i, b in enumerate(payload))

            if opcode == 0x9:  # ping -> pong
                self._send_frame(0xA, payload)
                continue
            if opcode == 0x8:
                raise WebSocketClosed("服务端发送了 close 帧")
            if opcode in (0x0, 0x1, 0x2):
                fragments.append(payload)
                if fin:
                    return b"".join(fragments).decode("utf-8", errors="replace")

    def close(self) -> None:
        try:
            self._send_frame(0x8, b"")
        except Exception:
            pass
        try:
            self.sock.close()
        except Exception:
            pass


# ---------------------------------------------------------------- 后端配置与重启
def project_root() -> Path:
    return Path(__file__).resolve().parent.parent


def properties_path(root: Path) -> Path:
    return root / "src" / "main" / "resources" / "application.properties"


def set_main_model_bytes(root: Path, model: str) -> bytes:
    """把 llm.purposes.main 改成 model，返回修改前的完整文件字节，便于无损恢复。"""
    path = properties_path(root)
    original = path.read_bytes()
    pattern = re.compile(rb"(?m)^(llm\.purposes\.main=)([^\r\n]*)")
    match = pattern.search(original)
    if not match:
        raise RuntimeError(f"在 {path} 中找不到 llm.purposes.main 配置")
    updated = original[:match.start(2)] + model.encode("ascii") + original[match.end(2):]
    path.write_bytes(updated)
    return original


def restore_properties(root: Path, original: bytes) -> None:
    properties_path(root).write_bytes(original)


def port_open(host: str, port: int, timeout: float = 0.5) -> bool:
    try:
        with socket.create_connection((host, port), timeout=timeout):
            return True
    except OSError:
        return False


def wait_port_closed(host: str, port: int, timeout: float = 15.0) -> None:
    deadline = time.time() + timeout
    while time.time() < deadline:
        if not port_open(host, port, 0.3):
            return
        time.sleep(0.3)
    raise TimeoutError(f"端口 {port} 在 {timeout}s 内没有释放")


def stop_backend(root: Path) -> None:
    pid_file = root / "backend-run.pid"
    if pid_file.exists():
        try:
            pid = int(pid_file.read_text(encoding="utf-8").strip())
        except ValueError:
            pid = None
        if pid:
            if os.name == "nt":
                subprocess.run(["taskkill", "/PID", str(pid), "/T", "/F"],
                               stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            else:
                try:
                    os.kill(pid, 15)
                except OSError:
                    pass
            time.sleep(1.0)
    if os.name == "nt":
        # 兜底：防止 pid 文件过期导致旧进程残留占用 8080
        if port_open(BACKEND_HOST, 8080, 0.3):
            subprocess.run(
                ["powershell", "-NoProfile", "-Command",
                 "Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | "
                 "Where-Object { $_.LocalPort -in 8080,8094 } | "
                 "Select-Object -ExpandProperty OwningProcess -Unique | "
                 "ForEach-Object { taskkill /PID $_ /T /F }"],
                stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            time.sleep(1.0)
    try:
        wait_port_closed(BACKEND_HOST, 8080, 15.0)
    except TimeoutError:
        raise


def start_backend(root: Path, timeout: float = 180.0) -> None:
    log_path = root / "backend-run.log"
    err_path = root / "backend-run.err.log"
    env = os.environ.copy()
    if not env.get("JAVA_HOME"):
        if Path(DEFAULT_JAVA_HOME).exists():
            env["JAVA_HOME"] = DEFAULT_JAVA_HOME
        else:
            raise RuntimeError("未找到 JAVA_HOME，无法启动后端")
    mvnw = root / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    if not mvnw.exists():
        raise RuntimeError(f"找不到 Maven Wrapper: {mvnw}")

    out_f = open(log_path, "wb")
    err_f = open(err_path, "wb")
    creationflags = getattr(subprocess, "CREATE_NO_WINDOW", 0) if os.name == "nt" else 0
    if os.name == "nt":
        command = ["cmd", "/c", str(mvnw), "spring-boot:run"]
    else:
        command = [str(mvnw), "spring-boot:run"]
    proc = subprocess.Popen(command, cwd=str(root), env=env, stdout=out_f, stderr=err_f,
                            creationflags=creationflags)
    (root / "backend-run.pid").write_text(str(proc.pid), encoding="utf-8")

    deadline = time.time() + timeout
    last_err = ""
    while time.time() < deadline:
        time.sleep(1.0)
        if proc.poll() is not None:
            last_err = f"后端进程提前退出，exit={proc.returncode}"
            break
        if log_path.exists():
            text = log_path.read_text(encoding="utf-8", errors="replace")
            if "Started AiOneApplication" in text and port_open(BACKEND_HOST, 8080, 0.5):
                return
        if err_path.exists():
            err = err_path.read_text(encoding="utf-8", errors="replace").strip()
            if err:
                last_err = err[-500:]
    try:
        proc.kill()
    except Exception:
        pass
    raise RuntimeError(f"后端启动失败或超时（{timeout}s）: {last_err}")


def restart_backend_with_model(root: Path, model: str) -> bytes:
    stop_backend(root)
    original = set_main_model_bytes(root, model)
    try:
        print(f"[BACKEND] 已切换 llm.purposes.main={model}，正在重启后端...", flush=True)
        start_backend(root)
    except Exception:
        restore_properties(root, original)
        raise
    print("[BACKEND] 后端已就绪（8080 / 8094）", flush=True)
    return original


# ---------------------------------------------------------------- 流式测试主体
def extract_content(message: dict) -> str:
    content = message.get("content")
    if isinstance(content, str):
        return content
    if isinstance(content, dict):
        text = content.get("aiReplyContent")
        return text if isinstance(text, str) else ""
    return ""


def run_stream_test(message_text: str, timeout: float, min_interval_ms: float) -> bool:
    print("\n[TEST] 1. 登录测试账号 1001 ...", flush=True)
    status, login = http_json("POST", f"{HTTP_BASE}/api/user/quick-login", {
        "email": LOGIN_EMAIL, "password": LOGIN_PASSWORD,
        "appType": "AI_CHAT", "rememberMe": False,
    })
    token = (((login or {}).get("data") or {}).get("refreshTokenVO") or {}).get("accessToken")
    if status != 200 or not token:
        print(f"[FAIL] 登录失败 status={status} body={login}", flush=True)
        return False
    print("[PASS] 登录成功", flush=True)

    print("[TEST] 2. 建立 WebSocket 并绑定 AI_CHAT ...", flush=True)
    ws = SimpleWebSocket(WS_HOST, WS_PORT, WS_PATH)
    ws.send_text(f"bind|{token}|AI_CHAT")
    time.sleep(0.35)  # 等绑定完成
    print("[PASS] WebSocket 已连接并发送 bind", flush=True)

    session_uuid = str(uuid.uuid4())
    frames: list[dict] = []
    print("[TEST] 3. 发送消息并记录分片到达时间 ...", flush=True)
    t_send = time.perf_counter()
    status, send_resp = http_json("POST", f"{HTTP_BASE}/ai/chat/send", {
        "sessionUuid": session_uuid,
        "message": message_text,
        "roleId": 1,
        "userSendTimestamp": int(time.time() * 1000),
    }, token=token)
    t_http = time.perf_counter()
    if status != 200 or send_resp.get("code") != 200:
        print(f"[FAIL] 发送消息失败 status={status} body={send_resp}", flush=True)
        ws.close()
        return False
    print(f"[PASS] /ai/chat/send 返回耗时 {(t_http - t_send) * 1000:.1f}ms | {send_resp.get('data')}", flush=True)

    deadline = time.time() + timeout
    end_received = False
    while time.time() < deadline:
        remaining = max(0.1, deadline - time.time())
        try:
            raw = ws.recv_text(timeout=min(remaining, 2.0))
        except socket.timeout:
            continue
        except WebSocketClosed as e:
            print(f"[FAIL] WebSocket 提前关闭: {e}", flush=True)
            break
        try:
            obj = json.loads(raw)
        except json.JSONDecodeError:
            continue  # 绑定回执等非 JSON 文本
        if obj.get("msgType") != "AI_PUSH":
            continue

        msg = obj.get("message") or {}
        arrived = time.perf_counter()
        rel_ms = (arrived - t_send) * 1000.0
        is_end = bool(msg.get("isEnd"))
        is_error = bool(msg.get("isError"))
        is_first = bool(msg.get("isFirst"))
        text = "" if (is_end or is_error) else extract_content(msg)
        prev_ms = frames[-1]["rel_ms"] if frames else None
        delta_ms = (rel_ms - prev_ms) if prev_ms is not None else None
        frames.append({
            "rel_ms": rel_ms, "delta_ms": delta_ms,
            "is_first": is_first, "is_end": is_end, "is_error": is_error,
            "text": text,
        })
        if is_end:
            end_received = True
            break

    ws.close()

    content_frames = [f for f in frames if not f["is_end"] and not f["is_error"] and f["text"]]
    print("\n================ 流式分片到达时间 ================")
    for i, f in enumerate(frames, 1):
        delta = "" if f["delta_ms"] is None else f"+{f['delta_ms']:.1f}ms"
        kind = "END" if f["is_end"] else ("ERROR" if f["is_error"] else "CONTENT")
        preview = f["text"].replace("\n", "\\n")
        if len(preview) > 60:
            preview = preview[:60] + "..."
        print(f"{i:>2}. {f['rel_ms']:>8.1f}ms  Δ={delta:>9}  {kind:<7} len={len(f['text']):>3}  {preview}")

    print("\n================ 校验结果 ================")
    errors = [f for f in frames if f["is_error"]]
    intervals = [
        (content_frames[i]["rel_ms"] - content_frames[i - 1]["rel_ms"])
        for i in range(1, len(content_frames))
    ]
    total_chars = sum(len(f["text"]) for f in content_frames)
    first_content_ms = content_frames[0]["rel_ms"] if content_frames else None
    end_ms = frames[-1]["rel_ms"] if frames and frames[-1]["is_end"] else None

    checks = {
        "收到结束帧": end_received,
        "无错误帧": len(errors) == 0,
        "内容分片 >= 2（确实切分）": len(content_frames) >= 2,
        "总字符数 > 0": total_chars > 0,
        "首片早于结束帧": first_content_ms is not None and end_ms is not None and first_content_ms < end_ms,
        "相邻内容分片均有时间间隔": bool(intervals) and all(v > min_interval_ms for v in intervals),
    }

    print(f"内容分片数: {len(content_frames)}，总字符数: {total_chars}")
    print(f"首片到达: {first_content_ms:.1f}ms，结束帧到达: {end_ms if end_ms is not None else '无'}ms")
    if intervals:
        print(f"相邻内容分片间隔: min={min(intervals):.1f}ms, avg={sum(intervals)/len(intervals):.1f}ms, max={max(intervals):.1f}ms")
    else:
        print("相邻内容分片间隔: 无（内容分片不足 2 个）")

    all_pass = True
    for name, ok in checks.items():
        print(f"[{'PASS' if ok else 'FAIL'}] {name}")
        all_pass = all_pass and ok
    # 额外展示时间线，方便直接复制排查
    print("\n判定:", "PASS" if all_pass else "FAIL")
    return all_pass


def main() -> int:
    parser = argparse.ArgumentParser(description="AiOneTest 假 AI 聊天全链路自动测试")
    parser.add_argument("--no-restart", action="store_true",
                        help="不切换配置/不重启后端，直接测试当前已运行的后端（需自行保证 main=mock）")
    parser.add_argument("--message", default="假AI全链路自动测试", help="测试发送的消息内容")
    parser.add_argument("--timeout", type=float, default=20.0, help="等待流式结束的最长秒数")
    parser.add_argument("--min-interval-ms", type=float, default=1.0,
                        help="相邻内容分片最小间隔毫秒（默认 1ms）")
    args = parser.parse_args()

    root = project_root()
    print(f"[INFO] 项目目录: {root}")

    frontend_ok, frontend_detail = check_frontend()
    print(f"[INFO] 前端 5175: {'可达' if frontend_ok else '不可达'}（{frontend_detail}）")

    original_props: bytes | None = None
    if not args.no_restart:
        original_props = restart_backend_with_model(root, "mock")

    try:
        passed = run_stream_test(args.message, args.timeout, args.min_interval_ms)
        return 0 if passed else 1
    except Exception as e:
        print(f"[FAIL] 测试异常: {type(e).__name__}: {e}", flush=True)
        return 2
    finally:
        if original_props is not None:
            print("\n[BACKEND] 恢复原 llm.purposes.main 配置并重启后端...", flush=True)
            try:
                stop_backend(root)
                restore_properties(root, original_props)
                start_backend(root)
                print("[BACKEND] 已恢复并重启完成", flush=True)
            except Exception as e:
                print(f"[WARN] 恢复后端失败，请手动检查: {e}", flush=True)


if __name__ == "__main__":
    sys.exit(main())