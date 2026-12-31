<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElOption, ElPopover, ElSelect } from 'element-plus'
import { createChapter, fetchChapter, fetchToc, fetchWorkDetail, saveChapter } from '../../api/work'
import StateBlock from '../../components/StateBlock.vue'
import EditorRail from './components/EditorRail.vue'
import EditorSidePanel from './components/EditorSidePanel.vue'
import EditorFindBar from './components/EditorFindBar.vue'
import EditorSettingsPopover, { type EditorPrefs } from './components/EditorSettingsPopover.vue'
import { countWords, formatRelative } from '../../utils/format'
import { ApiError } from '../../utils/request'
import { groupToc, sameId } from '../../utils/toc'
import {
  CHAPTER_STATUS_LABEL,
  type ChapterDetail,
  type ChapterListItem,
  type ChapterSaveRequest,
  type ChapterStatus,
  type EntityId,
  type Volume,
} from '../../types/work'
import { useWebMcpTools } from '../../composables/useWebMcpTool'
import { webMcpErr, webMcpOk } from '../../webmcp/registry'

/**
 * 写作台（纯文本版）：左栏章节目录，中间标题 + 梗概 + 正文。
 *
 * 丢稿等于事故，所以保存链路做了三层：
 * 1. 停笔 1.2 秒自动保存，Ctrl/⌘+S 立即保存，切章/离开前先保存完；
 * 2. 修订号比对，别处改过就停下自动保存，让作者选载入还是覆盖；
 * 3. 每次输入都在本机留一份草稿，服务端没存上也能在下次打开时恢复。
 */

const route = useRoute()
const router = useRouter()

const workId = computed(() => String(route.params.workId))
const chapterId = computed(() => (route.params.chapterId ? String(route.params.chapterId) : null))

const AUTOSAVE_DELAY = 1200
const STATUS_OPTIONS = Object.entries(CHAPTER_STATUS_LABEL) as Array<[ChapterStatus, string]>

type Fields = { title: string; synopsis: string; content: string; status: ChapterStatus }
type FieldKey = keyof Fields
const FIELD_KEYS: FieldKey[] = ['title', 'synopsis', 'content', 'status']

const workTitle = ref('')
const chapters = ref<ChapterListItem[]>([])
const volumes = ref<Volume[]>([])
/** 左栏按卷分组；无卷时只有一组 */
const groups = computed(() => groupToc({ volumes: volumes.value, chapters: chapters.value }))
const pageLoading = ref(true)
const pageError = ref('')

const chapter = ref<ChapterDetail | null>(null)
const chapterLoading = ref(false)
const chapterError = ref('')

/** 编辑中的内容与最近一次存上服务端的内容；两者之差就是要保存的字段 */
const draft = reactive<Fields>({ title: '', synopsis: '', content: '', status: 'outline' })
const saved = reactive<Fields>({ title: '', synopsis: '', content: '', status: 'outline' })
const revision = ref<number | string>(0)

const saving = ref(false)
const saveError = ref('')
const conflict = ref(false)
const lastSavedAt = ref<string | null>(null)
const creating = ref(false)
const railOpen = ref(false)

// ------------------------------------------------------------------ 写作台增强状态（侧栏 / 专注 / 排版 / 查找 / 今日目标）

const PREFS_KEY = 'scribe:editor-prefs'
const DEFAULT_PREFS: EditorPrefs = {
  fontFamily: 'serif',
  fontSize: 17,
  lineHeight: 2.0,
  measure: 'medium',
  indentParagraph: true,
  dailyGoal: 2000,
}

const loadPrefs = (): EditorPrefs => {
  try {
    const raw = localStorage.getItem(PREFS_KEY)
    return raw ? { ...DEFAULT_PREFS, ...(JSON.parse(raw) as Partial<EditorPrefs>) } : { ...DEFAULT_PREFS }
  } catch {
    return { ...DEFAULT_PREFS }
  }
}

const prefs = ref<EditorPrefs>(loadPrefs())
watch(
  prefs,
  (val) => {
    try {
      localStorage.setItem(PREFS_KEY, JSON.stringify(val))
    } catch {
      // ignore storage errors
    }
    autosizeAll()
  },
  { deep: true },
)

const railCollapsed = ref(false)
/** 桌面端默认展开右侧创作参考栏（本章人物 / 设定 / 时间线），告别单调空白 */
const sidePanelOpen = ref(typeof window !== 'undefined' ? window.innerWidth >= 960 : true)
const focusMode = ref(false)
const settingsOpen = ref(false)
const findOpen = ref(false)
const findShowReplace = ref(false)
const findBarRef = ref<InstanceType<typeof EditorFindBar> | null>(null)

const MEASURE_MAP: Record<EditorPrefs['measure'], string> = {
  narrow: '34rem',
  medium: '38rem',
  wide: '46rem',
}

const sheetStyle = computed(() => ({
  '--editor-font-family': prefs.value.fontFamily === 'serif' ? 'var(--font-serif)' : 'var(--font-sans)',
  '--editor-font-size': `${prefs.value.fontSize}px`,
  '--editor-line-height': String(prefs.value.lineHeight),
  '--editor-measure': MEASURE_MAP[prefs.value.measure],
}))

/** 今日码字统计（按本地日期存 localStorage，统计净增字数） */
const todayKey = () => {
  const now = new Date()
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  const d = String(now.getDate()).padStart(2, '0')
  return `scribe:daily-words:${y}-${m}-${d}`
}

const readDailyWords = (): number => {
  try {
    const raw = localStorage.getItem(todayKey())
    const num = raw ? Number(raw) : 0
    return Number.isFinite(num) && num > 0 ? num : 0
  } catch {
    return 0
  }
}

const dailyWords = ref(readDailyWords())
let lastTrackedWords = 0
let trackingChapterId: string | null = null

const persistDailyWords = (val: number) => {
  try {
    localStorage.setItem(todayKey(), String(Math.max(0, val)))
  } catch {
    // ignore
  }
}

const dailyPercent = computed(() => {
  const goal = Math.max(100, prefs.value.dailyGoal)
  return Math.min(100, Math.round((dailyWords.value / goal) * 100))
})

/** 按目录顺序拍平的章节列表，用于上一章 / 下一章导航 */
const orderedChapters = computed(() => groups.value.flatMap((g) => g.chapters))
const currentIndex = computed(() =>
  orderedChapters.value.findIndex((c) => String(c.id) === String(chapterId.value)),
)
const prevChapter = computed(() => (currentIndex.value > 0 ? orderedChapters.value[currentIndex.value - 1] ?? null : null))
const nextChapter = computed(() =>
  currentIndex.value >= 0 && currentIndex.value < orderedChapters.value.length - 1
    ? orderedChapters.value[currentIndex.value + 1] ?? null
    : null,
)

/** 预计阅读时长（中文约 450 字/分钟） */
const readMinutes = computed(() => (words.value === 0 ? 0 : Math.max(1, Math.round(words.value / 450))))

/** 本机草稿：进入章节时发现与服务端不同，就提示恢复 */
const localDraft = ref<(Fields & { at: string }) | null>(null)

const titleEl = ref<HTMLTextAreaElement | null>(null)
const synopsisEl = ref<HTMLTextAreaElement | null>(null)
const contentEl = ref<HTMLTextAreaElement | null>(null)

const changedKeys = computed(() => FIELD_KEYS.filter((key) => draft[key] !== saved[key]))
const dirty = computed(() => changedKeys.value.length > 0)
/** 标题清空时先不存标题，其余照存；作者补上标题后下一轮再存 */
const savableKeys = computed(() => changedKeys.value.filter((key) => key !== 'title' || draft.title.trim()))
const words = computed(() => countWords(draft.content))
const currentVolume = computed(() => volumes.value.find((v) => sameId(v.id, chapter.value?.volumeId)) ?? null)

const saveState = computed(() => {
  if (conflict.value) return { icon: 'lucide:git-compare', text: '别处已修改', tone: 'warn' }
  if (saving.value) return { icon: 'lucide:loader-circle', text: '保存中…', tone: 'muted' }
  if (saveError.value) return { icon: 'lucide:cloud-off', text: '保存失败', tone: 'warn' }
  if (dirty.value) return { icon: 'lucide:pencil', text: '未保存', tone: 'muted' }
  return { icon: 'lucide:check', text: '已保存', tone: 'ok' }
})

// ------------------------------------------------------------------ 本机草稿

const draftKey = (id: EntityId) => `scribe:chapter-draft:${id}`

const writeLocalDraft = () => {
  if (!chapter.value) return
  try {
    localStorage.setItem(draftKey(chapter.value.id), JSON.stringify({ ...draft, at: new Date().toISOString() }))
  } catch {
    // 隐私模式或存储满了：本机草稿只是兜底，写不进去不影响正常保存
  }
}

const clearLocalDraft = (id: EntityId) => {
  try {
    localStorage.removeItem(draftKey(id))
  } catch {
    // 同上
  }
}

const readLocalDraft = (id: EntityId): (Fields & { at: string }) | null => {
  try {
    const raw = localStorage.getItem(draftKey(id))
    return raw ? (JSON.parse(raw) as Fields & { at: string }) : null
  } catch {
    return null
  }
}

// ------------------------------------------------------------------ 加载

const autosize = (el: HTMLTextAreaElement | null) => {
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${el.scrollHeight}px`
}

const autosizeAll = () => nextTick(() => [titleEl, synopsisEl, contentEl].forEach((el) => autosize(el.value)))

let focusTitleOnEnter = false

/**
 * 切章是 out-in 过渡，新稿纸要等旧的淡出后才挂载，nextTick 时 ref 还指着旧元素；
 * 所以尺寸自适应与聚焦标题放在新稿纸进场这一刻做。
 */
const onSheetEnter = () => {
  autosizeAll()
  if (focusTitleOnEnter) {
    focusTitleOnEnter = false
    titleEl.value?.focus()
    titleEl.value?.select()
  }
}

const applyServer = (detail: ChapterDetail) => {
  chapter.value = detail
  const fields: Fields = {
    title: detail.title,
    synopsis: detail.synopsis ?? '',
    content: detail.content ?? '',
    status: detail.status,
  }
  Object.assign(saved, fields)
  Object.assign(draft, fields)
  trackingChapterId = String(detail.id)
  lastTrackedWords = countWords(fields.content)
  revision.value = detail.revision
  saveError.value = ''
  conflict.value = false
  syncListItem(detail)
  autosizeAll()
}

/** 目录里的标题/状态/字数跟着保存结果走，不必重新拉目录 */
const syncListItem = (detail: ChapterDetail) => {
  const item = chapters.value.find((c) => String(c.id) === String(detail.id))
  if (item) {
    item.title = detail.title
    item.status = detail.status
    item.wordCount = detail.wordCount
    item.updateTime = detail.updateTime
  }
}

const loadChapter = async (id: string) => {
  chapterLoading.value = true
  chapterError.value = ''
  localDraft.value = null
  try {
    const detail = await fetchChapter(workId.value, id)
    applyServer(detail)
    lastSavedAt.value = detail.updateTime ?? null
    const local = readLocalDraft(detail.id)
    // 只差一个空标题的草稿不算数：空标题本来就不会被保存
    const differs = (key: FieldKey) => !(key === 'title' && !local?.title.trim()) && local?.[key] !== saved[key]
    if (local && FIELD_KEYS.some(differs)) {
      localDraft.value = local
    } else if (local) {
      clearLocalDraft(detail.id)
    }
    // 空章节（多半刚新建）先让作者起标题：选中默认的「第 N 章」，直接打字即可替换
    focusTitleOnEnter = !detail.content && !localDraft.value
  } catch (error) {
    chapter.value = null
    chapterError.value = error instanceof Error ? error.message : '加载失败'
  } finally {
    chapterLoading.value = false
  }
}

/** 没指定章节时打开最近写过的那一章 */
const pickDefault = () =>
  [...chapters.value].sort((a, b) => (b.updateTime ?? '').localeCompare(a.updateTime ?? ''))[0]

const loadPage = async () => {
  pageLoading.value = true
  pageError.value = ''
  try {
    const [work, toc] = await Promise.all([fetchWorkDetail(workId.value), fetchToc(workId.value)])
    workTitle.value = work.title
    chapters.value = toc.chapters
    volumes.value = toc.volumes
    if (chapterId.value) {
      await loadChapter(chapterId.value)
    } else {
      const first = pickDefault()
      if (first) await router.replace({ name: 'editor', params: { workId: workId.value, chapterId: String(first.id) } })
    }
  } catch (error) {
    pageError.value = error instanceof Error ? error.message : '加载失败'
  } finally {
    pageLoading.value = false
  }
}

onMounted(loadPage)

// ------------------------------------------------------------------ 保存

let saveTimer: ReturnType<typeof setTimeout> | undefined
let inflight: Promise<boolean> | null = null

const doSave = async (): Promise<boolean> => {
  const current = chapter.value
  if (!current) return true
  const keys = savableKeys.value
  if (keys.length === 0) return true

  const snapshot: Fields = { ...draft }
  const body: ChapterSaveRequest = { revision: revision.value }
  for (const key of keys) {
    ;(body as unknown as Record<string, string>)[key] = snapshot[key]
  }

  saving.value = true
  try {
    const result = await saveChapter(workId.value, current.id, body)
    if (chapter.value?.id !== current.id) return true
    revision.value = result.revision
    for (const key of keys) {
      ;(saved as Record<FieldKey, string>)[key] = snapshot[key]
    }
    // 后端可能顺手改了状态（大纲首次写正文转草稿）；作者这期间没动状态才跟着改
    if (!keys.includes('status') && draft.status === saved.status && result.status !== saved.status) {
      saved.status = result.status
      draft.status = result.status
    }
    saveError.value = ''
    lastSavedAt.value = result.updateTime ?? new Date().toISOString()
    syncListItem(result)
    if (!dirty.value) clearLocalDraft(current.id)
    return true
  } catch (error) {
    if (error instanceof ApiError && error.code === 409) {
      conflict.value = true
    } else {
      saveError.value = error instanceof Error ? error.message : '保存失败'
    }
    return false
  } finally {
    saving.value = false
  }
}

/** 立即保存；已有保存在路上就等它完，再把期间新改的一并存掉 */
const flush = async (): Promise<boolean> => {
  clearTimeout(saveTimer)
  if (inflight) await inflight
  if (conflict.value) return !dirty.value
  if (savableKeys.value.length === 0) return true
  inflight = doSave()
  const ok = await inflight
  inflight = null
  // 保存途中又有新改动就接着存；只剩空标题这种存不了的差异时停下，避免空转
  return ok && savableKeys.value.length > 0 ? flush() : ok
}

watch(
  draft,
  () => {
    if (!chapter.value || !dirty.value) return
    if (trackingChapterId === String(chapter.value.id)) {
      const currentCount = countWords(draft.content)
      const delta = currentCount - lastTrackedWords
      if (delta !== 0) {
        lastTrackedWords = currentCount
        dailyWords.value = Math.max(0, dailyWords.value + delta)
        persistDailyWords(dailyWords.value)
      }
    }
    writeLocalDraft()
    if (savableKeys.value.length === 0) return
    if (conflict.value) return
    clearTimeout(saveTimer)
    saveTimer = setTimeout(flush, AUTOSAVE_DELAY)
  },
  { deep: true },
)

/** 冲突时：丢掉本地修改，载入服务端最新版 */
const reloadLatest = async () => {
  if (!chapter.value) return
  if (dirty.value && !window.confirm('载入最新版本会丢掉你在这里的修改，确定吗？')) return
  clearLocalDraft(chapter.value.id)
  await loadChapter(String(chapter.value.id))
}

/** 冲突时：以当前编辑内容为准覆盖服务端 */
const overwrite = async () => {
  if (!chapter.value) return
  try {
    const latest = await fetchChapter(workId.value, chapter.value.id)
    revision.value = latest.revision
    // 以最新版为基准重算差异，保证这次覆盖把四个字段都对齐到本地内容
    Object.assign(saved, {
      title: latest.title,
      synopsis: latest.synopsis ?? '',
      content: latest.content ?? '',
      status: latest.status,
    })
    conflict.value = false
    await flush()
  } catch (error) {
    saveError.value = error instanceof Error ? error.message : '覆盖失败'
  }
}

const restoreLocal = () => {
  if (!localDraft.value) return
  const { at: _at, ...fields } = localDraft.value
  Object.assign(draft, fields)
  localDraft.value = null
  autosizeAll()
}

const discardLocal = () => {
  if (chapter.value) clearLocalDraft(chapter.value.id)
  localDraft.value = null
}

// ------------------------------------------------------------------ 导航

/** 离开当前章节前先存完；存不上就问一句，别让作者稀里糊涂丢稿 */
const confirmLeave = async () => {
  const ok = await flush()
  if (ok || !dirty.value) return true
  return window.confirm('还有修改没保存成功（本机已留草稿）。确定离开吗？')
}

onBeforeRouteUpdate(async (to, from) => {
  if (to.params.chapterId === from.params.chapterId) return true
  if (!(await confirmLeave())) return false
  railOpen.value = false
  if (to.params.chapterId) await loadChapter(String(to.params.chapterId))
  return true
})

onBeforeRouteLeave(confirmLeave)

const selectChapter = (id: EntityId) => {
  if (String(id) === chapterId.value) {
    railOpen.value = false
    return
  }
  router.push({ name: 'editor', params: { workId: workId.value, chapterId: String(id) } })
}

const newChapter = async () => {
  if (creating.value || !(await confirmLeave())) return
  creating.value = true
  try {
    // 建在当前章节所在的卷末尾：写到哪卷就在哪卷续章
    const created = await createChapter(workId.value, { volumeId: chapter.value?.volumeId ?? undefined })
    chapters.value.push({ ...created })
    await router.push({ name: 'editor', params: { workId: workId.value, chapterId: String(created.id) } })
  } catch (error) {
    saveError.value = error instanceof Error ? error.message : '新建章节失败'
  } finally {
    creating.value = false
  }
}

const onKeydown = (event: KeyboardEvent) => {
  const mod = event.ctrlKey || event.metaKey
  const key = event.key.toLowerCase()
  if (mod && key === 's') {
    event.preventDefault()
    void flush()
  } else if (mod && !event.shiftKey && key === 'f') {
    if (!chapter.value) return
    event.preventDefault()
    findShowReplace.value = false
    findOpen.value = true
    nextTick(() => findBarRef.value?.focusInput())
  } else if (mod && key === 'h') {
    if (!chapter.value) return
    event.preventDefault()
    findShowReplace.value = true
    findOpen.value = true
    nextTick(() => findBarRef.value?.focusInput())
  } else if (mod && event.shiftKey && key === 'f') {
    event.preventDefault()
    focusMode.value = !focusMode.value
    if (focusMode.value) settingsOpen.value = false
  } else if (mod && key === '\\') {
    event.preventDefault()
    railCollapsed.value = !railCollapsed.value
  } else if (event.key === 'Escape') {
    if (findOpen.value) {
      findOpen.value = false
    } else if (settingsOpen.value) {
      settingsOpen.value = false
    } else if (focusMode.value) {
      focusMode.value = false
    }
  }
}

/** 在正文中选中指定区间并滚入视野（供查找替换调用） */
const selectContentRange = (start: number, end: number) => {
  const el = contentEl.value
  if (!el) return
  el.focus()
  el.setSelectionRange(start, end)
  // 粗略估算行位置并滚动容器，让高亮处位于视野中上部
  const before = draft.content.slice(0, start)
  const ratio = draft.content.length > 0 ? before.length / draft.content.length : 0
  const scrollBox = el.closest('.stage__scroll')
  if (scrollBox) {
    const targetTop = Math.max(0, el.offsetTop + el.scrollHeight * ratio - scrollBox.clientHeight * 0.35)
    scrollBox.scrollTo({ top: targetTop, behavior: 'smooth' })
  }
}

const replaceContent = (nextText: string, selectStart?: number, selectEnd?: number) => {
  draft.content = nextText
  nextTick(() => {
    autosize(contentEl.value)
    if (typeof selectStart === 'number' && typeof selectEnd === 'number') {
      selectContentRange(selectStart, selectEnd)
    }
  })
}

/** 将设定名插入正文光标处 */
const insertLoreText = (text: string) => {
  if (!chapter.value) return
  const el = contentEl.value
  if (!el) {
    draft.content += text
    autosizeAll()
    return
  }
  const start = el.selectionStart ?? draft.content.length
  const end = el.selectionEnd ?? start
  draft.content = draft.content.slice(0, start) + text + draft.content.slice(end)
  nextTick(() => {
    autosize(el)
    el.focus()
    const pos = start + text.length
    el.setSelectionRange(pos, pos)
  })
}

/** 一键整理本章排版：去除行尾空格、合并连续空行、按设置决定是否段首缩进两格 */
const formatChapterContent = () => {
  if (!chapter.value || !draft.content.trim()) return
  const indent = prefs.value.indentParagraph ? '\u3000\u3000' : ''
  const paragraphs = draft.content
    .replace(/\r\n/g, '\n')
    .split(/\n+/)
    .map((line) => line.replace(/^[\s\u3000]+/, '').replace(/[\s\u3000]+$/, ''))
    .filter(Boolean)
    .map((line) => `${indent}${line}`)
  draft.content = paragraphs.join('\n\n')
  settingsOpen.value = false
  nextTick(() => autosize(contentEl.value))
}

const onBeforeUnload = (event: BeforeUnloadEvent) => {
  if (dirty.value || saving.value) {
    event.preventDefault()
  }
}

onMounted(() => {
  window.addEventListener('keydown', onKeydown)
  window.addEventListener('beforeunload', onBeforeUnload)
})

onBeforeUnmount(() => {
  clearTimeout(saveTimer)
  window.removeEventListener('keydown', onKeydown)
  window.removeEventListener('beforeunload', onBeforeUnload)
})

// ------------------------------------------------------------------ Chrome WebMCP 页面上下文工具

const VALID_CHAPTER_STATUSES: readonly ChapterStatus[] = ['outline', 'drafting', 'revising', 'done']

useWebMcpTools(
  [
    {
      name: 'editor_get_current_draft',
      title: '读取当前写作台草稿',
      description:
        '读取当前写作台正在编辑的章节标题、梗概、正文、状态、字数、修订号以及今日码字进度。仅在写作台页面可用。',
      inputSchema: {
        type: 'object',
        properties: {},
      },
      annotations: { readOnlyHint: true, idempotentHint: true },
      execute: () => {
        if (!chapter.value) {
          return webMcpErr('当前写作台尚未加载任何章节')
        }
        return webMcpOk({
          workId: workId.value,
          workTitle: workTitle.value,
          chapterId: String(chapter.value.id),
          title: draft.title,
          synopsis: draft.synopsis,
          content: draft.content,
          status: draft.status,
          wordCount: words.value,
          revision: revision.value,
          dirty: dirty.value,
          conflict: conflict.value,
          dailyWords: dailyWords.value,
          dailyGoal: prefs.value.dailyGoal,
        })
      },
    },
    {
      name: 'editor_update_draft',
      title: '更新当前写作台草稿',
      description:
        '在当前打开的写作台稿纸中修改标题、梗概、状态或正文（支持 append 追加续写或 replace 整章替换），并可选立即保存到服务端。若当前章存在并发修订冲突将拒绝静默覆盖。',
      inputSchema: {
        type: 'object',
        properties: {
          title: { type: 'string', description: '新的章节标题（可选）' },
          synopsis: { type: 'string', description: '新的章节梗概（可选）' },
          content: { type: 'string', description: '要写入的正文内容（可选）' },
          mode: {
            type: 'string',
            description: '正文写入模式：append（在文末分段追加，默认）或 replace（替换整章正文）',
            enum: ['append', 'replace'],
          },
          status: {
            type: 'string',
            description: '章节状态（可选）',
            enum: ['outline', 'drafting', 'revising', 'done'],
          },
          saveImmediately: {
            type: 'boolean',
            description: '写入后是否立即触发保存（默认 true）',
          },
        },
      },
      execute: async (args) => {
        if (!chapter.value) {
          return webMcpErr('当前写作台尚未加载任何章节')
        }
        if (conflict.value) {
          return webMcpErr('当前章节存在多端修订冲突，请先在页面上确认载入最新或强制覆盖')
        }
        if (typeof args.title === 'string' && args.title.trim()) {
          draft.title = args.title.trim()
        }
        if (typeof args.synopsis === 'string') {
          draft.synopsis = args.synopsis
        }
        if (typeof args.status === 'string' && VALID_CHAPTER_STATUSES.includes(args.status as ChapterStatus)) {
          draft.status = args.status as ChapterStatus
        }
        if (typeof args.content === 'string') {
          const mode = args.mode === 'replace' ? 'replace' : 'append'
          if (mode === 'replace' || !draft.content.trim()) {
            draft.content = args.content
          } else {
            const sep = draft.content.endsWith('\n') ? '\n' : '\n\n'
            draft.content = `${draft.content}${sep}${args.content}`
          }
        }
        autosizeAll()
        const shouldSave = args.saveImmediately !== false
        const savedOk = shouldSave ? await flush() : true
        return webMcpOk(
          {
            chapterId: String(chapter.value.id),
            title: draft.title,
            status: draft.status,
            wordCount: words.value,
            revision: revision.value,
            saved: shouldSave ? savedOk : false,
          },
          savedOk ? '已更新当前章节草稿' : '草稿已写入本地稿纸，但服务端保存失败',
        )
      },
    },
    {
      name: 'editor_toggle_workspace',
      title: '调整写作台专注模式与侧栏',
      description: '在当前写作台切换专注模式（隐藏导航干扰）或展开/收起右侧创作参考栏（人物/设定/时间线）。',
      inputSchema: {
        type: 'object',
        properties: {
          focusMode: { type: 'boolean', description: '是否开启专注模式' },
          sidePanelOpen: { type: 'boolean', description: '是否展开右侧创作参考栏' },
        },
      },
      annotations: { idempotentHint: true },
      execute: (args) => {
        if (typeof args.focusMode === 'boolean') {
          focusMode.value = args.focusMode
          if (focusMode.value) settingsOpen.value = false
        }
        if (typeof args.sidePanelOpen === 'boolean') {
          sidePanelOpen.value = args.sidePanelOpen
        }
        return webMcpOk({
          focusMode: focusMode.value,
          sidePanelOpen: sidePanelOpen.value,
        })
      },
    },
  ],
  {
    scope: 'page',
    scopeLabel: '写作台页面上下文',
  },
)
</script>

<template>
  <div
    :class="[
      'desk',
      {
        'desk--rail-open': railOpen,
        'desk--rail-collapsed': railCollapsed || focusMode,
        'desk--focus': focusMode,
      },
    ]"
  >
    <StateBlock v-if="pageLoading" state="loading" class="desk__full" />
    <StateBlock
      v-else-if="pageError"
      state="error"
      class="desk__full"
      :description="pageError"
      action-label="回到我的作品"
      @action="router.push('/works')"
    />

    <template v-else>
      <EditorRail
        class="desk__rail"
        :work-title="workTitle"
        :groups="groups"
        :active-id="chapterId"
        :busy="creating"
        @select="selectChapter"
        @create="newChapter"
        @back="router.push({ name: 'work-detail', params: { id: workId } })"
      />
      <Transition name="scrim">
        <div v-if="railOpen" class="desk__scrim" aria-hidden="true" @click="railOpen = false" />
      </Transition>

      <main class="stage">
        <header class="stage__bar">
          <button class="icon-btn stage__toc" type="button" title="章节目录" aria-label="章节目录" @click="railOpen = true">
            <Icon icon="lucide:list" />
          </button>
          <button
            class="icon-btn stage__rail-toggle"
            type="button"
            :title="railCollapsed ? '展开章节目录 (Ctrl+\\)' : '收起章节目录 (Ctrl+\\)'"
            :aria-pressed="!railCollapsed"
            @click="railCollapsed = !railCollapsed"
          >
            <Icon :icon="railCollapsed ? 'lucide:panel-left-open' : 'lucide:panel-left-close'" />
          </button>
          <span class="stage__crumb">
            {{ workTitle }}<template v-if="currentVolume"> / {{ currentVolume.title }}</template
            ><template v-if="chapter"> / <b>{{ draft.title || '未命名章节' }}</b></template>
          </span>
          <span class="stage__spacer" />
          <template v-if="chapter">
            <ElSelect v-model="draft.status" size="small" class="status-select" aria-label="章节状态">
              <ElOption v-for="[value, label] in STATUS_OPTIONS" :key="value" :label="label" :value="value" />
            </ElSelect>
            <span class="stage__words" :title="`预计阅读约 ${readMinutes} 分钟`">
              {{ words.toLocaleString() }} 字
            </span>
            <span
              :class="['save-state', `save-state--${saveState.tone}`]"
              role="status"
              :title="lastSavedAt ? `上次保存：${formatRelative(lastSavedAt)}` : undefined"
            >
              <Icon :icon="saveState.icon" :class="{ spin: saving }" />
              {{ saveState.text }}
            </span>

            <span class="stage__divider" aria-hidden="true" />

            <button
              :class="['icon-btn', { 'icon-btn--active': findOpen }]"
              type="button"
              title="查找与替换 (Ctrl+F / Ctrl+H)"
              @click="
                findOpen = !findOpen;
                if (findOpen) nextTick(() => findBarRef?.focusInput())
              "
            >
              <Icon icon="lucide:search" />
            </button>

            <ElPopover
              v-model:visible="settingsOpen"
              trigger="click"
              placement="bottom-end"
              :width="304"
              :show-arrow="false"
            >
              <template #reference>
                <button
                  :class="['icon-btn', { 'icon-btn--active': settingsOpen }]"
                  type="button"
                  title="排版与外观设置"
                >
                  <Icon icon="lucide:type" />
                </button>
              </template>
              <EditorSettingsPopover v-model:prefs="prefs" @format-content="formatChapterContent" />
            </ElPopover>

            <button
              :class="['icon-btn', { 'icon-btn--active': sidePanelOpen && !focusMode }]"
              type="button"
              title="创作参考栏（本章人物 / 设定 / 时间线）"
              :aria-pressed="sidePanelOpen && !focusMode"
              @click="
                focusMode = false;
                sidePanelOpen = !sidePanelOpen
              "
            >
              <Icon icon="lucide:panel-right-open" />
            </button>

            <button
              :class="['icon-btn', { 'icon-btn--active': focusMode }]"
              type="button"
              :title="focusMode ? '退出专注模式 (Esc)' : '专注模式 (Ctrl+Shift+F)'"
              :aria-pressed="focusMode"
              @click="focusMode = !focusMode"
            >
              <Icon :icon="focusMode ? 'lucide:minimize-2' : 'lucide:maximize-2'" />
            </button>
          </template>
        </header>

        <div v-if="chapter && findOpen" class="find-anchor">
          <EditorFindBar
            ref="findBarRef"
            :content="draft.content"
            v-model:show-replace="findShowReplace"
            @close="findOpen = false"
            @select-range="selectContentRange"
            @replace-content="replaceContent"
          />
        </div>

        <div v-if="chapter && (conflict || saveError || localDraft)" class="notice-wrap">
          <div v-if="conflict" class="notice notice--warn" role="alert">
            <Icon icon="lucide:git-compare" />
            <span class="notice__text">这一章已在别处修改（可能是另一个标签页）。自动保存已暂停。</span>
            <button class="btn btn--ghost btn--sm" type="button" @click="reloadLatest">载入最新版本</button>
            <button class="btn btn--primary btn--sm" type="button" @click="overwrite">用我的版本覆盖</button>
          </div>
          <div v-else-if="saveError" class="notice notice--warn" role="alert">
            <Icon icon="lucide:cloud-off" />
            <span class="notice__text">{{ saveError }}。修改已在本机留存，不会丢失。</span>
            <button class="btn btn--ghost btn--sm" type="button" :disabled="saving" @click="flush">重试</button>
          </div>
          <div v-if="localDraft" class="notice" role="status">
            <Icon icon="lucide:history" />
            <span class="notice__text">发现本机上一份没保存上的草稿（{{ formatRelative(localDraft.at) }}，{{ countWords(localDraft.content).toLocaleString() }} 字）。</span>
            <button class="btn btn--ghost btn--sm" type="button" @click="discardLocal">丢弃</button>
            <button class="btn btn--primary btn--sm" type="button" @click="restoreLocal">恢复</button>
          </div>
        </div>

        <div class="stage__scroll">
          <StateBlock
            v-if="chapters.length === 0"
            state="empty"
            title="还没有章节"
            description="从第一章开始写吧。"
            action-label="新建第一章"
            @action="newChapter"
          />
          <StateBlock v-else-if="chapterError" state="error" :description="chapterError" />
          <Transition v-else name="sheet" mode="out-in" appear @enter="onSheetEnter">
            <article
              v-if="chapter"
              :key="String(chapter.id)"
              :style="sheetStyle"
              :class="['sheet', { 'sheet--loading': chapterLoading }]"
            >
              <label class="sr-only" for="chapter-title">章节标题</label>
              <textarea
                id="chapter-title"
                ref="titleEl"
                v-model="draft.title"
                class="sheet__title"
                rows="1"
                maxlength="100"
                placeholder="章节标题"
                @input="autosize(titleEl)"
                @keydown.enter.prevent="contentEl?.focus()"
              />
              <label class="sr-only" for="chapter-synopsis">本章梗概</label>
              <textarea
                id="chapter-synopsis"
                ref="synopsisEl"
                v-model="draft.synopsis"
                class="sheet__synopsis"
                rows="1"
                maxlength="1000"
                placeholder="本章梗概（可选）：这一章要发生什么"
                @input="autosize(synopsisEl)"
              />
              <label class="sr-only" for="chapter-content">正文</label>
              <textarea
                id="chapter-content"
                ref="contentEl"
                v-model="draft.content"
                class="sheet__content"
                placeholder="从这里开始写…"
                spellcheck="false"
                @input="autosize(contentEl)"
              />

              <nav class="sheet__nav" aria-label="章节切换">
                <button
                  v-if="prevChapter"
                  class="sheet__nav-btn"
                  type="button"
                  @click="selectChapter(prevChapter.id)"
                >
                  <Icon icon="lucide:arrow-left" />
                  <span>
                    <small>上一章</small>
                    <strong>{{ prevChapter.title }}</strong>
                  </span>
                </button>
                <span v-else />

                <button
                  v-if="nextChapter"
                  class="sheet__nav-btn sheet__nav-btn--next"
                  type="button"
                  @click="selectChapter(nextChapter.id)"
                >
                  <span>
                    <small>下一章</small>
                    <strong>{{ nextChapter.title }}</strong>
                  </span>
                  <Icon icon="lucide:arrow-right" />
                </button>
                <button
                  v-else
                  class="sheet__nav-btn sheet__nav-btn--next sheet__nav-btn--create"
                  type="button"
                  :disabled="creating"
                  @click="newChapter"
                >
                  <span>
                    <small>写完这一章了？</small>
                    <strong>{{ creating ? '创建中…' : '新建下一章' }}</strong>
                  </span>
                  <Icon icon="lucide:plus" />
                </button>
              </nav>
            </article>
          </Transition>
        </div>

        <footer v-if="chapter" class="stage__foot">
          <div class="goal" :title="`今日净增 ${dailyWords.toLocaleString()} 字 / 目标 ${prefs.dailyGoal.toLocaleString()} 字`">
            <span class="goal__text">
              今日 <b>{{ dailyWords.toLocaleString() }}</b> / {{ prefs.dailyGoal.toLocaleString() }} 字
            </span>
            <span class="goal__bar" aria-hidden="true">
              <i :style="{ width: `${dailyPercent}%` }" />
            </span>
            <span class="goal__pct">{{ dailyPercent }}%</span>
          </div>
          <span class="stage__foot-sep" aria-hidden="true">·</span>
          <span class="stage__foot-meta">本章 {{ words.toLocaleString() }} 字 · 约 {{ readMinutes }} 分钟读完</span>
          <span class="stage__spacer" />
          <span class="stage__foot-hint">Ctrl+S 保存 · Ctrl+F 查找 · Ctrl+Shift+F 专注</span>
        </footer>
      </main>

      <EditorSidePanel
        v-if="sidePanelOpen && !focusMode"
        class="desk__lore"
        :work-id="workId"
        :chapter-id="chapterId"
        :content="draft.content"
        :chapters="chapters"
        @close="sidePanelOpen = false"
        @insert="insertLoreText"
        @select-chapter="selectChapter"
      />
    </template>
  </div>
</template>

<style scoped lang="scss">
.desk {
  display: flex;
  height: 100dvh;
  overflow: hidden;
  background: var(--color-bg-canvas);
}

.desk__full {
  flex: 1;
  align-self: center;
}

.desk__rail {
  flex-shrink: 0;
  transition: width var(--duration-panel) var(--ease-soft), opacity var(--duration-leave) var(--ease-soft);
}

.desk--rail-collapsed .desk__rail {
  width: 0;
  overflow: hidden;
  border-right-width: 0;
  opacity: 0;
}

.desk__lore {
  flex-shrink: 0;
}

.stage {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
}

.stage__bar {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  min-height: 3.35rem;
  padding: 0.5rem 1.1rem;
  border-bottom: 1px solid var(--color-border);
  background: color-mix(in srgb, var(--color-bg-surface) 88%, transparent);
  backdrop-filter: blur(12px);
  transition: opacity var(--duration-leave) var(--ease-soft);
}

.desk--focus .stage__bar {
  background: var(--color-bg-canvas);
  border-bottom-color: transparent;
  opacity: 0.35;
}

.desk--focus .stage__bar:hover,
.desk--focus .stage__bar:focus-within {
  opacity: 1;
}

.stage__toc {
  display: none;
}

.stage__divider {
  width: 1px;
  height: 1.15rem;
  background: var(--color-border);
  margin-inline: 0.15rem;
}

.status-select {
  width: 5.5rem;
}

.find-anchor {
  position: absolute;
  top: 3.6rem;
  right: 1.25rem;
  z-index: 35;
}

.stage__crumb {
  min-width: 0;
  overflow: hidden;
  font-size: 0.88rem;
  color: var(--color-text-secondary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stage__crumb b {
  color: var(--color-text-primary);
}

.stage__spacer {
  flex: 1;
}

.stage__words {
  font-size: 0.85rem;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-secondary);
  white-space: nowrap;
}

.save-state {
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  min-width: 5.5rem;
  font-size: 0.85rem;
  white-space: nowrap;
  transition: color var(--duration-leave) var(--ease-soft);
}

.save-state svg {
  width: 0.95rem;
  height: 0.95rem;
}

.save-state--muted {
  color: var(--color-text-secondary);
}

.save-state--ok {
  color: var(--color-accent-text);
}

.save-state--warn {
  color: var(--color-warning);
}

.notice-wrap {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.75rem 1.25rem 0;
}

.notice {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem 0.75rem;
  max-width: calc(var(--measure-prose) + 4rem);
  margin: 0 auto;
  width: 100%;
  padding: 0.6rem 0.9rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  font-size: 0.88rem;
}

.notice > svg {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-text-secondary);
}

.notice--warn {
  border-color: color-mix(in srgb, var(--color-warning) 45%, var(--color-border));
  background: color-mix(in srgb, var(--color-warning) 8%, var(--color-bg-surface));
}

.notice--warn > svg {
  color: var(--color-warning);
}

.notice__text {
  flex: 1;
  min-width: 12rem;
}

.stage__scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.sheet {
  display: flex;
  flex-direction: column;
  max-width: calc(var(--editor-measure, var(--measure-prose)) + 6.5rem);
  margin: 1.75rem auto 20vh;
  padding: 2.75rem 3.25rem 3.25rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  background: var(--color-bg-surface);
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-sm);
  transition:
    opacity var(--duration-leave) var(--ease-soft),
    max-width var(--duration-panel) var(--ease-soft);
}

.sheet--loading {
  opacity: 0.45;
}

.sheet textarea {
  width: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  color: inherit;
  resize: none;
  overflow: hidden;
}

.sheet textarea:focus {
  outline: none;
}

.sheet textarea::placeholder {
  color: var(--color-text-secondary);
  opacity: 0.6;
}

.sheet__title {
  font-family: var(--font-serif);
  font-size: 1.72rem;
  font-weight: 700;
  line-height: 1.38;
  letter-spacing: -0.015em;
}

.sheet__synopsis {
  margin-top: 0.9rem;
  padding: 0.7rem 0.95rem !important;
  border-left: 3px solid color-mix(in srgb, var(--color-brand) 45%, var(--color-border)) !important;
  border-radius: 0 var(--radius-md) var(--radius-md) 0;
  background: color-mix(in srgb, var(--color-bg-soft) 52%, transparent) !important;
  font-size: 0.9rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.sheet__content {
  min-height: 50vh;
  margin-top: 1.75rem;
  font-family: var(--editor-font-family, var(--font-serif));
  font-size: var(--editor-font-size, 1.08rem);
  line-height: var(--editor-line-height, 2);
}

.sheet__nav {
  display: flex;
  align-items: stretch;
  justify-content: space-between;
  gap: 1rem;
  margin-top: 4rem;
  padding-top: 1.75rem;
  border-top: 1px dashed var(--color-border);
}

.sheet__nav-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.65rem;
  max-width: 48%;
  padding: 0.65rem 0.9rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.16s ease, transform 0.16s ease;
}

.sheet__nav-btn:hover:not(:disabled) {
  border-color: var(--color-brand);
  transform: translateY(-1px);
}

.sheet__nav-btn--next {
  text-align: right;
}

.sheet__nav-btn--create {
  border-style: dashed;
  color: var(--color-brand);
}

.sheet__nav-btn span {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.sheet__nav-btn small {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.sheet__nav-btn strong {
  font-size: 0.88rem;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sheet__nav-btn svg {
  width: 1rem;
  height: 1rem;
  flex-shrink: 0;
  color: var(--color-text-secondary);
}

.sheet__nav-btn--create svg {
  color: var(--color-brand);
}

.stage__foot {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  min-height: 2.15rem;
  padding: 0.25rem 1.25rem;
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  font-size: 0.76rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
  transition: opacity var(--duration-leave) var(--ease-soft);
}

.desk--focus .stage__foot {
  background: var(--color-bg-canvas);
  border-top-color: transparent;
  opacity: 0.35;
}

.desk--focus .stage__foot:hover {
  opacity: 1;
}

.goal {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
}

.goal__text b {
  color: var(--color-text-primary);
}

.goal__bar {
  display: inline-block;
  width: 4.5rem;
  height: 0.32rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.goal__bar i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--color-accent);
  transition: width 0.25s var(--ease-soft);
}

.goal__pct {
  color: var(--color-accent-text);
  font-weight: 600;
}

.stage__foot-sep {
  opacity: 0.45;
}

.stage__foot-hint {
  opacity: 0.75;
}

.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  clip: rect(0 0 0 0);
  white-space: nowrap;
}

/* 切章：旧稿淡出、新稿轻微上浮淡入，与全站过渡同一套曲线 */
.sheet-enter-active {
  transition:
    opacity var(--duration-enter) var(--ease-soft),
    transform var(--duration-enter) var(--ease-soft);
}

.sheet-leave-active {
  transition: opacity var(--duration-leave) var(--ease-soft);
}

.sheet-enter-from {
  opacity: 0;
  transform: translateY(4px);
}

.sheet-leave-to {
  opacity: 0;
}

.scrim-enter-active,
.scrim-leave-active {
  transition: opacity var(--duration-panel) var(--ease-soft);
}

.scrim-enter-from,
.scrim-leave-to {
  opacity: 0;
}

.desk__scrim {
  display: none;
}

@media (max-width: 900px) {
  .stage__toc {
    display: inline-grid;
  }

  .stage__rail-toggle,
  .stage__divider,
  .stage__foot-hint,
  .stage__foot-sep,
  .stage__foot-meta {
    display: none;
  }

  .desk__lore {
    position: fixed;
    inset: 0 0 0 auto;
    z-index: 32;
    box-shadow: var(--shadow-lg);
  }

  .desk--rail-collapsed .desk__rail {
    width: 16rem;
    opacity: 1;
  }

  .desk__rail {
    position: fixed;
    inset: 0 auto 0 0;
    z-index: 30;
    box-shadow: var(--shadow-lg);
    transform: translateX(-100%);
    transition: transform var(--duration-panel) var(--ease-soft);
  }

  .desk--rail-open .desk__rail {
    transform: none;
  }

  .desk__scrim {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 20;
    background: rgba(0, 0, 0, 0.32);
  }

  .stage__bar {
    gap: 0.5rem;
    padding-inline: 0.75rem;
  }

  .stage__words {
    display: none;
  }

  .sheet {
    margin: 0 auto;
    padding: 1.75rem 1.1rem 25vh;
    border: 0;
    border-radius: 0;
    background: transparent;
    box-shadow: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .sheet-enter-active,
  .sheet-leave-active,
  .scrim-enter-active,
  .scrim-leave-active,
  .desk__rail {
    transition: none;
  }
}
</style>
