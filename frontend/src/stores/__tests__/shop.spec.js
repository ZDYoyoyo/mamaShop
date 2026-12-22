import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/shop', () => ({ getShopInfo: vi.fn() }))

import { getShopInfo } from '@/api/shop'
import { useShopStore } from '@/stores/shop'

describe('shop store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.mocked(getShopInfo).mockReset()
  })

  it('只查一次：同時或之後再呼叫 load() 都不會重複查詢', async () => {
    vi.mocked(getShopInfo).mockResolvedValue({ operator: '王大明', complete: true })
    const shop = useShopStore()

    await Promise.all([shop.load(), shop.load()])
    await shop.load()

    expect(getShopInfo).toHaveBeenCalledTimes(1)
    expect(shop.info.operator).toBe('王大明')
    expect(shop.info.name).toBe('達玲幸福手作') // 沒回傳的欄位用預設值
  })

  it('查詢失敗：保持空白（complete=false），下次 load() 會再試', async () => {
    vi.mocked(getShopInfo).mockRejectedValueOnce(new Error('network'))
    const shop = useShopStore()

    await shop.load()
    expect(shop.info.complete).toBe(false)
    expect(shop.loaded).toBe(false)

    vi.mocked(getShopInfo).mockResolvedValueOnce({ operator: '王大明', complete: true })
    await shop.load()
    expect(shop.info.complete).toBe(true)
  })
})
