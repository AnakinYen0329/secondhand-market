# 分散式二手交易平台

> 二手物品交易平台：每件商品只有 1 件，多人同時下單只有一人買到、不超賣。作者的 Java 後端作品集第二個作品。

## 功能

- 註冊／登入（JWT）、商品上架／搜尋／編輯／刪除（賣家權限）
- 下單：Redis Lua 原子預扣 → Kafka 非同步建單，回 202 後查訂單
- 冪等下單（Idempotency-Key）、取消訂單釋放商品、買家／賣家訂單查詢
- 預扣逾時回收：CREATED 超過 24 小時未出貨，排程自動取消、釋放預扣、商品回 AVAILABLE（`ORDER_EXPIRY_TTL_HOURS` 可調）
- Kafka 站內通知：獨立 consumer group 消費 order-events，訂單成立通知賣家、出貨／完成／取消通知相關方，`GET /api/orders/notifications/mine` 查詢，冪等不重複通知
- 種子資料：20 件二手商品、demo／seller 測試帳號，clone 後一鍵有資料
- 前端（React＋TypeScript）：專業電商排版——頂部導覽＋搜尋、分類列、商品卡（分類圖示佔位／實拍圖、賣家評分與成交數、地點）、排序與分頁載入、詳情規格表、訂單狀態時間軸、載入骨架與空狀態、手機底部導覽
- API 專業化：統一錯誤格式 `{timestamp,status,code,message,path,details}`、商品／訂單分頁、商品圖片 URL 與賣家評分欄位、訂單狀態機 CREATED→SHIPPED→COMPLETED（可取消）、Swagger 文件、Actuator 健康檢查、請求 log

## 技術架構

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
| frontend | 商品瀏覽、下單、訂單、上架 | — |
| gateway | 路由入口 | — |
| user-service | 註冊、登入、JWT 簽發 | PostgreSQL |
| product-service | 商品 CRUD／搜尋、狀態同步 | MongoDB |
| order-service | 下單預扣、建單、取消 | PostgreSQL + Redis + Kafka |

## 為什麼這樣選

- **商品用 MongoDB**：二手商品屬性不固定，文件型適合；**訂單用 PostgreSQL**：交易與唯一約束保一致性
- **Redis Lua 原子預扣**：檢查＋寫入一次完成，併發下只有一人成功，不靠 DB 鎖硬扛
- **Kafka 非同步建單**：下單先回 202 削峰，消費端冪等（orderId 去重）應對 at-least-once
- **取消釋放**：刪預扣鍵＋事件同步商品回 AVAILABLE

## 快速開始（重現步驟）

前置：Docker 與 Docker Compose（本機免裝 Java／Node，全部容器化）。

```bash
git clone https://github.com/AnakinYen0329/secondhand-market.git
cd secondhand-market
cp .env.example .env   # 改 JWT_SECRET（至少 32 bytes）；DB_PASSWORD 可保留預設
docker compose up --build   # 9 容器：4 服務＋前端＋PostgreSQL/MongoDB/Redis/Kafka
# 等 gateway 健康（首次 build 約數分鐘），開前端 http://localhost:5173
# 種子帳號 demo / demo1234（另有 seller 賣家帳號），已有 20 件種子商品
# Gateway API: http://localhost:8080
# 停止：Ctrl+C 後 docker compose down；重置資料：docker compose down -v
```

此流程由 GitHub Actions `docker-integration` 與 `load-test` job 每次 push 實跑驗證（起全棧→商品→登入→訂單→前端），等同在乾淨環境重現。

```bash
# 登入種子帳號
curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"demo1234"}'
# 商品列表（分頁：page/size/sort/keyword/category/status）
curl -s "localhost:8080/api/products?page=0&size=24&sort=newest"
# API 文件（各服務 Swagger UI，經 gateway 需直連服務 port）
# http://localhost:8082/swagger-ui.html（商品）· :8083（訂單）· :8081（帳號）
# 健康檢查
curl -s localhost:8080/actuator/health
# 下單（帶上一步的 token 與商品 id）
curl -s -X POST localhost:8080/api/orders/{productId} \
  -H "Authorization: Bearer <token>" -H "Idempotency-Key: my-key-1"
# 查訂單
curl -s localhost:8080/api/orders -H "Authorization: Bearer <token>"
```

## 測試

```bash
mvn test          # 後端
cd frontend && npm test && npm run build   # 前端
```

核心測試：20 人併發搶同一商品只有 1 人成功、同 Idempotency-Key 連送 10 次只建 1 筆訂單、Kafka 同一事件投遞 10 次只建 1 筆、取消後商品釋放且第二人買得到、賣家不能買自己商品、Kafka 發送失敗釋放預扣、陌生人／賣家不能取消他人訂單、非賣家不能改／刪商品（403）、逾時訂單自動回收釋放、Kafka 通知收件人與冪等。

GitHub Actions 已驗證通過：後端 26 個測試、前端 12 個測試、Docker Compose 全棧 smoke test、100 人併發壓測，四個 job 全綠（run #14）。

## 壓測：100 人同時搶同一件，不超賣

`load-test/concurrent_purchase.py`（純 Python 標準函式庫，免安裝）：註冊 1 位賣家上架 1 件商品、註冊 100 位買家，100 個執行緒以 Barrier 同步同時下單，統計成功（202）／被拒（409）／耗時（p50／p95／max），並等 Kafka 非同步建單後查賣家已售訂單，斷言成功恰好 1 筆、其餘 99 筆被拒、最終訂單恰好 1 筆（任一不成立 exit 1）。

```bash
docker compose up --build -d
python3 load-test/concurrent_purchase.py            # 預設 100 位買家
python3 load-test/concurrent_purchase.py --buyers 100 --base-url http://localhost:8080
```

**實測結果（GitHub Actions `load-test` job，2026-12-13，run #11／#12 皆通過）：100 位買家同時下單，成功 1 筆、被拒 99 筆、其他錯誤 0 筆、最終訂單恰好 1 筆，不超賣。下單耗時 wall 1.74s、p50 1436ms、p95 1489ms、max 1703ms**（CI runner 上 100 執行緒同時打單一 gateway 的數字，重點是正確性不是效能；結果同時寫入 CI step summary 與 annotation，[run #12](https://github.com/AnakinYen0329/secondhand-market/actions/runs/49092769868) 可查）。

## 技能對照（Java 後端）

| 關鍵字 | 實作 |
|---|---|
| Spring Boot 3 / Java 21 | 四服務多模組 Maven |
| Spring Cloud Gateway | 路由分流 |
| Spring Security / JWT | common 共用驗證、BCrypt |
| JPA / PostgreSQL | 使用者、訂單、唯一約束 |
| MongoDB | 商品文件、關鍵字搜尋 |
| Redis / Lua | 原子預扣防超賣、冪等鍵 |
| Kafka | 非同步建單、事件同步商品狀態 |
| React / TypeScript / Vite | 前端、Vitest 12 測試 |
| OpenAPI / Swagger | springdoc、Bearer JWT Authorize |
| Actuator | health／info、liveness／readiness probes |
| Docker Compose | 一鍵起全棧（9 容器含前端） |
| JUnit / Mockito | 後端 26 測試：併發、冪等×10、取消釋放再買、權限 403 |
| GitHub Actions | 後端／前端／Docker 全棧／壓測四 job CI |

## 誠實限制

- 本機 Docker 全免費；正式部署四服務＋Kafka 免費方案吃力，未部署
- 付款、金流、物流未做；訂單狀態機 CREATED→SHIPPED→COMPLETED／CANCELLED，出貨與完成由買賣雙方手動確認
- 服務發現用固定 URL，未上 Eureka／註冊中心

## 作者

顏顏聖峰 · Matthewyen30909@gmail.com · https://github.com/AnakinYen0329
