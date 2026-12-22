export type ThemeMode = 'light' | 'paper' | 'dark'

export interface ThemePreset {
  id: ThemeMode
  label: string
  icon: string
  /** 主题预览主色（仅用于色块展示） */
  swatch: string
}

/**
 * 颜色主题注册表（与 src/styles/themes/ 一一对应）。
 * 新增主题时在此追加一项并在 styles/themes/ 下注册 [data-theme='...'] 即可。
 */
export const THEME_PRESETS: readonly ThemePreset[] = [
  { id: 'light', label: '浅色', icon: 'lucide:sun', swatch: '#f6f3ec' },
  { id: 'paper', label: '纸张', icon: 'lucide:book-open', swatch: '#ede3cf' },
  { id: 'dark', label: '深色', icon: 'lucide:moon', swatch: '#1c1916' },
] as const

const THEME_KEY = 'nebula-scribe-theme'
const THEME_IDS = new Set<string>(THEME_PRESETS.map((item) => item.id))

const isThemeMode = (value: string | null): value is ThemeMode => {
  return value !== null && THEME_IDS.has(value)
}

export const getThemePreset = (theme: ThemeMode): ThemePreset => {
  return THEME_PRESETS.find((item) => item.id === theme) ?? THEME_PRESETS[0]!
}

export const getStoredTheme = (): ThemeMode | null => {
  const saved = window.localStorage.getItem(THEME_KEY)
  return isThemeMode(saved) ? saved : null
}

export const getSystemTheme = (): ThemeMode => {
  return window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

export const applyTheme = (theme: ThemeMode): void => {
  document.documentElement.dataset.theme = theme
}

export const setTheme = (theme: ThemeMode): void => {
  applyTheme(theme)
  window.localStorage.setItem(THEME_KEY, theme)
}

export const initTheme = (): ThemeMode => {
  const theme = getStoredTheme() ?? getSystemTheme()
  applyTheme(theme)
  return theme
}
