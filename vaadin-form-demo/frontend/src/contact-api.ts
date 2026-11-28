import { HttpClient, HttpErrorResponse } from '@angular/common/http'
import { inject, Injectable } from '@angular/core'
import { firstValueFrom } from 'rxjs'

export interface ContactSubmission {
  fullName: string
  email: string
  notes: string
  details: ContactDetails | null
  phones: PhoneNumber[]
  preferences: Preferences
  references: Partial<Record<ReferenceKind, string>>
}

export type ContactPatch = import('../../backend/src/main/frontend/contact-patch.js').Operation[]

export interface PhoneNumber {
  type: 'MOBILE' | 'WORK' | 'HOME'
  number: string
}

export interface Preferences {
  preferredChannel: 'EMAIL' | 'PHONE' | 'MAIL'
  contactWindow: 'ANYTIME' | 'MORNING' | 'EVENING'
  emailUpdates: boolean
  followUpDate: string | null
  priority: number | null
  interests: Interest[]
}

export type Interest = 'NEWS' | 'EVENTS' | 'PRODUCT_UPDATES'
export type ReferenceKind = 'CRM_ID' | 'MEMBER_ID'

export interface ContactDetails {
  organization: string
  mailingAddress: {
    street: string
    city: string
    postalCode: string
  }
}

export type Rule =
  | { kind: 'notBlank' | 'notNull'; message: string }
  | { kind: 'size'; min: number; max: number; message: string }
  | { kind: 'min' | 'max'; value: number; message: string }
  | { kind: 'pattern'; regexp: string; message: string }

export function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

export function isDraft(value: unknown): value is ContactSubmission {
  if (!isObject(value)) return false
  const { fullName, email, notes, details, phones, preferences, references } = value
  if (typeof fullName !== 'string' || typeof email !== 'string' || typeof notes !== 'string') return false
  if (details !== null) {
    if (!isObject(details) || typeof details['organization'] !== 'string') return false
    const address = details['mailingAddress']
    if (!isObject(address) || !['street', 'city', 'postalCode'].every((key) => typeof address[key] === 'string')) return false
  }
  if (!Array.isArray(phones) || !phones.every((phone: unknown) =>
    isObject(phone) && ['MOBILE', 'WORK', 'HOME'].some((type) => type === phone['type']) &&
    typeof phone['number'] === 'string')) return false
  if (!isObject(preferences) || !isObject(references)) return false
  const { preferredChannel, contactWindow, emailUpdates, followUpDate, priority, interests } = preferences
  return ['EMAIL', 'PHONE', 'MAIL'].some((channel) => channel === preferredChannel) &&
    ['ANYTIME', 'MORNING', 'EVENING'].some((window) => window === contactWindow) &&
    typeof emailUpdates === 'boolean' && (followUpDate === null || typeof followUpDate === 'string') &&
    (priority === null || typeof priority === 'number') && Array.isArray(interests) &&
    interests.every((interest: unknown) => ['NEWS', 'EVENTS', 'PRODUCT_UPDATES'].some((option) => option === interest)) &&
    Object.entries(references).every(([key, entry]) => ['CRM_ID', 'MEMBER_ID'].includes(key) && typeof entry === 'string')
}

function isRule(value: unknown): value is Rule {
  if (!isObject(value) || typeof value['message'] !== 'string') return false

  switch (value['kind']) {
    case 'notBlank':
    case 'notNull': return true
    case 'min':
    case 'max': return typeof value['value'] === 'number'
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

function readSchema(value: unknown): ReadonlyMap<string, Rule[]> {
  if (!isObject(value) || !isObject(value['fields'])) {
    throw new Error('Invalid contact schema')
  }
  return new Map(Object.entries(value['fields']).map(([path, rules]) => [path, readRules(rules)]))
}

@Injectable({ providedIn: 'root' })
export class ContactApi {
  private readonly http = inject(HttpClient)
  private readonly path = contactApiPath

  async schema() {
    return readSchema(await firstValueFrom(this.http.get<unknown>(`${this.path}/schema`)))
  }

  async loadDraft(id: string): Promise<unknown> {
    try {
      const value = await firstValueFrom(this.http.get<unknown>(`${this.path}/drafts/${id}`))
      if (!Array.isArray(value) && !isObject(value)) throw new Error('Invalid contact draft patch')
      return value
    } catch (error) {
      if (error instanceof HttpErrorResponse && error.status === 404) return null
      throw error
    }
  }

  async patchDraft(id: string, revision: number, patch: ContactPatch): Promise<number> {
    const result = await firstValueFrom(this.http.patch<unknown>(`${this.path}/drafts/${id}`, patch, {
      params: { revision }, headers: { 'Content-Type': 'application/json-patch+json' },
    }))
    if (!isObject(result) || result['revision'] !== revision + patch.length) {
      throw new Error('Invalid draft revision')
    }
    return revision + patch.length
  }

  async deleteDraft(id: string) {
    try {
      await firstValueFrom(this.http.delete<void>(`${this.path}/drafts/${id}`))
    } catch (error) {
      if (!(error instanceof HttpErrorResponse && error.status === 404)) throw error
    }
  }

  async save(submission: ContactSubmission, draftId: string): Promise<number> {
    const result = await firstValueFrom(this.http.post<unknown>(this.path, submission, { params: { draftId } }))
    if (!isObject(result) || typeof result['id'] !== 'number') {
      throw new Error('Invalid saved contact ID')
    }
    return result['id']
  }
}

// Match String.isBlank() in Hibernate Validator and in the persistence mapper.
export function isNonBlank(value: string): boolean {
  const javaWhitespaceOnly = /^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]*$/u
  return javaWhitespaceOnly.exec(value)?.[0] !== value
}

export function compileRule(rule: Rule): (value: unknown) => boolean {
  switch (rule.kind) {
    case 'notBlank': return (value) => typeof value === 'string' && isNonBlank(value)
    case 'notNull': return (value) => value != null
    case 'min': return (value) => value == null || (typeof value === 'number' && Number.isInteger(value) && value >= rule.value)
    case 'max': return (value) => value == null || (typeof value === 'number' && Number.isInteger(value) && value <= rule.value)
    case 'size': return (value) => {
      if (value == null) return true
      const size = typeof value === 'string' || Array.isArray(value) ? value.length : isObject(value) ? Object.keys(value).length : -1
      return size >= rule.min && size <= rule.max
    }
    case 'pattern': {
      const pattern = new RegExp(`^(?:${rule.regexp})$`)
      return (value) => value == null || (typeof value === 'string' && pattern.exec(value)?.[0] === value)
    }
  }
}

export function readFieldErrors(error: unknown): Record<string, unknown> | undefined {
  if (!(error instanceof HttpErrorResponse) || error.status !== 400) return
  const body: unknown = error.error
  if (isObject(body) && isObject(body['errors'])) return body['errors']
}
import { contactApiPath } from '../../backend/src/main/frontend/contact-patch.js'
