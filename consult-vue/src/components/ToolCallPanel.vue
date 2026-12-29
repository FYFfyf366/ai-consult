<template>
  <div v-if="tools && tools.length" class="tool-panel">
    <el-collapse>
      <el-collapse-item name="tools">
        <template #title>
          <span class="panel-title">
            <el-icon><Tools /></el-icon>
            工具调用（{{ tools.length }}）
          </span>
        </template>
        <div v-for="(t, i) in tools" :key="i" class="tool-item">
          <div class="line">
            <el-tag size="small" type="warning" effect="plain">{{ t.tool }}</el-tag>
            <el-tag v-if="t.status === 'calling'" size="small" type="info" effect="plain">调用中…</el-tag>
            <span v-if="t.count != null" class="count">命中 {{ t.count }} 条</span>
          </div>
          <div v-if="t.args" class="args">参数：{{ stringify(t.args) }}</div>
          <div v-if="t.preview" class="preview">结果：{{ t.preview }}</div>
        </div>
      </el-collapse-item>
    </el-collapse>
  </div>
</template>

<script setup>
defineProps({
  tools: { type: Array, default: () => [] }
})

function stringify(value) {
  if (value == null) return ''
  if (typeof value === 'string') return value
  try {
    return JSON.stringify(value)
  } catch (e) {
    return String(value)
  }
}
</script>

<style lang="scss" scoped>
.tool-panel {
  margin-bottom: 6px;

  .panel-title {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: #7a869a;
  }

  .tool-item {
    padding: 6px 0;
    border-bottom: 1px dashed #e6e8eb;
    font-size: 12px;
    color: #5a6673;

    &:last-child {
      border-bottom: none;
    }

    .line {
      display: flex;
      align-items: center;
      gap: 8px;
    }

    .count {
      color: #909399;
    }

    .args,
    .preview {
      margin-top: 4px;
      word-break: break-all;
      color: #7a869a;
    }
  }
}
</style>
