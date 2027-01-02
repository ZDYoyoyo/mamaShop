/**
 * 來源統計：打開網站時，告訴後端「這次是從哪裡來的」（後台「來源統計」頁）。
 *
 * 送的只有兩樣：網址上的連結標記（?from=threads）、瀏覽器提供的上一個網站（document.referrer）。
 * 後端依這兩個判斷來源（臉書、IG、Threads…），只存「日期＋來源＋次數」，不存 IP 或網址（見後端 TrafficService）。
 *
 * - 只在正式網址（SHOP.productionHost）送，本機與預覽不送
 * - 同一個分頁只送一次（sessionStorage）：重新整理、在站內點來點去不會重複算
 * - 用過後台的瀏覽器永遠不送（STAFF_DEVICE_KEY，管理員登入時寫入，登出也不清）：你和家人自己逛網站不算客人。
 *   只要登入過一次後台，那支手機、那個瀏覽器就不會被算進去；清除瀏覽器資料或換瀏覽器時要再登入一次
 * - 後台頁面（/admin）不送，並把這個分頁當成已經處理過：之後在同一個分頁回前台、登入過期被帶回前台都不算
 * - 從綠界付款頁回來（?from=payment，PaymentService 的 ClientBackURL）不送：那是已經在逛的客人，不是新的造訪
 * - 用 fetch 而不是 http.js（axios）：不帶登入的 token，失敗也不會跳出錯誤訊息或被導去登入頁。
 *   統計失敗不影響客人逛網站，所以錯誤直接忽略
 */
import { SHOP } from '@/config/shop'
import { STAFF_DEVICE_KEY, USER_KEY } from '@/stores/auth'

export const SESSION_KEY = 'mamashop.visitRecorded'

/** 回傳這次有沒有送出 */
export function recordVisit(
  location = window.location,
  doc = document,
  storage = safe(() => window.sessionStorage),
  local = safe(() => window.localStorage),
) {
  const from = new URLSearchParams(location.search).get('from')
  if (location.hostname !== SHOP.productionHost || from === 'payment' || isStaffDevice(local)) {
    return false
  }
  if (location.pathname.startsWith('/admin')) {
    safe(() => storage.setItem(SESSION_KEY, '1'))
    return false
  }
  try {
    if (storage.getItem(SESSION_KEY)) return false
    storage.setItem(SESSION_KEY, '1')
  } catch {
    // 無痕模式等情況 sessionStorage 可能不能用：照樣送（最多重新整理時多算一次）
  }
  const body = JSON.stringify({ from: from?.slice(0, 100) || null, referrer: doc.referrer?.slice(0, 500) || null })
  fetch('/api/visits', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body, keepalive: true })
    .catch(() => {})
  return true
}

/** 有記號，或現在是管理員登入中（這次更新前就登入的家人）：補寫記號，回傳 true */
function isStaffDevice(local) {
  try {
    if (local.getItem(STAFF_DEVICE_KEY)) return true
    if (JSON.parse(local.getItem(USER_KEY))?.role === 'ADMIN') {
      local.setItem(STAFF_DEVICE_KEY, '1')
      return true
    }
  } catch {
    // 讀不到就當成客人
  }
  return false
}

// 瀏覽器封鎖儲存空間時，光是讀 window.sessionStorage／localStorage 就會丟出例外
function safe(fn) {
  try {
    return fn()
  } catch {
    return null
  }
}
