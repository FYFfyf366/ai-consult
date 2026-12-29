<template>
  <div class="page-card">
    <div class="tool-bar">
      <h3 class="page-title" style="margin: 0">审计日志</h3>
      <el-select v-model="query.userType" placeholder="用户类型" clearable style="width: 140px">
        <el-option label="患者" value="patient" />
        <el-option label="员工" value="employee" />
      </el-select>
      <el-input v-model="query.action" placeholder="操作类型" clearable style="width: 180px" @keyup.enter="handleSearch" />
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="loadPage">刷新</el-button>
    </div>

    <el-table :data="list" size="small" v-loading="loading" empty-text="暂未查到审计日志">
      <el-table-column prop="id" label="ID" width="80" />
      <el-table-column prop="userId" label="用户ID" width="90" />
      <el-table-column label="用户类型" width="110">
        <template #default="{ row }">
          <el-tag size="small" effect="plain" :type="row.userType === 'employee' ? 'warning' : 'success'">
            {{ row.userType === 'employee' ? '员工' : '患者' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="action" label="操作" width="160" />
      <el-table-column prop="target" label="对象" width="180" show-overflow-tooltip />
      <el-table-column prop="detail" label="详情" min-width="240" show-overflow-tooltip />
      <el-table-column label="时间" width="170">
        <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next"
        @size-change="loadPage"
        @current-change="loadPage"
      />
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import { getAuditPage } from '@/api/audit'
import { formatDateTime, toArray, toTotal } from '@/utils/format'

const list = ref([])
const total = ref(0)
const loading = ref(false)
const query = reactive({ page: 1, pageSize: 10, userType: '', action: '' })

async function loadPage() {
  loading.value = true
  try {
    const res = await getAuditPage({
      page: query.page,
      pageSize: query.pageSize,
      userType: query.userType || undefined,
      action: query.action || undefined
    })
    list.value = toArray(res)
    total.value = toTotal(res)
  } catch (e) {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  loadPage()
}

onMounted(loadPage)
</script>
