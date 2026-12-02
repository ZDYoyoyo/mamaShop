#!/usr/bin/env bash
#
# 更新正式站的程式（D03 第 6 節的步驟寫成腳本）。在主機上，用 deploy 帳號執行：
#
#   bash ~/mamashop/deploy/scripts/update.sh              # 一般更新：有新版本才更新
#   bash ~/mamashop/deploy/scripts/update.sh --force      # 沒有新版本也重新建置、重啟（例如改了 deploy/.env 想確認）
#   bash ~/mamashop/deploy/scripts/update.sh --no-pull    # 不下載新程式，用目前的程式碼重新建置（退回舊版時用）
#
# 做的事：
#   1. 檢查：主機上的程式碼沒被改過、在 main 分支
#   2. 下載新版本（git pull --ff-only），列出這次更新了哪些 commit
#   3. 先備份（backup.sh）：新版本可能會改資料表（Flyway），出問題還能還原
#   4. 依序建置後端、前端（一次一個，比較省記憶體）→ up -d 重啟有變動的容器
#   5. 等後端、web 都變成 healthy；失敗時印出 log 位置與退回上一版的方法
#   6. 刪掉舊的映像檔，避免硬碟越用越滿
#
# 輸出同時記在 ~/update.log。

# -e：任何指令失敗就停止；-u：用到沒定義的變數就報錯；-o pipefail：管線中任何一段失敗都算失敗
set -euo pipefail

# ⚠️ 整個流程包在 main 函式裡、最後一行才呼叫：
#    git pull 可能會更新「這個腳本自己」。bash 是邊讀邊執行的，執行到一半檔案被換掉，可能跑出奇怪的結果；
#    包成函式的話，bash 會先把整個函式讀進記憶體，之後檔案怎麼改都不影響這次執行
main() {
  local force=false pull=true
  for arg in "$@"; do
    case "$arg" in
      --force) force=true ;;
      --no-pull) pull=false; force=true ;;
      -h | --help) sed -n '2,8p' "$0"; exit 0 ;;
      *) echo "不認得的參數：$arg（可以用 --force、--no-pull）" >&2; exit 2 ;;
    esac
  done

  # 這個腳本所在資料夾的上一層的上一層＝repo 根目錄（不管從哪裡執行都找得到）
  local repo deploy_dir
  repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
  deploy_dir="$repo/deploy"
  local compose=(docker compose -f "$deploy_dir/docker-compose.prod.yml")
  cd "$repo"

  # 輸出同時顯示在畫面、附加到 ~/update.log（之後想知道「哪天更新了什麼」可以查）
  exec > >(tee -a "$HOME/update.log") 2>&1
  local started=$SECONDS
  log "===== 開始更新 ====="

  # ---------- 1. 檢查 ----------
  [ -f "$deploy_dir/.env" ] || fail "找不到 $deploy_dir/.env（D03 第 3 步）"
  # 主機上只應該 git pull，不應該直接改程式碼；被改過的話 pull 可能衝突或蓋掉，先停下來讓人看
  # （deploy/.env 不在版控裡，不受影響）
  if ! git diff --quiet HEAD --; then
    git status --short
    fail "主機上的程式碼被改過（上面列出的檔案）。確認不需要後執行 git checkout -- . 還原，或找出是誰改的"
  fi

  local old_commit branch
  old_commit="$(git rev-parse --short HEAD)"
  branch="$(git rev-parse --abbrev-ref HEAD)"

  # ---------- 2. 下載新版本 ----------
  if $pull; then
    if [ "$branch" != main ]; then
      fail "目前不在 main（$branch，可能是之前退回舊版）。要回到最新版：git checkout main，再執行一次這個腳本"
    fi
    log "下載新版本…"
    git fetch --quiet origin main
    if [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ]; then
      if ! $force; then
        log "已經是最新版本（$old_commit），不需要更新。想強制重新建置：加 --force"
        exit 0
      fi
      log "已經是最新版本（$old_commit），--force：照樣重新建置"
    else
      log "這次更新的內容："
      git log --oneline HEAD..origin/main | sed 's/^/    /'
      # --ff-only：只接受「直接往前快轉」。主機上有自己的 commit、和 GitHub 分岔時寧可失敗，不自動合併
      git pull --quiet --ff-only origin main
    fi
  else
    log "--no-pull：用目前的程式碼（$old_commit，$branch）重新建置"
  fi
  local new_commit
  new_commit="$(git rev-parse --short HEAD)"

  # ---------- 3. 先備份 ----------
  log "更新前先備份…"
  bash "$deploy_dir/scripts/backup.sh" || fail "備份失敗，先不更新。看上面的錯誤訊息"

  # ---------- 4. 建置、重啟 ----------
  # 分兩次建置：後端（Maven）和前端（npm）同時建置很吃記憶體
  log "建置後端…"
  "${compose[@]}" build backend
  log "建置前端…"
  "${compose[@]}" build web
  # up -d：只重建映像檔或設定有變動的容器；資料庫、圖片、憑證都在 volume 裡，不會受影響
  log "重新啟動有變動的服務（後端重啟約 20～30 秒，期間網站會顯示「伺服器暫時無法使用」）…"
  "${compose[@]}" up -d

  # ---------- 5. 等健康檢查 ----------
  local service status
  for service in backend web; do
    log "等 $service 變成 healthy…"
    status=""
    for _ in $(seq 1 36); do # 最多等 3 分鐘
      status="$(docker inspect -f '{{.State.Health.Status}}' "$("${compose[@]}" ps -q "$service")" 2>/dev/null || true)"
      [ "$status" = healthy ] && break
      sleep 5
    done
    if [ "$status" != healthy ]; then
      echo
      echo "❌ $service 沒有變成 healthy（目前：${status:-沒有在執行}）"
      echo "   看原因：docker compose -f deploy/docker-compose.prod.yml logs $service --tail 50"
      echo "   退回上一版（$old_commit）："
      echo "     cd $repo && git checkout $old_commit && bash deploy/scripts/update.sh --no-pull"
      echo "   修好之後回到最新版：git checkout main && bash deploy/scripts/update.sh"
      echo "   資料庫若因為新版本的 migration 出問題，用剛才的備份還原（D05 第 6 節）"
      exit 1
    fi
  done

  # ---------- 6. 清理 ----------
  # 刪掉沒有被任何容器使用、也沒有名稱的舊映像檔（每次建置都會留下上一版）
  docker image prune -f > /dev/null

  log "✅ 更新完成：$old_commit → $new_commit（花了 $((SECONDS - started)) 秒）"
  "${compose[@]}" ps --format "table {{.Service}}\t{{.Status}}"
}

log() { echo "$(date '+%Y-%m-%d %H:%M:%S') $*"; }
fail() { echo "❌ $*" >&2; exit 1; }

main "$@"
exit
