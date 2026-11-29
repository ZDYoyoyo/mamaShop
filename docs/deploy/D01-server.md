# D01 主機：租 VPS、SSH 金鑰登入、防火牆

目標：一台 Ubuntu 24.04 主機，

- 只能用 **SSH 金鑰**登入（關閉密碼登入、禁止 root 直接登入）
- 防火牆只開 **22（SSH）、80（HTTP）、443（HTTPS）**
- 自動安裝安全性更新、有 swap

做完後用 `deploy/scripts/check-server.sh` 檢查，全部 PASS 才算完成。

> 以下的 `<主機IP>` 換成你的主機 IP。標示「**Windows cmd**」的在你的電腦上執行，標示「**主機**」的在 SSH 連進去之後執行。
> 遇到的每個問題請記在最後的「實際操作紀錄」，面試時就是真實的排查經驗。

---

## 0. 選主機

| 項目 | 建議 | 理由 |
|---|---|---|
| 作業系統 | **Ubuntu 24.04 LTS** | 長期支援到 2029 年；本文的指令都以它為準 |
| 記憶體 | **2GB**（最少 1GB＋swap） | Spring Boot（JVM）約 300～500MB、PostgreSQL 約 100MB、Nginx 很小；1GB 也跑得動，但更新、建置時容易不夠 |
| CPU／硬碟 | 1 vCPU、25GB 以上 SSD | 小專案足夠；硬碟主要給資料庫、商品圖片、備份 |
| 地區 | 台灣、東京或新加坡 | 離顧客近，網頁比較快 |
| 費用 | 約每月 US$6～12 | Vultr、Linode（Akamai）、DigitalOcean 等都有這個價位；GCP、AWS 也可以，但設定比較多 |

建立主機時，大部分廠商可以直接貼上 **SSH 公鑰**（下一步產生），請直接貼上，第一次就能用金鑰登入。

---

## 1. 在你的電腦產生 SSH 金鑰（Windows cmd）

Windows 10／11 內建 OpenSSH，cmd 就能用。

```bash
ssh-keygen -t ed25519 -C "mamashop"
```

- `ssh-keygen`：產生一對金鑰。**私鑰**留在你的電腦（絕對不能給別人），**公鑰**放到主機上
- `-t ed25519`：金鑰類型。比傳統的 RSA 短、快、安全
- `-C "mamashop"`：註解，方便以後認出這把金鑰是做什麼的
- 問存放位置時直接按 Enter（存到 `C:\Users\你的帳號\.ssh\id_ed25519`）
- 問 passphrase 時**建議設定**：電腦被偷時，別人拿到私鑰也不能直接用

產生兩個檔案：`id_ed25519`（私鑰）、`id_ed25519.pub`（公鑰）。顯示公鑰，複製整行貼到主機廠商的設定頁：

```bash
type %USERPROFILE%\.ssh\id_ed25519.pub
```

---

## 2. 第一次登入（Windows cmd）

```bash
ssh root@<主機IP>
```

- 第一次連線會問「Are you sure you want to continue connecting」，輸入 `yes`：記住這台主機的指紋，之後如果主機被冒充，SSH 會警告
- 有些廠商（例如 AWS）預設帳號不是 `root` 而是 `ubuntu`，請看廠商說明

---

## 3. 更新系統（主機）

```bash
apt update && apt upgrade -y
```

- `apt update`：下載最新的套件清單（只是清單，還沒安裝）
- `apt upgrade -y`：把已安裝的套件更新到最新版；`-y` 自動回答 yes
- 如果更新了核心，最後會提示需要重新開機：`reboot`，等一分鐘再連回來

---

## 4. 建立一般帳號 deploy（主機）

平常不用 root：root 打錯一個指令就可能毀掉整台主機，用一般帳號、需要時才 `sudo`。

```bash
adduser deploy
usermod -aG sudo deploy
rsync --archive --chown=deploy:deploy ~/.ssh /home/deploy
```

- `adduser deploy`：建立帳號，會要你設定密碼（**之後 `sudo` 時要輸入**，請記好；SSH 登入不會用到它）
- `usermod -aG sudo deploy`：把 deploy 加進 `sudo` 群組，可以用 `sudo` 執行管理指令。`-a` 是「附加」，少了它會把其他群組清掉
- `rsync ... ~/.ssh /home/deploy`：把 root 的 `.ssh`（裡面有你的公鑰 `authorized_keys`）複製給 deploy，並把擁有者改成 deploy。這樣 deploy 就能用同一把金鑰登入

**另開一個 cmd 視窗**（舊的不要關），確認 deploy 登得進去：

```bash
ssh deploy@<主機IP>
sudo whoami
```

`sudo whoami` 輸入 deploy 的密碼後顯示 `root`，代表 sudo 正常。**確認成功才繼續下一步**，否則下一步關掉 root 登入後就進不來了。

---

## 5. 只允許金鑰登入、禁止 root 登入（主機）

把專案裡的 `deploy/server/sshd-hardening.conf` 複製到主機。在你的電腦（專案資料夾）執行（**Windows cmd**）：

```bash
scp deploy\server\sshd-hardening.conf deploy\scripts\check-server.sh deploy@<主機IP>:~
```

- `scp`：用 SSH 複製檔案，`~` 是 deploy 的家目錄（`/home/deploy`）

回到主機（用 deploy 登入的那個視窗）：

```bash
sudo cp ~/sshd-hardening.conf /etc/ssh/sshd_config.d/01-mamashop-hardening.conf
sudo sshd -t
sudo systemctl restart ssh
```

- 放到 `/etc/ssh/sshd_config.d/`：主設定檔 `/etc/ssh/sshd_config` 第一行會載入這個資料夾的所有 `.conf`。不改主設定檔，之後系統更新時比較不會衝突
- ⚠️ **檔名一定要 `01-` 開頭**：sshd 對同一個設定「先讀到的值為準」，資料夾裡的檔案依檔名順序讀。雲端主機常有 `50-cloud-init.conf` 寫著 `PasswordAuthentication yes`；如果你的檔案叫 `99-xxx.conf`，就會被它蓋過去，**密碼登入還是開著**（在 Ubuntu 24.04 容器實測過）
- `sshd -t`：檢查設定檔語法，**沒有輸出就是正確**。有錯就先修正，不要重新啟動
- `systemctl restart ssh`：重新啟動 SSH 服務，讓設定生效。**目前的連線不會斷**

確認實際生效的設定（`sshd -T` 印出所有設定檔合併後的結果）：

```bash
sudo sshd -T | grep -E "^(passwordauthentication|permitrootlogin|pubkeyauthentication) "
```

應該是 `passwordauthentication no`、`permitrootlogin no`、`pubkeyauthentication yes`。

再**另開一個 cmd 視窗**測試（舊的還是不要關）：

```bash
ssh deploy@<主機IP>
ssh root@<主機IP>
ssh -o PubkeyAuthentication=no deploy@<主機IP>
```

| 指令 | 應該看到 |
|---|---|
| `ssh deploy@...` | 登入成功 |
| `ssh root@...` | `Permission denied (publickey)` |
| `ssh -o PubkeyAuthentication=no deploy@...`（強制用密碼） | `Permission denied (publickey)`，**不會問密碼** |

---

## 6. 防火牆：只開 22、80、443（主機）

Ubuntu 用 `ufw`（Uncomplicated Firewall），是 iptables 的簡化介面。

```bash
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo ufw status verbose
```

- `default deny incoming`：預設拒絕所有連進來的連線，只開放下面明確允許的
- `default allow outgoing`：主機往外連（下載更新、Docker 映像檔）不限制
- `allow OpenSSH`：開 22 port。⚠️ **一定要在 `enable` 之前**，否則啟用防火牆的瞬間 SSH 就被擋掉
- `allow 80/tcp`、`443/tcp`：網站的 HTTP、HTTPS（D03、D04 會用到）
- `enable`：啟用，開機也會自動啟用。會警告「可能中斷 SSH」，因為已經開了 22，輸入 `y`

### ⚠️ Docker 會繞過 ufw

Docker 對外公開的 port（docker-compose 的 `ports: "5432:5432"`）是**直接改 iptables**，ufw 擋不住。也就是說，就算 ufw 只開 22、80、443，寫成 `"5432:5432"` 的資料庫還是對全世界開放。

所以 D03 的正式環境：

- 資料庫、後端**完全不寫 `ports`**（容器之間用 Docker 內部網路連線），只有 Nginx 公開 80、443
- 如果真的要公開給主機自己用，寫成 `"127.0.0.1:5432:5432"`（只綁本機，本機開發的 `docker-compose.yml` 就是這樣）

`check-server.sh` 會檢查「實際在對所有網卡監聽的 port」，抓得到這種錯誤。

### 雲端廠商的防火牆

很多廠商在主機外面還有一層防火牆（Security Group、Cloud Firewall）。如果有，也設定成只允許 22、80、443。兩層都擋，其中一層設錯也還有另一層。

---

## 7. 自動安全性更新（主機）

Ubuntu 預設已經開啟 `unattended-upgrades`（每天自動安裝**安全性**更新，一般更新不會自動裝）。確認：

```bash
cat /etc/apt/apt.conf.d/20auto-upgrades
```

看到 `APT::Periodic::Unattended-Upgrade "1";` 就是開啟的。沒有的話：

```bash
sudo dpkg-reconfigure -plow unattended-upgrades
```

選 Yes。

---

## 8. swap（主機，記憶體 2GB 以下建議做）

swap 是用硬碟當作備用記憶體。記憶體快用完時，系統把暫時用不到的資料搬到硬碟，而不是直接把程式砍掉（OOM killer）。硬碟比記憶體慢很多，所以 swap 是「保險」，不是拿來擴充記憶體。

```bash
sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
free -h
```

- `fallocate -l 2G /swapfile`：建立一個 2GB 的檔案
- `chmod 600`：只有 root 能讀寫（swap 裡可能有記憶體中的密碼等資料）
- `mkswap`：把檔案格式化成 swap
- `swapon`：開始使用
- `tee -a /etc/fstab`：寫進開機設定，重開機後自動啟用。用 `sudo tee` 而不是 `sudo echo ... >>`，因為 `>>` 是 shell 處理的，不會有 sudo 的權限
- `free -h`：看到 `Swap: 2.0Gi` 就成功

---

## 9. 時區（主機）

```bash
sudo timedatectl set-timezone Asia/Taipei
```

讓系統 log 的時間和備份排程（D05）用台灣時間，比較好讀。程式本身不受影響（資料庫存的是 UTC 時間，畫面顯示時才轉成台灣時間）。

---

## 10. 檢查（主機）

```bash
sudo bash ~/check-server.sh
```

每一項 PASS 才算完成（swap 是 WARN，不影響）。範例：

```
== SSH ==
PASS 關閉密碼登入（passwordauthentication no）
PASS 關閉鍵盤互動登入（另一種密碼登入）（kbdinteractiveauthentication no）
PASS 禁止 root 直接登入（permitrootlogin no）
PASS 允許金鑰登入（pubkeyauthentication yes）
PASS deploy 有 SSH 金鑰（/home/deploy/.ssh/authorized_keys）
PASS deploy 在 sudo 群組
== 防火牆（ufw）==
PASS ufw 已啟用
PASS 預設拒絕所有連入
PASS 只開放 22、80、443
== 實際在對外監聽的服務 ==
PASS 對外監聽的只有：22
== 系統 ==
PASS 自動安裝安全性更新（unattended-upgrades）
PASS 有 swap（2047 MB）
INFO 時區：Asia/Taipei

全部通過 👍
```

---

## 11. 讓連線方便一點（Windows，選做）

每次打 `ssh deploy@<主機IP>` 很麻煩，可以設定別名：

```bash
notepad %USERPROFILE%\.ssh\config
```

貼上（存檔時不要變成 `config.txt`）：

```
Host mamashop
    HostName <主機IP>
    User deploy
    IdentityFile ~/.ssh/id_ed25519
```

之後只要：

```bash
ssh mamashop
```

---

## 附錄：Oracle Cloud（Always Free ARM）的差異

mamaShop 實際用的是 Oracle Cloud 的免費 ARM 主機（大阪）。上面的步驟大部分一樣，以下是不同的地方。

### O1. 註冊與升級

- 準備實體信用卡（只做驗證）。**Home Region 選了就不能改**，免費主機只能建在這裡（我們選 Japan Central (Osaka)）
- **先設預算警示，再升級 Pay As You Go**：Billing & Cost Management → Budgets，每月 1 美元、實際花費達 1% 就寄信。升級時 Account type 選 Individual，Tax details 勾「Tax information is not available」（不要填身分證）
- 升級後 Limits 頁面的 A1 額度顯示 `Dynamic`，那是「最多能開多少」，不是免費額度。免費額度照官方文件：每月 1,500 OCPU 小時、9,000 GB 小時，等於一直開著 2 OCPU／12 GB
- ⚠️ 免費主機連續 7 天使用率很低**可能被回收**（官方文件），所以 D05 一定要做「備份到主機外面」

### O2. 建立主機

| 項目 | 設定 |
|---|---|
| Image | Canonical Ubuntu 24.04（不是 Minimal；選了 Ampere 自動是 aarch64） |
| Shape | VM.Standard.A1.Flex，**1 OCPU／6 GB**（mamaShop 約用 2 GB；另一半額度留給以後的主機） |
| 網路 | 新建 VCN＋**public** subnet |
| 公開 IP | 建立時常常是灰色開不了，建好後再補：VNIC → IP administration → ⋮ → Edit → Ephemeral public IP |
| SSH 金鑰 | Paste public key（貼自己的公鑰，不用 Oracle 產生的） |
| Boot volume | 100 GB（免費總共 200 GB） |

出現 `Out of capacity for shape VM.Standard.A1.Flex` 是**暫時沒空位**，不是設定錯了。按 **Save as stack** 存成 Stack，再到 Oracle 的 Cloud Shell 用 `deploy/scripts/oracle-retry-a1.sh` 自動重試（腳本開頭有用法）。我們試了大約兩個多小時、十幾次才搶到。

### 與第 2～6 步的差異

| 步驟 | 一般 VPS | Oracle |
|---|---|---|
| 2. 第一次登入 | `ssh root@IP` | `ssh ubuntu@IP`，之後的指令都要加 `sudo` |
| 4. 建 deploy 帳號 | `rsync ... ~/.ssh /home/deploy`（root 的） | `sudo rsync --archive --chown=deploy:deploy ~/.ssh /home/deploy`（複製 ubuntu 的） |
| 5. 取得設定檔 | 從電腦 `scp` | repo 是公開的，在主機上直接下載（平板也能做）：`curl -fsSLO https://raw.githubusercontent.com/ZDYoyoyo/mamaShop/main/deploy/server/sshd-hardening.conf`，`check-server.sh` 同理（路徑 `deploy/scripts/check-server.sh`） |
| 6. 防火牆 | ufw | **不裝 ufw**，改 iptables（見下面） |

### O3. 防火牆（取代第 6 步）

Oracle 的 Ubuntu 沒有 ufw，開機時由 `netfilter-persistent` 載入 `/etc/iptables/rules.v4`。預設的 INPUT 規則已經是「只開 22，最後一條 REJECT 其他全部」，和第 6 步的目標一樣，只差 80、443。

不要另外裝 ufw：兩套規則開機時都會載入、互相覆蓋，順序不固定；Oracle 的規則裡還有保護雲端內部服務的規則（例如只讓 root 存取開機硬碟），官方建議不要清掉。所以只在 REJECT **前面**插入兩條：

```bash
sudo iptables -S INPUT
sudo cp /etc/iptables/rules.v4 /etc/iptables/rules.v4.orig
sudo iptables -I INPUT 5 -p tcp -m state --state NEW -m tcp --dport 80 -j ACCEPT
sudo iptables -I INPUT 6 -p tcp -m state --state NEW -m tcp --dport 443 -j ACCEPT
sudo iptables -S INPUT
sudo netfilter-persistent save
```

- `iptables -S INPUT`：用規則原本的寫法列出 INPUT。先確認 22 那條之後的第 5 條是 `-j REJECT`，位置不同的話數字要跟著改
- `-I INPUT 5`：插入到第 5 個位置，REJECT 被推到後面。放在 REJECT 後面的話永遠輪不到
- `netfilter-persistent save`：把目前生效的規則寫回 `rules.v4`，重開機後保留
- 確認有存檔：`sudo grep -E "^-A INPUT.*dport (80|443)" /etc/iptables/rules.v4` 應該剛好兩行（只搜 `dport` 會多出 Oracle 原本的出站規則）

⚠️ **裝了 Docker 之後（D03）**：Docker 也會往 iptables 加規則。之後**不要**執行 `netfilter-persistent save`（會把 Docker 的暫時規則存進去），也**不要** `netfilter-persistent reload`（會清掉 Docker 的規則，網站斷線）。真的要改防火牆，改完重新啟動 Docker（`sudo systemctl restart docker`）。

**Oracle 網路上的防火牆**：用 Network Security Group（NSG），不要改子網路的 Security List（會套用到子網路裡的每台主機）。VCN → Network Security Groups → 建立 `mamashop-web`，Ingress、來源 `0.0.0.0/0`、TCP 80 和 443 各一條；再到主機的 VNIC → Network Security Groups → Edit 套用。22 不用加，子網路預設已允許。

### O4. 關掉用不到的 rpcbind（port 111）

Oracle 的 Ubuntu 預設開著 rpcbind（NFS 等舊式服務用的），對所有網卡監聽 111，`check-server.sh` 會抓到。防火牆雖然擋住了，但用不到的服務就關掉：

```bash
sudo systemctl disable --now rpcbind.service rpcbind.socket
sudo ss -tulpn | grep ':111 '
```

- 要連 `.socket` 一起關：只停 service 的話，socket 還在 111 等著，一有連線又會把服務叫起來
- 第二行沒有輸出就對了

### O5. 預設的 ubuntu 帳號

`ubuntu` 帳號還在，能用建立主機時貼的金鑰登入，而且 sudo **不用密碼**（`/etc/sudoers.d/90-cloud-init-users`）。**決定：保留當備用入口**（deploy 的金鑰或設定出問題時還進得去）。代價是多一個 sudo 不用密碼的帳號，所以：

- 它只接受建立主機時貼的那把金鑰（電腦的），那把私鑰有 passphrase，也存在密碼管理器
- 平常一律用 deploy；ubuntu 只在救援時使用
- 想關掉時：`sudo rm /home/ubuntu/.ssh/authorized_keys`（只是不能用 SSH 登入，帳號還在）

---

## 被鎖在外面怎麼辦

SSH 設錯、防火牆擋掉 22 port 都可能讓你連不進去。**不要慌，主機和資料都還在**：

1. 到主機廠商的網頁後台，找「Console」「VNC」「Serial console」：瀏覽器直接開一個主機的終端機，不需要 SSH
2. 用 root 或 deploy 的**密碼**登入（Console 不受 SSH 設定影響，所以第 4 步設定的密碼很重要）
3. 修正：例如 `sudo ufw allow OpenSSH`，或刪掉 `/etc/ssh/sshd_config.d/01-mamashop-hardening.conf` 再 `sudo systemctl restart ssh`

## 常見問題

| 狀況 | 可能的原因 | 檢查 |
|---|---|---|
| `Permission denied (publickey)` | 帳號打錯（root／deploy／ubuntu） | 確認 `ssh 帳號@IP` 的帳號 |
| 同上 | 主機上沒有你的公鑰 | `cat ~/.ssh/authorized_keys` 有沒有你那行 |
| 同上 | `.ssh` 權限太寬，sshd 拒絕使用 | `ls -ld ~/.ssh` 要是 `drwx------`（700）、`authorized_keys` 要是 `-rw-------`（600）。修正：`chmod 700 ~/.ssh && chmod 600 ~/.ssh/authorized_keys` |
| 同上 | 用錯私鑰 | `ssh -i %USERPROFILE%\.ssh\id_ed25519 deploy@IP`；加 `-v` 看詳細過程 |
| `Connection timed out` | 防火牆擋掉（ufw 或廠商防火牆） | 用廠商 Console 登入，`sudo ufw status` |
| `WARNING: REMOTE HOST IDENTIFICATION HAS CHANGED` | 主機重灌過（指紋變了），或真的被冒充 | 確定是自己重灌的：`ssh-keygen -R <主機IP>` 刪掉舊指紋 |
| sudo 要密碼但忘了 | 第 4 步設定的 deploy 密碼 | 用廠商 Console 以 root 登入，`passwd deploy` 重設 |

---

## 實際操作紀錄（請自己填）

| 項目 | 內容 |
|---|---|
| 廠商、方案、地區 | Oracle Cloud，Always Free（已升級 Pay As You Go），Japan Central (Osaka)，VM.Standard.A1.Flex 1 OCPU／6 GB，Ubuntu 24.04 aarch64，硬碟 100 GB |
| 主機 IP | （不要寫進公開的 repo） |
| 網址 | 暫時用 DuckDNS 的免費子網域（測試站），正式營業前再買網域 |
| 完成日期 | 2026-11-29（第 1～9 步） |
| `check-server.sh` 結果 | SSH、自動更新、swap、時區 PASS；防火牆與 port 111 待腳本更新、關閉 rpcbind 後重跑 |

遇到的問題與解法：

- **A1 一直 Out of host capacity**：存成 Stack，在 Cloud Shell 自動重試，約兩個多小時後搶到（期間升級成 Pay As You Go，不確定和搶到有沒有關係）
- **自動重試腳本第一版誤判**：用 `--wait-for-state` 等工作結果，實際沒有等到就回來，log 裡還沒有「沒空位」就被當成其他錯誤停止。改成自己每 15 秒查一次狀態
- **兩份重試腳本同時在跑**：前景一份沒停、又用 nohup 開了一份，請求加倍，出現 `TooManyRequests`。啟動前先 `pgrep -af` 確認
- **建立主機時公開 IP 的開關打不開**：建好後到 VNIC 的 IP administration 補 Ephemeral public IP
- **Oracle 的 Ubuntu 沒有 ufw**：改在 Oracle 原本的 iptables 規則插入 80、443（附錄 O3），`check-server.sh` 加上 iptables 的檢查
- **port 111 對外監聽**：Oracle 預設的 rpcbind，關掉（附錄 O4）
- **預設的 ubuntu 帳號**：保留當備用入口（附錄 O5）
- **平板（Termius）貼不上密碼**：終端機裡 Ctrl+V 不是貼上；iPad 用 ⌘+V，Android 試 Ctrl+Shift+V 或長按選 Paste
