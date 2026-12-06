import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/admin/products', () => ({
  getAdminProduct: vi.fn(),
  createProduct: vi.fn(),
  updateProduct: vi.fn(),
  addProductImage: vi.fn(),
  deleteProductImage: vi.fn(),
  moveProductImage: vi.fn(),
}))
vi.mock('@/api/catalog', () => ({ getCategories: vi.fn() }))
// jsdom 沒有 canvas：圖片壓縮換成假的（壓縮本身在瀏覽器實測）
vi.mock('@/utils/image', () => ({ compressImage: vi.fn() }))

import {
  addProductImage,
  createProduct,
  deleteProductImage,
  getAdminProduct,
  moveProductImage,
  updateProduct,
} from '@/api/admin/products'
import { getCategories } from '@/api/catalog'
import { ApiError } from '@/api/http'
import { routes } from '@/router'
import { settle } from '@/test-utils'
import { compressImage } from '@/utils/image'
import AdminProductFormView from '@/views/admin/AdminProductFormView.vue'

const EXISTING = {
  id: 7,
  categoryId: 2,
  categoryName: '布料',
  name: '日本棉麻布',
  description: '寬幅 110 cm',
  price: 180,
  stock: 30,
  imageUrl: '/uploads/products/a.jpg',
  status: 'ON_SALE',
  images: [
    { id: 11, url: '/uploads/products/a.jpg' },
    { id: 12, url: '/uploads/products/b.jpg' },
  ],
}

async function mountForm(url, props = {}) {
  const router = createRouter({ history: createMemoryHistory(), routes })
  await router.push(url)
  const wrapper = mount(AdminProductFormView, { props, global: { plugins: [router] }, attachTo: document.body })
  await settle()
  return { wrapper, router }
}

async function type(wrapper, selector, value) {
  const input = wrapper.find(selector)
  await input.setValue(value)
  await input.trigger('change')
  await input.trigger('blur')
}

async function chooseCategory(name) {
  document.querySelector('.el-select__wrapper').click()
  await settle()
  ;[...document.querySelectorAll('.el-select-dropdown__item')].find((li) => li.textContent.includes(name)).click()
  await settle()
}

async function pickFile(wrapper, count = 1) {
  const input = wrapper.find('input[type=file]')
  const files = Array.from({ length: count }, (_, i) => new File(['x'], `IMG_000${i}.HEIC`))
  Object.defineProperty(input.element, 'files', { value: files, configurable: true })
  await input.trigger('change')
  await settle()
}

/** 第 index 張圖片上的按鈕 */
function imageButton(wrapper, index, text) {
  return wrapper
    .find(`[data-test="image-${index}"]`)
    .findAll('button')
    .find((b) => b.text() === text || b.attributes('aria-label')?.includes(text))
}

async function confirmDialog() {
  await settle()
  document.querySelector('.el-message-box__btns .el-button--primary').click()
  await settle()
}

describe('AdminProductFormView', () => {
  beforeEach(() => {
    document.body.innerHTML = ''
    setActivePinia(createPinia())
    for (const fn of [createProduct, getAdminProduct, updateProduct, addProductImage, deleteProductImage, moveProductImage, compressImage]) vi.mocked(fn).mockReset()
    vi.mocked(getCategories).mockResolvedValue([
      { id: 1, name: '手提包' },
      { id: 2, name: '布料' },
    ])
    let blobCount = 0
    URL.createObjectURL = vi.fn(() => `blob:preview-${++blobCount}`)
    URL.revokeObjectURL = vi.fn()
  })

  it('表單關掉瀏覽器內建檢查（否則 1299、1280.5 這種價格會被瀏覽器擋下）', async () => {
    const { wrapper } = await mountForm('/admin/products/new')

    expect(wrapper.find('form').attributes('novalidate')).toBeDefined()
  })

  it('新增：沒填必填欄位時不送出', async () => {
    const { wrapper } = await mountForm('/admin/products/new')

    await wrapper.find('form').trigger('submit')
    await vi.waitFor(() => expect(wrapper.text()).toContain('請填寫商品名稱'))

    expect(wrapper.text()).toContain('請選擇分類')
    expect(createProduct).not.toHaveBeenCalled()
  })

  it('新增：送出基本資料與初始庫存，再依畫面順序上傳圖片，回到列表', async () => {
    const first = new Blob(['1'], { type: 'image/jpeg' })
    const second = new Blob(['2'], { type: 'image/jpeg' })
    vi.mocked(compressImage).mockResolvedValueOnce(first).mockResolvedValueOnce(second)
    vi.mocked(createProduct).mockResolvedValue({ ...EXISTING, id: 9, status: 'OFF_SALE', images: [] })
    vi.mocked(addProductImage).mockResolvedValue({})
    const { wrapper, router } = await mountForm('/admin/products/new')

    await chooseCategory('手提包')
    await type(wrapper, '.el-form-item:nth-of-type(2) input', '  新包包  ')
    await type(wrapper, '.number input', '1280')
    await pickFile(wrapper, 2)
    expect(wrapper.text()).toContain('2 / 8')
    expect(wrapper.find('[data-test="image-0"] .cover-tag').exists()).toBe(true)

    // 第 2 張設為封面：還沒建立商品，只在畫面上調整，不呼叫 API
    await imageButton(wrapper, 1, '設為封面').trigger('click')
    expect(moveProductImage).not.toHaveBeenCalled()
    expect(wrapper.find('[data-test="image-0"] img').attributes('src')).toBe('blob:preview-2')

    await wrapper.find('form').trigger('submit')
    await settle()

    expect(createProduct).toHaveBeenCalledWith({ categoryId: 1, name: '新包包', description: null, price: 1280, stock: 0 })
    expect(vi.mocked(addProductImage).mock.calls).toEqual([
      [9, second],
      [9, first],
    ])
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('admin-products'))
  })

  it('新增：待上傳的圖片可以移除', async () => {
    vi.mocked(compressImage).mockResolvedValue(new Blob(['x']))
    const { wrapper } = await mountForm('/admin/products/new')

    await pickFile(wrapper, 2)
    await imageButton(wrapper, 0, '刪除').trigger('click')

    expect(wrapper.text()).toContain('1 / 8')
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview-1')
  })

  it('一次選太多張：只加入到 8 張為止', async () => {
    vi.mocked(compressImage).mockResolvedValue(new Blob(['x']))
    const { wrapper } = await mountForm('/admin/products/new')

    await pickFile(wrapper, 10)

    expect(compressImage).toHaveBeenCalledTimes(8)
    expect(wrapper.text()).toContain('最多 8 張')
    expect(wrapper.find('.image-actions .el-button').attributes('disabled')).toBeDefined()
  })

  it('新增成功但圖片上傳失敗：帶到編輯頁（避免重複建立）', async () => {
    vi.mocked(compressImage).mockResolvedValue(new Blob(['jpg']))
    vi.mocked(createProduct).mockResolvedValue({ ...EXISTING, id: 9 })
    vi.mocked(addProductImage).mockRejectedValue(new ApiError({ status: 0, code: 'TIMEOUT', message: '連線逾時，請稍後再試' }))
    const { wrapper, router } = await mountForm('/admin/products/new')

    await chooseCategory('手提包')
    await type(wrapper, '.el-form-item:nth-of-type(2) input', '新包包')
    await type(wrapper, '.number input', '100')
    await pickFile(wrapper)
    await wrapper.find('form').trigger('submit')
    await settle()

    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/admin/products/9/edit'))
  })

  it('選到讀不了的檔案：顯示原因', async () => {
    vi.mocked(compressImage).mockRejectedValue(new Error('無法讀取這張圖片，請改用 JPG 或 PNG'))
    const { wrapper } = await mountForm('/admin/products/new')

    await pickFile(wrapper)

    expect(wrapper.text()).toContain('無法讀取這張圖片')
  })

  it('編輯：帶入目前資料，庫存只顯示不能改，送出不含庫存', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(updateProduct).mockResolvedValue({ ...EXISTING, price: 200 })
    const { wrapper, router } = await mountForm('/admin/products/7/edit', { id: '7' })

    expect(wrapper.find('.el-form-item:nth-of-type(2) input').element.value).toBe('日本棉麻布')
    expect(wrapper.text()).toContain('30 件・上架中')
    expect(wrapper.findAll('.number')).toHaveLength(1) // 只有價格，沒有庫存輸入框

    await type(wrapper, '.number input', '200')
    await wrapper.find('form').trigger('submit')
    await settle()

    expect(updateProduct).toHaveBeenCalledWith('7', { categoryId: 2, name: '日本棉麻布', description: '寬幅 110 cm', price: 200 })
    expect(addProductImage).not.toHaveBeenCalled()
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('admin-products'))
  })

  it('編輯：顯示目前的圖片，第 1 張標示封面', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    expect(wrapper.text()).toContain('2 / 8')
    expect(wrapper.find('[data-test="image-0"] .cover-tag').exists()).toBe(true)
    expect(wrapper.find('[data-test="image-1"] .cover-tag').exists()).toBe(false)
    // 封面本身不需要「設為封面」按鈕
    expect(imageButton(wrapper, 0, '設為封面')).toBeUndefined()
    // 第 1 張不能再往前、最後一張不能再往後
    expect(imageButton(wrapper, 0, '往前移').attributes('disabled')).toBeDefined()
    expect(imageButton(wrapper, 1, '往後移').attributes('disabled')).toBeDefined()
  })

  it('編輯：設為封面立即呼叫 API，畫面換成後端回傳的順序', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(moveProductImage).mockResolvedValue({
      ...EXISTING,
      imageUrl: '/uploads/products/b.jpg',
      images: [EXISTING.images[1], EXISTING.images[0]],
    })
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    await imageButton(wrapper, 1, '設為封面').trigger('click')
    await settle()

    expect(moveProductImage).toHaveBeenCalledWith(7, 12, 0)
    expect(wrapper.find('[data-test="image-0"] img').attributes('src')).toBe('/uploads/products/b.jpg')
  })

  it('編輯：前移／後移送出目前位置 -1／+1', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(moveProductImage).mockResolvedValue(EXISTING)
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    await imageButton(wrapper, 0, '往後移').trigger('click')
    await settle()
    await imageButton(wrapper, 1, '往前移').trigger('click')
    await settle()

    expect(vi.mocked(moveProductImage).mock.calls).toEqual([
      [7, 11, 1],
      [7, 12, 0],
    ])
  })

  it('編輯：新增圖片立即上傳', async () => {
    const blob = new Blob(['jpg'])
    vi.mocked(compressImage).mockResolvedValue(blob)
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(addProductImage).mockResolvedValue({
      ...EXISTING,
      images: [...EXISTING.images, { id: 13, url: '/uploads/products/c.jpg' }],
    })
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    await pickFile(wrapper)

    expect(addProductImage).toHaveBeenCalledWith(7, blob)
    expect(wrapper.text()).toContain('3 / 8')
  })

  it('編輯：刪除圖片要先確認', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(deleteProductImage).mockResolvedValue({ ...EXISTING, images: [EXISTING.images[1]] })
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    await imageButton(wrapper, 0, '刪除').trigger('click')
    expect(deleteProductImage).not.toHaveBeenCalled()
    await confirmDialog()

    expect(deleteProductImage).toHaveBeenCalledWith(7, 11)
    expect(wrapper.text()).toContain('1 / 8')
  })

  it('編輯：圖片操作失敗顯示原因', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(moveProductImage).mockRejectedValue(new ApiError({ status: 404, code: 'NOT_FOUND', message: '找不到圖片' }))
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    await imageButton(wrapper, 1, '設為封面').trigger('click')
    await settle()

    expect(wrapper.text()).toContain('找不到圖片')
  })

  it('後端的欄位錯誤顯示在欄位下方', async () => {
    vi.mocked(getAdminProduct).mockResolvedValue(EXISTING)
    vi.mocked(updateProduct).mockRejectedValue(
      new ApiError({ status: 400, code: 'VALIDATION_FAILED', message: '輸入資料有誤', fieldErrors: [{ field: 'name', message: '名稱不可空白' }] }),
    )
    const { wrapper } = await mountForm('/admin/products/7/edit', { id: '7' })

    await wrapper.find('form').trigger('submit')

    await vi.waitFor(() => expect(wrapper.text()).toContain('名稱不可空白'))
  })

  it('編輯不存在的商品：找不到', async () => {
    vi.mocked(getAdminProduct).mockRejectedValue(new ApiError({ status: 404, code: 'NOT_FOUND', message: '找不到商品' }))

    const { wrapper } = await mountForm('/admin/products/999/edit', { id: '999' })

    expect(wrapper.text()).toContain('找不到這個商品')
  })
})
