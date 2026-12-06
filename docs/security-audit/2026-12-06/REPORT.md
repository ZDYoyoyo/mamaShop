# mamaShop 資安稽核報告（run-1，2026-12-06）

> **後續處理狀態（2026-12-06 更新）**
>
> | 項目 | 狀態 |
> |---|---|
> | 4.1 貨到付款訂單可無限佔庫存（Medium） | ✅ 已修正並部署（PR #67）：每位顧客最多 3 筆未處理訂單 |
> | 4.2 後台商品存檔覆蓋庫存（Low） | ✅ 已修正並部署（PR #67）：`Product` 加 `@DynamicUpdate` |
> | 5. 登入限制 IP 可被 X-Forwarded-For 偽造 | ✅ Nginx 已改為覆寫；主機確認沒有 IPv6、存取紀錄都是公開 IP，實際上不成立 |
> | 5. 綠界物流通知檢查碼大小寫 | ✅ 已修正並部署：參數名稱只差大小寫時驗證失敗 |
> | 5. Redis 被塞滿擠掉結帳 token | ℹ️ 主機確認 `evicted_keys:0`、使用約 1.24MB／64MB，目前不成立，未修改 |
> | 6. 強化建議 | 🔲 未處理，見 `docs/NOTES.md`「資安稽核修正」 |
>
> 以下是稽核當下（commit `f11c053`）的原始結論，沒有隨修正改寫。`NEEDS-VALIDATION.md` 裡的 `agents/...` 路徑是稽核工作目錄裡的證據檔，沒有放進 repo。

## 1. 執行範圍

| 項目 | 內容 |
|---|---|
| 工具 | Cloudflare `security-audit` skill，profile **standard**（完整 6 階段） |
| 對象 | `ZDYoyoyo/mamaShop` 整個 repo，commit `f11c053`（乾淨工作樹） |
| 代理預算 | 上限 40，實際使用 32（偵察 4、獵捕 14、覆蓋評審 3、候選驗證 5、最終複查 5，另有 1 次因額度中斷重跑） |
| 執行方式 | **只看原始碼＋本機沙箱**。沒有連正式站、沒有連綠界、沒有讀 `.env`、沒有改原始碼。沙箱無網路、唯讀、限制 CPU／記憶體／時間 |
| 先前紀錄 | 無（第一次稽核） |
| 排除範圍 | 記憶體安全（純 JVM／JS）、AI/LLM 功能（沒有）、桌面／行動原生程式（沒有） |
| 已知限制 | 沙箱裡沒有 Docker，真正的 nginx＋Docker 網路路徑無法重現；PostgreSQL 16 與 Redis 以 unix socket 在沙箱內跑過 |

## 2. 整體評估

基本防線做得紮實：顧客只能查自己的訂單（查詢條件綁 userId）、金額與庫存都在伺服器端計算、庫存扣減是條件式 SQL、綠界回呼有驗 CheckMacValue／MerchantID／金額／冪等、上傳檔驗 magic bytes 且用 UUID 檔名、JWT 會因停用或改密碼失效。**沒有找到 high／critical 等級的問題，也沒有找到可以讀到別人個資的漏洞。**
找到的都屬於「商業邏輯／可用性」類：一個 medium、一個 low，另外 3 條需要你在正式主機上確認部署設定。

## 3. 已確認問題

| 嚴重度 | 問題 | 影響邊界 | 實際觀察結果 |
|---|---|---|---|
| **Medium** | 任何自行註冊的顧客可用貨到付款訂單無限期佔住全部庫存 | 顧客 → 全店庫存 | 同一帳號連下 3 張 99 件的貨到付款單，庫存 297→198→99→0，三張都停在 PENDING_CONFIRM，不會自動取消 |
| **Low** | 後台編輯商品／改狀態／上傳圖片會把舊的 stock 值寫回，蓋掉同時發生的顧客扣庫存 | 管理員操作 ↔ 顧客訂單 | 真實 PostgreSQL 16：庫存 10，顧客下 3 件後為 7，管理員存檔後變回 10（三個端點都重現） |

## 4. 已確認問題說明

### 4.1 [Medium] 貨到付款訂單可無限佔庫存

- **位置**：`backend/src/main/java/com/mamashop/order/service/OrderService.java:133`（扣庫存前沒有檢查此顧客的未完成訂單數）、`:184-194`（貨到付款訂單是 PENDING_CONFIRM，只有線上付款訂單會排 30 分鐘逾時取消）、`order/dto/CreateOrderRequest.java:71`（paymentMethod 沒填預設 COD）。
- **誰能做**：任何人。註冊（`POST /api/auth/register`）是公開的，也不用驗證 email。
- **重現方式**：拿 checkout token → 下 99 件貨到付款訂單 → 換新 token 再下，直到庫存歸零。本機用真實 `OrderService`＋`OrderStockService`、Mockito 模擬資料庫條件扣減重跑過。
- **條件**：有上架且有庫存的商品；至少一種運送方式開啟。
- **影響**：全店顯示售完，直到你們手動一張張取消假訂單；可以換帳號重複做。不會損失金錢、不會外洩個資。後台看得到這些 PENDING_CONFIRM 訂單，方便清理。
- **為什麼是 Medium**：發生容易（免費帳號、幾個普通 API 呼叫），影響中等（停止銷售但可復原）。
- **最小修法**：`createOrder` 扣庫存前計算此顧客 PENDING_PAYMENT／PENDING_CONFIRM 的訂單數，超過上限（例如 3）就拒絕；可選擇再用既有的延遲訊息機制讓太久沒確認的貨到付款訂單自動取消。補一個「同一顧客第 N+1 張未完成訂單被拒絕」的回歸測試。
- 詳細步驟見 `FINDINGS-DETAIL.md`。

### 4.2 [Low] 後台商品存檔覆蓋庫存（lost update）

- **位置**：`product/entity/Product.java:20`（沒有 `@Version`、沒有 `@DynamicUpdate`）、`product/service/AdminProductService.java:92-99`（update）、`:104-107`（changeStatus）、`:135-152`（uploadImage，中間還要存檔案，時間窗更長）。
- **誰能做**：不需要攻擊者；管理員正常編輯商品的瞬間剛好有顧客下單就會發生。
- **觀察結果**：Hibernate 送出 `update products set ..., stock=?, ... where id=?`，用的是載入當時的舊庫存值。
- **影響**：顧客已成立訂單的扣庫存被抹掉 → 可能超賣；反過來也可能抹掉取消訂單時的庫存歸還。沒有個資外洩、沒有權限提升。
- **為什麼是 Low**：需要兩個操作落在毫秒級時間窗內，家庭小店流量低，所以發生機率低；但影響是金流／庫存正確性，屬中等。
- **最小修法**：`Product` 加上 `@org.hibernate.annotations.DynamicUpdate`（只更新有變的欄位；hunter 的測試顯示修正後庫存停在 7），更保險可再把 `stock` 標成 `@Column(updatable = false)`，因為庫存一律走 `ProductRepository` 的原子 SQL。若想讓兩位管理員同時改同一商品時跳出衝突，可再加 `@Version`（需 Flyway migration）。
- 程式碼註解本來就寫明「ProductUpdateRequest 不含 stock 是為了避免覆蓋顧客同時扣的量」，這個 bug 是 Hibernate 預設全欄位 UPDATE 讓這個意圖失效。

## 5. 待確認線索（NEEDS VALIDATION，不給嚴重度）

這三條在原始碼層面都成立，但**會不會真的被利用，取決於正式主機的設定**，原始碼看不到。請照下列方式「觀察」，不要對正式站做壓力或攻擊測試。完整內容見 `NEEDS-VALIDATION.md`。

| 線索 | 原始碼路徑 | 卡在哪裡 | 你可以在主機上做的安全檢查 |
|---|---|---|---|
| 登入次數限制的 IP 可被 `X-Forwarded-For` 偽造 | `deploy/nginx/site.conf:47`（XFF 用 append）→ `docker-compose.prod.yml:150`（`SERVER_FORWARD_HEADERS_STRATEGY=native`，信任所有私有網段）→ `AuthController.java:45` → `LoginAttemptService.java:135` | nginx 看到的來源 IP 是否會是 Docker gateway（172.x）。IPv6 訪客經 docker-proxy 轉進來時就會是 | `ss -tlnp \| grep -E ':(80\|443)'` 看是否有 docker-proxy 聽 `[::]`；`dig AAAA 你的網域`；`docker compose logs web` 看外部請求的來源是否出現 172.16/12 或 10/8 |
| 綠界物流通知：簽章驗的值和程式實際讀的值可能不同 | `LogisticsController` → `EcpayCheckMacValue.java:70,114-118`（不分大小寫合併參數名）→ `ShipmentService` 讀精確大小寫的 key | 攻擊者是否拿得到一則綠界簽過的真實物流通知（才能加料重送） | 確認 nginx／log 系統沒有記錄 `/api/logistics/ecpay/notify` 的 request body；確認正式環境物流 HashKey/HashIV 不是 demo 用的公開測試值 |
| 匿名商品列表請求可塞爆 Redis，擠掉結帳 token 與登入失敗計數 | `ProductController.java:37` → `ProductService.java:48`（cache key 含無上限的 categoryId/page，空結果也快取）→ `docker-compose.prod.yml:59`（64MB、allkeys-lru）→ `OrderSubmissionService.java:52` | 前面是否有 CDN／WAF 限流；要塞滿 64MB 約需 20–40 萬個請求／10 分鐘 | `docker compose exec redis redis-cli CONFIG GET maxmemory-policy`；`redis-cli INFO stats \| grep evicted_keys` 看平常有沒有在淘汰。前端遇到 ORDER_TOKEN_INVALID 會自動換 token 重試，影響有限 |

## 6. 強化建議（不是漏洞）

**部署／維運**
- 確認正式環境 `TLS_MODE` 已切成 https（`.env.example` 預設 http）；HSTS 目前 1 天，可逐步拉長。
- `backup.sh` 用 rclone 上傳的 pg_dump 沒加密（含顧客姓名電話地址），可改用 rclone crypt remote。
- `restore.sh:77` 以 spring 身分把上傳檔 tar 解到 `/app`，建議只解到 `/app/uploads` 並加 `--no-same-owner`。
- Docker base image 用可變 tag、GitHub Actions 用大版本 tag 而非 SHA；`update.sh` 不檢查 CI 是否通過 → 建議 main 開 branch protection。
- nginx 對 `/api/auth/login`、`/api/auth/register` 加 `limit_req`（已在 NOTES 記錄為刻意未做）。
- Redis 安全狀態（checkout token、登入計數）與快取共用 allkeys-lru；可改 `volatile-lru` 或分開。

**後端**
- 綠界回呼參數與物流建單失敗回應被原樣寫進 log（`CvsMapService.java:88`、`ShipmentService.java:183,189`），可能帶顧客個資或 CR/LF；只記 RtnCode/RtnMsg。
- `EcpayCheckMacValue`：拒絕大小寫衝突的重複參數名；啟動時若正式收銀台網址搭配公開測試金鑰就直接失敗。
- 付款與通知用同一組金鑰與演算法，付款表單在理論上是簽章 oracle（目前欄位不重疊所以無害）。
- `JwtAuthenticationFilter` 把 `passwordChangedAt` 截到秒，同一秒內簽發的舊 token 仍有效；可改用 token version 計數。
- 登入限制是「先檢查後計數」，並發猜測可超過 5 次上限（本機 20 個並發都進到 bcrypt 比對）。
- `startPayment` 在檢查擁有者之前就 `SELECT ... FOR UPDATE`，別人可短暫鎖住訂單列；`items:[null]` 回 500 而不是 400。
- 管理員停用帳號只防止停用自己，兩人互停可能變成 0 個管理員；管理員帳號異動沒有稽核紀錄。
- 註冊回傳 `EMAIL_ALREADY_EXISTS` 可列舉 email（登入端刻意避免了，但註冊端沒有）。
- RabbitMQ 掛掉時線上付款逾時取消會失效（fail-open），可加資料庫定期掃描作為備援。

**前端**
- 上傳圖檔只驗開頭 magic bytes（目前只有管理員能上傳＋nosniff，無害）；EXIF 只在瀏覽器端移除。

**做得好的地方**：訂單查詢綁 userId、條件式扣庫存 SQL、綠界通知常數時間比對＋MerchantID＋金額＋冪等、JWT 每次請求重新載入使用者、BCrypt 72 bytes 限制與 dummy hash 防時間差列舉、上傳檔 UUID 命名與路徑限制、CSP `script-src 'self'`、CI 權限 `contents: read`。

## 7. 覆蓋率

- 覆蓋單元 29 個：**covered 21、candidate 8、blocked 0、deferred 0**。
- 8 個 candidate 單元收斂成 5 個 fingerprint（同一根因合併）；每個都經過「獨立驗證（Phase 3）」＋「最終複查（Phase 5）」兩輪不同代理檢查。
- 覆蓋評審：兩次 post-wave critic、一次 final-clean critic（因額度中斷重跑一次），最後回報沒有缺漏的單元。
- 沒有發現問題的範圍：顧客訂單越權（IDOR）、上傳、前端 XSS/redirect、SQL injection／錯誤訊息洩漏、管理員權限控制、JWT、註冊、CI/Docker/備份、主機維運／SSH／ACME、物流空白金鑰。
- `findings.json` 與 `coverage-ledger.json` 均通過 skill 附的 validator。
