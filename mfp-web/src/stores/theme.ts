import { defineStore } from 'pinia'

export type ThemeMode = 'light' | 'dark'

const STORAGE_KEY = 'mfp_theme'

/** 同步应用到 <html>，供 main.ts 在挂载前调用，避免刷新时主题闪烁 */
export function applyTheme(mode: ThemeMode) {
  const el = document.documentElement
  if (mode === 'dark') el.setAttribute('data-theme', 'dark')
  else el.removeAttribute('data-theme')
}

const saved = (): ThemeMode => (localStorage.getItem(STORAGE_KEY) === 'dark' ? 'dark' : 'light')

export const useThemeStore = defineStore('theme', {
  state: () => ({
    mode: saved() as ThemeMode
  }),
  getters: {
    isDark: (s) => s.mode === 'dark'
  },
  actions: {
    set(mode: ThemeMode) {
      this.mode = mode
      localStorage.setItem(STORAGE_KEY, mode)
      applyTheme(mode)
    },
    toggle() {
      this.set(this.mode === 'light' ? 'dark' : 'light')
    },
    /** 挂载后调用，确保 store 状态与 DOM 一致 */
    init() {
      applyTheme(this.mode)
    }
  }
})
