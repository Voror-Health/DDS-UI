<template>
  <Tag :severity="severity" :value="state" v-tooltip="help" />
</template>

<script setup>
import { computed } from 'vue'

// Subscriber states and bundle states of vhp-subscriber
const props = defineProps({ state: { type: String, default: '' } })
const map = {
  running: ['success', 'Sending as data arrives'],
  paused: ['warn', 'Someone paused it: nothing is sent until Resume. Intake carries on'],
  failed: ['danger', 'Delivery stopped after a bundle failed every attempt: needs Retry once the cause is fixed'],
  staged: ['warn', 'Made, not yet sent'],
  handed_off: ['info', 'Sent; nothing more is checked (fire and forget)'],
  delivered: ['info', "Sent and checked on the receiver's server"],
  committed: ['success', "The receiver's agent says it is in their database (signed acknowledgement)"],
}
const severity = computed(() => (map[props.state] || ['secondary'])[0])
const help = computed(() => (map[props.state] || [null, ''])[1])
</script>
