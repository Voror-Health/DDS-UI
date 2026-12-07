<template>
  <div class="layout" :class="{ collapsed }">
    <aside class="sidebar vr-sidebar">
      <div class="vr-sidebar-brand">
        <img :src="logo" alt="" />
        <div class="vr-brand-text">
          <span class="vr-brand-name">Data Service Manager</span>
          <span class="vr-brand-org">Voror Health</span>
        </div>
        <button class="collapse-btn" :title="collapsed ? 'Expand menu' : 'Collapse menu'" @click="toggleCollapsed">
          <i :class="collapsed ? 'fa-solid fa-angles-right' : 'fa-solid fa-angles-left'"></i>
        </button>
      </div>
      <nav class="vr-nav">
        <RouterLink v-for="item in menu" :key="item.route" :to="item.route" class="vr-nav-item"
                    :class="{ active: isActive(item.route) }" :title="item.caption">
          <i :class="item.icon"></i>
          <span>{{ item.caption }}</span>
        </RouterLink>
      </nav>
      <div class="vr-sidebar-footer"><i class="fa-solid fa-code-branch"></i>Voror Health Platform · open source</div>
    </aside>

    <div class="main">
      <header class="vr-topbar">
        <span class="vr-topbar-title">DDS UI</span>
        <span class="vr-spacer"></span>
        <button class="vr-icon-btn" :title="dark ? 'Light theme' : 'Dark theme'"
                :aria-label="dark ? 'Switch to light theme' : 'Switch to dark theme'" @click="toggleDark">
          <i :class="dark ? 'fa-solid fa-sun' : 'fa-solid fa-moon'"></i>
        </button>
        <div ref="profileWrapper" class="profile-wrapper">
          <button class="vr-icon-btn vr-user" aria-label="profile" @click="showProfile = !showProfile">
            <span class="vr-avatar">{{ initials }}</span>
            <span v-if="userName" class="vr-user-name">{{ userName }}</span>
            <Tag v-if="isAdmin" value="admin" severity="secondary" />
            <i class="fa-solid fa-chevron-down caret"></i>
          </button>
          <div v-if="showProfile" class="vr-popover">
            <span class="vr-popover-label">Theme</span>
            <div class="vr-theme-switch" role="group" aria-label="Theme">
              <button v-for="o in THEME_OPTIONS" :key="o.mode" type="button" :aria-pressed="mode === o.mode"
                      @click="chooseTheme(o.mode)">
                <i :class="o.icon"></i>{{ o.label }}
              </button>
            </div>
          </div>
        </div>
        <button class="vr-icon-btn" title="Logout" aria-label="Logout" @click="logout">
          <i class="fa-solid fa-right-from-bracket"></i>
        </button>
      </header>
      <main class="content">
        <RouterView :key="$route.fullPath" />
      </main>
    </div>

    <Toast position="top-right" />
    <ConfirmDialog />
  </div>
</template>

<script setup>
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import Toast from 'primevue/toast'
import ConfirmDialog from 'primevue/confirmdialog'
import menu from './menu'
import Casdoor from './services/casdoor'
import logo from './assets/vhp-logo-white.png'
import { THEME_OPTIONS, getThemeMode, isDark, onThemeChange, setThemeMode, toggleDark } from './theme/voror-theme-mode'

const route = useRoute()
const userName = Casdoor.userName()
const isAdmin = Casdoor.isAdmin()

function readCollapsed() {
  try {
    return localStorage.getItem('dds_ui_menu_collapsed') === '1'
  } catch {
    return false
  }
}
const collapsed = ref(readCollapsed())

function toggleCollapsed() {
  collapsed.value = !collapsed.value
  try {
    localStorage.setItem('dds_ui_menu_collapsed', collapsed.value ? '1' : '0')
  } catch {
    /* ignore */
  }
}

// sub-pages highlight their parent menu entry
const parents = {
  '/serviceEdit': '/services',
  '/exchangeAudit': '/services',
  '/systemEdit': '/systems',
}
const activeRoot = computed(() => {
  const p = route.path
  for (const [prefix, parent] of Object.entries(parents)) {
    if (p.startsWith(prefix)) return parent
  }
  return p
})

function isActive(r) {
  return activeRoot.value === r || activeRoot.value.startsWith(r + '/')
}

const initials = computed(() => {
  const parts = (userName || '').trim().split(/[s._-]+/).filter(Boolean)
  if (!parts.length) return '?'
  return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase()
})

// theme: light / dark / system, shared with the other VHP apps on this host (theme/voror-theme-mode.ts)
const showProfile = ref(false)
const profileWrapper = ref(null)
const mode = ref(getThemeMode())
const dark = ref(isDark())
const stopTheme = onThemeChange((d, m) => {
  dark.value = d
  mode.value = m
})
function chooseTheme(m) {
  setThemeMode(m)
  showProfile.value = false
}
function onDocumentClick(e) {
  if (showProfile.value && profileWrapper.value && !profileWrapper.value.contains(e.target)) showProfile.value = false
}
onMounted(() => document.addEventListener('click', onDocumentClick))
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocumentClick)
  stopTheme()
})

function logout() {
  Casdoor.logout()
}
</script>

<style scoped>
.profile-wrapper {
  position: relative;
}
.caret {
  font-size: 0.7rem !important;
  opacity: 0.6;
}
</style>
