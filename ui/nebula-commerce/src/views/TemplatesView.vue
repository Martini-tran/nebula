<template>
  <div class="space-y-6">
    <!-- 爆款公式库 -->
    <div>
      <div class="text-sm font-semibold text-slate-800 mb-3">内置爆款带货剧本公式（4 套）</div>
      <div class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-4">
        <el-card v-for="f in formulas" :key="f.code" shadow="hover" class="border border-slate-200">
          <div class="flex items-center justify-between">
            <span class="font-semibold text-sm text-slate-900">{{ f.name }}</span>
            <el-tag size="small">{{ f.targetDurationSec }}s</el-tag>
          </div>
          <div class="mt-2 text-xs text-slate-500 leading-relaxed">{{ f.description }}</div>
          <div class="mt-3 flex items-center gap-2 text-xs">
            <el-tag size="small" type="info">{{ f.style }}</el-tag>
            <el-tag size="small" type="success">{{ f.aspectRatio }}</el-tag>
          </div>
        </el-card>
      </div>
    </div>

    <!-- 提示词模板工坊 -->
    <div>
      <div class="flex items-center justify-between mb-3">
        <div class="text-sm font-semibold text-slate-800">电商专属提示词模板（ecom.*）</div>
        <el-select v-model="stageFilter" placeholder="按制作阶段筛选" clearable size="small" style="width: 180px" @change="loadPrompts">
          <el-option label="商品 Brief 提炼" value="brief" />
          <el-option label="爆款拆镜脚本" value="script" />
          <el-option label="广告法合规审校" value="compliance" />
          <el-option label="商品棚拍/换景" value="product_scene" />
          <el-option label="达人 UGC 首帧" value="keyframe" />
          <el-option label="图生视频运镜" value="video" />
          <el-option label="高点击封面" value="cover" />
        </el-select>
      </div>

      <div class="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <el-card v-for="p in prompts" :key="p.promptCode" shadow="never" class="border border-slate-200">
          <div class="flex items-center justify-between mb-2">
            <div>
              <div class="font-semibold text-sm text-slate-900">{{ p.name }}</div>
              <div class="text-xs text-slate-400 font-mono mt-0.5">{{ p.promptCode }} · v{{ p.activeVersion }}</div>
            </div>
            <el-button size="small" type="primary" plain @click="openRenderer(p)">变量渲染试用</el-button>
          </div>
          <pre class="text-xs bg-slate-50 p-3 rounded border border-slate-100 whitespace-pre-wrap text-slate-700 max-h-40 overflow-y-auto">{{ p.content }}</pre>
          <div v-if="p.negativePrompt" class="mt-2 text-xs text-rose-600">
            <span class="font-medium">推荐负向词：</span>{{ p.negativePrompt }}
          </div>
        </el-card>
      </div>
    </div>

    <!-- 在线变量渲染弹窗 -->
    <el-dialog v-model="renderVisible" :title="`渲染模板 · ${activePrompt?.name || ''}`" width="680px">
      <div v-if="activePrompt" class="space-y-4">
        <el-form label-width="140px" size="small">
          <el-form-item v-for="v in parsedVars" :key="v.name" :label="v.name">
            <el-input v-model="varValues[v.name]" :placeholder="v.description || v.name" />
          </el-form-item>
        </el-form>
        <div class="flex justify-end">
          <el-button type="primary" @click="doRender">生成最终提示词</el-button>
        </div>
        <div v-if="renderedText" class="space-y-2">
          <div class="text-xs font-semibold text-slate-700">渲染结果</div>
          <el-input v-model="renderedText" type="textarea" :rows="6" readonly />
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { commerceApi, type EcomFormulaTemplate, type EcomPromptTemplate } from '../api/commerce'

interface VarSpec {
  name: string
  description?: string
}

const formulas = ref<EcomFormulaTemplate[]>([])
const prompts = ref<EcomPromptTemplate[]>([])
const stageFilter = ref('')

const renderVisible = ref(false)
const activePrompt = ref<EcomPromptTemplate | null>(null)
const parsedVars = ref<VarSpec[]>([])
const varValues = reactive<Record<string, string>>({})
const renderedText = ref('')

async function loadPrompts() {
  prompts.value = await commerceApi.listPrompts({ stage: stageFilter.value || undefined })
}

function openRenderer(p: EcomPromptTemplate) {
  activePrompt.value = p
  renderedText.value = ''
  Object.keys(varValues).forEach((k) => delete varValues[k])
  try {
    parsedVars.value = p.variables ? (JSON.parse(p.variables) as VarSpec[]) : []
  } catch {
    parsedVars.value = []
  }
  parsedVars.value.forEach((v) => {
    varValues[v.name] = ''
  })
  renderVisible.value = true
}

async function doRender() {
  if (!activePrompt.value) return
  const res = await commerceApi.renderPrompt({
    promptCode: activePrompt.value.promptCode,
    variables: { ...varValues },
  })
  renderedText.value = res.renderedPrompt
  ElMessage.success('模板渲染完成')
}

onMounted(async () => {
  try {
    const [f, p] = await Promise.all([commerceApi.listFormulas(), commerceApi.listPrompts()])
    formulas.value = f
    prompts.value = p
  } catch (err: unknown) {
    ElMessage.warning(err instanceof Error ? err.message : '加载模板失败')
  }
})
</script>
