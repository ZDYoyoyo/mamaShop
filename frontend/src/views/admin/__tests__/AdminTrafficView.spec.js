import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/admin/traffic', () => ({ getTraffic: vi.fn() }))

import { getTraffic } from '@/api/admin/traffic'
import { ApiError } from '@/api/http'
import { routes } from '@/router'
import { useAuthStore } from '@/stores/auth'
import { settle } from '@/test-utils'
import AdminTrafficView from '@/views/admin/AdminTrafficView.vue'

function traffic(overrides = {}) {
  return {
    from: '2026-12-03',
    to: '2027-01-01',
    total: 10,
    sources: [
      { source: 'facebook', visits: 6 },
      { source: 'threads', visits: 3 },
      { source: 'newyear', visits: 1 },
    ],
    daily: [
      { date: '2027-01-01', visits: 7, sources: [{ source: 'facebook', visits: 4 }, { source: 'threads', visits: 3 }] },
      { date: '2026-12-31', visits: 0, sources: [] },
      { date: '2026-12-30', visits: 3, sources: [{ source: 'facebook', visits: 2 }, { source: 'newyear', visits: 1 }] },
    ],
    ...overrides,
  }
}

async function mountView() {
  const router = createRouter({ history: createMemoryHistory(), routes })
  await router.push('/admin/traffic')
  const wrapper = mount(AdminTrafficView, { global: { plugins: [router] } })
  await settle()
  return wrapper
}

describe('AdminTrafficView', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    useAuthStore().setSession({ accessToken: 't', user: { name: '媽媽', role: 'ADMIN' } })
    vi.mocked(getTraffic).mockReset()
  })

  it('預設看最近 30 天：各來源顯示中文名稱、次數與百分比；自訂標記原樣顯示', async () => {
    vi.mocked(getTraffic).mockResolvedValue(traffic())
    const wrapper = await mountView()

    expect(getTraffic).toHaveBeenCalledWith(30)
    const rows = wrapper.findAll('.sources li').map((li) => li.text())
    expect(rows[0]).toContain('臉書')
    expect(rows[0]).toContain('6 次（60%）')
    expect(rows[1]).toContain('Threads')
    expect(rows[2]).toContain('連結標記「newyear」')
    expect(wrapper.find('.total').text()).toBe('10')
  })

  it('每天只列有人來的日子，並列出當天各來源', async () => {
    vi.mocked(getTraffic).mockResolvedValue(traffic())
    const wrapper = await mountView()

    const days = wrapper.findAll('.daily tr').map((tr) => tr.text())
    expect(days).toHaveLength(2)
    expect(days[0]).toContain('1/1')
    expect(days[0]).toContain('臉書 4、Threads 3')
    expect(days[1]).toContain('12/30')
  })

  it('切換期間會重新查詢', async () => {
    vi.mocked(getTraffic).mockResolvedValue(traffic())
    const wrapper = await mountView()

    const sevenDays = wrapper.findAll('.ranges label').find((l) => l.text() === '最近 7 天')
    await sevenDays.find('input').setValue(true)
    await settle()
    expect(getTraffic).toHaveBeenLastCalledWith(7)
  })

  it('還沒有人來過', async () => {
    vi.mocked(getTraffic).mockResolvedValue(traffic({ total: 0, sources: [], daily: [{ date: '2027-01-01', visits: 0, sources: [] }] }))
    const wrapper = await mountView()

    expect(wrapper.text()).toContain('這段期間還沒有人來過')
    expect(wrapper.find('.sources').exists()).toBe(false)
  })

  it('載入失敗可以重試', async () => {
    vi.mocked(getTraffic).mockRejectedValueOnce(new ApiError({ status: 500, message: '伺服器錯誤' }))
    vi.mocked(getTraffic).mockResolvedValueOnce(traffic())
    const wrapper = await mountView()

    expect(wrapper.text()).toContain('伺服器錯誤')
    await wrapper.find('.load-error button').trigger('click')
    await settle()
    expect(wrapper.findAll('.sources li')).toHaveLength(3)
  })
})
