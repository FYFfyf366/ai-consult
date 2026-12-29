<template>
  <div class="patient-layout">
    <header class="header">
      <div class="brand">
        <el-icon :size="20"><FirstAidKit /></el-icon>
        <span>AI 智能问诊</span>
      </div>
      <nav class="nav">
        <router-link
          v-for="item in navs"
          :key="item.path"
          :to="item.path"
          class="nav-item"
          :class="{ active: route.path === item.path }"
        >
          {{ item.title }}
        </router-link>
      </nav>
      <div class="user">
        <span class="name">{{ store.displayName }}</span>
        <el-button link type="primary" size="small" @click="handleLogout">退出</el-button>
      </div>
    </header>

    <main class="container">
      <router-view />
    </main>

    <footer class="footer">
      <span>本系统提供的导诊与健康建议来自 AI 模型与院内知识库，仅供参考，不能替代医生诊断。</span>
    </footer>
  </div>
</template>

<script setup>
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const navs = [
  { path: '/patient/consult', title: '智能问诊' },
  { path: '/patient/appointments', title: '预约挂号' },
  { path: '/patient/records', title: '我的记录' }
]

function handleLogout() {
  store.logout()
  router.replace('/login')
}
</script>

<style lang="scss" scoped>
.patient-layout {
  min-height: 100%;
  display: flex;
  flex-direction: column;
  background: #eef2f7;
}

.header {
  height: 58px;
  background: #fff;
  display: flex;
  align-items: center;
  gap: 28px;
  padding: 0 24px;
  box-shadow: 0 1px 6px rgba(0, 21, 41, 0.08);
  position: sticky;
  top: 0;
  z-index: 20;

  .brand {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 16px;
    font-weight: 600;
    color: #1f6feb;
  }

  .nav {
    flex: 1;
    display: flex;
    gap: 6px;

    .nav-item {
      padding: 6px 14px;
      border-radius: 16px;
      font-size: 14px;
      color: #4a5568;

      &.active {
        background: #e8f0fe;
        color: #1f6feb;
        font-weight: 600;
      }
    }
  }

  .user {
    display: flex;
    align-items: center;
    gap: 10px;

    .name {
      font-size: 13px;
      color: #4a5568;
    }
  }
}

.container {
  flex: 1;
  width: 100%;
  max-width: 1280px;
  margin: 0 auto;
  padding: 16px;
  display: flex;
  min-height: 0;
}

.footer {
  text-align: center;
  padding: 10px 16px;
  font-size: 12px;
  color: #8a94a6;
  background: transparent;
}
</style>
