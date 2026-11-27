import { Component, inject, signal } from '@angular/core'
import { FormBuilder, ReactiveFormsModule } from '@angular/forms'
import { compileRule, ContactApi, readFieldErrors, type ContactField } from './contact-api'

@Component({
  selector: 'angular-contact-form',
  imports: [ReactiveFormsModule],
  templateUrl: './contact-form.html',
})
export class AngularContactForm {
  private readonly api = inject(ContactApi)
  protected readonly form = inject(FormBuilder).nonNullable.group({
    fullName: '',
    email: '',
    notes: '',
  })
  protected readonly fields: ReadonlyArray<{ name: ContactField; label: string; input: string; autocomplete?: string }> = [
    { name: 'fullName', label: 'Full name', input: 'text', autocomplete: 'name' },
    { name: 'email', label: 'Email', input: 'email', autocomplete: 'email' },
    { name: 'notes', label: 'Notes', input: 'textarea' },
  ]
  protected readonly ready = signal(false)
  protected readonly saving = signal(false)
  protected readonly requiredFields = signal<ReadonlySet<ContactField>>(new Set())
  protected readonly status = signal<{ kind: 'info' | 'error'; message: string }>({
    kind: 'info', message: 'Loading validation rules…',
  })

  constructor() {
    void this.loadRules()
  }

  private async loadRules() {
    try {
      const schema = await this.api.schema()
      const required = new Set<ContactField>()
      for (const { name } of this.fields) {
        const control = this.form.controls[name]
        const rules = [...schema[name]].sort((first, second) =>
          Number(second.kind === 'notBlank') - Number(first.kind === 'notBlank'))
        if (rules.some((rule) => rule.kind === 'notBlank')) required.add(name)
        const validators = rules.map((rule) => ({ valid: compileRule(rule), message: rule.message }))
        control.setValidators(() => {
          const failed = validators.find((validator) => !validator.valid(control.value))
          return failed ? { dto: failed.message } : null
        })
        control.updateValueAndValidity()
      }
      this.requiredFields.set(required)
      this.ready.set(true)
      this.status.set({ kind: 'info', message: '' })
    } catch {
      this.status.set({ kind: 'error', message: 'Validation rules could not load. Reload the page to try again.' })
    }
  }

  protected fieldError(name: ContactField): string | undefined {
    const control = this.form.controls[name]
    if (!control.touched) return

    const message: unknown = control.getError('server') ?? control.getError('dto')
    if (typeof message === 'string') return message
  }

  protected async save() {
    if (!this.ready() || this.saving()) return
    this.form.markAllAsTouched()
    if (this.form.invalid) {
      this.status.set({ kind: 'error', message: 'Check the highlighted fields and try again.' })
      return
    }

    this.saving.set(true)
    this.status.set({ kind: 'info', message: '' })
    try {
      const id = await this.api.save(this.form.getRawValue())
      this.form.reset()
      this.status.set({ kind: 'info', message: `Saved contact #${id}.` })
    } catch (error) {
      const fieldErrors = readFieldErrors(error)
      if (fieldErrors) {
        for (const { name } of this.fields) {
          const message = fieldErrors[name]
          if (typeof message === 'string') this.form.controls[name].setErrors({ server: message })
        }
        this.status.set({ kind: 'error', message: 'Check the contact details and try again.' })
      } else {
        this.status.set({ kind: 'error', message: 'Could not save the contact. Please try again.' })
      }
    } finally {
      this.saving.set(false)
    }
  }
}
