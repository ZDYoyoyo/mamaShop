import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia, setActivePinia } from 'pinia'

// 只測版面：頁面內容換成空的
vi.mock('@/api/catalog', () => ({
  getProducts: vi.fn(() => new Promise(() => {})),
  getCategories: vi.fn(() => new Promise(() => {})),
}))
import { SHOP } from '@/config/shop'
import { routes } from '@/router'
import StoreLayout from '@/layouts/StoreLayout.vue'

async function mountLayout() {
  const router = createRouter({ history: createMemoryHistory(), routes })
  await router.push('/')
  const wrapper = mount(StoreLayout, { global: { plugins: [router] } })
  await flushPromises()
  return wrapper
}

describe('StoreLayout', () => {
  const original = SHOP.testNotice

  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    SHOP.testNotice = original
  })

  it('測試期間每一頁最上方顯示「網站測試中」', async () => {
    SHOP.testNotice = '網站測試中'
    const wrapper = await mountLayout()

    expect(wrapper.find('.test-notice').text()).toBe('網站測試中')
  })

  it('正式營業（testNotice 改成 null）就不顯示', async () => {
    SHOP.testNotice = null
    const wrapper = await mountLayout()

    expect(wrapper.find('.test-notice').exists()).toBe(false)
  })
})
