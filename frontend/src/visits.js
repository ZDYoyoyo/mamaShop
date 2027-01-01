/**
 * 來源統計：打開網站時，告訴後端「這次是從哪裡來的」（後台「來源統計」頁）。
 *
 * 送的只有兩樣：網址上的連結標記（?from=threads）、瀏覽器提供的上一個網站（document.referrer）。
 * 後端依這兩個判斷來源（臉書、IG、Threads…），只存「日期＋來源＋次數」，不存 IP 或網址（見後端 TrafficService）。
 *
 * - 只在正式網址（SHOP.productionHost）送，本機與預覽不送
 * - 同一個分頁只送一次（sessionStorage）：重新整理、在站內點來點去不會重複算
 * - 後台頁面（/admin）不送：家人自己進後台不算訪客
 * - 從綠界付款頁回來（?from=payment，PaymentService 的 ClientBackURL）不送：那是已經在逛的客人，不是新的造訪
 * - 用 fetch 而不是 http.js（axios）：不帶登入的 token，失敗也不會跳出錯誤訊息或被導去登入頁。
 *   統計失敗不影響客人逛網站，所以錯誤直接忽略
 */
import { SHOP } from '@/config/shop'

export const SESSION_KEY = 'mamashop.visitRecorded'

/** 回傳這次有沒有送出 */
export function recordVisit(location = window.location, doc = document, storage = window.sessionStorage) {
  const from = new URLSearchParams(location.search).get('from')
  if (location.hostname !== SHOP.productionHost || location.pathname.startsWith('/admin') || from === 'payment') {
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
