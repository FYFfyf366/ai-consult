<template>
  <div class="login-page">
    <div class="intro">
      <h1>AI 智能问诊系统</h1>
      <p class="sub">多轮症状采集 · 院内知识库检索 · 实时号源与预约</p>
      <ul class="points">
        <li>患者用自然语言描述不适，系统追问后给出建议就诊科室</li>
        <li>科室、医生、号源、停诊信息全部来自院内实时数据</li>
        <li>AI 建议仅供参考，不能替代医生诊断</li>
      </ul>
    </div>

    <div class="panel">
      <el-tabs v-model="activeTab" class="tabs">
        <el-tab-pane label="患者登录" name="patient">
          <el-form ref="patientFormRef" :model="patientForm" :rules="patientRules" label-position="top">
            <el-form-item label="手机号" prop="phone">
              <el-input v-model="patientForm.phone" maxlength="11" placeholder="请输入手机号" :prefix-icon="Iphone" />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input
                v-model="patientForm.password"
                type="password"
                show-password
                placeholder="请输入密码"
                :prefix-icon="Lock"
                @keyup.enter="handlePatientLogin"
              />
            </el-form-item>
            <el-button type="primary" class="submit" :loading="loading" @click="handlePatientLogin">
              登录并开始问诊
            </el-button>
            <div class="extra">
              <el-button link type="primary" @click="registerVisible = true">没有账号？立即注册</el-button>
            </div>
          </el-form>
        </el-tab-pane>

        <el-tab-pane label="员工登录" name="employee">
          <el-form ref="employeeFormRef" :model="employeeForm" :rules="employeeRules" label-position="top">
            <el-form-item label="账号" prop="username">
              <el-input v-model="employeeForm.username" placeholder="请输入员工账号" :prefix-icon="User" />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input
                v-model="employeeForm.password"
                type="password"
                show-password
                placeholder="请输入密码"
                :prefix-icon="Lock"
                @keyup.enter="handleEmployeeLogin"
              />
            </el-form-item>
            <el-button type="primary" class="submit" :loading="loading" @click="handleEmployeeLogin">
              登录后台
            </el-button>
            <div class="extra text-muted">管理员与医生共用后台入口</div>
          </el-form>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="registerVisible" title="患者注册" width="420px">
      <el-form ref="registerFormRef" :model="registerForm" :rules="registerRules" label-width="80px">
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="registerForm.phone" maxlength="11" placeholder="请输入手机号" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="registerForm.password" type="password" show-password placeholder="请输入密码" />
        </el-form-item>
        <el-form-item label="姓名" prop="name">
          <el-input v-model="registerForm.name" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="性别">
          <el-radio-group v-model="registerForm.gender">
            <el-radio value="男">男</el-radio>
            <el-radio value="女">女</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="registerVisible = false">取消</el-button>
        <el-button type="primary" :loading="registering" @click="handleRegister">注册</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Iphone, Lock, User } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { employeeLogin, employeeMe, patientLogin, patientRegister } from '@/api/auth'

const router = useRouter()
const route = useRoute()
const store = useUserStore()

const activeTab = ref('patient')
const loading = ref(false)
const registering = ref(false)
const registerVisible = ref(false)

const patientFormRef = ref()
const employeeFormRef = ref()
const registerFormRef = ref()

const patientForm = reactive({ phone: '', password: '' })
const employeeForm = reactive({ username: '', password: '' })
const registerForm = reactive({ phone: '', password: '', name: '', gender: '男' })

const patientRules = {
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1\d{10}$/, message: '手机号格式不正确', trigger: 'blur' }
  ],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const employeeRules = {
  username: [{ required: true, message: '请输入账号', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

const registerRules = {
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1\d{10}$/, message: '手机号格式不正确', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码至少 6 位', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }]
}

function redirectAfterLogin(defaultPath) {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
  return redirect || defaultPath
}

/** 只挑需要的字段写入 localStorage（绝不落 password 等敏感字段） */
function pickProfile(source, extraKeys = []) {
  const src = source || {}
  const profile = {
    id: src.id ?? null,
    name: src.name || '',
    phone: src.phone || '',
    role: src.role === 'doctor' ? 'doctor' : src.role === 'admin' ? 'admin' : ''
  }
  extraKeys.forEach((key) => {
    if (src[key] !== undefined && src[key] !== null) profile[key] = src[key]
  })
  return profile
}

async function handlePatientLogin() {
  const valid = await patientFormRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const data = await patientLogin({ phone: patientForm.phone, password: patientForm.password })
    store.setLogin({
      role: 'patient',
      token: data?.token,
      userInfo: pickProfile(data)
    })
    ElMessage.success(`欢迎回来，${data?.name || '患者'}`)
    router.replace(redirectAfterLogin('/patient/consult'))
  } catch (e) {
    /* 错误提示已由 request 拦截器统一处理 */
  } finally {
    loading.value = false
  }
}

async function handleEmployeeLogin() {
  const valid = await employeeFormRef.value?.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    const data = await employeeLogin({
      username: employeeForm.username,
      password: employeeForm.password
    })
    const token = data?.token
    // 登录返回体（EmployeeLoginVO）已带 role，直接复用；只有缺 role 时才补一次 /admin/employee/me
    let profile = pickProfile(data, ['username'])
    if (!profile.role) {
      try {
        const me = await employeeMe()
        const merged = pickProfile({ ...data, ...(me || {}) }, ['username'])
        if (merged.role || merged.id || merged.name) profile = merged
      } catch (e) {
        /* me 获取失败不影响进入后台，按管理员处理 */
      }
    }
    const role = profile.role === 'doctor' ? 'doctor' : 'admin'
    store.setLogin({ role, token, userInfo: profile })
    ElMessage.success(`欢迎回来，${profile.name || '管理员'}`)
    router.replace(redirectAfterLogin('/dashboard'))
  } catch (e) {
    /* ignore */
  } finally {
    loading.value = false
  }
}

async function handleRegister() {
  const valid = await registerFormRef.value?.validate().catch(() => false)
  if (!valid) return
  registering.value = true
  try {
    await patientRegister({ ...registerForm })
    ElMessage.success('注册成功，请登录')
    patientForm.phone = registerForm.phone
    registerVisible.value = false
    activeTab.value = 'patient'
  } catch (e) {
    /* ignore */
  } finally {
    registering.value = false
  }
}
</script>

<style lang="scss" scoped>
.login-page {
  min-height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 60px;
  padding: 40px;
  background: linear-gradient(135deg, #1f4e79 0%, #2f7cc0 55%, #5aa9e6 100%);
}

.intro {
  max-width: 460px;
  color: #fff;

  h1 {
    font-size: 32px;
    margin: 0 0 12px;
    letter-spacing: 1px;
  }

  .sub {
    font-size: 15px;
    opacity: 0.9;
    margin: 0 0 22px;
  }

  .points {
    padding-left: 18px;
    line-height: 2;
    font-size: 13px;
    opacity: 0.92;
  }
}

.panel {
  width: 400px;
  background: #fff;
  border-radius: 12px;
  padding: 24px 26px 18px;
  box-shadow: 0 12px 32px rgba(0, 0, 0, 0.18);

  .submit {
    width: 100%;
    margin-top: 6px;
  }

  .extra {
    margin-top: 12px;
    text-align: center;
  }
}

@media (max-width: 900px) {
  .login-page {
    flex-direction: column;
    gap: 24px;
  }

  .intro {
    text-align: center;
  }
}
</style>
