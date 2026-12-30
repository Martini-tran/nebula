<template>
  <div class="max-w-4xl space-y-4">
    <el-card shadow="never" class="border border-slate-200">
      <template #header>
        <div class="font-semibold text-slate-800">广告法与平台违禁词实时检测</div>
      </template>

      <div class="flex flex-wrap items-center gap-3 mb-3">
        <el-select v-model="platform" style="width: 160px">
          <el-option label="抖音电商" value="douyin" />
          <el-option label="小红书" value="xiaohongshu" />
          <el-option label="微信视频号" value="wechat_channels" />
          <el-option label="TikTok Shop" value="tiktok" />
        </el-select>
        <el-select v-model="category" style="width: 160px">
          <el-option label="通用类目" value="general" />
          <el-option label="美妆护肤" value="beauty" />
          <el-option label="食品饮料" value="food" />
          <el-option label="3C 数码" value="digital_3c" />
        </el-select>
        <el-button type="primary" :loading="checking" @click="runCheck">开始合规体检</el-button>
      </div>

      <el-input
        v-model="scriptText"
        type="textarea"
        :rows="6"
        placeholder="粘贴你的带货口播脚本、商品卖点或标题花字，例如：今天全网最低价，七天美白，绝对是第一好用的精华..."
      />
    </el-card>

    <el-card v-if="result" shadow="never" class="border border-slate-200">
      <div class="flex items-center justify-between mb-3">
        <div class="flex items-center gap-2">
          <el-tag :type="result.passed ? 'success' : 'danger'" effect="dark">
            {{ result.passed ? '合规通过' : '存在阻断项，禁止直接投放' }}
          </el-tag>
          <span class="text-xs text-slate-500">阻断 {{ result.blockCount }} 项 · 风险提示 {{ result.warnCount }} 项</span>
        </div>
      </div>

      <el-table v-if="result.issues.length > 0" :data="result.issues" border size="small">
        <el-table-column prop="pattern" label="命中词" width="130" />
        <el-table-column label="级别" width="90">
          <template #default="{ row }">
            <el-tag size="small" :type="row.severity === 'block' ? 'danger' : 'warning'">
              {{ row.severity === 'block' ? '阻断' : '提示' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="风险说明" min-width="200" />
        <el-table-column prop="safeAlternative" label="合规替代话术" min-width="200" />
        <el-table-column label="操作" width="110">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="replaceWord(row.pattern, row.safeAlternative)">
              一键替换
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { commerceApi, type ComplianceCheckResult } from '../api/commerce'

const platform = ref('douyin')
const category = ref('beauty')
const scriptText = ref('姐妹们看过来！今天直播间全网最低价，坚持用七天美白，绝对是今年最好用的精华液！')
const checking = ref(false)
const result = ref<ComplianceCheckResult | null>(null)

async function runCheck() {
  if (!scriptText.value.trim()) {
    ElMessage.warning('请先输入待检测文案')
    return
  }
  checking.value = true
  try {
    result.value = await commerceApi.checkComplianceText({
      text: scriptText.value,
      platform: platform.value,
      category: category.value,
    })
  } catch (err: unknown) {
    ElMessage.error(err instanceof Error ? err.message : '合规检测失败')
  } finally {
    checking.value = false
  }
}

function replaceWord(pattern: string, alternative?: string) {
  if (!alternative) return
  const firstCandidate = alternative.split('/')[0]?.trim() || alternative
  scriptText.value = scriptText.value.replaceAll(pattern, firstCandidate)
  ElMessage.success(`已将「${pattern}」替换为「${firstCandidate}」`)
}
</script>
