import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/shop', () => ({ getShopInfo: vi.fn() }))

import { getShopInfo } from '@/api/shop'
import { routes } from '@/router'
import { settle } from '@/test-utils'
import PrivacyView from '@/views/PrivacyView.vue'

const COMPLETE = {
  name: '達玲幸福手作', operator: '王大明', contactEmail: 'service@example.com',
  phone: '0900000000', address: '高雄市', serviceHours: '週一至週五', complete: true,
}

async function mountPrivacy() {
  const wrapper = mount(PrivacyView, { global: { stubs: { RouterLink: true } } })
  await settle()
  return wrapper
}

describe('PrivacyView', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.mocked(getShopInfo).mockReset()
  })

  it('說明蒐集的資料、用途、提供對象、權利；經營者與聯絡信箱來自 /api/shop-info', async () => {
    vi.mocked(getShopInfo).mockResolvedValue(COMPLETE)
    const wrapper = await mountPrivacy()
    const text = wrapper.text()

    for (const heading of ['我們蒐集哪些資料', '資料用來做什麼', '資料會提供給誰', '您的權利', '聯絡我們']) {
      expect(text).toContain(heading)
    }
    expect(text).toContain('信用卡號不會經過、也不會儲存在本網站')
    expect(text).toContain('由 王大明 經營')
    expect(wrapper.find('a[href="mailto:service@example.com"]').exists()).toBe(true)
    expect(wrapper.find('.draft').exists()).toBe(false)
  })

  it('經營者資料沒填完（或查詢失敗）：顯示暫定版本的提醒與「待補」', async () => {
    vi.mocked(getShopInfo).mockRejectedValue(new Error('network'))
    const wrapper = await mountPrivacy()

    expect(wrapper.find('.draft').exists()).toBe(true)
    expect(wrapper.text()).toContain('負責人資料待補')
    expect(wrapper.find('a[href^="mailto:"]').exists()).toBe(false)
  })

  it('不用登入就能看', () => {
    const route = routes.find((r) => r.name === 'privacy')
    expect(route.path).toBe('/privacy')
    expect(route.meta?.requiresAuth).toBeFalsy()
  })
})
