import { Component, inject, signal } from '@angular/core'
import { FormBuilder, FormControl, ReactiveFormsModule, type AbstractControl, type FormGroup } from '@angular/forms'
import {
  compileRule, ContactApi, isDraft, isNonBlank, isObject, readFieldErrors,
  type ContactDetails, type ContactSubmission, type Interest, type PhoneNumber,
  type Preferences, type ReferenceKind, type Rule, type ContactPatch,
} from './contact-api'
import { ContactTextFields, fieldError, type TextField } from './contact-text-fields'
import { ContactHistory } from '../../backend/src/main/frontend/contact-history.js'
import { applyContactPatch, diffContact } from '../../backend/src/main/frontend/contact-patch.js'

type Source = 'You' | 'AI chat'
type Change = { reverse: ContactPatch; marks: ReadonlyMap<string, Source> }

function readMarks(value: unknown, submission: ContactSubmission) {
  const marks = new Map<string, Source>()
  if (!Array.isArray(value)) return marks
  const paths = fields(submission)
  for (const entry of value) {
    if (!Array.isArray(entry)) continue
    const [path, source] = entry
    if (typeof path === 'string' && paths.has(path) && (source === 'AI chat' || source === 'You')) {
      marks.set(path, source)
    }
  }
  return marks
}

function fields(submission: ContactSubmission) {
  const { fullName, email, notes, details, phones, preferences, references } = submission
  return new Map<string, string | number | boolean | null>([
    ['fullName', fullName], ['email', email], ['notes', notes],
    ['details.organization', details?.organization ?? ''],
    ['details.mailingAddress.street', details?.mailingAddress.street ?? ''],
    ['details.mailingAddress.city', details?.mailingAddress.city ?? ''],
    ['details.mailingAddress.postalCode', details?.mailingAddress.postalCode ?? ''],
    ...phones.flatMap(({ type, number }, index): [string, string][] => [
      [`phones.${index}.type`, type], [`phones.${index}.number`, number],
    ]),
    ['preferences.preferredChannel', preferences.preferredChannel],
    ['preferences.contactWindow', preferences.contactWindow],
    ['preferences.emailUpdates', preferences.emailUpdates],
    ['preferences.followUpDate', preferences.followUpDate],
    ['preferences.priority', preferences.priority],
    ...(['NEWS', 'EVENTS', 'PRODUCT_UPDATES'] satisfies Interest[]).map((interest): [string, boolean] =>
      [`preferences.interests.${interest}`, preferences.interests.includes(interest)]),
    ['references.CRM_ID', references.CRM_ID ?? ''], ['references.MEMBER_ID', references.MEMBER_ID ?? ''],
  ])
}

type Tab = 'profile' | 'reachability' | 'preferences' | 'references'
type PhoneRow = FormGroup<{ type: FormControl<PhoneNumber['type']>; number: FormControl<string> }>

@Component({
  selector: 'angular-contact-form',
  imports: [ReactiveFormsModule, ContactTextFields],
  templateUrl: './contact-form.html',
})
export class AngularContactForm {
  private readonly api = inject(ContactApi)
  private readonly builder = inject(FormBuilder).nonNullable
  protected readonly interestOptions: ReadonlyArray<{ value: Interest; label: string }> = [
    { value: 'NEWS', label: 'News' },
    { value: 'EVENTS', label: 'Events' },
    { value: 'PRODUCT_UPDATES', label: 'Product updates' },
  ]
  protected readonly phoneTypes: ReadonlyArray<{ value: PhoneNumber['type']; label: string }> = [
    { value: 'MOBILE', label: 'Mobile' }, { value: 'WORK', label: 'Work' }, { value: 'HOME', label: 'Home' },
  ]
  protected readonly channels: ReadonlyArray<{ value: Preferences['preferredChannel']; label: string }> = [
    { value: 'EMAIL', label: 'Email' }, { value: 'PHONE', label: 'Phone' }, { value: 'MAIL', label: 'Mail' },
  ]
  protected readonly windows: ReadonlyArray<{ value: Preferences['contactWindow']; label: string }> = [
    { value: 'ANYTIME', label: 'Any time' }, { value: 'MORNING', label: 'Morning' }, { value: 'EVENING', label: 'Evening' },
  ]
  protected readonly tabs: ReadonlyArray<{ id: Tab; label: string }> = [
    { id: 'profile', label: 'Profile' },
    { id: 'reachability', label: 'Reachability' },
    { id: 'preferences', label: 'Preferences' },
    { id: 'references', label: 'References' },
  ]
  protected readonly activeTab = signal<Tab>('profile')
  protected readonly form = this.builder.group({
    fullName: '',
    email: '',
    notes: '',
    details: new FormControl<ContactDetails | null>(null),
    phones: this.builder.array<PhoneRow>([]),
    preferences: this.builder.group({
      preferredChannel: this.builder.control<Preferences['preferredChannel']>('EMAIL'),
      contactWindow: this.builder.control<Preferences['contactWindow']>('ANYTIME'),
      emailUpdates: false,
      followUpDate: '',
      priority: new FormControl<number | null>(null),
      interests: this.builder.group({ NEWS: false, EVENTS: false, PRODUCT_UPDATES: false }),
    }),
    references: this.builder.group({ CRM_ID: '', MEMBER_ID: '' }),
  })
  protected readonly phones = this.form.controls.phones
  protected readonly preferences = this.form.controls.preferences.controls
  protected readonly detailsForm = this.builder.group({
    organization: '',
    mailingAddress: this.builder.group({ street: '', city: '', postalCode: '' }),
  })
  private readonly mailingAddress = this.detailsForm.controls.mailingAddress
  protected readonly profileFields: readonly TextField[] = [
    { path: 'fullName', control: this.form.controls.fullName, label: 'Full name', autocomplete: 'name' },
    { path: 'notes', control: this.form.controls.notes, label: 'Notes', input: 'textarea' },
  ]
  protected readonly emailFields: readonly TextField[] = [
    { path: 'email', control: this.form.controls.email, label: 'Email', input: 'email', autocomplete: 'email' },
  ]
  protected readonly detailFields: readonly TextField[] = [
    { path: 'details.organization', control: this.detailsForm.controls.organization, label: 'Organization', autocomplete: 'organization' },
    { path: 'details.mailingAddress.street', control: this.mailingAddress.controls.street, label: 'Street address', autocomplete: 'address-line1' },
    { path: 'details.mailingAddress.city', control: this.mailingAddress.controls.city, label: 'City', autocomplete: 'address-level2' },
    { path: 'details.mailingAddress.postalCode', control: this.mailingAddress.controls.postalCode, label: 'Postal code', autocomplete: 'postal-code' },
  ]
  protected readonly referenceFields: readonly (TextField & { key: ReferenceKind })[] = [
    { key: 'CRM_ID', path: 'references.CRM_ID', control: this.form.controls.references.controls.CRM_ID, label: 'CRM ID' },
    { key: 'MEMBER_ID', path: 'references.MEMBER_ID', control: this.form.controls.references.controls.MEMBER_ID, label: 'Member ID' },
  ]
  private readonly staticControls = new Map<string, AbstractControl<unknown>>([
    ...[...this.profileFields, ...this.emailFields, ...this.detailFields].map(({ path, control }): [string, FormControl<string>] => [path, control]),
    ['details.mailingAddress', this.mailingAddress],
    ['phones', this.phones],
    ['preferences.preferredChannel', this.preferences.preferredChannel],
    ['preferences.contactWindow', this.preferences.contactWindow],
    ['preferences.emailUpdates', this.preferences.emailUpdates],
    ['preferences.followUpDate', this.preferences.followUpDate],
    ['preferences.priority', this.preferences.priority],
    ['references', this.form.controls.references],
  ])
  private schema: ReadonlyMap<string, Rule[]> = new Map()
  private readonly detailErrors = new Map<AbstractControl<unknown>, string>()
  protected readonly fieldError = fieldError
  protected readonly ready = signal(false)
  protected readonly saving = signal(false)
  protected readonly phoneLimit = signal(0)
  protected readonly requiredFields = signal<ReadonlySet<string>>(new Set())
  protected readonly status = signal<{ kind: 'info' | 'error'; message: string }>({
    kind: 'info', message: 'Loading validation rules…',
  })

  protected readonly marks = signal<ReadonlyMap<string, Source>>(new Map())
  protected readonly canUndo = signal(false)
  protected readonly canRedo = signal(false)
  protected readonly draftStatus = signal('')
  protected readonly draftUnavailable = signal(false)
  protected readonly chatReply = signal('')
  private readonly draftKey = 'angular-contact-draft'
  private readonly journalKey = 'angular-contact-edit-history'
  private draftId = sessionStorage.getItem(this.draftKey) ?? crypto.randomUUID()
  private current = this.submission()
  private baseline = this.current
  private baselineFields = fields(this.baseline)
  private draftBase: unknown = this.baseline
  private draftRevision = 0
  private pendingDraft?: { snapshot: ContactSubmission; patch: ContactPatch }
  private readonly history = new ContactHistory<Change>()
  private applying = false
  private draftTimer?: ReturnType<typeof setTimeout>
  private draftWrite = Promise.resolve()

  constructor() {
    void this.loadRules()
  }

  private async loadRules() {
    try {
      this.schema = await this.api.schema()
      const expectedPaths = new Set([...this.staticControls.keys(), 'phones[]', 'phones[].type', 'phones[].number',
        'preferences.interests', 'preferences.interests[]', 'references.*'])
      if (this.schema.size !== expectedPaths.size || [...expectedPaths].some((path) => !this.schema.has(path))) {
        throw new Error('Unexpected contact schema fields')
      }
      const phoneSize = this.schema.get('phones')?.find((rule) => rule.kind === 'size')
      if (!phoneSize) throw new Error('Missing phone list limit')
      this.phoneLimit.set(phoneSize.max)
      this.requiredFields.set(new Set([...this.schema].filter(([, rules]) => rules.some((rule) => rule.kind === 'notBlank')).map(([path]) => path)))

      for (const [path, control] of this.staticControls) {
        const values = path === 'references' ? () => [this.referenceValues()] : () => [control.value]
        this.bindRules(control, [{ path, values }])
      }
      this.bindRules(this.preferences.interests, [
        { path: 'preferences.interests', values: () => [this.selectedInterests()] },
        { path: 'preferences.interests[]', values: () => this.selectedInterests() },
      ])
      for (const { control } of this.referenceFields) {
        this.bindRules(control, [{ path: 'references.*', values: () => isNonBlank(control.value) ? [control.value] : [] }])
      }
      this.status.set({ kind: 'info', message: '' })
      this.form.valueChanges.subscribe(() => this.record('You'))
      try {
        const patch = await this.api.loadDraft(this.draftId)
        if (patch) {
          const operations = isObject(patch) && isObject(patch['legacy']) && Array.isArray(patch['operations'])
            ? patch['operations'] : null
          const base = operations && isObject(patch)
            ? this.readPatchedDraft(this.baseline, patch['legacy']) : this.baseline
          const batch = operations ?? patch
          const stored = base && (Array.isArray(batch) ? applyContactPatch(base, batch) : batch)
          const draft = this.readPatchedDraft(this.baseline, stored)
          if (!draft) throw new Error('Invalid contact draft patch')
          this.writeSubmission(draft)
          this.record('You', false)
          this.draftBase = Array.isArray(batch) ? stored : this.current
          this.draftRevision = operations?.length ?? (Array.isArray(patch) ? patch.length : 0)
          this.restoreHistory(draft)
          this.draftStatus.set('Draft restored.')
        }
      } catch {
        this.draftUnavailable.set(true)
        this.draftStatus.set('Could not restore the draft. Reload to retry or reset it.')
        return
      }
      sessionStorage.setItem(this.draftKey, this.draftId)
      this.ready.set(true)
    } catch {
      this.status.set({ kind: 'error', message: 'Validation rules could not load. Reload the page to try again.' })
    }
  }

  private bindRules(control: AbstractControl<unknown>, targets: readonly { path: string; values: () => unknown[] }[]) {
    const validators = targets.flatMap(({ path, values }) => [...(this.schema.get(path) ?? [])]
      .sort((first, second) => Number(second.kind === 'notBlank') - Number(first.kind === 'notBlank'))
      .map((rule) => ({ valid: compileRule(rule), message: rule.message, values })))
    control.setValidators(() => {
      const failed = validators.find(({ valid, values }) => values().some((value) => !valid(value)))
      return failed ? { dto: failed.message } : null
    })
    control.updateValueAndValidity()
  }

  protected navigateTabs(event: KeyboardEvent, index: number, tablist: HTMLElement) {
    const last = this.tabs.length - 1
    const destinations = new Map([['ArrowLeft', index === 0 ? last : index - 1],
      ['ArrowRight', index === last ? 0 : index + 1], ['Home', 0], ['End', last]])
    const next = destinations.get(event.key)
    if (next === undefined) return
    event.preventDefault()
    this.activeTab.set(this.tabs[next].id)
    tablist.querySelectorAll('button')[next]?.focus()
  }

  protected addPhone() {
    if (this.phones.length >= this.phoneLimit()) return
    const row = this.builder.group({ type: this.builder.control<PhoneNumber['type']>('MOBILE'), number: '' })
    this.bindRules(row, [{ path: 'phones[]', values: () => [row.value] }])
    this.bindRules(row.controls.type, [{ path: 'phones[].type', values: () => [row.controls.type.value] }])
    this.bindRules(row.controls.number, [{ path: 'phones[].number', values: () => [row.controls.number.value] }])
    this.phones.push(row)
  }

  protected movePhone(index: number, offset: -1 | 1) {
    const target = index + offset
    if (target < 0 || target >= this.phones.length) return
    const row = this.phones.at(index)
    this.phones.removeAt(index, { emitEvent: false })
    this.phones.insert(target, row)
  }

  protected openDetails(dialog: HTMLDialogElement) {
    this.detailsForm.reset(this.form.controls.details.value ?? undefined)
    for (const [control, message] of this.detailErrors) {
      control.setErrors({ server: message })
      control.markAsTouched()
    }
    dialog.showModal()
  }

  protected applyDetails(dialog: HTMLDialogElement) {
    this.detailsForm.markAllAsTouched()
    if (this.detailsForm.invalid) return

    this.form.controls.details.setValue(this.detailsForm.getRawValue())
    this.detailErrors.clear()
    if (this.form.valid) this.status.set({ kind: 'info', message: '' })
    dialog.close()
  }

  private selectedInterests(): Interest[] {
    const selections = this.preferences.interests.getRawValue()
    return this.interestOptions.map(({ value }) => value).filter((value) => selections[value])
  }

  private referenceValues(): ContactSubmission['references'] {
    return Object.fromEntries(this.referenceFields.filter(({ control }) => isNonBlank(control.value))
      .map(({ key, control }) => [key, control.value]))
  }

  private submission(): ContactSubmission {
    const draft = this.form.getRawValue()
    return {
      ...draft,
      preferences: { ...draft.preferences, interests: this.selectedInterests(), followUpDate: draft.preferences.followUpDate || null },
      references: this.form.controls.references.getRawValue(),
    }
  }

  private writeSubmission(submission: ContactSubmission) {
    const { phones, preferences, references, ...profile } = submission
    this.applying = true
    try {
      this.form.patchValue(profile)
      while (this.phones.length > phones.length) this.phones.removeAt(this.phones.length - 1)
      while (this.phones.length < phones.length) this.addPhone()
      this.phones.patchValue(phones)
      const { interests, followUpDate, ...values } = preferences
      this.form.controls.preferences.patchValue(values)
      this.preferences.followUpDate.setValue(followUpDate ?? '')
      this.preferences.interests.setValue({
        NEWS: interests.includes('NEWS'),
        EVENTS: interests.includes('EVENTS'),
        PRODUCT_UPDATES: interests.includes('PRODUCT_UPDATES'),
      })
      this.form.controls.references.setValue({ CRM_ID: references.CRM_ID ?? '', MEMBER_ID: references.MEMBER_ID ?? '' })
    } finally {
      this.applying = false
    }
  }

  private applyPatch(patch: ContactPatch) {
    const next = this.readPatchedDraft(this.current, patch)
    if (!next) throw new Error('Invalid contact patch')
    this.writeSubmission(next)
  }

  protected simulateChat(field: string, message: HTMLInputElement) {
    const value = message.value.trim()
    if (!value || (field !== 'fullName' && field !== 'email' && field !== 'notes')) return
    const patch: ContactPatch = [{ op: 'replace', path: '/' + field, value }]
    this.applyPatch(patch)
    this.record('AI chat')
    this.chatReply.set(JSON.stringify(patch))
    message.value = ''
  }

  protected stepHistory(direction: 'undo' | 'redo') {
    const change = this.history.step(direction)
    if (!change) return
    this.applyPatch(change.reverse)
    this.current = this.submission()
    this.marks.set(change.marks)
    this.updateHistoryButtons()
    this.scheduleDraft()
  }

  private record(source: Source, autosave = true) {
    if (this.applying) return
    const next = this.submission()
    const reverse = diffContact(next, this.current)
    if (!reverse.length) return

    const previous = fields(this.current)
    const updated = fields(next)
    const oldMarks = this.marks()
    const marks = new Map(oldMarks)
    for (const path of new Set([...previous.keys(), ...updated.keys()])) {
      if (updated.get(path) === this.baselineFields.get(path) || !updated.has(path)) marks.delete(path)
      else if (previous.get(path) !== updated.get(path)) marks.set(path, source)
    }
    this.history.record({ reverse, marks: oldMarks }, { reverse: diffContact(this.current, next), marks })
    this.current = next
    this.marks.set(marks)
    this.updateHistoryButtons()
    if (autosave) this.scheduleDraft()
  }

  private restoreHistory(draft: ContactSubmission) {
    const stored = sessionStorage.getItem(this.journalKey)
    if (!stored) return
    let data: unknown
    try {
      data = JSON.parse(stored)
    } catch {
      return
    }
    if (!isObject(data) || data['id'] !== this.draftId ||
        data['snapshot'] !== JSON.stringify([...fields(draft)]) || !Array.isArray(data['history'])) return

    const marks = readMarks(data['marks'], draft)
    const undo = this.restoreStack(data['history'], draft, marks, 'undo')
    const redo = this.restoreStack(data['redo'] ?? [], draft, marks, 'redo')
    if (!undo || !redo) return
    this.history.restore(undo, redo)
    this.marks.set(marks)
    this.updateHistoryButtons()
  }

  private restoreStack(entries: unknown, draft: ContactSubmission, marks: ReadonlyMap<string, Source>,
    direction: 'undo' | 'redo') {
    if (!Array.isArray(entries)) return
    const history: { undo: Change; redo: Change }[] = []
    let after = draft
    let afterMarks = marks
    const storedEntries: readonly unknown[] = entries
    for (const entry of [...storedEntries].reverse()) {
      if (!isObject(entry)) return
      const before = this.readPatchedDraft(after, entry['reverse'])
      if (!before) return
      const beforeMarks = readMarks(entry['marks'], before)
      const change = { reverse: diffContact(after, before), marks: beforeMarks }
      const inverse = { reverse: diffContact(before, after), marks: afterMarks }
      history.push(direction === 'undo' ? { undo: change, redo: inverse } : { undo: inverse, redo: change })
      after = before
      afterMarks = beforeMarks
    }
    return history.reverse()
  }

  private readPatchedDraft(base: ContactSubmission, patch: unknown) {
    if (Array.isArray(patch)) {
      try {
        const draft = applyContactPatch(base, patch)
        if (isDraft(draft) && draft.phones.length <= this.phoneLimit()) return draft
      } catch {
        return
      }
      return
    }
    if (!isObject(patch)) return
    const { preferences, references, ...values } = patch
    if (preferences !== undefined && !isObject(preferences)) return
    if (references !== undefined && !isObject(references)) return
    const draft: unknown = {
      ...base, ...values,
      preferences: { ...base.preferences, ...preferences },
      references: { ...base.references, ...references },
    }
    if (isDraft(draft) && draft.phones.length <= this.phoneLimit()) return draft
  }

  private updateHistoryButtons() {
    this.canUndo.set(this.history.has('undo'))
    this.canRedo.set(this.history.has('redo'))
  }

  private scheduleDraft() {
    clearTimeout(this.draftTimer)
    this.draftStatus.set('Saving draft…')
    this.draftTimer = setTimeout(() => {
      const current = this.current
      const id = this.draftId
      const entries = (direction: 'undo' | 'redo') =>
        this.history.entries(direction).map(({ reverse, marks }) => ({ reverse, marks: [...marks] }))
      const journal = {
        id,
        snapshot: JSON.stringify([...fields(current)]),
        marks: [...this.marks()],
        history: entries('undo'),
        redo: entries('redo'),
      }
      this.draftWrite = this.draftWrite.then(async () => {
        try {
          // Retry the identical batch if its response was lost.
          if (this.pendingDraft) await this.flushDraft(id)
          this.pendingDraft = { snapshot: current, patch: diffContact(this.draftBase, current) }
          await this.flushDraft(id)
          try {
            sessionStorage.setItem(this.journalKey, JSON.stringify(journal))
          } catch {
            if (this.current === current) {
              this.draftStatus.set('Draft saved. Browser storage could not keep the edit history for reload.')
            }
            return
          }
          if (this.current === current) this.draftStatus.set('Draft saved.')
        } catch {
          if (this.current === current) this.draftStatus.set('Draft could not be saved. Edit the form to retry.')
        }
      })
    }, 350)
  }

  private async flushDraft(id: string) {
    const pending = this.pendingDraft
    if (!pending) return
    this.draftRevision = await this.api.patchDraft(id, this.draftRevision, pending.patch)
    this.draftBase = pending.snapshot
    this.pendingDraft = undefined
  }

  private validationError() {
    const { fullName, notes, details, email, phones, preferences, references } = this.form.controls
    if (fullName.invalid || notes.invalid || details.invalid) this.activeTab.set('profile')
    else if (email.invalid || phones.invalid) this.activeTab.set('reachability')
    else if (preferences.invalid) this.activeTab.set('preferences')
    else if (references.invalid) this.activeTab.set('references')
    const message = details.invalid && this.activeTab() === 'profile'
      ? 'Open contact details and correct the highlighted fields before saving.'
      : 'Check the highlighted fields and try again.'
    this.status.set({ kind: 'error', message })
  }

  private serverControl(path: string): AbstractControl<unknown> | undefined {
    const phonePath = /^phones\[(\d+)\](?:\.(type|number|<list element>))?$/.exec(path)
    if (phonePath) {
      const row = this.phones.controls[Number(phonePath[1])]
      const field = phonePath[2]
      return field === 'type' || field === 'number' ? row?.controls[field] : row
    }
    const referencePath = /^references\[(\w+)\]\.<map value>$/.exec(path)
    if (referencePath) return this.referenceFields.find(({ key }) => key === referencePath[1])?.control
    if (path.startsWith('preferences.interests')) return this.preferences.interests
    return this.staticControls.get(path)
  }

  protected async resetDraft(chatForm: HTMLFormElement) {
    if ((!this.ready() && !this.draftUnavailable()) || this.saving() ||
        !window.confirm('Discard this draft and its edit history?')) return
    this.saving.set(true)
    try {
      clearTimeout(this.draftTimer)
      await this.draftWrite
      await this.api.deleteDraft(this.draftId)
      this.clearDraft()
      chatForm.reset()
      this.draftUnavailable.set(false)
      this.ready.set(true)
      this.status.set({ kind: 'info', message: 'Draft reset.' })
    } catch {
      this.status.set({ kind: 'error', message: 'Could not reset the draft. Please try again.' })
    } finally {
      this.saving.set(false)
    }
  }

  private clearDraft() {
    this.applying = true
    try {
      this.phones.clear()
      this.form.reset()
      this.detailsForm.reset()
    } finally {
      this.applying = false
    }
    this.draftId = crypto.randomUUID()
    sessionStorage.setItem(this.draftKey, this.draftId)
    sessionStorage.removeItem(this.journalKey)
    this.current = this.submission()
    this.baseline = this.current
    this.baselineFields = fields(this.baseline)
    this.draftBase = this.current
    this.draftRevision = 0
    this.pendingDraft = undefined
    this.history.restore([], [])
    this.marks.set(new Map())
    this.updateHistoryButtons()
    this.draftStatus.set('')
    this.chatReply.set('')
    this.detailErrors.clear()
    this.activeTab.set('profile')
  }

  protected async save() {
    if (!this.ready() || this.saving()) return
    this.form.markAllAsTouched()
    if (this.form.invalid) {
      this.validationError()
      return
    }

    this.saving.set(true)
    this.status.set({ kind: 'info', message: '' })
    try {
      clearTimeout(this.draftTimer)
      await this.draftWrite
      const id = await this.api.save({ ...this.submission(), references: this.referenceValues() }, this.draftId)
      this.clearDraft()
      this.status.set({ kind: 'info', message: `Saved contact #${id}.` })
    } catch (error) {
      this.scheduleDraft()
      const errors = readFieldErrors(error)
      if (errors) {
        for (const [path, message] of Object.entries(errors)) {
          const control = this.serverControl(path)
          if (!control || typeof message !== 'string') continue
          if (path.startsWith('details.')) this.detailErrors.set(control, message)
          else control.setErrors({ server: message })
        }
        if (this.detailErrors.size > 0) this.form.controls.details.setErrors({ server: true })
        this.validationError()
      } else {
        this.status.set({ kind: 'error', message: 'Could not save the contact. Please try again.' })
      }
    } finally {
      this.saving.set(false)
    }
  }
}
