<script setup>
/**
 * 後台商品圖片排列：第 1 張是封面，每張有「設為封面／前移／後移／刪除」按鈕。
 *
 * 這個元件只負責「顯示與發出事件」，不呼叫 API：
 * - 編輯商品：父元件收到事件後呼叫後端（立即儲存）
 * - 新增商品：商品還沒建立，父元件只在瀏覽器裡調整待上傳的清單
 * 兩種情況共用同一個畫面，操作方式一致。
 *
 * 用按鈕不用拖曳：手機上拖曳容易誤觸，按鈕比較好按（店家決定，2026-12-06）。
 */
defineProps({
  /** [{ key, url }]，依顯示順序 */
  items: { type: Array, required: true },
  /** 上傳或儲存中：全部按鈕先停用，避免連按造成順序錯亂 */
  disabled: { type: Boolean, default: false },
})

const emit = defineEmits([
  /** (from, to)：把第 from 張移到第 to 個位置（0 = 封面） */
  'move',
  /** (index) */
  'remove',
])
</script>

<template>
  <ol class="grid">
    <li v-for="(item, index) in items" :key="item.key" class="cell" :data-test="`image-${index}`">
      <div class="thumb">
        <img :src="item.url" :alt="`第 ${index + 1} 張`" />
        <span v-if="index === 0" class="cover-tag">封面</span>
      </div>
      <div class="actions">
        <el-button v-if="index > 0" size="small" :disabled="disabled" @click="emit('move', index, 0)">設為封面</el-button>
        <div class="row">
          <el-button
            size="small"
            :disabled="disabled || index === 0"
            :aria-label="`第 ${index + 1} 張往前移`"
            @click="emit('move', index, index - 1)"
          >←</el-button>
          <el-button
            size="small"
            :disabled="disabled || index === items.length - 1"
            :aria-label="`第 ${index + 1} 張往後移`"
            @click="emit('move', index, index + 1)"
          >→</el-button>
          <el-button size="small" type="danger" plain :disabled="disabled" @click="emit('remove', index)">刪除</el-button>
        </div>
      </div>
    </li>
  </ol>
</template>

<style scoped>
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(140px, 1fr));
  gap: 12px;
  list-style: none;
  padding: 0;
  margin: 0;
}

.cell {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.thumb {
  position: relative;
}

.thumb img {
  display: block;
  width: 100%;
  aspect-ratio: 1;
  object-fit: cover;
  border-radius: 8px;
  border: 1px solid var(--color-border);
}

.cover-tag {
  position: absolute;
  top: 6px;
  left: 6px;
  padding: 2px 8px;
  font-size: 0.75rem;
  color: #fff;
  background: var(--el-color-primary);
  border-radius: 4px;
}

.actions {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.actions .el-button {
  margin: 0;
}

.row {
  display: flex;
  gap: 4px;
}

.row .el-button {
  flex: 1;
  padding: 5px 0;
}
</style>
