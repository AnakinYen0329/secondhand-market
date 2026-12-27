#!/usr/bin/env python3
"""二手交易平台 1 小時 soak 壓測（模擬多人使用，非真實使用者量）。

純 Python 標準函式庫，不需 k6/JMeter，本機與 GitHub Actions 都能跑。

情境（加權混合，虛擬使用者 VU 持續打）：
  - 商品列表 GET /api/products?page&size            權重 40
  - 商品搜尋 GET /api/products?keyword=...          權重 20
  - 商品詳情 GET /api/products/{id}                 權重 15
  - 我的訂單 GET /api/orders（需登入）              權重 15
  - 通知     GET /api/orders/notifications/mine     權重 10
另每 --race-interval 秒一輪「搶同一件」：上架新商品，--race-buyers 位買家
同時下單，斷言成功恰好 1 筆、其餘 409、Kafka 建單後訂單恰好 1 筆（防超賣）。

分段 ramp-up（預設 60 分鐘）：
  0-5 分 暖身 10 VU → 5-15 分 30 VU → 15-45 分 50 VU（穩態）
  → 45-55 分 80 VU（尖峰）→ 55-60 分 20 VU（降載）
可用 --duration-minutes 縮短（各段等比縮放），例如 --duration-minutes 5 做煙霧測試。

輸出：stdout 即時每分鐘摘要；結束寫 soak-result.json 與 soak-result.md
（RPS、p50/p95/p99、錯誤率、各情境統計、搶購輪次正確性）。
錯誤定義：HTTP >=500、刷新後仍 401 或連線例外；409 搶購被拒是預期行為，不算錯誤。
JWT 有效期 30 分鐘：帳號每 20 分鐘主動重新登入，遇 401 立即重新登入重試一次。

用法：
  docker compose up --build -d
  python3 load-test/soak_test.py                      # 完整 60 分鐘
  python3 load-test/soak_test.py --duration-minutes 5 # 縮小版
"""
import argparse
import json
import os
import random
import statistics
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor

PASSWORD = "soak-pass-1234"
KEYWORDS = ["手機", "相機", "耳機", "鍵盤", "腳踏車", "外套", "書", "螢幕"]


def request(base, method, path, token=None, body=None, headers=None, timeout=15):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(base + path, data=data, method=method)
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
            parsed = {"raw": payload[:200]}
        return e.code, parsed, time.perf_counter() - started


def percentile(values, pct):
    if not values:
        return 0.0
    ordered = sorted(values)
    idx = min(len(ordered) - 1, int(round(pct / 100 * (len(ordered) - 1))))
    return ordered[idx]


class Stats:
    """執行緒安全的統計：總體 + 各情境 + 每分鐘 bucket。"""

    def __init__(self, started_at):
        self.lock = threading.Lock()
        self.started_at = started_at
        self.lat = defaultdict(list)          # scenario -> [ms]
        self.codes = defaultdict(lambda: defaultdict(int))
        self.errors = defaultdict(int)
        self.minute = defaultdict(lambda: {"n": 0, "err": 0, "lat": []})

    def record(self, scenario, status, seconds, is_error):
        ms = seconds * 1000
        with self.lock:
            self.lat[scenario].append(ms)
            self.codes[scenario][status] += 1
            if is_error:
                self.errors[scenario] += 1
            bucket = self.minute[int((time.time() - self.started_at) // 60)]
            bucket["n"] += 1
            bucket["err"] += 1 if is_error else 0
            bucket["lat"].append(ms)

    def summary(self, elapsed):
        out = {}
        total_n = total_err = 0
        all_lat = []
        for scenario, lats in sorted(self.lat.items()):
            n = len(lats)
            err = self.errors[scenario]
            total_n += n
            total_err += err
            all_lat += lats
            out[scenario] = {
                "requests": n, "errors": err,
                "error_rate_pct": round(err / n * 100, 3) if n else 0,
                "rps": round(n / elapsed, 2) if elapsed else 0,
                "p50_ms": round(percentile(lats, 50), 1),
                "p95_ms": round(percentile(lats, 95), 1),
                "p99_ms": round(percentile(lats, 99), 1),
                "max_ms": round(max(lats), 1) if lats else 0,
                "status_codes": {str(k): v for k, v in sorted(self.codes[scenario].items())},
            }
        return {
            "total_requests": total_n, "total_errors": total_err,
            "error_rate_pct": round(total_err / total_n * 100, 3) if total_n else 0,
            "avg_rps": round(total_n / elapsed, 2) if elapsed else 0,
            "p50_ms": round(percentile(all_lat, 50), 1),
            "p95_ms": round(percentile(all_lat, 95), 1),
            "p99_ms": round(percentile(all_lat, 99), 1),
            "by_scenario": out,
            "by_minute": [
                {"minute": m, "requests": b["n"], "errors": b["err"],
                 "p95_ms": round(percentile(b["lat"], 95), 1)}
                for m, b in sorted(self.minute.items())],
        }


class Account:
    """帳號 + token 自動刷新：20 分鐘主動重登，401 強制重登。"""
    REFRESH_AFTER_S = 20 * 60
    def __init__(self, username, token):
        self.username = username
        self.token = token
        self.issued_at = time.time()
        self.lock = threading.Lock()
    def refresh(self, base, force=False):
        with self.lock:
            if not force and time.time() - self.issued_at < self.REFRESH_AFTER_S:
                return self.token
            status, body, _ = request(base, "POST", "/api/auth/login", body={
                "username": self.username, "password": PASSWORD})
            if status == 200 and "token" in body:
                self.token = body["token"]
                self.issued_at = time.time()
            return self.token
    def current(self, base):
        if time.time() - self.issued_at >= self.REFRESH_AFTER_S:
            return self.refresh(base)
        return self.token

def request_auth(base, method, path, account, body=None, headers=None, timeout=15):
    status, payload, dt = request(base, method, path, token=account.current(base),
                                  body=body, headers=headers, timeout=timeout)
    if status == 401:
        account.refresh(base, force=True)
        status, payload, dt2 = request(base, method, path, token=account.token,
                                       body=body, headers=headers, timeout=timeout)
        dt += dt2
    return status, payload, dt

def register(base, username):
    status, body, _ = request(base, "POST", "/api/auth/register", body={
        "username": username, "email": f"{username}@example.com", "password": PASSWORD})
    if status != 201 or "token" not in body:
        raise SystemExit(f"註冊失敗 {username}: HTTP {status} {body}")
    return Account(username, body["token"])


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


def vu_worker(base, account, product_ids, stats, stop_at, rng):
    """一位虛擬使用者：依權重隨機打情境，請求間 think time 0.2-1.0s。"""
    scenarios = (["list"] * 40 + ["search"] * 20 + ["detail"] * 15
                 + ["orders"] * 15 + ["notifications"] * 10)
    while time.time() < stop_at:
        scenario = rng.choice(scenarios)
        try:
            if scenario == "list":
                page = rng.randint(0, 3)
                status, _, dt = request(base, "GET", f"/api/products?page={page}&size=24")
            elif scenario == "search":
                kw = urllib.parse.quote(rng.choice(KEYWORDS))
                status, _, dt = request(base, "GET", f"/api/products?keyword={kw}&size=24")
            elif scenario == "detail" and product_ids:
                pid = rng.choice(product_ids)
                status, _, dt = request(base, "GET", f"/api/products/{pid}")
            elif scenario == "orders":
                status, _, dt = request_auth(base, "GET", "/api/orders?page=0&size=20", account)
            else:
                status, _, dt = request_auth(base, "GET", "/api/orders/notifications/mine", account)
            stats.record(scenario, status, dt, status >= 500 or status == 401)
        except Exception:
            stats.record(scenario, 0, 0, True)
        time.sleep(rng.uniform(0.2, 1.0))


def race_round(base, seller, buyers, stats, run, round_no):
    """一輪搶同一件：斷言恰好 1 成功、其餘 409、最終訂單恰好 1 筆。"""
    status, product, _ = request_auth(base, "POST", "/api/products", seller, body={
        "title": f"soak 搶購商品 {run}-{round_no}", "description": "壓測用，只有一件",
        "price": 100, "category": "其他", "condition": "九成新",
        "imageUrls": [], "location": "台北"})
    if status != 201 or "id" not in product:
        return {"round": round_no, "ok": False, "reason": f"上架失敗 HTTP {status}"}
    pid = product["id"]
    barrier = threading.Barrier(len(buyers))

    def buy(i):
        barrier.wait()
        return request_auth(base, "POST", f"/api/orders/{pid}", buyers[i],
                            headers={"Idempotency-Key": f"soak-{run}-{round_no}-{i}"})

    with ThreadPoolExecutor(max_workers=len(buyers)) as pool:
        results = list(pool.map(buy, range(len(buyers))))
    for status, _, dt in results:
        stats.record("race_order", status, dt, status >= 500 or status == 401)
    success = sum(1 for s, _, _ in results if s == 202)
    conflict = sum(1 for s, _, _ in results if s == 409)
    other = len(results) - success - conflict
    orders = []
    deadline = time.time() + 60
    while time.time() < deadline:
        status, body, _ = request_auth(base, "GET", "/api/orders/sold?page=0&size=100", seller)
        if status == 200:
            orders = [o for o in body.get("content", []) if o.get("productId") == pid]
            if orders:
                break
        time.sleep(2)
    ok = success == 1 and conflict == len(buyers) - 1 and other == 0 and len(orders) == 1
    return {"round": round_no, "ok": ok, "buyers": len(buyers),
            "success_202": success, "rejected_409": conflict, "other": other,
            "final_orders": len(orders)}


def main():
    parser = argparse.ArgumentParser(description="二手平台 soak 壓測（模擬，非真實使用者量）")
    parser.add_argument("--base-url", default="http://localhost:8080")
    parser.add_argument("--duration-minutes", type=float, default=60)
    parser.add_argument("--race-interval", type=int, default=300, help="搶購輪次間隔秒")
    parser.add_argument("--race-buyers", type=int, default=50)
    parser.add_argument("--out-dir", default=".")
    args = parser.parse_args()
    base = args.base_url.rstrip("/")
    total_s = args.duration_minutes * 60
    run = uuid.uuid4().hex[:8]

    # 分段 (佔比, VU)：暖身/爬升/穩態/尖峰/降載
    stages = [(5 / 60, 10), (10 / 60, 30), (30 / 60, 50), (10 / 60, 80), (5 / 60, 20)]

    wait_ready(base)
    print(f"[setup] gateway 就緒，run={run}，總時長 {args.duration_minutes} 分鐘", flush=True)
    seller = register(base, f"soak_seller_{run}")
    with ThreadPoolExecutor(max_workers=20) as pool:
        vu_accounts = list(pool.map(lambda i: register(base, f"soak_vu_{run}_{i}"), range(80)))
        buyer_accounts = list(pool.map(
            lambda i: register(base, f"soak_buyer_{run}_{i}"), range(args.race_buyers)))
    status, body, _ = request(base, "GET", "/api/products?size=50")
    product_ids = [p["id"] for p in body.get("content", []) if "id" in p]
    print(f"[setup] 帳號就緒，商品池 {len(product_ids)} 件", flush=True)

    started = time.time()
    stats = Stats(started)
    races = []
    race_stop = threading.Event()

    def race_loop():
        round_no = 0
        while not race_stop.wait(args.race_interval):
            if time.time() - started >= total_s:
                break
            round_no += 1
            result = race_round(base, seller, buyer_accounts, stats, run, round_no)
            races.append(result)
            print(f"[race] 第 {round_no} 輪 ok={result['ok']} {result}", flush=True)

    threading.Thread(target=race_loop, daemon=True).start()

    threads = []
    for frac, vus in stages:
        stage_s = total_s * frac
        stop_at = min(started + total_s, time.time() + stage_s)
        print(f"[stage] VU={vus}，持續 {stage_s / 60:.1f} 分鐘", flush=True)
        threads = [threading.Thread(
            target=vu_worker,
            args=(base, vu_accounts[i % len(vu_accounts)], product_ids, stats, stop_at,
                  random.Random(run + str(i))), daemon=True)
            for i in range(vus)]
        for t in threads:
            t.start()
        while time.time() < stop_at:
            time.sleep(min(60, max(1, stop_at - time.time())))
            snap = stats.summary(time.time() - started)
            print(f"[minute] 已跑 {(time.time() - started) / 60:.1f} 分，"
                  f"累計 {snap['total_requests']} 請求，avg RPS {snap['avg_rps']}，"
                  f"p95 {snap['p95_ms']}ms，錯誤率 {snap['error_rate_pct']}%", flush=True)
        for t in threads:
            t.join(timeout=20)
    race_stop.set()
    elapsed = time.time() - started

    result = {
        "note": "壓測模擬數據，非真實使用者量",
        "run": run, "base_url": base,
        "duration_minutes": round(elapsed / 60, 2),
        "stages_vu": [vus for _, vus in stages],
        **stats.summary(elapsed),
        "race_rounds": races,
        "race_all_ok": all(r["ok"] for r in races) if races else None,
        "successful_orders_from_races": sum(r.get("success_202", 0) for r in races),
    }
    os.makedirs(args.out_dir, exist_ok=True)
    with open(os.path.join(args.out_dir, "soak-result.json"), "w", encoding="utf-8") as fh:
        json.dump(result, fh, ensure_ascii=False, indent=2)
    lines = [
        "# 二手平台 soak 壓測結果（模擬，非真實使用者量）", "",
        f"- 時長：{result['duration_minutes']} 分鐘，VU 分段：{result['stages_vu']}",
        f"- 總請求：{result['total_requests']}，avg RPS：{result['avg_rps']}",
        f"- p50/p95/p99：{result['p50_ms']}/{result['p95_ms']}/{result['p99_ms']} ms",
        f"- 錯誤率：{result['error_rate_pct']}%（{result['total_errors']} 筆）",
        f"- 搶購輪次：{len(races)} 輪，全部防超賣正確：{result['race_all_ok']}，"
        f"成功訂單 {result['successful_orders_from_races']} 筆", "",
        "| 情境 | 請求 | RPS | p50 | p95 | p99 | 錯誤率 |",
        "|---|---|---|---|---|---|---|",
    ]
    for name, s in result["by_scenario"].items():
        lines.append(f"| {name} | {s['requests']} | {s['rps']} | {s['p50_ms']}ms "
                     f"| {s['p95_ms']}ms | {s['p99_ms']}ms | {s['error_rate_pct']}% |")
    with open(os.path.join(args.out_dir, "soak-result.md"), "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")
    print(json.dumps({k: result[k] for k in
                      ("total_requests", "avg_rps", "p50_ms", "p95_ms", "p99_ms",
                       "error_rate_pct", "race_all_ok")}, ensure_ascii=False))
    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as fh:
            fh.write("\n".join(lines) + "\n")
    if races and not result["race_all_ok"]:
        sys.exit(1)


if __name__ == "__main__":
    main()
