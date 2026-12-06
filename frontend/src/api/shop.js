import http from './http'

/**
 * 商店資訊（不用登入）：{ name, operator, contactEmail, phone, address, serviceHours, complete }。
 * 經營者的個資放在主機的 deploy/.env，不寫進前端程式（repo 是公開的）
 */
export function getShopInfo() {
  return http.get('/shop-info')
}
