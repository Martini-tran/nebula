<template>
  <div class="space-y-5">
    <div v-if="bridge" class="flex items-center justify-between bg-white border border-slate-200 rounded-lg px-4 py-3">
      <div class="text-sm font-semibold text-slate-800">Nebula Studio 多工作区协同</div>
      <div class="flex items-center gap-2">
        <el-button size="small" plain @click="bridge.workspace.switchTo('scribe')">切换到小说短剧工坊</el-button>
        <el-button size="small" type="primary" plain @click="bridge.workspace.openWindow('scribe')">新窗口打开小说短剧工坊</el-button>
      </div>
    </div>

    <!-- 运行环境体检栏 -->
    <el-alert
      v-if="!bridge"
      type="warning"
      show-icon
      :closable="false"
      title="当前处于普通浏览器模式。请通过 desktop/nebula-studio 桌面客户端打开，以启用本地 ffmpeg 合成、Python/ComfyUI 调度与多账号隔离窗口。"
    />

    <div class="grid grid-cols-1 md:grid-cols-4 gap-4">
      <el-card shadow="never" class="border border-slate-200">
        <div class="text-xs text-slate-500">运行形态</div>
        <div class="mt-1 font-semibold text-slate-900">
          {{ envInfo ? `Electron ${envInfo.electronVersion}` : 'Web 浏览器模式' }}
        </div>
      </el-card>
      <el-card shadow="never" class="border border-slate-200">
        <div class="text-xs text-slate-500">本地 FFmpeg</div>
        <div class="mt-1 flex items-center gap-2">
          <el-tag :type="envInfo?.ffmpegAvailable ? 'success' : 'info'" size="small">
            {{ envInfo?.ffmpegAvailable ? '已就绪' : '未探测' }}
          </el-tag>
        </div>
      </el-card>
      <el-card shadow="never" class="border border-slate-200">
        <div class="text-xs text-slate-500">NVIDIA 硬编 / AI 算力</div>
        <div class="mt-1 font-medium text-sm text-slate-800 truncate">
          {{ envInfo?.hasNvidiaGpu ? envInfo.gpuName : 'CPU 回退模式' }}
        </div>
      </el-card>
      <el-card shadow="never" class="border border-slate-200">
        <div class="text-xs text-slate-500">本地流媒体预览服务</div>
        <div class="mt-1 font-mono text-sm text-slate-700">
          {{ envInfo?.streamPort ? `127.0.0.1:${envInfo.streamPort}` : '未启动' }}
        </div>
      </el-card>
    </div>

    <el-tabs v-model="activeTab" type="border-card">
      <!-- 1. FFmpeg 合成器 -->
      <el-tab-pane label="FFmpeg 成片合成" name="ffmpeg">
        <div class="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <el-form :model="composeForm" label-width="110px" size="small">
            <el-form-item label="分镜素材文件">
              <div class="w-full space-y-2">
                <el-button :disabled="!bridge" @click="pickInputFiles">选择本地图片/视频分镜</el-button>
                <div v-if="composeForm.inputFiles.length > 0" class="text-xs text-slate-600 space-y-1">
                  <div v-for="(f, idx) in composeForm.inputFiles" :key="f" class="truncate">
                    {{ idx + 1 }}. {{ f }}
                  </div>
                </div>
              </div>
            </el-form-item>
            <el-form-item label="输出成片路径">
              <el-input v-model="composeForm.outputPath" placeholder="例如：D:/output/ecom_final_01.mp4" />
            </el-form-item>
            <el-form-item label="画幅比例">
              <el-radio-group v-model="composeForm.aspectRatio">
                <el-radio value="9:16">9:16 竖屏 (1080×1920)</el-radio>
                <el-radio value="16:9">16:9 横屏 (1920×1080)</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="口播/BGM 音频">
              <el-input v-model="composeForm.audioPath" placeholder="可选：本地 .mp3 / .wav 路径" />
            </el-form-item>
            <el-form-item label="SRT 字幕文件">
              <el-input v-model="composeForm.subtitlePath" placeholder="可选：本地 .srt 字幕路径" />
            </el-form-item>
            <el-form-item label="GPU 硬件加速">
              <el-switch v-model="composeForm.useGpuEncode" active-text="优先 h264_nvenc" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :disabled="!bridge" @click="submitCompose">
                加入 GPU 队列合成成片
              </el-button>
            </el-form-item>
          </el-form>

          <div class="border border-slate-200 rounded-lg p-4 bg-slate-50 flex flex-col items-center justify-center min-h-[300px]">
            <video
              v-if="previewStreamUrl"
              :src="previewStreamUrl"
              controls
              class="max-h-[360px] rounded shadow"
            />
            <div v-else class="text-xs text-slate-400">
              合成完成后，点击下方任务列表的「本地流预览」即可无内存压力播放大视频
            </div>
          </div>
        </div>
      </el-tab-pane>

      <!-- 2. 本地 AI 推理与脚本 -->
      <el-tab-pane label="ComfyUI 与本地脚本" name="ai">
        <div class="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <div class="space-y-3">
            <div class="text-sm font-semibold text-slate-800">本机 ComfyUI 连通性</div>
            <div class="flex gap-2">
              <el-input v-model="comfyUrl" placeholder="http://127.0.0.1:8188" />
              <el-button type="primary" :disabled="!bridge" @click="probeComfy">探测服务</el-button>
            </div>
            <el-tag v-if="comfyStatus" :type="comfyStatus.online ? 'success' : 'danger'">
              {{ comfyStatus.online ? 'ComfyUI 在线' : `离线: ${comfyStatus.detail}` }}
            </el-tag>
          </div>

          <el-form :model="scriptForm" label-width="100px" size="small">
            <div class="text-sm font-semibold text-slate-800 mb-3">运行本地 Python 推理 / 抠图 / TTS 脚本</div>
            <el-form-item label="Python 路径">
              <el-input v-model="scriptForm.pythonPath" placeholder="默认 python（或填写 venv 路径）" />
            </el-form-item>
            <el-form-item label="脚本路径">
              <el-input v-model="scriptForm.scriptPath" placeholder="例如：D:/scripts/remove_bg.py" />
            </el-form-item>
            <el-form-item label="执行通道">
              <el-radio-group v-model="scriptForm.lane">
                <el-radio value="gpu">GPU 通道（并发=1 防爆显存）</el-radio>
                <el-radio value="io">IO 通道（并发=2）</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :disabled="!bridge" @click="runScript">提交到本地队列执行</el-button>
            </el-form-item>
          </el-form>
        </div>
      </el-tab-pane>

      <!-- 3. 多账号平台自动化隔离窗口 -->
      <el-tab-pane label="多账号隔离发布窗口" name="automation">
        <div class="space-y-4">
          <div class="flex flex-wrap items-center gap-3">
            <el-input v-model="accountForm.accountId" placeholder="账号唯一ID（如 shop_01）" style="width: 180px" />
            <el-input v-model="accountForm.accountName" placeholder="店铺/达人备注名" style="width: 180px" />
            <el-select v-model="accountForm.platform" style="width: 160px">
              <el-option label="抖音创作者中心" value="douyin" />
              <el-option label="小红书创作者中心" value="xiaohongshu" />
              <el-option label="微信视频号助手" value="wechat_channels" />
              <el-option label="TikTok Shop" value="tiktok" />
            </el-select>
            <el-input v-model="accountForm.proxyRules" placeholder="可选代理（如 http://127.0.0.1:7890）" style="width: 240px" />
            <el-button type="primary" :disabled="!bridge" @click="openAccountWindow">
              打开独立隔离登录窗口
            </el-button>
          </div>

          <el-table :data="accounts" border size="small">
            <el-table-column prop="accountName" label="账号名称" width="180" />
            <el-table-column prop="platform" label="平台" width="140" />
            <el-table-column prop="partition" label="独立 Cookie 隔离分区" min-width="220" />
            <el-table-column label="窗口状态" width="110">
              <template #default="{ row }">
                <el-tag size="small" :type="row.isOpen ? 'success' : 'info'">
                  {{ row.isOpen ? '已打开' : '已关闭' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 双通道本地任务队列与实时日志 -->
    <div class="grid grid-cols-1 lg:grid-cols-12 gap-4">
      <el-card shadow="never" class="lg:col-span-7 border border-slate-200">
        <template #header>
          <div class="font-semibold text-sm text-slate-800">本地双通道任务队列</div>
        </template>
        <el-table :data="jobs" size="small" border>
          <el-table-column prop="name" label="任务名称" min-width="180" show-overflow-tooltip />
          <el-table-column prop="lane" label="通道" width="70" />
          <el-table-column label="进度" width="120">
            <template #default="{ row }">
              <el-progress :percentage="row.progress" :status="row.status === 'failed' ? 'exception' : row.status === 'completed' ? 'success' : undefined" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="150">
            <template #default="{ row }">
              <el-button v-if="row.outputPath" link type="primary" size="small" @click="previewFile(row.outputPath)">
                本地流预览
              </el-button>
              <el-button v-if="row.outputPath" link type="primary" size="small" @click="openFolder(row.outputPath)">
                定位文件
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card shadow="never" class="lg:col-span-5 border border-slate-200">
        <template #header>
          <div class="font-semibold text-sm text-slate-800">实时执行日志</div>
        </template>
        <div class="bg-slate-900 text-slate-100 font-mono text-xs p-3 rounded h-56 overflow-y-auto space-y-1">
          <div v-if="logs.length === 0" class="text-slate-400">等待本地任务输出...</div>
          <div v-for="(log, idx) in logs" :key="idx" :class="log.level === 'error' ? 'text-rose-400' : log.level === 'warn' ? 'text-amber-300' : 'text-emerald-300'">
            [{{ log.timestamp.slice(11, 19) }}] {{ log.message }}
          </div>
        </div>
      </el-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getDesktopBridge,
  type AccountSessionSummary,
  type DesktopEnvInfo,
  type DesktopJob,
  type DesktopJobLog,
  type TaskLane,
} from '../utils/desktopBridge'

const bridge = getDesktopBridge()
const activeTab = ref('ffmpeg')
const envInfo = ref<DesktopEnvInfo | null>(null)
const jobs = ref<DesktopJob[]>([])
const logs = ref<DesktopJobLog[]>([])
const previewStreamUrl = ref('')

const composeForm = reactive({
  inputFiles: [] as string[],
  outputPath: 'D:/output/nebula_ecom_01.mp4',
  aspectRatio: '9:16' as '9:16' | '16:9',
  audioPath: '',
  subtitlePath: '',
  useGpuEncode: true,
})

const comfyUrl = ref('http://127.0.0.1:8188')
const comfyStatus = ref<{ online: boolean; detail?: string } | null>(null)

const scriptForm = reactive({
  pythonPath: 'python',
  scriptPath: '',
  lane: 'gpu' as TaskLane,
})

const accountForm = reactive({
  accountId: 'shop_01',
  accountName: '主推旗舰店',
  platform: 'douyin' as 'douyin' | 'xiaohongshu' | 'wechat_channels' | 'tiktok',
  proxyRules: '',
})
const accounts = ref<AccountSessionSummary[]>([])

let unsubUpdate: (() => void) | null = null
let unsubLog: (() => void) | null = null

async function pickInputFiles() {
  if (!bridge) return
  const files = await bridge.fs.selectFiles()
  if (files.length > 0) {
    composeForm.inputFiles = files
  }
}

async function submitCompose() {
  if (!bridge) return
  if (composeForm.inputFiles.length === 0) {
    ElMessage.warning('请先选择本地图片或视频分镜文件')
    return
  }
  await bridge.media.composeVideo({ ...composeForm })
  ElMessage.success('已加入本地 GPU 队列开始合成')
}

async function previewFile(filePath: string) {
  if (!bridge) return
  previewStreamUrl.value = await bridge.media.getStreamUrl(filePath)
}

async function openFolder(filePath: string) {
  if (!bridge) return
  await bridge.fs.openInExplorer(filePath)
}

async function probeComfy() {
  if (!bridge) return
  comfyStatus.value = await bridge.ai.checkComfyUi(comfyUrl.value)
}

async function runScript() {
  if (!bridge) return
  if (!scriptForm.scriptPath.trim()) {
    ElMessage.warning('请填写本地 Python 脚本路径')
    return
  }
  await bridge.ai.runPythonScript({ ...scriptForm })
  ElMessage.success('脚本已加入本地执行队列')
}

async function openAccountWindow() {
  if (!bridge) return
  if (!accountForm.accountId.trim()) {
    ElMessage.warning('请填写账号唯一 ID')
    return
  }
  await bridge.automation.openAccountWindow({ ...accountForm })
  accounts.value = await bridge.automation.listAccounts()
  ElMessage.success('已打开独立 Cookie 隔离窗口')
}

onMounted(async () => {
  if (!bridge) return
  envInfo.value = await bridge.env.getInfo()
  jobs.value = await bridge.queue.listJobs()
  accounts.value = await bridge.automation.listAccounts()

  unsubUpdate = bridge.queue.onJobUpdate((job) => {
    const idx = jobs.value.findIndex((j) => j.id === job.id)
    if (idx >= 0) {
      jobs.value[idx] = job
    } else {
      jobs.value.unshift(job)
    }
  })

  unsubLog = bridge.queue.onJobLog((entry) => {
    logs.value.push(entry)
    if (logs.value.length > 200) {
      logs.value.shift()
    }
  })
})

onUnmounted(() => {
  unsubUpdate?.()
  unsubLog?.()
})
</script>
