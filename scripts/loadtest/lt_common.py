"""压测脚本公共工具：HTTP 调用、账号注册/登录、MySQL/Redis 访问、数据文件读写。

仅依赖 agent-python 虚拟环境已安装的 httpx / pymysql；Redis 用内置极简 RESP 客户端读取校验用的 key。
"""
import json
import os
import socket
import time
from decimal import Decimal

import httpx
import pymysql

ROOT = os.path.dirname(os.path.abspath(__file__))
DATA_DIR = os.path.join(ROOT, "data")

DEFAULT_BASE = os.environ.get("BASE_URL", "http://localhost:8080")
PASSWORD = "LoadTest123"


def api_url(base, path):
    return base.rstrip("/") + "/api/v1" + path


def call(client, base, method, path, token=None, **kw):
    headers = kw.pop("headers", {})
    if token:
        headers["Authorization"] = f"Bearer {token}"
    r = client.request(method, api_url(base, path), headers=headers, **kw)
    try:
        body = r.json()
    except Exception:
        body = {"raw": r.text}
    return r.status_code, body


def ok(client, base, method, path, token=None, **kw):
    status, body = call(client, base, method, path, token, **kw)
    if status != 200 or body.get("code") != 0:
        raise AssertionError(f"{method} {path} -> HTTP {status} {body}")
    return body.get("data")


def login_or_register(client, base, username, password=PASSWORD):
    status, body = call(client, base, "POST", "/auth/register",
                        json={"username": username, "password": password, "nickname": username})
    if status != 200 or body.get("code") != 0:
        status, body = call(client, base, "POST", "/auth/login",
                            json={"username": username, "password": password})
    if status != 200 or body.get("code") != 0:
        raise AssertionError(f"login/register failed for {username}: HTTP {status} {body}")
    return body["data"]["token"], body["data"]["user"]


def mysql_conn():
    return pymysql.connect(
        host=os.environ.get("MYSQL_HOST", "127.0.0.1"),
        port=int(os.environ.get("MYSQL_PORT", "3307")),
        user=os.environ.get("MYSQL_USER", "root"),
        password=os.environ.get("MYSQL_PASSWORD", "root123"),
        database=os.environ.get("MYSQL_DB", "fitness"),
        charset="utf8mb4",
        autocommit=True,
    )


class RedisClient:
    """极简 RESP 客户端：压测校验只读 GET / HLEN，避免额外引入 redis-py 依赖。"""

    def __init__(self, host=None, port=None, timeout=5):
        self.host = host or os.environ.get("REDIS_HOST", "127.0.0.1")
        self.port = int(port or os.environ.get("REDIS_PORT", "6380"))
        self.timeout = timeout
        self.sock = None

    def _connect(self):
        if self.sock is None:
            self.sock = socket.create_connection((self.host, self.port), self.timeout)

    def close(self):
        if self.sock:
            self.sock.close()
            self.sock = None

    def _read_exact(self, n):
        buf = b""
        while len(buf) < n:
            chunk = self.sock.recv(n - len(buf))
            if not chunk:
                raise ConnectionError("redis connection closed")
            buf += chunk
        return buf

    def _read_line(self):
        buf = b""
        while not buf.endswith(b"\r\n"):
            chunk = self.sock.recv(1)
            if not chunk:
                raise ConnectionError("redis connection closed")
            buf += chunk
        return buf[:-2]

    def _read_reply(self):
        line = self._read_line()
        prefix, rest = line[:1], line[1:]
        if prefix == b"+":
            return rest.decode()
        if prefix == b"-":
            raise RuntimeError("redis error: " + rest.decode(errors="ignore"))
        if prefix == b":":
            return int(rest)
        if prefix == b"$":
            n = int(rest)
            if n == -1:
                return None
            return self._read_exact(n + 2)[:n].decode()
        if prefix == b"*":
            n = int(rest)
            if n == -1:
                return None
            return [self._read_reply() for _ in range(n)]
        raise RuntimeError("unknown redis reply: " + repr(line))

    def cmd(self, *args):
        self._connect()
        payload = b"*%d\r\n" % len(args)
        for a in args:
            b = str(a).encode()
            payload += b"$%d\r\n%s\r\n" % (len(b), b)
        self.sock.sendall(payload)
        return self._read_reply()

    def get(self, key):
        return self.cmd("GET", key)

    def hlen(self, key):
        return self.cmd("HLEN", key)


def d(v):
    return Decimal(str(v)).quantize(Decimal("0.01"))


def ensure_data_dir():
    os.makedirs(DATA_DIR, exist_ok=True)
    return DATA_DIR


def write_json(path, obj):
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)


def read_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def percentile(values, p):
    if not values:
        return 0.0
    ordered = sorted(values)
    k = max(0, min(len(ordered) - 1, int(round((p / 100.0) * (len(ordered) - 1)))))
    return float(ordered[k])


def wait_until(fn, timeout=30, interval=1.0):
    """轮询直到 fn() 返回真值或超时，返回最后一次结果。"""
    deadline = time.time() + timeout
    last = None
    while time.time() < deadline:
        last = fn()
        if last:
            return last
        time.sleep(interval)
    return last
