# 任務紀錄與注意事項

每個任務完成後在這裡記錄：**和 PLAN 不同的決定**、**刻意沒做的**、**之後要注意的事**。
review PR 時搭配這份看；上線前（D08）再整份檢查一次。

狀態標記：🔲 待決定／待處理　✅ 已處理　ℹ️ 僅供參考

---

## 目前進度與下一步（2026-11-30 更新）

**已完成**
- PLAN 的 B、F、A、R（R03 只有設計文件）、M、P 系列，以及 D06（CI）
- **展示站**：<https://mamashop-demo.vercel.app>（Vercel＋Render＋Neon，展示帳號 `test001@example.com`，見 README），綠界測試環境的付款、電子地圖已實際確認
- **正式站（目前當測試站）已上線**：Oracle Cloud 大阪，A1 1 OCPU／6 GB（已升級 Pay As You Go、設好預算警示），網址是 DuckDNS 的免費子網域、HTTPS
  - D01 主機設定（`check-server.sh` 全部通過，Oracle 的差異見 `D01-server.md` 附錄）；預設的 `ubuntu` 帳號保留當備用入口
  - D02 用 DuckDNS 代替買網域
  - D03 部署（ARM，後端建置 1 分 25 秒）
  - D04 HTTPS（Let's Encrypt，每天 04:17 檢查續期）
  - 綠界**測試環境**：電子地圖、測試卡付款、付款通知、物流單都實測過（見下一節）
  - D05 備份：每天 03:30，主機保留 14 天、Google Drive 保留 30 天；還原演練通過

- D06 後續：main 分支保護（2026-11-30，GitHub 網頁設定）：必須透過 PR、三個 CI 檢查（後端測試／前端 lint、測試、建置／建置正式環境映像檔）通過才能合併、管理員也要遵守、禁止 force push 與刪除；不需要審核（一個人開發，GitHub 不能審核自己的 PR）
  - ℹ️ Claude 的雲端工作階段不能改 repo 設定（GitHub API 回 403），所以分支保護要在網頁上設定；Claude 可以用唯讀 API 確認
  - ℹ️ 緊急需要直接改 main：Settings → Branches 暫時取消「Do not allow bypassing」，改完記得勾回來

- D07 外部監控：UptimeRobot 監控首頁與後端健康檢查，停掉後端實測過通知（SSL 到期提醒要付費，沒設定）

**目前暫停在這裡（2026-11-30）**：測試站持續運作（每日備份、續期、監控都是自動的），暫時不正式營業。
下次回來從 **D08 的「測試站階段要做」** 開始（清單在本文件下一節）：先改預設管理員密碼並清空 `.env` 的 `ADMIN_PASSWORD`，再用真的手機實測、請家人試用；決定正式營業時再做「正式營業前要做」。

**平常偶爾看一下**：UptimeRobot 有沒有寄 Down 通知；Oracle 的 Cost Analysis 是 0；`tail -5 ~/backup.log`、`tail -5 ~/renew-cert.log` 最後一行正常；更新網站：`bash ~/mamashop/deploy/scripts/update.sh`（D03 第 6 節；會先備份、等健康檢查，失敗時告訴你怎麼退回上一版）

**正式營業前要做**：買網域（換網域：DNS、`DOMAIN`、`SITE_URL`、重新申請憑證）；和綠界簽約，`.env` 換成正式商店資料並**刪掉**兩個 `-stage` 網址；寄信服務（`MAIL_*`）；`shop.js` 填真實商店資料；評估是否從 Oracle 免費主機搬到付費 VPS（免費主機可能被回收，換主機照 D05 第 6 節還原）

---

## 正式站目前接綠界「測試環境」（2026-11-30）

- 正式站主機現在是測試站（作品集、給家人看），`deploy/.env` 用綠界**公開的測試商店**（和本機 `.env.example`、展示站相同），不會真的扣款或寄件
- ⚠️ 正式設定（`docker-compose.prod.yml`）的網址**預設是綠界正式環境**，所以 `.env` 另外加了 `ECPAY_CASHIER_URL`、`ECPAY_LOGISTICS_API_URL` 兩個 `-stage` 網址。只填測試商店資料而沒加這兩行的話，會拿測試商店去打正式環境，簽章一定失敗
- 🔲 **正式營業時**：換成正式商店的 MerchantID／HashKey／HashIV，並**刪掉**這兩行 `-stage` 網址（`.env` 裡有註解提醒）
- ℹ️ 和展示站不同，正式站有 RabbitMQ：沒付款的線上訂單 30 分鐘後會自動取消

---

## 修正：快取測試偶爾失敗（Redis 快取寫入是非同步的）（2026-12-02）

**現象**：`ProductCacheIntegrationTest.detail_isCached` 在 CI 偶爾失敗（第二次是 PR #65，只改了設定檔）：第一次讀商品存進快取，用 SQL 改資料庫，第二次讀應該拿到快取裡的舊名稱，卻拿到資料庫的新名稱，也就是快取裡的資料不見了。

**排查**：
1. 之前推測「Redis 回應超過 0.5 秒逾時」：但這次 CI log 在失敗的時間點沒有任何快取錯誤（逾時會被 `LoggingCacheErrorHandler` 記 WARN），推測不成立
2. 注意到測試的 `clearCaches()` 用 `clear()`，R01 就記過「`clear()` 可能延後執行」，正式程式因此改用 `invalidate()`，但測試沒改
3. 用 `javap` 看 Spring Data Redis 4.1.2 的 `DefaultRedisCacheWriter`：`clear`、`put`、`evict` 在「非同步寫入」開啟時都交給背景執行（回傳 `CompletableFuture` 就不管了）；`invalidate`、`evictIfPresent`、`putIfAbsent` 才是同步的。預設就是非同步寫入（要呼叫 `immediateWrites()` 才會同步）
4. 寫一個臨時的實驗測試各跑 300 次：

| 寫法 | 存入後馬上讀不到 | clear／invalidate 後重新存入、再讀不到 |
|---|---|---|
| 原本（非同步寫入、`clear()`） | 0 | **264** |
| 非同步寫入、改用 `invalidate()` | 0 | **2**（存入本身也是非同步） |
| `immediateWrites()` | 0 | **0**（`clear()` 也是 0） |

**原因**：每個測試開始前的 `clearCaches()` 用非同步的 `clear()`，背景的刪除偶爾晚於測試自己存進快取，把剛存的資料刪掉。CI 機器忙的時候比較容易撞上。

**修正**：
- `ProductCacheConfig`：快取寫入改成 `immediateWrites()`（同步）。正式環境的行為因此可預期：呼叫完就生效；寫入失敗也會交給 `errorHandler()` 記 log（非同步寫入的失敗不會）
- 測試的 `clearCaches()` 改用 `invalidate()`，和正式程式的原則一致
- 驗證：快取兩個測試類別連跑 5 次、整套後端測試都通過

**代價與注意**：
- 每次寫入快取多等一次 Redis 回應（同一台主機約 1 毫秒），家庭小店可以忽略
- Redis 連不上（連線被拒絕）時一樣很快失敗（`ProductCacheRedisDownTest` 1.3 秒）；比較極端的是 Redis 卡住不回應，每次寫入最多多等 0.5 秒逾時。Redis 和網站在同一台主機，機會很低
- ℹ️ 教訓：Spring 的 `Cache` 介面明寫 `put`、`evict`、`clear`「可以延後或非同步執行」，要「呼叫完就生效」用 `putIfAbsent`、`evictIfPresent`、`invalidate`，或像這次一樣讓整個快取同步寫入
- ℹ️ 偶爾失敗的測試不要只是重跑：這次重跑讓 PR #65 先合併，但同一天就查出了真正的原因

---

## 店名改成「達玲手作」（2026-12-02）

- 顧客看得到的店名集中在兩個地方：前端 `frontend/src/config/shop.js` 的 `name`（網站標題、前台與後台的店名、隱私權政策）、後端 `common/ShopInfo.java` 的 `NAME`（通知信主旨與署名、綠界付款頁的交易說明、物流單的商品名稱）；另外 `frontend/index.html` 的 `<title>` 是程式載入前顯示的，也要一起改
- 專案、repo、套件（`com.mamashop`）、資料庫、主機資料夾的名稱維持 mamaShop：顧客看不到，改了容易出錯
- 綠界物流的商品名稱改成中文「達玲手作商品」：用綠界測試環境實際建立一張物流單確認可以（`ECPAY_SANDBOX_TEST=true` 跑 `EcpayLogisticsSandboxTest`）
- ℹ️ 店名不放孩子的名字：店名會出現在網站、通知信、綠界交易紀錄、物流單上
- 🔲 營業前到智慧財產局商標檢索確認「達玲手作」沒有人在同類商品註冊

---

## 修正：綠界的通知被回 406，付款成功但訂單停在待付款（2026-11-20）

**現象**：展示站用測試卡付款，綠界顯示「付款成功」，訂單卻一直是待付款，過了一天也沒變（綠界的重送也一樣失敗）。

**原因**：付款通知與物流通知的 `@PostMapping` 寫了 `produces = text/plain`。這個設定不只是「回應的格式」，Spring 還會拿它和請求的 `Accept` 比對；綠界送通知時帶的 `Accept` 不包含 `text/plain`，比對不到就直接回 **406**，根本沒進到我們的程式。Render 的 Log 只看得到 `HttpMediaTypeNotAcceptableException`，沒有任何「綠界」相關的紀錄。

**為什麼之前沒發現**：測試用 MockMvc、手動用 curl 模擬通知，都沒有帶 `Accept`（curl 預設是 `*/*`），所以都通過。本機收不到綠界的真實通知，展示站是第一次真的收到。

**排查過程**（面試可以講）：
1. 用 curl 直接打展示站的通知網址：回「檢查碼錯誤」，代表 Vercel → Render → 後端是通的
2. 用展示帳號自己刷一筆測試卡，重現「付款成功、訂單沒變」
3. Render 的 Log 在付款的同一秒出現 `HttpMediaTypeNotAcceptableException`
4. 用 curl 帶不同的 `Accept` 打：`*/*` 回 200，`text/html`、`application/json` 都回 406，確定原因
5. 先寫一個帶 `Accept: text/html` 的測試，確認它失敗（406），修好後通過

**修正**：
- 拿掉 `produces`，改用 `EcpayReply.plainText()` 在回應裡直接指定 `Content-Type: text/plain`。已經指定 Content-Type 時，Spring 就不再依 `Accept` 協商
- 付款通知、物流通知各加一個帶不同 `Accept` 的測試
- 電子地圖的門市回傳（`cvs-map-reply`）回的是 303 轉址、沒有 body，不受影響（展示站選門市本來就正常）

**之後要注意**：
- ℹ️ 給外部系統呼叫的 API，不要用 `produces` 限制回應格式；對方帶什麼 `Accept` 我們控制不了
- ℹ️ `GlobalExceptionHandler` 把這類 4xx 記成 debug，所以 Log 裡只看得到「處理例外時又失敗」的 WARN，看不出原始原因。這次沒改，留意 Log 裡的 `HttpMediaTypeNotAcceptableException`
- 🔲 merge、Render 部署完後，在展示站再刷一次測試卡確認；之前卡住的測試訂單 `M2611197159321439`（展示帳號）確認後取消

---

## 展示站打開綠界測試環境（2026-11-19）

- `render.yaml` 加上綠界**公開測試商店**的金流與物流環境變數（和根目錄 `.env.example` 相同的值，綠界公開給所有開發者，不算機密），展示站結帳可以選線上付款、超商取貨用電子地圖選門市、後台可以建立物流單
- ℹ️ 只因為是公開的測試值才寫進 `render.yaml`；正式站的商店代號與金鑰一律放主機的 `.env`，不進版控
- ℹ️ 展示站沒有 RabbitMQ：沒付款的線上訂單不會逾時取消，要後台手動取消
- ℹ️ Render 休眠時綠界的通知可能逾時失敗，綠界會重送
- ✅ 2026-11-19 在展示站實際確認：7-11 電子地圖選門市、線上付款（測試卡）、付款後訂單變成已付款，都正常

---

## 尚未 review 的 PR

PR #1–#17 已 merge，但你還沒看過。B 系列完成後一起研究。建議依序看，每個 PR 的重點列在下方各任務。

| PR | 任務 | 狀態 |
|---|---|---|
| [#1](https://github.com/ZDYoyoyo/mamaShop/pull/1) | 更新 PLAN（付款、運送、訂單狀態） | 已 merge，未 review |
| [#2](https://github.com/ZDYoyoyo/mamaShop/pull/2) | B00 repo 結構 | 已 merge，未 review |
| [#3](https://github.com/ZDYoyoyo/mamaShop/pull/3) | B01 初始化後端 | 已 merge，未 review |
| [#4](https://github.com/ZDYoyoyo/mamaShop/pull/4) | B02 Schema | 已 merge，未 review |
| [#5](https://github.com/ZDYoyoyo/mamaShop/pull/5) | B03 Entity | 已 merge，未 review |
| [#6](https://github.com/ZDYoyoyo/mamaShop/pull/6) | B04 共用基礎 | 已 merge，未 review |
| [#7](https://github.com/ZDYoyoyo/mamaShop/pull/7) | B05 商品查詢 API | 已 merge，未 review |
| [#8](https://github.com/ZDYoyoyo/mamaShop/pull/8) | B06 會員與 JWT | 已 merge，未 review |
| [#9](https://github.com/ZDYoyoyo/mamaShop/pull/9) | 新增本文件 | 已 merge，未 review |
| [#10](https://github.com/ZDYoyoyo/mamaShop/pull/10) | B07 後台商品管理＋圖片上傳 | 已 merge，未 review |
| [#11](https://github.com/ZDYoyoyo/mamaShop/pull/11) | B08 建立訂單 | 已 merge，未 review |
| [#12](https://github.com/ZDYoyoyo/mamaShop/pull/12) | B09 顧客訂單功能 | 已 merge，未 review |
| [#13](https://github.com/ZDYoyoyo/mamaShop/pull/13) | B10 後台訂單管理 | 已 merge，未 review |
| [#14](https://github.com/ZDYoyoyo/mamaShop/pull/14) | B11 測試 | 已 merge，未 review |
| [#15](https://github.com/ZDYoyoyo/mamaShop/pull/15) | B12 Docker 化 | 已 merge，未 review |
| [#16](https://github.com/ZDYoyoyo/mamaShop/pull/16) | B13 API 文件 | 已 merge，未 review |
| [#17](https://github.com/ZDYoyoyo/mamaShop/pull/17) | B14 管理員帳號管理 | 已 merge，未 review |

> #10～#17 已依序 merge。
>
> #18 之後（F、A、D、R、M、P 系列，到 #45）也都已 merge、還沒 review。每個任務的設計重點、踩到的坑在下方對應的段落；**建議優先看 B08、R02、P01、P03**（交易、併發、鎖、對外部系統的簽章驗證）。

---

## 上線前一定要處理（D08 檢查清單）

> 2026-11-30 整理：正式站主機已上線，目前當**測試站**（作品集、給家人看）。分成「已完成」「測試站階段要做」「正式營業前要做」。

**已完成**
- ✅ `JWT_SECRET`、`DB_PASSWORD`、`RABBITMQ_PASSWORD` 都在主機上用 `openssl rand` 重新產生（D03），整份 `.env` 存在密碼管理器
- ✅ 正式環境沒有 `APP_PROFILE=dev`（compose 固定為空，上線後分類是空的，沒有測試商品）
- ✅ 上傳目錄掛 Docker volume，並納入每日備份（D03、D05）
- ✅ 備份：每天 03:30、主機保留 14 天、Google Drive 保留 30 天，還原演練通過（D05）
- ✅ 外部監控：UptimeRobot 監控首頁與後端，實測過通知（D07）
- ✅ GitHub main 分支保護（D06）
- ✅ 登入失敗次數限制（見文件最後的「登入失敗次數限制」）
- ✅ 綠界**測試環境**在 HTTPS 網域上實際走過：電子地圖、測試卡付款、**付款通知真的送到主機**、建立物流單、列印寄件單

**測試站階段要做**
- ✅ **改預設管理員密碼**（2026-12-06 店家已改）：後台「管理員」→ 重設密碼，存回密碼管理器；之後把 `deploy/.env` 的 `ADMIN_PASSWORD=` 清空（`AdminAccountInitializer`：帳號已存在就不會再用它，留空會略過）
- 🔲 **真的手機實測**：iPhone 與 Android 各走一次完整流程（瀏覽、註冊、購物車、結帳、超商地圖、付款、我的訂單），特別留意 iPhone 點輸入框會不會放大、登入後有沒有回到結帳頁（F 系列只在模擬器測過）
- 🔲 **物流狀態通知**：付款通知已實際收到，物流狀態通知（寄件、到店、取件）還沒實際收到過。綠界測試環境的物流單不一定會自動推進狀態，可以在綠界測試後台找「模擬物流狀態」之類的功能試一次
- 🔲 **運費**：`shipping_methods` 是暫定值（宅配 100、超商 60），請家人確認後在後台「運費」調整
- 🔲 **請家人試用一週**，收集意見

**正式營業前要做**
- 🔲 **購物須知／退換貨政策／服務條款頁面**（程式工作，2026-12-02 列為待辦）：消保法的通訊交易規定與經濟部「零售業等網路交易定型化契約應記載及不得記載事項」要求公開經營者資訊（名稱、負責人、地址、電話、Email）、價格、運費、付款方式、退換貨方式；**7 天猶豫期**（現貨商品）；**客製化商品**可依「通訊交易解除權合理例外情事適用準則」排除，但要在下單前明確告知（結帳頁要有提示或勾選）。頁面內容請對照最新法規或找專業人士確認
- 🔲 **稅務**：網路銷售貨物月銷售額達營業稅起徵點（10 萬元）要辦稅籍登記；未達也要把收入併入綜合所得稅。正式營業前向國稅局或會計師確認，也會影響綠界簽約的身分（個人或商號）
- 🔲 **商品標示**：商品標示法；布製品依「紡織品標示基準」標示纖維成分、產地、洗滌方式（商品頁描述也寫上）
- 🔲 **網域**：買網域，DNS 指向主機，改 `DOMAIN`、`SITE_URL`，重新申請憑證（D04）
- ✅ **付款結果不明時先向綠界查詢再取消**（2026-12-17 記錄，2026-12-29 完成，見「付款結果不明：取消前先向綠界查詢」）
- 🔲 **綠界金流、物流簽約**：確認費用與撥款方式，`.env` 換成正式商店資料，並**刪掉** `ECPAY_CASHIER_URL`、`ECPAY_LOGISTICS_API_URL` 兩個 `-stage` 網址（見「正式站目前接綠界測試環境」）。先用正式商店刷一筆小額再退款確認
- 🔲 **寄信服務**（M01）：選好服務商（需要能設定 SPF／DKIM），填 `MAIL_*`，實際寄一封確認沒進垃圾郵件
- 🔲 **隱私權政策**：`frontend/src/config/shop.js` 填真實商店資料、`placeholder` 改 `false`，內容對照個資法再確認一次
- 🔲 **主機**：評估繼續用 Oracle 免費主機（可能被回收）或搬到付費 VPS（照 D05 第 6 節還原）
- 🔲 **HSTS 拉長**：HTTPS 穩定一兩週後，把 `max-age=86400` 改成 1 年（D04 第 8 節）
- 🔲 預設管理員的 Email：目前是佔位用的 `admin@mamashop.com`（別人的網域，只當登入帳號）。系統不能改 Email，營業前在後台「管理員」用自己的信箱**新增**一個管理員、確認能登入後，**停用**舊的那個

---

## 全域

- ℹ️ **Spring Boot 4.1.2**：原計畫 3.x，但 3.x 開源支援已結束，改用 4.x。網路教學多是 3.x，差異：starter 名稱拆細（`spring-boot-starter-webmvc`、`spring-boot-starter-flyway`）、Jackson 3（套件名 `tools.jackson`）、測試註解的套件路徑不同
- ℹ️ **`.env` 不要寫中文**：Spring 用 ISO-8859-1 讀 `.env`，中文會變亂碼（實際踩過，見 B06）
- ℹ️ **後端測試需要資料庫、Redis、RabbitMQ 在跑**：`docker compose up -d db redis rabbitmq mailpit` 之後才能 `mvnw test`（R01 之後要 Redis、M01 之後要 RabbitMQ；一開始只需要 `db`）
- ✅ **CI（D06）**：因為測試要連資料庫，GitHub Actions 要另外起 PostgreSQL service，或改用 Testcontainers　→ ✅ D06 已完成：CI 用 service container 啟動 PostgreSQL、Redis、RabbitMQ
- ℹ️ **跑測試會在本機資料庫建立預設管理員**：`@SpringBootTest` 啟動時會執行 `AdminAccountInitializer`，這一步不在測試交易內，不會 rollback（B06 之後）

---

## B00 建立 repo

- ✅ **沒有 `.gitattributes`**：Windows 上 Git 可能把 shell 腳本轉成 CRLF，放到 Linux 或 Docker 執行會失敗（D 階段的部署、備份腳本）。建議加一行 `* text=auto eol=lf`。`backend/` 裡 start.spring.io 附的那份只管 `mvnw`　→ ✅ 已加上根目錄的 `.gitattributes`（`*.sh` 一律 LF），見文件最後的「整體檢查」
- ✅ `frontend/.gitkeep`、`deploy/.gitkeep` 是佔位用的，F01、D03 放入檔案後刪除　→ ✅ 已刪除

## B01 初始化後端

- ℹ️ 資料庫帳密沒設定時，錯誤訊息會是 `password authentication failed for user "${DB_USERNAME}"`，看到這個就是 `.env` 沒讀到
- ℹ️ `spring.config.import` 同時讀 `./.env` 和 `../.env`：從 `backend/` 或 repo 根目錄啟動都可以
- ℹ️ `open-in-view: false`：Controller 裡不能再讀 Entity 的 LAZY 關聯，DTO 要在 Service 裡組好

## B02 Schema

- ℹ️ **和 PLAN 不同**：測試資料沒有放 `V2__seed_data.sql`，改放 `db/testdata/R__seed_data.sql`，只有 `dev` profile 會載入，避免正式環境出現假商品
- ℹ️ **已執行過的 migration 不能修改**（Flyway 會因 checksum 不符拒絕啟動）。要改 schema 請新增 `V2__...`。本機想重來可以 `docker compose down -v`
- ℹ️ 資料庫的 email UNIQUE 是區分大小寫的；程式一律轉小寫後存（B06）。**手動用 SQL 新增會員時也要用小寫**
- ℹ️ `payment_method` 目前只允許 `COD`，接金流（P01）時要寫 migration 修改 CHECK
- 🔲 超商品牌只有 7-11、全家、萊爾富、OK；要新增要寫 migration

### 和 B08 有關的限制

ℹ️ B08 原本計畫自己寫，後來改由 Claude 實作（B 系列完成後再整體研究）。


- `order_items` 有 `UNIQUE (order_id, product_id)`：購物車同一商品出現兩次要先合併數量
- `orders.status` 沒有預設值，建立時要明確設定 `PENDING_CONFIRM`
- `total_amount = items_amount + shipping_fee`、`subtotal = unit_price * quantity` 都是**完全相等**的 CHECK，`BigDecimal` 計算要精確
- 宅配必填 `shipping_address`；超商取貨必填品牌、店號、店名（資料庫 CHECK 會擋）

## B03 Entity 與 Repository

- ℹ️ **沒用 Lombok**：getter／setter 手寫
- ℹ️ 沒有覆寫 `equals`／`hashCode`：Entity 不要在存檔前放進 `HashSet`
- ℹ️ `updated_at` 由 Hibernate 的 `@UpdateTimestamp` 維護，**直接用 SQL 更新資料時不會自動更新**
- ℹ️ `OrderItem` 沒有自己的 Repository：透過 `Order.addItem()` 加入，存 `Order` 時一起存（cascade）
- ✅ 訂單狀態轉換規則（`canTransitionTo`）還沒寫，在 B09／B10 實作　→ ✅ B09／B10 已實作（`OrderStatus`）

## B04 共用基礎

- ℹ️ 回應格式：`{ success, data }` 或 `{ success, error: { code, message, fieldErrors } }`，HTTP 狀態碼照實回傳
- ℹ️ `DataIntegrityViolationException`（例如違反唯一鍵）沒有特別處理，會變成 500。**業務邏輯要先檢查**，例如註冊時先查 Email 是否存在
- ℹ️ 各模組的錯誤代碼（庫存不足、狀態不允許…）在實作該功能的任務加到 `ErrorCode`
- ℹ️ 錯誤訊息只有繁體中文，沒有做多語系

## B05 商品查詢 API

- ✅ **圖片網址**：B07 決定為 `/uploads/{image_path}`
- 🔲 **要不要讓顧客看到精確庫存**：目前回傳 `stock` 數字。可以改成只顯示「已售完」或「剩少量」，請和家人討論
- 🔲 **售完的商品**目前仍會出現在列表（`stock = 0` 但 `ON_SALE`），前端要顯示「已售完」；或改成不顯示
- ℹ️ 關鍵字只搜尋商品名稱，不搜尋描述
- ℹ️ 排序只有「新上架優先」，沒有價格排序（範圍外）
- ℹ️ 不存在的 `categoryId` 回傳空列表，不是 404
- ℹ️ Windows cmd 的 curl 送中文參數會亂碼，搜尋功能請用 Swagger UI（B13）或前端測

## B06 會員與 JWT

- ℹ️ **jjwt 0.13 + jjwt-gson**：jjwt 的 Jackson 模組還是 Jackson 2，為了不和 Spring Boot 4 的 Jackson 3 混用，改用 Gson 模組
- ℹ️ **401 和 404**：沒登入時打不存在的路徑會回 401，不是 404（Security 先擋）
- ℹ️ **沒有伺服器端登出**：token 在有效期限（預設 1 天）內都有效；要立刻讓某人失效，可以停用帳號
- ℹ️ **更換 `JWT_SECRET` 會讓所有人被登出**
- ℹ️ 密碼限制 8–72 個英數字或符號（不能用中文，BCrypt 72 bytes 上限）
- 🔲 **沒做**：refresh token、忘記密碼、Email 驗證（需要寄信，可以在 M01 之後再考慮）
- ✅ **前端 token 存放位置**：在 F01 決定（localStorage 有 XSS 風險，要評估）　→ ✅ F01 決定存 localStorage（理由與防護見 F01、F04）
- ℹ️ `/api/users/me` 是額外加的（PLAN 沒有列），用來驗證登入狀態，F04 也會用到

## B07 後台商品管理＋圖片上傳

新增的後台 API（都在 `/api/admin/**`，限 ADMIN）：

| API | 說明 |
|---|---|
| `GET/POST /api/admin/categories`、`PUT/DELETE /api/admin/categories/{id}` | 分類 CRUD |
| `GET /api/admin/products`、`GET /api/admin/products/{id}` | 商品列表（含下架，可依狀態篩選）、詳情 |
| `POST /api/admin/products`、`PUT /api/admin/products/{id}` | 新增、修改基本資料 |
| `PATCH /api/admin/products/{id}/status` | 上架／下架 |
| `PATCH /api/admin/products/{id}/stock` | 調整庫存（增減量） |
| `POST /api/admin/products/{id}/image` | 上傳／更換圖片（multipart，欄位 `file`） |
| `GET /api/admin/shipping-methods`、`PUT /api/admin/shipping-methods/{id}` | 運送方式與運費 |

- ℹ️ **和 PLAN 不同：庫存不能「直接設定成某個數字」**，只能用增減量調整（`{"delta": 5}`）。直接設定會覆蓋掉同時間顧客下單扣掉的庫存（lost update）。修改商品基本資料（PUT）也不會動到庫存
- ℹ️ **新商品預設下架**：建好、上傳圖片、確認無誤後再上架
- ℹ️ **商品不提供刪除**：舊訂單明細會參照商品，不賣了就下架
- ℹ️ **分類只能刪除沒有商品的**；分類名稱不能重複
- ℹ️ **運送方式不能新增或刪除**（種類由程式定義），只能改名稱、運費、啟用、排序；至少要保留一種啟用中
- ℹ️ 圖片只接受 **JPG、PNG、WebP**，上限 **10MB**；用檔案內容判斷格式，不相信副檔名
- ℹ️ 圖片檔名一律改成 UUID；換圖片時，舊檔在資料庫 commit 成功後才刪除，失敗則刪除新檔
- ℹ️ `/uploads/**` 不用登入就能讀（商品圖片本來就公開），瀏覽器快取 1 年（檔名不會重複，所以安全）
- ℹ️ 本機上傳的檔案在 `backend/uploads/`（已在 `.gitignore`）
- ℹ️ MockMvc 測試不會經過 Tomcat 的上傳大小限制，所以程式內也檢查一次大小；Tomcat 那層用 curl 實測過（11MB → 413）
- ✅ **iPhone 預設的 HEIC 格式不支援**：家人用 iPhone 拍照要把相機設成「最相容」，或在後台前端（A02）上傳前轉檔　→ ✅ A02：上傳前在瀏覽器轉成 JPG（Safari 可讀 HEIC；Chrome 讀不了時會提示）
- ✅ **照片的 EXIF 沒有移除**：手機照片可能含拍攝地點（GPS），在家拍的商品照會洩漏住址。建議 A02 上傳前在前端壓縮（用 canvas 重新輸出會去掉 EXIF），或之後在後端重新編碼　→ ✅ A02：上傳前用 canvas 重畫，EXIF（含 GPS）全部移除
- ✅ **沒有縮圖或壓縮**：手機照片動輒 3–5MB，列表頁會很慢。同樣建議 A02 上傳前壓縮　→ ✅ A02：上傳前壓縮（長邊 1600px、JPG 0.85）
- 🔲 **每個商品只有一張圖片**（PLAN 的 `image_path` 是單一欄位）；要多張圖需要新的資料表
- ℹ️ `ProductRepository.findAll(spec, pageable)` 加了 `@EntityGraph`，前台商品列表（B05）的查詢也會一起 JOIN 分類，查詢數仍是 2 個

## B08 建立訂單

完整設計說明：[`docs/B08-order-design.md`](B08-order-design.md)（併發、交易、回滾、實測結果、面試問題）

- ℹ️ `POST /api/orders`（需登入）。請求只有商品 id 與數量，價格一律以伺服器資料為準
- ℹ️ 扣庫存用條件更新 `WHERE stock >= :qty`，並依商品 id 排序避免死結。兩者都用「暫時改成錯誤寫法」實測過：錯誤寫法會超賣 5 倍／死結
- ℹ️ 訂單編號：`M` + 台灣日期 + 10 位隨機數（例如 `M2611128402719365`），對外不暴露資料庫 id
- ℹ️ 建立後狀態 `PENDING_CONFIRM`、付款 `COD`／`UNPAID`；寫入第一筆狀態紀錄（操作者＝顧客）
- ℹ️ **B11 的併發測試提前做了**（`OrderConcurrencyTest`：庫存 10、50 人搶，剛好 10 筆成功；另加死結測試）。B11 只剩 Service 單元測試與 Controller 權限測試
- ℹ️ 訂單相關測試沒有用 `@Transactional`（要測真正的 commit／rollback），資料在 `@AfterEach` 自己清除
- ✅ **重複送出**：連點兩下會建立兩筆訂單。F05 前端送出後要停用按鈕；R02 再從後端用一次性 token 擋　→ ✅ F05（送出後停用按鈕）＋R02（一次性識別碼）
- 🔲 **訂單編號重複**機率極低（同日 100 筆約百萬分之一），發生時整筆回滾並回 500，顧客重送即可
- 🔲 **下單後沒有通知**：家人要自己到後台看新訂單（A05 首頁概覽會顯示待確認數量；M01 才有 Email 通知）　→ 顧客的通知信 M01 已完成；**家人的「新訂單」通知還是沒有**
- ℹ️ 管理員帳號也能下單（沒有限制只有 USER 能買）
- ℹ️ 收件人手機只接受台灣手機格式（09 開頭 10 碼），市話不行

## B09 顧客訂單功能

| API | 說明 |
|---|---|
| `GET /api/orders?page=1&size=10` | 我的訂單（新到舊），含第一個商品名稱與總件數 |
| `GET /api/orders/{orderNo}` | 訂單詳情，含各狀態時間（前端畫進度用） |
| `POST /api/orders/{orderNo}/cancel` | 取消訂單，歸還庫存 |

- ℹ️ **狀態機集中**：`OrderStatus.canTransitionTo()` 定義所有合法轉換，`Order.transitionTo()` 是改狀態的唯一入口（同時記錄時間）。B10 的確認、出貨、完成也會走這裡
- ℹ️ **顧客只能取消「待確認／待付款」**；家人確認後就要聯絡賣家（管理員在出貨前都能取消，B10）
- ℹ️ **別人的訂單回 404 不是 403**；查詢條件直接帶 `userId`，不是查出來再比對
- ℹ️ **對外用 `orderNo`**，不用資料庫 id
- ℹ️ **取消與家人確認同時發生**：`orders` 的 `@Version` 樂觀鎖會讓後送出的那個失敗（409），不會「已確認卻被取消」也不會重複歸還庫存。測試：10 個執行緒同時取消同一筆訂單，只有 1 筆成功、庫存只加回一次
- ℹ️ 扣庫存／歸還庫存集中到 `OrderStockService`（B08 的扣庫存從 `OrderService` 搬過來），都用 `Propagation.MANDATORY`：一定要在呼叫端的交易內執行
- ℹ️ 取消時，就算商品已下架，庫存也會加回去
- ℹ️ **新增 `hibernate.default_batch_fetch_size: 50`**（全域設定）：LAZY 關聯改成批次用 `IN` 查詢。訂單列表實測：開啟 3 個查詢、關閉 7 個
- 🔲 **取消沒有填原因**：狀態紀錄的 note 固定是「顧客取消」。如果家人想知道原因，可以之後加選填欄位
- 🔲 **取消後沒有通知家人**（M01 之後）

## B10 後台訂單管理

| API（`/api/admin/orders`） | 狀態變化 | 附帶效果 |
|---|---|---|
| `GET /`、`GET /{orderNo}` | — | 列表可依狀態、運送方式篩選；詳情含下單會員、狀態紀錄、版本號 |
| `POST /{orderNo}/confirm` | 待確認／待付款 → 備貨中 | |
| `POST /{orderNo}/ship` | 備貨中 → 已出貨 | 必填物流單號 |
| `POST /{orderNo}/deliver` | 已出貨 → 已送達 | |
| `POST /{orderNo}/complete` | 已送達 → 已完成 | 付款狀態改為已付款（貨到付款在簽收時收錢） |
| `POST /{orderNo}/cancel` | 出貨前 → 已取消 | 歸還庫存 |
| `POST /{orderNo}/return` | 已出貨／已送達 → 已退回 | `restock` 決定是否歸還庫存 |

- ℹ️ **每個操作都要帶 `version`（畫面上看到的版本號）**：和伺服器不同就回 409「資料已被其他人修改，請重新整理」。前端（A04）每次操作後要用回應裡的新版本號
- ℹ️ **兩層防護**：版本號比對擋「畫面資料過時」（A 看著舊畫面按取消，B 剛確認）；`@Version` 擋「同一瞬間送出」。實測拿掉 `@Version`：10 個同時操作全部「成功」、互相覆蓋
- ℹ️ 每個操作都寫入狀態紀錄（操作的管理員、時間、備註）；退回時備註會自動加上「已歸還庫存／未歸還庫存」
- ℹ️ PLAN 原本寫「確認收款」，因為不收轉帳，改成「確認訂單」；收款在「完成」時一起標記
- ℹ️ 列表預設新到舊
- 🔲 **列表沒有關鍵字搜尋**（訂單編號、收件人、電話）：顧客打電話來時要用編號查詳情。需要的話 A04 時再加
- 🔲 **退回的訂單付款狀態維持「未付款」**；接金流（P01）後，已付款的訂單取消／退回要處理退款（`REFUNDED`）　→ P01 的做法：已付款的訂單取消／退回時，後台詳情頁提醒「到綠界後台退款」，退款是人工處理；**`REFUNDED` 目前程式不會設定**（沒有「標記已退款」的功能），見文件最後的「整體檢查」
- 🔲 **出貨後填錯物流單號無法修改**（只能在出貨時填一次）
- ✅ **送達／完成需要家人手動按**：超商取貨沒有串接物流狀態（P03 才自動）　→ ✅ 超商取貨：P03 依綠界物流通知自動更新；宅配：M02 送達 7 天自動完成（「已送達」仍要手動按）

## B11 測試

全部 **255 個測試**（`mvnw test`）。測試的分層：

| 類型 | 啟動什麼 | 例子 | 用途 |
|---|---|---|---|
| 純單元測試 | 什麼都不啟動（Mockito） | `OrderServiceTest`、`AdminOrderServiceTest`、`OrderStatusTest`、`ImageTypeTest` | Service 邏輯、狀態機；毫秒級 |
| Web 層切片 | 只有 Controller（`@WebMvcTest`） | `OrderControllerParamTest`、`ProductControllerTest` | 參數驗證、預設值、從 token 取 id |
| 整合測試 | 完整應用＋真的資料庫 | `CreateOrderIntegrationTest`、`AdminOrderIntegrationTest` | SQL、交易回滾、資料庫限制 |
| 併發測試 | 完整應用＋多執行緒 | `OrderConcurrencyTest` | 超賣、死結、樂觀鎖 |
| 權限總表 | 完整應用 | `AccessControlTest` | 32 支 API × 3 種身分 |

- ℹ️ **權限總表 `AccessControlTest`**：列出每支 API 是「公開／登入／管理員」，用未登入、顧客、管理員三種身分逐一驗證。另外會掃描所有已註冊的 API，**新增 API 沒加進總表，測試就會失敗**。之後每加一支 API 都要更新這張表
- ℹ️ **反向驗證**：把 `/api/admin/**` 暫時改成「登入即可」→ 21 個失敗；總表漏列一支 API → 完整性檢查失敗並列出漏掉的那支
- ℹ️ **修正了 B06 的偶發失敗測試**：竄改 JWT 的測試原本是換掉簽章最後一個字元，但那個字元有 4 個 bit 是 Base64 補位，`A` → `B` 只改到補位，簽章其實沒變，約 1/64 的機率測試失敗。改成竄改簽章中間的字元，並新增「把 payload 的會員 id 改成別人」的偽造測試
- ℹ️ 併發測試在 B08–B10 已經做了（庫存搶購、死結、重複取消、管理員同時操作）
- ℹ️ Controller 參數測試只關掉 Security filter，直接設定 `SecurityContextHolder` 模擬登入者
- ✅ **CI（D06）**：整合測試需要 PostgreSQL；GitHub Actions 要加 `services: postgres`，或改用 Testcontainers　→ ✅ D06 已完成
- 🔲 **沒有測試覆蓋率報告**（JaCoCo）；需要的話 D06 時一起加

## B12 Docker 化

- ℹ️ `backend/Dockerfile`：多階段建置。第 1 階段 `eclipse-temurin:21-jdk-alpine` 用 `mvnw` 打包；第 2 階段 `eclipse-temurin:21-jre-alpine` 只放 jar
- ℹ️ 先複製 `pom.xml` 下載依賴、再複製原始碼：只改程式碼時，依賴那一層直接用快取
- ℹ️ 以非 root 使用者 `spring` 執行；映像檔裡沒有原始碼、Maven、javac
- ℹ️ `-XX:MaxRAMPercentage=75`：JVM 依容器記憶體上限決定 heap
- ℹ️ `docker-compose.yml` 加入 `backend`：等 `db` 的 healthcheck 通過才啟動；容器內用 `DB_HOST=db` 連資料庫；上傳目錄掛 volume `uploads-data`
- ℹ️ 映像檔建置時**不跑測試**（測試需要資料庫），由 `mvnw test` 與 CI（D06）負責
- ℹ️ **`.env.example` 沒有新增變數**：compose 直接從 `.env` 取值傳給後端，只有 `DB_HOST` 在 compose 裡固定為 `db`
- ℹ️ `mvnw` 在 Windows checkout 時：`backend/.gitattributes` 已強制 LF 換行，Dockerfile 也會 `chmod +x`，不會因 CRLF 或權限在 Linux 容器裡執行失敗
- ℹ️ 在 Claude 的雲端環境驗證時，因為網路代理會重新簽 TLS 憑證，另外用一份「多信任代理 CA」的 Dockerfile 建置（只在暫存目錄，沒有 commit）。在你的電腦上直接用 `docker compose up --build` 即可
- 🔲 **映像檔約 400MB**（JRE + Spring Boot 依賴）。之後可以用 Spring Boot 的 layered jar 讓「只改程式碼」時推送更少的資料，D03 部署時再評估
- 🔲 **容器時區是 UTC**：log 時間會比台灣慢 8 小時（資料庫存的是 `TIMESTAMPTZ`，訂單編號也用台灣日期，資料本身不受影響）
- ✅ **沒有後端的 healthcheck**：D07 加入 Actuator 後再補　→ ✅ D07 已完成
- ✅ **正式環境的 compose 在 D03**：會加 Nginx、資料庫不對外開 port、`restart` 策略、log 輪替　→ ✅ D03、D07 已完成

## B13 API 文件

- ℹ️ springdoc-openapi 3.2.0（對應 Spring Boot 4）：自動從 Controller 產生 OpenAPI 規格與 Swagger UI；參數型別、驗證規則（`@Size`、`@Min`…）自動出現在文件上
- ℹ️ 每個 Controller 加 `@Tag`（中文分組）、每支 API 加 `@Operation(summary)`；需要登入的 Controller 加 `@SecurityRequirement`，Swagger UI 上會顯示鎖頭並自動帶 token
- ℹ️ `@AuthenticationPrincipal` 的參數不會出現在文件上（測試有驗證）
- ℹ️ **預設關閉**：`API_DOCS_ENABLED` 沒設定或為 false 時 `/swagger-ui.html`、`/v3/api-docs` 都是 404。本機 `.env` 設為 true
- ℹ️ 權限總表（`AccessControlTest`）排除了 API 文件的路徑，因為它們是否存在取決於設定；改由 `ApiDocsTest` 分別測開啟／關閉
- ℹ️ 新增 API 時記得加 `@Operation(summary = "...")`，否則 Swagger UI 只會顯示方法名稱
- 🔲 **沒有為每個錯誤情況寫回應範例**（例如 409 的內容），只有成功回應的結構；需要的話可以加 `@ApiResponse`
- 🔲 **如果想讓面試官線上試用 API**：可以在正式環境開啟，但建議另外加 Nginx 的 Basic Auth 保護，或只開展示站

## B14 管理員帳號管理

| API（`/api/admin/admins`） | 說明 |
|---|---|
| `GET /` | 管理員列表 |
| `POST /` | 新增管理員 |
| `PATCH /{id}/enabled` | 停用／啟用（不能停用自己） |
| `PUT /{id}/password` | 重設密碼 |

- ℹ️ **新增 Flyway V2**：`users.password_changed_at`。專案第一個 schema 變更，示範「不改 V1、新增 V2」
- ℹ️ **和 PLAN 不同（多做的）：重設密碼後，之前發出的 token 全部失效**。JWT 無狀態，伺服器不知道發過哪些 token；改成比對 token 的發行時間（`iat`）是否早於密碼修改時間。否則重設密碼後，被盜用的 token 仍可用到過期（最長 1 天），重設就失去意義
- ℹ️ 比對時把密碼修改時間取到「秒」（`iat` 只精確到秒），避免同一秒內改密碼又重新登入的新 token 被誤判
- ℹ️ **停用立即生效**：B06 的 Filter 本來就每次請求讀會員狀態
- ℹ️ 只管理 ADMIN 帳號；顧客帳號的 id 會回 404
- ℹ️ 不提供刪除：狀態紀錄還參照管理員帳號，刪了就不知道是誰操作的
- ℹ️ 密碼規則抽成 `@ValidPassword`（組合註解），註冊、新增管理員、重設密碼共用
- ℹ️ 反向驗證：拿掉 Filter 的密碼時間檢查 → `resetPassword_invalidatesTokensIssuedBefore` 失敗
- 🔲 **改自己的密碼不需要輸入舊密碼**：有人拿到已登入的電腦就能改密碼。之後可以加「修改自己的密碼」API 並要求舊密碼
- 🔲 **顧客沒有改密碼／忘記密碼功能**（需要寄信，M01 之後）
- 🔲 **管理員之間沒有權限分級**：任何管理員都能新增、停用其他管理員、重設任何管理員的密碼。家人使用沒問題；如果之後給其他人用，要加超級管理員角色

---

# 第 2 階段：前台

## F01 初始化前端

- ℹ️ 用 Vue 官方的 `create-vue` 建立（Vue 3.5、Vue Router 5、Pinia 4、Vite 8、Vitest、ESLint），再加 Axios
- ℹ️ **用 JavaScript，沒有用 TypeScript**：降低學習負擔。之後想加可以逐步轉換
- ℹ️ **Vite proxy**：開發時 `/api`、`/uploads` 轉給 `localhost:8080`，瀏覽器只看到 `localhost:5173`，不會遇到 CORS。前端程式一律用相對路徑 `/api`，正式環境由 Nginx 做一樣的轉發（D03）
- ℹ️ **`api/http.js`**（axios 攔截器）：自動帶 `Authorization`；成功時直接回傳 `data`；錯誤統一轉成 `ApiError`（`status`、`code`、`message`、`fieldErrors`）；401 時登出並導向登入頁，帶 `redirect` 參數。登入 API 自己的 401（密碼錯誤）要傳 `skipAuthRedirect: true`
- ℹ️ **token 存在 localStorage**（`stores/auth.js`）：重新整理、開新分頁都保持登入。風險是 XSS：Vue 預設會跳脫輸出、**專案不使用 `v-html`**、正式環境加 CSP（D03）。改用 httpOnly cookie 要改後端（CSRF 防護），目前不值得
- ℹ️ 路由用 `createWebHistory`（網址沒有 `#`）。**正式環境 Nginx 要設定 `try_files $uri /index.html`**，否則直接開 `/products/1` 會 404（D03）
- ℹ️ 首頁目前只顯示分類列表，用來確認整條連線是通的；F02 會換成真正的首頁。登入頁是空殼，F04 實作；需要登入的路由守衛也在 F04
- ℹ️ **npm 10 的 bug**：`npm install` 在解析選用的 peer dependency 時會出現 `Cannot read properties of null (reading 'edgesOut')`。已用 npm 11 產生 `package-lock.json`，**之後請用 `npm ci`**（照 lock 檔安裝，npm 10 也沒問題）
- ℹ️ `npm audit`：正式依賴 0 個漏洞；開發工具有 11 個 moderate（不會打包進網站）
- ℹ️ `frontend/.gitattributes`（create-vue 附的）已設定 LF 換行
- ✅ **UI 元件庫**：前台也用 Element Plus（F02 決定）
- ✅ **CI（D06）** 要加 `npm ci`、`npm run lint`、`npm run test:unit -- --run`、`npm run build`　→ ✅ D06 已完成

## F02 商品瀏覽

| 網址 | 頁面 |
|---|---|
| `/` | 首頁：搜尋、分類入口、最新上架 8 件 |
| `/products?categoryId=&keyword=&page=` | 商品列表：分類、關鍵字、分頁（每頁 12 件） |
| `/products/:id` | 商品詳情（下架或不存在顯示「找不到這個商品」） |

- ℹ️ **前台也用 Element Plus**（你選的第 1 種），**按需載入**（`unplugin-vue-components`）：只打包用到的元件，JS 約 145KB（gzip）
- ℹ️ **主題色改成棕色**：覆蓋 `--el-color-primary` 系列變數。選擇器要用 `html:root`，因為 Element Plus 的 CSS 晚載入，`:root` 會被它蓋回藍色（實際踩過）
- ℹ️ **篩選條件存在網址上**：重新整理、分享連結、按「上一頁」都正確。在某個分類裡搜尋時，會在該分類內搜尋
- ℹ️ **連續快速切換分類**：舊請求比新請求晚回來時會被丟掉，不會蓋掉正確結果（有測試）
- ℹ️ **元件結構**：`ProductCard`（一個商品）、`ProductGrid`（格狀列表＋載入骨架＋空狀態）、`ProductImage`（沒圖片顯示「暫無圖片」）、`CategoryChips`（可左右滑的分類按鈕）、`SearchBox`；API 呼叫集中在 `api/catalog.js`
- ℹ️ **商品描述用 `white-space: pre-wrap` 顯示換行，不用 `v-html`**（避免 XSS，有測試）
- ℹ️ 手機一排 2 個、平板 3 個、電腦 4 個
- ℹ️ 金額只用來「顯示」（`formatPrice`），前端不做金額計算
- 🔲 **庫存顯示規則**（待和家人確認）：售完顯示「已售完」、剩 5 件以下顯示「僅剩 N 件」、其餘不顯示。門檻在 `utils/format.js` 的 `LOW_STOCK_THRESHOLD`
- 🔲 **售完的商品仍會出現在列表**（淡化＋「已售完」標籤）。如果希望直接隱藏，要改後端查詢
- 🔲 **首頁的標語**「包包與布料／每一件都是家裡用心挑選、製作的商品」是暫定的，請家人提供正式文案
- ✅ **「加入購物車」按鈕**：F03 已加到商品詳情頁
- ℹ️ 測試踩到的兩個坑（已修正並在程式裡註解）：
  - `watch(..., { immediate: true })` 寫在它用到的 `let` 變數宣告之前 → 一進頁面就錯（真的 bug，瀏覽器裡也會壞）
  - `beforeEach(() => mock.mockReset())` 沒加大括號 → 回傳的函式被 Vitest 當成清理函式，每個測試結束都多呼叫一次

## F03 購物車

- ℹ️ **`stores/cart.js`（Pinia）**：品項存 `{ productId, name, price, imageUrl, stock, quantity, status }`，存在 localStorage（`mamashop.cart`）
- ℹ️ 加入同一商品會累加；數量限制在 1～庫存，且單一商品最多 99（和後端 B08 一致）
- ℹ️ **打開購物車頁時向後端更新每個商品**（`refresh()`）：改價、庫存不足（自動調低數量）、售完、下架都會提示。網路錯誤不改變狀態，避免誤判成下架
- ℹ️ **小計用「分」的整數計算**，避免 JavaScript 小數誤差（0.1 × 3）。金額只用來顯示，**結帳以後端計算為準**
- ℹ️ 售完／下架的品項會標示、不算進小計，可以刪除
- ℹ️ header 的購物車圖示顯示總件數（`el-badge`），Pinia store 改變時自動更新
- ℹ️ `ElMessage`（提示訊息）是函式不是元件，按需載入不會自動帶入，要在檔案裡明確 import 元件和樣式
- 🔲 **購物車不分會員**：存在瀏覽器，不需要登入；登出不會清空。同一台電腦換人用會看到上一個人的購物車（家用網站可接受；要分會員需要後端購物車 API）
- ✅ **「前往結帳」按鈕**：F05 已啟用
- 🔲 **購物車沒有跨裝置同步**（手機加的，電腦看不到）
- 🔲 每次打開購物車頁，每個品項各呼叫一次商品 API（品項多時請求多）；需要的話之後加後端「一次查多個商品」的 API

## F04 會員

| 網址 | 頁面 |
|---|---|
| `/login` | 登入（`?redirect=` 登入後回到原本的頁面） |
| `/register` | 註冊，成功後自動登入 |

- ℹ️ **路由守衛（`router/guards.js`）**：路由加 `meta: { requiresAuth: true }` 就需要登入，未登入導向 `/login?redirect=原網址`；`guestOnly`（登入、註冊頁）已登入時回首頁。目前還沒有需要登入的頁面，F05 結帳、F06 我的訂單會用到
- ℹ️ **前端守衛只是使用者體驗**：真正的保護在後端（沒有有效 token 一律 401）
- ℹ️ **防止 open redirect**：`safeRedirect()` 只接受站內路徑（`/` 開頭、不是 `//`），`/login?redirect=https://釣魚網站` 登入後會回首頁
- ℹ️ **打開網站時檢查 token**（`auth.loadProfile()`）：token 失效（過期、帳號停用、密碼重設）就安靜登出，不強制跳到登入頁；網路錯誤則保留登入狀態
- ℹ️ 登入 API 用 `skipAuthRedirect`：密碼錯誤的 401 不會觸發「token 失效 → 導向登入頁」
- ℹ️ 表單驗證規則（`utils/validation.js`）和後端一致：密碼 8～72 個英數符號、手機 09 開頭 10 碼；後端回傳的欄位錯誤（例如 Email 已註冊）顯示在對應欄位下方
- ℹ️ 登入只檢查有沒有填，不檢查密碼格式（不透露密碼規則給嘗試登入的人）
- ℹ️ header：已登入顯示名字（下拉選單：登出），未登入顯示「登入」
- ℹ️ **測試技巧**：Element Plus 表單驗證內部用 `setTimeout`，測試要用 `vi.waitFor(() => expect(...))` 等結果出現；「確認沒有送出」的斷言要放在「驗證訊息出現」之後，否則可能在驗證跑完前就檢查而誤判通過
- 🔲 **沒有「忘記密碼」**（需要寄信，M01 之後）
- 🔲 **沒有會員資料頁**（改名字、電話、改密碼）：範圍外，需要的話之後加
- ✅ **登入沒有次數限制**（後端 B06 已記錄）　→ ✅ 已完成，見文件最後的「登入失敗次數限制」

## F05 結帳

| 網址 | 頁面 |
|---|---|
| `/checkout` | 結帳（需要登入）：商品、運送方式、收件資訊、付款方式、預估總額 |
| `/checkout/complete/:orderNo` | 訂單完成（需要登入），向後端查詢訂單 |

- ℹ️ **未登入按「前往結帳」→ 登入頁 → 登入後自動回到結帳頁**（F04 的路由守衛）
- ℹ️ **只送商品 id 與數量**，價格與總額由後端計算；頁面上的金額標示「實際金額以訂單成立時為準」
- ℹ️ **送出時停用按鈕＋程式內再擋一次**：連點兩下只會送出一次（有測試）。後端的一次性 token 在 R02
- ℹ️ 進入結帳頁時先 `cart.refresh()` 更新價格與庫存；**下單瞬間庫存不足**（被別人買走）時顯示訊息並更新購物車，不清空
- ℹ️ 成功後**只移除已下單的品項**（售完、下架的留在購物車）
- ℹ️ 收件人預設帶入會員的姓名、手機，可以改（送禮）
- ℹ️ 宅配顯示地址欄位、超商取貨顯示超商／店號／門市名稱（`v-if` 切換，隱藏的欄位不會被驗證）；和後端 `@ValidShippingInfo` 一致
- ℹ️ 完成頁向後端查詢訂單（`GET /api/orders/{orderNo}`），重新整理也看得到，顯示的是後端實際成立的金額
- ℹ️ 實測：3 次完整流程（未登入 → 登入 → 結帳 → 完成）都成功，庫存 50 → 44，取消後恢復 50
- ✅ **超商門市要顧客自己查店號**（頁面提示到超商官網查詢）；電子地圖選店在 P02　→ ✅ P02：綠界電子地圖選門市（沒開電子地圖時才手動填）
- 🔲 **沒有「常用地址」**：每次都要重新填地址
- 🔲 **下單後家人不會收到通知**（M01）；顧客也沒有確認信　→ 顧客的確認信 M01 已完成；家人的通知還是沒有
- ℹ️ 驗證過程中曾有一次「登入後回到首頁而不是結帳頁」，之後重跑 5 次都無法重現，判斷是當時測試腳本在頁面切換時就操作造成的。上線前的手機實測（D08）請再留意一次

## F06 我的訂單

| 網址 | 頁面 |
|---|---|
| `/orders` | 我的訂單列表（需要登入），頁碼放在網址 `?page=`，每頁 10 筆 |
| `/orders/:orderNo` | 訂單詳情（需要登入）：進度、物流單號、商品、金額、收件與付款資訊、取消 |

- ℹ️ **只能看自己的訂單由後端保證**（B09：別人的訂單回 404，不是 403，不透露訂單存在）；前端看到 404 一律顯示「找不到這筆訂單」
- ℹ️ **進度條**：已下單 → 已確認 → 已出貨 → 已送達 → 已完成，每一步顯示時間；已取消／已退回不顯示進度，改顯示一行說明與時間。手機（< 640px）直向排列
- ℹ️ **取消只在「待確認／待付款」時顯示按鈕**，按下後再跳確認框。判斷規則和後端 `OrderStatus` 一致，但最後由後端決定：如果按下的瞬間家人剛好確認了訂單，後端回 409，前端顯示原因並**重新讀取訂單**，畫面變成最新狀態（有測試）
- ℹ️ **時間一律用台灣時間顯示**（`formatDateTime` 指定 `Asia/Taipei`），不受瀏覽器時區影響；用 `formatToParts` 自己組字串，避免不同瀏覽器的分隔符號不同，並用 `h23` 避免午夜顯示成 24 點
- ℹ️ 列表切換頁碼時，用「最後一次請求」判斷丟掉較慢回來的舊結果，避免快速換頁時畫面顯示錯頁
- ℹ️ header 登入後的下拉選單加上「我的訂單」；訂單完成頁加上「查看訂單」按鈕
- ℹ️ 實測（真實後端）：列表顯示兩筆訂單、備貨中的訂單完成 2 步且沒有取消按鈕、取消待確認訂單後顯示「已取消」與時間、不存在的訂單顯示「找不到這筆訂單」，瀏覽器無錯誤；測試資料先用管理員取消（還原庫存）再刪除
- 🔲 **沒有「再買一次」、沒有依狀態篩選**：範圍外
- 🔲 **取消不能填原因**：後端顧客取消 API 沒有原因欄位
- ✅ **訂單狀態改變不會通知顧客**（M01）　→ ✅ M01：下單、確認（或線上付款成功）、出貨會寄信；取消、送達、完成沒有
- ⚠️ **開發環境的小狀況**：Vite dev server 第一次用到新的 Element Plus 元件時會重新最佳化依賴並重新整理頁面，自動化測試剛好在這時候操作會失敗，重跑即可。正式版（`npm run build`）不會發生

## F07 手機版面

做法：用 Playwright 模擬手機（320px、375px 寬，觸控），逐頁檢查三件事：有沒有左右捲動（內容超出畫面）、輸入框字體是否小於 16px、可點的東西是否太小。頁面：首頁、商品列表、搜尋、商品詳情、購物車、結帳（宅配／超商）、我的訂單、訂單詳情、登入、註冊、404、header 下拉選單。

- ℹ️ **輸入框在觸控裝置上改成 16px**（`main.css`）：iPhone Safari 遇到小於 16px 的輸入框，點進去會自動放大整個頁面。用 `@media (pointer: coarse)` 判斷「用手指操作」，iPad 也適用；電腦維持 14px
- ℹ️ **沒有用 `maximum-scale=1` 關掉縮放**：那樣可以避免自動放大，但也讓看不清楚的人不能用兩指放大，對長輩不友善
- ℹ️ **購物車在 320px 寬會超出畫面**（右邊小計被擠出去）：窄螢幕改成小計放在數量下面靠右；grid 中間欄用 `minmax(0, 1fr)` 讓長商品名換行而不是撐寬
- ℹ️ **可點範圍加大**：header 的連結、名字、購物車至少 44px 高；購物車的數量按鈕改成預設大小、「刪除」加內距；分類按鈕從 small（24px）改成預設（32px）；結帳的運送方式改成大尺寸（40px）；「修改購物車」「← 我的訂單」加上下內距
- ℹ️ **名字很長時 header 不會被擠爆**：名字最多顯示 7 個字，超過顯示「…」（測試過 11 個字的名字在 320px 寬）
- ℹ️ 分類按鈕列在手機上本來就是可以左右滑動（F02），不算超出畫面
- ℹ️ 修改後 320px、375px 所有頁面都沒有左右捲動、沒有小於 16px 的輸入框；電腦版（1280px）外觀不變
- 🔲 **文字中的連結**（登入頁的「註冊」、商品詳情的分類、404 的「回首頁」）高度約 20px：是段落中的文字連結，維持原樣
- 🔲 **CSS 版面沒有自動化測試**：jsdom 不會真的排版，無法測寬度。檢查腳本是一次性的，之後改版面請用手機或瀏覽器的手機模式看一次
- ⚠️ **還沒在真的手機上測過**（雲端環境只能模擬）。上線前（D08）請用 iPhone 和 Android 各實際操作一次完整流程，特別是 iPhone 點輸入框不會放大

## F08 體驗細節

F02～F06 做頁面時已經有載入中（骨架畫面）、錯誤、空狀態，F08 把每一頁檢查一次，補上「出錯之後怎麼辦」：

- ℹ️ **載入失敗可以「重新載入」**（共用元件 `LoadError.vue`）：首頁、商品列表、商品詳情、結帳、訂單完成、我的訂單、訂單詳情。原本只顯示紅色錯誤訊息，顧客只能自己重新整理整頁（手機上不好找）
- ℹ️ **後端沒開或重新啟動中（502／503／504）**：顯示「伺服器暫時無法使用，請稍後再試」，不是「系統發生錯誤」。部署新版本時後端會重啟幾秒，這段時間進來的人會看到這個訊息，按重新載入就好
- ℹ️ **搜尋或分類沒有商品時**有「看全部商品」按鈕；沒有任何篩選條件時不顯示（已經是全部了）
- ℹ️ **購物車連不到後端時提示**「目前無法確認最新的價格與庫存，送出訂單時會再確認」。原本會安靜地顯示舊資料
- ℹ️ **登入過期時提示**「登入已過期，請重新登入」再導向登入頁；原本沒登入就進需要登入的頁面不會顯示這句
- ℹ️ **頁面程式下載失敗**（`router/chunkError.js`）：除了首頁，每一頁的程式是進到那一頁才下載。網路不穩或剛部署新版本（舊檔名已經不存在）時下載會失敗，原本畫面完全沒反應。現在會重新整理到要去的頁面（載入最新版本）；10 秒內又失敗就不再重整（避免無限重新整理），改顯示「頁面載入失敗，請檢查網路後再試一次」
- ℹ️ 實測（正式 build，`vite preview`，手機尺寸）：後端關閉 → 首頁顯示載入失敗 → 啟動後端按重新載入 → 顯示商品；搜尋不存在的字 → 看全部商品；擋掉購物車頁的程式檔 → 重新整理一次後顯示錯誤訊息；登入後讓 token 失效 → 點我的訂單 → 登入頁＋過期提示；瀏覽器無錯誤
- 🔲 **換頁時沒有頂端進度條**：每頁程式很小（幾 KB），目前感覺不到等待；網路很慢時才會注意到
- 🔲 **沒有離線提示**（例如「目前沒有網路」橫幅）：每個請求失敗時已經會說「無法連線到伺服器，請檢查網路」
- ⚠️ **部署注意（D03）：瀏覽器送 POST 時會帶 `Origin` header**。實測時前端在 4173 port、後端 CORS 只允許 5173，結果 GET 都正常、登入（POST）卻失敗。正式環境經過 Nginx 轉發時，後端看到的 Host 可能和 Origin 不同，Spring 會把它當成跨來源請求檢查：`CORS_ALLOWED_ORIGINS` 要設定成正式網域（例如 `https://example.com`），或讓 Spring 讀 `X-Forwarded-*` header（`server.forward-headers-strategy`）。上線前要實際測一次登入、下單

## A01 後台框架

| 網址 | 頁面 |
|---|---|
| `/admin` | 後台首頁（只有管理員）：A01 只有歡迎訊息，A05 加入概覽數字 |

- ℹ️ **兩種版面**：前台 header 從 `App.vue` 移到 `layouts/StoreLayout.vue`；後台用 `layouts/AdminLayout.vue`（左側選單＋上方列）。`App.vue` 只負責選版面：路由 meta 有 `layout: 'admin'` 就用後台版面
- ℹ️ **後台頁面一律是 `/admin` 的子路由**：權限標在 `/admin` 上（`requiresAuth`、`requiresAdmin`），子路由自動繼承，之後新增的後台頁面不會忘記加權限。有測試檢查沒有寫在 `/admin` 外面的後台路由
- ℹ️ **權限**：未登入 → 登入頁（登入後回到後台）；已登入但不是管理員 → 顯示「找不到這個頁面」、網址不變，不讓顧客知道有後台。**前端檢查只是體驗**，真正的保護是後端 `/api/admin/**` 回 403（B06）
- ℹ️ 角色來自登入時存的會員資料；打開網站時 `loadProfile()` 會向後端更新一次。就算有人改 localStorage 把自己改成 ADMIN，也只看得到空的後台框架，所有後台 API 仍然是 403
- ℹ️ **後台程式分開打包**（`() => import(...)`）：一般顧客不會下載到後台的程式
- ℹ️ **手機也能用後台**（家人多半用手機）：小於 768px 時選單收起來，按左上角「☰」從左邊滑出，點選單項目後自動關閉
- ℹ️ 管理員在前台的會員選單多一個「管理後台」；後台上方有「回前台」「登出」，後台登出後到登入頁
- ℹ️ 選單項目寫在 `AdminLayout.vue` 的 `ADMIN_MENU`，A02～A06 每個功能加一行
- ℹ️ 實測（正式 build）：未登入開 /admin → 登入頁 → 管理員登入回到 /admin、沒有前台 header；一般會員看不到「管理後台」、開 /admin 顯示找不到頁面；手機選單抽屜正常、沒有水平捲動；瀏覽器無錯誤
- 🔲 **沒有分角色權限**（例如只能看訂單、不能改商品）：目前只有 ADMIN 一種，PLAN 決定所有家人一起管理

## A02 後台商品管理

| 網址 | 頁面 |
|---|---|
| `/admin/products` | 商品列表（含下架）：搜尋、分類、狀態篩選、分頁；每列可以上下架、調整庫存、編輯 |
| `/admin/products/new` | 新增商品 |
| `/admin/products/:id/edit` | 編輯商品 |

- ℹ️ **列表用卡片式而不是表格**（el-table）：家人多半用手機，表格在手機上要左右捲動
- ℹ️ **上下架直接在列表用開關切換**；失敗時開關自動回到原本的位置（開關綁的是後端回傳的狀態）
- ℹ️ **庫存調整用「進貨／減少＋數量」**，送增減量給後端（B07 的決定，避免蓋掉同時間顧客下單扣的庫存）。對話框顯示「調整後」預覽，減到負數時不能送出；送出後以後端回傳的數字為準
- ℹ️ **庫存只在新增時填初始數量**；編輯頁只顯示目前庫存與狀態，提示到列表調整（PUT 本來就不會改庫存）
- ℹ️ **新增後是下架狀態**（B07 的決定），提示「確認無誤後在列表上架」
- ℹ️ **圖片在瀏覽器先處理再上傳**（`utils/image.js`），解決 B07 留下的三個問題：
  - 長邊縮到 1600px、存成 JPG（品質 0.85）：實測 4032×3024、7.7MB 的照片 → 1200×1600、888KB（測試圖是隨機雜訊，壓縮效果最差；一般照片會更小）
  - **EXIF 全部移除**（包含 GPS 拍攝地點）：canvas 重畫只留像素。實測上傳後伺服器上的檔案 EXIF 0 個欄位
  - 依照 EXIF 方向轉正（直拍的照片不會變橫的），實測正確
  - iPhone 的 HEIC：Safari 讀得懂，重新輸出就是 JPG。Chrome 讀不了 HEIC 時顯示「無法讀取這張圖片，請改用 JPG 或 PNG」
- ℹ️ **新增時圖片上傳失敗**：商品已經建立了，帶到編輯頁讓管理員重新選圖片（避免再按一次「建立」產生重複商品）。編輯時失敗則留在原頁、提示再按一次儲存
- ℹ️ **改了沒儲存就離開會先確認**（返回、點選單都算）
- ℹ️ 編輯頁的左側選單仍然亮「商品」（路由 `meta.menu`）
- ℹ️ 上架後前台搜尋得到、下架後搜尋不到，實測正確
- 🔲 **沒有刪除商品**（B07 決定不提供，不賣了就下架）
- 🔲 **分類選單用前台的 `/api/categories`**：A03 做分類管理時再看要不要改成後台 API
- 🔲 **沒有批次操作**（一次上下架多個）：商品數量少，用不到
- 🔲 **沒有防止兩個人同時編輯同一個商品**：後面儲存的會蓋掉前面的（商品沒有版本欄位，B07 沒加樂觀鎖）。家人同時編輯同一個商品的機會很低，庫存已經用增減量避免了真正會出錯的情況
- ⚠️ 上傳失敗的圖片或換掉的舊圖片由後端清理（B07）；測試時上傳的檔案已手動刪除

## A03 分類與運費設定

| 網址 | 頁面 |
|---|---|
| `/admin/categories` | 分類：列表（依排序）、新增、修改（名稱、排序）、刪除 |
| `/admin/shipping` | 運費設定：宅配、超商取貨各一張卡片，改名稱、運費、啟用、排序 |

- ℹ️ **分類新增與修改共用一個對話框**；新增時排序預設排在最後面。名稱重複（後端 409）顯示在名稱欄位下方
- ℹ️ **刪除分類先確認**；底下還有商品（包含下架的）時後端拒絕並說明原因
- ℹ️ **後端錯誤訊息修改**：`CATEGORY_HAS_PRODUCTS` 原本是「請先移動或**刪除**商品」，但商品不能刪除（B07），改成「分類底下還有商品（包含下架的），請先把商品改到其他分類」。後端 279 個測試全部通過
- ℹ️ **運送方式每張卡片各自儲存**；沒改東西時「儲存」不能按，改了可以「還原」。儲存失敗時保留輸入
- ℹ️ **只剩一種啟用中時，開關直接鎖住**並說明原因；後端也會檢查（兩位管理員同時各停用一種時，由後端擋下）
- ℹ️ 頁面上說明「修改運費只影響之後的新訂單」：訂單成立時就把運費存進訂單（B08）
- ℹ️ 運費輸入框只接受整數（台灣運費沒有小數）；後端仍接受兩位小數
- ⚠️ **修正 A02 的 bug：價格不是 10 的倍數時無法儲存**。Element Plus 的數字輸入框是原生 `<input type="number" step="10">`，瀏覽器內建的表單檢查認為 1299、1280.5 這種「不是 step 倍數」的值不合法，**直接擋下送出、手機上沒有任何提示**。A02 實測剛好用了 1280、1180 所以沒發現；A03 改運費 65 時發現。修正：有數字輸入框的表單加 `novalidate`，只用 Element Plus 的驗證規則。已實測存 1299.5 成功，並加了測試確認表單有 `novalidate`
- ℹ️ 登入、註冊頁的 Email 欄位（`type="email"`）也會被瀏覽器檢查，但瀏覽器會顯示提示，不算 bug，維持原樣
- ℹ️ 實測（正式 build、手機尺寸）：新增分類 → 前台出現在最後；改排序 0 → 前台排第一；重複名稱提示；刪除有商品的分類被拒；運費改 65 → 前台結帳的運費跟著變；停用宅配 → 前台只剩超商、超商開關鎖住；最後都還原
- ⚠️ 雲端環境的 Maven 快取曾記錄一次下載失敗（`junit-platform-launcher`），清掉 `~/.m2` 裡那個套件的 `.lastUpdated` 與 `_remote.repositories` 後恢復。本機遇到「present, but unavailable」可以用同樣方式處理
- 🔲 **分類沒有顯示商品數量**：後端分類 API 沒有回傳，刪除時才會知道底下有沒有商品
- 🔲 **排序要手動填數字**，沒有拖曳排序：分類只有幾個，填數字就夠了

## A04 後台訂單管理

| 網址 | 頁面 |
|---|---|
| `/admin/orders` | 訂單列表：狀態標籤、運送方式篩選、分頁（新到舊）；輸入訂單編號直接打開 |
| `/admin/orders/:orderNo` | 訂單詳情：進度、操作按鈕、商品金額、收件資訊、下單會員、狀態紀錄 |

- ℹ️ **操作按鈕依狀態顯示**（`utils/adminOrderActions.js`），和後端 `OrderStatus.canTransitionTo` 一致：待確認 → 確認／取消；備貨中 → 出貨／取消；已出貨 → 已送達／退回；已送達 → 完成／退回；結束的訂單沒有按鈕。前端只決定顯示哪些按鈕，規則仍由後端把關
- ℹ️ **每個操作都先跳對話框說明會發生什麼**（例如「確認後顧客就不能自己取消」「取消後商品加回庫存，無法復原」），可以填備註（記在狀態紀錄）。後台以「不會按錯」為優先
- ℹ️ **出貨必填物流單號；退回一定要選「是否加回庫存」**，沒有預設值，避免把損壞的商品加回去賣，或忘了把好的加回去
- ℹ️ **樂觀鎖（B10）在前端的處理**：操作時帶上畫面上的版本號；成功後用回應裡的新版本號。後端回 409（別人剛改過，或狀態已經不允許）時，提示原因並**自動重新讀取**，讓家人看到最新狀態再決定。實測：兩支手機同時打開同一筆待確認訂單，B 先確認、A 用舊畫面按取消 → A 看到「資料已被其他人修改」，畫面變成備貨中，訂單**沒有**被誤取消
- ℹ️ **查訂單編號**（B10 提到的需求）：列表上方輸入編號直接打開詳情，自動轉大寫、去掉空白；不需要改後端
- ℹ️ 收件人與下單會員不同時（送禮），列表顯示「王媽媽（王小明 訂）」
- ℹ️ 收件人與會員的電話可以直接點擊撥打（`tel:`），Email 可以點擊寄信
- ℹ️ 商品名稱連到後台的商品編輯頁
- ℹ️ 從列表點進詳情再按「← 訂單列表」，會回到原本的狀態標籤與頁碼（用 vue-router 記錄的上一頁）
- ℹ️ 狀態標籤沒有「待付款」：只有接金流（P01）後才會出現，到時再加
- ℹ️ 實測（正式 build、手機尺寸）：一筆訂單走完確認 → 出貨（沒填單號被擋）→ 送達 → 完成（付款狀態變已付款）；一筆退回並加回庫存（庫存 9 → 10）；兩人同時操作；狀態紀錄 5 筆含備註；測試訂單已刪除、庫存已還原
- 🔲 **列表沒有快速操作**（例如在列表直接按確認）：每筆都要點進詳情。訂單量不大，先確保每個操作都看過詳情再按
- 🔲 **沒有各狀態的數量**（例如「待確認 3」）：後端沒有提供，A05 概覽會顯示
- 🔲 **沒有列印出貨單／揀貨單**
- 🔲 **出貨後物流單號不能改**（後端 B10 的限制）

## A05 後台首頁概覽

新增的後端 API：`GET /api/admin/dashboard`（限 ADMIN，新的 `dashboard` 模組）

| 數字 | 怎麼算 | 點下去打開 |
|---|---|---|
| 待確認 | 狀態 = 待確認 | 訂單列表（待確認） |
| 待出貨 | 狀態 = 備貨中 | 訂單列表（備貨中） |
| 超商未取件 | 超商取貨、狀態 = 已送達（到門市、還沒完成） | 訂單列表（已送達＋超商取貨） |
| 今日訂單 | 台灣時間今天 00:00 之後建立（含之後被取消的） | 訂單列表（全部） |
| 最近退回 | 最近 30 天內退回 | 訂單列表（已退回） |
| 低庫存商品 | 上架中、庫存 ≤ 5（含售完），庫存少的在前，最多列 20 件 | 商品編輯頁 |

- ℹ️ **後端新增模組 `dashboard`**：概覽同時讀訂單與商品，不屬於任何一個既有模組。只有 controller／service／dto，沒有自己的 entity，查詢用 order、product 的 repository
- ℹ️ **一個 API 回傳所有數字**，而不是前端呼叫好幾次列表 API 再看 `totalElements`：少很多次請求，數字也在同一個交易裡算出來
- ℹ️ **每個數字都是 COUNT 查詢**（Spring Data 的 `countBy...` 衍生查詢），不載入訂單資料；先不做快取，R 系列壓測時再看
- ℹ️ **「今天」用台灣時間**：伺服器（Docker）時區是 UTC，直接用 `LocalDate.now()` 會在台灣早上 8 點才換日。改成算出「台灣今天 00:00」的 `Instant` 再和 `created_at` 比。注入 `Clock` 讓測試可以固定時間，單元測試驗證了台灣 00:30（UTC 前一天 16:30）已經算新的一天
- ℹ️ **「最近退回」只算 30 天**：退回的總數只會一直增加，沒有參考價值
- ℹ️ 低庫存門檻 5 和前台「僅剩 N 件」一致（後端 `AdminDashboardService.LOW_STOCK_THRESHOLD`、前端 `LOW_STOCK_THRESHOLD`，改的話兩邊一起改）；下架商品不算
- ℹ️ 待確認、待出貨、超商未取件**有數量時用橘色提醒**；今日訂單、最近退回只是資訊，不提醒
- ℹ️ 有「重新整理」按鈕與更新時間；重新整理失敗時保留原本的數字並顯示「更新失敗」
- ℹ️ 測試：單元測試（換日點、各項數量）＋整合測試（測試資料庫可能有其他資料，比較建立測試資料前後的差）＋權限矩陣加入新 API。後端 287 個測試全部通過
- ℹ️ 整合測試放在 `order` 套件，是為了共用 `OrderTestData`（package-private）
- ℹ️ 實測（正式 build、手機尺寸）：建立 3 筆測試訂單後，概覽數字和直接查資料庫的結果一致（今日 3、待確認 3、低庫存 3）；點數字打開正確篩選的列表；測試資料已清除、庫存已還原
- 🔲 **數字不會自動更新**：要按重新整理或重新進入頁面。之後有新訂單通知（M01）再考慮
- 🔲 **沒有營業額、圖表**：PLAN 沒有要求
- 🔲 `created_at` 單獨沒有索引（只有 `(status, created_at)` 和 `(user_id, created_at)`），「今日訂單」會掃整張表。訂單量小沒有影響，R00 壓測時再看要不要加

## A06 後台管理員帳號

| 網址 | 頁面 |
|---|---|
| `/admin/accounts` | 管理員列表、新增、停用／啟用、重設密碼（B14 的 API） |

- ℹ️ **自己的帳號標示「你」，沒有停用按鈕**（後端也會擋：`CANNOT_DISABLE_SELF`）
- ℹ️ **停用前先確認**（「對方會立刻無法登入」）；啟用不用確認
- ℹ️ **新增管理員**：Email、姓名、手機（選填）、初始密碼（輸入兩次）。依 B14 的流程，建立後請對方登入，再用「重設密碼」改成自己的密碼。Email 已註冊時錯誤顯示在 Email 欄位下方
- ℹ️ **重設密碼**：新密碼輸入兩次；對話框提醒「該帳號所有裝置的登入都會失效」
- ℹ️ **重設自己的密碼**：提醒「要用新密碼重新登入」；成功後目前的 token 已經失效（B14：發行時間早於密碼修改時間），所以直接登出並帶到登入頁（登入後回到管理員頁），不讓使用者在下一個動作才遇到莫名其妙的 401
- ℹ️ 不提供刪除（B14：狀態紀錄要保留是誰操作的）
- ℹ️ 有 Email 輸入框的表單加 `novalidate`（同 A03：只用 Element Plus 的驗證）
- ℹ️ 實測（正式 build、兩支手機）：新增管理員 → 對方登入成功；重設對方密碼 → 對方下一個動作被帶到登入頁並提示「登入已過期」、舊密碼不能登入、新密碼可以；對方重設自己的密碼 → 直接回登入頁；停用對方 → 對方下一個動作被登出、無法登入；測試帳號已刪除
- ⚠️ **被停用的帳號登入時看到的是「Email 或密碼錯誤」**：後端（B06）刻意不透露帳號是否存在或被停用。家人如果說「密碼明明是對的卻登不進去」，先到這裡看帳號是不是被停用了
- 🔲 **修改自己的密碼不需要輸入舊密碼**（B14 已記錄）：有人拿到已登入的手機就能改密碼
- 🔲 **沒有權限分級**（B14 已記錄）

> 第 3 階段（後台 A01～A06）完成。

---

# 第 4 階段：上線

## D01 主機

> 租主機需要你本人操作（付費、帳號），所以這個任務的產出是**操作指南＋設定檔＋檢查腳本**，在 Ubuntu 24.04 容器裡完整演練過。實際租好主機、照指南做完、`check-server.sh` 全部 PASS，才算完成。

| 檔案 | 用途 |
|---|---|
| `docs/deploy/D01-server.md` | 操作指南：產生金鑰（Windows）→ 建立 deploy 帳號 → 只允許金鑰登入 → ufw → 自動更新 → swap → 時區 → 檢查；含被鎖在外面的處理與常見問題 |
| `deploy/server/sshd-hardening.conf` | SSH 設定，放到 `/etc/ssh/sshd_config.d/01-mamashop-hardening.conf` |
| `deploy/scripts/check-server.sh` | 只讀檢查，每項 PASS／FAIL／WARN，有 FAIL 時結束代碼 1 |

- ℹ️ **SSH 設定放 `sshd_config.d/` 而不是改主設定檔**：系統更新時比較不會衝突，也容易還原（刪掉檔案就好）
- ⚠️ **檔名必須 `01-` 開頭**：sshd 同一個設定「先讀到的為準」，Ubuntu 雲端主機的 `50-cloud-init.conf` 會打開密碼登入。容器實測：取名 `99-` 時 `sshd -T` 顯示 `passwordauthentication yes`（設定被蓋掉）；取名 `01-` 才是 `no`
- ⚠️ **Docker 公開的 port 會繞過 ufw**（直接改 iptables）。D03 的正式環境只有 Nginx 公開 80、443，資料庫與後端不寫 `ports`。檢查腳本除了看 ufw，也用 `ss` 檢查「實際對所有網卡監聽的 port」，實測模擬 5432 對外開放時會 FAIL
- ℹ️ **檢查用 `sshd -T`（實際生效的設定）**，不是 grep 設定檔：多個設定檔互相覆蓋時，只有 `sshd -T` 是準的
- ℹ️ 指南的順序是為了**不把自己鎖在外面**：先建立 deploy 並確認能登入、sudo 正常，才關閉 root 登入；改 SSH 設定時保留舊連線、另開視窗測試；ufw 先允許 OpenSSH 再啟用
- ℹ️ 容器演練結果：強化前密碼登入、root 登入 FAIL；強化後實際 SSH 連線——deploy 金鑰登入成功、root 被拒、密碼登入被拒（不會問密碼）；檢查腳本全部 PASS（容器無法開 swap，只有 WARN）；shellcheck 沒有問題
- ℹ️ 主機規格建議 2GB 記憶體（最少 1GB＋swap）、Ubuntu 24.04 LTS、台灣／東京／新加坡
- 🔲 **沒有 fail2ban**：已經只允許金鑰登入，暴力猜密碼不會成功；log 會比較多但不影響安全。需要的話之後再加
- 🔲 **SSH 沒有換 port**：換 port 只能減少 log 裡的掃描紀錄，不增加安全性，還要多記一個 port
- 🔲 雲端廠商的防火牆（Security Group）依廠商不同，指南只提醒「也設定成只開 22、80、443」

## D03 正式環境部署

> 和 D01 一樣，實際部署要等主機。這個任務的產出是**正式環境的設定檔＋部署指南**，並且在本機用正式設定（`deploy/docker-compose.prod.yml`、正式的 Nginx 設定）完整跑過一次。

| 檔案 | 用途 |
|---|---|
| `deploy/docker-compose.prod.yml` | db、backend、web（Nginx）三個服務；只有 web 對外開 80 |
| `deploy/nginx/Dockerfile` | 多階段：Node 建置前端 → Nginx 映像檔（75MB） |
| `deploy/nginx/default.conf` | SPA 路由、快取、gzip、`/api` 轉發、`/uploads` 直接讀 volume、413 回 JSON |
| `deploy/nginx/security-headers.conf` | CSP、nosniff、X-Frame-Options、Referrer-Policy、Permissions-Policy |
| `deploy/.env.example` | 正式環境設定範本（`deploy/.env` 不進版控，`.gitignore` 已涵蓋） |
| `.dockerignore`（根目錄） | 前端建置 context 用 repo 根目錄，只放行 `frontend/`、`deploy/nginx/`（不把 `.env` 送進 Docker） |
| `docs/deploy/D03-deploy.md` | 安裝 Docker → deploy key 下載程式碼 → 建立 `.env` → 建置啟動 → 檢查 → 更新流程、常用指令、常見問題 |

### 設計

- ℹ️ **資料庫、後端完全不寫 `ports`**：只有 Docker 內部網路連得到（Docker 公開的 port 會繞過 ufw，D01）。實測：主機連不到 8080、`docker port` 顯示兩者都沒有公開
- ℹ️ **前端與 API 同一個網址**（Nginx 依路徑分流），瀏覽器不會遇到 CORS；`CORS_ALLOWED_ORIGINS` 設成網站網址只是保險
- ⚠️ **`SERVER_FORWARD_HEADERS_STRATEGY=native`（F08 留下的問題）**：Nginx 送 `X-Forwarded-Proto/Host/Port`，後端用 Tomcat 的 RemoteIpValve 讀取（只相信內部網段來的 header）。實測在 Docker 網路裡模擬 HTTPS：帶 `X-Forwarded-Proto: https` 時登入 200；不帶時同一個請求被 Spring Security 當成跨來源 → 403。D04 改成 HTTPS 後一定要有這個設定
- ℹ️ **商品圖片由 Nginx 直接讀 volume**（唯讀掛載），不經過 JVM；快取一年（檔名是 UUID）。`location /uploads/` 與 `alias /srv/uploads/` 都以 `/` 結尾，避免經典的 alias 路徑穿越設定錯誤；實測 `..`、`%2f` 都回前端首頁，讀不到其他檔案；目錄列表 403
- ⚠️ **Nginx 預設只收 1MB 的請求**，上傳圖片會 413。`/api` 放寬到 11MB（後端上限 10MB）；超過時 Nginx 回和後端相同格式的 JSON（預設是 HTML，前端只會顯示「系統發生錯誤」）。實測 7.7MB 上傳成功、12MB 回 413 JSON
- ℹ️ **`proxy_pass` 用變數＋`resolver 127.0.0.11`**：直接寫 `proxy_pass http://backend:8080` 只在 Nginx 啟動時查一次 IP，後端容器重建換了 IP 就一直 502，要重啟 Nginx。實測：強迫後端重建後 IP 從 .3 變 .5，重啟期間回 502，啟動完成後不用重啟 Nginx 就恢復 200
- ⚠️ **`add_header` 的繼承陷阱**：location 裡有自己的 `add_header`，外層的就全部不繼承。安全 header 抽成 `security-headers.conf`，每個 location 都 `include`
- ℹ️ **API 回應的 header 去重**：Spring Security 也會送 `X-Content-Type-Options`、`X-Frame-Options`，`/api` 用 `proxy_hide_header` 隱藏後端的，只留 Nginx 的一份（同一個 header 出現兩次，有些瀏覽器會整個忽略）
- ℹ️ **CSP**（F04 的 NOTES 提到「正式環境再加 CSP」）：`script-src 'self'`（Vite 建置的 index.html 沒有內嵌程式）；`style-src` 需要 `'unsafe-inline'`（Element Plus 用 style 屬性）；`img-src` 加 `data:`（圖示）、`blob:`（A02 上傳前預覽）。實測在手機尺寸走完整流程（首頁、註冊、下單、後台概覽、確認訂單、選圖預覽、上傳），**沒有任何 CSP 違規**
- ℹ️ **快取**：`index.html` no-cache（改版後重新整理就拿到新的 JS 檔名）；`/assets/` 檔名有 hash，快取一年 immutable；JS 有 gzip
- ℹ️ **後端記憶體上限 768MB**（`mem_limit`），JVM 依此用 75% 當 heap；避免吃光 2GB 主機的記憶體
- ℹ️ 正式環境 `APP_PROFILE` 空白（不載入測試資料）、`API_DOCS_ENABLED=false`（實測 `/v3/api-docs` 404）；第一個管理員由 `.env` 建立
- ℹ️ Compose 專案名稱 `mamashop-prod`：和本機開發（`mamashop`）的容器、volume 分開，在同一台電腦測試不會動到開發資料庫
- ℹ️ 指南建議**後端、前端分開建置**：2GB 主機同時跑 Maven 和 npm 容易記憶體不足

### 測試方式的限制

- ⚠️ 雲端開發環境的網路要透過代理伺服器，Docker 建置時：前端用「多信任代理 CA」的測試用 Dockerfile 建置成功（和正式檔案只差兩行）；後端的 Maven wrapper 用 busybox `wget` 下載 Maven，不支援這個代理的連線方式，所以改成在主機上建好 jar、用**和 `backend/Dockerfile` 相同的執行階段**建映像檔。`backend/Dockerfile` 的建置階段在 B12 已經驗證過。測試用的檔案都在 scratchpad，沒有 commit
- 啟動、Nginx、網路、volume、header 等 D03 新增的部分，都是用正式的 `deploy/docker-compose.prod.yml` 與 Nginx 設定測試

### 刻意沒做

- 🔲 **沒有零停機更新**：更新後端時約 10～20 秒回 502（前端顯示「伺服器暫時無法使用」）。家庭小店可以接受；需要的話之後用兩個後端容器輪流更新
- 🔲 **在主機上建置映像檔**：簡單但慢、吃記憶體。D06（CI）之後可以改成 GitHub Actions 建好映像檔、主機只負責下載
- 🔲 HTTPS、HSTS 在 D04；log 輪替、健康檢查在 D07；備份在 D05　→ log 輪替、健康檢查 D07 已完成；HTTPS（D04）、備份（D05）還沒做

## D06 CI（GitHub Actions）

`.github/workflows/ci.yml`：PR、推到 main、手動觸發時執行。三個 job 平行跑：

| Job | 做什麼 |
|---|---|
| 後端測試 | PostgreSQL 17 service container＋`./mvnw -B test`；失敗時上傳 surefire 報告（保留 7 天） |
| 前端 | `npm ci` → oxlint、eslint（只檢查不修正、警告也算失敗）→ vitest → `npm run build` |
| 正式環境映像檔 | 檢查 `docker-compose.prod.yml`（用範本＋假密碼）→ 建置後端、Nginx 映像檔 → `nginx -t` |

- ℹ️ **CI 的後端測試跑在全新的空資料庫、沒有 `APP_PROFILE`（不載入測試商品）、只靠環境變數**。先在本機用一樣的條件模擬：287 個測試全部通過，確認測試沒有偷偷依賴本機的測試資料；測試結束後資料庫 0 筆商品（測試自己建、自己清）
- ℹ️ **JWT_SECRET 每次隨機產生**（`openssl rand` 寫進 `$GITHUB_ENV`），不寫死在 workflow 裡
- ℹ️ **lint 只檢查**：`package.json` 的 `lint` 會 `--fix`，CI 裡自動修了也沒人看到，所以直接呼叫 `oxlint --deny-warnings`、`eslint --max-warnings 0`
- ℹ️ **docker job 補上 D03 在雲端環境測不到的部分**：GitHub 的機器沒有代理問題，`backend/Dockerfile` 的建置階段（Maven wrapper 下載）在這裡完整驗證
- ℹ️ 同一個 PR 推新 commit 時取消還在跑的舊執行（`concurrency`）；權限只給 `contents: read`；Maven、npm 都有快取
- ℹ️ 本機用 `actionlint` 檢查過 workflow 語法；compose config、`nginx -t` 兩個步驟也在本機模擬過
- 🔲 **還沒設定「CI 沒過不能合併」**：要在 GitHub repo → Settings → Branches → Add branch protection rule（`main`）→ 勾選 Require status checks to pass，選這三個 job。這是 repo 設定，需要你自己在網頁上勾
- 🔲 **沒有自動部署**（PLAN 寫「之後可加」）：主機（D01）還沒準備好。之後可以在 main 通過 CI 後，用 SSH 連到主機執行 D03 的更新指令；或在 CI 建好映像檔推到 GitHub Container Registry，主機只負責下載（比在 2GB 主機上建置快很多）
- ℹ️ **第一次執行的實際結果**：三個 job 約 1.5 分鐘全部通過；log 確認 `Tests run: 287, Failures: 0`、`No active profile set`（沒有載入測試資料）。推新 commit 時舊的執行被自動取消（concurrency 有效）
- ℹ️ 第一次執行時 GitHub 警告 `actions/checkout@v4`、`setup-java@v4` 用的 Node.js 20 已淘汰，改成 `@v5`（Node.js 24）
- 🔲 **action 用大版本標籤**（`@v5`）而不是固定的 commit SHA：比較好讀、會自動拿到修正版；代價是理論上 action 被竄改時會受影響。這個專案只用 GitHub 官方的 action，風險低

## D07 基本監控

| 項目 | 狀態 |
|---|---|
| 健康檢查 API `GET /api/actuator/health` | ✅ |
| Docker 健康檢查（db、backend、web）、web 等 backend healthy 才啟動 | ✅ |
| Docker log 輪替（每個容器 3 × 10MB） | ✅ |
| 外部定期檢查＋通知 | ⏳ 要等網站上線；`docs/deploy/D07-monitoring.md` 有 UptimeRobot 的設定步驟 |

- ℹ️ **新增依賴 `spring-boot-starter-actuator`**。只暴露 `health`；`show-details: never`（只回 UP／DOWN，不公開資料庫種類、硬碟空間）；關閉 Kubernetes 的 probes 群組（Spring Boot 4 預設會在回應加 `groups`，測試抓到的）
- ℹ️ **路徑改成 `/api/actuator`**（`management.endpoints.web.base-path`）：正式環境的 Nginx 已經把 `/api` 轉給後端，不用另外設定 Nginx
- ℹ️ Spring Security 只放行 `GET /api/actuator/health`；其他 actuator 端點維持「預設要登入」。就算是管理員，`env`、`heapdump` 等也是 404（沒有暴露）
- ℹ️ **權限另外測**（`HealthEndpointTest`，10 個）：AccessControlTest 的完整性檢查只掃 Controller，看不到 Actuator 的端點。後端測試共 297 個全部通過
- ℹ️ **Docker 健康檢查**：backend 用映像檔內建的 busybox `wget` 打 health（每 30 秒、連續 3 次失敗 → unhealthy、啟動後 60 秒內失敗不算）；web 打首頁；db 原本就有 `pg_isready`
- ℹ️ **log 輪替寫在 compose 裡**（YAML anchor `x-logging` 給三個服務共用），跟著版控走，不用另外改主機的 Docker 設定
- ℹ️ 實測（正式設定）：啟動順序 db healthy → backend healthy → web；經過 Nginx 打 health 回 `{"status":"UP"}`、其他端點 401；**停掉資料庫：health 約 30 秒後回 503 DOWN（等連線池逾時），backend 變 unhealthy；資料庫恢復後 backend 自己恢復 healthy，不用重啟**；三個容器的 log 設定都是 json-file 3 × 10MB
- ℹ️ 本機下載 actuator 時 Maven Central 回 429（請求太多，雲端環境的代理造成），等幾分鐘後恢復
- ⚠️ **`unhealthy` 不會自動重啟容器**：Docker 的 restart 只在程式結束時生效。實測資料庫恢復後後端會自己恢復，所以先不加自動重啟（例如 autoheal），避免問題在資料庫時一直重啟後端反而更亂
- 🔲 **資料庫斷線時 health 要等 30 秒才回應**（Hikari 預設的連線逾時）。外部監控會把「逾時」也當成掛掉，一樣會通知，所以維持預設；縮短逾時會影響尖峰時的正常請求（R00 壓測時再看）
- 🔲 **沒有收集 log、沒有指標儀表板**（例如 Prometheus＋Grafana）：家庭小店用不到，PLAN 也只要求「基本」監控

---

# 第 5 階段：Redis

## R00 壓力測試基準

| 檔案 | 用途 |
|---|---|
| `loadtest/products.js` | k6 腳本：40% 列表（1～5 頁、一半篩選分類）、10% 關鍵字搜尋、50% 詳情；只讀不寫 |
| `loadtest/seed.sql`／`cleanup.sql` | 1000 個測試商品（`LT-` 開頭）的建立與刪除；重複執行 seed 不會重複新增 |
| `loadtest/README.md` | 執行步驟（Windows cmd）、怎麼看結果、**基準數據與解讀** |

**基準（4 vCPU 雲端開發機、正式環境設定、1000 個商品、暖機 30 秒後各測 60 秒）**：

| VUS | QPS | p95 | p99 | 錯誤率 |
|---|---|---|---|---|
| 10 | 1,302 | 15.0 ms | 20.6 ms | 0% |
| 50 | 1,386 | 70.3 ms | 90.3 ms | 0% |
| 100 | 1,348 | 158.1 ms | 216.5 ms | 0% |

- ℹ️ **10 個使用者時 QPS 就飽和了**，之後只有回應時間增加。回應時間 ≈ 併發數 ÷ QPS（利特爾法則），實測吻合
- ℹ️ **瓶頸是 CPU**：50 VUS 時後端 153%、資料庫 103%、k6 54%、Nginx 31%，合計約 340%／400%。R01 的快取主要省下資料庫查詢（列表每次 2 個查詢、詳情 1 個）與一部分後端工作
- ℹ️ **k6 用 Docker 執行**（`grafana/k6:1.4.2`，固定版本），加入整套服務的 Docker 網路直接打 `http://web`：不用安裝 k6，Windows、Linux 指令一樣
- ℹ️ **打的是正式環境設定的整套服務**（經過 Nginx），不是直接打後端：比較接近上線後的實際路徑
- ℹ️ **固定 VUS、不等待**（constant-vus、沒有 sleep）：每次條件一樣，R01 才能公平比較；量的是「最多撐多少」而不是模擬真實顧客的瀏覽速度
- ℹ️ **先暖機 30 秒再測**：JIT 還沒編譯、資料庫快取是空的時候數字會特別差
- ℹ️ 腳本在 `setup()` 先抓分類與商品 id，不把 id 寫死；上架商品少於 100 個時直接停止並提示先執行 seed.sql
- ℹ️ 依 API 加 tag（list／search／detail），結果分開列；門檻：錯誤率 < 1%、列表與搜尋 p95 < 500 ms、詳情 p95 < 300 ms
- ⚠️ k6 的 `--summary-export` 在 Linux 會因為 k6 容器不是 root 而寫不進掛載的資料夾（permission denied）；README 改成把輸出導到檔案（`> loadtest\results\xxx.txt`），Windows、Linux 都可以用
- ⚠️ **數字只能和同一台機器、同樣步驟的結果比較**：k6 與服務在同一台機器互搶 CPU；正式主機（1～2 vCPU）的絕對數字會低很多
- ℹ️ 以實際需求來說，家庭小店的尖峰大約每秒幾個請求，目前的效能綽綽有餘；R00／R01 的目的是**量化快取的效果**
- 🔲 **沒有壓測結帳、後台**：寫入的效能瓶頸在資料庫鎖（B08 已用併發測試驗證正確性），PLAN 的 R00 只要求商品列表與詳情
- 🔲 **沒有在正式規格的主機上壓測**：要另外開一台同規格的測試主機（不能壓正式站）

## R01 商品快取（Redis）

### 做了什麼

- 新增 `spring-boot-starter-cache`、`spring-boot-starter-data-redis`；本機與正式環境的 compose 加上 `redis:7.4-alpine`（不寫硬碟、最多 64MB、`allkeys-lru`；正式環境沒有 ports）
- **讀取**：`ProductService` 的商品詳情（key＝id）與**沒有關鍵字的**列表（key＝`分類:頁碼:每頁筆數`）標 `@Cacheable`
- **清除**：`ProductCacheEvictor` 集中處理，三個地方呼叫：後台改商品（新增、基本資料、上下架、庫存、圖片）、訂單的庫存異動（`OrderStockService` 扣庫存、歸還庫存）、分類改名
- Redis 的 key 長這樣：`mamashop:productDetail::5`、`mamashop:productList::all:1:12`

### 設計（和傳統 Spring MVC 的差別：Spring Cache 抽象層）

- ℹ️ **`@Cacheable` 是 AOP**（和 `@Transactional` 一樣靠代理）：呼叫方法前先查快取，有就直接回傳、方法根本不執行。Service 的程式碼一行都不用改；換成 Caffeine 或關掉快取只要改設定。注意：同一個類別裡自己呼叫自己（self-invocation）不會經過代理，快取不會生效
- ℹ️ **不自己建立 CacheManager**，而是用 `RedisCacheManagerBuilderCustomizer` 調整 Spring Boot 自動建立的那個：`spring.cache.type=none` 就自動換成不快取的版本（測試用）
- ℹ️ **值用 JSON 存、每種快取指定型別**：record 是 final 類別，通用的 JSON serializer 不會在 JSON 裡記錄型別，讀回來是 Map 而轉型失敗；JDK 序列化要每個 DTO 實作 Serializable，也不好讀。用 Jackson 3 的 `JacksonJsonRedisSerializer` 指定型別，`redis-cli` 也看得懂內容
- ℹ️ **清除列表用 SCAN 不用 KEYS**（`BatchStrategies.scan`）：KEYS 在 key 很多時會卡住整個 Redis（單執行緒）
- ⚠️ **清除時用 `evictIfPresent()`／`invalidate()`，不用 `evict()`／`clear()`**：Spring 的 Cache 介面規定後兩者「可以延後或非同步執行」，呼叫完不保證已經清掉。**測試實際抓到**：用 `clear()` 時，改完庫存馬上查列表還是舊的
- ℹ️ **交易 commit 之後才清除**：commit 前清的話，別的請求可能在空檔讀到還沒 commit 的舊資料又存回快取；交易 rollback（例如庫存不足下單失敗）就不清。用 `TransactionSynchronization.afterCommit` 自己控制，而不是 RedisCacheManager 內建的 `transactionAware()`：內建的在 commit 後清除失敗時會把例外丟給呼叫端，變成「訂單成立了但顧客看到 500」
- ℹ️ **列表一律全部清除**：一個商品的變動可能影響很多頁（排序、上下架、分類篩選），逐頁計算容易出錯；家庭小店的商品變動不頻繁
- ℹ️ **關鍵字搜尋不快取**：關鍵字可以是任意文字，每個都存會塞滿 Redis（也可以被拿來攻擊），命中率又低
- ℹ️ **Redis 掛掉時網站照常運作**：`LoggingCacheErrorHandler` 讓快取讀寫失敗只記 log、改查資料庫；清除失敗也只記 log；連線逾時 0.5 秒，不會把網站拖慢；**健康檢查排除 Redis**（`management.health.redis.enabled=false`），快取掛了不會讓整個網站被判定為 DOWN
- ℹ️ **TTL 10 分鐘**：正常情況下變動時就清除，TTL 是保險（例如直接改資料庫、或清除失敗時）
- ⚠️ **一個已知的小空檔**：商品在 commit 後、清除前的極短時間內，如果有人剛好讀到舊資料並存回快取，舊資料會留到 TTL（最多 10 分鐘）。只影響顯示的庫存數字；**下單時的庫存檢查在資料庫（B08 的條件更新），不受快取影響，不會超賣**

### 測試

- ℹ️ **其他測試預設不快取**（`src/test/resources/application.properties` 設 `spring.cache.type=none`）：很多測試用 SQL 直接改資料再檢查 API，有快取的話會拿到舊資料
- ℹ️ `ProductCacheIntegrationTest`（9 個，真的 Redis）：用 SQL 繞過程式改資料庫，再查一次還是舊的 → 證明有快取；後台修改、下架、下單、取消、調整庫存、分類改名都會清；下單失敗（rollback）不清；關鍵字搜尋不快取
- ℹ️ `ProductCacheRedisDownTest`：Redis 連不到時讀寫都正常、沒有變慢
- ⚠️ **測試的連線數**：每個設定不同的測試類別會各自建立 Spring context，各有一個連線池；新增兩個後超過 PostgreSQL 的 100 條上限（`too many clients already`）。測試設定連線池最多 4 條
- ℹ️ CI 的後端 job 加上 Redis service container。後端測試共 307 個全部通過（連續兩次）

### 壓測結果（和 R00 同一台機器、同樣步驟，詳見 `loadtest/README.md`）

| VUS | QPS | p95 |
|---|---|---|
| 50 | 1,386 → **2,214**（+60%） | 70.3 → **46.7 ms** |
| 100 | 1,348 → **2,365**（+75%） | 158.1 → **83.8 ms** |

- 資料庫 CPU 103% → 39%；**沒快取的搜尋幾乎沒變**（對照組），證明改善來自快取
- Redis 命中率 100%，944 個 key 只用 2 MB

### 之後要注意

- 🔲 **新增會改商品資料的功能時，記得呼叫 `ProductCacheEvictor`**，否則前台最多 10 分鐘看到舊資料
- 🔲 本機用 `docker compose down -v` 清空資料庫時，Redis 的快取還在（不同容器）：重建資料後商品 id 可能相同但內容不同，最多 10 分鐘內看到舊的。要立刻清：`docker compose exec redis redis-cli FLUSHALL`
- 🔲 Redis 沒有設定密碼：只在 Docker 內部網路（正式環境沒有 ports），外面連不到

## R02 防重複下單（Redis 一次性識別碼）

### 流程

1. 進入結帳頁：`POST /api/orders/checkout-token` → `{ token, expiresInSeconds: 1800 }`（隨機 UUID）。Redis 存 `mamashop:checkout-token:{會員id}:{token}` = `NEW`，30 分鐘過期
2. 送出訂單：`POST /api/orders`，header `Idempotency-Key: token`
3. 後端用 **Lua 腳本原子地「認領」**：

| Redis 裡的值 | 結果 |
|---|---|
| `NEW` | 改成 `PROCESSING`，建立訂單。成功 → `DONE:訂單編號`；失敗（例如庫存不足）→ 還原成 `NEW` |
| `PROCESSING` | 同一個識別碼正在處理（連點）→ 409 `ORDER_IN_PROGRESS` |
| `DONE:訂單編號` | 已經成功過（網路重送）→ **200 回傳原本那筆訂單**，不建立新的 |
| 不存在 | 過期、格式錯誤、亂填、別人的 → 409 `ORDER_TOKEN_INVALID`；前端自動換新的識別碼，請顧客再按一次 |

- 沒帶 header → 400 `ORDER_TOKEN_REQUIRED`
- 新建立回 201、重送回 200（都帶訂單內容），前端兩種都當成功

### 設計

- ℹ️ **`OrderService` 完全沒改**：新的 `OrderSubmissionService` 包在外面（認領 → `createOrder` → 標記完成／還原）。B08 的交易設計、既有的訂單測試都不受影響
- ℹ️ **`OrderSubmissionService` 刻意不加 `@Transactional`**：`createOrder` 回傳時它自己的交易已經 commit，這時才把識別碼標成 `DONE`。包在同一個交易裡的話，標成完成時訂單可能還沒真的寫進資料庫
- ⚠️ **認領一定要原子**：「讀出狀態 → 判斷 → 改成 PROCESSING」用 Lua 腳本在 Redis 裡一次完成（Redis 單執行緒，執行腳本時不會插入其他指令）。**反向驗證**：改成不原子的 GET＋SET，10 個執行緒同時送同一個識別碼，連續 3 次**全部 10 筆都建立了訂單**；用 Lua 是 1 筆
- ℹ️ **失敗時還原成 `NEW`**：庫存不足、資料有誤時，顧客修正後可以用同一個識別碼再送（前端也這樣做）
- ℹ️ **識別碼綁會員**（key 裡有會員 id）：拿別人的識別碼等於不存在，也不可能透過重送拿到別人的訂單
- ℹ️ **只接受 UUID 格式**：不把任意字串（很長、奇怪字元）拿來當 Redis key
- ℹ️ header 名稱用業界慣例的 `Idempotency-Key`（例如 Stripe API）；CORS 允許的 header 加上它
- ⚠️ **Redis 掛掉時「放行」（fail-open）**：發識別碼時照樣回一個（只是沒存），下單時跳過重複檢查、照常下單（記 warn log）。防重複是保護，不是下單的必要條件；Redis 壞掉時寧可冒一點重複下單的風險（前端仍會擋連點，F05），也不要讓所有人都不能下單
- ⚠️ **已知的小空檔**：訂單 commit 之後、標成 `DONE` 之前，如果後端剛好當機，識別碼會停在 `PROCESSING`，重送會得到「處理中」直到 30 分鐘過期（訂單本身已經成立，顧客到「我的訂單」看得到）。要完全消除得把識別碼和訂單寫在同一個交易裡（下面的資料庫做法）

### 和「資料庫唯一索引」做法的比較（PLAN：對照 Mission）

資料庫做法：orders 表加 `idempotency_key` 欄位＋唯一索引，INSERT 撞到唯一鍵就查出原本那筆回傳。

| | Redis 一次性識別碼（本專案） | 資料庫唯一索引 |
|---|---|---|
| 一致性 | 識別碼與訂單分開存，有上面那個極小空檔 | **和訂單在同一個交易**，完全一致 |
| 重複請求什麼時候被擋 | **一開始**（還沒查商品、扣庫存） | 最後 INSERT 訂單時；在那之前已經扣了庫存，撞到才 rollback，白做一次 |
| 「處理中」狀態 | 有（`PROCESSING`），可以明確告訴顧客 | 沒有：第二個請求會等第一個交易結束（鎖），然後失敗 |
| 識別碼清理 | TTL 自動過期 | 永久留在訂單表（也可以當作稽核紀錄） |
| 額外依賴 | 需要 Redis（掛掉時要決定放行或擋下） | 不需要 |
| Schema | 不用改 | 要加欄位與唯一索引（Flyway migration） |

**選 Redis 的理由**：PLAN 指定練習 Redis；重複的請求在最前面就擋下，不會白白扣庫存再 rollback；有「處理中」可以告訴顧客。**如果只能選一種、又不想多一個依賴，資料庫唯一索引更簡單也更一致**——兩種可以並用（Redis 擋掉大部分、資料庫唯一索引當最後防線），這個專案的規模用不到。

### 測試

- ℹ️ `OrderIdempotencyIntegrationTest`（7 個，真的 Redis）：同一個識別碼送兩次 → 201、200 同一筆，資料庫 1 筆、庫存只扣一次；10 個執行緒同時送 → 只建立 1 筆；失敗後同一個識別碼可以再送；沒帶、亂填、格式錯誤、別人的識別碼都被擋；發識別碼的端點
- ℹ️ `OrderIdempotencyRedisDownTest`：Redis 連不到時照樣可以取得識別碼、下單
- ℹ️ 既有的 `CreateOrderIntegrationTest` 改成每次下單前取得新的識別碼；權限矩陣加入新的端點。後端 318 個測試全部通過
- ℹ️ 前端：結帳頁載入時取得識別碼、送出時帶上；識別碼過期時自動換新的、第二次用新的送；其他失敗後沿用同一個（3 個測試）。前端 175 個測試通過
- ℹ️ 實測（正式環境設定）：結帳成功後原封不動重送 → 200 同一筆；同一個識別碼同時送 5 次 → 1 個 201、4 個 409「處理中」；資料庫訂單數、庫存扣減都正確；瀏覽器無錯誤
- ⚠️ 實測時 Docker Hub 回 429（請求太多），重建映像檔改用「既有映像檔＋換掉 jar 與前端檔案」的方式（執行環境相同）

## R03 限時搶購（只寫設計說明，未實作）

> 依你的決定：家庭小店用不到搶購，先寫設計說明 `docs/R03-flash-sale-design.md`，之後需要再實作。PLAN 的 R03 維持未勾選。

- ℹ️ **為什麼需要**：B08 的條件更新正確（不超賣），但瞬間大量請求搶同一個商品時，所有交易排隊等同一列的鎖（熱點列），連線池被占滿，連帶整個網站變慢；100 件賣完後剩下的請求還是要進資料庫才知道失敗
- ℹ️ **做法**：第一關在 Redis 用 Lua 腳本原子地檢查活動時間、每人限購、扣名額、寫入佇列；只有搶到的人進第二關。第二關由背景消費者用少量連線建立訂單（削峰）
- ℹ️ **佇列推薦 Redis Stream**：扣名額與寫入佇列可以在同一個 Lua 腳本裡原子完成；用 RabbitMQ 會有雙寫問題（名額扣了、訊息沒送出），要加 Outbox 又得寫資料庫。RabbitMQ 留給 M 系列的通知（訊息來源是資料庫交易，寄信重試、死信佇列是它的強項）
- ℹ️ **失敗處理**：冪等（`flash_sale_orders` 主鍵 (活動, 會員)）、補償（名額 +1）、`XAUTOCLAIM` 重新投遞、死信、活動結束後對帳
- ℹ️ **Redis 掛掉時暫停活動**（fail-closed），和 R01、R02 的「照常運作」相反：R01、R02 的 Redis 是加速／額外保護，R03 的 Redis 是撐住搶購的核心
- ℹ️ 文件最後有實作時的任務拆分、驗證方式（含 B08 與 R03 的壓測對照）、面試問答
- ℹ️ 前面已經處理過的併發：B08 條件更新扣庫存＋依 id 排序避免死結（併發測試）、A02 庫存只送增減量、B10 樂觀鎖、R01 快取擋讀取、R02 原子認領防重複下單

---

# 第 6 階段：RabbitMQ

## M01 訂單通知（RabbitMQ＋Email）

### 流程

```
下單／確認／出貨（交易中）
  └─ ApplicationEventPublisher.publishEvent(OrderEvent)         ← 訂單模組只發事件，不知道誰處理
        │ 交易 commit 之後（@TransactionalEventListener，rollback 就不會發生）
        ▼
OrderNotificationPublisher（@Async，另一個執行緒）
  └─ RabbitTemplate → exchange mamashop.orders（topic）、routing key order.created／confirmed／shipped
        │ binding order.*
        ▼
queue mamashop.order-notifications（durable）
        ▼
OrderNotificationListener（@RabbitListener）→ 查最新的訂單 → OrderEmailComposer 組信 → JavaMailSender 寄出
```

| 事件 | 主旨 | 內容 |
|---|---|---|
| 下單 | 訂單已成立 | 品項、金額、運送方式、「確認後會再通知」 |
| 確認 | 訂單已確認，正在備貨 | 同上 |
| 出貨 | 訂單已出貨 | 物流單號、取件提醒（超商 7 天內取件付款） |

### 設計（和傳統做法的差別）

- ℹ️ **訂單模組只發「領域事件」**（`order/event/OrderEvent`），不依賴 RabbitMQ、Email；notification 模組聽事件。依賴是單向的（notification → order），之後加簡訊、LINE 通知，訂單的程式不用改
- ℹ️ **`@TransactionalEventListener`（AFTER_COMMIT）**：在交易裡發的事件，等 commit 之後才處理。下單失敗 rollback 就不會收到 → 不會寄出「訂單成立」卻查不到訂單。傳統做法常在 Service 最後直接呼叫寄信，交易還沒 commit、甚至之後 rollback，信已經寄出去了
- ℹ️ **`@Async` 送進 RabbitMQ**：顧客不用等。實測 RabbitMQ 停掉時下單仍然 41 ms 完成
- ℹ️ **訊息只放訂單編號與事件種類**（JSON），寄信時再查資料庫：拿到最新資料、訊息小、不含個資
- ℹ️ **Exchange／Queue／Binding 用 Bean 宣告**，後端啟動時自動建立；topic exchange 讓之後新增消費者（例如出貨通知物流）只要新增 queue 綁定，生產者不用改
- ℹ️ **信件不放收件地址、電話**（信可能被轉寄），只放品項、金額、物流單號與「查看訂單」連結（要登入）
- ⚠️ **JavaMail 的連線／讀取逾時預設是無限**：寄信伺服器卡住時，消費者執行緒永遠卡住、之後的信都寄不出去。設定 5 秒
- ℹ️ **`MAIL_HOST` 空白時不寄信、只記 log**：上線初期還沒選好寄信服務也能運作
- ℹ️ **RabbitMQ、寄信伺服器都排除在健康檢查之外**：通知掛了網站照常運作（同 R01 的 Redis）
- ℹ️ RabbitMQ 連線逾時 2 秒；正式環境 RabbitMQ 記憶體上限 256MB、沒有 ports、不裝管理介面；本機用 management 版本，管理介面 http://localhost:15672

### 已知的缺口（M03、之後處理）

- ⚠️ **寄信失敗的信就這樣不見了**：設定 `default-requeue-rejected=false`，失敗的訊息不放回佇列（否則同一封信無限重試、一直失敗、佔住消費者）。實測：寄信伺服器停掉時確認訂單成功，那封信的訊息被丟掉（佇列 0 筆），log 有 `MailSendException`。**M03 加上「重試幾次、還是失敗就放到失敗佇列」**
- ⚠️ **RabbitMQ 連不上時，那一則通知遺失**（只記 log）。實測：RabbitMQ 停掉時下單成功、log 有「送不進 RabbitMQ」；RabbitMQ 恢復後消費者自動重新連線，之後的信正常寄出。要完全避免得用 **Outbox 模式**（訊息和訂單寫在同一個交易的 outbox 表，再由排程送出），家庭小店的規模先記下來
- ⚠️ commit 之後、`@Async` 執行之前後端當機：同上，通知遺失
- 🔲 **正式環境的寄信服務還沒選**：需要有寄信額度、能設定 SPF／DKIM（不然信會進垃圾郵件）。例如 Gmail（應用程式密碼，每天約 500 封）、Brevo、Amazon SES、Resend。選好後填 `deploy/.env` 的 `MAIL_*`，並在 D08 實際寄一封確認
- 🔲 取消、退回、送達沒有通知（PLAN 只要求下單、確認、出貨）；只有純文字信，沒有 HTML 版型
- 🔲 管理員沒有「新訂單」通知（家人要開後台看 A05 的待確認數量）

### 測試

- ℹ️ `OrderEmailComposerTest`（3 個）：主旨、內容、金額格式、台灣時間、**不含地址電話**
- ℹ️ `OrderNotificationIntegrationTest`（真的 RabbitMQ、寄信換成 Mockito）：下單 → 確認 → 出貨各寄一封，收件人、主旨、物流單號正確；**下單失敗（rollback）不寄信**。非同步用 Mockito 的 `timeout()` 等待，不用固定的 sleep
- ℹ️ `OrderNotificationRabbitDownTest`：RabbitMQ 連不到時下單成功、1.5 秒內完成
- ℹ️ `OrderServiceTest`、`AdminOrderServiceTest`：建立、確認、出貨會發出對應的事件；庫存不足、取消不發
- ℹ️ 測試預設關閉通知（`app.notification.enabled=false`、消費者不啟動），避免每個測試的訂單都送進佇列、被別的測試拿到
- ℹ️ CI 的後端 job 加上 RabbitMQ service。後端 325 個測試全部通過
- ℹ️ 實測（本機 compose＋Mailpit）：下單、確認、出貨，Mailpit 收到 3 封，中文與版面正確；下單回應 278 ms（不用等寄信）

## M02 逾時自動處理（TTL＋死信佇列）

### 現在做的：宅配「已送達」7 天後自動完成

```
後台按「已送達」（交易中）
  └─ publishEvent(OrderDeliveredEvent)
        │ commit 之後（@TransactionalEventListener）、另一個執行緒（@Async）
        ▼
OrderAutoCompleteScheduler：只排宅配訂單
  └─ exchange mamashop.order-timeout（direct）、routing key auto-complete.wait、訊息 expiration = 7 天
        ▼
queue mamashop.order-auto-complete.wait     ← 沒有消費者，訊息放著等過期
  （x-dead-letter-exchange = mamashop.order-timeout、x-dead-letter-routing-key = auto-complete）
        │ 7 天到期 → RabbitMQ 把訊息「死信」轉出去
        ▼
queue mamashop.order-auto-complete
        ▼
OrderAutoCompleteListener → AdminOrderService.autoComplete：還是「已送達」才改成「已完成」＋已付款，狀態紀錄操作者 NULL（顯示「系統」）
```

### 設計

- ℹ️ **為什麼用 TTL＋死信，不用排程（@Scheduled 每小時掃資料庫）**：PLAN 指定的練習。兩種都可以；排程簡單、不怕訊息遺失，但要一直掃表；延遲訊息是「時間到才處理那一筆」。正式的大系統常兩個一起用（見下面的缺口）
- ℹ️ **每則訊息自己的 TTL（expiration），不是佇列的 x-message-ttl**：佇列參數宣告後不能改，之後把 7 天改成 10 天，後端啟動宣告佇列會失敗（PRECONDITION_FAILED），得先刪掉佇列（連同還在等的訊息）。每則訊息帶自己的時間，改設定只影響之後的訂單
- ⚠️ **RabbitMQ 只檢查佇列最前面那則有沒有過期**：同一個佇列的延遲都一樣（先送達先到期）就沒問題。把設定**改短**時，前面舊的 7 天訊息會擋住後面的，要等它們到期才會一起出來（晚一點完成，不會出錯）。所以一種延遲用一個等待佇列，之後「未付款自動取消」（30 分鐘）另外建一組
- ℹ️ **只自動完成宅配**：超商取貨的「已送達」是「已到店」，顧客還沒取貨付款；7 天沒取會退回。自動完成會把沒收到錢的訂單標成已付款，所以超商維持家人手動完成（看物流後台確認取貨）。消費者這邊再檢查一次狀態，排程端也只送宅配
- ℹ️ **冪等、不比對版本號**：7 天裡家人可能已經手動完成或改成已退回 → 不是「已送達」就什麼都不做。同一則訊息重複收到也一樣。和家人同時按「完成」的極端情況由 `@Version` 擋下（後寫入的 rollback），不會有兩筆「→ 已完成」
- ℹ️ **送達事件 `OrderDeliveredEvent` 和通知的 `OrderEvent` 分開**：送達目前不寄信（M01 只寄下單、確認、出貨），混在一起通知模組要多寫「不處理」的分支
- ℹ️ **新的 `timeout` 模組**：訂單模組只發事件、提供 `autoComplete`，不依賴 RabbitMQ（和 M01 的 notification 一樣的依賴方向）
- ℹ️ 設定：`app.order-timeout.auto-complete-after`（環境變數 `ORDER_AUTO_COMPLETE_AFTER`，預設 `7d`）；兩個佇列 durable、訊息 persistent，RabbitMQ 重開後還在等的任務不會消失（正式環境有 rabbitmq-data volume）

### 刻意沒做／之後要注意

- ✅ **「線上付款逾時未付款自動取消並歸還庫存」**：要等接金流（P 系列）才有「待付款」的訂單。做法相同：下單時送一則 30 分鐘的訊息到另一個等待佇列，消費者檢查還是「待付款」就取消＋歸還庫存（`OrderStockService.restore`）。注意要和「付款成功的通知」競爭：用狀態檢查＋`@Version` 保證只有一邊成功　→ ✅ P01 已完成（另一組等待佇列 `mamashop.order-payment-timeout`）
- ⚠️ **排定的時候 RabbitMQ 連不上 → 這筆訂單不會自動完成**（只記 log），家人照樣可以手動完成，不會出錯。要補可以加一個每天跑一次的排程：找「已送達超過 N 天」的宅配訂單補做（autoComplete 本來就冪等）。目前規模先記下來
- ⚠️ **處理失敗（例如那一刻資料庫連不上）的訊息會被丟掉**（`default-requeue-rejected=false`），同上，M03 處理重試與失敗佇列
- ⚠️ 測試時 `auto-complete-after` 縮成 2 秒；**不要在正式環境設很短的值**，家人來不及處理退貨就被自動完成
- 🔲 沒有在前台顯示「X 天後自動完成」；顧客看到的只有狀態變成「已完成」

### 測試

- ℹ️ `OrderAutoCompleteIntegrationTest`（真的 RabbitMQ，延遲縮成 2 秒，Awaitility 等待）：
  - 宅配送達 → 訊息先在等待佇列 → 約 2 秒後自動完成、已付款、狀態紀錄是「系統」
  - 時間到之前家人已手動完成 → 消費者略過，只有一筆「→ 已完成」
  - 超商取貨送達 → 不排定（等待佇列 0 筆）、狀態不變
- ℹ️ `AdminOrderServiceTest`：送達發出事件；`autoComplete` 操作者 NULL、已完成／已退回／不存在的訂單不動
- ℹ️ 測試預設關閉（`app.order-timeout.enabled=false`）。後端 331 個測試全部通過
- ℹ️ 實測：RabbitMQ 裡等待佇列的參數是 `x-dead-letter-exchange=mamashop.order-timeout`、`x-dead-letter-routing-key=auto-complete`（`docker compose exec rabbitmq rabbitmqctl list_queues name arguments messages`）；log 顯示排定後 2.04 秒自動完成

## M03 失敗處理（重試＋失敗佇列）

### 流程

```
消費者丟例外（寄信伺服器連不上、資料庫剛好重啟…）
  └─ 重試：等 2 秒 → 再試、等 6 秒 → 再試（共 3 次；listener.simple.retry）
        │ 還是失敗
        ▼ MessageRecoverer（MessagingFailureConfig）
exchange mamashop.failed（topic），routing key「error.」＋原本的 key，header 加上錯誤訊息與 stack trace
  ├─ error.order.*        → mamashop.order-notifications.failed   （M01 通知信）
  └─ error.auto-complete  → mamashop.order-auto-complete.failed   （M02 自動完成）
＋ ERROR log：「訊息重試後仍然失敗，已移到失敗佇列（routing key …，內容 {"orderNo":…}）：原因」
```

生產者這邊：`spring.rabbitmq.template.retry`，RabbitMQ 連不上時重試 2 次（等 1 秒、2 秒），在 @Async 執行緒裡，不影響回應時間。

### 設計

- ℹ️ **重試在消費者的執行緒裡做（stateless retry）**：訊息不回到佇列，在記憶體裡等一下再呼叫一次。好處是簡單、不會讓失敗的訊息在佇列裡打轉；代價是重試的那 8 秒，這個消費者不處理別的訊息（家庭小店的量沒問題）
- ℹ️ **用 RepublishMessageRecoverer，不用佇列的 x-dead-letter-exchange**：
  - 已經存在的佇列不能改參數，加 DLX 得刪掉重建（M01 的佇列已經在用）
  - 死信只知道「被拒絕」，Republish 會在 header 放 `x-exception-message`、`x-exception-stacktrace`、`x-original-routingKey`，查原因方便
- ℹ️ **每個來源一個失敗佇列**：修好之後整個佇列搬回原本的佇列就能重送（見下面的指令）
- ℹ️ **失敗佇列沒有消費者、不會過期**：一直留著直到有人處理。這就是「不會默默遺失」
- ℹ️ **重送是安全的**：通知信重送頂多多寄一封；自動完成本來就冪等（不是「已送達」就略過）
- ℹ️ 失敗的 log 有訊息內容（只有訂單編號、事件種類，沒有個資），正式環境不用開管理介面也知道是哪一筆

### 失敗佇列怎麼處理（正式環境，在主機上）

```bash
docker compose -f deploy/docker-compose.prod.yml exec rabbitmq rabbitmqctl list_queues name messages
```

- 列出每個佇列有幾則訊息。`*.failed` 不是 0 就要處理。原因看後端 log：`logs backend | grep 失敗佇列`

修好原因後（例如寄信帳密改對了、重啟後端），把失敗的訊息搬回原本的佇列重新處理：

```bash
docker compose -f deploy/docker-compose.prod.yml exec rabbitmq rabbitmq-plugins enable rabbitmq_shovel
docker compose -f deploy/docker-compose.prod.yml exec rabbitmq rabbitmqctl set_parameter shovel replay-notifications '{"src-protocol":"amqp091","src-uri":"amqp://","src-queue":"mamashop.order-notifications.failed","src-delete-after":"queue-length","dest-protocol":"amqp091","dest-uri":"amqp://","dest-queue":"mamashop.order-notifications"}'
```

- `rabbitmq-plugins enable rabbitmq_shovel`：打開 Shovel 外掛（RabbitMQ 內建，「把訊息從 A 搬到 B」的工具）。只要做一次
- `set_parameter shovel replay-notifications '...'`：建立一個叫 replay-notifications 的搬運工作
  - `src-queue` → `dest-queue`：從失敗佇列搬回通知佇列
  - `src-uri`／`dest-uri` 是 `amqp://`：同一台 RabbitMQ 內部直接連，不用帳密
  - `src-delete-after: queue-length`：**只搬現在有的這幾則**，搬完這個工作自己刪掉（不會一直搬）
- 自動完成的失敗佇列：把三個地方換成 `replay-auto-complete`、`mamashop.order-auto-complete.failed`、`mamashop.order-auto-complete`
- 本機實測：失敗佇列 2 則 → 執行後失敗佇列 0、通知佇列 2，shovel 自動刪除

不要重送、直接丟掉：`exec rabbitmq rabbitmqctl purge_queue mamashop.order-notifications.failed`

### 刻意沒做／之後要注意

- ⚠️ **送進 RabbitMQ 之前就失敗（RabbitMQ 停機超過重試時間、或 commit 後後端當機），通知還是會遺失**（M01、M02 寫的缺口）。生產者重試只能擋短暫斷線。完全避免要用 Outbox 模式，目前規模先不做
- 🔲 **沒有自動告警**：失敗佇列有訊息時不會主動通知。目前靠看 log／`list_queues`。之後可以在 D07 的監控加一項「失敗佇列訊息數 > 0」，或在後台儀表板顯示
- 🔲 沒有區分「重試也沒用」的錯誤（例如訂單被刪掉 → NotFound），一樣會重試 3 次再進失敗佇列；只多花 8 秒，不影響正確性
- ℹ️ RabbitMQ 停機期間「已經在佇列裡」的訊息不受影響（durable＋persistent），恢復後繼續處理

### 測試

- ℹ️ `OrderNotificationFailureTest`（真的 RabbitMQ，寄信用 Mockito 控制失敗次數，重試間隔縮成 100 ms）：
  - 第一次寄信失敗、第二次成功 → 只寄 2 次、失敗佇列是空的
  - 一直失敗 → 正好試 3 次，訊息進失敗佇列，內容有訂單編號，header 有錯誤訊息與原本的 routing key，之後不再重試
- ℹ️ 原本 M01、M02 的整合測試照樣通過。後端 333 個測試全部通過

## P01 第三方線上金流（綠界 ECPay 信用卡）

### 流程

```
顧客結帳選「線上付款」→ 訂單「待付款」（庫存已扣），排定 30 分鐘後未付款自動取消（M02 的延遲任務）
  │
  ├─ 前端呼叫 POST /api/orders/{orderNo}/payment
  │    後端：鎖住訂單 → 建立 payments 一筆（交易編號 = 訂單編號＋兩位數序號）→ 算檢查碼 → 回傳表單欄位
  ├─ 前端組一個 form，整頁 POST 到綠界付款頁；顧客在綠界輸入信用卡（卡號不經過我們的伺服器）
  │
  ├─ 綠界「伺服器對伺服器」通知 POST /api/payments/ecpay/notify（ReturnURL）
  │    後端：驗證檢查碼 → 商店代號 → 鎖住訂單 → 這筆已付款？（重複通知）→ 模擬付款？→ 金額相符？
  │          → 成功：付款紀錄 PAID、訂單「備貨中＋已付款」、寄「已收到付款」的信 → 回 1|OK
  │
  └─ 顧客按「返回商店」回到 /orders/{orderNo}?from=payment
       前端：還是「待付款」就每 3 秒重讀（最多 30 秒）——回到網站不代表付款成功，只看後端的狀態

30 分鐘到 → 還是「待付款」→ 取消、歸還庫存（狀態紀錄「系統」）；已付款就略過
```

### 設計（和傳統做法的差別、為什麼這樣做）

- ℹ️ **付款結果只相信綠界的伺服器通知**（PLAN 的要求）：顧客瀏覽器帶回來的東西都可以偽造，只用來「回到訂單頁」。通知的參數有**檢查碼**（SHA-256，只有綠界和我們知道 HashKey／HashIV），算出來不一樣就拒絕
- ℹ️ **檢查碼算法用綠界文件的範例當單元測試**，並在本機用測試商店**實際送到綠界測試環境**：
  - 後端產生的表單（含中文商品名）綠界接受、顯示付款頁、金額正確
  - 簽錯會回「CheckMacValue Error」
  - Java 的 URLEncoder 和綠界用的 .NET UrlEncode 差在 `! ( )`，要換回來（`EcpayCheckMacValue`）
- ℹ️ **比對檢查碼用 `MessageDigest.isEqual`**（比較時間固定），不用 `equals`（理論上可以從回應時間一個字一個字猜，timing attack）
- ℹ️ **一張訂單、多筆付款嘗試（新的 `payments` 表）**：
  - 綠界的交易編號不能重複使用，顧客關掉付款頁再付一次就要新的編號
  - 每次嘗試的結果（綠界交易編號、付款方式、失敗原因）都留著，查帳、退款用
- ℹ️ **冪等（重複通知）**：綠界沒收到 `1|OK` 會重送，也可能同時送兩次。鎖住訂單後看付款紀錄已經是 PAID 就直接回 `1|OK`，不會再寄信、再改狀態
- ℹ️ **悲觀鎖（`SELECT ... FOR UPDATE`）而不是只靠 `@Version`**：
  - 付款通知、逾時取消、顧客按「前往付款」都可能同時發生，而且都是「系統」，沒有人可以看到 409 再按一次
  - 鎖住的話，後到的一方**等**前一方做完、再看最新狀態處理
  - 後台管理員的操作還是用版本號比對：要知道「畫面上看到的是不是最新的」，這是鎖解決不了的
- ⚠️ **踩到的坑：Hibernate 的一級快取讓 `FOR UPDATE` 讀到舊資料**（併發測試抓到的）：
  - 原本查付款紀錄時 `JOIN FETCH` 了訂單，之後再用 `FOR UPDATE` 查訂單
  - 資料庫有等鎖，但 Hibernate 發現訂單已經在記憶體（persistence context）裡，**回傳舊的物件** → 用舊版本號更新 → `ObjectOptimisticLockingFailureException`
  - 修正：**先鎖、再讀**。付款通知先只查「訂單編號」（不載入 entity），第一次載入訂單就是加鎖的那一次
  - 所有流程都是「先鎖訂單、再讀付款」，順序一致也不會互相等待（deadlock）
- ℹ️ **取消後才付款成功（逾時取消和付款同時，或顧客在付款頁拖太久）**：
  - 訂單**維持已取消**，不「復活」：庫存已經還回去、可能被別人買走了
  - 標記「已付款」，狀態紀錄寫「請到綠界後台退款」，log 記 ERROR，後台訂單頁顯示紅色退款提醒
  - 同一張訂單付了兩次（開了兩個付款頁）也一樣
- ℹ️ **付款期限前 10 分鐘就不能再開付款頁**：降低「付到一半被取消」的機率
- ℹ️ **只開信用卡（`ChoosePayment=Credit`）**：
  - ATM、超商代碼要等顧客去繳費，可能超過付款期限
  - 綠界測試環境的付款頁還會顯示 Apple Pay、街口等即時付款，一樣走同一個通知
- ℹ️ **綠界測試後台的「模擬付款」（`SimulatePaid=1`）不改訂單**：沒有真的收到錢
- ℹ️ **金額有小數不能線上付款**：綠界只收整數。下單時就擋，請顧客改貨到付款
- ℹ️ 訂單模組不依賴綠界：
  - payment 模組呼叫 `AdminOrderService.onlinePaymentReceived`／`autoCancelUnpaid`
  - 逾時取消用 M02 的 TTL＋死信佇列（另一組等待佇列），失敗走 M03 的失敗佇列
- ℹ️ **CSP 的 `form-action` 加上綠界的兩個網址**：前往付款是表單 POST 到綠界，沒加的話瀏覽器會擋（D03 的 security-headers.conf）
- ℹ️ 通知信依付款方式調整文字：線上付款不寫「收到商品時付款」，成立時提醒付款期限，付款後寫「已收到您的付款」

### 設定

| 環境變數 | 本機（`.env.example`） | 正式環境（`deploy/.env`） |
|---|---|---|
| `ECPAY_ENABLED` | `true` | 簽約前 `false`（只有貨到付款） |
| `ECPAY_MERCHANT_ID`／`HASH_KEY`／`HASH_IV` | 綠界**公開的測試商店** 3002607 | 綠界廠商後台 → 系統開發管理 → 系統介接設定 |
| `ECPAY_CASHIER_URL` | 預設測試環境 | 預設正式環境（prod compose） |
| `ORDER_PAYMENT_TIMEOUT` | 30m | 30m |

- ⚠️ HashKey／HashIV 外洩 = 任何人都能偽造「付款成功」，和 `JWT_SECRET` 同等級的機密，只放在主機的 `deploy/.env`
- ⚠️ `ECPAY_ENABLED=true` 但沒填完整 → 後端**啟動就失敗**（`EcpayProperties`），不要等到顧客付款才發現
- 測試信用卡：`4311-9522-2222-2222`，有效期限任何未來的月年，安全碼 `222`（3D 驗證碼依綠界測試頁指示）

### 刻意沒做／之後要注意

- 🔲 **本機收不到綠界的通知**：ReturnURL 必須是外面連得到的網址（`SITE_URL`），本機是 localhost。本機是用 curl 自己算檢查碼「假裝綠界」送通知來驗證（NOTES 下面的指令）；**完整流程要等 D04（HTTPS 網域）上線後，用測試商店實際刷一次測試卡**
- 🔲 **退款沒有串 API**：目前是後台看到「已取消＋已付款」的提醒後，到綠界廠商後台手動退款。家庭小店的量手動就夠
- 🔲 **沒有主動查詢交易（QueryTradeInfo）**：如果綠界的通知一直送不到（我們的伺服器剛好掛了很久），訂單會停在待付款、然後被逾時取消，但錢已經扣了。綠界會重送通知幾次；之後可以加「取消前先問綠界這筆有沒有付款」
- 🔲 後台訂單列表沒有「需要退款」的篩選，要點進訂單才看得到紅色提醒
- 🔲 沒有開發票（電子發票要另外串，PLAN 有提到法規要求）
- ⚠️ **正式上線前**：和綠界簽約、確認費用與撥款方式（PLAN 的提醒），用正式商店資料先刷一筆小額再退款確認

### 測試

- ℹ️ `EcpayCheckMacValueTest`：綠界文件範例的檢查碼完全一致；竄改金額、錯的 HashKey、沒有檢查碼都不通過；大小寫不影響
- ℹ️ `PaymentIntegrationTest`（真的資料庫，通知用 MockMvc 送 form 到真的 API、不帶 JWT）：
  - 下單是待付款、表單欄位與檢查碼正確、第二次前往付款換新的交易編號
  - 別人的訂單 404、貨到付款的訂單、已付款的訂單不能再付
  - 付款成功 → 備貨中＋已付款、狀態紀錄是「系統」
  - 同一筆通知送 3 次只處理一次
  - 偽造、竄改、金額不符、模擬付款都不改訂單；付款失敗訂單維持待付款、可以再付
  - 逾時取消歸還庫存；取消後才付款 → 維持已取消、標記退款；付款後逾時 → 不取消
  - **併發**：付款通知和逾時取消同一瞬間（10 輪）→ 結果一定一致；同一筆通知同時 5 次 → 只處理一次
- ℹ️ `OrderPaymentTimeoutIntegrationTest`（真的 RabbitMQ，期限縮成 2 秒）：沒付款 → 取消、庫存還原；貨到付款不排定
- ℹ️ `OrderServiceTest`：線上付款下單是待付款並排定逾時；沒開線上付款、金額有小數會被擋
- ℹ️ 前端：結帳頁選線上付款 → 下單後前往綠界；前往付款失敗導向訂單頁；訂單頁顯示付款期限、從綠界回來會重讀狀態
- ℹ️ 後端 360、前端 182 個測試全部通過
- ℹ️ **實測**（本機後端＋綠界測試環境）：
  - API 下單 → 前往付款 → 表單送到綠界，回應「選擇支付方式」頁、金額 NT$280、中文商品名正確
  - 自己算檢查碼送通知：第一次 `1|OK`、訂單備貨中＋已付款；重複 `1|OK`；竄改 `0|CheckMacValue Error`
  - Mailpit 收到「訂單已成立（線上付款）」和「已收到您的付款」兩封
  - 手機畫面（Playwright）：訂單頁顯示付款期限與按鈕，按下後跳到綠界測試付款頁

本機模擬綠界通知（把訂單編號換成自己的；HashKey／HashIV 是公開的測試值）：

```bash
python3 - M2611140000000001 <<'PY' > notify.txt
import sys, hashlib, urllib.parse
KEY, IV = 'pwFHCqoQZGmho4w6', 'EkRm7iFT261dpevs'
p = {'MerchantID': '3002607', 'MerchantTradeNo': sys.argv[1] + '01', 'RtnCode': '1', 'RtnMsg': '交易成功',
     'TradeNo': '2511140000000001', 'TradeAmt': '280', 'PaymentType': 'Credit_CreditCard', 'SimulatePaid': '0'}
s = 'HashKey=' + KEY + '&' + '&'.join(f'{k}={p[k]}' for k in sorted(p, key=str.lower)) + '&HashIV=' + IV
e = urllib.parse.quote_plus(s).lower().replace('%21', '!').replace('%28', '(').replace('%29', ')')
p['CheckMacValue'] = hashlib.sha256(e.encode()).hexdigest().upper()
print(urllib.parse.urlencode(p))
PY
curl -X POST localhost:8080/api/payments/ecpay/notify -H 'content-type: application/x-www-form-urlencoded' --data @notify.txt
```

## P02 超商電子地圖選店（綠界物流）

### 流程

```
結帳頁：選「超商取貨」→ 選超商品牌 → 按「選擇門市」
  ├─ 表單（收件人、備註、付款方式…）暫存到 sessionStorage
  ├─ GET /api/logistics/cvs-map → { action, fields } → 整頁 form POST 到綠界電子地圖
  │     LogisticsSubType：UNIMARTC2C／FAMIC2C／HILIFEC2C／OKMARTC2C（店到店）
  │     IsCollection：貨到付款 Y（只顯示能代收貨款的門市）、線上付款 N
  ▼
各家超商的地圖頁：顧客點門市
  ▼ 顧客的瀏覽器 form POST 到 ServerReplyURL（我們的後端）
POST /api/logistics/ecpay/cvs-map-reply → 檢查格式 → 303 轉址 /checkout?cvsBrand=SEVEN&cvsStoreCode=...&cvsStoreName=...&cvsStoreAddress=...
  ▼
結帳頁：拿回暫存的表單、填入門市（顯示店名、店號、地址）、把網址參數清掉 → 顧客送出訂單
```

### 設計

- ℹ️ **為什麼要經過後端轉址**：綠界用 form POST 回傳，前端是 Nginx 上的靜態檔案，不能接 POST。後端收下來再 303 轉址到結帳頁
  - 用 303 See Other 而不是 302：明確告訴瀏覽器「改用 GET 打開」
- ℹ️ **門市回傳沒有檢查碼，當成「顧客自己填的資料」**：
  - 這是顧客的瀏覽器送的，任何人都能自己組一個，但意義和以前手動填門市一樣：選錯只影響顧客自己
  - 所以只檢查格式：品牌認得、店號只能英數字、店名 1～50 字、去掉控制字元。格式不對就帶 `cvsMapError` 回結帳頁請顧客重選
  - 下單時後端照常驗證（同一套規則），P03 建立物流單時綠界會再確認門市
- ⚠️ **踩到的坑：CORS 把綠界的回傳擋成 403**（實際用瀏覽器跑一次才發現，MockMvc 測試不會帶 Origin）：
  - 綠界的頁面讓瀏覽器 form POST 過來時，瀏覽器會帶 `Origin: https://logistics-stage.ecpay.com.tw`
  - 不在允許清單 → Spring Security 的 CorsFilter 直接回 403「Invalid CORS request」。正式環境也一樣會發生（不是只有本機）
  - 修正：這兩個綠界回呼的網址（電子地圖回傳、P01 的付款通知）**不套用 CORS**，`CorsConfigurationSource` 對它們回傳 null
  - 為什麼安全：CORS 只管「別的網站的 JavaScript 能不能讀回應」，這兩個網址本來就公開、自己驗證內容。其他 API 的 CORS 照常（有測試確認）
- ℹ️ **跳到地圖前暫存表單**：
  - 整頁跳走再回來，頁面會重新載入，填好的收件人、備註會不見
  - 暫存在 sessionStorage：只在這個分頁、關掉就消失，有姓名電話不放 localStorage；拿一次就刪；只接受認得的欄位
- ℹ️ **換超商品牌會清掉已選的門市**（門市是那一家的）
- ℹ️ **從線上付款改成貨到付款也會清掉**：之前是用「不代收貨款」選的，那間門市可能不能取貨付款
- ℹ️ **沒開電子地圖（或查詢設定失敗）就維持手動填寫**：正式環境簽約前照常運作
- ℹ️ 地圖只需要商店代號，**不需要 HashKey**；P03 建立物流單才需要
- ℹ️ 預設店到店（C2C）：個人或小商店常用，寄件時把包裹拿到附近超商寄出。B2C（大宗寄倉）要先把貨送到物流中心，沒有 OK 超商
- ℹ️ CSP `form-action` 加上綠界物流的兩個網址；前端「整頁 POST 到外部網站」抽成 `utils/postForm.js`，付款和地圖共用

### 設定

| 環境變數 | 本機（`.env.example`） | 正式環境（`deploy/.env`） |
|---|---|---|
| `ECPAY_LOGISTICS_ENABLED` | `true` | 簽約前 `false`（手動填門市） |
| `ECPAY_LOGISTICS_MERCHANT_ID` | 綠界公開的店到店測試商店 2000933 | 綠界廠商後台的商店代號 |
| `ECPAY_LOGISTICS_C2C` | `true` | 和申請的物流服務一致 |
| `ECPAY_LOGISTICS_MAP_URL` | 預設測試環境 | 預設正式環境（prod compose） |

### 刻意沒做／之後要注意

- 🔲 **沒有把門市地址存進訂單**：只在結帳頁顯示給顧客確認。店號＋店名就足夠寄件；P03 若需要再加欄位
- 🔲 「已選門市」沒有保留到下一次購物（每次結帳重新選）
- ⚠️ 綠界測試環境的地圖是「模擬頁」（固定一間測試門市、一個「確定門市」按鈕），正式環境才是各家超商真的地圖。上線後用手機實際選一次

### 測試

- ℹ️ `CvsMapServiceTest`：
  - 品牌對應物流子類型（C2C 加後綴、B2C 沒有 OK）、代收貨款、手機版
  - 回傳轉址：中文有編碼；店號有奇怪字元、不認得的品牌、店名空白或太長 → `cvsMapError`；控制字元被去掉
- ℹ️ `CvsMapReplyIntegrationTest`（MockMvc）：**帶綠界的 Origin** 也能 303 轉址；別的網站呼叫其他 API 照樣 403
- ℹ️ `AccessControlTest`：新的 3 支 API
- ℹ️ 前端：
  - 有開地圖時不顯示手動欄位、沒選門市不能送出
  - 按「選擇門市」會暫存表單並跳到地圖；沒選超商會提示
  - 從地圖回來拿回表單、填入門市、清掉網址，送出帶對的門市
  - 換品牌清掉門市；回傳有誤顯示訊息
- ℹ️ 後端 377、前端 188 個測試全部通過
- ℹ️ **實測**（本機後端＋前端＋綠界測試環境，Playwright 手機畫面）：
  - 結帳選 7-ELEVEN → 按「選擇門市」→ 跳到綠界「統一電子地圖」→ 按「確定門市」→ 回到結帳頁
  - 門市自動填入「7-ELEVEN 經貿（店號 238669）／台北市南港區三重路19號1樓」，備註還在
  - 送出訂單，資料庫存的是 238669／經貿（綠界回傳的店名後面有空白，已去掉）

## P03 物流單與狀態同步（綠界超商店到店）

### 流程

```
後台：備貨中的超商取貨訂單 →「建立物流單並出貨」
  ShipmentService（同一個交易，訂單鎖住）：
    檢查版本號、狀態 → POST 綠界 /Express/Create（MD5 簽章）→ 驗證回應的簽章
    → 存 shipments（綠界物流編號、寄件代碼、驗證碼）→ AdminOrderService.ship：已出貨、物流單號 = 寄件代碼、寄出貨通知信
家人：列印寄件單（或 7-11 ibon 輸入寄件代碼）→ 到超商寄件
綠界：POST /api/logistics/ecpay/notify（每次物流狀態改變；沒收到 1|OK 會重送，一天 3 次、共 3 天）
  驗證 MD5 簽章 → 鎖住訂單 → 更新物流單的最新狀態 → 依代碼自動更新訂單：
    2068／3032 賣家已到門市寄件      → 只記錄
    2063／2073／2098／3018／3029 到店 → 已出貨 → 已送達
    2067／3022 買家已取件            → 已完成＋已付款（取貨付款在取件時收錢）
    2074／3020 未取件、2099／3019 退回寄件門市 → 已退回（不自動加回庫存）
```

狀態代碼來源：綠界「物流貨態代碼表」（xlsx，從[物流狀態通知](https://developers.ecpay.com.tw/?p=7420)頁面下載），只取店到店（UNIMARTC2C、FAMIC2C、HILIFEC2C）。

### 設計（和傳統做法的差別、為什麼這樣做）

- ℹ️ **先用綠界測試環境實測，再寫程式**。實際打過的 API：建立物流單（7-11／全家／萊爾富）、列印寄件單、各種收件人姓名
  - **物流的簽章是 MD5，金流是 SHA-256**：同一個綠界，兩邊規定不一樣。用 SHA-256 打物流 API 會回「CheckMacValue驗證錯誤」
  - 簽章類別搬到 `common/ecpay`，加上演算法參數。綠界實際回傳的內容當成單元測試的資料
  - 收件人姓名規則（文件只寫 4～10 字元）實測出來：中文算 2、英文和空白算 1，不能有數字符號。「王小明」「John Smith」可以，「林」「Tom」「王小明2」不行
- ⚠️ **查代碼表時發現 OK 超商店到店已於 2026/7/1 停止服務**（代碼表的異動歷程）：
  - 結帳不再提供 OK 超商（前後端）
  - 電子地圖、建立物流單遇到 OK 會擋
  - 舊訂單照常顯示
  - P02 的電子地圖一起修正
- ℹ️ **結帳時就檢查收件人姓名格式**（超商取貨才檢查，宅配不限制）：建立物流單時綠界才拒絕就太晚了，家人還要聯絡顧客改名字。前後端同一套規則（`CvsNameRule`／`isValidCvsName`）
- ℹ️ **呼叫綠界時訂單是鎖住的**（同一個交易，最多等 15 秒）：
  - 兩位家人同時按、或顧客剛好取消，都不會建出兩張物流單、或「取消了卻寄出」
  - 代價是綠界慢的時候這張訂單的其他操作要等，家庭小店可以接受
  - ⚠️ 綠界建立成功、但我們之後的寫入失敗（極少見）：綠界那邊多一張沒人用的物流單，log 記 ERROR，到綠界後台刪除
- ℹ️ **一定要設逾時**（連線 5 秒、讀取 15 秒）：`RestClient` 預設無限等待，綠界沒回應時管理員的請求和訂單鎖會一直卡著
- ℹ️ **建立物流單 = 出貨**：沿用 B10 的 `ship`（版本號、狀態紀錄、出貨通知信都一樣），物流單號就是寄件代碼。7-11 是寄件代碼＋驗證碼
- ℹ️ **狀態通知「先鎖、再讀」、冪等、不倒退**（和 P01 一樣的寫法）：
  - 同一個代碼重複通知：不再寫紀錄
  - 比目前記錄的還舊（晚到）：略過
  - 「到店」的通知沒收到就先收到「已取件」：補一筆「已送達」再完成
- ℹ️ **未取件不自動加回庫存**：包裹還在路上，收到後確認商品沒壞再到商品管理調整（狀態紀錄有寫）。線上付款的訂單會加註「請到綠界後台退款」
- ℹ️ **列印寄件單**：
  - 後端組好簽章表單，後台開新分頁 POST 到綠界
  - 新分頁要在按下按鈕的當下開（還沒 await），等 API 回來才開會被瀏覽器當成彈出視窗擋掉
- ℹ️ 商品名稱固定寫「mamaShop商品」：綠界對商品名稱有字元限制，而且會印在寄件單上
- ℹ️ 呼叫綠界的 HTTP 那一層獨立成 `EcpayLogisticsGateway`，測試時換成假的；簽章、解析、訂單狀態都是真的
- ℹ️ Spring Boot 4 把 `RestClient.Builder` 的自動設定拆到另一個模組，這裡直接用 `RestClient.builder()`，不另外加依賴
- ℹ️ 綠界的回呼網址（P01 付款、P02 地圖、P03 物流通知）都不套用 CORS（見 P02）

### 設定

| 環境變數 | 本機（`.env.example`） | 正式環境（`deploy/.env`） |
|---|---|---|
| `ECPAY_LOGISTICS_HASH_KEY`／`HASH_IV` | 綠界公開的店到店測試值 | 綠界廠商後台（物流的，和金流不同） |
| `ECPAY_LOGISTICS_SENDER_NAME` | `Mama Wang`（這個檔案不能寫中文） | 家人的名字（可以寫中文） |
| `ECPAY_LOGISTICS_SENDER_CELL_PHONE` | 0911222333 | 家人的手機 |
| `ECPAY_LOGISTICS_API_URL` | 預設測試環境 | 預設正式環境（prod compose） |

- 沒填金鑰或寄件人：後台不顯示「建立物流單」，照舊手動填物流單號出貨（電子地圖不受影響）
- ⚠️ 物流的 HashKey／HashIV 外洩 = 任何人都能偽造「已取件」把訂單改成已付款，要保密
- `ECPAY_LOGISTICS_MAP_URL`（P02）改成 `ECPAY_LOGISTICS_API_URL`（物流的網址根目錄，地圖是 `/Express/map`）

### 刻意沒做／之後要注意

- 🔲 **本機收不到綠界的狀態通知**（和 P01 一樣，要外面連得到的網址）。本機用 curl 自己算 MD5 簽章「假裝綠界」送通知驗證。D04 上線後用測試商店實際寄一次，看通知是否送到
- 🔲 **宅配（黑貓、郵局）沒有串**：PLAN 只寫超商的狀態。宅配照舊手動填物流單號
- 🔲 **沒有取消物流單的 API**：物流單建好後要取消，到綠界後台處理，訂單在後台手動取消
- 🔲 萊爾富的列印寄件單在綠界測試環境回 HTTP 500（7-11、全家正常），正式環境上線後要實際印一次
- 🔲 沒有「到店」的通知信：超商會傳簡訊給收件人
- 🔲 物流狀態只保留最新一筆在 shipments；會改訂單的狀態都在訂單的狀態紀錄裡
- ⚠️ 狀態通知「不是即時」（綠界文件），通常幾小時內

### 測試

- ℹ️ `EcpayCheckMacValueTest`：MD5 驗證綠界測試環境實際回傳的內容；同一份資料用 SHA-256 不通過
- ℹ️ `CvsNameRuleTest`、前端 `validation.spec.js`：姓名規則，每個例子都在綠界測試環境實際送過
- ℹ️ `ShippingInfoValidatorTest`：超商取貨的收件人格式、OK 超商不能下單、宅配不限制
- ℹ️ `ShipmentIntegrationTest`（假的綠界 HTTP、真的資料庫，通知用 MockMvc 送 form 不帶 JWT）：
  - 建立物流單：送給綠界的欄位與 MD5 簽章正確，訂單已出貨、物流單號 = 寄件代碼＋驗證碼
  - 失敗情況：綠界拒絕（顯示綠界的原因）、連不到、回應簽章被竄改 → 訂單維持備貨中
  - 版本號不符、宅配訂單 → 不會呼叫綠界
  - 狀態通知：寄件（只記錄）→ 到店（已送達）→ 取件（已完成＋已付款）、重複通知、沒收到到店直接取件、未取件退回不加庫存、舊通知不倒退、偽造或用 SHA-256 簽的通知被拒絕
  - 列印寄件單的表單與簽章
- ℹ️ `EcpayLogisticsSandboxTest`：**真的連到綠界測試環境**建立物流單並驗證回應簽章。平常（含 CI）不跑，本機用 `ECPAY_SANDBOX_TEST=true` 打開
- ℹ️ 前端：後台建立物流單、綠界拒絕顯示原因、顯示物流狀態與列印、沒設定不顯示；結帳的姓名格式與超商選項
- ℹ️ 後端 418（1 個綠界測試環境的測試平常略過）、前端 208 個測試全部通過
- ℹ️ **實測**（本機後端＋前端＋綠界物流測試環境，Playwright 手機畫面）：
  - 下 7-11 超商訂單 → 確認 → 後台按「建立物流單並出貨」
  - 真的在綠界建立物流單：寄件代碼 D8858185、驗證碼 9836，訂單已出貨，顧客收到「已出貨」信（物流單號 D88581859836）
  - 「列印寄件單」開新分頁，顯示綠界的「7-ELEVEN 交貨便服務單」
  - 自己算 MD5 簽章送狀態通知：寄件 → 到店（已送達）→ 取件（已完成＋已付款），重複通知不多寫紀錄

本機模擬綠界物流通知（把物流編號換成後台顯示的「綠界物流編號」；HashKey／HashIV 是公開的測試值）：

```bash
python3 - 3799466 2073 包裹配達取件門市 "2026/11/16 09:00:00" <<'PY' > notify.txt
import sys, hashlib, urllib.parse
KEY, IV = 'XBERn1YOvpM9nfZc', 'h1ONHk4P4yqbl5LK'
p = {'MerchantID': '2000933', 'AllPayLogisticsID': sys.argv[1], 'RtnCode': sys.argv[2], 'RtnMsg': sys.argv[3],
     'UpdateStatusDate': sys.argv[4], 'LogisticsType': 'CVS', 'LogisticsSubType': 'UNIMARTC2C'}
s = 'HashKey=' + KEY + '&' + '&'.join(f'{k}={p[k]}' for k in sorted(p, key=str.lower)) + '&HashIV=' + IV
e = urllib.parse.quote_plus(s).lower().replace('%21', '!').replace('%28', '(').replace('%29', ')')
p['CheckMacValue'] = hashlib.md5(e.encode()).hexdigest().upper()
print(urllib.parse.urlencode(p))
PY
curl -X POST localhost:8080/api/logistics/ecpay/notify -H 'content-type: application/x-www-form-urlencoded' --data @notify.txt
```

## 整體檢查（P03 完成後）

P 系列做完後整個專案檢查一次：PLAN 的完成狀況、後來的任務讓前面的程式或註解變得不對的地方。

### 修掉的問題（都是 P01 加入線上付款後，和原本後台流程接不上的地方）

- ⚠️ **管理員可以手動「確認」還沒付款的線上付款訂單**：
  - 原因：B10 寫的時候「待付款 → 備貨中」本來就允許（狀態機），P01 沒有回頭擋
  - 後果：訂單變成「備貨中＋未付款」，顧客不能再付款（只有待付款能付）、逾時不會自動取消、超商取貨不代收貨款 → 等於沒收錢就出貨。之後顧客如果付款成功，狀態紀錄還會寫「請退款」
  - 修正：`AdminOrderService.confirm` 擋下待付款的訂單；後台的待付款訂單只顯示「取消訂單」，並說明「付款成功會自動確認」
  - 狀態機沒改（「待付款 → 備貨中」系統還是要用）：**狀態機管「哪個狀態能到哪個狀態」，「誰可以做」寫在 Service**
- ⚠️ **「完成」會把線上付款的付款時間蓋掉**：
  - 原因：B10 的 `complete`、M02 的 `autoComplete` 都是「標記已付款＋付款時間 = 現在」，對貨到付款是對的
  - 後果：線上付款的訂單 `paid_at` 從「金流通知的時間」變成「訂單完成的時間」，和綠界的紀錄對不上
  - 修正：改成共用的 `markPaidIfNeeded`（已經付款的不動）。P03 的物流通知本來就是這樣寫的
- ⚠️ **後台訂單列表沒有「待付款」的分頁**：A04 當時留了註解「P01 再加」，P01 忘了加。已補上
- ℹ️ 這三個都補了測試（`AdminOrderServiceTest`、`PaymentIntegrationTest`、前端的 `adminOrderActions`、`AdminOrdersView`、`AdminOrderDetailView`）
- 💡 教訓：新功能做完，要回頭檢查「原本的每個操作，遇到新的狀態組合會怎樣」。這次是先寫了新流程的測試，沒有測「舊操作＋新狀態」
- ✅ **`ProductCacheIntegrationTest.detail_isCached` 偶爾失敗**：已查出原因並修正（2026-12-02，見「修正：快取測試偶爾失敗」）。當時「Redis 逾時」的推測是錯的

### 補上的說明與註解

- ℹ️ `AdminOrderService` 類別說明：這個類別現在有兩種呼叫者（管理員用樂觀鎖、系統用悲觀鎖），以及為什麼不同
  - `loadForUpdate` 改名 `loadAndCheckVersion`：原本的名字像是有鎖資料列，其實只比對版本號
- ℹ️ `OrderStatus`、`PaymentStatus`、`CvsBrand`：每個值現在是誰、什麼時候設定的
  - `PaymentStatus.REFUNDED` 目前程式不會設定
  - `CvsBrand.OK` 已停止服務但不能刪
- ℹ️ `OrderService`、`CreateOrderRequest`：原本寫「貨到付款」「第 1 階段手動填門市」的地方
- ℹ️ `OrderTimeoutConfig`、`MessagingFailureConfig`：補上 P01 加的第二組延遲佇列與失敗佇列；提醒新增 `@RabbitListener` 時要一起宣告 `.failed` 佇列
- ℹ️ `LogisticsController`：現在還包含綠界的兩個回呼
- ℹ️ 文件：
  - README：Spring Boot 版本寫錯（3 → 4）、技術棧、啟動步驟的說明
  - `docs/deploy/D03-deploy.md`：服務數量、怎麼啟用綠界
  - 這份 NOTES：已經完成卻還標 🔲 的項目改成 ✅，D08 清單補上後來任務的待辦
  - PLAN 的「資料表設計」：補上 P 系列的變更
  - `docker-compose` 檔案開頭的說明
- ✅ 加上根目錄的 `.gitattributes`（`*.sh text eol=lf`）：在 Windows 上 clone 時，shell 腳本不會被轉成 CRLF（否則 D01 把 `check-server.sh` 放到主機上執行會失敗）
- ℹ️ **Flyway 的 migration 檔（`V1`～`V4`）裡的註解不能改**：Flyway 會比對檔案的 checksum，改一個字啟動就失敗。`V1` 裡「接金流（P01）時再加 ONLINE」這類舊註解就留著，實際的變更看 `V3`

### 還沒做、需要你決定或準備的

- ✅（已寫，線上網址與使用情況等上線後補；內容請自己讀過、改成你的說法）**README 還不是作品集的版本**：PLAN 最後的「README 要寫的內容」（架構圖、設計重點、併發與壓測數據、遇到的問題與解法）還沒寫。除了「線上網址、實際使用情況」要等上線，其他現在就可以寫
- ✅（都已準備好，見下方「D04 HTTPS」「D05 備份」）**D04（HTTPS）、D05（備份）沒有像 D01／D03 一樣先準備好設定檔與操作指南**：Nginx 的 HTTPS 設定、certbot 步驟、備份與還原腳本都可以先寫好、在本機驗證，等有主機與網域再實際操作
- ✅（見下方「標記已退款」）**退款之後沒有地方記錄**：到綠界後台退款後，訂單還是「已取消＋已付款」，後台的紅色提醒不會消失，分不出哪些已經退了。需要一個「標記已退款」的操作（把付款狀態改成 `REFUNDED`）
- ✅（見下方「標記已退款」）**後台訂單列表看不出哪些訂單要退款**（P01 已記錄）：API 有回傳付款狀態，列表加一個標籤就可以
- 🔲 **顧客看到「已取消＋已付款」時沒有說明**：訂單頁沒有告訴顧客款項會退回（文案要先和家人確認怎麼退、多久退）
- 🔲 **`CLAUDE.md` 有幾處過時**（那是你給 AI 的規則，沒有擅自修改）：
  - 「啟動本機資料庫：`docker compose up -d db`」→ 現在要 `db redis rabbitmq mailpit`
  - 技術棧沒有 Redis、RabbitMQ
  - 模組列表只寫 user、product、category、order，現在還有 shipping、dashboard、notification、timeout、payment、logistics、security、common
- 🔲 其餘需要主機／網域／家人確認的項目，見最上面的「上線前一定要處理（D08 檢查清單）」

## 標記已退款（整體檢查後補的功能）

### 做了什麼

- 後台訂單詳情頁：「已取消或已退回＋已付款」的訂單，紅色退款提醒裡多一個「標記已退款」按鈕。按下後付款狀態 已付款 → 已退款，提醒消失
- 後台訂單列表：需要退款的訂單顯示紅色的「需退款」標籤，標記後消失
- 顧客的訂單頁：付款方式後面顯示「（已退款）」
- API：`POST /api/admin/orders/{orderNo}/refund`，內容和其他操作一樣是 `{ version, note }`

### 設計

- ℹ️ **這裡不會真的退款**：退款還是到綠界廠商後台人工處理，這個按鈕只是記錄「已經退了」。對話框裡有寫清楚，避免家人以為按了就會退
- ℹ️ **只有「已取消或已退回＋已付款」可以標記**：還在出貨流程中的訂單標成已退款，會變成「沒收到錢卻照常出貨」
- ℹ️ **不經過狀態機**（訂單狀態沒變，變的是付款狀態），但一樣比對版本號、寫一筆狀態紀錄（誰、什麼時候標記的）。狀態沒變的紀錄在後台顯示成「紀錄（已取消）」，內容在備註
- ℹ️ **`paid_at` 保留**：之後查帳還看得到當初什麼時候付的；退款時間就是那筆紀錄的時間，沒有另外加欄位
- ℹ️ 不需要 migration：`payment_status` 的 CHECK 從 V1 就允許 `REFUNDED`
- ℹ️ 前端的「需不需要退款」判斷抽成 `needsRefund`（`utils/adminOrderActions.js`），詳情頁和列表共用

### 刻意沒做／之後要注意

- 🔲 **「同一張訂單付了兩次」不適用這個按鈕**：訂單照常出貨、狀態維持已付款，多付的那筆退款後沒有地方標記（狀態紀錄裡有「請退款其中一筆」的提醒）。極少發生
- 🔲 **標記錯了不能改回來**（沒有「取消標記」）；真的按錯要直接改資料庫
- 🔲 沒有依「需退款」篩選訂單列表：要到「已取消」「已退回」分頁找有紅色標籤的
- 🔲 顧客的訂單頁在「已取消＋已付款、還沒退」時仍然沒有說明（文案待和家人確認）

### 順便修掉的測試問題

- ⚠️ **`ShipmentIntegrationTest`（P03）把物流通知的時間寫死成 2026/11/15、11/16…**：日期一過，這些通知就比「物流單建立的時間」還舊，被程式當成晚到的舊通知略過，2 個測試失敗。**main 上的 CI 從 11/16 起會因此失敗**，這次一起修掉：改成「建立物流單的 N 天後」
- 💡 測試裡不要寫死「未來」的日期。需要固定時間就注入 Clock（`AdminDashboardServiceTest` 的做法），否則用相對於現在的時間

### 測試

- ℹ️ `AdminOrderServiceTest`：標記後是已退款、訂單狀態與付款時間不變、紀錄的操作者是管理員；備貨中的已付款、沒付款的已取消、已經標記過的都被拒絕
- ℹ️ `PaymentIntegrationTest`：取消後才付款成功 → 標記已退款
- ℹ️ `AccessControlTest`：新的 API 只有管理員能用
- ℹ️ 前端：詳情頁按「標記已退款」後提醒消失；列表的「需退款」標籤
- ℹ️ 後端 427（1 個略過）、前端 213 個測試全部通過

## D04 HTTPS（設定檔與指南已完成，待實際申請憑證）

> 和 D01、D03 一樣，真的申請憑證要等主機與網域。這個任務的產出是 **HTTPS 的設定、續期腳本、操作指南**，並在本機用自簽憑證把 HTTPS 模式實際跑過。

| 檔案 | 用途 |
|---|---|
| `deploy/nginx/https.conf.template` | HTTPS 的設定：80 轉址、443 網站、用 IP 連 443 直接拒絕 |
| `deploy/nginx/site.conf` | 從原本的 `default.conf` 抽出來的網站本體，HTTP／HTTPS 共用 |
| `deploy/nginx/acme-and-health.conf` | Let's Encrypt 驗證路徑、健康檢查路徑 |
| `deploy/docker-compose.prod.yml` | `certbot` 服務（平常不啟動）、兩個 volume、443 port、`TLS_MODE`／`DOMAIN` |
| `deploy/scripts/renew-cert.sh` | 續期＋重新載入 Nginx，給 cron 每天執行 |
| `docs/deploy/D04-https.md` | 操作指南（每個指令都有說明） |

### 設計

- ℹ️ **用 `deploy/.env` 的 `TLS_MODE` 切換，不是兩份 compose 檔**：預設 `http`，D03 部署完不用做任何事就能運作；申請到憑證後改成 `https`
  - 做法：Nginx 官方映像檔啟動時會把範本資料夾裡的檔案做變數替換後放進設定資料夾。`TLS_MODE=https` 時指到 HTTPS 的範本，產生的設定蓋掉 HTTP 的版本；`http` 時指到不存在的資料夾，什麼都不做
  - 只替換 `${DOMAIN}`（`NGINX_ENVSUBST_FILTER`），不會動到 Nginx 自己的 `$host`、`$uri`
- ℹ️ **網站本體抽成共用的 `site.conf`**：HTTP 和 HTTPS 的行為保證一樣，之後改路由只改一個地方
- ℹ️ **certbot 用容器跑、webroot 驗證**：
  - 主機不用另外安裝 certbot；憑證放在 Docker volume，web 唯讀掛載
  - webroot：驗證檔由正在運作的 Nginx 提供，申請和續期都**不用停網站**
  - `profiles: ["certbot"]`：平常 `up -d` 不會啟動，只有 `run --rm certbot ...` 才跑
- ℹ️ **順序是「先 HTTP 模式申請憑證，再切 HTTPS」**：Nginx 找不到憑證檔會啟動失敗。本機實測過這個情況：web 一直 Restarting、log 是 `cannot load certificate`，指南的常見問題有寫
- ℹ️ **80 port 轉址固定轉到 `${DOMAIN}`**，不用請求帶來的 Host：別人亂填 Host 也不會被轉到別的網站（實測）
- ℹ️ **用 IP 或其他網域連 443 直接拒絕**（`ssl_reject_handshake`），不會把憑證給掃描的人看
- ℹ️ **HSTS 先設 1 天**：瀏覽器記住後，HTTPS 壞掉網站就打不開。穩定後再改 1 年（指南第 8 節）。沒有加 `includeSubDomains`、`preload`（會影響之後的子網域，而且很難撤回）
  - 值用 `map $scheme` 決定：HTTP 的回應是空字串，Nginx 不會送出空的 header，所以 HTTP 模式不受影響
- ⚠️ **實測抓到：`/api` 的回應有兩份 HSTS**。後端收到 `X-Forwarded-Proto: https` 後，Spring Security 會自己送一份（1 年、含子網域），和 Nginx 的衝突。在 `/api` 用 `proxy_hide_header` 隱藏後端的那份
- ℹ️ **健康檢查改成 `/nginx-health`**：HTTPS 模式下 80 port 的首頁會轉址到 `https://網域`，容器裡的檢查程式不一定連得到
- ℹ️ **續期用 cron 每天跑**：`certbot renew` 只有剩不到 30 天才真的續期，每天檢查等於有很多次重試機會。續期後 `nginx -s reload`（Nginx 把憑證讀在記憶體裡，不 reload 還是舊的）
- ℹ️ CI 多一步：用臨時的自簽憑證檢查 HTTPS 模式的 Nginx 設定（範本是啟動時才產生的，原本的 `nginx -t` 檢查不到）

### 刻意沒做／之後要注意

- 🔲 **真的向 Let's Encrypt 申請還沒做過**（需要網域）。`certbot certonly` 那行指令是照文件寫的，沒有實際跑過；指南第 3 步先用 `--dry-run`
- 🔲 **切成 HTTPS 時 `SITE_URL` 要一起改**，否則 CORS 會擋掉登入等 API（指南有寫，常見問題也有）
- 🔲 HSTS 改成 1 年要改兩個檔案（`default.conf`、`https.conf.template`）再重新建置
- 🔲 沒有 `www.` 轉址：只申請一個網域。需要的話加 `-d www.網域` 並在 `server_name` 加上
- 🔲 憑證到期的提醒靠 Let's Encrypt 的 Email 和 D07 的外部監控，沒有另外寫
- ⚠️ 憑證在 `letsencrypt` volume 裡：`down -v` 會刪掉，要重新申請（每週 5 次的限制）。D05 的備份可以不含它（重新申請即可）

### 驗證（本機，正式環境的 compose，自簽憑證代替 Let's Encrypt）

- ℹ️ HTTP 模式（預設）：網站正常、沒有 HSTS、驗證路徑讀得到放進 volume 的檔案、不存在的驗證檔回 404（不是首頁）
- ℹ️ HTTPS 模式：
  - `http://` 任何網址 → 301 到 `https://網域/同一個路徑`；亂填 Host 也轉到正確的網域
  - 80 port 的驗證路徑、`/nginx-health` 不轉址
  - `https://` 首頁 200、HTTP/2、API 正常、HSTS 只有一份
  - 用 IP 連 443、用 TLS 1.1 連線都被拒絕；TLS 1.2 可以
- ℹ️ `renew-cert.sh` 實際執行：certbot 容器啟動、Nginx 設定檢查與 reload 都成功，reload 後網站正常
- ℹ️ 這個環境的 Docker 建置不了前端（沙盒的網路限制），驗證時是把新的設定檔套在既有的 web 映像檔上；**完整的 `docker build` 由 CI 的「建置正式環境映像檔」驗證**

## D05 備份與還原（腳本與指南已完成，待主機上設定排程）

> 產出是**備份、還原演練、還原三個腳本＋操作指南**，並在本機用正式環境的 compose 實際做過：備份 → 把所有資料刪掉（`down -v`）→ 從備份還原。

| 檔案 | 用途 |
|---|---|
| `deploy/scripts/backup.sh` | 每日備份：`pg_dump`＋圖片打包 → 檢查 → 刪過期的 → 複製到主機外 |
| `deploy/scripts/verify-backup.sh` | 還原演練：還原到暫時的資料庫，和現在的資料比筆數（不動正式資料） |
| `deploy/scripts/restore.sh` | 真的還原（取代目前的資料） |
| `deploy/scripts/backup-lib.sh` | 共用設定 |
| `docs/deploy/D05-backup.md` | 操作指南 |

### 設計

- ℹ️ **`pg_dump -Fc`（自訂格式）**：匯出某一瞬間一致的資料，網站不用停；已壓縮；還原前可以先列出內容檢查
- ℹ️ **備份完立刻檢查**：`pg_restore --list` 讀得懂、裡面有資料表才算成功。最怕的是「其實失敗了，卻留下一個看起來正常的檔案」
  - 先寫到 `.partial`、成功才改名：檔名是 `.dump` 的一定是完整的；中途失敗會刪掉寫到一半的檔案
  - `set -euo pipefail`：管線中任何一段失敗（例如 `pg_dump` 失敗但寫檔成功）都會停下來
- ℹ️ **成功之後才刪舊的備份**：備份連續失敗時，舊的會一直留著，不會被刪光
- ℹ️ **另外有「還原演練」腳本**（PLAN 要求實際做一次還原測試）：還原到暫時的資料庫、比對每張表的筆數與最新訂單時間，做完刪掉。不動正式資料，可以每個月跑
- ℹ️ **真的還原時的保護**：要輸入資料庫名稱確認；先把現在的資料另存一份；停後端；整個還原包在一個交易（失敗就全部復原）
- ℹ️ **圖片從 web 容器打包、從 backend 容器解回去**：volume 在 web 是唯讀、在 backend 可寫，不用另外拉映像檔
- ℹ️ **設定讀 `deploy/.env`**（資料庫名稱、帳號、備份位置、保留天數）：用 `grep` 取值，不直接 `source`（密碼裡可能有 shell 的特殊字元）
- ℹ️ **備份檔權限 600、資料夾 700**（`umask 077`）：裡面有顧客個資
- ℹ️ **主機外的備份用 rclone**：`copy`（只上傳，不會因為主機上的檔案不見就刪遠端的）＋`delete --min-age`（遠端自己的保留天數，預設 30）

### 測試時抓到的問題

- ⚠️ **還原後前台的商品列表還是空的**：Redis 快取了還原前「沒有商品」的結果（R01 的快取，10 分鐘）。`restore.sh` 加上清除 Redis
- ⚠️ **`verify-backup.sh` 不帶參數時什麼都沒印就結束**：找最新備份的地方把萬用字元放在引號裡，找不到檔案；又因為 `set -e`，在取值的地方失敗會讓腳本靜靜結束。改用 `find`，找不到時顯示說明
- ⚠️ `restore.sh` 還原前自動另存的 `before-restore-*.dump` 原本不會被清掉，加進過期刪除的範圍

### 刻意沒做／之後要注意

- 🔲 **rclone 沒有實際連過雲端**：這個環境裝不了 rclone，只用假的指令確認「有設定時會呼叫、失敗時整個腳本算失敗」。參數是照文件寫的，上線設定後要實際跑一次並用 `rclone ls` 確認檔案有上去
- ⚠️ **RabbitMQ 沒有備份**：還原後，原本排定的「7 天自動完成」「逾時未付款取消」不會發生，要手動處理那些訂單（指南最上面有寫）。還沒寄出的通知信也會消失
- ⚠️ **`deploy/.env` 不在備份裡**：請存到密碼管理器。沒有它換新主機時要重新產生密碼（顧客要重新登入），綠界的金鑰要回後台查
- 🔲 **每天一份完整備份，沒有增量**：圖片多了之後佔空間（14 天 × 全部圖片）。之後可以改成圖片用 `rclone sync` 直接同步、不打包
- 🔲 **最多損失一天的資料**（每天備份一次）。要更短要用 PostgreSQL 的 WAL 歸檔（持續備份），以家庭小店的訂單量先不做
- 🔲 **備份失敗不會主動通知**：要看 `~/backup.log`。之後可以接 D07 的外部監控（例如 healthchecks.io 這類「沒有定期回報就通知」的服務）
- 🔲 遠端的備份沒有加密（指南有提 rclone crypt 的做法）

### 驗證（本機，正式環境的 compose）

- ℹ️ 建立測試資料（分類、商品＋上傳圖片、會員、2 筆訂單）→ `backup.sh`：資料庫 8 張表、圖片 1 個檔案，檔案權限 600
- ℹ️ 備份後再下第 3 筆訂單 → `verify-backup.sh`：備份 2 筆、現在 3 筆，暫時的資料庫用完有刪掉
- ℹ️ **`down -v` 刪掉所有資料** → 重新啟動（空的網站，圖片 404）→ `restore.sh`：
  - 商品、庫存、2 筆訂單都回來了，第 3 筆（備份後才下的）不見，符合預期
  - 顧客用原本的密碼可以登入
  - 圖片內容和備份前逐位元組相同
- ℹ️ 確認字打錯 → 取消、沒有任何變更
- ℹ️ 壞掉的備份檔（截斷）→ 還原演練報錯
- ℹ️ 沒有任何備份時 → 顯示說明
- ℹ️ 20 天前的檔案 → 被刪除，新的保留
- ℹ️ 測試用的後端映像檔是之前建的舊版（資料表到 V2，沒有 `payments`、`shipments`，比對表上顯示 `-`）：腳本不依賴資料表有哪些，新版一樣適用

## 登入失敗次數限制（B06 起就記著的待辦）

### 做了什麼

- 同一個 IP 對同一個帳號，15 分鐘內失敗 5 次 → 這個來源對這個帳號鎖到 15 分鐘期滿
- 同一個 IP 不管猜哪個帳號，15 分鐘內失敗 30 次 → 這個 IP 鎖到期滿
- 被鎖時回 429，訊息「登入失敗次數過多，請 15 分鐘後再試」；前端登入頁會直接顯示這個訊息（不用改前端）
- 計數存在 Redis（`mamashop:login-fail:*`）；設定在 `app.login-limit`（`LOGIN_LIMIT_*` 環境變數可以調整）

### 設計

- ℹ️ **帳號的計數包含 IP，不是只看 Email**：只看 Email 的話，任何人故意輸錯 5 次就能把別人（例如管理員）鎖在外面。現在被鎖的只有亂猜的那個來源，本人從自己的網路照常登入（有測試）
- ℹ️ **另外有只看 IP 的上限**：擋「同一個來源換著不同帳號猜」
- ℹ️ **帳號不存在也算失敗**：否則從「會不會被鎖」就能看出哪些 Email 有註冊
- ℹ️ **被鎖時連密碼對不對都不檢查**：鎖住之後還告訴對方密碼對錯，等於沒鎖
- ℹ️ **登入成功只清帳號的計數，不清 IP 的**：否則攻擊者每猜幾次就登入一次自己的帳號，IP 的計數永遠不會滿
- ℹ️ **計數＋到期時間用 Lua 腳本一次做完**（和 R02 一樣）：分成兩個指令時，中間失敗會留下永遠不過期的計數，等於永久鎖住
- ℹ️ **Email 雜湊後才當 Redis 的 key**：不把使用者輸入的任意字串直接當 key，Redis 裡也不留下明文 Email
- ℹ️ **Redis 連不到時放行**（只記 log）：和 R01、R02 一致，Redis 壞掉不能讓所有人都登不進去。那段時間沒有次數限制，密碼還有 BCrypt 擋著
- ℹ️ **IP 用 `request.getRemoteAddr()`**：正式環境後端設定了 `SERVER_FORWARD_HEADERS_STRATEGY=native`（D03），拿到的是 Nginx 轉來的使用者 IP，不是 Nginx 容器的 IP
- ℹ️ 做在後端而不是 Nginx 的 `limit_req`：Nginx 只能依 IP 限制「請求頻率」，分不出登入成功或失敗、也分不出是哪個帳號

### 刻意沒做／之後要注意

- 🔲 **很多不同 IP 一起猜同一個帳號擋不住**（每個 IP 各有 5 次）。要擋得加「只看帳號」的上限，但那又能被拿來把別人鎖在外面；家庭小店先不處理
- 🔲 **同一個 IP 後面有很多人時會互相影響**（公司、學校、手機電信的共用 IP）：30 次失敗後整個 IP 鎖 15 分鐘。真的遇到再調高 `LOGIN_LIMIT_PER_IP`
- 🔲 **本機開發時所有人的 IP 都是 127.0.0.1**（經過 Vite 的 proxy）：自己連續輸錯 5 次會被鎖 15 分鐘。解法：`docker compose exec redis redis-cli --scan --pattern "mamashop:login-fail:*"` 找到後刪掉，或在 `.env` 設 `LOGIN_LIMIT_ENABLED=false`
- 🔲 沒有通知帳號的主人「有人在猜你的密碼」；沒有驗證碼（CAPTCHA）
- 🔲 註冊、其他 API 沒有頻率限制
- ⚠️ 家人被鎖住時：等 15 分鐘，或在主機上清掉計數（指令同上，加 `-f deploy/docker-compose.prod.yml`）

### 測試

- ℹ️ `LoginRateLimitIntegrationTest`（真的 Redis、MockMvc 指定來源 IP，上限調成 3／6）：
  - 失敗 3 次後，正確的密碼也被拒絕（429）
  - 別的 IP 用正確密碼照常登入
  - 登入成功後計數歸零
  - 同一個 IP 猜 6 個不同帳號（含不存在的）後被鎖，別的 IP 不受影響
  - 計數有到期時間
- ℹ️ `LoginRateLimitRedisDownTest`：Redis 連不到時登入照常回 401，不是 500、也不會被鎖
- ℹ️ 其他測試預設關閉這個功能（很多測試故意用錯的密碼登入，都來自 127.0.0.1、共用 Redis）
- ℹ️ 後端 433 個測試（1 個略過）全部通過

## 隱私權政策頁面（D08 的項目，商店資料暫定）

### 做了什麼

- 新頁面 `/privacy`（`views/PrivacyView.vue`），不用登入就能看
- 前台每一頁的頁尾有連結；註冊頁的按鈕下方有「註冊即表示您已閱讀並同意隱私權政策」
- 商店名稱、負責人、聯絡 Email、更新日期放在 `frontend/src/config/shop.js`

### 設計

- ℹ️ **內容照網站實際的行為寫**，不是套範本：蒐集哪些資料（註冊、下單、付款結果、連線紀錄與登入失敗次數）、用途、提供給誰（物流、綠界、寄信服務、主機）、怎麼保護、瀏覽器裡存了什麼（沒有追蹤用的 Cookie；登入狀態、購物車、結帳草稿存在瀏覽器）、保存多久、個資法的權利、聯絡方式
- ⚠️ **商店資料是暫定值**（你說先隨便設定）：`shop.js` 的 `placeholder: true` 時，頁面最上面會顯示「本頁為暫定版本」的黃色提醒。這是故意的——避免忘記改就上線，顧客寫信到不存在的信箱
- ℹ️ 註冊頁用「註冊即表示同意」的文字，沒有做必須勾選的核取方塊（較簡單；要更嚴謹可以改成勾選才能註冊）

### 上線前要做（D08）

- 🔲 改 `frontend/src/config/shop.js`：`operator`（負責人或商號）、`contactEmail`（真的收得到信的信箱）、`privacyUpdatedAt`，然後 `placeholder: false`
- 🔲 **內容請自己讀過並確認**：這不是法律意見。特別是「六、資料保存多久」的期間、「三、資料會提供給誰」要和實際選用的寄信服務、主機廠商一致
- 🔲 之後功能有變（新增付款方式、裝分析或廣告工具、換服務商）要回來改這一頁
- 🔲 沒有「刪除帳號」的功能：顧客要求刪除時目前要手動處理（資料庫），訂單紀錄依法令保存
- 🔲 沒有服務條款、退換貨政策頁面（PLAN 沒有要求；網路購物有七天鑑賞期的規定，上線前建議補上退換貨說明）

### 測試

- ℹ️ `PrivacyView.spec.js`：各段落都在、聯絡信箱的連結、暫定值時顯示提醒、不用登入
- ℹ️ 手機畫面（Playwright，iPhone 13）：沒有橫向捲動，頁尾連結與註冊頁的同意文字正常
- ℹ️ 前端 216 個測試全部通過

## 展示站（Vercel＋Render＋Neon，2026-11-17 已部署：<https://mamashop-demo.vercel.app>）

> 給面試官看的免費展示站。正式站仍然是 D01～D08（自己的主機）。**沒有另開分支**：同一份 main，差別只有設定。

| 檔案 | 用途 |
|---|---|
| `frontend/vercel.json` | `/api`、`/uploads` 轉給 Render；前端路由的 fallback；安全 header |
| `render.yaml` | Render 的服務與環境變數 |
| `docs/deploy/DEMO-vercel-render-neon.md` | 操作指南 |

### 設計

- ℹ️ **不開長期分支**：兩條分支會越差越遠，每個修正都要做兩次。這個專案的 Redis、RabbitMQ、綠界、寄信本來就是「沒設定就關閉、網站照常運作」，所以展示站只需要一組不同的環境變數
- ℹ️ **程式只改了一行**：`application.yml` 的資料庫網址後面加 `${DB_URL_PARAMS:}`（預設空的）。Neon 要求加密連線，展示站設成 `?sslmode=require`；正式站不受影響
- ℹ️ **沒有 Redis、RabbitMQ 時要關哪些東西**（都是環境變數，寫在 `render.yaml`）：
  - `CACHE_TYPE=none`、`LOGIN_LIMIT_ENABLED=false`
  - `NOTIFICATION_ENABLED=false`、`ORDER_TIMEOUT_ENABLED=false`
  - `SPRING_RABBITMQ_LISTENER_SIMPLE_AUTO_STARTUP=false`：不關的話消費者會一直重試連線，log 被洗版
  - 防重複下單（R02）沒有開關：連不到 Redis 就放行，每次多等約 0.5 秒
- ℹ️ **JVM 記憶體要自己設上限**：Render 免費方案只有 512MB，Dockerfile 的 `MaxRAMPercentage=75` 會讓 heap 用到 384MB，加上 metaspace 等會超過。用 `JAVA_TOOL_OPTIONS` 設 `-Xmx256m`（明確的 `-Xmx` 優先於百分比），不改 Dockerfile（正式站不受影響）
- ℹ️ **連線池配合 Neon 的自動暫停**：不保留閒置連線、不定期 ping（`minimum-idle=0`、`keepalive-time=0`），沒人用的時候 Neon 才會暫停、不耗運算時數
- ℹ️ **前端用 Vercel 的 rewrite 轉發 API**，不是讓瀏覽器直接連 Render：對瀏覽器來說還是同一個網站（和正式站經過 Nginx 一樣），token、CSP 的設定都不用改
- ℹ️ 圖片、通知信、延遲任務照你的決定用「簡單的做法」：圖片會在 Render 重啟時消失；不接 RabbitMQ

### 本機驗證（用 Docker 限制成 512MB、0.1 CPU，Redis 與 RabbitMQ 停掉，環境變數同 `render.yaml`）

- ℹ️ 啟動成功、沒有錯誤；穩定後記憶體約 300MB，沒有被強制結束
- ⚠️ **啟動要 150～170 秒**（0.1 CPU）。試過延遲初始化（`spring.main.lazy-initialization`），只快 10 秒，沒有採用
  - Vercel 轉發最多等 120 秒：休眠後第一次打開會失敗，等一下重新整理才正常。指南最上面有寫
- ℹ️ 註冊、登入、下單、後台訂單列表都正常；log 只有「Redis 無法使用，這次下單不檢查重複」的警告（預期的）
- ℹ️ 來自前端網域的 CORS 預檢通過
- ℹ️ `DB_URL_PARAMS` 有帶進連線網址（用一個無害的參數測；本機的 PostgreSQL 沒有開 SSL，`sslmode=require` 本身沒辦法在本機測）

### 還沒驗證／之後要注意

- ✅ **已實際部署並驗證**（2026-11-17）：`render.yaml` 的 Blueprint 直接成功；`vercel.json` 的轉發、前端路由都有生效。註冊、下單、後台處理訂單、上傳圖片都正常。紀錄在指南最後的「實際操作紀錄」
- ✅ Render 給的後端網址和 `frontend/vercel.json` 的預設值相同，不用改
- ✅ **展示用帳號**：公開的是一般顧客 `test001@example.com`（README 有密碼）；管理員帳號不公開。⚠️ 這個帳號的密碼是公開的，任何人都能登入、改它的密碼，被改掉的話到後台「管理員」頁沒辦法重設顧客密碼——直接再註冊一個新的展示帳號、更新 README 即可
- 🔲 展示站沒有備份（資料是示範用的，壞了重建）
- 🔲 之後如果要讓展示站也有圖片：把圖片存到雲端儲存空間（要改 `ImageStorageService`，是一個新功能）
- 🔲 之後新增「一定需要 Redis 或 RabbitMQ 才能運作」的功能時，要記得展示站沒有這兩個


## 資安稽核修正（Cloudflare security-audit skill，2026-12-06，稽核對象 commit f11c053）

稽核只看原始碼＋本機沙箱，沒有對正式站或綠界發任何請求。報告沒有進版控（放在當次雲端 session 的暫存區）。依建議順序修了下面四項，其他「強化建議」這次都沒做。

### 1. 後台改商品會蓋掉顧客扣的庫存（稽核等級 Low，已重現）

- ✅ `Product` 加 `@DynamicUpdate`：UPDATE 只寫有變動的欄位。Hibernate 預設會寫回所有欄位，後台改名稱／狀態／圖片時把「載入當下的舊 stock」一起寫回，期間顧客下單扣掉的數量就不見了（可能超賣）
- ✅ 新增 `AdminProductStockOverwriteTest`：把 `ProductCacheEvictor` 換成 mock，在「載入商品之後、寫回之前」用另一個交易扣 3 件並 commit。修正前兩個測試都是 10（失敗），修正後是 7
- ℹ️ **沒有**把 `stock` 標成 `@Column(updatable = false)`：很多測試用 `setStock()` + `save()` 準備資料，改了會讓那些測試靜靜地失效
- 🔲 沒加 `@Version`（樂觀鎖）：兩位管理員同時改同一個商品，後存的會蓋掉先存的「同一欄位」（例如狀態）。家庭小店管理員少，先不做；要做的話需要 Flyway migration 加 `version` 欄位

### 2. 一個帳號可以用貨到付款訂單佔住全部庫存（稽核等級 Medium，已重現）

- ✅ 下單時檢查這位顧客「待付款＋待確認」的訂單數，達上限就回 `TOO_MANY_OPEN_ORDERS`（409，訊息「您還有未處理的訂單…」），庫存不會扣
  - 上限是設定 `app.order.max-open-orders`（環境變數 `ORDER_MAX_OPEN`），預設 3；`docker-compose.prod.yml` 已加上這個變數。0 = 不限制
  - 前端不用改：結帳頁遇到沒特別處理的錯誤會直接顯示後端的訊息
- ✅ **先鎖會員再數**（`UserRepository.findByIdForUpdate`，`SELECT ... FOR UPDATE`）：只「先數再建立」的話，同一個人同時送出好幾筆，每一筆都數到舊的數量而全部通過。實測拿掉鎖時 10 筆同時送出會成功 6 筆，加上鎖剛好 3 筆
  - 鎖的順序固定是「會員 → 商品」，不會和其他下單形成死結；不同會員鎖不同列，互不影響
- ✅ 測試設定預設 `max-open-orders=0`：`OrderConcurrencyTest` 等測試用同一個帳號同時下幾十筆，開著上限會讓它們失去意義。新的 `OpenOrderLimitIntegrationTest` 自己設成 3（第 4 筆被擋、取消一筆後可再下、不影響別的顧客、10 筆同時只成功 3 筆）
- ⚠️ **展示站**：公開的展示帳號 `test001@example.com` 大家共用，累積 3 筆待確認訂單後其他人就不能用它下單（訪客可以自己取消訂單）。需要的話在 Render 設 `ORDER_MAX_OPEN` 調高或設 0
- 🔲 沒做「貨到付款訂單太久沒確認自動取消」：上限已經擋住大量佔庫存，自動取消可能誤取消家人還沒來得及看的正常訂單
- 🔲 註冊仍然不需要驗證 email：攻擊者可以換帳號再佔 3 筆。真的遇到再考慮 email 驗證或註冊限流（之前已記錄為刻意未做）

### 3. 登入失敗次數限制可以用假的 X-Forwarded-For 繞過（稽核列為待確認，原始碼面已修）

- ✅ `deploy/nginx/site.conf`：`X-Forwarded-For` 改成 `$remote_addr`（覆寫），不再用 `$proxy_add_x_forwarded_for`（保留使用者送來的值再接在後面）
  - 原因：後端 `SERVER_FORWARD_HEADERS_STRATEGY=native` 用 Spring Boot 預設的信任範圍，**所有私有網段（含 Docker 的 172.16/12）都被當成代理**。Nginx 看到的來源如果是 Docker 內部位址，後端就會往左拿使用者自己填的值當成真實 IP，換一個假 IP 就換一組登入失敗計數
- ✅ 本機驗證（Docker 跑 `nginx:1.27-alpine` 載入這份設定，後端換成一個只印出 header 的小程式，送 `X-Forwarded-For: 198.51.100.77`）：
  - 修改前後端收到 `198.51.100.77, 172.19.0.1`：而且 Nginx 看到的來源剛好就是 Docker gateway（`172.19.0.1`），正是會被繞過的情況
  - 修改後只收到 `172.19.0.1`，假 IP 被丟掉；`nginx -t` 通過
- ℹ️ 後端不用改：只有一個值時，就算它是私有位址也只會被當成來源 IP，不會再往左找
- ⚠️ **還沒解決的另一半（部署設定，要在主機上確認）**：如果 IPv6 的連線是 docker-proxy 轉進來的，Nginx 看到的所有這類使用者都是同一個 Docker gateway 位址，會**共用**「同一個 IP 30 次」的計數（一個人猜錯太多次，所有 IPv6 使用者一起被鎖 15 分鐘）。檢查方式：主機上 `ss -tlnp | grep -E ':(80|443)'` 看有沒有 `docker-proxy` 聽 `[::]`，或 `docker compose logs web` 看外部請求的來源是不是 172.x。真的是的話，要讓 Nginx 直接聽 IPv6（`listen [::]:80;`）或開 Docker 的 IPv6／關 userland-proxy，這次沒做

### 4. 綠界通知：檢查碼驗的值和程式讀的值可能不同（稽核列為待確認，原始碼面已修）

- ✅ `EcpayCheckMacValue.verify`：參數名稱只差大小寫（例如 `RtnCode` 和 `rtncode`）就直接不通過。金流、物流通知都走這裡
  - 原因：算檢查碼時參數名稱不分大小寫（`TreeMap(CASE_INSENSITIVE_ORDER)`），同名的只會留下最後一個值；程式讀參數卻用精確的名稱（`params.get("RtnCode")`）。拿到一則綠界真的簽過的通知，在前面多塞一個只差大小寫的參數，檢查碼驗的是原本的值（通過），程式讀到的卻是塞進去的值
  - 綠界本身不會送出名稱重複的參數，正常的通知不受影響（既有的金流、物流整合測試都通過）
- ✅ `EcpayCheckMacValueTest` 新增測試：修正前「塞了假 RtnCode 的通知」驗證通過（測試失敗），修正後不通過
- ℹ️ 真的被利用的前提是攻擊者先拿到一則真的物流通知（例如 Nginx 或 log 有記錄通知的內容）。正式主機上確認沒有記錄 `/api/logistics/ecpay/notify` 的 request body
- 🔲 稽核的其他強化建議這次沒做：檢查碼組字串時 `&`、`=` 沒有跳脫
- ✅ 啟動時擋「正式網址＋公開測試金鑰」、log 不記綠界原始內容：見下方「綠界上線前強化」（2026-12-07）

### 稽核報告存檔

- ✅ 報告放在 `docs/security-audit/2026-12-06/`（`REPORT.md` 總結、`FINDINGS-DETAIL.md` 已確認問題的重現細節、`NEEDS-VALIDATION.md` 待確認線索）。`REPORT.md` 最上面有後續處理狀態
- ✅ 部署後在正式站確認：主機沒有公開 IPv6、網域沒有 AAAA 紀錄、Nginx 存取紀錄的來源都是公開 IP；Redis `evicted_keys:0`、用量約 1.24MB／64MB；B1～B4（未處理訂單上限、假 X-Forwarded-For、改商品不影響庫存、綠界測試付款與物流單）都測過

---

## 購物須知／退換貨頁面、經營者資訊改由主機設定（正式營業前，2026-12-06）

### 做了什麼

- ✅ 新增 `/terms`「購物須知與退換貨政策」頁（`TermsView.vue`），頁尾加連結：經營者資訊、付款方式、運費、出貨時間、7 天猶豫期、客製化商品例外、瑕疵處理、退款方式、防詐騙提醒、聯絡方式
- ✅ 結帳頁送出前要勾選「我已閱讀並同意購物須知與退換貨政策，了解客製化商品不適用七天猶豫期」，沒勾不能送出
- ✅ 經營者資訊（負責人、Email、電話、地址、客服時間）改成主機 `deploy/.env` 的 `SHOP_*`，後端 `GET /api/shop-info`（公開）提供給隱私權政策與購物須知頁；`shop.js` 只留店名與兩頁的更新日期

### 設計

- **個資不寫進程式**：repo 是公開的，負責人姓名、手機、Email 寫進 `shop.js` 會永久留在 GitHub 歷史紀錄。放在 `deploy/.env`，網站照樣顯示
  - 沒填完（負責人、Email、電話、地址任一空白）時 `complete=false`，兩頁最上面顯示「暫定版本」的提醒，空的欄位顯示「待補」，避免忘了填就上線
  - 前端用 Pinia（`stores/shop.js`）只查一次；查詢失敗就當成沒填，不影響其他功能
- **運費不寫死**：購物須知直接讀後台「運費」設定，後台改了頁面跟著變
- **沒開線上付款時**不列出信用卡付款與刷退
- **勾選只在前端**：沒有存到訂單裡。要留下「顧客同意過」的紀錄（例如訂單加欄位記錄同意的版本與時間）需要改資料表，這次沒做
- **規則（店家決定）**：成品 1～3 天出貨、客製化依需求；猶豫期內退貨運費由本店負擔（消保法第 19 條「無須負擔任何費用」）；客製化商品不適用猶豫期；瑕疵 7 天內拍照聯絡，換新或退款、來回運費本店負擔；貨到付款退款只匯到收件人本人名下帳戶（防第三方詐騙）
- ⚠️ 頁面內容不是法律意見：上線前請對照消保法、「零售業等網路交易定型化契約應記載及不得記載事項」、「通訊交易解除權合理例外情事適用準則」，必要時問消保官

### 部署時要做

- 🔲 主機 `deploy/.env` 加上 `SHOP_OPERATOR`、`SHOP_CONTACT_EMAIL`、`SHOP_PHONE`、`SHOP_ADDRESS`、`SHOP_SERVICE_HOURS`（範本在 `deploy/.env.example`），再跑 `update.sh`
- ℹ️ **`deploy/.env` 可以寫中文**：實測正式環境的後端映像檔（eclipse-temurin）預設 `LANG=en_US.UTF-8`，Java 讀中文環境變數正常。本機開發時如果 shell 沒有設定 `LANG`，Java 會把中文讀成亂碼（本機要測中文時先 `export LANG=C.UTF-8`）；根目錄的 `.env` 由 Spring 用 ISO-8859-1 讀，一樣不要寫中文
- ℹ️ 展示站（Render）沒設定 `SHOP_*`，兩頁會顯示「暫定版本」，符合展示用途

### 測試

- 後端：`ShopInfoIntegrationTest`（有設定／沒設定）、`AccessControlTest` 加上 `/api/shop-info` 公開
- 前端：`TermsView.spec`、`PrivacyView.spec`（改成讀 API）、`stores/shop.spec`、`CheckoutView.spec`（沒勾選不能送出；其他測試預設勾選）；lint、建置通過
- 本機用 iPhone 13 尺寸截圖確認購物須知頁與結帳勾選（長文字會換行）

## 商品多張圖片（PLAN 以外的新需求，2026-12-06）

店家實際上架時提出：同一個商品會多角度拍攝。決定：**每個商品最多 8 張，第 1 張是封面**，後台用「設為封面／←／→／刪除」按鈕排序（不用拖曳：手機上拖曳容易誤觸）。

### 做了什麼
- 後端：
  - Flyway `V5__product_images.sql`：新表 `product_images`（product_id、image_path、sort_order），既有的單張圖片搬過去當第 1 張
  - `ProductImage` entity、`ProductImageRepository`
  - `AdminProductImageService`：新增（加在最後）、刪除、移到指定位置
  - `AdminProductController`：`POST /{id}/images`、`DELETE /{id}/images/{imageId}`、`PATCH /{id}/images/{imageId}/position`（body `{"position": 0}`）
  - **舊的 `POST /{id}/image`（單張、換圖）移除**，前端同時改掉
  - `AdminProductResponse` 加 `images`（[{id, url}]，只有單一商品的回應有，列表是 null）；`ProductDetailResponse` 加 `imageUrls`
  - `ErrorCode.TOO_MANY_PRODUCT_IMAGES`（409）
- 前端：
  - `components/admin/ProductImageGrid.vue`：只負責顯示與發出 move／remove 事件，不呼叫 API
  - `AdminProductFormView`：新增商品時圖片先放在瀏覽器（pending），建立商品後依序上傳；編輯商品時每個操作**立即儲存**（呼叫 API 後換成後端回傳的順序）。可以一次選多張，超過 8 張只取前面的
  - `ProductDetailView`：大圖＋縮圖列、左右箭頭（頭尾相接）、「3 / 5」計數；只有一張時不顯示縮圖

### 設計
- **`products.image_path` 保留當封面副本**：商品列表、購物車、後台列表都只要封面；如果改成每次從 `product_images` 找第 1 張，列表每個商品都要多查一次（N+1）或寫 JOIN＋子查詢。代價是兩邊要同步：所有圖片操作都在同一個交易裡重新編號並寫回 `image_path`（`saveOrder`）
- **先鎖商品再數張數**（`ProductRepository.findByIdForUpdate`，`SELECT ... FOR UPDATE`）：和 B 系列「先鎖會員再數未處理訂單」同一個問題——兩個請求同時數到 7 張就會一起變 9 張。測試 `concurrentUploads_neverExceedLimit` 同時送 12 張，只會成功 8 張
  - 存檔（寫磁碟）放在鎖之前：鎖住商品這一列時，顧客下單扣這個商品的庫存也要等，鎖越短越好
  - 鎖的查詢不 JOIN 分類：PostgreSQL 的 FOR UPDATE 會連 JOIN 進來的列一起鎖
- **不設 UNIQUE(product_id, sort_order)**：調整順序要一次改好幾列，中途會互相撞到唯一約束（要嘛暫存負數、要嘛 deferrable constraint，都比較複雜）。順序在鎖住商品後由程式重新編號 0..n-1，查詢再加 `id` 當第二排序條件，結果固定
- **一個「移到第幾個位置」API 取代三個按鈕的 API**：設為封面＝0、前移＝目前-1、後移＝目前+1，超過最後就放到最後
- **檔案一致性**（沿用 B07 的做法）：新檔在 rollback 時刪掉（例如第 9 張被拒絕）；刪除的圖片在 commit 之後才刪檔
- **圖片要屬於網址上的商品**：用 `/products/{A}/images/{B 的圖片 id}` 會回 404，不能跨商品刪圖
- **Redis 快取的舊資料**：`ProductDetailResponse` 加欄位後，部署當下 Redis 裡可能還有沒有 `imageUrls` 的舊快取（TTL 10 分鐘）。record 的 compact constructor 遇到 null 時用封面補成一張，前端也有同樣的備援

### 刻意沒做
- 拖曳排序、圖片放大（lightbox）、手機左右滑動切換：先用按鈕與縮圖，實際用起來不夠再加
- 購物車、訂單只顯示封面（本來就是）

### 部署時要注意
- 這版有 Flyway migration（V5），`update.sh` 啟動後端時會自動執行；既有商品的圖片會變成第 1 張，畫面不會有差別
- 部署後到後台編輯任一商品，確認看得到「圖片 1 / 8」與原本的圖片

### 之後要注意
- `OrderNumberGeneratorTest.numbersAreNotRepeated` 偶爾會失敗（這次全套測試遇到 1 次，重跑 3 次都通過）：訂單編號後 10 位是亂數，產生 1 萬個時發生重複的機率約 0.5%（生日問題），是測試本身的機率問題，不是這次改動造成的。正式環境同一天不會有上萬筆訂單，而且 `order_no` 有唯一約束擋著。之後可以把測試數量降低或改成檢查碰撞時會重試

## 綠界上線前強化（資安稽核的強化建議，2026-12-07）

申請綠界正式商店之前先做，避免換金鑰時設錯。

### 做了什麼
- `common/ecpay/EcpayEnvironment`：金流（`EcpayProperties`）、物流（`EcpayLogisticsProperties`）開啟時，啟動就檢查
  1. 網址必須是 `https://` 而且主機在 `ecpay.com.tw` 底下（`payment.ecpay.com.tw.evil.example` 這種也擋）
  2. **正式網址（`payment.ecpay.com.tw`、`logistics.ecpay.com.tw`）＋綠界公開的測試商店代號或 HashKey → 拒絕啟動**
- `common/logging/LogValues.safe()`：外部送進來的值寫進 log 前，把換行等控制字元換成 `_`、截到 64 字
- 改掉會把綠界原始內容寫進 log 的地方：
  - `ShipmentService` 建立物流單回應簽章錯誤：原本整段回應（含收件人姓名、手機）寫進 log → 只記 AllPayLogisticsID、MerchantTradeNo
  - `CvsMapService` 地圖回傳格式不對：原本整包參數 → 只記 LogisticsSubType、CVSStoreID
  - 金流、物流通知在「檢查碼還沒驗過」時記的編號、商店代號，以及付款失敗的 RtnMsg：都先過 `LogValues.safe()`
- `deploy/.env.example`：說明沒填網址時預設是**正式**環境，用測試商店時要填 `-stage` 網址

### 設計
- **為什麼要擋**：綠界測試商店的代號與 HashKey 寫在官方文件上，任何人都拿得到。正式環境如果還在用（例如只改了網址、忘了換金鑰），任何人都能自己算出檢查碼，送出「付款成功」的假通知讓訂單變成已付款。這種錯誤在畫面上看不出來，所以在啟動時就擋下，而不是等出事
- **為什麼放在 properties 的 compact constructor**：和原本「開了卻沒填完整就啟動失敗」同一個地方。Spring Boot 綁定 `@ConfigurationProperties` 時就會執行，設定錯的話 context 起不來，`update.sh` 的健康檢查會顯示失敗（傳統 Spring MVC 通常要自己寫 `@PostConstruct` 檢查）
- **反方向（測試網址＋正式金鑰）不擋**：綠界測試環境不認正式商店，第一次付款就會失敗，不會造成損失
- **比對商店代號或 HashKey 其中一個就擋**：涵蓋「換了商店代號、忘了換金鑰」的情況。只列 HashKey、不列 HashIV（兩個是一起公開的，比一個就夠）
- **log injection**：通知的參數在驗檢查碼之前完全由對方決定，含換行的話可以在 log 裡偽造一整行假紀錄。驗過檢查碼之後的值由綠界簽過，但付款失敗的 RtnMsg 也一起整理，規則簡單：外部值一律先過 `LogValues.safe()`

### 部署時要注意（重要）
- `docker-compose.prod.yml` 的網址**預設是正式環境**。正式主機現在用的是綠界公開的測試商店，如果 `deploy/.env` 沒有填 `ECPAY_CASHIER_URL`／`ECPAY_LOGISTICS_API_URL` 的 `-stage` 網址，這版部署後後端會拒絕啟動。部署前先確認：
  `grep -E "ECPAY_ENABLED|ECPAY_CASHIER_URL|ECPAY_LOGISTICS_ENABLED|ECPAY_LOGISTICS_API_URL" deploy/.env`
- 拿到正式商店後：同時換商店代號、HashKey、HashIV，並把兩個網址改成正式（或刪掉那兩行用預設值）。漏換任何一個金鑰，後端會拒絕啟動並說明是哪個變數

### 刻意沒做
- 檢查碼組字串時 `&`、`=` 沒有跳脫（稽核強化建議）：綠界的演算法本身就是這樣定義，改了會和綠界算的不一致；檢查碼驗過的參數已經限定為綠界簽過的內容

## 網站測試中提示（2026-12-07）

綠界個人申請要上傳證件照片，店家暫時沒辦法完成。決定：**先不正式營業，綠界維持測試商店不關**，前台每一頁最上方顯示「網站測試中：目前不接受真實訂單，請勿輸入真實的信用卡資料。」，繼續開發功能。

- `frontend/src/config/shop.js` 的 `SHOP.testNotice`；`StoreLayout` 有值就顯示（後台不顯示）
- 放在前台版面、不只放首頁：顧客可能從商品連結直接進到商品頁或結帳頁，每一頁都要看得到
- ⚠️ **正式營業前一定要做**（順序不能反）：
  1. 綠界正式商店申請下來 → 換正式金鑰與網址；或是先關掉 `ECPAY_ENABLED`／`ECPAY_LOGISTICS_ENABLED`、後台停用超商取貨，只用宅配＋貨到付款
  2. 確認宅配業者能代收貨款
  3. 最後才把 `testNotice` 改成 `null` 並部署
- 原因：綠界測試商店的付款頁可以用測試卡「付款成功」，訂單會變成已付款但沒有真的收到錢

## LINE 聯絡按鈕（PLAN 以外，2026-12-07）

店家考慮過「即時聊天室」：決定不做，改放 LINE 官方帳號按鈕。家人不會一直盯著網站，即時聊天沒人回反而更糟；LINE 訊息直接推播到手機，台灣顧客也最習慣。

- 「拒收紀錄＋停用貨到付款」也討論過，**決定不做**：店家指出換一組 Email＋電話就能繞過，效果有限。目前靠「貨到付款要後台確認才出貨」＋「每人最多 3 筆未處理訂單」，新顧客可以先電話或 LINE 確認
- 後端：`ShopProperties` 加 `lineUrl`（環境變數 `SHOP_LINE_URL`），`/api/shop-info` 回傳 `lineUrl`
  - **只接受 `https://lin.ee/`、`https://line.me/`、`https://page.line.me/`**，其他網址啟動失敗：這個連結會做成按鈕給顧客點，打錯或被改成釣魚網址時要馬上發現
- 前端：`components/LineContactButton.vue`（沒設定就整個不顯示），放在
  - 前台頁尾（每一頁）
  - 商品頁描述下方：「對商品有疑問、想客製化？用 LINE 問我們」（客製化商品顧客通常想先問）
  - 購物須知「聯絡我們」
  - `target="_blank" rel="noopener noreferrer"`：手機上會直接開 LINE App，新頁面拿不到本站的 window
- `StoreLayout` 掛載時呼叫 `useShopStore().load()`（store 會快取，整個網站只查一次）

### 部署時要做
- 申請 LINE 官方帳號（免費方案即可）→ LINE Official Account Manager →「加入好友指南」複製網址（`https://lin.ee/…`）
- 主機 `deploy/.env` 加 `SHOP_LINE_URL=https://lin.ee/…`，再跑 `update.sh`；沒填的話網站不會出現按鈕

---

## 待修：付款結果不明時，不能直接當成沒付款（2026-12-17 記錄；✅ 第 1 點已在 2026-12-29 完成，見文件最後）

檢討付款流程時發現：交易結果不是只有「成功／失敗」，還有「處理中」與「結果不明」（綠界的通知沒進來）。目前程式把「不知道」當成「沒付」。

### 現況
- 每次付款嘗試存一筆 `Payment`，從 `PENDING` 開始；只有驗簽通過的綠界通知能改成 `PAID`／`FAILED`
- 通知一直沒來：`Payment` 停在 `PENDING`，30 分鐘後 `AdminOrderService.autoCancelUnpaid` 直接取消訂單、歸還庫存，**取消前沒有問綠界**
- 通知晚到：會變成 `PAID_AFTER_CANCEL`，有狀態紀錄與 ERROR log 提醒退款（這個情況有處理）
- `handleEcpayNotification` 把 `RtnCode ≠ 1` 一律當失敗：只開信用卡時正確

### 風險
- ⚠️ **通知永遠沒到**（主機長時間停機、綠界重送次數用完）：顧客已被扣款，訂單卻被自動取消，系統裡沒有任何異常紀錄，家人不會知道要處理
- ⚠️ 之後如果開 ATM／超商代碼：「取號成功」的 RtnCode 不是 1，會被誤判成付款失敗

### 修正方向（之後要做）
1. **自動取消前先查詢**：`autoCancelUnpaid` 之前，對這筆訂單所有 `PENDING` 的付款嘗試呼叫綠界「查詢訂單」API（QueryTradeInfo，參數與回傳欄位以綠界文件為準）
   - 已付款 → 走 `onlinePaymentReceived`，不取消
   - 確定未付款 → 取消（現在的行為）
   - 查詢失敗、逾時 → **不取消**，訊息丟回佇列稍後重試；重試幾次仍失敗就記 ERROR 交給人工
   - 呼叫外部 API 不要放在鎖住訂單的交易裡（外部呼叫可能很慢）：先查詢，再開交易、鎖訂單、依最新狀態決定
2. **補掃**：排程找「`PENDING` 超過一段時間」的付款嘗試，一樣主動查詢（也補上 RabbitMQ 送訊息失敗時漏掉的訂單）
3. **對帳**（量變大再做）：定期下載綠界交易明細，用 MerchantTradeNo、金額逐筆比對
4. **如果開 ATM／超商代碼**：`PaymentAttemptStatus` 加「已取號、等待繳費」，付款期限另外設計，不能沿用 30 分鐘

### 綠界文件的相關規定（2026-12-17 查閱，實作前以最新文件為準）
- 查詢訂單：<https://developers.ecpay.com.tw/2890/>。`Cashier/QueryTradeInfo/V5`，POST form-urlencoded；必填 MerchantID、MerchantTradeNo、TimeStamp（Unix 時間，**3 分鐘內有效**）、CheckMacValue
- `TradeStatus`：`0` 已成立未付款、`1` 已付款、`10200095` 消費者沒完成付款（交易失敗）
- 查詢時機：信用卡「付款後10分鐘」查，查到 0 就再過 10 分鐘重查；或付款 40 分鐘後再查。ATM／超商／條碼是離線付款，不要主動查
- 文件也建議**收到付款通知時呼叫查詢 API 驗證**（目前只驗簽）
- 呼叫太快會回 **HTTP 403，要等 30 分鐘**：補查要限制頻率，不能每筆訂單一直重試
- 沒回 `1|OK` 時，綠界「隔5~15分鐘」重發、「當天重複發送四次」（付款結果通知：<https://developers.ecpay.com.tw/2878/>）：停機超過大約一小時就可能永遠收不到
- ⚠️ 我們的付款期限是 30 分鐘，比文件建議的 40 分鐘查詢時點短：設計補查時要決定「取消前查一次，查到 0 是否延後取消」

### 測試要涵蓋
- 查詢回「已付款」→ 訂單不取消、變成已付款
- 查詢回「未付款」→ 取消
- 查詢逾時／綠界回錯誤 → 不取消、會重試
- 查詢結果與晚到的通知同時發生 → 只處理一次（鎖訂單＋冪等）

---

## 店名改成「達玲幸福手作」、頁尾顯示聯絡 Email（2026-12-22）

- 店名：前端 `config/shop.js` 的 `name`、`index.html` 的 `<title>`、後端 `common/ShopInfo.java` 的 `NAME`（通知信、綠界付款頁交易說明、物流單商品名稱「達玲幸福手作商品」），以及相關測試的預期值
- 頁尾（`StoreLayout.vue`）顯示「聯絡我們：Email」：資料來自主機 `deploy/.env` 的 `SHOP_CONTACT_EMAIL`（經 `/api/shop-info`），沒設定就不顯示。原因：綠界審核要求販售網站標示「與綠界賣家資料驗證相同的E-mail或電話」，可放頁尾（<https://support.ecpay.com.tw/4862/>）
- ⚠️ **送綠界審核前**：主機 `deploy/.env` 要填好 `SHOP_OPERATOR`、`SHOP_CONTACT_EMAIL`、`SHOP_PHONE`、`SHOP_ADDRESS`、`SHOP_SERVICE_HOURS`，Email 要和申請綠界的會員資料相同；沒填的話購物須知頁會顯示「（待補）」與「暫定版本」，頁尾也不會有 Email
- 物流商品名稱改了：之後建立正式物流單時確認綠界接受（上次「達玲手作商品」在測試環境驗證過，長度與字元類型相同）
- 🔲 營業前到智慧財產局商標檢索確認「達玲幸福手作」沒有人在同類商品註冊
- 測試：前端 vitest 全部通過（新增頁尾 Email 有／沒有設定兩個測試）、lint、build 通過；後端 `OrderEmailComposerTest` 通過。需要資料庫的後端測試（`ShopInfoIntegrationTest`、`OrderNotificationIntegrationTest`）本機這次拉不到 Docker 映像檔（Docker Hub 429），交給 CI


---

## 貨到付款開關（2026-12-22）

- 主機 `deploy/.env` 的 `COD_ENABLED`（預設 `true`）。設成 `false`：
  - 結帳頁不顯示貨到付款，預設選線上付款；購物須知頁不列貨到付款與匯款退款
  - 後端 `OrderService.createOrder` 也拒絕貨到付款的新訂單（`COD_UNAVAILABLE`，409）：前端隱藏只是方便，有人可以直接呼叫 API
  - `/api/payments/options` 多回傳 `codEnabled`；前端遇到沒有這個欄位的舊版後端當作有開
- 改設定後要 `bash deploy/scripts/update.sh --force`（後端只在啟動時讀環境變數）
- ℹ️ **已經成立的貨到付款訂單不受影響**：出貨、物流單代收貨款（`ShipmentService` 依訂單的付款方式判斷）照原本流程
- ℹ️ **運送方式不受影響**：超商取貨照樣走綠界物流（電子地圖選門市、建立物流單），線上付款的訂單本來就不代收貨款；宅配沒有串綠界，照舊手動填物流單號
- ⚠️ `COD_ENABLED=false` 又沒開線上付款（`ECPAY_ENABLED=false`）：結帳頁顯示「目前暫停接單」、不能送出。正式營業前要先換好綠界正式金鑰，再關貨到付款
- ℹ️ 用 `@Value` 欄位注入、初始值寫 `true`（和 `onlinePaymentEnabled` 同樣的寫法）：`@InjectMocks` 的單元測試不經過 Spring，維持預設「開」
- 🔲 刻意沒做：沒有做成後台可以切換的設定（要新增資料表與後台頁面）。目前改一次環境變數就好
- 測試：`OrderServiceTest` 新增兩個（關閉時拒絕且不扣庫存、關閉時線上付款可以下單）；前端 `CheckoutView` 兩個（只剩線上付款、兩種都關暫停接單）、`TermsView` 一個。整合測試交給 CI（本機 Docker 這次啟動不了）

---

## 黑貓宅配串接綠界（2026-12-23，先接測試環境）

家人在綠界申請了「超商取貨 C2C」與「宅配－黑貓宅急便」。宅配訂單原本是家人自己找黑貓、手動填單號，現在可以在後台直接建立黑貓物流單。

- 後台訂單頁（備貨中的宅配訂單）：選**包裹尺寸**（60／90／120／150 公分）、填**收件人郵遞區號** → 「建立黑貓物流單並出貨」
  → 綠界回傳**黑貓託運單號**（`BookingNote`），當作訂單的物流單號，訂單改成「已出貨」並寄通知信 → 「列印託運單」（`/helper/printTradeDocument`）
- 貨到付款：`IsCollection=Y`，黑貓送達時代收（宅配沒有 `CollectionAmount`，代收金額就是 `GoodsAmount`，上限 20,000 元）；線上付款不代收
- 物流狀態通知（同一個 `/api/logistics/ecpay/notify`）：依物流單的種類分兩張對照表（`CVS_EVENTS`／`HOME_EVENTS`），黑貓的代碼不會被當成超商的
  - `3001` 轉運中（黑貓已收件）→ 只記錄
  - `3003` 配完 → 訂單「已送達」，並排定 N 天後自動完成（和後台按「已送達」一樣，新增 `LogisticsEvent.DELIVERED`）。貨到付款在「完成」時才標記已收款
  - `5004` 一般單退回、`5005` 代收退貨、`5008` 退貨配完 → 訂單「已退回」
  - 其他（配送中、不在家、另約時間、地址錯誤…）只更新物流單狀態，家人在後台看得到
  - 代碼來源：綠界「物流貨態代碼表」xlsx 的「黑貓(TCAT)」工作表（<https://developers.ecpay.com.tw/logistics_status/>）
- 設定：主機 `deploy/.env` 新增 `ECPAY_LOGISTICS_SENDER_ZIP_CODE`、`ECPAY_LOGISTICS_SENDER_ADDRESS`（寄件地址，退件退回這裡）。兩個都有填才會出現黑貓建單；沒填照舊手動
- 資料庫：`V6__shipment_booking_note.sql`，`shipments` 加 `booking_note`（宅配才有）
- 用綠界測試環境實際驗證（2026-12-23，`ECPAY_SANDBOX_TEST=true` 跑 `HomeDeliverySandboxTest`）：
  - 店到店的公開測試商店 `2000933` **也能建黑貓宅配單**（文件寫宅配用 `2000132`，兩個都試過可以），所以不用另外一組測試金鑰
  - 用 `ShipmentService` 實際組出的欄位建單成功（RtnCode 300、拿到託運單號）、回應簽章驗證通過、列印託運單成功
  - `ReceiverZipCode` 沒帶會被拒絕（`10500008|ReceiverZipCode Is Null`）；測試環境帶錯的郵遞區號也接受，正式環境是否檢查不確定
  - 測試環境**不會送物流狀態通知**（綠界文件：「測試環境尚無提供模擬物流狀態通知功能」），通知的處理由 `ShipmentIntegrationTest` 用假的通知測
- ℹ️ **郵遞區號由家人建單時填**：訂單只有地址，綠界又必填郵遞區號。沒有找到可以直接用的官方對照資料，自己寫對照表容易錯，所以先讓家人填（頁面有「查郵遞區號」連結到中華郵政）
- ℹ️ **距離（同縣市／外縣市／離島）只看地址開頭的縣市**，判斷錯了綠界會依地址自動修正（文件說明）。黑貓的運費也只分本島／外島
- ℹ️ 溫層只做常溫；取件時段綠界目前只接受 `4`（不限時）；指定配達時段先不開放（`4` 不限時）
- ⚠️ **結帳時沒有檢查宅配的收件人姓名與地址長度**（超商取貨有）：綠界規定姓名中文 2～5 字或英文 4～10 字、地址 7～60 字。不符時建單會失敗、後台顯示綠界的原因，家人改用手動出貨。之後可以在結帳時就檢查
- ⚠️ 黑貓第一次寄件：綠界會在申請成功後 14 天內寄信告知就近的黑貓營業所，初次寄件要向營業所拿「A4 二模單」。取件要自己聯絡黑貓（綠界文件：「請自行聯絡物流車」）
- 🔲 **正式上線前**：換成正式的物流商店代號與 HashKey／HashIV、`ECPAY_LOGISTICS_API_URL` 改正式網址，先用一張真的宅配訂單試寄
- 🔲 刻意沒做：中華郵政（沒有申請）、低溫、指定配達時段、顧客端的黑貓查件連結

### 運費與手續費（綠界官網，2026-12-23 查詢，未稅，實際扣款加 5% 營業稅）

來源：<https://www.ecpay.com.tw/IntroTransport/Service_Fee>、<https://www.ecpay.com.tw/Business/payment_fees>（頁面沒有標示生效日期）

| 項目 | 費用 |
|---|---|
| 黑貓常溫 60 cm 以下 | 本島 130、外島 220 |
| 黑貓常溫 61～90 cm | 本島 170、外島 280 |
| 黑貓常溫 91～120 cm | 本島 210、外島 320 |
| 黑貓常溫 121～150 cm | 本島 250、外島 360 |
| 黑貓代收貨款手續費 | 2,000 元以下 30；2,001～5,000 元 60；5,001～10,000 元 90；10,001～20,000 元 130 |
| 7-ELEVEN、全家店到店 | 65／件 |
| 萊爾富店到店 | 55／件 |
| 超商代收貨款手續費 | 代收金額 × 1%（優惠 0.75%），最低 3 元 |
| 國內信用卡 | 2.75%（最低 5 元）＋訂單處理費 1 元 |
| 提領到銀行 | 跨行 15 元／次（永豐免費） |

- ⚠️ 網站目前的運費（宅配 100、超商 60，後台「運費」可改）**低於綠界收的費用**，家人要決定運費要不要調整
- ⚠️ 綠界官網同一頁一處寫黑貓「純寄送及貨到付款」、另一處寫「黑貓未提供貨到付款」，互相矛盾；測試環境 `IsCollection=Y` 建單成功。正式寄第一張貨到付款前向綠界客服確認
- 偏遠地區加價、未取退回的運費，官網沒有查到明確金額

---

## 付款結果不明：取消前先向綠界查詢（2026-12-29）

完成上面「待修：付款結果不明」的第 1 點。付款期限到了，**開過付款頁的訂單先問綠界再決定**，不再把「沒收到通知」當成「沒付款」。

```
付款期限到（30 分鐘）──▶ 向綠界查詢這張訂單還在等結果的付款（PaymentQueryService）
                         ├─ 已付款 → 補上付款紀錄，訂單改成備貨中（和收到通知一樣，寄確認信）
                         ├─ 沒付款 → 取消、歸還庫存（和以前一樣）
                         └─ 不確定 → 不取消，再過 30 分鐘查一次；共查 4 次還不確定 → ERROR log，交給人工
```

- 判斷規則（綠界 `QueryTradeInfo/V5` 的 `TradeStatus`）：
  - `1` 已付款
  - `10200095` 消費者沒完成付款、`10200047` 查無此交易（按了前往付款但沒有真的到綠界）→ 沒付款
  - `0` 已建立未付款：付款嘗試建立**不到 40 分鐘 → 不確定**（綠界文件：信用卡可能「銀行尚未回覆」，建議付款 40 分鐘後再查），超過 → 沒付款
  - 其他代碼、連不上、逾時、HTTP 403（呼叫太快）、回應的檢查碼／商店代號／交易編號不符 → 不確定
- **只有開過付款頁的訂單會查**：沒按過「前往付款」的照舊 30 分鐘取消，也不會呼叫綠界
- ℹ️ **因此開了付款頁卻沒付的訂單，大多在 60 分鐘才取消**（第一次查是 `0`、建立不到 40 分鐘 → 再等 30 分鐘）。這是刻意的：寧可庫存晚一點釋放，也不要取消可能已經付款的訂單
- 設計：
  - **呼叫綠界不在交易裡**：查詢可能要好幾秒，鎖著訂單會擋住付款通知。先查（不鎖），查到已付款才開交易、鎖訂單、依最新狀態處理（`PaymentService#confirmPaidByQuery`）；取消也是之後另一個交易鎖訂單再判斷（`autoCancelUnpaid`，原本就有）
  - **和付款通知同時發生只算一次**：兩邊都先鎖訂單，後到的看到付款紀錄已經是「已付款」就不再處理（`PaymentIntegrationTest` 同時跑 10 輪驗證）
  - 付款通知和查詢共用同一段「記錄付款＋更新訂單」（`markPaid`）
  - 再查一次：同一個等待佇列、同樣 30 分鐘（RabbitMQ 只看佇列最前面的訊息有沒有過期，延遲不同的訊息不能混在一起）。30 分鐘也剛好是綠界 403 要求等待的時間。訊息多了 `paymentChecks`（`Integer`，佇列裡舊的訊息沒有這個欄位也能讀）
  - 查詢網址用付款頁網址（`ECPAY_CASHIER_URL`）的主機：測試環境 `payment-stage`、正式環境 `payment`，**不用新增設定**
  - 查詢回應的格式（用測試環境實際確認）：`key=value&...`，**值沒有 URL 編碼**（中文、空白、`%`、`+` 原樣回傳，商品名稱裡的 `&`、`=` 會被綠界拿掉），檢查碼要用原樣的值算才對得上（SHA-256，和付款通知一樣）
- 驗證：
  - `PaymentQueryServiceTest`：每種狀態、查詢失敗、回應被竄改、多筆付款嘗試；用一筆測試環境的真實回應驗證解析與檢查碼
  - `PaymentIntegrationTest`：通知沒來但查到已付款 → 備貨中，晚到的通知只回 `1|OK`；金額不符不記錄也不取消；查詢與通知同時發生只記一次
  - `OrderPaymentTimeoutIntegrationTest`（真的 RabbitMQ，期限 2 秒）：查到已付款不取消；查到沒付款照樣取消；一直連不上 → 查滿 4 次停止、訂單沒被取消
  - `PaymentQuerySandboxTest`（`ECPAY_SANDBOX_TEST=true`）：真的連綠界測試環境，建立一筆交易後查詢 → 不確定；查不存在的交易 → 沒付款
- ⚠️ **看到 ERROR「向綠界查了 4 次付款結果都不確定」時**：到綠界廠商後台查這張訂單的交易。有付款：等通知或聯絡綠界；確定沒付款：到後台取消訂單（庫存會還回去）
- ℹ️ 綠界測試環境沒辦法用程式「付款成功」（要在付款頁輸入測試卡），所以「已付款」的回應是用假的查詢 API 測的（欄位與格式照測試環境實際的回應）
- 🔲 刻意沒做（第 2～4 點）：
  - 補掃排程（RabbitMQ 送訊息失敗、漏排定的訂單）：目前排定失敗會記 ERROR，要人工取消
  - 收到付款通知時再呼叫查詢 API 驗證：目前驗檢查碼，已足夠證明是綠界送的
  - 定期對帳、ATM／超商代碼（目前只開信用卡）

---

## 正式營業：拿掉「網站測試中」提示（2026-12-31）

- 主機 `deploy/.env` 已換成綠界正式商店的金鑰、刪掉 `-stage` 網址。店家用真卡付款，訂單成功變成「已付款」，確認正式金流通了
- `frontend/src/config/shop.js` 的 `testNotice` 改成 `null`：前台最上方不再顯示「網站測試中」（顯示與隱藏的測試原本就有：`StoreLayout.spec.js`）
- 主機同時設定：`COD_ENABLED=false`（只收線上付款）；後台停用宅配，只開超商取貨（運費 65 元）。原因：家裡沒有印表機，黑貓託運單必須用 A4 二模單印，不能手寫。之後買了印表機，在後台「運費」頁重新啟用宅配即可（寄件地址設定已經填好）
- ⚠️ **物流還沒在正式環境建單成功**：第一次建立超商物流單時，綠界回「綠界帳戶可提領餘額為負數或不足支付物流運費無法建立訂單」。運費是建單時從綠界帳戶餘額扣，新帳戶餘額是 0，刷卡的貨款要等綠界撥款才會進來。**第一筆真實訂單出貨前，要先到綠界廠商後台儲值**（建議 300～500 元），再按「建立物流單並出貨」
- 黑貓營業所：林園營業所（綠界 2026-12-31 通知）。初次寄件要向營業所索取 A4 二模單；寄件時到黑貓「智能客服」預約收件

---

## 瀏覽量統計：Cloudflare Web Analytics（2027-01-01）

想知道行銷有沒有帶來訪客。DNS 是灰色雲朵（流量不經過 Cloudflare），Cloudflare 後台原本只有 DNS 查詢次數，不能當訪客數。

- 做法：在網頁載入 Cloudflare Web Analytics 的統計程式，到 Cloudflare 後台的 Web Analytics 看圖表（瀏覽量、來源、頁面、裝置、國家），不用 SSH 到主機
- `frontend/src/analytics.js`：由 `main.js` 呼叫，**只在 `happydaling.com` 載入**；本機開發、Vercel 預覽不統計，自己測試不會混進數字。token 在 `config/shop.js` 的 `analytics`（公開的識別碼，本來就會出現在網頁裡，不是密碼）；改成 `null` 就停用
- 沒有照 Cloudflare 的說明直接貼進 `index.html`：`index.html` 本機和預覽也會用到
- CSP（`deploy/nginx/security-headers.conf`）：`script-src` 加 `https://static.cloudflareinsights.com`、`connect-src` 加 `https://cloudflareinsights.com`。Vercel 預覽的 CSP（`vercel.json`）沒改，因為預覽本來就不載入
- 隱私權政策：「資料會提供給誰」加一條瀏覽量統計；「瀏覽器裡儲存的資料」改寫（原本寫「沒有安裝第三方的分析工具」），更新日期改成 2027-01-01
- ℹ️ 統計會記錄瀏覽的網址路徑，包括 `/orders/訂單編號`、`/admin/...`（不含姓名、地址等訂單內容）。後台頁面的瀏覽也會算進去，看數字時可以忽略 `/admin` 開頭的頁面
- ℹ️ 不使用 Cookie，所以不用跳出 Cookie 同意視窗；擋廣告的外掛可能會擋掉，數字會比實際少一些
- ℹ️ 伺服器的 Nginx 紀錄還在，需要精確的數字（例如某個連結有沒有人點）還是可以到主機查
- 驗證：`analytics.spec.js`（正式網址才載入、只載入一次、其他網址與停用時不載入）；用 Playwright 套上正式站的 CSP 打開建置後的網站，統計程式載入（200）、送出資料（204），沒有 CSP 錯誤。⚠️ 這次驗證送出了 2 筆真的統計，Cloudflare 上 2027-01-01 會多 2 次瀏覽
- ℹ️ 這次 PR 的 CI 後端測試失敗在 `OrderNumberGeneratorTest`（和這次修改無關）：測試要求 10,000 個隨機訂單編號「完全不重複」，但依生日問題約有 0.5% 機率剛好撞到一組。改成「至少 9,995 個不重複」（亂數壞掉時仍會失敗），測試名稱改成 `numbersAreAlmostNeverRepeated`。訂單編號本身沒問題：真的撞號時資料庫 UNIQUE 會擋下、交易回滾

---

## 後台「來源統計」頁（2027-01-01）

Cloudflare Web Analytics 的報表不顯示 `?from=` 標記，IG、Threads 的 App 又常常不傳來源（算成「直接」）。為了不用 SSH 查 Nginx 紀錄，後台加了「來源統計」頁。

```
前台打開網站 ──▶ visits.js：POST /api/visits { from: ?from= 的值, referrer: 上一個網站 }
                  └─ 後端 TrafficService 判斷來源 → visit_sources（日期＋來源＋次數）+1
後台「來源統計」──▶ GET /api/admin/traffic?days=7|30|90：各來源的次數、每天的次數
```

- **判斷來源**：
  - 有連結標記（英數字、`-`、`_`，最多 30 字）就用標記；`ig`→instagram、`fb`→facebook、`yt`→youtube，和來源網站算在一起
  - 沒有標記就看 referrer：臉書（含 m.、l.）、Instagram、Threads（threads.net／threads.com）、Google（各國網域）、LINE、YouTube；其他網站算 `other`、自己的網站或沒有 referrer 算 `direct`
  - 後台把名稱顯示成中文（`utils/trafficSources.js`），不認得的標記顯示成「連結標記『xxx』」
- **什麼時候記**：只在正式網址（`SHOP.productionHost`）；同一個分頁只記一次（sessionStorage，重新整理、站內換頁不重複）；後台頁面、從綠界付款頁回來（`?from=payment`）不記
- **個資**：只存台灣日期、來源名稱、次數，**不存 IP、網址或 referrer 原文**。隱私權政策「使用網站時」加了一句說明
- **濫用**：`/api/visits` 不用登入，任何人都能呼叫。標記格式有限制；一天最多 30 種來源，超過的算 `other`（亂送標記不會讓資料表無限長大）。次數可以被灌水，只當行銷參考
- **併發**：`INSERT ... ON CONFLICT DO UPDATE`（PostgreSQL upsert），同時有人進站時由資料庫排隊，不會少算、也不會違反 UNIQUE；不用「先查再存」，那樣兩個請求會互相覆蓋
- `SHOP.analytics.host` 改成共用的 `SHOP.productionHost`（Cloudflare 統計和來源統計都用）
- 前台用 `fetch` 送，不用 `http.js`（axios）：不帶登入 token、失敗不跳錯誤訊息、不會被導去登入頁
- 資料庫：`V7__visit_sources.sql`
- 驗證：
  - 後端：`TrafficServiceTest`（23 種來源判斷）、`TrafficIntegrationTest`（不用登入可以記、後台限管理員、期間限制、一天 30 種上限、20 人同時進站都算到）、`AccessControlTest` 權限總表登記兩個新 API；全部 540 個測試通過
  - 前端：`visits.spec.js`（只在正式網址、一個分頁一次、後台與付款回來不記、失敗不影響）、`AdminTrafficView.spec.js`；全部 260 個測試通過；用手機尺寸截圖確認版面
- ℹ️ 和 Cloudflare 的數字不會一樣：這裡一個分頁算一次、Cloudflare 有自己的算法，擋廣告外掛只會擋 Cloudflare
- 🔲 刻意沒做：依 IP 去除重複（要存 IP）、商品頁瀏覽排行（Cloudflare 的「頁面瀏覽量」已經看得到）、圖表

### 修正：來源統計會算到自己人（2027-01-02）

登入過期後在後台重新整理，會被帶回前台，接著再重新整理就被算成一次「直接開啟」；家人平常逛前台也會被算進去。

- 管理員登入（`setSession`）或開站確認登入（`loadProfile`）時，在 localStorage 寫入 `mamashop.staffDevice`，**登出、登入過期都不清掉**。有這個記號的瀏覽器永遠不記錄
- 這次更新前就登入的管理員：`visits.js` 看到 localStorage 裡的會員是 ADMIN，會補寫記號
- 開過後台的分頁也寫入 sessionStorage 記號：之後在同一個分頁回前台、重新整理都不記
- 顧客登入不受影響，照樣記錄
- ℹ️ 限制：清除瀏覽器資料、換瀏覽器或用無痕模式時，要再登入後台一次；已經記錄的數字分不出哪些是自己人
- 驗證：`visits.spec.js` 多了 4 個測試；用 Playwright 模擬正式網址重現原本的問題（登入過期後重新整理、回前台後重新整理），修正後都是 0 次，一般訪客照樣記 1 次
