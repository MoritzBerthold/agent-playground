import { ContactHistory } from './contact-history.js'
import { contactApiPath } from './contact-patch.js'
import contactFormStyles from './contact-form.css?inline'

const histories = new WeakMap()
const drafts = new WeakMap()
const draftKey = 'vaadin-contact-draft'
const journalKey = 'vaadin-contact-edit-history'
const styles = new CSSStyleSheet()
styles.replaceSync(contactFormStyles)

window.vaadinContactHistory = {
  async initialize(form) {
    const root = form.getRootNode()
    if (root instanceof ShadowRoot && !root.adoptedStyleSheets.includes(styles)) {
      root.adoptedStyleSheets.push(styles)
    }
    histories.set(form, new ContactHistory())
    const id = sessionStorage.getItem(draftKey) ?? crypto.randomUUID()
    sessionStorage.setItem(draftKey, id)
    const state = { id, revision: 0, pending: [], write: Promise.resolve() }
    drafts.set(form, state)
    try {
      const response = await fetch(`${contactApiPath}/drafts/${id}`)
      if (!response.ok && response.status !== 404) throw new Error('Could not load draft')
      const draft = response.ok ? await response.json() : null
      state.revision = Array.isArray(draft) ? draft.length : draft?.operations?.length ?? 0
      await form.$server.restoreDraft(id, JSON.stringify(draft), sessionStorage.getItem(journalKey) ?? '')
    } catch {
      form.$server.restoreDraft(id, '', '')
    }
  },
  record(form, undo, redo) {
    histories.get(form).record(JSON.parse(undo), JSON.parse(redo))
  },
  step(form, direction) {
    const change = histories.get(form).step(direction)
    if (change) form.$server.applyHistory(direction, change.patch, change.marks)
  },
  restore(form, undo, redo) {
    histories.get(form).restore(JSON.parse(undo), JSON.parse(redo))
  },
  save(form, patch, snapshot, marks, status) {
    const state = drafts.get(form)
    const history = histories.get(form)
    const operations = JSON.parse(patch)
    const journal = JSON.stringify({
      id: state.id, snapshot, marks: JSON.parse(marks), changes: history.entries('undo'), redo: history.entries('redo')
    })
    state.pending.push({ operations, journal })
    status.textContent = 'Saving draft…'
    state.write = state.write.then(async () => {
      while (state.pending.length) {
        const { operations, journal } = state.pending[0]
        try {
          const response = await fetch(`${contactApiPath}/drafts/${state.id}?revision=${state.revision}`, {
            method: 'PATCH', headers: { 'Content-Type': 'application/json-patch+json' }, body: JSON.stringify(operations)
          })
          if (!response.ok) throw new Error('Could not save draft')
          const { revision } = await response.json()
          if (revision !== state.revision + operations.length) throw new Error('Invalid draft revision')
          state.revision = revision
        } catch {
          status.textContent = 'Draft could not be saved. Edit the form to retry.'
          return
        }
        state.pending.shift()
        try {
          sessionStorage.setItem(journalKey, journal)
          if (!state.pending.length) status.textContent = 'Draft saved.'
        } catch {
          if (!state.pending.length) {
            status.textContent = 'Draft saved. Browser storage could not keep the edit history for reload.'
          }
        }
      }
    })
  },
  async submit(form, submission) {
    const state = drafts.get(form)
    await state.write
    let savedId = ''
    try {
      const response = await fetch(`${contactApiPath}?draftId=${state.id}`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: submission
      })
      if (response.ok) {
        const { id } = await response.json()
        if (Number.isSafeInteger(id) && id > 0) savedId = String(id)
      }
    } catch {
      // Keep the server-side form available to retry.
    }
    form.$server.finishSave(savedId)
  },
  async discard(form) {
    if (!window.confirm('Discard this draft and its edit history?')) {
      await form.$server.finishReset('cancelled')
      return
    }
    const state = drafts.get(form)
    await state.write
    let result = 'failed'
    try {
      const response = await fetch(`${contactApiPath}/drafts/${state.id}`, { method: 'DELETE' })
      if (response.ok || response.status === 404) result = 'discarded'
    } catch {
      // Keep the form and queued operations available for a retry.
    }
    await form.$server.finishReset(result)
  },
  reset(form, id) {
    histories.get(form).restore([], [])
    drafts.set(form, { id, revision: 0, pending: [], write: Promise.resolve() })
    sessionStorage.removeItem(journalKey)
    sessionStorage.setItem(draftKey, id)
  }
}
