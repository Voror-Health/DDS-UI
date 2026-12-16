<template>
  <div>
    <div class="page-header">
      <h1>Subscriber Delivery</h1>
      <span class="sub">{{ getDateDiffSimpleFromNow(loadedAt) }}</span>
      <div class="actions">
        <Button v-if="admin" label="New subscriber" icon="fa-solid fa-plus" size="small" @click="startNew" />
        <Button label="Refresh" icon="fa-solid fa-rotate" severity="success" size="small" :loading="loading" @click="refresh" />
      </div>
    </div>

    <div class="card">
      <p class="muted" style="margin-top: 0">
        New subscribers, delivered by vhp-subscriber: what is waiting, what was sent, and anything that needs someone to act.
        The existing remote subscribers are on <router-link to="/remoteFiling">Remote Filing</router-link>.
      </p>
      <Message v-if="error" severity="error">{{ error }}</Message>
      <div v-else-if="!subscribers" class="loading"><i class="fa-solid fa-spinner spin"></i> Loading...</div>
      <p v-else-if="subscribers.length === 0" class="muted">No subscribers are delivered by vhp-subscriber yet.</p>
      <DataTable v-else :value="subscribers" size="small" stripedRows class="clickable-rows" @row-click="open($event.data)"
                 :rowClass="(r) => (r.problems.some((p) => p.severity === 'ERROR') ? 'row-error' : '')">
        <Column header="Subscriber">
          <template #body="{ data }">
            <div class="bold">{{ data.configName }}</div>
            <div class="muted">ID {{ data.id }}</div>
          </template>
        </Column>
        <Column header="State">
          <template #body="{ data }"><StateTag :state="data.state" /></template>
        </Column>
        <Column header="Acknowledgement">
          <template #body="{ data }">
            <span v-tooltip="levelHelp[data.ackLevel]">{{ data.ackLevel || '-' }}</span>
          </template>
        </Column>
        <Column header="Destination">
          <template #body="{ data }"><span class="mono">{{ data.destination || '-' }}</span></template>
        </Column>
        <Column header="Waiting">
          <template #body="{ data }">
            <div>{{ formatNumber(data.unbundled) }} batches</div>
            <div v-if="data.oldestUnbundledAt" class="muted">oldest {{ getDateDiffSimpleFromNow(data.oldestUnbundledAt) }}</div>
          </template>
        </Column>
        <Column header="Bundles">
          <template #body="{ data }">
            <span v-for="(n, state) in data.bundles" :key="state" class="nowrap mr-1">{{ state }} {{ formatNumber(n) }}<br /></span>
            <span v-if="!Object.keys(data.bundles || {}).length" class="muted">none yet</span>
          </template>
        </Column>
        <Column header="Last finished">
          <template #body="{ data }">
            <span v-if="data.lastFinishedAt" v-tooltip="formatYYYYMMDDHHMMSS(data.lastFinishedAt)">{{ getDateDiffSimpleFromNow(data.lastFinishedAt) }}</span>
            <span v-else class="muted">-</span>
          </template>
        </Column>
        <Column header="Problems">
          <template #body="{ data }">
            <span v-if="!data.problems.length" class="ok"><i class="fa-solid fa-check"></i> none</span>
            <div v-for="p in data.problems" :key="p.kind">
              <Tag :severity="p.severity === 'ERROR' ? 'danger' : 'warn'" :value="kindLabel[p.kind] || p.kind" v-tooltip="p.summary" />
            </div>
          </template>
        </Column>
      </DataTable>
    </div>

    <!-- a new subscriber: added paused, then set up on its Set-up tab -->
    <Dialog v-model:visible="newVisible" modal header="New subscriber" :style="{ width: '38rem' }">
      <p class="muted" style="margin-top: 0">
        It is added paused, with nothing set up. Its page then has a Set-up tab with everything it needs, and Go live once every check passes.
      </p>
      <div class="field">
        <label>Subscriber ID (its remote_subscriber_id: free in vhp-subscriber, DataGenerator and every db_subscriber row)</label>
        <InputNumber v-model="newId" :min="1" :max="999999999" :useGrouping="false" />
      </div>
      <div class="field">
        <label>Config name (lower-case letters, digits and _; names its config rows and its transform database)</label>
        <InputText v-model="newName" class="w-full mono" placeholder="e.g. north_icb" />
      </div>
      <div class="field">
        <label>Why (kept with the action, with your name)</label>
        <InputText v-model="newReason" class="w-full" placeholder="e.g. new ICB feed, ticket 1234" />
      </div>
      <template #footer>
        <Button label="Cancel" severity="secondary" outlined @click="newVisible = false" />
        <Button label="Add" :loading="adding" :disabled="!newId || !/^[a-z][a-z0-9_]{0,49}$/.test(newName) || newReason.trim().length < 5" @click="addNew" />
      </template>
    </Dialog>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { deliveryApi, setupApi } from '@/services/api'
import { isAdmin, useNotify } from '@/utils/ui'
import { errorMessage } from '@/services/http'
import { formatNumber, formatYYYYMMDDHHMMSS, getDateDiffSimpleFromNow } from '@/utils/format'
import StateTag from '@/components/DeliveryStateTag.vue'
import { kindLabel, levelHelp } from '@/services/delivery'

const router = useRouter()
const subscribers = ref(null)
const error = ref(null)
const loading = ref(false)
const loadedAt = ref(null)

async function refresh() {
  loading.value = true
  try {
    subscribers.value = await deliveryApi.list()
    error.value = null
    loadedAt.value = new Date()
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    loading.value = false
  }
}

function open(row) {
  router.push('/delivery/' + row.id)
}

// a new subscriber
const admin = isAdmin()
const notify = useNotify()
const newVisible = ref(false)
const newId = ref(null)
const newName = ref('')
const newReason = ref('')
const adding = ref(false)
async function startNew() {
  newName.value = ''
  newReason.value = ''
  newId.value = null
  newVisible.value = true
  try {
    newId.value = (await setupApi.suggestId()).id
  } catch (e) {
    notify.error('Failed to suggest an id', e)
  }
}
async function addNew() {
  adding.value = true
  try {
    await setupApi.create(newId.value, newName.value, newReason.value.trim())
    notify.success('Subscriber added', newName.value + ' is paused: set it up on its Set-up tab')
    newVisible.value = false
    router.push({ path: '/delivery/' + newId.value, query: { tab: 'setup' } })
  } catch (e) {
    notify.error('Not added', e)
  } finally {
    adding.value = false
  }
}

refresh()
</script>
