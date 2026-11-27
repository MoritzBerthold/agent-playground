import { ContactHistory } from './contact-history.js'
import contactFormStyles from './contact-form.css?inline'

const histories = new WeakMap()
const draftKey = 'vaadin-contact-draft'
const journalKey = 'vaadin-contact-edit-history'
const styles = new CSSStyleSheet()
styles.replaceSync(contactFormStyles)

window.vaadinContactHistory = {
  initialize(form) {
    const root = form.getRootNode()
    if (root instanceof ShadowRoot && !root.adoptedStyleSheets.includes(styles)) {
      root.adoptedStyleSheets.push(styles)
    }
    histories.set(form, new ContactHistory())
    const id = sessionStorage.getItem(draftKey) ?? crypto.randomUUID()
    sessionStorage.setItem(draftKey, id)
    form.$server.restoreDraft(id, sessionStorage.getItem(journalKey) ?? '')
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
  save(form, id, snapshot, marks, status) {
    const history = histories.get(form)
    try {
      sessionStorage.setItem(journalKey, JSON.stringify({
        id, snapshot, marks: JSON.parse(marks), changes: history.entries('undo'), redo: history.entries('redo')
      }))
    } catch {
      status.textContent = 'Draft saved. Browser storage could not keep the edit history for reload.'
    }
  },
  reset(form, id) {
    histories.get(form).restore([], [])
    sessionStorage.removeItem(journalKey)
    sessionStorage.setItem(draftKey, id)
  }
}
