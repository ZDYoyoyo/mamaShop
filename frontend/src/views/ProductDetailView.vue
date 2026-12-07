<script setup>
/**
 * 商品詳情：圖片、名稱、價格、庫存、描述、加入購物車。
 *
 * 圖片：後端 imageUrls 依店家排的順序（第 1 張是封面）。上面一張大圖、下面一排縮圖，
 * 點縮圖或按左右箭頭切換。只有一張（或沒有圖片）時不顯示縮圖列。
 */
import { SHOP } from '@/config/shop'
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import { getProduct } from '@/api/catalog'
import LoadError from '@/components/LoadError.vue'
import LineContactButton from '@/components/LineContactButton.vue'
import ProductImage from '@/components/ProductImage.vue'
import { MAX_QUANTITY_PER_PRODUCT, useCartStore } from '@/stores/cart'
import { formatPrice, stockLabel } from '@/utils/format'

const props = defineProps({
  // 路由參數 /products/:id，router 設定 props: true 會自動傳進來
  id: { type: String, required: true },
})

const product = ref(null)
const loading = ref(true)
const notFound = ref(false)
const errorMessage = ref('')

/** 目前顯示第幾張 */
const selected = ref(0)
const images = computed(() => {
  const urls = product.value?.imageUrls
  if (urls?.length) return urls
  return product.value?.imageUrl ? [product.value.imageUrl] : []
})

function showImage(index) {
  // 頭尾相接：最後一張按「下一張」回到第一張
  const count = images.value.length
  selected.value = (index + count) % count
}

const stock = computed(() => (product.value ? stockLabel(product.value.stock) : null))

const cart = useCartStore()
const quantity = ref(1)
const maxQuantity = computed(() => Math.min(product.value?.stock ?? 1, MAX_QUANTITY_PER_PRODUCT))

function addToCart() {
  const before = cart.items.find((item) => item.productId === product.value.id)?.quantity ?? 0
  const after = cart.addItem(product.value, quantity.value)
  if (after - before < quantity.value) {
    // 購物車裡原本就有，加上去超過庫存：只加到庫存上限
    ElMessage.warning(`庫存只剩 ${product.value.stock} 件，購物車已有 ${after} 件`)
  } else {
    ElMessage.success(`已加入購物車（共 ${after} 件）`)
  }
}

// 從一個商品直接連到另一個商品時（路由一樣、只有 id 變），元件不會重建，所以要監聽 id
async function load() {
  loading.value = true
  notFound.value = false
  errorMessage.value = ''
  quantity.value = 1
  selected.value = 0
  try {
    product.value = await getProduct(props.id)
    document.title = `${product.value.name} | ${SHOP.name}`
  } catch (e) {
    if (e.status === 404) notFound.value = true
    else errorMessage.value = e.message
  } finally {
    loading.value = false
  }
}

watch(() => props.id, load, { immediate: true })
</script>

<template>
  <el-skeleton v-if="loading" animated :rows="5" />

  <el-result v-else-if="notFound" icon="warning" title="找不到這個商品" sub-title="商品可能已經下架">
    <template #extra>
      <RouterLink :to="{ name: 'products' }">
        <el-button type="primary">看其他商品</el-button>
      </RouterLink>
    </template>
  </el-result>

  <LoadError v-else-if="errorMessage" :message="errorMessage" @retry="load" />

  <article v-else class="detail">
    <section class="gallery" aria-label="商品圖片">
      <div class="main-image">
        <ProductImage :src="images[selected]" :alt="`${product.name}（第 ${selected + 1} 張）`" />
        <template v-if="images.length > 1">
          <button type="button" class="nav prev" aria-label="上一張" @click="showImage(selected - 1)">‹</button>
          <button type="button" class="nav next" aria-label="下一張" @click="showImage(selected + 1)">›</button>
          <span class="counter">{{ selected + 1 }} / {{ images.length }}</span>
        </template>
      </div>
      <div v-if="images.length > 1" class="thumbs">
        <button
          v-for="(url, index) in images"
          :key="url"
          type="button"
          class="thumb"
          :class="{ active: index === selected }"
          :aria-label="`看第 ${index + 1} 張`"
          :aria-current="index === selected"
          @click="showImage(index)"
        >
          <img :src="url" alt="" loading="lazy" />
        </button>
      </div>
    </section>

    <div class="info">
      <RouterLink :to="{ name: 'products', query: { categoryId: product.categoryId } }" class="category">
        {{ product.categoryName }}
      </RouterLink>
      <h1>{{ product.name }}</h1>
      <div class="price-row">
        <span class="price">{{ formatPrice(product.price) }}</span>
        <el-tag v-if="stock" :type="stock.type" effect="plain" disable-transitions>{{ stock.text }}</el-tag>
      </div>

      <div v-if="product.stock > 0" class="buy">
        <el-input-number v-model="quantity" :min="1" :max="maxQuantity" aria-label="數量" />
        <el-button type="primary" size="large" @click="addToCart">加入購物車</el-button>
      </div>
      <el-button v-else size="large" disabled class="buy">已售完</el-button>

      <!--
        描述用 white-space: pre-wrap 保留換行，而不是 v-html：
        v-html 會把內容當 HTML 執行，萬一描述裡有 <script> 就是 XSS 漏洞
      -->
      <p v-if="product.description" class="description">{{ product.description }}</p>

      <!-- 客製化（花色、繡字）或尺寸問題，顧客通常想先問再買 -->
      <LineContactButton label="對商品有疑問、想客製化？用 LINE 問我們" class="ask-line" />
    </div>
  </article>
</template>

<style scoped>
.detail {
  display: grid;
  gap: 16px;
}

@media (min-width: 768px) {
  .detail {
    grid-template-columns: 1fr 1fr;
    gap: 32px;
    align-items: start;
  }
}

.gallery {
  min-width: 0; /* grid 子元素預設不會縮小，縮圖一多會撐破版面 */
}

.main-image {
  position: relative;
}

.nav {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  width: 36px;
  height: 36px;
  border: none;
  border-radius: 50%;
  background: rgb(0 0 0 / 40%);
  color: #fff;
  font-size: 1.5rem;
  line-height: 1;
  cursor: pointer;
}

.prev {
  left: 8px;
}

.next {
  right: 8px;
}

.counter {
  position: absolute;
  right: 8px;
  bottom: 8px;
  padding: 2px 8px;
  border-radius: 10px;
  background: rgb(0 0 0 / 50%);
  color: #fff;
  font-size: 0.8rem;
}

.thumbs {
  display: flex;
  gap: 8px;
  margin-top: 8px;
  overflow-x: auto; /* 手機上縮圖放不下時左右滑 */
}

.thumb {
  flex: 0 0 64px;
  padding: 0;
  border: 2px solid transparent;
  border-radius: 6px;
  background: none;
  cursor: pointer;
  opacity: 0.7;
}

.thumb.active {
  border-color: var(--color-primary);
  opacity: 1;
}

.thumb img {
  display: block;
  width: 100%;
  aspect-ratio: 1;
  object-fit: cover;
  border-radius: 4px;
}

.category {
  font-size: 0.9rem;
  text-decoration: none;
}

h1 {
  margin: 4px 0 8px;
  font-size: 1.4rem;
}

.price-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}

.price {
  font-size: 1.5rem;
  font-weight: 700;
  color: var(--color-primary);
}

.buy {
  display: flex;
  gap: 12px;
  align-items: center;
  margin-bottom: 20px;
}

.buy :deep(.el-button) {
  flex: 1;
}

.ask-line {
  margin-top: 20px;
}

.description {
  white-space: pre-wrap;
  color: var(--color-text);
  margin: 0;
}
</style>
