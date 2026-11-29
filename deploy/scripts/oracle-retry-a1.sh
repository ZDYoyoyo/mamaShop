#!/usr/bin/env bash
#
# Oracle Cloud 的 ARM 免費主機常常「Out of host capacity」（暫時沒空位）。
# 這個腳本在 Oracle 的 Cloud Shell 執行：每隔一段時間對 Resource Manager 的 Stack 執行一次 Apply，
# 直到主機建好為止。失敗原因如果不是「沒空位／請求太頻繁」，就停下來並印出錯誤，不會亂試。
#
# 用法（D01 的 Oracle 附錄）：
#   STACK_ID=ocid1.ormstack... nohup bash oracle-retry-a1.sh > retry.log 2>&1 &
#   tail -f retry.log            # 看進度（Ctrl+C 只停止看，腳本繼續跑）
#   pgrep -af oracle-retry-a1.sh # 確認還在跑；只能跑一份
#   pkill -f oracle-retry-a1.sh  # 停止
#
# 間隔預設 480 秒（8 分鐘）。不要低於 300：每次嘗試還會每 15 秒查一次狀態，請求太多會被回 TooManyRequests。

set -u

STACK_ID=${STACK_ID:?請設定 STACK_ID（Stack 詳細頁的 OCID）}
INTERVAL=${INTERVAL:-480}
attempt=0

while true; do
  attempt=$((attempt + 1))
  echo "[$(date '+%F %T')] 第 $attempt 次嘗試…"

  # 建立一個 Apply 工作（AUTO_APPROVED：不用再按一次確認）
  JOB_ID=$(oci resource-manager job create-apply-job \
      --stack-id "$STACK_ID" \
      --execution-plan-strategy AUTO_APPROVED \
      --query 'data.id' --raw-output 2>/tmp/retry-err.txt)
  if [ -z "$JOB_ID" ]; then
    echo "  無法建立工作（可能上一個還在跑或請求太頻繁）：$(head -c 200 /tmp/retry-err.txt)"
    sleep "$INTERVAL"; continue
  fi

  # 自己每 15 秒查一次狀態，直到跑完（最多約 20 分鐘）。
  # 第一版用 --wait-for-state 等結果，實際在 Cloud Shell 沒有等到就回來了，
  # 接著去看 log 時工作還沒失敗、找不到「沒空位」，被誤判成其他錯誤而停止
  STATE=""
  for _ in $(seq 1 80); do
    STATE=$(oci resource-manager job get --job-id "$JOB_ID" \
        --query 'data."lifecycle-state"' --raw-output 2>/dev/null)
    case "$STATE" in
      SUCCEEDED | FAILED | CANCELED) break ;;
    esac
    sleep 15
  done
  echo "  工作狀態：$STATE"

  if [ "$STATE" = "SUCCEEDED" ]; then
    echo "  ✅ 成功！主機建好了。到 Compute → Instances 查看。"
    break
  fi

  # 失敗：抓出 log 裡的錯誤訊息（沒空位是 "500-InternalError, Out of host capacity."）
  ERRORS=$(oci resource-manager job get-job-logs --job-id "$JOB_ID" --all \
      --query 'data[].message' 2>/dev/null | grep -iE 'error|capacity' | head -3)
  if echo "$ERRORS" | grep -qiE 'out of (host )?capacity|TooManyRequests'; then
    echo "  還是沒空位，$((INTERVAL / 60)) 分鐘後再試"
    sleep "$INTERVAL"
  else
    echo "  ❌ 失敗原因不是沒空位，先停下來。錯誤訊息："
    echo "$ERRORS"
    echo "  Job：$JOB_ID"
    break
  fi
done
