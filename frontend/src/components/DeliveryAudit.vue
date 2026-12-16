<template>
  <div>
    <Message v-if="loadError" severity="error">{{ loadError }}</Message>
    <div v-else-if="!audit" class="loading"><i class="fa-solid fa-spinner spin"></i> Loading...</div>
    <template v-else>
      <Message v-if="!audit.configured" severity="warn" class="mb-1">
        No audit store is configured<span v-if="audit.configProblem">: {{ audit.configProblem }}</span>. Nothing is audited, and nothing is purged from
        vhp-subscriber's database, until the <span class="mono">audit</span> config row is set (vhp-subscriber README, "Audit").
      </Message>
      <Message v-else-if="audit.testOnly" severity="warn" class="mb-1">
        <span class="bold">Test only.</span> The audit files are in {{ audit.store }}: no Object Lock and no off-site copy. A live system must use S3.
      </Message>

      <div class="grid-3">
        <div class="field"><label>Audit store</label><div class="mono">{{ audit.store || '-' }}</div></div>
        <div class="field"><label>Last day written</label><div>{{ audit.lastDay || '-' }}</div></div>
        <div class="field"><label>Rows kept in the database</label>
          <div>{{ audit.sqlKeepDays ? audit.sqlKeepDays + ' days after their day\'s file is confirmed' : '-' }}</div></div>
      </div>
      <p class="muted" style="margin-top: 0">
        One file a day, with everything that happened that day: batches received (with our patient id and the pseudo ids), bundles made,
        their events and acknowledgements, settings and actions. Each file carries the previous day's hash, and is locked until the end of
        the subscriber's audit period (its settings' <span class="mono">audit.years</span>, 7 by default).
      </p>

      <div class="filters mb-1">
        <template v-if="canVerify">
          <InputText v-model="verifyFrom" placeholder="from (YYYY-MM-DD)" size="small" />
          <InputText v-model="verifyTo" placeholder="to" size="small" />
          <Button label="Verify" icon="fa-solid fa-shield-halved" size="small" :loading="verifying" :disabled="!audit.configured" @click="verify" />
        </template>
        <span v-if="audit.problems" class="err"><i class="fa-solid fa-triangle-exclamation"></i> {{ audit.problems }} file(s) failed their last check</span>
      </div>
      <Message v-if="findings" :severity="findings.length ? 'error' : 'success'" class="mb-1">
        <template v-if="!findings.length">Every file checked out: present, unchanged, in the chain and locked.</template>
        <template v-else>
          <div v-for="(f, i) in findings" :key="i"><span class="bold">{{ f.day }} {{ f.kind }}</span>: {{ f.detail }}</div>
        </template>
      </Message>

      <DataTable :value="audit.files" size="small" stripedRows paginator :rows="20">
        <Column field="day" header="Day" />
        <Column field="records" header="Records" />
        <Column header="Size"><template #body="{ data }">{{ formatBytes(data.bytes) }}</template></Column>
        <Column header="Locked until"><template #body="{ data }">{{ data.retainUntil?.substring(0, 10) }} ({{ data.auditYears }} y)</template></Column>
        <Column header="Last verified"><template #body="{ data }">{{ formatYYYYMMDDHHMM(data.verifiedAt) || '-' }}</template></Column>
        <Column header="Check">
          <template #body="{ data }">
            <Tag v-if="data.deletedAt" value="deleted (period ended)" severity="secondary" />
            <Tag v-else-if="data.problem" value="failed" severity="danger" v-tooltip="data.problem" />
            <Tag v-else-if="data.verifiedAt" value="ok" severity="success" />
          </template>
        </Column>
        <Column header="SHA-256"><template #body="{ data }"><span class="mono" v-tooltip="data.sha256">{{ data.sha256.substring(0, 12) }}...</span></template></Column>
      </DataTable>

      <!-- the restricted lookups -->
      <div class="card mt-1">
        <h2>Re-identification lookups</h2>
        <p v-if="!audit.canLookUp" class="muted" style="margin: 0">
          Only people with the role <span class="mono">vhp_subscriber_audit</span> can look up what was sent about a patient, or who a pseudo id is.
        </p>
        <template v-else>
          <p class="muted" style="margin-top: 0">Every lookup is recorded with your name and reason, and kept in the audit files.</p>
          <div class="grid-3">
            <div class="field"><label>What was sent about this patient? (VHP patient id)</label>
              <InputText v-model="patientId" class="w-full mono" placeholder="00000000-0000-0000-0000-000000000000" /></div>
            <div class="field"><label>From / to (optional)</label>
              <div class="filters mb-1"><InputText v-model="from" placeholder="YYYY-MM-DD" size="small" /><InputText v-model="to" placeholder="YYYY-MM-DD" size="small" /></div></div>
            <div class="field"><label>Who is this pseudo id?</label><InputText v-model="pseudoId" class="w-full mono" /></div>
          </div>
          <div class="field"><label>Why (the request or case reference; at least 10 characters)</label><InputText v-model="reason" class="w-full" /></div>
          <div class="filters mb-1">
            <Button label="Look up the patient" icon="fa-solid fa-user" size="small" :loading="looking" :disabled="!patientId.trim() || reason.trim().length < 10"
                    @click="lookUpPatient" />
            <Button label="Look up the pseudo id" icon="fa-solid fa-user-secret" size="small" :loading="looking" :disabled="!pseudoId.trim() || reason.trim().length < 10"
                    @click="lookUpPseudo" />
          </div>

          <template v-if="patientAnswer">
            <h3>{{ patientAnswer.sent.length }} batch(es) sent about {{ patientAnswer.patientId }} <span class="muted">({{ patientAnswer.filesRead }} audit files read)</span></h3>
            <Message v-for="p in patientAnswer.problems" :key="p" severity="error" class="mb-1">{{ p }}</Message>
            <DataTable :value="patientAnswer.sent" size="small" stripedRows>
              <Column field="intakeSeq" header="Intake seq" />
              <Column header="Received"><template #body="{ data }"><span class="nowrap">{{ formatYYYYMMDDHHMM(data.receivedAt) }}</span></template></Column>
              <Column header="Their ids"><template #body="{ data }">patient {{ data.subscriberPatientId ?? '-' }}, person {{ data.subscriberPersonId ?? '-' }}</template></Column>
              <Column header="Pseudo ids"><template #body="{ data }"><span class="mono">{{ data.pseudoIds ? JSON.stringify(data.pseudoIds) : '-' }}</span></template></Column>
              <Column header="Bundle"><template #body="{ data }">{{ data.bundleSeq ?? 'not yet' }} <span class="muted mono">{{ data.bundleFile }}</span></template></Column>
              <Column header="What happened">
                <template #body="{ data }"><div v-for="(e, i) in data.events" :key="i" class="nowrap"><span class="bold">{{ e.event }}</span> <span class="muted">{{ formatYYYYMMDDHHMM(e.at) }}</span></div></template>
              </Column>
              <Column field="source" header="From" />
            </DataTable>
          </template>

          <template v-if="pseudoAnswer">
            <h3>{{ pseudoAnswer.people.length }} patient(s) with pseudo id {{ pseudoAnswer.pseudoId }} <span class="muted">({{ pseudoAnswer.filesRead }} audit files read)</span></h3>
            <Message v-for="p in pseudoAnswer.problems" :key="p" severity="error" class="mb-1">{{ p }}</Message>
            <DataTable :value="pseudoAnswer.people" size="small" stripedRows>
              <Column header="VHP patient id"><template #body="{ data }"><span class="mono">{{ data.patientId }}</span></template></Column>
              <Column field="salt" header="Salt" />
              <Column header="Their ids"><template #body="{ data }">patient {{ data.subscriberPatientId ?? '-' }}, person {{ data.subscriberPersonId ?? '-' }}</template></Column>
              <Column header="Seen"><template #body="{ data }">{{ formatYYYYMMDDHHMM(data.firstSeen) }} to {{ formatYYYYMMDDHHMM(data.lastSeen) }}</template></Column>
              <Column field="batches" header="Batches" />
            </DataTable>
          </template>

          <h3>Lookups so far</h3>
          <DataTable :value="lookups" size="small" stripedRows paginator :rows="10">
            <Column header="When"><template #body="{ data }">{{ formatYYYYMMDDHHMM(data.at) }}</template></Column>
            <Column field="userName" header="Who" />
            <Column field="kind" header="Kind" />
            <Column header="Looked up"><template #body="{ data }"><span class="mono">{{ data.query }}</span></template></Column>
            <Column field="reason" header="Why" />
            <Column field="results" header="Found" />
          </DataTable>
        </template>
      </div>
    </template>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { deliveryApi } from '@/services/api'
import { errorMessage } from '@/services/http'
import { formatBytes, formatYYYYMMDDHHMM } from '@/utils/format'
import { useNotify } from '@/utils/ui'

const props = defineProps({ id: { type: [String, Number], required: true }, admin: Boolean })
const notify = useNotify()

const audit = ref(null)
const loadError = ref(null)
const findings = ref(null)
const verifying = ref(false)
const verifyFrom = ref('')
const verifyTo = ref('')
const lookups = ref([])
const patientId = ref('')
const pseudoId = ref('')
const from = ref('')
const to = ref('')
const reason = ref('')
const looking = ref(false)
const patientAnswer = ref(null)
const pseudoAnswer = ref(null)
// verifying reads every file again: DDS UI admins, or the audit role (vhp-subscriber decides)
const canVerify = ref(false)

async function load() {
  try {
    audit.value = await deliveryApi.audit(props.id)
    canVerify.value = props.admin || audit.value.canLookUp
    loadError.value = null
    if (audit.value.canLookUp) lookups.value = await deliveryApi.auditLookups(props.id)
  } catch (e) {
    loadError.value = errorMessage(e)
  }
}

async function verify() {
  verifying.value = true
  try {
    findings.value = (await deliveryApi.verifyAudit(props.id, verifyFrom.value.trim(), verifyTo.value.trim())).findings
    await load()
  } catch (e) {
    notify.error('Verify failed', e)
  } finally {
    verifying.value = false
  }
}

async function lookUpPatient() {
  looking.value = true
  pseudoAnswer.value = null
  try {
    patientAnswer.value = await deliveryApi.auditPatient(props.id, patientId.value.trim(), reason.value.trim(), from.value.trim(), to.value.trim())
    lookups.value = await deliveryApi.auditLookups(props.id)
  } catch (e) {
    notify.error('Lookup failed', e)
  } finally {
    looking.value = false
  }
}

async function lookUpPseudo() {
  looking.value = true
  patientAnswer.value = null
  try {
    pseudoAnswer.value = await deliveryApi.auditPseudo(props.id, pseudoId.value.trim(), reason.value.trim())
    lookups.value = await deliveryApi.auditLookups(props.id)
  } catch (e) {
    notify.error('Lookup failed', e)
  } finally {
    looking.value = false
  }
}

onMounted(load)
</script>
