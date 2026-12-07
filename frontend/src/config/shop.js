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
  name: '達玲手作',
  /** 隱私權政策最後修改的日期 */
  privacyUpdatedAt: '2026-12-06',
  /** 購物須知最後修改的日期 */
  termsUpdatedAt: '2026-12-06',
  /**
   * 網站測試中的提示：前台每一頁最上方都會顯示。正式營業時改成 null 就會消失。
   * 現在綠界用的是公開的測試商店（信用卡付款不會真的扣款），網站也還沒正式開放（2026-12-07 店家決定）
   */
  testNotice: '網站測試中：目前不接受真實訂單，請勿輸入真實的信用卡資料。',
}
