# 分散式二手交易平台

二手物品交易平台，每件商品只有一件。多人同時下單時，系統以 Redis 原子預扣確保只有一人成功，再由 Kafka 非同步建立訂單，避免超賣。

Java 21 / Spring Boot 微服務作品，含 React 前端、Docker Compose 一鍵啟動、自動化測試與併發壓測。

## 功能

- 註冊、登入與 JWT 驗證
- 商品上架、搜尋、編輯、刪除與賣家權限控制
- 下單預扣、冪等處理、取消釋放與訂單狀態機
- 預扣逾時回收：24 小時未出貨自動取消並釋放商品
- Kafka 站內通知：訂單成立、出貨、完成與取消事件
- 商品／訂單分頁、統一錯誤格式、Swagger、Actuator 健康檢查
- React 前端：商品列表、搜尋分類、詳情、訂單時間軸與上架
- 種子資料：20 件商品與 `demo`、`seller` 測試帳號

## 架構

![系統架構（四服務）](docs/architecture.png)

```mermaid
flowchart LR
  C[React 前端 :5173] --> G[API Gateway :8080]
  G --> U[user-service :8081]
  G --> P[product-service :8082]
  G --> O[order-service :8083]
  U --> PG1[(PostgreSQL users)]
  P --> MG[(MongoDB products)]
  O --> PG2[(PostgreSQL orders)]
  O --> R[(Redis 預扣)]
  O --> K[Kafka order-events]
  K --> O
  K --> P
```

| 服務 | 職責 | 儲存 |
|---|---|---|
| gateway | API 路由入口 | — |
| user-service | 註冊、登入、JWT 簽發 | PostgreSQL |
| product-service | 商品 CRUD、搜尋、狀態同步 | MongoDB |
| order-service | 預扣、建單、取消、通知 | PostgreSQL、Redis、Kafka |
| frontend | 商品瀏覽、下單、訂單、上架 | — |

## 設計重點

- **防超賣**：Redis Lua 將檢查與預扣合併為原子操作，併發下只有一人成功。
- **非同步建單**：下單先回 `202`，Kafka 消費端以 `orderId` 去重，處理 at-least-once 投遞。
- **冪等下單**：相同 `Idempotency-Key` 重送只建立一筆訂單。
- **資料分工**：商品屬性不固定，使用 MongoDB；訂單需交易與唯一約束，使用 PostgreSQL。
- **狀態一致性**：取消與逾時回收釋放 Redis 預扣，並以事件同步商品狀態。

## 快速開始

前置需求：Docker 與 Docker Compose。本機不需安裝 Java 或 Node。

```bash
git clone https://github.com/AnakinYen0329/secondhand-market.git
cd secondhand-market
cp .env.example .env
# 編輯 .env，將 JWT_SECRET 改為至少 32 bytes 的值
docker compose up --build
```

啟動後開啟 <http://localhost:5173>，以 `demo / demo1234` 登入。Gateway API 為 <http://localhost:8080>。

停止服務：`docker compose down`；清除資料並重置：`docker compose down -v`。

GitHub Actions 每次 push 都會在乾淨環境執行相同流程，驗證全棧啟動、登入、商品、訂單與前端。

## 測試與壓測

```bash
mvn test
cd frontend && npm test && npm run build
python3 load-test/concurrent_purchase.py --buyers 100
```

- 後端 29 個測試、前端 12 個測試
- 涵蓋併發搶購、冪等重送、Kafka 重複投遞、取消釋放、權限 403、逾時回收與通知冪等
- Docker Compose 全棧 smoke test
- GitHub Actions 四個 job 全綠：後端、前端、Docker 整合、壓測

壓測以 100 位買家同時搶購同一件商品。實測結果：**成功 1 筆、被拒 99 筆、其他錯誤 0 筆、最終訂單 1 筆**，總耗時 1.74 秒。此為 CI 環境數據，重點是正確性而非效能；[Actions run #12](https://github.com/AnakinYen0329/secondhand-market/actions/runs/49092769868) 可查證。

另外以 `load-test/soak_test.py` 做 1 小時 soak 壓測（GitHub Actions 手動觸發 `soak-test.yml`）：虛擬使用者 10 → 30 → 50 → 80 → 20 分段升降載，混合瀏覽、搜尋、詳情、訂單與通知，每 5 分鐘穿插 50 人搶同一件商品。實測結果（2026-12-22）：**總請求 273,728、avg RPS 76.02、p50/p95/p99 為 2.9/4.3/7.6 ms、錯誤率 0%、11 輪搶購每輪恰 1 筆成功且最終訂單恰 1 筆**；[Actions run](https://github.com/AnakinYen0329/secondhand-market/actions/runs/50972875020) 可查證。此為 CI 單機 localhost 虛擬使用者模擬，非真實使用者量或生產流量，延遲受同機 loopback 影響；重點是持續負載下防超賣正確性不破。

## 技術對照

| 技術 | 用途 |
|---|---|
| Java 21 / Spring Boot 3 | 四個後端服務、多模組 Maven |
| Spring Cloud Gateway | API 路由 |
| Spring Security / JWT / BCrypt | 身分驗證與密碼雜湊 |
| PostgreSQL / JPA | 使用者、訂單與唯一約束 |
| MongoDB | 商品文件與搜尋 |
| Redis / Lua | 原子預扣、冪等與防超賣 |
| Kafka | 非同步建單、商品同步、站內通知 |
| React / TypeScript / Vite | 前端 |
| OpenAPI / Swagger | API 文件 |
| Docker Compose | 一鍵啟動 9 個容器 |
| JUnit / Mockito / Vitest | 後端與前端測試 |
| GitHub Actions | CI、Docker 整合與壓測 |

## 限制

- 尚未正式部署；四個服務加 Kafka 對免費方案負擔較高，目前以 Docker Compose 本機重現為主。
- 未實作付款、金流與物流；出貨與完成由買賣雙方手動確認。
- 服務發現使用固定 URL，尚未導入 Eureka 或其他註冊中心。

## 作者

顏顏聖峰 · [Matthewyen30909@gmail.com](mailto:Matthewyen30909@gmail.com) · [github.com/AnakinYen0329](https://github.com/AnakinYen0329)
