<script setup>
/**
 * 來源統計：客人從哪裡點進網站（臉書、IG、Threads…），看行銷有沒有效果。
 *
 * 資料來自前台 visits.js：每個分頁打開網站時記一次（後台、自己測試的網址不算）。
 * 來源的判斷：連結上有標記（?from=threads）就用標記，沒有就看從哪個網站點過來（見後端 TrafficService）。
 * 和 Cloudflare Web Analytics 的數字不會完全一樣：算法不同、擋廣告的外掛可能擋掉 Cloudflare，這裡只是參考。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { getTraffic } from '@/api/admin/traffic'
import LoadError from '@/components/LoadError.vue'
import { SHOP } from '@/config/shop'
import { sourceLabel } from '@/utils/trafficSources'

const RANGES = [
  { days: 7, label: '最近 7 天' },
  { days: 30, label: '最近 30 天' },
  { days: 90, label: '最近 90 天' },
]

const days = ref(30)
const data = ref(null)
const loading = ref(true)
const errorMessage = ref('')

async function load() {
  loading.value = true
  errorMessage.value = ''
  try {
    data.value = await getTraffic(days.value)
  } catch (e) {
    errorMessage.value = e.message
  } finally {
    loading.value = false
  }
}

onMounted(load)
watch(days, load)

/** 各來源：加上百分比，長條的長度用 */
const sources = computed(() => {
  const d = data.value
  if (!d || d.total === 0) return []
  return d.sources.map((s) => ({ ...s, percent: Math.round((s.visits / d.total) * 100) }))
})

/** 每天：只列有造訪的日子（沒人來的日子太多時表格會很長） */
const activeDays = computed(() => (data.value?.daily ?? []).filter((day) => day.visits > 0))

const exampleLink = `https://${SHOP.productionHost}/?from=threads`

function breakdown(day) {
  return day.sources.map((s) => `${sourceLabel(s.source)} ${s.visits}`).join('、')
}

function formatDay(date) {
  // 後端給 yyyy-MM-dd（台灣日期）
  const [, m, d] = date.split('-')
  return `${Number(m)}/${Number(d)}`
}
</script>

<template>
  <div class="page-header">
    <div>
      <h1>來源統計</h1>
      <p class="muted">客人從哪裡點進網站。每個分頁打開網站算一次，後台不算</p>
    </div>
    <el-button :icon="Refresh" :loading="loading" @click="load">重新整理</el-button>
  </div>

  <el-radio-group v-model="days" class="ranges">
    <el-radio-button v-for="range in RANGES" :key="range.days" :value="range.days">{{ range.label }}</el-radio-button>
  </el-radio-group>

  <el-skeleton v-if="loading && !data" animated :rows="6" />
  <LoadError v-else-if="errorMessage && !data" :message="errorMessage" @retry="load" />

  <template v-else-if="data">
    <el-alert v-if="errorMessage" :title="`更新失敗：${errorMessage}`" type="error" show-icon class="stale" />

    <section class="card">
      <div class="card-header">
        <h2>各來源</h2>
        <span class="muted">{{ data.from }} ～ {{ data.to }}，共 <strong class="total">{{ data.total }}</strong> 次</span>
      </div>
      <p v-if="sources.length === 0" class="muted">這段期間還沒有人來過</p>
      <ul v-else class="sources">
        <li v-for="s in sources" :key="s.source">
          <div class="row">
            <span class="name">{{ sourceLabel(s.source) }}</span>
            <span class="count">{{ s.visits }} 次（{{ s.percent }}%）</span>
          </div>
          <div class="bar"><span :style="{ width: `${s.percent}%` }" /></div>
        </li>
      </ul>
    </section>

    <section class="card">
      <div class="card-header">
        <h2>每天</h2>
        <span class="muted">只列有人來的日子</span>
      </div>
      <p v-if="activeDays.length === 0" class="muted">這段期間還沒有人來過</p>
      <table v-else class="daily">
        <tbody>
          <tr v-for="day in activeDays" :key="day.date">
            <th>{{ formatDay(day.date) }}</th>
            <td class="day-total">{{ day.visits }}</td>
            <td class="muted">{{ breakdown(day) }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section class="card tips">
      <h2>怎麼分辨是哪一篇貼文帶來的？</h2>
      <p>
        貼連結時在網址後面加上標記，例如 <code>{{ exampleLink }}</code>。
        IG、Threads 的 App 常常不告訴網站「從哪裡來」，加了標記就分得出來。
      </p>
      <p class="muted">
        標記只能用英文小寫、數字、- 和 _。ig、fb 會和 Instagram、臉書算在一起；其他標記（例如 igstory、newyear）會各自列出。
      </p>
    </section>
  </template>
</template>

<style scoped>
.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

h1 {
  font-size: 1.4rem;
  margin: 0;
}

h2 {
  font-size: 1.05rem;
  margin: 0;
}

.muted {
  color: var(--color-muted);
  font-size: 0.9rem;
  margin: 4px 0 0;
}

.ranges {
  margin-bottom: 16px;
}

.stale {
  margin-bottom: 12px;
}

.card {
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 16px;
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
}

.total {
  color: var(--el-text-color-primary);
  font-size: 1.1rem;
}

.sources {
  list-style: none;
  margin: 0;
  padding: 0;
}

.sources li + li {
  margin-top: 12px;
}

.row {
  display: flex;
  justify-content: space-between;
  gap: 8px;
}

.name {
  font-weight: 600;
}

.bar {
  height: 8px;
  margin-top: 4px;
  background: var(--el-fill-color-light);
  border-radius: 4px;
  overflow: hidden;
}

.bar span {
  display: block;
  height: 100%;
  background: var(--el-color-primary);
}

.daily {
  width: 100%;
  border-collapse: collapse;
}

.daily th,
.daily td {
  padding: 6px 8px 6px 0;
  text-align: left;
  vertical-align: top;
  border-top: 1px solid var(--el-border-color-lighter);
}

.daily th {
  width: 3.5em;
  font-weight: 600;
}

.day-total {
  width: 3em;
  font-weight: 600;
}

.daily td.muted {
  margin: 0;
}

.tips code {
  word-break: break-all;
}
</style>
