import { Component, input } from '@angular/core'
import { ReactiveFormsModule, type AbstractControl, type FormControl } from '@angular/forms'

export interface TextField {
  path: string
  control: FormControl<string>
  label: string
  autocomplete?: string
  input?: 'email' | 'textarea'
}

export function fieldError(control: AbstractControl<unknown>): string | undefined {
  if (!control.touched) return
  const message: unknown = control.getError('server') ?? control.getError('dto')
  if (typeof message === 'string') return message
}

@Component({
  selector: 'contact-text-fields',
  imports: [ReactiveFormsModule],
  host: { class: 'field-list' },
  template: `
    @for (field of fields(); track field.path) {
      @let id = 'angular-' + field.path;
      @let error = fieldError(field.control);
      <div class="field">
        <label [for]="id">{{ field.label }}</label>
        @if (field.input === 'textarea') {
          <textarea [id]="id" [formControl]="field.control"
            [attr.aria-invalid]="error ? true : null" [attr.aria-describedby]="error ? id + '-error' : null"></textarea>
        } @else {
          <input [id]="id" [formControl]="field.control" type="text" [attr.autocomplete]="field.autocomplete"
            [attr.inputmode]="field.input === 'email' ? 'email' : null"
            [attr.aria-required]="requiredFields().has(field.path) || null"
            [attr.aria-invalid]="error ? true : null" [attr.aria-describedby]="error ? id + '-error' : null">
        }
        @if (marks().get(field.path); as source) {
          <span class="change-source" [attr.data-source]="source">Changed by {{ source }}</span>
        }
        @if (error) {
          <p class="field-error" [id]="id + '-error'">{{ error }}</p>
        }
      </div>
    }
  `,
})
export class ContactTextFields {
  readonly marks = input<ReadonlyMap<string, 'You' | 'AI chat'>>(new Map())
  readonly fields = input.required<readonly TextField[]>()
  readonly requiredFields = input<ReadonlySet<string>>(new Set())
  protected readonly fieldError = fieldError
}
