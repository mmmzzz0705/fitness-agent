"""调用 SpringBoot /internal/** 内部接口。"""
import httpx

from .config import settings


def _headers() -> dict:
    return {"X-Internal-Token": settings.internal_token}


def _unwrap(resp: httpx.Response):
    resp.raise_for_status()
    body = resp.json()
    if isinstance(body, dict) and body.get("code") not in (0, None):
        raise RuntimeError(body.get("message") or "internal api error")
    return body.get("data") if isinstance(body, dict) else body


def get(path: str, params: dict | None = None):
    with httpx.Client(base_url=settings.spring_base_url, headers=_headers(), timeout=20) as client:
        return _unwrap(client.get(path, params=params))


def post(path: str, json_body: dict):
    with httpx.Client(base_url=settings.spring_base_url, headers=_headers(), timeout=30) as client:
        return _unwrap(client.post(path, json=json_body))


def put(path: str, json_body: dict):
    with httpx.Client(base_url=settings.spring_base_url, headers=_headers(), timeout=30) as client:
        return _unwrap(client.put(path, json=json_body))
