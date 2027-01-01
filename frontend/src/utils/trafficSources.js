/**
 * 來源名稱（後端 TrafficService 存的值）→ 後台顯示的文字。
 * 不在這裡的是家人自己取的連結標記（?from=xxx），原樣顯示。
 */
const LABELS = {
  facebook: '臉書',
  instagram: 'Instagram',
  igstory: 'IG 限時動態',
  threads: 'Threads',
  google: 'Google 搜尋',
  line: 'LINE',
  youtube: 'YouTube',
  direct: '直接開啟／看不出來源',
  other: '其他網站',
}

export function sourceLabel(source) {
  return LABELS[source] ?? `連結標記「${source}」`
}
