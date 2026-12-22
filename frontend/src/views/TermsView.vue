<script setup>
/**
 * 購物須知／退換貨政策（正式營業前的項目，綠界審核與消保法通訊交易規定都要求公開）。
 *
 * - 經營者資訊從 /api/shop-info 取得（主機的 deploy/.env），沒填完時顯示「暫定版本」的提醒
 * - 運費讀後台「運費」設定（/api/shipping-methods），後台改了這裡跟著變，不會兩邊不一致
 * - 線上付款有開（/api/payments/options）才列出信用卡付款；貨到付款關閉（codEnabled: false）就不列貨到付款
 *
 * 規則由店家決定（2026-12-06）：成品 1～3 天出貨、客製化依需求；7 天猶豫期退貨運費由本店負擔；
 * 客製化商品不適用猶豫期（結帳時要勾選同意）；瑕疵換新或退款、來回運費本店負擔；
 * 貨到付款退款只匯到收件人本人名下的帳戶（防詐騙）。
 *
 * ⚠️ 這不是法律意見：內容請對照消費者保護法、「零售業等網路交易定型化契約應記載及不得記載事項」、
 * 「通訊交易解除權合理例外情事適用準則」，必要時請教消保官或專業人士。規則改了要更新 SHOP.termsUpdatedAt。
 */
import { computed, onMounted, ref } from 'vue'
import { storeToRefs } from 'pinia'
import { getShippingMethods } from '@/api/catalog'
import { getPaymentOptions } from '@/api/payments'
import { SHOP } from '@/config/shop'
import { useShopStore } from '@/stores/shop'
import { formatPrice } from '@/utils/format'
import LineContactButton from '@/components/LineContactButton.vue'

const shopStore = useShopStore()
const { info } = storeToRefs(shopStore)
const shippingMethods = ref([])
const paymentOptions = ref({ onlinePaymentEnabled: false, codEnabled: true, paymentTimeoutMinutes: 30 })
/** 舊版後端沒有 codEnabled 欄位：當作有開 */
const codEnabled = computed(() => paymentOptions.value.codEnabled !== false)

/** 沒填的欄位顯示「待補」，不要整行消失（讓人看得出來還沒填） */
const shown = computed(() => {
  const value = (field) => info.value[field] || '（待補）'
  return {
    operator: value('operator'),
    phone: value('phone'),
    address: value('address'),
    serviceHours: value('serviceHours'),
  }
})

onMounted(async () => {
  // 三個查詢互不相依，任何一個失敗都不影響頁面其他內容
  await Promise.all([
    shopStore.load(),
    getShippingMethods().then((methods) => (shippingMethods.value = methods)).catch(() => {}),
    getPaymentOptions().then((options) => (paymentOptions.value = options)).catch(() => {}),
  ])
})
</script>

<template>
  <article class="policy">
    <h1>購物須知與退換貨政策</h1>
    <p class="muted">最後更新：{{ SHOP.termsUpdatedAt }}</p>

    <el-alert
      v-if="!info.complete"
      type="warning"
      :closable="false"
      show-icon
      title="本頁為暫定版本，商店資料與聯絡方式尚未更新。"
      class="draft"
    />

    <h2>一、經營者資訊</h2>
    <ul class="info">
      <li>商店名稱：{{ info.name }}</li>
      <li>負責人：{{ shown.operator }}</li>
      <li>聯絡電話：{{ shown.phone }}</li>
      <li>
        Email：
        <a v-if="info.contactEmail" :href="`mailto:${info.contactEmail}`">{{ info.contactEmail }}</a>
        <span v-else>（待補）</span>
      </li>
      <li>地址：{{ shown.address }}</li>
      <li>客服時間：{{ shown.serviceHours }}</li>
    </ul>

    <h2>二、付款方式</h2>
    <ul>
      <li v-if="codEnabled"><strong>貨到付款</strong>：宅配於收貨時付款；超商取貨於取件時付款。</li>
      <li v-if="paymentOptions.onlinePaymentEnabled">
        <strong>信用卡線上付款</strong>：於綠界科技的付款頁完成，信用卡號不會經過、也不會儲存在本網站。
        請於下單後 {{ paymentOptions.paymentTimeoutMinutes }} 分鐘內完成付款，逾時訂單會自動取消。
      </li>
    </ul>

    <h2>三、運費</h2>
    <ul v-if="shippingMethods.length">
      <li v-for="method in shippingMethods" :key="method.code">{{ method.name }}：{{ formatPrice(method.fee) }}</li>
    </ul>
    <p>實際運費以結帳頁顯示的金額為準。</p>

    <h2>四、出貨時間</h2>
    <ul>
      <li><strong>現貨成品</strong>：訂單確認（線上付款為付款完成）後 1～3 天內出貨。</li>
      <li><strong>客製化商品</strong>：依製作內容而定，下單後我們會與您聯絡確認細節與完成時間。</li>
      <li>訂單進度可以在「我的訂單」查詢；超商取貨請留意簡訊通知並於期限內取件。</li>
    </ul>

    <h2>五、七天猶豫期（退貨）</h2>
    <p>
      依消費者保護法第 19 條，您在<strong>收到商品後的 7 天內</strong>，可以不說明理由退貨。
      請先聯絡我們，並將商品（含包裝與配件）寄回。<strong>猶豫期內的退貨運費由本店負擔。</strong>
    </p>
    <p>猶豫期是讓您確認商品的期間，並不是試用期；商品若因使用造成毀損或價值減少，可能需要負擔相應的費用。</p>

    <h2>六、客製化商品</h2>
    <p>
      依「通訊交易解除權合理例外情事適用準則」，<strong>依您的要求製作的客製化商品（例如指定花色、繡名字），
      不適用七天猶豫期</strong>，下單後無法任意退貨，結帳時會請您確認。
      客製化商品若有瑕疵，仍然可以依下一點處理。
    </p>

    <h2>七、商品瑕疵或寄錯</h2>
    <p>
      收到商品後，若發現瑕疵、損壞或與訂單內容不符，請在<strong>收到商品後 7 天內</strong>拍照並聯絡我們。
      確認後可選擇<strong>換新品或退款</strong>，來回運費由本店負擔。
    </p>

    <h2>八、退款方式</h2>
    <ul>
      <li v-if="paymentOptions.onlinePaymentEnabled"><strong>信用卡付款</strong>：透過綠界科技刷退至原付款的信用卡，實際入帳時間依發卡銀行作業而定。</li>
      <li v-if="codEnabled">
        <strong>貨到付款</strong>：收到並確認退回的商品後，以匯款方式退款。
        為了防止詐騙，<strong>只匯入訂單收件人本人名下的帳戶</strong>，戶名與收件人不符恕無法退款，也不接受退至其他人的帳戶。
      </li>
    </ul>

    <h2>九、防詐騙提醒</h2>
    <p class="warning">
      本店<strong>不會</strong>以電話、簡訊或通訊軟體要求您操作 ATM、網路銀行，或提供信用卡資料，
      來「解除分期付款」「取消重複扣款」或「升級會員」。接到這類電話請直接掛斷，並撥打 165 反詐騙專線查證。
    </p>

    <h2>十、聯絡我們</h2>
    <p>
      對訂單、退換貨有任何問題，請在客服時間（{{ shown.serviceHours }}）來電 {{ shown.phone }}，或來信
      <a v-if="info.contactEmail" :href="`mailto:${info.contactEmail}`">{{ info.contactEmail }}</a><span v-else>（聯絡信箱待補）</span>。
      個人資料的處理請見<RouterLink :to="{ name: 'privacy' }">隱私權政策</RouterLink>。
    </p>
    <LineContactButton />
  </article>
</template>

<style scoped>
.policy {
  max-width: 720px;
  margin: 0 auto;
  line-height: 1.8;
}

h1 {
  font-size: 1.5rem;
  margin-bottom: 4px;
}

h2 {
  font-size: 1.1rem;
  margin: 28px 0 8px;
}

ul {
  padding-left: 1.4em;
}

li {
  margin: 4px 0;
}

.muted {
  color: var(--color-muted);
  font-size: 0.9rem;
  margin-top: 0;
}

.draft {
  margin: 12px 0;
}

.warning {
  padding: 12px 16px;
  border-left: 4px solid var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}
</style>
