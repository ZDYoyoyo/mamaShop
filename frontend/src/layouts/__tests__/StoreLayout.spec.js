import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia, setActivePinia } from 'pinia'

// 只測版面：頁面內容換成空的
vi.mock('@/api/catalog', () => ({
  getProducts: vi.fn(() => new Promise(() => {})),
  getCategories: vi.fn(() => new Promise(() => {})),
}))
vi.mock('@/api/shop', () => ({ getShopInfo: vi.fn() }))
import { getShopInfo } from '@/api/shop'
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
    vi.mocked(getShopInfo).mockResolvedValue({ name: '達玲幸福手作', lineUrl: '' })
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

  it('有設定 LINE 官方帳號：頁尾顯示 LINE 按鈕，開新分頁', async () => {
    vi.mocked(getShopInfo).mockResolvedValue({ name: '達玲幸福手作', lineUrl: 'https://lin.ee/AbCdEfG' })
    const wrapper = await mountLayout()

    const line = wrapper.find('.site-footer .line-button')
    expect(line.attributes('href')).toBe('https://lin.ee/AbCdEfG')
    expect(line.attributes('target')).toBe('_blank')
    expect(line.attributes('rel')).toContain('noopener')
  })

  it('有設定聯絡 Email：頁尾顯示 Email（綠界審核要求）', async () => {
    vi.mocked(getShopInfo).mockResolvedValue({ name: '達玲幸福手作', contactEmail: 'service@example.com' })
    const wrapper = await mountLayout()

    const contact = wrapper.find('.site-footer .footer-contact')
    expect(contact.text()).toContain('service@example.com')
    expect(contact.find('a').attributes('href')).toBe('mailto:service@example.com')
  })

  it('還沒設定聯絡 Email：頁尾不顯示', async () => {
    const wrapper = await mountLayout()

    expect(wrapper.find('.footer-contact').exists()).toBe(false)
  })

  it('還沒設定 LINE：不顯示按鈕', async () => {
    const wrapper = await mountLayout()

    expect(wrapper.find('.line-button').exists()).toBe(false)
  })
})
