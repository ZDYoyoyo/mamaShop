import { afterEach, describe, expect, it } from 'vitest'
import { BEACON_SRC, loadAnalytics } from '@/analytics'
import { SHOP } from '@/config/shop'

describe('loadAnalytics（Cloudflare Web Analytics）', () => {
  const original = SHOP.analytics

  afterEach(() => {
    SHOP.analytics = original
    document.head.querySelectorAll(`script[src="${BEACON_SRC}"]`).forEach((s) => s.remove())
  })

  const beacons = () => document.head.querySelectorAll(`script[src="${BEACON_SRC}"]`)

  it('正式網址：載入 Cloudflare 的程式並帶上 token，只載入一次', () => {
    expect(loadAnalytics('happydaling.com')).toBe(true)
    expect(loadAnalytics('happydaling.com')).toBe(false)

    expect(beacons()).toHaveLength(1)
    const script = beacons()[0]
    expect(script.type).toBe('module')
    expect(JSON.parse(script.getAttribute('data-cf-beacon'))).toEqual({ token: SHOP.analytics.token })
    expect(SHOP.productionHost).toBe('happydaling.com')
  })

  it('本機、Vercel 預覽、www 子網域都不載入（自己的測試不算進統計）', () => {
    for (const host of ['localhost', 'mamashop-git-main.vercel.app', 'www.happydaling.com']) {
      expect(loadAnalytics(host)).toBe(false)
    }
    expect(beacons()).toHaveLength(0)
  })

  it('analytics 設成 null 就完全不載入', () => {
    SHOP.analytics = null
    expect(loadAnalytics('happydaling.com')).toBe(false)
    expect(beacons()).toHaveLength(0)
  })
})
