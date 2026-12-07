<!-- Dev-only theme preview page with sample data, laid out like the Publishers page. -->
<template>
  <div>
    <div class="page-header">
      <h1>Publishers</h1>
      <span class="sub">(showing 5 of 851)</span>
      <div class="actions">
        <Button label="ODS Search" severity="secondary" size="small" />
        <Button label="Refresh" icon="fa-solid fa-rotate" severity="secondary" size="small" />
        <Button label="Add new" severity="success" size="small" />
      </div>
    </div>
    <div class="card">
      <div class="filters">
        <div class="field"><label>Name</label><InputText size="small" placeholder="Search" /></div>
        <div class="field"><label>System</label><Select size="small" :options="['EMIS Web', 'SystmOne', 'Medicus']" placeholder="Any" style="width: 12rem" /></div>
        <div class="field-inline"><Checkbox binary :model-value="true" /> <span>Show only behind</span></div>
      </div>
    </div>
    <div class="card">
      <DataTable :value="rows" size="small" stripedRows :rowClass="(r) => (r.state === 'error' ? 'row-error' : r.state === 'warn' ? 'row-warn' : '')">
        <Column header="Name"><template #body="{ data }"><a>{{ data.name }}</a></template></Column>
        <Column field="ods" header="ODS" />
        <Column field="system" header="System" />
        <Column header="Last data"><template #body="{ data }"><span class="mono">{{ data.last }}</span></template></Column>
        <Column header="Status">
          <template #body="{ data }">
            <span v-if="data.state === 'error'" class="err bold"><i class="fa-solid fa-circle-xmark"></i> Transform errors</span>
            <span v-else-if="data.state === 'warn'" class="warn bold"><i class="fa-solid fa-clock"></i> 3 days behind</span>
            <span v-else class="ok"><i class="fa-solid fa-circle-check"></i> Up to date</span>
          </template>
        </Column>
      </DataTable>
    </div>
    <div class="card">
      <h2>Exchange payload</h2>
      <pre class="block">{ "resourceType": "Bundle", "type": "transaction", "entry": [ { "resource": { "resourceType": "Patient" } } ] }</pre>
    </div>
  </div>
</template>

<script setup>
const rows = [
  { name: 'Riverside Medical Practice', ods: 'A81001', system: 'EMIS Web', last: '2026-12-07 06:12', state: 'ok' },
  { name: 'Harbour View Surgery', ods: 'A81023', system: 'SystmOne', last: '2026-12-04 02:40', state: 'warn' },
  { name: 'Hillside Community Services', ods: 'RX4', system: 'Medicus', last: '2026-12-07 05:58', state: 'error' },
  { name: 'Parkway Health Centre', ods: 'A81044', system: 'Vision', last: '2026-12-07 06:01', state: 'ok' },
  { name: 'North Tees Hospitals', ods: 'RVW', system: 'Cerner', last: '2026-12-07 06:20', state: 'ok' },
]
</script>
