#!/usr/bin/env python3
"""併發下單壓測：N 個買家同時搶同一件二手商品，證明不超賣。

純 Python 標準函式庫（urllib + ThreadPoolExecutor + Barrier），
不需安裝任何套件，本機與 CI 都能直接跑。

流程：
  1. 等 gateway 就緒（GET /api/products）
  2. 註冊 1 位賣家並上架 1 件商品（每次執行用唯一帳號，可重跑）
  3. 註冊 N 位買家（預設 100）
  4. N 個執行緒以 Barrier 同步，同時 POST /api/orders/{productId}
  5. 統計成功（202）/ 被拒（409）/ 其他錯誤與耗時（p50/p95/max）
  6. 等 Kafka 非同步建單完成，查賣家已售訂單，斷言該商品訂單恰好 1 筆

斷言（任一不成立 exit 1）：
  - 成功恰好 1 筆，其餘 N-1 筆全被拒（409），無其他錯誤
  - 最終訂單數恰好 1，且買家就是那位成功者

用法：
  docker compose up --build -d   # 先起全棧
  python3 load-test/concurrent_purchase.py
  python3 load-test/concurrent_purchase.py --buyers 100 --base-url http://localhost:8080
"""
import argparse
import json
import os
import statistics
import sys
import threading
import time
import urllib.error
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor

PASSWORD = "loadtest1234"


def request(base, method, path, token=None, body=None, headers=None, timeout=30):
    url = base + path
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    if data is not None:
        req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    for k, v in (headers or {}).items():
        req.add_header(k, v)
    started = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            payload = resp.read().decode()
            return resp.status, json.loads(payload) if payload else {}, time.perf_counter() - started
    except urllib.error.HTTPError as e:
        payload = e.read().decode()
        try:
            parsed = json.loads(payload) if payload else {}
        except json.JSONDecodeError:
            parsed = {"raw": payload}
        return e.code, parsed, time.perf_counter() - started


def wait_ready(base, deadline_s=300):
    deadline = time.time() + deadline_s
    while time.time() < deadline:
        try:
            status, _, _ = request(base, "GET", "/api/products?size=1", timeout=5)
            if status == 200:
                return
        except Exception:
            pass
        time.sleep(3)
    raise SystemExit(f"gateway 未在 {deadline_s}s 內就緒：{base}")


def register(base, username):
    status, body, _ = request(base, "POST", "/api/auth/register", body={
        "username": username,
        "email": f"{username}@example.com",
        "password": PASSWORD,
    })
    if status != 201 or "token" not in body:
        raise SystemExit(f"註冊失敗 {username}: HTTP {status} {body}")
    return body["token"]


def percentile(values, pct):
    if not values:
        return 0.0
    ordered = sorted(values)
    idx = min(len(ordered) - 1, int(round(pct / 100 * (len(ordered) - 1))))
    return ordered[idx]


def main():
    parser = argparse.ArgumentParser(description="N 人同時搶同一件商品，驗證不超賣")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--buyers", type=int, default=100)
    parser.add_argument("--order-wait-seconds", type=int, default=60,
                        help="等 Kafka 非同步建單的最長秒數")
    args = parser.parse_args()
    base = args.base_url.rstrip("/")
    n = args.buyers
    run = uuid.uuid4().hex[:8]

    wait_ready(base)
    print(f"[setup] gateway 就緒 {base}，買家數 N={n}，run={run}")

    seller_token = register(base, f"lt_seller_{run}")
    status, product, _ = request(base, "POST", "/api/products", token=seller_token, body={
        "title": f"壓測商品 {run}",
        "description": "併發下單壓測用，只有一件",
        "price": 100,
        "category": "其他",
        "condition": "九成新",
        "imageUrls": [],
        "location": "台北",
    })
    if status != 201 or "id" not in product:
        raise SystemExit(f"上架失敗: HTTP {status} {product}")
    product_id = product["id"]
    print(f"[setup] 商品已上架 id={product_id}")

    started = time.perf_counter()
    with ThreadPoolExecutor(max_workers=20) as pool:
        buyer_tokens = list(pool.map(
            lambda i: register(base, f"lt_buyer_{run}_{i}"), range(n)))
    print(f"[setup] {n} 位買家註冊完成，耗時 {time.perf_counter() - started:.1f}s")

    barrier = threading.Barrier(n)

    def buy(i):
        barrier.wait()  # 所有執行緒同時起跑
        return request(base, "POST", f"/api/orders/{product_id}",
                       token=buyer_tokens[i],
                       headers={"Idempotency-Key": f"lt-{run}-{i}"})

    started = time.perf_counter()
    with ThreadPoolExecutor(max_workers=n) as pool:
        results = list(pool.map(buy, range(n)))
    wall = time.perf_counter() - started

    successes = [(i, r) for i, r in enumerate(results) if r[0] == 202]
    conflicts = [r for r in results if r[0] == 409]
    others = [(i, r) for i, r in enumerate(results) if r[0] not in (202, 409)]
    latencies_ms = [r[2] * 1000 for r in results]

    print(f"[result] 成功 202: {len(successes)}，被拒 409: {len(conflicts)}，"
          f"其他: {len(others)}")
    print(f"[result] 下單耗時 wall={wall:.2f}s，"
          f"p50={percentile(latencies_ms, 50):.0f}ms "
          f"p95={percentile(latencies_ms, 95):.0f}ms "
          f"max={max(latencies_ms):.0f}ms")
    for i, (status, body, _) in others[:5]:
        print(f"[result] 非預期回應 buyer={i} HTTP {status} {body}")

    failures = []
    if len(successes) != 1:
        failures.append(f"成功應恰好 1 筆，實際 {len(successes)} 筆")
    if len(conflicts) != n - 1:
        failures.append(f"被拒應 {n - 1} 筆，實際 {len(conflicts)} 筆")
    if others:
        failures.append(f"有 {len(others)} 筆非 202/409 回應")

    # 等 Kafka 非同步建單：查賣家已售訂單，該商品應恰好 1 筆
    orders = []
    deadline = time.time() + args.order_wait_seconds
    while time.time() < deadline:
        status, body, _ = request(
            base, "GET", "/api/orders/sold?page=0&size=100", token=seller_token)
        if status == 200:
            orders = [o for o in body.get("content", [])
                      if o.get("productId") == product_id]
            if orders:
                break
        time.sleep(2)
    print(f"[result] 最終訂單數: {len(orders)}")

    # CI 可見證據：寫入 GitHub Actions step summary 與 annotation，
    # 不用登入讀 log 也能看到實測數字（本機執行無此環境變數，自動跳過）
    summary = (f"buyers={n} success={len(successes)} rejected={len(conflicts)} "
               f"other={len(others)} final_orders={len(orders)} "
               f"wall={wall:.2f}s p50={percentile(latencies_ms, 50):.0f}ms "
               f"p95={percentile(latencies_ms, 95):.0f}ms "
               f"max={max(latencies_ms):.0f}ms")
    print(f"::notice title=Load test result::{summary}")
    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write("## 壓測：100 人同時搶同一件\n\n"
                     f"- 買家數：{n}\n"
                     f"- 成功（202）：{len(successes)}，被拒（409）：{len(conflicts)}，"
                     f"其他：{len(others)}\n"
                     f"- 最終訂單數：{len(orders)}\n"
                     f"- 下單耗時：wall {wall:.2f}s，"
                     f"p50 {percentile(latencies_ms, 50):.0f}ms，"
                     f"p95 {percentile(latencies_ms, 95):.0f}ms，"
                     f"max {max(latencies_ms):.0f}ms\n")
    if len(orders) != 1:
        failures.append(f"最終訂單應恰好 1 筆，實際 {len(orders)} 筆")
    elif successes and orders[0].get("id") != successes[0][1][1].get("orderId"):
        failures.append("訂單 id 與成功回應的 orderId 不一致")

    if failures:
        print("FAIL: " + "；".join(failures))
        return 1
    print(f"PASS: {n} 人同時下單，成功 1 筆、被拒 {n - 1} 筆、最終訂單 1 筆，不超賣")
    return 0


if __name__ == "__main__":
    sys.exit(main())
