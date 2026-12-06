<script setup>
/**
 * 後台新增／編輯商品（同一個元件：有 id 是編輯，沒有是新增）。
 *
 * 流程：
 * - 新增：先建立商品（預設下架）→ 依序上傳選好的圖片 → 回列表，確認無誤再上架
 * - 編輯：修改基本資料（PUT）→ 回列表。圖片的新增／刪除／排序「按了就儲存」，不用等按儲存
 * - 庫存：只有新增時填初始數量；之後要在列表用「庫存」增減（理由見 StockAdjustDialog）
 *
 * 圖片（最多 8 張，第 1 張是封面）：
 * - 新增商品時商品還不存在、沒有 id 可以上傳，所以先存在瀏覽器（pending），建立後才依序上傳
 * - 編輯時直接呼叫 API，畫面換成後端回傳的 images（後端排好的順序為準）
 * - 兩種情況都用 ProductImageGrid 顯示，按鈕一樣
 * 上傳前在瀏覽器先縮小、重新存成 JPG（utils/image.js：變小、去掉 GPS 位置、HEIC 轉 JPG）。
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import {
  addProductImage,
  createProduct,
  deleteProductImage,
  getAdminProduct,
  moveProductImage,
  updateProduct,
} from '@/api/admin/products'
import { getCategories } from '@/api/catalog'
import LoadError from '@/components/LoadError.vue'
import ProductImageGrid from '@/components/admin/ProductImageGrid.vue'
import { compressImage } from '@/utils/image'
import { PRODUCT_STATUS } from '@/utils/labels'
import { toFieldErrorMap } from '@/utils/validation'

const props = defineProps({
  // 路由參數；新增時沒有
  id: { type: String, default: null },
})

const router = useRouter()
const isEdit = computed(() => props.id !== null)

const MAX_PRICE = 99_999_999.99 // NUMERIC(10,2)
const MAX_STOCK = 100_000
/** 和後端 AdminProductImageService.MAX_IMAGES 一致 */
const MAX_IMAGES = 8

const loading = ref(true)
const loadError = ref('')
const notFound = ref(false)
const categories = ref([])
/** 編輯時：後端目前的商品（顯示庫存、狀態、目前圖片） */
const product = ref(null)

const formRef = ref()
const form = reactive({ categoryId: null, name: '', description: '', price: null, stock: 0 })
const rules = {
  categoryId: [{ required: true, message: '請選擇分類', trigger: 'change' }],
  name: [
    { required: true, whitespace: true, message: '請填寫商品名稱', trigger: 'blur' },
    { max: 100, message: '名稱最多 100 個字', trigger: 'blur' },
  ],
  description: [{ max: 5000, message: '描述最多 5000 個字', trigger: 'blur' }],
  price: [{ required: true, message: '請填寫價格', trigger: 'blur' }],
  stock: [{ required: true, message: '請填寫庫存', trigger: 'blur' }],
}
const serverErrors = ref({})
const submitError = ref('')
const submitting = ref(false)

/** 新增商品時：待上傳的圖片 [{ key, blob, url }]（url 是瀏覽器裡的預覽網址 blob:...） */
const pending = ref([])
let pendingKey = 0
/** 壓縮或上傳中、排序中 */
const imageBusy = ref(false)
const imageError = ref('')
const fileInput = ref()

/** 畫面上的圖片（依顯示順序）：編輯時是後端的 images，新增時是待上傳的清單 */
const imageItems = computed(() =>
  isEdit.value
    ? (product.value?.images ?? []).map((image) => ({ key: image.id, url: image.url }))
    : pending.value.map(({ key, url }) => ({ key, url })),
)
const remainingSlots = computed(() => MAX_IMAGES - imageItems.value.length)

/** 載入時的表單內容：用來判斷有沒有改過（離開頁面前提醒） */
let savedSnapshot = ''
let saved = false
const snapshot = () => JSON.stringify(form)

async function load() {
  loading.value = true
  loadError.value = ''
  notFound.value = false
  try {
    const [categoryList, current] = await Promise.all([
      getCategories(),
      isEdit.value ? getAdminProduct(props.id) : Promise.resolve(null),
    ])
    categories.value = categoryList
    if (current) {
      product.value = current
      Object.assign(form, {
        categoryId: current.categoryId,
        name: current.name,
        description: current.description ?? '',
        price: Number(current.price),
        stock: current.stock,
      })
    }
    savedSnapshot = snapshot()
  } catch (e) {
    if (e.status === 404) notFound.value = true
    else loadError.value = e.message
  } finally {
    loading.value = false
  }
}

onMounted(load)

function pickImage() {
  fileInput.value.click()
}

async function onFileChange(event) {
  // 先複製成陣列再清掉 input（清掉之後 files 也會跟著變空）；清掉是為了下次選同一個檔案也會觸發 change
  const files = Array.from(event.target.files ?? [])
  event.target.value = ''
  if (!files.length) return
  imageError.value = ''
  const accepted = files.slice(0, remainingSlots.value)
  if (accepted.length < files.length) {
    imageError.value = `每個商品最多 ${MAX_IMAGES} 張，只加入前 ${accepted.length} 張`
  }

  imageBusy.value = true
  try {
    // 一張一張來：同時壓縮好幾張手機照片很吃記憶體，上傳順序也才會和選擇順序一樣
    for (const file of accepted) {
      const blob = await compressImage(file)
      if (isEdit.value) {
        product.value = await addProductImage(product.value.id, blob)
      } else {
        pending.value.push({ key: ++pendingKey, blob, url: URL.createObjectURL(blob) })
      }
    }
  } catch (e) {
    imageError.value = e.message
  } finally {
    imageBusy.value = false
  }
}

async function moveImage(from, to) {
  if (!isEdit.value) {
    const [item] = pending.value.splice(from, 1)
    pending.value.splice(to, 0, item)
    return
  }
  await runImageAction(() => moveProductImage(product.value.id, product.value.images[from].id, to))
}

async function removeImage(index) {
  if (!isEdit.value) {
    // 預覽網址（blob:...）用完要釋放，否則會一直佔記憶體
    const [item] = pending.value.splice(index, 1)
    URL.revokeObjectURL(item.url)
    return
  }
  try {
    await ElMessageBox.confirm('刪除後無法復原，確定要刪除這張圖片嗎？', '刪除圖片', {
      confirmButtonText: '刪除',
      cancelButtonText: '取消',
      type: 'warning',
    })
  } catch {
    return
  }
  await runImageAction(() => deleteProductImage(product.value.id, product.value.images[index].id))
}

/** 編輯時的圖片操作：成功就換成後端回傳的商品（含最新順序），失敗顯示原因 */
async function runImageAction(action) {
  imageError.value = ''
  imageBusy.value = true
  try {
    product.value = await action()
  } catch (e) {
    imageError.value = e.message
  } finally {
    imageBusy.value = false
  }
}

onBeforeUnmount(() => pending.value.forEach((item) => URL.revokeObjectURL(item.url)))

async function submit() {
  if (submitting.value) return
  serverErrors.value = {}
  submitError.value = ''
  if (!(await formRef.value.validate().catch(() => false))) return

  submitting.value = true
  const payload = {
    categoryId: form.categoryId,
    name: form.name.trim(),
    description: form.description.trim() || null,
    price: form.price,
  }
  let savedProduct
  try {
    savedProduct = isEdit.value
      ? await updateProduct(props.id, payload)
      : await createProduct({ ...payload, stock: form.stock })
  } catch (e) {
    if (e.fieldErrors?.length) serverErrors.value = toFieldErrorMap(e)
    else submitError.value = e.message
    submitting.value = false
    return
  }

  saved = true
  // 新增商品：依序上傳待上傳的圖片（編輯時圖片早就存好了，pending 一定是空的）
  let uploaded = 0
  try {
    for (const item of pending.value) {
      await addProductImage(savedProduct.id, item.blob)
      uploaded++
    }
  } catch (e) {
    // 商品已經建立了（下架中）：帶到編輯頁補傳，避免再按一次又建立一個重複的商品
    submitting.value = false
    ElMessage.error({
      message: `商品已建立，但第 ${uploaded + 1} 張圖片上傳失敗：${e.message}。已上傳 ${uploaded} 張，請在這頁補上其餘的圖片`,
      duration: 8000,
    })
    router.replace({ name: 'admin-product-edit', params: { id: savedProduct.id } })
    return
  }

  ElMessage.success(isEdit.value ? '已儲存' : '商品已建立（目前是下架狀態，確認無誤後在列表上架）')
  router.push({ name: 'admin-products' })
}

// 改了還沒儲存就要離開（按返回、點選單）：先確認
onBeforeRouteLeave(async () => {
  if (saved || loading.value || (snapshot() === savedSnapshot && !pending.value.length)) return true
  try {
    await ElMessageBox.confirm('修改的內容還沒有儲存，確定要離開嗎？', '尚未儲存', {
      confirmButtonText: '離開',
      cancelButtonText: '留下來',
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
})
</script>

<template>
  <RouterLink :to="{ name: 'admin-products' }" class="back">← 商品列表</RouterLink>
  <h1>{{ isEdit ? '編輯商品' : '新增商品' }}</h1>

  <el-skeleton v-if="loading" animated :rows="8" />
  <el-result v-else-if="notFound" icon="warning" title="找不到這個商品">
    <template #extra>
      <RouterLink :to="{ name: 'admin-products' }"><el-button type="primary">回商品列表</el-button></RouterLink>
    </template>
  </el-result>
  <LoadError v-else-if="loadError" :message="loadError" @retry="load" />

  <!-- novalidate：關掉瀏覽器內建的表單檢查，只用 Element Plus 的驗證規則。
       數字輸入框是原生 <input type="number" step="10">，瀏覽器會認為 65、1299 這種「不是 step 倍數」的值不合法，
       直接擋下送出、手機上也沒有任何提示（A03 實測發現） -->
  <el-form
    v-else
    ref="formRef"
    novalidate
    :model="form"
    :rules="rules"
    label-position="top"
    class="form"
    @submit.prevent="submit"
  >
    <section class="card">
      <h2>圖片 <span class="count">{{ imageItems.length }} / {{ MAX_IMAGES }}</span></h2>
      <p class="hint">
        第 1 張是封面（商品列表顯示這張），可以用按鈕調整順序。
        <template v-if="isEdit">圖片的新增、刪除、排序會<strong>立即儲存</strong>。</template>
        <template v-else>按「建立商品」時依序上傳。</template>
      </p>
      <ProductImageGrid
        v-if="imageItems.length"
        :items="imageItems"
        :disabled="imageBusy || submitting"
        class="image-grid"
        @move="moveImage"
        @remove="removeImage"
      />
      <div class="image-actions">
        <!-- 用自己的按鈕觸發隱藏的 <input type="file">：比較好看，手機上也能直接開相簿或相機。multiple：可以一次選多張 -->
        <input ref="fileInput" type="file" accept="image/*" multiple class="file-input" @change="onFileChange" />
        <el-button :loading="imageBusy" :disabled="remainingSlots <= 0 || submitting" @click="pickImage">
          {{ remainingSlots > 0 ? '新增圖片' : `已達 ${MAX_IMAGES} 張上限` }}
        </el-button>
        <p class="hint">可以一次選多張；手機照片會自動縮小，並移除拍攝地點等資訊</p>
        <p v-if="imageError" class="error">{{ imageError }}</p>
      </div>
    </section>

    <section class="card">
      <h2>基本資料</h2>
      <el-form-item label="分類" prop="categoryId" :error="serverErrors.categoryId">
        <el-select v-model="form.categoryId" placeholder="請選擇分類">
          <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="商品名稱" prop="name" :error="serverErrors.name">
        <el-input v-model="form.name" maxlength="100" show-word-limit />
      </el-form-item>
      <el-form-item label="價格（元）" prop="price" :error="serverErrors.price">
        <el-input-number v-model="form.price" :min="0" :max="MAX_PRICE" :precision="2" :step="10" :controls="false" class="number" />
      </el-form-item>
      <el-form-item v-if="!isEdit" label="初始庫存（件）" prop="stock" :error="serverErrors.stock">
        <el-input-number v-model="form.stock" :min="0" :max="MAX_STOCK" :step="1" step-strictly class="number" />
      </el-form-item>
      <el-form-item v-else label="庫存與狀態">
        <div class="readonly">
          {{ product.stock }} 件・{{ PRODUCT_STATUS[product.status]?.label }}
          <span class="hint">（在商品列表用「庫存」按鈕與上架開關調整）</span>
        </div>
      </el-form-item>
      <el-form-item label="商品描述（選填）" prop="description" :error="serverErrors.description">
        <el-input v-model="form.description" type="textarea" :autosize="{ minRows: 4, maxRows: 12 }" maxlength="5000" show-word-limit />
      </el-form-item>
    </section>

    <el-alert v-if="submitError" :title="submitError" type="error" :closable="false" show-icon class="submit-error" />
    <div class="submit-row">
      <el-button type="primary" size="large" native-type="submit" :loading="submitting" :disabled="imageBusy">
        {{ isEdit ? '儲存' : '建立商品' }}
      </el-button>
    </div>
  </el-form>
</template>

<style scoped>
.back {
  display: inline-block;
  padding: 8px 0;
  font-size: 0.9rem;
  text-decoration: none;
}

h1 {
  font-size: 1.4rem;
  margin: 0 0 16px;
}

.form {
  max-width: 720px;
}

.card {
  padding: 16px;
  margin-bottom: 16px;
  background: var(--color-background);
  border: 1px solid var(--color-border);
  border-radius: 8px;
}

h2 {
  font-size: 1.05rem;
  margin: 0 0 12px;
}

.count {
  margin-left: 6px;
  font-size: 0.85rem;
  font-weight: normal;
  color: var(--color-muted);
}

.image-grid {
  margin-top: 12px;
}

.image-actions {
  margin-top: 12px;
}

.file-input {
  display: none;
}

.hint {
  color: var(--color-muted);
  font-size: 0.85rem;
  margin: 0;
}

.image-actions .hint,
.image-actions .error {
  margin-top: 8px;
}

.error {
  color: var(--color-danger);
  font-size: 0.9rem;
  margin: 8px 0 0;
}

.number {
  width: 200px;
}

.readonly {
  line-height: 1.5;
}

.submit-error {
  margin-bottom: 12px;
}

.submit-row {
  display: flex;
  justify-content: flex-end;
}

@media (max-width: 600px) {
  .submit-row .el-button {
    width: 100%;
  }
}
</style>
