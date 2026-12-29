<template>
  <el-container class="admin-layout">
    <el-aside class="aside" :width="collapse ? '64px' : '210px'">
      <div class="logo">
        <el-icon :size="22"><FirstAidKit /></el-icon>
        <span v-show="!collapse" class="logo-text">AI 智能问诊</span>
      </div>
      <el-menu
        class="menu"
        :default-active="activeMenu"
        :collapse="collapse"
        :collapse-transition="false"
        background-color="#1f2d3d"
        text-color="#bfcbd9"
        active-text-color="#ffd04b"
        router
      >
        <el-menu-item v-for="item in menus" :key="item.path" :index="item.path">
          <el-icon><component :is="item.icon" /></el-icon>
          <template #title>{{ item.title }}</template>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container class="right-container">
      <el-header class="header">
        <div class="header-left">
          <el-icon class="fold" :size="18" @click="collapse = !collapse">
            <Expand v-if="collapse" />
            <Fold v-else />
          </el-icon>
          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: '/dashboard' }">后台管理</el-breadcrumb-item>
            <el-breadcrumb-item>{{ route.meta?.title || '' }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>
        <div class="header-right">
          <el-tag size="small" effect="plain" type="info">{{ roleText }}</el-tag>
          <span class="name">{{ store.displayName }}</span>
          <el-dropdown trigger="click" @command="handleCommand">
            <el-icon class="more" :size="16"><ArrowDown /></el-icon>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="patient">切换到患者端</el-dropdown-item>
                <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { adminMenus } from '@/router/menus'
import { useUserStore } from '@/stores/user'
import { employeeLogout } from '@/api/auth'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
// 仅管理员的菜单（模型配置、审计日志）对医生隐藏
const menus = computed(() =>
  adminMenus.filter((item) => !item.requiresAdmin || store.role === 'admin')
)
const collapse = ref(false)

const activeMenu = computed(() => route.path)
const roleText = computed(() => (store.role === 'doctor' ? '医生' : '管理员'))

async function handleCommand(command) {
  if (command === 'logout') {
    try {
      await employeeLogout()
    } catch (e) {
      /* 后端登出失败也允许本地退出 */
    }
    // 只清员工侧登录态，患者 token 保留
    store.logout()
    router.replace('/login')
    return
  }
  if (command === 'patient') {
    // 患者 token 与员工 token 分开存储，切换到患者端不再删掉员工 token
    if (store.switchRole('patient')) {
      router.replace('/patient/consult')
      return
    }
    ElMessage.info('患者端需使用患者手机号登录')
    router.replace({ path: '/login', query: { redirect: '/patient/consult' } })
  }
}
</script>

<style lang="scss" scoped>
.admin-layout {
  height: 100%;
}

.aside {
  background-color: #1f2d3d;
  transition: width 0.24s;
  overflow-x: hidden;

  .logo {
    height: 56px;
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
    color: #ffd04b;
    border-bottom: 1px solid rgba(255, 255, 255, 0.08);

    .logo-text {
      font-size: 15px;
      font-weight: 600;
      white-space: nowrap;
    }
  }

  .menu {
    border-right: none;
  }
}

.right-container {
  height: 100%;
  overflow: hidden;
}

.header {
  height: 56px;
  background: #fff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  box-shadow: 0 1px 4px rgba(0, 21, 41, 0.08);
  z-index: 10;

  .header-left {
    display: flex;
    align-items: center;
    gap: 14px;

    .fold {
      cursor: pointer;
      color: #5a6673;
    }
  }

  .header-right {
    display: flex;
    align-items: center;
    gap: 10px;

    .name {
      font-size: 13px;
      color: #303133;
    }

    .more {
      cursor: pointer;
      color: #5a6673;
    }
  }
}

.main {
  background: #f3f4f7;
  padding: 16px;
  height: calc(100% - 56px);
  overflow-y: auto;
}
</style>
