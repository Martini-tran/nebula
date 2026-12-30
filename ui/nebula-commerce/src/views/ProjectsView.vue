<template>
  <div class="grid grid-cols-12 gap-5">
    <!-- 左侧项目列表 -->
    <el-card shadow="never" class="col-span-12 lg:col-span-4 border border-slate-200">
      <template #header>
        <div class="flex items-center justify-between">
          <span class="font-semibold text-slate-800">带货视频项目</span>
          <el-button type="primary" size="small" @click="createVisible = true">新建项目</el-button>
        </div>
      </template>

      <div v-if="projects.length === 0" class="py-8 text-center text-sm text-slate-400">
        暂无带货项目，先点击右上角「新建项目」
      </div>

      <div class="space-y-2">
        <div
          v-for="p in projects"
          :key="String(p.id)"
          class="p-3 rounded-lg border cursor-pointer transition"
          :class="activeProject?.id === p.id ? 'border-blue-500 bg-blue-50/60' : 'border-slate-200 hover:bg-slate-50'"
          @click="selectProject(p)"
        >
          <div class="flex items-center justify-between">
            <span class="font-medium text-sm text-slate-800">{{ p.title }}</span>
            <el-tag size="small" :type="complianceTagType(p.complianceStatus)">
              {{ p.complianceStatus || 'unchecked' }}
            </el-tag>
          </div>
          <div class="mt-1.5 flex items-center gap-2 text-xs text-slate-500">
            <span>{{ p.platform }}</span>
            <span>·</span>
            <span>{{ p.aspectRatio || '9:16' }}</span>
            <span>·</span>
            <span>{{ p.formulaCode || '未套用公式' }}</span>
          </div>
        </div>
      </div>
    </el-card>

    <!-- 右侧分镜工作台 -->
    <el-card shadow="never" class="col-span-12 lg:col-span-8 border border-slate-200">
      <template #header>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <div>
            <span class="font-semibold text-slate-800">
              {{ activeProject ? activeProject.title : '请选择左侧带货项目' }}
            </span>
          </div>
          <div v-if="activeProject" class="flex flex-wrap items-center gap-2">
            <el-select v-model="selectedFormulaCode" size="small" style="width: 210px">
              <el-option
                v-for="f in formulas"
                :key="f.code"
                :label="`${f.name} (${f.targetDurationSec}s)`"
                :value="f.code"
              />
            </el-select>
            <el-button size="small" type="primary" :loading="applying" @click="applyFormula">
              一键套用公式拆镜
            </el-button>
            <el-button size="small" type="warning" plain @click="runComplianceCheck">
              广告法合规扫描
            </el-button>
            <el-button size="small" type="success" :loading="savingShots" @click="saveAllShots">
              保存分镜
            </el-button>
            <el-switch v-model="showSafeZone" active-text="安全区参考线" size="small" />
          </div>
        </div>
      </template>

      <div v-if="!activeProject" class="py-16 text-center text-sm text-slate-400">
        选择一个带货项目后，可一键按爆款公式拆镜、编辑首帧与 I2V 运镜提示词并执行广告法合规体检。
      </div>

      <div v-else class="space-y-4">
        <el-alert
          v-if="showSafeZone"
          type="info"
          :closable="false"
          title="9:16 抖音/小红书画面安全区规范：底部 22%（购物车与文案区）+ 右侧 15%（互动按钮区）严禁摆放商品核心主体或关键信息。"
        />

        <div v-if="shots.length === 0" class="py-12 text-center text-sm text-slate-400">
          当前项目暂无分镜，请选择上方爆款公式点击「一键套用公式拆镜」。
        </div>

        <el-card
          v-for="shot in shots"
          :key="shot.seqNo"
          shadow="never"
          class="border border-slate-200 bg-slate-50/40"
        >
          <div class="flex flex-wrap items-center justify-between gap-2 mb-3">
            <div class="flex items-center gap-2">
              <el-tag size="small" effect="dark">S{{ String(shot.seqNo).padStart(2, '0') }}</el-tag>
              <el-tag size="small" type="primary">{{ shot.shotRole }}</el-tag>
              <span class="text-xs text-slate-500">
                {{ shot.durationSec }}s · {{ shot.shotSize }} · {{ shot.cameraAngle }} · {{ shot.cameraMove }}
              </span>
            </div>
            <el-tag size="small" :type="shot.qcStatus === 'approved' ? 'success' : 'info'">
              {{ shot.qcStatus || 'pending' }}
            </el-tag>
          </div>

          <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
            <div>
              <div class="text-xs font-medium text-slate-600 mb-1">口播台词（自动校验广告法）</div>
              <el-input v-model="shot.voiceoverText" type="textarea" :rows="2" />
            </div>
            <div>
              <div class="text-xs font-medium text-slate-600 mb-1">建议花字 / 画面动作</div>
              <el-input v-model="shot.onScreenText" placeholder="后期花字（不烧录进AI底图）" class="mb-2" />
              <el-input v-model="shot.visualAction" type="textarea" :rows="1" placeholder="瞬时画面动作" />
            </div>
            <div>
              <div class="text-xs font-medium text-slate-600 mb-1">首帧生图提示词（商品锁形）</div>
              <el-input v-model="shot.imagePrompt" type="textarea" :rows="3" />
            </div>
            <div>
              <div class="text-xs font-medium text-slate-600 mb-1">图生视频运镜提示词（动静分离）</div>
              <el-input v-model="shot.videoPrompt" type="textarea" :rows="3" />
            </div>
          </div>
        </el-card>
      </div>
    </el-card>

    <!-- 新建项目弹窗 -->
    <el-dialog v-model="createVisible" title="新建电商带货项目" width="520px">
      <el-form :model="projectForm" label-width="100px">
        <el-form-item label="项目标题" required>
          <el-input v-model="projectForm.title" placeholder="例如：618 修护精华 PAS 种草测流 01" />
        </el-form-item>
        <el-form-item label="主推商品" required>
          <el-select v-model="projectForm.productId" placeholder="选择已建档商品" class="w-full">
            <el-option v-for="prod in products" :key="String(prod.id)" :label="prod.name" :value="prod.id!" />
          </el-select>
        </el-form-item>
        <el-form-item label="投放平台">
          <el-select v-model="projectForm.platform" class="w-full">
            <el-option label="抖音电商" value="douyin" />
            <el-option label="小红书买手" value="xiaohongshu" />
            <el-option label="微信视频号" value="wechat_channels" />
            <el-option label="TikTok Shop" value="tiktok" />
          </el-select>
        </el-form-item>
        <el-form-item label="视觉风格">
          <el-select v-model="projectForm.style" class="w-full">
            <el-option label="UGC 素人口播实测" value="ecom_ugc" />
            <el-option label="棚拍微距质感" value="ecom_studio" />
            <el-option label="3 秒解压开箱" value="ecom_unboxing" />
            <el-option label="TVC 高质感商业大片" value="ecom_tvc" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" @click="createProject">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  commerceApi,
  type EcomFormulaTemplate,
  type EcomProduct,
  type EcomProject,
  type EcomStoryboardShot,
} from '../api/commerce'

const projects = ref<EcomProject[]>([])
const products = ref<EcomProduct[]>([])
const formulas = ref<EcomFormulaTemplate[]>([])
const activeProject = ref<EcomProject | null>(null)
const shots = ref<EcomStoryboardShot[]>([])
const selectedFormulaCode = ref('FORMULA_PAS_SEEDING')
const showSafeZone = ref(true)
const applying = ref(false)
const savingShots = ref(false)

const createVisible = ref(false)
const projectForm = reactive<EcomProject>({
  productId: '',
  title: '',
  platform: 'douyin',
  aspectRatio: '9:16',
  style: 'ecom_ugc',
})

function complianceTagType(status?: string) {
  if (status === 'passed') return 'success'
  if (status === 'blocked') return 'danger'
  if (status === 'warning') return 'warning'
  return 'info'
}

async function bootstrap() {
  try {
    const [projList, prodList, formulaList] = await Promise.all([
      commerceApi.listProjects(),
      commerceApi.listProducts(),
      commerceApi.listFormulas(),
    ])
    projects.value = projList
    products.value = prodList
    formulas.value = formulaList
    if (formulaList.length > 0 && formulaList[0]) {
      selectedFormulaCode.value = formulaList[0].code
    }
    if (projList.length > 0 && projList[0]) {
      await selectProject(projList[0])
    }
  } catch (err: unknown) {
    ElMessage.warning(err instanceof Error ? err.message : '初始化加载失败（请确认已登录）')
  }
}

async function selectProject(p: EcomProject) {
  activeProject.value = p
  if (p.formulaCode) {
    selectedFormulaCode.value = p.formulaCode
  }
  if (p.id) {
    shots.value = await commerceApi.listShots(p.id)
  }
}

async function createProject() {
  if (!projectForm.title.trim() || !projectForm.productId) {
    ElMessage.warning('请填写项目标题并选择主推商品')
    return
  }
  const created = await commerceApi.createProject({ ...projectForm })
  createVisible.value = false
  projects.value.unshift(created)
  await selectProject(created)
  ElMessage.success('项目创建成功')
}

async function applyFormula() {
  if (!activeProject.value?.id) return
  applying.value = true
  try {
    shots.value = await commerceApi.applyFormula(activeProject.value.id, {
      formulaCode: selectedFormulaCode.value,
      overwrite: true,
    })
    activeProject.value.formulaCode = selectedFormulaCode.value
    ElMessage.success(`已按公式生成 ${shots.value.length} 个带货分镜`)
  } finally {
    applying.value = false
  }
}

async function saveAllShots() {
  if (!activeProject.value?.id) return
  savingShots.value = true
  try {
    shots.value = await commerceApi.saveShots(activeProject.value.id, shots.value)
    ElMessage.success('分镜脚本已保存')
  } finally {
    savingShots.value = false
  }
}

async function runComplianceCheck() {
  if (!activeProject.value?.id) return
  const res = await commerceApi.checkProjectCompliance(activeProject.value.id)
  activeProject.value.complianceStatus = res.status
  if (res.passed) {
    ElMessage.success(`合规扫描通过（警告 ${res.warnCount} 项）`)
  } else {
    ElMessage.error(`命中 ${res.blockCount} 项广告法阻断违禁词，请修改后再投流！`)
  }
}

onMounted(bootstrap)
</script>
