<template>
  <div>
    <div v-if="!list" class="loading"><i class="fa-solid fa-spinner spin"></i> Checking...</div>
    <template v-else>
      <!-- the checklist -->
      <div class="filters">
        <Message v-if="list.live" severity="success" class="grow">Live: every bundle is being sent.</Message>
        <Message v-else-if="list.ready" severity="success" class="grow">Every check passes. Go live when the receiver is ready.</Message>
        <Message v-else severity="info" class="grow">{{ todo }} of {{ required }} checks still to do before it can go live. Work down the list; each section below says how.</Message>
        <Button v-if="admin && !list.live" label="Go live" icon="fa-solid fa-rocket" size="small" :disabled="!list.ready"
                @click="ask('Go live', 'Starts sending bundles to the receiver, in order, from the first one. Data received so far goes first.', goLive)" />
        <Button label="Check again" icon="fa-solid fa-rotate" size="small" outlined :loading="checking" @click="check" />
      </div>
      <DataTable :value="list.items" size="small" class="mt-1">
        <Column header="" style="width: 2rem">
          <template #body="{ data }">
            <i v-if="data.status === 'ok'" class="fa-solid fa-circle-check ok" />
            <i v-else-if="data.status === 'problem'" class="fa-solid fa-circle-xmark err" />
            <i v-else-if="data.status === 'todo'" class="fa-regular fa-circle muted" />
            <i v-else class="fa-solid fa-circle-info muted" />
          </template>
        </Column>
        <Column header="Check">
          <template #body="{ data }"><span :class="{ bold: data.status !== 'ok' }">{{ data.title }}</span>
            <span v-if="!data.required && data.key !== 'live'" class="muted"> (optional)</span></template>
        </Column>
        <Column header="Now">
          <template #body="{ data }">
            <div>{{ data.detail }}</div>
            <div v-if="data.advice && data.status !== 'ok'" class="muted"><i class="fa-solid fa-lightbulb"></i> {{ data.advice }}</div>
          </template>
        </Column>
      </DataTable>

      <!-- 1 delivery settings, as a form -->
      <Panel header="Delivery settings" toggleable class="mt-1">
        <p class="muted" style="margin-top: 0">How bundles reach the receiver. Test the connection before saving; nothing is saved until you do, and every save is a new version.</p>
        <div class="grid-3">
          <div class="field">
            <label>Acknowledgement level</label>
            <Select v-model="form.ackLevel" :options="['NONE', 'DELIVERED', 'COMMITTED']" :disabled="!admin" />
            <div class="muted">{{ levelHelp[form.ackLevel] }}</div>
          </div>
          <div class="field"><label>File prefix (optional)</label><InputText v-model="form.filePrefix" :placeholder="list.configName" :disabled="!admin" /></div>
          <div class="field"><label>Give up after (failed attempts of one bundle)</label><InputNumber v-model="form.maxAttempts" :min="1" :disabled="!admin" /></div>
        </div>
        <div class="field">
          <label>The receiver's PGP public key (bundles are encrypted to it)</label>
          <Textarea v-model="form.pgpKey" rows="4" class="w-full mono" placeholder="-----BEGIN PGP PUBLIC KEY BLOCK-----" :disabled="!admin" />
        </div>
        <h3>Their SFTP server</h3>
        <div class="grid-3">
          <div class="field"><label>Host</label><InputText v-model="form.host" class="w-full" :disabled="!admin" /></div>
          <div class="field"><label>Port</label><InputNumber v-model="form.port" :min="1" :max="65535" :useGrouping="false" :disabled="!admin" /></div>
          <div class="field"><label>User</label><InputText v-model="form.username" class="w-full" :disabled="!admin" /></div>
          <div class="field"><label>Folder the bundles go to</label><InputText v-model="form.path" class="w-full mono" placeholder="/incoming" :disabled="!admin" /></div>
          <div class="field"><label>Login (config row)</label><div class="mono">{{ form.credential }}</div></div>
        </div>
        <div class="field">
          <label>Their host key (pinned: a server with another key is refused). Leave it empty and Test connection to read it from the server, then confirm its fingerprint with the receiver.</label>
          <InputText v-model="form.hostKey" class="w-full mono" placeholder="ssh-ed25519 AAAA..." :disabled="!admin" />
        </div>
        <template v-if="form.ackLevel === 'COMMITTED'">
          <h3>Their agent's acknowledgements (COMMITTED)</h3>
          <div class="field">
            <Checkbox v-model="form.agentKeySame" binary inputId="same" :disabled="!admin" />
            <label for="same" class="ml-1">The agent signs with the same key as above (as the agent does by default)</label>
          </div>
          <div v-if="!form.agentKeySame" class="field">
            <label>The agent's PGP public key</label>
            <Textarea v-model="form.agentKey" rows="4" class="w-full mono" :disabled="!admin" />
          </div>
          <div class="grid-3">
            <div class="field"><label>Folder its acknowledgements are in</label><InputText v-model="form.ackPath" class="w-full mono" placeholder="/acks" :disabled="!admin" /></div>
            <div class="field"><label>Read them every (seconds)</label><InputNumber v-model="form.ackPoll" :min="5" :disabled="!admin" /></div>
            <div class="field"><label>Alert if none after (minutes)</label><InputNumber v-model="form.ackOverdue" :min="1" :disabled="!admin" /></div>
          </div>
        </template>
        <h3>Bundles and alerts</h3>
        <div class="grid-3">
          <div class="field"><label>At most batches per bundle</label><InputNumber v-model="form.maxBatches" :min="1" :disabled="!admin" /></div>
          <div class="field"><label>At most MB per bundle</label><InputNumber v-model="form.maxMb" :min="1" :disabled="!admin" /></div>
          <div class="field"><label>Send a part bundle after (seconds)</label><InputNumber v-model="form.maxWait" :min="1" :disabled="!admin" /></div>
          <div class="field"><label>Alert if data waits unsent for (minutes)</label><InputNumber v-model="form.backlog" :min="1" :disabled="!admin" /></div>
        </div>
        <div v-if="admin" class="filters">
          <Button label="Test connection" icon="fa-solid fa-plug" size="small" outlined :loading="testing" @click="test" />
          <InputText v-model="settingsReason" placeholder="Why (to save)" class="grow" />
          <Button label="Save settings" icon="fa-solid fa-check" size="small" :loading="saving" :disabled="settingsReason.trim().length < 5" @click="saveSettings" />
        </div>
        <Message v-if="probe" :severity="probe.ok ? 'success' : 'warn'" class="mt-1">
          <div v-for="(n, i) in probe.notes" :key="i">{{ n }}</div>
          <Button v-if="probe.hostKey && probe.keyMatches !== true" label="Use this host key" size="small" class="mt-1"
                  severity="warn" @click="form.hostKey = probe.hostKey" />
        </Message>
      </Panel>

      <!-- 2 the SFTP login -->
      <Panel header="SFTP login" toggleable class="mt-1">
        <p v-if="credential" style="margin-top: 0">
          <span v-if="credential.kind === 'key'">A key the VHP generated. The receiver must authorise this public key for their SFTP user:</span>
          <span v-else-if="credential.kind === 'password'">A password (it can be replaced, never read back).</span>
          <span v-else class="bold">None yet.</span>
          <span class="muted"> Config row {{ credential.row }} (app_id vhp-subscriber).</span>
        </p>
        <div v-if="credential?.publicKey" class="filters">
          <pre class="mono grow" style="white-space: pre-wrap; word-break: break-all; margin: 0">{{ credential.publicKey }}</pre>
          <Button label="Copy" icon="fa-solid fa-copy" size="small" outlined @click="copy(credential.publicKey)" />
        </div>
        <div v-if="admin" class="filters mt-1">
          <Button label="Generate a key" icon="fa-solid fa-key" size="small" :outlined="credential?.kind !== 'none'"
                  @click="ask('Generate a key', 'A new Ed25519 key pair for this subscriber\'s SFTP login. It replaces any login it had: the receiver must authorise the new public key.', generateKey)" />
          <InputText v-model="password" type="password" placeholder="or the password they gave you" autocomplete="new-password" />
          <Button label="Set password" size="small" outlined :disabled="password.length < 8"
                  @click="ask('Set the SFTP password', 'Replaces any login it had. It is kept in the config row and never shown again.', setPassword)" />
        </div>
      </Panel>

      <!-- 3 the pipeline -->
      <Panel header="Pipeline" toggleable class="mt-1">
        <h3 style="margin-top: 0">The subscriber's config rows</h3>
        <p class="muted">db_subscriber '{{ list.configName }}' (Compass v2, delivered by vhp-subscriber with id {{ list.id }}) and
          global/db_subscriber_transform:{{ list.configName }}, a copy of another subscriber's with its own database.</p>
        <div class="grid-3">
          <div class="field"><label>Cohort</label><Select v-model="rows.cohortType" :options="cohorts" editable :disabled="!admin" /></div>
          <div class="field"><Checkbox v-model="rows.pseudonymised" binary inputId="pseudo" :disabled="!admin" /><label for="pseudo" class="ml-1">Pseudonymised</label></div>
          <div class="field"><Checkbox v-model="rows.excludeTestPatients" binary inputId="tests" :disabled="!admin" /><label for="tests" class="ml-1">Leave out test patients</label></div>
        </div>
        <div class="field"><label>Description</label><InputText v-model="rows.description" class="w-full" :disabled="!admin" /></div>
        <Button v-if="admin" label="Save the config rows" icon="fa-solid fa-check" size="small"
                @click="ask('Save the config rows', 'Writes the subscriber\'s db_subscriber row and, if it has none, its transform row. Running queue readers use them within 6 minutes.', saveRows)" />

        <h3>Its transform database</h3>
        <p class="muted">The DDS UI can't create databases. Give this SQL to someone who can, on the server the transform row names; the check above turns green once it's there.</p>
        <Button label="Transform database SQL" icon="fa-solid fa-database" size="small" outlined @click="showSql" />

        <h3>Its own queue and queue reader</h3>
        <p class="muted">A routing entry for its batches, its own queue ({{ list.exchange }}-&lt;route key&gt;) and a queue reader for it, copied from this system's
          subscriber reader. Then an outage at this subscriber holds up no one else.</p>
        <div v-if="admin" class="filters">
          <span class="field-inline"><label>Route key</label><InputText v-model="routeKey" :disabled="!!list.routeKey" /></span>
          <Button label="Wire the pipeline" icon="fa-solid fa-diagram-project" size="small"
                  @click="ask('Wire the pipeline', 'Adds the routing entry (before the other ' + list.exchange + ' entries), declares and binds the queue and adds its queue reader\'s config. Each part only if it is missing. Running readers use the routing within 6 minutes.', wire)" />
        </div>
        <template v-if="list.reader && !itemOk('readerRunning')">
          <div v-if="list.queueServers.length && admin" class="filters mt-1">
            <span class="field-inline"><label>Start {{ list.reader }} on</label>
              <Select v-model="server" :options="list.queueServers" :optionLabel="(s) => 'QR' + s" /></span>
            <Button label="Start" icon="fa-solid fa-play" size="small" :disabled="!server"
                    @click="ask('Start ' + list.reader, 'Starts the queue reader on QR' + server + ', as Queue Server Admin does.', startReader)" />
          </div>
          <div v-else class="filters mt-1">
            <span>Start it on the queue reader host:</span>
            <code class="mono">{{ list.readerCommand }}</code>
            <Button icon="fa-solid fa-copy" size="small" severity="secondary" text @click="copy(list.readerCommand)" />
          </div>
        </template>
      </Panel>

      <!-- 4 DataSteward -->
      <Panel header="DataSteward project" toggleable class="mt-1">
        <p style="margin-top: 0">Which publishers' data this subscriber gets, under which agreement and dates, is set in DataSteward, in a project with config name
          <span class="mono">{{ list.configName }}</span>. The check asks DataSteward the same question the pipeline asks.</p>
        <a v-if="list.projectLink" :href="list.projectLink" target="_blank" rel="noopener"><i class="fa-solid fa-up-right-from-square"></i> Open the project in DataSteward</a>
      </Panel>

      <!-- 5 first load -->
      <Panel header="First load" toggleable class="mt-1">
        <p class="muted" style="margin-top: 0">Queues each publisher's whole record for this subscriber (the queue reader's SubscriberFullLoad). Its data waits in
          vhp-subscriber until Go live.
          <span v-if="list.firstLoadFrom && new Date(list.firstLoadFrom) > new Date()" class="bold">The pipeline changed at {{ formatYYYYMMDDHHMMSS(list.pipelineChangedAt) }}:
            readers use it from {{ formatYYYYMMDDHHMMSS(list.firstLoadFrom) }}.</span></p>
        <DataTable :value="list.publishers" size="small" stripedRows>
          <Column field="odsCode" header="ODS" />
          <Column field="name" header="Publisher" />
          <Column header="Service"><template #body="{ data }">{{ data.serviceName || '-' }}</template></Column>
          <Column header="In the project">
            <template #body="{ data }"><i :class="data.inProject ? 'fa-solid fa-check ok' : 'fa-solid fa-xmark err'" /></template>
          </Column>
          <Column header="">
            <template #body="{ data }">
              <Button v-if="admin && data.serviceId" label="Queue first load" size="small" outlined :disabled="!data.inProject"
                      @click="ask('First load of ' + data.odsCode, 'Queues ' + data.odsCode + '\'s whole record for ' + list.configName + '.', firstLoad(data.serviceId))" />
            </template>
          </Column>
        </DataTable>
        <p v-if="!list.publishers.length" class="muted">The project has no publishers yet.</p>
      </Panel>

      <!-- 6 what the receiver needs -->
      <Panel header="Receiver kit" toggleable class="mt-1">
        <p style="margin-top: 0">What to send the receiving organisation: the VHP's public key (they check every bundle with it), the file format, and a
          ready agent.json if they run our agent. None of it is secret.</p>
        <div class="filters">
          <Button label="VHP public key" icon="fa-solid fa-download" size="small" outlined @click="download('vhp')" />
          <Button label="agent.json" icon="fa-solid fa-download" size="small" outlined @click="download('agent')" />
          <Button label="FILE-FORMAT.md" icon="fa-solid fa-download" size="small" outlined @click="download('format')" />
          <span v-if="kit" class="muted">VHP key fingerprint <span class="mono">{{ kit.vhpFingerprint }}</span></span>
        </div>
        <p v-if="kit" class="muted">{{ kit.notes }}</p>
      </Panel>
    </template>

    <!-- every change: a reason, kept with the user's name -->
    <Dialog v-model:visible="askVisible" modal :header="askTitle" :style="{ width: '40rem' }">
      <p>{{ askHelp }}</p>
      <div class="field">
        <label>Why (kept with the action, with your name)</label>
        <InputText v-model="reason" class="w-full" autofocus />
      </div>
      <template #footer>
        <Button label="Cancel" outlined @click="askVisible = false" />
        <Button :label="askTitle" :loading="acting" :disabled="reason.trim().length < 5" @click="doAsk" />
      </template>
    </Dialog>

    <Dialog v-model:visible="sqlVisible" modal header="Transform database SQL" :style="{ width: '60rem' }">
      <pre class="mono scroll-400">{{ sql }}</pre>
      <template #footer>
        <Button label="Download" icon="fa-solid fa-download" outlined @click="saveFile(sql, 'subscriber_transform_' + list.configName + '.sql', 'text/plain')" />
        <Button label="Close" @click="sqlVisible = false" />
      </template>
    </Dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { deliveryApi, setupApi } from '@/services/api'
import { saveFile } from '@/services/http'
import { formatYYYYMMDDHHMMSS } from '@/utils/format'
import { useNotify } from '@/utils/ui'
import { levelHelp } from '@/services/delivery'

const props = defineProps({ id: { type: [String, Number], required: true }, detail: { type: Object, required: true }, admin: Boolean })
const emit = defineEmits(['changed'])
const notify = useNotify()

const list = ref(null)
const checking = ref(false)
const credential = ref(null)
const kit = ref(null)
const required = computed(() => list.value.items.filter((i) => i.required).length)
const todo = computed(() => list.value.items.filter((i) => i.required && i.status !== 'ok').length)
const itemOk = (key) => list.value?.items.find((i) => i.key === key)?.status === 'ok'

async function check() {
  checking.value = true
  try {
    const [l, c] = await Promise.all([setupApi.checklist(props.id), deliveryApi.credential(props.id)])
    list.value = l
    credential.value = c
    form.credential = form.credential || c.row
    if (!routeKey.value) routeKey.value = l.routeKey || l.suggestedRouteKey
    if (l.subscriberRow && Object.keys(l.subscriberRow).length && !rowsTouched) Object.assign(rows, l.subscriberRow)
    deliveryApi.receiverKit(props.id).then((k) => (kit.value = k)).catch(() => (kit.value = null))
  } catch (e) {
    notify.error('The checks failed', e)
  } finally {
    checking.value = false
  }
}

// ---- the settings form: the JSON in force, with the form's fields over it (fields the form doesn't show, kex say, are kept)
const form = reactive({})
let base = {}
function fillForm() {
  try {
    base = props.detail.settings ? JSON.parse(props.detail.settings) : {}
  } catch {
    base = {}
  }
  const s = base
  Object.assign(form, {
    ackLevel: s.ack_level || 'DELIVERED',
    filePrefix: s.file_prefix || '',
    maxAttempts: s.retry?.max_attempts ?? 20,
    pgpKey: s.pgp?.public_key || '',
    host: s.sftp?.host || '',
    port: s.sftp?.port ?? 22,
    username: s.sftp?.username || '',
    path: s.sftp?.path || '',
    hostKey: s.sftp?.host_key || '',
    credential: s.sftp?.credential || '',
    agentKeySame: !s.ack?.public_key || s.ack?.public_key === s.pgp?.public_key,
    agentKey: s.ack?.public_key || '',
    ackPath: s.ack?.path || '',
    ackPoll: s.ack?.poll_seconds ?? 60,
    ackOverdue: s.alerts?.ack_overdue_minutes ?? 60,
    maxBatches: s.bundle?.max_batches ?? 1000,
    maxMb: Math.round((s.bundle?.max_bytes ?? 52428800) / 1048576),
    maxWait: s.bundle?.max_wait_seconds ?? 300,
    backlog: s.alerts?.backlog_minutes ?? 120,
  })
}
function settingsJson() {
  const s = JSON.parse(JSON.stringify(base))
  s.transport = 'sftp'
  s.ack_level = form.ackLevel
  if (form.filePrefix.trim()) s.file_prefix = form.filePrefix.trim()
  else delete s.file_prefix
  s.bundle = { ...(s.bundle || {}), max_batches: form.maxBatches, max_bytes: form.maxMb * 1048576, max_wait_seconds: form.maxWait }
  s.retry = { ...(s.retry || {}), max_attempts: form.maxAttempts }
  s.pgp = { ...(s.pgp || {}), public_key: form.pgpKey.trim() }
  s.sftp = { ...(s.sftp || {}), host: form.host.trim(), port: form.port, username: form.username.trim(), path: form.path.trim(),
    host_key: form.hostKey.trim(), credential: form.credential }
  s.alerts = { ...(s.alerts || {}), backlog_minutes: form.backlog }
  if (form.ackLevel === 'COMMITTED') {
    s.ack = { ...(s.ack || {}), public_key: (form.agentKeySame ? form.pgpKey : form.agentKey).trim(), path: form.ackPath.trim(), poll_seconds: form.ackPoll }
    s.alerts.ack_overdue_minutes = form.ackOverdue
  } else {
    delete s.ack
  }
  return s
}

const probe = ref(null)
const testing = ref(false)
async function test() {
  testing.value = true
  probe.value = null
  try {
    probe.value = await deliveryApi.testConnection(props.id, settingsJson())
  } catch (e) {
    notify.error('Test refused', e)
  } finally {
    testing.value = false
  }
}

const settingsReason = ref('')
const saving = ref(false)
async function saveSettings() {
  saving.value = true
  try {
    const r = await deliveryApi.saveSettings(props.id, settingsJson(), settingsReason.value.trim())
    notify.success('Settings saved', 'Version ' + r.version + ' is in force')
    settingsReason.value = ''
    emit('changed')
  } catch (e) {
    notify.error('Settings refused', e)
  } finally {
    saving.value = false
  }
}

// ---- config rows, routing, reader
const cohorts = ['all_patients', 'explicit_patients']
const rows = reactive({ cohortType: 'all_patients', pseudonymised: false, excludeTestPatients: true, description: '' })
let rowsTouched = false
watch(rows, () => (rowsTouched = true), { deep: true, flush: 'sync' })
const routeKey = ref('')
const server = ref(null)
const password = ref('')

// ---- one dialog for every change
const askVisible = ref(false)
const askTitle = ref('')
const askHelp = ref('')
const reason = ref('')
const acting = ref(false)
let askFn = null
function ask(title, help, fn) {
  askTitle.value = title
  askHelp.value = help
  reason.value = ''
  askFn = fn
  askVisible.value = true
}
async function doAsk() {
  acting.value = true
  try {
    const message = await askFn(reason.value.trim())
    notify.success(askTitle.value, message || 'Done')
    askVisible.value = false
    await check()
    emit('changed')
  } catch (e) {
    notify.error(askTitle.value + ' refused', e)
  } finally {
    acting.value = false
  }
}
const msg = (r) => r?.message
const goLive = async (why) => msg(await setupApi.act(props.id, 'goLive', { reason: why }))
const saveRows = async (why) => msg(await setupApi.configRows(props.id, { ...rows, reason: why }))
const wire = async (why) => msg(await setupApi.act(props.id, 'pipeline', { routeKey: routeKey.value.trim(), reason: why }))
const startReader = async (why) => msg(await setupApi.act(props.id, 'startReader', { server: server.value, reason: why }))
const firstLoad = (serviceId) => async (why) => msg(await setupApi.act(props.id, 'firstLoad', { serviceId, reason: why }))
async function generateKey(why) {
  credential.value = await deliveryApi.generateKey(props.id, why)
  return 'Send the receiver the public key shown, to authorise for their SFTP user.'
}
async function setPassword(why) {
  credential.value = await deliveryApi.setPassword(props.id, password.value, why)
  password.value = ''
  return 'Password kept in ' + credential.value.row
}
// ---- the transform SQL and the receiver kit
const sqlVisible = ref(false)
const sql = ref('')
async function showSql() {
  try {
    sql.value = await setupApi.transformSql(props.id)
    sqlVisible.value = true
  } catch (e) {
    notify.error('Failed to get the SQL', e)
  }
}
async function download(what) {
  try {
    const k = kit.value || (await deliveryApi.receiverKit(props.id))
    kit.value = k
    if (what === 'vhp') saveFile(k.vhpPublicKey, 'vhp-signing.asc', 'text/plain')
    else if (what === 'agent') saveFile(k.agentJson, 'agent.json', 'application/json')
    else saveFile(k.fileFormat, 'FILE-FORMAT.md', 'text/markdown')
  } catch (e) {
    notify.error('Save the settings first', e)
  }
}
async function copy(text) {
  try {
    await navigator.clipboard.writeText(text)
    notify.success('Copied', '')
  } catch {
    notify.warning('Copy failed', 'Select the text and copy it')
  }
}

watch(() => props.detail, fillForm, { immediate: true })
check()
</script>

<style scoped>
.grow {
  flex: 1;
}
h3 {
  font-size: 1rem;
  margin: 1rem 0 0.5rem;
}
</style>
