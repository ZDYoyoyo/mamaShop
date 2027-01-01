/**
 * 瀏覽量統計：Cloudflare Web Analytics（2027-01-01）。
 *
 * 為什麼不直接把 Cloudflare 給的 <script> 貼進 index.html：index.html 在本機開發、Vercel 預覽也會用到，
 * 那些瀏覽（包括自己測試）會混進正式站的統計。所以改成程式載入，而且只在正式網址（SHOP.analytics.host）載入。
 *
 * Cloudflare Web Analytics 不使用 Cookie、不用指紋辨識追蹤個人，只統計瀏覽量、來源、頁面、裝置與國家。
 * 它會記錄瀏覽的網址路徑（例如 /products/3、/orders/訂單編號），不會拿到姓名、地址等訂單內容。
 * 網頁的 CSP 要允許它的網址（deploy/nginx/security-headers.conf），隱私權政策也有說明（PrivacyView.vue）。
 */
import { SHOP } from '@/config/shop'

export const BEACON_SRC = 'https://static.cloudflareinsights.com/beacon.min.js'

/** 正式網址才載入統計程式（不重複載入）。回傳這次有沒有載入 */
export function loadAnalytics(hostname = window.location.hostname, doc = document) {
  const { host, token } = SHOP.analytics ?? {}
  if (!host || !token || hostname !== host || doc.querySelector(`script[src="${BEACON_SRC}"]`)) {
    return false
  }
  const script = doc.createElement('script')
  script.type = 'module'
  script.src = BEACON_SRC
  script.setAttribute('data-cf-beacon', JSON.stringify({ token }))
  doc.head.appendChild(script)
  return true
}
