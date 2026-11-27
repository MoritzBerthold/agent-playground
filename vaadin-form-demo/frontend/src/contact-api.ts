import { HttpClient, HttpErrorResponse } from '@angular/common/http'
import { inject, Injectable } from '@angular/core'
import { firstValueFrom } from 'rxjs'

export interface ContactSubmission {
  fullName: string
  email: string
  notes: string
}

export type ContactField = keyof ContactSubmission

type Rule =
  | { kind: 'notBlank'; message: string }
  | { kind: 'size'; min: number; max: number; message: string }
  | { kind: 'pattern'; regexp: string; message: string }

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function isRule(value: unknown): value is Rule {
  if (!isObject(value) || typeof value['message'] !== 'string') return false

  switch (value['kind']) {
    case 'notBlank': return true
    case 'size': return typeof value['min'] === 'number' && typeof value['max'] === 'number'
    case 'pattern': return typeof value['regexp'] === 'string'
    default: return false
  }
}

function readRules(value: unknown): Rule[] {
  if (!Array.isArray(value) || !value.every(isRule)) {
    throw new Error('Invalid contact validation rules')
  }
  return value
}

function readSchema(value: unknown): Record<ContactField, Rule[]> {
  if (!isObject(value) || !isObject(value['fields'])) {
    throw new Error('Invalid contact schema')
  }
  const fields = value['fields']
  const schema = {
    fullName: readRules(fields['fullName']),
    email: readRules(fields['email']),
    notes: readRules(fields['notes']),
  }
  if (Object.keys(fields).length !== Object.keys(schema).length) {
    throw new Error('Unexpected contact schema fields')
  }
  return schema
}

@Injectable({ providedIn: 'root' })
export class ContactApi {
  private readonly http = inject(HttpClient)
  private readonly path = '/vaadin/api/contacts'

  async schema() {
    return readSchema(await firstValueFrom(this.http.get<unknown>(`${this.path}/schema`)))
  }

  async save(submission: ContactSubmission): Promise<number> {
    const result = await firstValueFrom(this.http.post<unknown>(this.path, submission))
    if (!isObject(result) || typeof result['id'] !== 'number') {
      throw new Error('Invalid saved contact ID')
    }
    return result['id']
  }
}

export function compileRule(rule: Rule): (value: string) => boolean {
  switch (rule.kind) {
    case 'notBlank': {
      // Hibernate Validator uses String.isBlank(), which follows Java's whitespace rules.
      const javaWhitespaceOnly = /^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]*$/u
      return (value) => javaWhitespaceOnly.exec(value)?.[0] !== value
    }
    case 'size': return (value) => value.length >= rule.min && value.length <= rule.max
    case 'pattern': {
      const pattern = new RegExp(`^(?:${rule.regexp})$`)
      return (value) => pattern.exec(value)?.[0] === value
    }
  }
}

export function readFieldErrors(error: unknown): Record<string, unknown> | undefined {
  if (!(error instanceof HttpErrorResponse) || error.status !== 400) return
  const body: unknown = error.error
  if (isObject(body) && isObject(body['errors'])) return body['errors']
}
