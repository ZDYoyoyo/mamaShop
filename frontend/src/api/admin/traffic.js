import http from '@/api/http'

/**
 * 來源統計（GET /api/admin/traffic?days=N）：最近 N 天（含今天）各來源的造訪次數與每天的次數。
 * 回傳 { from, to, total, sources: [{ source, visits }], daily: [{ date, visits, sources }] }
 */
export function getTraffic(days) {
  return http.get('/admin/traffic', { params: { days } })
}
