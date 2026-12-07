<script setup>
/**
 * 「LINE 聯絡我們」按鈕：連到 LINE 官方帳號（主機 deploy/.env 的 SHOP_LINE_URL，經 /api/shop-info 取得）。
 * 還沒設定時整個按鈕不顯示，不會出現點了沒反應的按鈕。
 *
 * 用 LINE 而不是網站內的即時聊天：家人不會一直盯著網站，LINE 的訊息會直接推播到手機（2026-12-07 決定）。
 * 網址在後端已限制只能是 LINE 官方網域（ShopProperties），這裡不再檢查。
 */
import { storeToRefs } from 'pinia'
import { useShopStore } from '@/stores/shop'

defineProps({
  label: { type: String, default: 'LINE 聯絡我們' },
})

const { info } = storeToRefs(useShopStore())
</script>

<template>
  <!-- 開新分頁：手機上會直接打開 LINE App；noopener 讓新頁面拿不到本站的 window（防止被反過來改網址） -->
  <a v-if="info.lineUrl" :href="info.lineUrl" target="_blank" rel="noopener noreferrer" class="line-button">
    <svg viewBox="0 0 24 24" aria-hidden="true" class="icon">
      <path
        fill="currentColor"
        d="M12 3C6.48 3 2 6.58 2 11c0 3.95 3.55 7.26 8.35 7.89.33.07.77.22.88.5.1.25.07.64.03.9l-.14.85c-.04.25-.2.98.86.53 1.06-.44 5.72-3.37 7.8-5.77C21.21 14.33 22 12.75 22 11c0-4.42-4.48-8-10-8Z"
      />
    </svg>
    <span>{{ label }}</span>
  </a>
</template>

<style scoped>
.line-button {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  /* 手機上好點：至少 44px 高 */
  min-height: 44px;
  padding: 0 16px;
  border-radius: 22px;
  /* LINE 的品牌綠，顧客一眼就認得 */
  background: #06c755;
  color: #fff;
  font-weight: 600;
  text-decoration: none;
}

.line-button:hover {
  background: #05b34c;
}

.icon {
  width: 20px;
  height: 20px;
  flex-shrink: 0;
}
</style>
