// Words for vhp-subscriber's states and problems (Subscriber Delivery pages)

export const kindLabel = {
  FAILED: 'Stopped',
  SETTINGS: 'Settings',
  RECEIVER_FAILED: 'Receiver failed',
  ACK_OVERDUE: 'No acknowledgement',
  BACKLOG: 'Backlog',
  RETRYING: 'Retrying',
  PAUSED: 'Paused',
  AUDIT: 'Audit',
}

export const levelHelp = {
  NONE: 'Fire and forget: a bundle is finished once it is handed over',
  DELIVERED: "Finished once the upload is checked on the receiver's server",
  COMMITTED: "Finished once the receiver's agent acknowledges, signed, that it is in their database",
}

/** What each action does, shown before it is confirmed */
export const actionHelp = {
  pause: 'Stops sending to this subscriber. Batches keep arriving and are kept, so nothing is lost. It stays paused until someone presses Resume.',
  resume: 'Starts sending again, from the first bundle not yet sent.',
  retry:
    'Tries the first unsent bundle again now, with a fresh count of attempts, and sets delivery running. Fix the cause of its last error first, or it will fail again.',
  replay:
    'Sends bundles again from the number you give, in order, as the same files as before. The receiver skips any it already has, and an agent acknowledges them again. Only while it is paused or failed: press Resume or Retry afterwards.',
}

export const actionLabel = { pause: 'Pause', resume: 'Resume', retry: 'Retry', replay: 'Replay' }
