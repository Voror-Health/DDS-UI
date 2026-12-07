// Light / dark / system switch shared by the VHP front ends (canonical copy: D:\VHP\voror\themes\ui).
//
// The dark theme is on when <html> has the class "vr-dark". Apps point PrimeVue 4's darkModeSelector at
// the same class; vhp-recordviewer (PrimeVue 3) also swaps its theme stylesheet in onChange.
// The choice is kept in localStorage under one key, so apps served from the same host share it.
// "system" follows the operating system and changes with it.

export type ThemeMode = 'light' | 'dark' | 'system'

export const THEME_STORAGE_KEY = 'vr-theme'
export const DARK_CLASS = 'vr-dark'

type Listener = (dark: boolean, mode: ThemeMode) => void

const listeners: Listener[] = []
let media: MediaQueryList | null = null

function systemPrefersDark(): boolean {
  return typeof window !== 'undefined' && !!window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches
}

function readStored(legacyKeys: string[]): ThemeMode {
  try {
    const v = localStorage.getItem(THEME_STORAGE_KEY)
    if (v === 'light' || v === 'dark' || v === 'system') return v
    // earlier per-app keys stored 'Light' / 'Dark'
    for (const key of legacyKeys) {
      const old = localStorage.getItem(key)
      if (old && /^dark$/i.test(old)) return 'dark'
      if (old && /^light$/i.test(old)) return 'light'
    }
  } catch {
    /* storage blocked: fall through */
  }
  return 'system'
}

let current: ThemeMode = 'system'

function apply(): void {
  const dark = current === 'dark' || (current === 'system' && systemPrefersDark())
  document.documentElement.classList.toggle(DARK_CLASS, dark)
  for (const l of listeners) l(dark, current)
}

/** Call once, as early as possible (before the app mounts) so the first paint has the right theme. */
export function initThemeMode(options: { legacyKeys?: string[]; onChange?: Listener } = {}): ThemeMode {
  if (options.onChange) listeners.push(options.onChange)
  current = readStored(options.legacyKeys ?? [])
  if (!media && typeof window !== 'undefined' && window.matchMedia) {
    media = window.matchMedia('(prefers-color-scheme: dark)')
    const onSystemChange = () => {
      if (current === 'system') apply()
    }
    if (media.addEventListener) media.addEventListener('change', onSystemChange)
    else media.addListener(onSystemChange)
  }
  apply()
  return current
}

export function getThemeMode(): ThemeMode {
  return current
}

export function isDark(): boolean {
  return document.documentElement.classList.contains(DARK_CLASS)
}

export function setThemeMode(mode: ThemeMode): void {
  current = mode
  try {
    localStorage.setItem(THEME_STORAGE_KEY, mode)
  } catch {
    /* ignore */
  }
  apply()
}

/** Quick toggle for a top-bar button: flips between light and dark (leaving "system"). */
export function toggleDark(): void {
  setThemeMode(isDark() ? 'light' : 'dark')
}

export function onThemeChange(listener: Listener): () => void {
  listeners.push(listener)
  return () => {
    const i = listeners.indexOf(listener)
    if (i >= 0) listeners.splice(i, 1)
  }
}

export const THEME_OPTIONS: { mode: ThemeMode; label: string; icon: string }[] = [
  { mode: 'light', label: 'Light', icon: 'fa-solid fa-sun' },
  { mode: 'dark', label: 'Dark', icon: 'fa-solid fa-moon' },
  { mode: 'system', label: 'System', icon: 'fa-solid fa-circle-half-stroke' },
]
