/**
 * 商店的基本資料：網站標題、前台與後台的店名、隱私權政策與購物須知頁的更新日期。
 *
 * 改店名：改這裡的 name，以及 index.html 的 <title>（網頁剛載入、程式還沒執行前顯示的）和
 * 後端的 common/ShopInfo.java（通知信、綠界、/api/shop-info）。專案與程式內部的名稱（mamaShop）顧客看不到，不用改。
 *
 * 負責人、電話、Email、地址等經營者資訊「不寫在這裡」：repo 是公開的，寫進程式會永久留在 GitHub。
 * 那些資料放在主機的 deploy/.env（SHOP_OPERATOR 等），頁面透過 /api/shop-info 取得（stores/shop.js）。
 */
export const SHOP = {
  /** 商店名稱（網站上顯示的） */
  name: '達玲幸福手作',
  /** 隱私權政策最後修改的日期 */
  privacyUpdatedAt: '2027-01-01',
  /** 購物須知最後修改的日期 */
  termsUpdatedAt: '2026-12-06',
  /**
   * 網站測試中的提示：有設定的話，前台每一頁最上方都會顯示；null 不顯示。
   * 2026-12-31 換成綠界正式商店、用真卡付款確認成功後正式營業，改成 null。
   * 之後要暫時提示（例如維護、改版測試）再填一段文字
   */
  testNotice: null,
  /**
   * 正式站的網址（主機名稱）。瀏覽量統計（analytics.js）與來源統計（visits.js）只在這個網址執行，
   * 本機開發、Vercel 預覽不統計，自己測試不會混進數字
   */
  productionHost: 'happydaling.com',
  /**
   * 瀏覽量統計（Cloudflare Web Analytics，見 src/analytics.js）。
   * token 是 Cloudflare 給的公開識別碼（本來就會出現在網頁裡），不是密碼。不想統計時改成 null
   */
  analytics: { token: 'a81d1ece7b084a1ebbb6f4df0d27d9d7' },
}
