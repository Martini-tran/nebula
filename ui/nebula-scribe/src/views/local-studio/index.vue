<template>
  <div class="p-6 max-w-6xl mx-auto space-y-5">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h1 class="text-xl font-bold text-slate-900">小说与短剧 · 桌面本地工作站</h1>
        <p class="text-xs text-slate-500 mt-1">
          本地 FFmpeg 整集短剧合成、ComfyUI 锁脸定妆/推理脚本、多平台短剧发行隔离窗口
        </p>
      </div>
      <div v-if="bridge" class="flex items-center gap-2">
        <el-button size="small" plain @click="switchToCommerce">切换到电商带货工坊</el-button>
        <el-button size="small" type="primary" plain @click="openCommerceWindow">新窗口打开电商工坊</el-button>
      </div>
    </div>

    <el-alert
      v-if="!bridge"
      type="warning"
      show-icon
      :closable="false"
      title="当前处于普通 Web 浏览器模式。请通过 desktop/nebula-studio 桌面客户端打开（npm run dev:scribe），以启用整集 FFmpeg 本地合成、ComfyUI/TTS 调度与短剧多平台发行窗口。"
    />

    <div class="grid grid-cols-1 md:grid-cols-5 gap-4">
      <el-card shadow="never">
        <div class="text-xs text-slate-500">运行形态</div>
        <div class="mt-1 font-semibold text-slate-900">
          {{ envInfo ? `Electron ${envInfo.electronVersion}` : 'Web 浏览器模式' }}
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-slate-500">本地 FFmpeg</div>
        <div class="mt-1">
          <el-tag :type="envInfo?.ffmpegAvailable ? 'success' : 'info'" size="small">
            {{ envInfo?.ffmpegAvailable ? '已就绪' : '未探测' }}
          </el-tag>
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-slate-500">本地 Blender 3D</div>
        <div class="mt-1 flex items-center gap-1.5">
          <el-tag :type="envInfo?.blenderAvailable ? 'success' : 'info'" size="small">
            {{ envInfo?.blenderAvailable ? (envInfo.blenderVersion || '已就绪') : '未探测' }}
          </el-tag>
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-slate-500">NVIDIA GPU / NVENC</div>
        <div class="mt-1 font-medium text-sm text-slate-800 truncate">
          {{ envInfo?.hasNvidiaGpu ? envInfo.gpuName : 'CPU 回退模式' }}
        </div>
      </el-card>
      <el-card shadow="never">
        <div class="text-xs text-slate-500">本地 Range 流预览</div>
        <div class="mt-1 font-mono text-sm text-slate-700">
          {{ envInfo?.streamPort ? `127.0.0.1:${envInfo.streamPort}` : '未启动' }}
        </div>
      </el-card>
    </div>

    <el-tabs v-model="activeTab" type="border-card">
      <el-tab-pane label="整集短剧 FFmpeg 合成" name="ffmpeg">
        <div class="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <el-form :model="composeForm" label-width="110px" size="small">
            <el-form-item label="分镜切片素材">
              <div class="w-full space-y-2">
                <el-button :disabled="!bridge" @click="pickInputFiles">选择本集分镜视频/首帧文件</el-button>
                <div v-if="composeForm.inputFiles.length > 0" class="text-xs text-slate-600 space-y-1 max-h-32 overflow-y-auto">
                  <div v-for="(f, idx) in composeForm.inputFiles" :key="f" class="truncate">
                    S{{ String(idx + 1).padStart(2, '0') }}. {{ f }}
                  </div>
                </div>
              </div>
            </el-form-item>
            <el-form-item label="单集输出路径">
              <el-input v-model="composeForm.outputPath" placeholder="例如：D:/output/drama_ep01_final.mp4" />
            </el-form-item>
            <el-form-item label="短剧画幅">
              <el-radio-group v-model="composeForm.aspectRatio">
                <el-radio value="9:16">9:16 竖屏微短剧 (1080×1920)</el-radio>
                <el-radio value="16:9">16:9 横屏漫剧/解说 (1920×1080)</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="单集配音/BGM">
              <el-input v-model="composeForm.audioPath" placeholder="可选：本集配音混音 .mp3 / .wav" />
            </el-form-item>
            <el-form-item label="对白 SRT 字幕">
              <el-input v-model="composeForm.subtitlePath" placeholder="可选：本集 .srt 字幕文件" />
            </el-form-item>
            <el-form-item label="GPU 硬件加速">
              <el-switch v-model="composeForm.useGpuEncode" active-text="优先 h264_nvenc" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :disabled="!bridge" @click="submitCompose">
                加入 GPU 队列合成单集成片
              </el-button>
            </el-form-item>
          </el-form>

          <div class="border border-slate-200 rounded-lg p-4 bg-slate-50 flex flex-col items-center justify-center min-h-[300px]">
            <video v-if="previewStreamUrl" :src="previewStreamUrl" controls class="max-h-[360px] rounded shadow" />
            <div v-else class="text-xs text-slate-400">
              整集渲染完成后，点击下方队列中的「本地流预览」即可流畅审片
            </div>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="Blender 3D 无头渲染" name="blender">
        <div class="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <el-form :model="blenderForm" label-width="110px" size="small">
            <el-form-item label="Blender 路径">
              <div class="flex gap-2 w-full">
                <el-input v-model="blenderForm.blenderPath" placeholder="留空自动探测本机 Blender 4.x" />
                <el-button :disabled="!bridge?.blender" @click="probeBlender">探测</el-button>
              </div>
            </el-form-item>
            <el-form-item label="本地 .blend">
              <div class="flex gap-2 w-full">
                <el-input v-model="blenderForm.blendFilePath" placeholder="选择本地 .blend 场景文件" />
                <el-button :disabled="!bridge" @click="pickBlendFile">选择</el-button>
              </div>
            </el-form-item>
            <el-form-item label="出片路线">
              <el-radio-group v-model="blenderForm.mode">
                <el-radio value="previs_depth">灰模预演 + Depth 三件套</el-radio>
                <el-radio value="eevee_next">Eevee Next 直出</el-radio>
                <el-radio value="cycles">Cycles 光追直出</el-radio>
              </el-radio-group>
            </el-form-item>
            <el-form-item label="画幅与帧率">
              <div class="flex gap-2 w-full">
                <el-select v-model="blenderForm.aspectRatio" style="width: 130px">
                  <el-option label="9:16 竖屏" value="9:16" />
                  <el-option label="16:9 横屏" value="16:9" />
                  <el-option label="1:1 方形" value="1:1" />
                </el-select>
                <el-input-number v-model="blenderForm.fps" :min="8" :max="60" style="width: 110px" />
                <el-input v-model="blenderForm.shotNo" placeholder="镜号 S01" style="width: 100px" />
              </div>
            </el-form-item>
            <el-form-item label="输出目录">
              <div class="flex gap-2 w-full">
                <el-input v-model="blenderForm.outputDir" placeholder="留空默认 .blend 同级 nebula_exports" />
                <el-button :disabled="!bridge" @click="pickBlenderOutputDir">目录</el-button>
              </div>
            </el-form-item>
            <el-form-item>
              <div class="flex flex-wrap gap-2">
                <el-button type="primary" :disabled="!bridge?.blender" @click="submitBlenderRender">
                  加入 GPU 队列无头渲染
                </el-button>
                <el-button plain @click="router.push('/studio3d/renders')">
                  前往 3D 渲染出片页（云端自动回传）
                </el-button>
              </div>
            </el-form-item>
          </el-form>

          <div class="border border-slate-200 rounded-lg p-4 bg-slate-50 space-y-2 text-xs text-slate-600">
            <div class="text-sm font-semibold text-slate-800">本机 Blender 探测状态</div>
            <div>
              状态：
              <el-tag :type="blenderProbeStatus?.available ? 'success' : 'info'" size="small">
                {{ blenderProbeStatus?.available ? (blenderProbeStatus.version || '已就绪') : '未探测到' }}
              </el-tag>
            </div>
            <div class="font-mono break-all">执行路径：{{ blenderProbeStatus?.blenderPath || '等待探测' }}</div>
            <div class="font-mono break-all">导出脚本：{{ blenderProbeStatus?.scriptPath || '未发现 export_nebula_previs.py' }}</div>
            <p class="pt-2 text-slate-500 leading-relaxed">
              建议优先在「3D 制片工坊 → 3D 渲染出片」页面点击「本机一键渲染」，可自动关联作品与镜头帧区间，并在渲染完成后自动上传至 MinIO 与回写分镜抽卡池。
            </p>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="ComfyUI 定妆与本地 TTS/推理" name="ai">
        <div class="grid grid-cols-1 lg:grid-cols-2 gap-6">
          <div class="space-y-3">
            <div class="text-sm font-semibold text-slate-800">本机 ComfyUI（锁脸定妆 / I2V）连通性</div>
            <div class="flex gap-2">
              <el-input v-model="comfyUrl" placeholder="http://127.0.0.1:8188" />
              <el-button type="primary" :disabled="!bridge" @click="probeComfy">探测服务</el-button>
            </div>
            <el-tag v-if="comfyStatus" :type="comfyStatus.online ? 'success' : 'danger'">
              {{ comfyStatus.online ? 'ComfyUI 在线' : `离线: ${comfyStatus.detail}` }}
            </el-tag>
          </div>

          <el-form :model="scriptForm" label-width="100px" size="small">
            <div class="text-sm font-semibold text-slate-800 mb-3">运行本地 Python 脚本（CosyVoice / Whisper / 批量生图）</div>
            <el-form-item label="Python 路径">
              <el-input v-model="scriptForm.pythonPath" placeholder="默认 python 或 venv 路径" />
            </el-form-item>
            <el-form-item label="脚本路径">
              <el-input v-model="scriptForm.scriptPath" placeholder="例如：D:/scripts/tts_batch.py" />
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

      <el-tab-pane label="短剧多平台发行隔离窗口" name="automation">
        <div class="space-y-4">
          <div class="flex flex-wrap items-center gap-3">
            <el-input v-model="accountForm.accountId" placeholder="矩阵号ID（如 drama_01）" style="width: 180px" />
            <el-input v-model="accountForm.accountName" placeholder="短剧发行账号备注" style="width: 180px" />
            <el-select v-model="accountForm.platform" style="width: 160px">
              <el-option label="抖音创作者中心" value="douyin" />
              <el-option label="快手创作者中心" value="kuaishou" />
              <el-option label="微信视频号助手" value="wechat_channels" />
              <el-option label="小红书创作者中心" value="xiaohongshu" />
              <el-option label="B站创作中心" value="bilibili" />
            </el-select>
            <el-input v-model="accountForm.proxyRules" placeholder="可选代理地址" style="width: 220px" />
            <el-button type="primary" :disabled="!bridge" @click="openAccountWindow">
              打开独立 Cookie 发行窗口
            </el-button>
          </div>

          <el-table :data="accounts" border size="small">
            <el-table-column prop="accountName" label="发行账号" width="180" />
            <el-table-column prop="platform" label="平台" width="140" />
            <el-table-column prop="partition" label="独立隔离分区" min-width="220" />
            <el-table-column label="状态" width="100">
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

    <div class="grid grid-cols-1 lg:grid-cols-12 gap-4">
      <el-card shadow="never" class="lg:col-span-7">
        <template #header>
          <div class="font-semibold text-sm text-slate-800">本地双通道任务队列（Scribe & Commerce 共享）</div>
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

      <el-card shadow="never" class="lg:col-span-5">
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
import { useRouter } from 'vue-router'
import {
  ElAlert,
  ElButton,
  ElCard,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElProgress,
  ElRadio,
  ElRadioGroup,
  ElSelect,
  ElSwitch,
  ElTable,
  ElTableColumn,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import {
  getDesktopBridge,
  type AccountSessionSummary,
  type BlenderProbeResult,
  type DesktopEnvInfo,
  type DesktopJob,
  type DesktopJobLog,
  type TaskLane,
} from '../../utils/desktopBridge'

const router = useRouter()
const bridge = getDesktopBridge()
const activeTab = ref('ffmpeg')
const envInfo = ref<DesktopEnvInfo | null>(null)
const jobs = ref<DesktopJob[]>([])
const logs = ref<DesktopJobLog[]>([])
const previewStreamUrl = ref('')

const composeForm = reactive({
  inputFiles: [] as string[],
  outputPath: 'D:/output/scribe_drama_ep01.mp4',
  aspectRatio: '9:16' as '9:16' | '16:9',
  audioPath: '',
  subtitlePath: '',
  useGpuEncode: true,
})

const comfyUrl = ref('http://127.0.0.1:8188')
const comfyStatus = ref<{ online: boolean; detail?: string } | null>(null)
const blenderProbeStatus = ref<BlenderProbeResult | null>(null)
const blenderForm = reactive({
  blenderPath: '',
  blendFilePath: '',
  mode: 'previs_depth' as 'previs_depth' | 'eevee_next' | 'cycles',
  aspectRatio: '9:16' as '9:16' | '16:9' | '1:1',
  fps: 16,
  shotNo: 'S01',
  outputDir: '',
})

const scriptForm = reactive({
  pythonPath: 'python',
  scriptPath: '',
  lane: 'gpu' as TaskLane,
})

const accountForm = reactive({
  accountId: 'drama_01',
  accountName: '主推短剧号',
  platform: 'douyin' as 'douyin' | 'kuaishou' | 'wechat_channels' | 'xiaohongshu' | 'bilibili',
  proxyRules: '',
})
const accounts = ref<AccountSessionSummary[]>([])

let unsubUpdate: (() => void) | null = null
let unsubLog: (() => void) | null = null

async function switchToCommerce() {
  if (!bridge) return
  await bridge.workspace.switchTo('commerce')
}

async function openCommerceWindow() {
  if (!bridge) return
  await bridge.workspace.openWindow('commerce')
}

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
    ElMessage.warning('请先选择本集分镜视频或首帧图片')
    return
  }
  await bridge.media.composeVideo({
    name: '短剧整集 FFmpeg 合成',
    ...composeForm,
  })
  ElMessage.success('已加入本地 GPU 队列合成整集短剧')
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

async function probeBlender() {
  if (!bridge?.blender) return
  const res = await bridge.blender.probe(blenderForm.blenderPath || undefined)
  blenderProbeStatus.value = res
  if (res.available) {
    blenderForm.blenderPath = res.blenderPath
    ElMessage.success(`已探测到 ${res.version || 'Blender'}`)
  } else {
    ElMessage.warning('未探测到 Blender，请安装或手动填写 blender.exe 路径')
  }
}

async function pickBlendFile() {
  if (!bridge) return
  const files = await bridge.fs.selectFiles([{ name: 'Blender 工程', extensions: ['blend'] }])
  if (files[0]) blenderForm.blendFilePath = files[0]
}

async function pickBlenderOutputDir() {
  if (!bridge) return
  const dir = await bridge.fs.selectFolder()
  if (dir) blenderForm.outputDir = dir
}

async function submitBlenderRender() {
  if (!bridge?.blender) return
  if (!blenderForm.blendFilePath.trim()) {
    ElMessage.warning('请先选择本地 .blend 文件')
    return
  }
  await bridge.blender.render({
    blendFilePath: blenderForm.blendFilePath.trim(),
    blenderPath: blenderForm.blenderPath.trim() || undefined,
    mode: blenderForm.mode,
    aspectRatio: blenderForm.aspectRatio,
    fps: blenderForm.fps,
    shotNo: blenderForm.shotNo.trim() || 'S01',
    outputDir: blenderForm.outputDir.trim() || undefined,
  })
  ElMessage.success('Blender 无头渲染任务已加入本机 GPU 队列')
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
  ElMessage.success('已打开独立发行隔离窗口')
}

onMounted(async () => {
  if (!bridge) return
  envInfo.value = await bridge.env.getInfo()
  if (envInfo.value?.blenderPath) {
    blenderForm.blenderPath = envInfo.value.blenderPath
    blenderProbeStatus.value = {
      available: Boolean(envInfo.value.blenderAvailable),
      blenderPath: envInfo.value.blenderPath,
      version: envInfo.value.blenderVersion,
      scriptPath: envInfo.value.blenderScriptPath,
    }
  }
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
