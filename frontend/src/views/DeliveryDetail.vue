<template>
  <div>
    <div class="page-header">
      <h1>
        <router-link to="/delivery" class="muted">Subscriber Delivery</router-link> /
        {{ detail ? detail.subscriber.configName : id }}
        <StateTag v-if="detail" :state="detail.subscriber.state" class="ml-1" />
      </h1>
      <span class="sub">{{ getDateDiffSimpleFromNow(loadedAt) }}</span>
      <div class="actions">
        <template v-if="admin && detail">
          <Button v-if="state !== 'paused'" label="Pause" icon="fa-solid fa-pause" severity="warn" size="small" outlined @click="ask('pause')" />
          <Button v-if="state === 'paused'" label="Resume" icon="fa-solid fa-play" severity="success" size="small" @click="ask('resume')" />
          <Button v-if="state !== 'paused'" label="Retry" icon="fa-solid fa-rotate-right" size="small"
                  :severity="state === 'failed' ? 'danger' : 'secondary'" :outlined="state !== 'failed'" @click="ask('retry')" />
          <Button label="Replay..." icon="fa-solid fa-backward" severity="secondary" size="small" outlined @click="ask('replay')" />
        </template>
        <Button label="Refresh" icon="fa-solid fa-rotate" severity="success" size="small" :loading="loading" @click="refresh" />
      </div>
    </div>

    <Message v-if="error" severity="error">{{ error }}</Message>
    <div v-else-if="!detail" class="loading"><i class="fa-solid fa-spinner spin"></i> Loading...</div>

    <template v-else>
      <Message v-if="auditTestOnly" severity="warn" class="mb-1">
        <span class="bold">Test system:</span> this subscriber's audit files go to a local folder (test only), not S3. See the Audit tab.
      </Message>
      <!-- what is wrong, and what to do about it -->
      <div class="card">
        <h2>Problems</h2>
        <p v-if="!detail.subscriber.problems.length" class="ok" style="margin: 0"><i class="fa-solid fa-check"></i> None: data is being delivered.</p>
        <Message v-for="p in detail.subscriber.problems" :key="p.kind" :severity="p.severity === 'ERROR' ? 'error' : 'warn'" class="mb-1">
          <div class="bold">{{ kindLabel[p.kind] || p.kind }}<span v-if="p.since" class="muted"> since {{ formatYYYYMMDDHHMM(p.since) }}</span></div>
          <div>{{ p.summary }}</div>
          <div class="mt-1"><i class="fa-solid fa-lightbulb"></i> {{ p.advice }}</div>
          <Button v-if="p.seq" :label="'Show bundle ' + p.seq" icon="fa-solid fa-box-open" size="small"
                  :severity="p.severity === 'ERROR' ? 'danger' : 'warn'" class="mt-1" @click="openBundle(p.seq)" />
        </Message>
      </div>

      <div class="card">
        <div class="grid-3">
          <div class="field"><label>Subscriber ID</label><div>{{ detail.subscriber.id }}</div></div>
          <div class="field"><label>Acknowledgement level</label><div v-tooltip="levelHelp[detail.subscriber.ackLevel]">{{ detail.subscriber.ackLevel || '-' }}
            <span v-if="detail.finishedState" class="muted">(a bundle is finished when {{ detail.finishedState }})</span></div></div>
          <div class="field"><label>Destination</label><div class="mono">{{ detail.subscriber.destination || '-' }}</div></div>
          <div class="field"><label>State</label><div>{{ detail.subscriber.state }}<span v-if="detail.subscriber.stateReason" class="muted"> - {{ detail.subscriber.stateReason }}</span></div></div>
          <div class="field"><label>Waiting to go in a bundle</label><div>{{ formatNumber(detail.subscriber.unbundled) }} batches
            <span v-if="detail.subscriber.oldestUnbundledAt" class="muted">(oldest {{ getDateDiffSimpleFromNow(detail.subscriber.oldestUnbundledAt) }})</span></div></div>
          <div class="field"><label>Bundles</label><div>
            <span v-for="(n, s) in detail.subscriber.bundles" :key="s" class="nowrap">{{ s }} {{ formatNumber(n) }}; </span>
            <span v-if="detail.subscriber.lastSeq" class="muted">last {{ detail.subscriber.lastSeq }}</span></div></div>
          <div class="field"><label>Last finished</label><div>{{ formatYYYYMMDDHHMMSS(detail.subscriber.lastFinishedAt) || '-' }}</div></div>
          <div class="field"><label>Settings</label><div>version {{ detail.subscriber.settingsVersion ?? '-' }}
            <span v-if="detail.settingsCreatedBy" class="muted">by {{ detail.settingsCreatedBy }}, {{ formatYYYYMMDDHHMM(detail.settingsCreatedAt) }}</span></div></div>
        </div>
      </div>

      <div class="card">
        <Tabs v-model:value="tab">
          <TabList>
            <Tab value="setup">Set-up</Tab>
            <Tab value="ledger">Ledger</Tab>
            <Tab value="settings">Settings</Tab>
            <Tab value="history">Who did what</Tab>
            <Tab value="lastData">Last data</Tab>
            <Tab value="audit">Audit</Tab>
          </TabList>
          <TabPanels>
            <!-- everything it needs, checked, with what to do about each (vhp-subscriber PLAN.md step 4b) -->
            <TabPanel value="setup">
              <DeliverySetup v-if="tab === 'setup'" :id="id" :detail="detail" :admin="admin" @changed="refresh" />
            </TabPanel>
            <!-- the bundles, newest first -->
            <TabPanel value="ledger">
              <div class="filters">
                <span class="field-inline">
                  <label>State</label>
                  <Select v-model="ledgerState" :options="stateOptions" optionLabel="label" optionValue="value" @change="loadLedger(true)" />
                </span>
                <span class="muted">Click a bundle for its events, the evidence and what is in it.</span>
              </div>
              <DataTable :value="bundles" size="small" stripedRows class="clickable-rows" @row-click="openBundle($event.data.seq)"
                         :rowClass="(b) => (b.lastError ? 'row-warn' : '')">
                <Column field="seq" header="Seq" />
                <Column header="State"><template #body="{ data }"><StateTag :state="data.state" /></template></Column>
                <Column header="Made"><template #body="{ data }"><span class="nowrap">{{ formatYYYYMMDDHHMMSS(data.createdAt) }}</span></template></Column>
                <Column field="batchCount" header="Batches" />
                <Column header="Size"><template #body="{ data }">{{ formatBytes(data.sentBytes) }}</template></Column>
                <Column header="Finished">
                  <template #body="{ data }"><span class="nowrap">{{ formatYYYYMMDDHHMMSS(data.committedAt || data.deliveredAt || data.handedOffAt) }}</span></template>
                </Column>
                <Column field="attempts" header="Attempts" />
                <Column header="Last error"><template #body="{ data }"><span class="err">{{ data.lastError }}</span></template></Column>
              </DataTable>
              <Button v-if="moreBundles" label="Older bundles" size="small" severity="secondary" outlined class="mt-1" @click="loadLedger(false)" />
            </TabPanel>

            <TabPanel value="settings">
              <p class="muted" style="margin-top: 0">The settings as JSON, for what the Set-up tab's form doesn't cover (e.g. <span class="mono">sftp.kex</span>).</p>
              <template v-if="!editing">
                <Message v-if="detail.settingsProblem" severity="error">{{ detail.settingsProblem }}</Message>
                <div class="filters">
                  <span class="muted">Secrets aren't here: <span class="mono">sftp.credential</span> names a config row (app_id vhp-subscriber) that holds them.</span>
                  <span class="spacer"></span>
                  <Button v-if="admin" label="Edit" icon="fa-solid fa-pen" size="small" @click="startEdit" />
                </div>
                <pre class="mono scroll-400">{{ detail.settings || '(none)' }}</pre>
              </template>
              <template v-else>
                <div class="field">
                  <label>Settings (JSON). They are checked before they are saved; the old version is kept.</label>
                  <Textarea v-model="draft" rows="18" class="w-full mono" />
                </div>
                <div class="field">
                  <label>Why</label>
                  <InputText v-model="draftReason" class="w-full" placeholder="e.g. receiver's new host key, ticket 1234" />
                </div>
                <Button label="Save" icon="fa-solid fa-check" size="small" :loading="saving" @click="saveSettings" />
                <Button label="Cancel" size="small" severity="secondary" outlined class="ml-1" @click="editing = false" />
              </template>
              <h2 class="mt-1">Earlier versions</h2>
              <DataTable :value="settingsHistory" size="small" stripedRows>
                <Column field="version" header="Version" />
                <Column header="Saved"><template #body="{ data }"><span class="nowrap">{{ formatYYYYMMDDHHMM(data.createdAt) }}</span></template></Column>
                <Column field="createdBy" header="By" />
                <Column field="reason" header="Why" />
                <Column header=""><template #body="{ data }">
                  <Tag v-if="data.inForce" value="in force" severity="success" />
                  <Button v-else label="View" size="small" severity="secondary" text @click="viewVersion = data" />
                </template></Column>
              </DataTable>
            </TabPanel>

            <TabPanel value="history">
              <DataTable :value="actions" size="small" stripedRows>
                <Column header="When"><template #body="{ data }"><span class="nowrap">{{ formatYYYYMMDDHHMMSS(data.at) }}</span></template></Column>
                <Column field="user" header="Who" />
                <Column field="action" header="What" />
                <Column field="reason" header="Why" />
                <Column header="Detail"><template #body="{ data }"><span class="mono muted">{{ data.detail }}</span></template></Column>
              </DataTable>
              <p v-if="!actions.length" class="muted">Nothing has been done to this subscriber from here yet.</p>
            </TabPanel>

            <TabPanel value="lastData">
              <p class="muted">The newest exchange per publisher that the subscriber has, as far as its acknowledgement level can tell.</p>
              <DataTable :value="lastData" size="small" stripedRows>
                <Column header="Publisher"><template #body="{ data }"><span class="mono">{{ data.serviceId }}</span></template></Column>
                <Column header="Extract cut-off"><template #body="{ data }">{{ formatYYYYMMDDHHMM(data.extractCutoff) }}</template></Column>
                <Column header="Extract date"><template #body="{ data }">{{ formatYYYYMMDDHHMM(data.extractDate) }}</template></Column>
                <Column header="Subscriber has it since"><template #body="{ data }">{{ formatYYYYMMDDHHMMSS(data.writtenAt) }}</template></Column>
              </DataTable>
            </TabPanel>
            <TabPanel value="audit">
              <DeliveryAudit v-if="tab === 'audit'" :id="id" :admin="admin" />
            </TabPanel>
          </TabPanels>
        </Tabs>
      </div>
    </template>

    <!-- one bundle -->
    <Dialog v-model:visible="bundleVisible" modal :header="bundle ? 'Bundle ' + bundle.bundle.seq : 'Bundle'" :style="{ width: '70rem' }">
      <div v-if="!bundle" class="loading"><i class="fa-solid fa-spinner spin"></i> Loading...</div>
      <template v-else>
        <div class="grid-3">
          <div class="field"><label>State</label><div><StateTag :state="bundle.bundle.state" /></div></div>
          <div class="field"><label>File</label><div class="mono">{{ bundle.bundle.fileName }}</div></div>
          <div class="field"><label>Batches</label><div>{{ bundle.bundle.batchCount }} (intake {{ bundle.bundle.firstIntakeSeq }}-{{ bundle.bundle.lastIntakeSeq }})</div></div>
          <div class="field"><label>Attempts</label><div>{{ bundle.bundle.attempts }}<span v-if="bundle.bundle.nextAttemptAt" class="muted"> - next {{ formatYYYYMMDDHHMMSS(bundle.bundle.nextAttemptAt) }}</span></div></div>
          <div class="field"><label>SHA-256 as sent</label><div class="mono" style="word-break: break-all">{{ bundle.sentSha256 }}</div></div>
          <div class="field"><label>Settings version</label><div>{{ bundle.bundle.settingsVersion }}</div></div>
        </div>
        <Message v-if="bundle.bundle.lastError" severity="error">Last error: {{ bundle.bundle.lastError }}</Message>
        <h2>What happened</h2>
        <DataTable :value="bundle.events" size="small" stripedRows>
          <Column header="When"><template #body="{ data }"><span class="nowrap">{{ formatYYYYMMDDHHMMSS(data.at) }}</span></template></Column>
          <Column field="event" header="Event" />
          <Column field="detail" header="Detail" />
        </DataTable>
        <h2 class="mt-1">Evidence</h2>
        <p v-if="!bundle.evidence.length" class="muted">None yet.</p>
        <Panel v-for="(ev, i) in bundle.evidence" :key="i" :header="ev.kind + ' - ' + formatYYYYMMDDHHMMSS(ev.at)" toggleable collapsed class="mb-1">
          <pre class="mono scroll-200">{{ JSON.stringify(ev.detail, null, 2) }}</pre>
        </Panel>
        <div class="grid-2 mt-1">
          <div>
            <h2>Publishers</h2>
            <DataTable :value="bundle.publishers" size="small" stripedRows>
              <Column header="Service"><template #body="{ data }"><span class="mono">{{ data.serviceId }}</span></template></Column>
              <Column field="batches" header="Batches" />
            </DataTable>
          </div>
          <div>
            <h2>Rows</h2>
            <DataTable :value="rowCounts" size="small" stripedRows>
              <Column field="table" header="Table" />
              <Column field="upserts" header="Upserts" />
              <Column field="deletes" header="Deletes" />
            </DataTable>
          </div>
        </div>
      </template>
      <template #footer><Button label="Close" @click="bundleVisible = false" /></template>
    </Dialog>

    <!-- an action, with its reason -->
    <Dialog v-model:visible="actionVisible" modal :header="actionLabel[action] + ' ' + (detail ? detail.subscriber.configName : '')" :style="{ width: '40rem' }">
      <p>{{ actionHelp[action] }}</p>
      <div v-if="action === 'replay'" class="field">
        <label>Send again from bundle</label>
        <InputNumber v-model="fromSeq" :min="1" :max="detail?.subscriber.lastSeq || 1" :useGrouping="false" />
        <span class="muted">to {{ detail?.subscriber.lastSeq }}</span>
      </div>
      <div class="field">
        <label>Why (kept with the action, with your name)</label>
        <InputText v-model="reason" class="w-full" autofocus />
      </div>
      <template #footer>
        <Button label="Cancel" severity="secondary" outlined @click="actionVisible = false" />
        <Button :label="actionLabel[action]" :loading="acting" :disabled="reason.trim().length < 5 || (action === 'replay' && !fromSeq)" @click="doAction" />
      </template>
    </Dialog>

    <Dialog v-model:visible="viewVersionVisible" modal :header="viewVersion ? 'Settings version ' + viewVersion.version : ''" :style="{ width: '50rem' }">
      <pre class="mono scroll-400">{{ viewVersion?.settings }}</pre>
    </Dialog>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { deliveryApi } from '@/services/api'
import { errorMessage } from '@/services/http'
import { formatBytes, formatNumber, formatYYYYMMDDHHMM, formatYYYYMMDDHHMMSS, getDateDiffSimpleFromNow } from '@/utils/format'
import { isAdmin, useNotify } from '@/utils/ui'
import StateTag from '@/components/DeliveryStateTag.vue'
import DeliverySetup from '@/components/DeliverySetup.vue'
import DeliveryAudit from '@/components/DeliveryAudit.vue'
import { actionHelp, actionLabel, kindLabel, levelHelp } from '@/services/delivery'

const route = useRoute()
const notify = useNotify()
const admin = isAdmin()
const id = computed(() => route.params.id)

const detail = ref(null)
const error = ref(null)
const loading = ref(false)
const loadedAt = ref(null)
const state = computed(() => detail.value?.subscriber.state)
// a new or paused subscriber opens on its Set-up tab
const tab = ref(route.query.tab || 'ledger')

const PAGE = 50
const bundles = ref([])
const moreBundles = ref(false)
const ledgerState = ref('')
const stateOptions = [
  { value: '', label: 'All' },
  { value: 'staged', label: 'staged (not sent)' },
  { value: 'handed_off', label: 'handed_off' },
  { value: 'delivered', label: 'delivered' },
  { value: 'committed', label: 'committed' },
]
const settingsHistory = ref([])
const actions = ref([])
const lastData = ref([])
const auditTestOnly = ref(false)

async function refresh() {
  loading.value = true
  try {
    detail.value = await deliveryApi.detail(id.value)
    if (!route.query.tab && !loadedAt.value && detail.value.subscriber.settingsVersion == null) tab.value = 'setup'
    error.value = null
    loadedAt.value = new Date()
    await Promise.all([loadLedger(true), loadSide()])
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

async function loadSide() {
  const [s, a, l] = await Promise.all([deliveryApi.settings(id.value), deliveryApi.actions(id.value), deliveryApi.lastData(id.value)])
  settingsHistory.value = s
  actions.value = a
  lastData.value = l
  try {
    auditTestOnly.value = (await deliveryApi.audit(id.value, 1)).testOnly
  } catch {
    // an older vhp-subscriber has no audit: no banner
  }
}

async function loadLedger(fromTop) {
  try {
    const before = fromTop || !bundles.value.length ? undefined : bundles.value[bundles.value.length - 1].seq
    const page = await deliveryApi.bundles(id.value, { before, state: ledgerState.value, limit: PAGE })
    bundles.value = fromTop ? page : bundles.value.concat(page)
    moreBundles.value = page.length === PAGE
  } catch (e) {
    notify.error('Failed to get the ledger', e)
  }
}

// one bundle
const bundleVisible = ref(false)
const bundle = ref(null)
const rowCounts = computed(() =>
  Object.entries(bundle.value?.rowCounts || {}).map(([table, [upserts, deletes]]) => ({ table, upserts, deletes })),
)
async function openBundle(seq) {
  bundle.value = null
  bundleVisible.value = true
  try {
    bundle.value = await deliveryApi.bundle(id.value, seq)
  } catch (e) {
    bundleVisible.value = false
    notify.error('Failed to get bundle ' + seq, e)
  }
}

// actions
const actionVisible = ref(false)
const action = ref('pause')
const reason = ref('')
const fromSeq = ref(null)
const acting = ref(false)
function ask(a) {
  action.value = a
  reason.value = ''
  fromSeq.value = a === 'replay' ? detail.value?.subscriber.lastSeq || 1 : null
  actionVisible.value = true
}
async function doAction() {
  acting.value = true
  try {
    const result = await deliveryApi.act(id.value, action.value, reason.value.trim(), action.value === 'replay' ? fromSeq.value : undefined)
    notify.success(actionLabel[action.value] + ' done', result.message)
    actionVisible.value = false
    await refresh()
  } catch (e) {
    notify.error(actionLabel[action.value] + ' refused', e)
  } finally {
    acting.value = false
  }
}

// settings
const editing = ref(false)
const draft = ref('')
const draftReason = ref('')
const saving = ref(false)
const viewVersion = ref(null)
const viewVersionVisible = computed({ get: () => !!viewVersion.value, set: (v) => { if (!v) viewVersion.value = null } })
function startEdit() {
  draft.value = detail.value.settings || '{\n  "transport": "sftp",\n  "ack_level": "DELIVERED"\n}'
  draftReason.value = ''
  editing.value = true
}
async function saveSettings() {
  let parsed
  try {
    parsed = JSON.parse(draft.value)
  } catch (e) {
    notify.error('Not valid JSON', { message: e.message })
    return
  }
  if (draftReason.value.trim().length < 5) {
    notify.warning('Say why', 'At least 5 characters: it is kept with the new version')
    return
  }
  saving.value = true
  try {
    const result = await deliveryApi.saveSettings(id.value, parsed, draftReason.value.trim())
    notify.success('Settings saved', 'Version ' + result.version + ' is in force')
    editing.value = false
    await refresh()
  } catch (e) {
    notify.error('Settings refused', e)
  } finally {
    saving.value = false
  }
}

watch(id, refresh)
refresh()
</script>
