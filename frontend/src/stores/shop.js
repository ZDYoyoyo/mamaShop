import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getShopInfo } from '@/api/shop'
import { SHOP } from '@/config/shop'

function emptyInfo() {
  return { name: SHOP.name, operator: '', contactEmail: '', phone: '', address: '', serviceHours: '', lineUrl: '', complete: false }
}

/**
 * 商店經營者資訊（隱私權政策、購物須知頁、LINE 聯絡按鈕用）。
 *
 * 資料在後端（主機的 deploy/.env），整個網站只需要查一次：第一次 load() 才呼叫 API，之後直接用。
 * 查詢失敗時保持空白，頁面會顯示「暫定版本」的提醒，不影響其他功能。
 */
export const useShopStore = defineStore('shop', () => {
  const info = ref(emptyInfo())
  const loaded = ref(false)
  let pending = null

  function load() {
    if (loaded.value) return Promise.resolve()
    pending ??= getShopInfo()
      .then((data) => {
        info.value = { ...emptyInfo(), ...data }
        loaded.value = true
      })
      .catch(() => {})
      .finally(() => {
        pending = null
      })
    return pending
  }

  return { info, loaded, load }
})
