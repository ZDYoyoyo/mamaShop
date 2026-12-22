import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/catalog', () => ({ getProduct: vi.fn() }))

import { getProduct } from '@/api/catalog'
import { ApiError } from '@/api/http'
import { useCartStore } from '@/stores/cart'
import { useShopStore } from '@/stores/shop'
import ProductDetailView from '@/views/ProductDetailView.vue'
import { routes } from '@/router'

async function mountDetail(id) {
  const router = createRouter({ history: createMemoryHistory(), routes })
  await router.push(`/products/${id}`)
  const wrapper = mount(ProductDetailView, { props: { id: String(id) }, global: { plugins: [router] } })
  await flushPromises()
  return wrapper
}

describe('ProductDetailView', () => {
  // 注意要用大括號：寫成 () => vi.mocked(getProduct).mockReset() 會「回傳」mock 函式，
  // Vitest 會把 beforeEach 回傳的函式當成測試結束後的清理函式，等於每個測試結束都多呼叫一次 getProduct()
  beforeEach(() => {
    vi.mocked(getProduct).mockReset()
    localStorage.clear()
    setActivePinia(createPinia())
  })

  it('顯示商品資訊，描述保留換行且不當作 HTML', async () => {
    vi.mocked(getProduct).mockResolvedValue({
      id: 3,
      name: '帆布托特包',
      price: 890,
      stock: 3,
      imageUrl: null,
      categoryId: 1,
      categoryName: '手提包',
      description: '第一行\n<script>alert(1)</script>',
    })

    const wrapper = await mountDetail(3)

    expect(wrapper.find('h1').text()).toBe('帆布托特包')
    expect(wrapper.text()).toContain('NT$ 890')
    expect(wrapper.text()).toContain('僅剩 3 件')
    expect(wrapper.find('.category').attributes('href')).toBe('/products?categoryId=1')
    // 描述裡的 <script> 只會被當成文字顯示，不會變成真的元素
    expect(wrapper.find('.description').text()).toContain('<script>alert(1)</script>')
    expect(wrapper.find('.description script').exists()).toBe(false)
    expect(document.title).toBe('帆布托特包 | 達玲幸福手作')
  })

  it('下架或不存在的商品顯示「找不到這個商品」', async () => {
    vi.mocked(getProduct).mockRejectedValue(new ApiError({ status: 404, code: 'NOT_FOUND', message: '找不到商品' }))

    const wrapper = await mountDetail(999)

    expect(wrapper.text()).toContain('找不到這個商品')
  })

  it('選數量後加入購物車', async () => {
    vi.mocked(getProduct).mockResolvedValue({
      id: 3, name: '帆布托特包', price: 890, stock: 4, imageUrl: null, categoryId: 1, categoryName: '手提包',
    })
    const wrapper = await mountDetail(3)

    await wrapper.find('.el-input-number__increase').trigger('mousedown')
    await wrapper.find('.el-input-number__increase').trigger('mouseup')
    await wrapper.findAll('button').find((b) => b.text() === '加入購物車').trigger('click')

    const cart = useCartStore()
    expect(cart.items).toHaveLength(1)
    expect(cart.items[0]).toMatchObject({ productId: 3, quantity: 2 })
  })

  it('售完時不能加入購物車', async () => {
    vi.mocked(getProduct).mockResolvedValue({
      id: 3, name: '帆布托特包', price: 890, stock: 0, imageUrl: null, categoryId: 1, categoryName: '手提包',
    })
    const wrapper = await mountDetail(3)

    expect(wrapper.findAll('button').find((b) => b.text() === '加入購物車')).toBeUndefined()
    expect(wrapper.find('button.buy').attributes('disabled')).toBeDefined()
  })

  it('有設定 LINE：描述下方顯示「用 LINE 問我們」', async () => {
    useShopStore().info.lineUrl = 'https://lin.ee/AbCdEfG'
    vi.mocked(getProduct).mockResolvedValue({
      id: 3, name: '帆布托特包', price: 890, stock: 3, imageUrl: null, categoryId: 1, categoryName: '手提包', description: null,
    })

    const wrapper = await mountDetail(3)

    expect(wrapper.find('.ask-line').attributes('href')).toBe('https://lin.ee/AbCdEfG')
    expect(wrapper.find('.ask-line').text()).toContain('用 LINE 問我們')
  })

  describe('多張圖片', () => {
    const product = (imageUrls) => ({
      id: 5,
      name: '拼布包',
      price: 500,
      stock: 2,
      imageUrl: imageUrls[0] ?? null,
      imageUrls,
      categoryId: 1,
      categoryName: '手提包',
      description: null,
    })
    const mainSrc = (wrapper) => wrapper.find('.main-image img').attributes('src')

    it('先顯示封面，點縮圖換大圖，箭頭頭尾相接', async () => {
      vi.mocked(getProduct).mockResolvedValue(product(['/uploads/a.jpg', '/uploads/b.jpg', '/uploads/c.jpg']))
      const wrapper = await mountDetail(5)

      expect(mainSrc(wrapper)).toBe('/uploads/a.jpg')
      expect(wrapper.findAll('.thumb')).toHaveLength(3)
      expect(wrapper.find('.counter').text()).toBe('1 / 3')

      await wrapper.findAll('.thumb')[2].trigger('click')
      expect(mainSrc(wrapper)).toBe('/uploads/c.jpg')
      expect(wrapper.findAll('.thumb')[2].classes()).toContain('active')

      await wrapper.find('.next').trigger('click')
      expect(mainSrc(wrapper)).toBe('/uploads/a.jpg')
      await wrapper.find('.prev').trigger('click')
      expect(mainSrc(wrapper)).toBe('/uploads/c.jpg')
    })

    it('只有一張：不顯示縮圖與箭頭', async () => {
      vi.mocked(getProduct).mockResolvedValue(product(['/uploads/a.jpg']))
      const wrapper = await mountDetail(5)

      expect(mainSrc(wrapper)).toBe('/uploads/a.jpg')
      expect(wrapper.find('.thumbs').exists()).toBe(false)
      expect(wrapper.find('.nav').exists()).toBe(false)
    })

    it('舊資料沒有 imageUrls：用 imageUrl 顯示', async () => {
      vi.mocked(getProduct).mockResolvedValue({ ...product([]), imageUrl: '/uploads/old.jpg', imageUrls: undefined })
      const wrapper = await mountDetail(5)

      expect(mainSrc(wrapper)).toBe('/uploads/old.jpg')
    })
  })
})
