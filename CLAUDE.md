# CLAUDE.md

## 專案說明
家人實際使用的全端電商網站，同時是我的求職作品集。
完整計畫與任務清單在 `docs/PLAN.md`，任務編號 B（後端）、F（前台）、A（後台）、D（部署）、R（Redis）、M（RabbitMQ）、P（金流與物流串接）。一次只做一個任務。

## ⚠️ 網站已正式上線（2026-12-31 起）
網址 https://happydaling.com，店名「達玲幸福手作」。綠界金流、物流已換成正式金鑰，付款會真的扣款、出貨會真的扣運費。PLAN 的任務都做完了，之後多半是修正與小功能，一樣一次只做一件事。

**改程式前**
- 正式資料庫裡有真實顧客的個資和訂單：不要寫會刪除或改寫既有資料的 migration，除非我明確要求
- 已經跑過的 Flyway migration 不能修改（checksum 不符會啟動失敗），要改 schema 一律新增下一個版本
- 改到訂單、付款、庫存、物流、登入或權限時，先說明對現有訂單和正在付款中的顧客有什麼影響
- 新增 API 要登記在 `AccessControlTest` 的權限總表
- 不要用正式的綠界金鑰跑測試；要真的連綠界就用測試環境（`ECPAY_SANDBOX_TEST`）

**個資與機密**
- 這個 repo 是公開的：我和家人的姓名、電話、地址、Email、綠界金鑰都不能進版控，只放在主機的 `deploy/.env`
- 不要在對話裡要我貼密碼、私鑰或綠界的 HashKey／HashIV
- 不要為了測試對正式站送出會留下資料的請求（下單、註冊、記錄來源等），需要的話請我自己操作

**上線流程**
- 開 PR、CI 全部通過，經我同意才 merge 到 main；不要直接推 main
- 部署由我在主機上執行 `bash ~/mamashop/deploy/scripts/update.sh`（會先備份資料庫）。出問題要退回，照 `update.sh` 失敗時印出的方法
- 部署後由我說「幫我檢查」，才對正式站做簡單的檢查

## 技術棧
- 後端（`backend/`）：Java 21、Spring Boot 4.x、Maven、Spring Data JPA、PostgreSQL、Flyway、Spring Security＋JWT、JUnit 5、Mockito
- 前端（`frontend/`）：Vue 3、Vite、Vue Router、Pinia、Axios、Element Plus
- 部署（`deploy/`）：Docker Compose、Nginx、Let's Encrypt、GitHub Actions

## 協作規則
- 我是後端工程師，之前用 Spring MVC＋外部 Tomcat，正在學 Spring Boot、Docker 與 Linux。後端實作時請說明設計理由，特別是和傳統 Spring MVC 不同的地方。
- 前端可以由你主導實作，但請簡單說明元件與狀態管理的結構。
- 部署與 Linux 相關任務，請解釋每個指令在做什麼，讓我能自己重做一次。
- 只做指定的任務，不要順手加任務範圍外的功能。
- B08（建立訂單）改由 Claude 實作，但要特別詳細說明設計（併發、交易、回滾），B 系列完成後我會再整體研究一次。
- 每個任務完成後，列出改了哪些檔案、怎麼驗證，並建議 commit message。
- 每個任務完成後，把和 PLAN 不同的決定、刻意沒做的、之後要注意的事記錄到 `docs/NOTES.md`。

## 程式慣例
- 後端依業務模組分包（user、product、category、order），模組內分 controller／service／repository／entity／dto。
- Controller 不回傳 Entity，一律用 DTO。金額用 `BigDecimal`，資料庫用 `NUMERIC(10,2)`。
- Schema 變更只透過 Flyway migration，`ddl-auto` 設為 `validate`。
- 密碼、JWT secret、資料庫帳密等機密一律讀環境變數，不寫死、不進版控。
- 這是會上線、會存顧客個資的系統：注意輸入驗證、權限檢查（顧客只能看自己的訂單）、上傳檔案的類型與大小限制。

## 常用指令
- 啟動本機資料庫：`docker compose up -d db`
- 後端測試：`cd backend && mvn test`
- 前端開發：`cd frontend && npm run dev`
- 啟動整套服務：`docker compose up --build`
- 部署正式站（在主機上）：`bash ~/mamashop/deploy/scripts/update.sh`
- 檢查主機安全設定（在主機上）：`sudo bash ~/mamashop/deploy/scripts/check-server.sh`
