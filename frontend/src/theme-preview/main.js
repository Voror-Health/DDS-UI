// Dev-only theme preview (theme-preview.html): the real App.vue chrome, a sample page, no Casdoor or API.
import { createApp } from 'vue'
import { createRouter, createMemoryHistory } from 'vue-router'
import PrimeVue from 'primevue/config'
import Aura from '@primeuix/themes/aura'
import { definePreset } from '@primeuix/themes'
import ToastService from 'primevue/toastservice'
import ConfirmationService from 'primevue/confirmationservice'
import Tooltip from 'primevue/tooltip'
import Button from 'primevue/button'
import DataTable from 'primevue/datatable'
import Column from 'primevue/column'
import InputText from 'primevue/inputtext'
import Select from 'primevue/select'
import Tag from 'primevue/tag'
import Checkbox from 'primevue/checkbox'
import '@fortawesome/fontawesome-free/css/all.min.css'
import '../style.css'
import { vororPreset } from '../theme/voror-preset'
import { initThemeMode } from '../theme/voror-theme-mode'
import App from '../App.vue'
import Sample from './Sample.vue'
import menu from '../menu'

initThemeMode()
const router = createRouter({
  history: createMemoryHistory(),
  routes: menu.map((m) => ({ path: m.route, component: Sample })),
})
const app = createApp(App)
app.use(PrimeVue, { theme: { preset: definePreset(Aura, vororPreset), options: { darkModeSelector: '.vr-dark' } } })
app.use(ToastService).use(ConfirmationService).use(router)
app.directive('tooltip', Tooltip)
for (const [n, c] of Object.entries({ Button, DataTable, Column, InputText, Select, Tag, Checkbox })) app.component(n, c)
router.push('/services')
app.mount('#app')
