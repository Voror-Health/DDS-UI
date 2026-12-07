import { createApp } from 'vue'
import PrimeVue from 'primevue/config'
import Aura from '@primeuix/themes/aura'
import { definePreset } from '@primeuix/themes'
import ToastService from 'primevue/toastservice'
import ConfirmationService from 'primevue/confirmationservice'
import Tooltip from 'primevue/tooltip'

import Button from 'primevue/button'
import DataTable from 'primevue/datatable'
import Column from 'primevue/column'
import Dialog from 'primevue/dialog'
import InputText from 'primevue/inputtext'
import InputNumber from 'primevue/inputnumber'
import Textarea from 'primevue/textarea'
import Select from 'primevue/select'
import MultiSelect from 'primevue/multiselect'
import Checkbox from 'primevue/checkbox'
import RadioButton from 'primevue/radiobutton'
import ToggleSwitch from 'primevue/toggleswitch'
import DatePicker from 'primevue/datepicker'
import Tag from 'primevue/tag'
import Tabs from 'primevue/tabs'
import TabList from 'primevue/tablist'
import Tab from 'primevue/tab'
import TabPanels from 'primevue/tabpanels'
import TabPanel from 'primevue/tabpanel'
import ProgressSpinner from 'primevue/progressspinner'
import Message from 'primevue/message'
import Panel from 'primevue/panel'

import '@fortawesome/fontawesome-free/css/all.min.css'
import './style.css'
import { vororPreset } from './theme/voror-preset'
import { initThemeMode } from './theme/voror-theme-mode'

import App from './App.vue'
import router from './router'
import Casdoor from './services/casdoor'

// Voror theme (canonical copy: D:\VHP\voror\themes\ui): Aura with the Voror navy palette, light and
// dark. Dark mode is the shared `vr-dark` class on <html>, set before mounting so the first paint is right.
const DdsPreset = definePreset(Aura, vororPreset)
initThemeMode()

const app = createApp(App)
app.use(PrimeVue, { theme: { preset: DdsPreset, options: { darkModeSelector: '.vr-dark' } } })
app.use(ToastService)
app.use(ConfirmationService)
app.directive('tooltip', Tooltip)

const components = {
  Button, DataTable, Column, Dialog, InputText, InputNumber, Textarea, Select, MultiSelect, Checkbox,
  RadioButton, ToggleSwitch, DatePicker, Tag, Tabs, TabList, Tab, TabPanels, TabPanel, ProgressSpinner,
  Message, Panel,
}
for (const [name, component] of Object.entries(components)) {
  app.component(name, component)
}

app.use(router)

// log in with Casdoor first; only mount once we hold a token
Casdoor.init()
  .then(() => app.mount('#app'))
  .catch((e) => {
    document.getElementById('app').innerHTML =
      '<div style="font-family:sans-serif;padding:3rem;text-align:center"><h2>Unable to log in</h2><p></p>' +
      '<p><a href="">Try again</a></p></div>'
    document.querySelector('#app p').textContent = e?.message || String(e)
  })
