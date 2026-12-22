import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/shop', () => ({ getShopInfo: vi.fn() }))
vi.mock('@/api/catalog', () => ({ getShippingMethods: vi.fn() }))
vi.mock('@/api/payments', () => ({ getPaymentOptions: vi.fn() }))

import { getShopInfo } from '@/api/shop'
import { getShippingMethods } from '@/api/catalog'
import { getPaymentOptions } from '@/api/payments'
import { routes } from '@/router'
import { settle } from '@/test-utils'
import TermsView from '@/views/TermsView.vue'

const COMPLETE = {
  name: '達玲幸福手作', operator: '王大明', contactEmail: 'service@example.com',
  phone: '0900000000', address: '高雄市', serviceHours: '週一至週五 10:00-18:00', complete: true,
}

async function mountTerms() {
  const wrapper = mount(TermsView, { global: { stubs: { RouterLink: true } } })
  await settle()
  return wrapper
}

describe('TermsView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.mocked(getShopInfo).mockResolvedValue(COMPLETE)
    vi.mocked(getShippingMethods).mockResolvedValue([
      { code: 'HOME_DELIVERY', name: '宅配', fee: 100 },
      { code: 'CVS_PICKUP', name: '超商取貨', fee: 60 },
    ])
    vi.mocked(getPaymentOptions).mockResolvedValue({ onlinePaymentEnabled: true, paymentTimeoutMinutes: 30 })
  })

  it('顯示經營者資訊（來自 /api/shop-info）', async () => {
    const text = (await mountTerms()).text()

    for (const value of ['王大明', '0900000000', 'service@example.com', '高雄市', '週一至週五 10:00-18:00']) {
      expect(text).toContain(value)
    }
  })

  it('運費讀後台設定，不寫死', async () => {
    const text = (await mountTerms()).text()

    expect(text).toContain('宅配：NT$ 100')
    expect(text).toContain('超商取貨：NT$ 60')
  })

  it('說明猶豫期運費由本店負擔、客製化商品不適用猶豫期、貨到付款只退到收件人本人帳戶', async () => {
    const text = (await mountTerms()).text()

    expect(text).toContain('猶豫期內的退貨運費由本店負擔')
    expect(text).toContain('不適用七天猶豫期')
    expect(text).toContain('只匯入訂單收件人本人名下的帳戶')
    expect(text).toContain('165')
  })

  it('沒開線上付款：不列出信用卡付款與刷退', async () => {
    vi.mocked(getPaymentOptions).mockResolvedValue({ onlinePaymentEnabled: false, paymentTimeoutMinutes: 30 })
    const text = (await mountTerms()).text()

    expect(text).not.toContain('信用卡線上付款')
    expect(text).not.toContain('刷退')
  })

  it('貨到付款關閉：不列出貨到付款與匯款退款', async () => {
    vi.mocked(getPaymentOptions).mockResolvedValue({ onlinePaymentEnabled: true, codEnabled: false, paymentTimeoutMinutes: 30 })
    const text = (await mountTerms()).text()

    expect(text).not.toContain('貨到付款')
    expect(text).toContain('信用卡線上付款')
  })

  it('經營者資料沒填完：顯示暫定版本的提醒與「待補」', async () => {
    vi.mocked(getShopInfo).mockResolvedValue({ ...COMPLETE, phone: '', complete: false })
    const wrapper = await mountTerms()

    expect(wrapper.find('.draft').exists()).toBe(true)
    expect(wrapper.text()).toContain('聯絡電話：（待補）')
  })

  it('不用登入就能看', () => {
    const route = routes.find((r) => r.name === 'terms')
    expect(route.path).toBe('/terms')
    expect(route.meta?.requiresAuth).toBeFalsy()
  })
})
