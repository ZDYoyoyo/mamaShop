import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SESSION_KEY, recordVisit } from '@/visits'

function loc(url) {
  const u = new URL(url)
  return { hostname: u.hostname, pathname: u.pathname, search: u.search }
}

describe('recordVisit（來源統計）', () => {
  beforeEach(() => {
    sessionStorage.clear()
    vi.stubGlobal('fetch', vi.fn(() => Promise.resolve({ ok: true })))
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  const sent = () => JSON.parse(fetch.mock.calls[0][1].body)

  it('正式網址：送出連結標記與來源網站，不帶登入的 token', () => {
    expect(recordVisit(loc('https://happydaling.com/products/3?from=threads'), { referrer: 'https://l.threads.net/' })).toBe(true)

    expect(fetch).toHaveBeenCalledTimes(1)
    const [url, options] = fetch.mock.calls[0]
    expect(url).toBe('/api/visits')
    expect(options.method).toBe('POST')
    expect(options.headers).not.toHaveProperty('Authorization')
    expect(sent()).toEqual({ from: 'threads', referrer: 'https://l.threads.net/' })
  })

  it('沒有標記、沒有來源網站：兩個都送 null（後端算「直接」）', () => {
    recordVisit(loc('https://happydaling.com/'), { referrer: '' })
    expect(sent()).toEqual({ from: null, referrer: null })
  })

  it('同一個分頁只送一次（重新整理、站內換頁不重複算）', () => {
    expect(recordVisit(loc('https://happydaling.com/'), { referrer: '' })).toBe(true)
    expect(recordVisit(loc('https://happydaling.com/products'), { referrer: '' })).toBe(false)
    expect(fetch).toHaveBeenCalledTimes(1)
    expect(sessionStorage.getItem(SESSION_KEY)).toBe('1')
  })

  it('本機、預覽網址、後台、從綠界付款頁回來都不送', () => {
    for (const url of [
      'http://localhost:5173/?from=ig',
      'https://mamashop-git-main.vercel.app/',
      'https://happydaling.com/admin/orders',
      'https://happydaling.com/orders/M2701011234567890?from=payment',
    ]) {
      expect(recordVisit(loc(url), { referrer: '' })).toBe(false)
    }
    expect(fetch).not.toHaveBeenCalled()
  })

  it('送出失敗不影響網站（不丟錯誤）', async () => {
    fetch.mockImplementation(() => Promise.reject(new Error('offline')))
    expect(() => recordVisit(loc('https://happydaling.com/'), { referrer: '' })).not.toThrow()
    await Promise.resolve()
  })
})
