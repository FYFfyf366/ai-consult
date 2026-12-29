<template>
  <div v-if="sources && sources.length" class="source-list">
    <el-collapse>
      <el-collapse-item name="sources">
        <template #title>
          <span class="panel-title">
            <el-icon><Document /></el-icon>
            数据来源（{{ sources.length }}）
          </span>
        </template>
        <div v-for="(s, i) in sources" :key="i" class="source-item">
          <div class="line">
            <el-tag size="small" effect="plain" :type="tagType(s)">{{ typeText(s) }}</el-tag>
            <span class="title">{{ s.title || s.name || '未命名来源' }}</span>
            <span v-if="s.score != null" class="score">相似度 {{ formatScore(s.score) }}</span>
          </div>
          <div v-if="s.chunk || s.content" class="chunk">{{ s.chunk || s.content }}</div>
        </div>
      </el-collapse-item>
    </el-collapse>
  </div>
</template>

<script setup>
defineProps({
  sources: { type: Array, default: () => [] }
})

function typeText(s) {
  const type = (s && s.type) || 'knowledge'
  if (type === 'knowledge') return '知识库'
  if (type === 'doctor' || type === 'schedule') return '院内数据'
  return type
}

function tagType(s) {
  const type = (s && s.type) || 'knowledge'
  return type === 'knowledge' ? 'success' : 'info'
}

function formatScore(score) {
  const num = Number(score)
  if (Number.isNaN(num)) return score
  return num <= 1 ? num.toFixed(3) : num.toFixed(2)
}
</script>

<style lang="scss" scoped>
.source-list {
  margin-top: 6px;

  .panel-title {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: #7a869a;
  }

  .source-item {
    padding: 6px 0;
    border-bottom: 1px dashed #e6e8eb;
    font-size: 12px;

    &:last-child {
      border-bottom: none;
    }

    .line {
      display: flex;
      align-items: center;
      gap: 8px;

      .title {
        color: #303133;
        font-weight: 500;
      }

      .score {
        color: #909399;
      }
    }

    .chunk {
      margin-top: 4px;
      color: #7a869a;
      line-height: 1.7;
      word-break: break-word;
      max-height: 120px;
      overflow-y: auto;
    }
  }
}
</style>
