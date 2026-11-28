import assert from 'node:assert/strict'
import { performance } from 'node:perf_hooks'
import { applyContactMerge, applyContactPatch, diffContactMerge } from '../backend/src/main/frontend/contact-patch.js'
import { benchmarkPatch, summarize } from './patch.mjs'

const api = '/vaadin/api/contacts/drafts/'
const blank = {
  fullName: '', email: '', notes: '', details: null, phones: [],
  preferences: {
    preferredChannel: 'EMAIL', contactWindow: 'ANYTIME', emailUpdates: false,
    followUpDate: null, priority: null, interests: [],
  },
  references: { CRM_ID: '', MEMBER_ID: '' },
}
const numbers = ['+12025550120', '+12025550121', '+12025550122']

async function runUi(browser, origin, frontend, selector, merge) {
  const page = await browser.newPage()
  const form = page.locator(selector)
  const status = form.getByText('Draft saved.', { exact: true })
  const inputs = form.getByRole('textbox', { name: 'Phone number', exact: true })
  let current = blank
  let revision = 0
  let wire = null
  let routeFailure
  try {
    // Both arms pass through the same harness. The merge arm adapts only the HTTP boundary.
    await page.route(url => url.pathname.startsWith(api), async route => {
      const request = route.request()
      if (request.method() !== 'PATCH') return route.continue()
      try {
        const operations = request.postDataJSON()
        const logicalRevision = Number(new URL(request.url()).searchParams.get('revision'))
        const next = applyContactPatch(current, operations)
        const start = performance.now()
        const payload = merge ? diffContactMerge(current, next) : operations
        const body = JSON.stringify(payload)
        if (merge) assert.deepEqual(applyContactMerge(current, payload), next)
        const url = new URL(request.url())
        url.searchParams.set('revision', String(revision))
        const requestStart = performance.now()
        const response = await route.fetch({
          url: url.href, postData: body,
          headers: { ...request.headers(), 'content-type': merge ? 'application/merge-patch+json' : 'application/json-patch+json' },
        })
        assert.equal(response.status(), 200, await response.text())
        const result = await response.json()
        assert.ok(Number.isInteger(result.revision) && result.revision >= revision)
        current = next
        revision = result.revision
        wire = { bytes: Buffer.byteLength(body), adapterMs: requestStart - start, httpMs: performance.now() - requestStart }
        await route.fulfill({ status: response.status(), json: { revision: logicalRevision + operations.length } })
      } catch (error) {
        routeFailure = error
        await route.abort()
      }
    })
    await page.goto(origin)
    await form.getByRole('tab', { name: 'Reachability', exact: true }).click()
    const id = await page.evaluate(key => sessionStorage.getItem(key), `${frontend.toLowerCase()}-contact-draft`)
    assert.ok(id)
    const draft = new URL(api + id, origin)

    async function measure(scenario, action, expected) {
      wire = null
      const start = performance.now()
      await Promise.all([
        page.waitForResponse(response => response.request().method() === 'PATCH' && new URL(response.url()).pathname === draft.pathname,
          { timeout: 10000 }),
        action(),
      ]).catch(error => { throw routeFailure ?? error })
      await status.waitFor()
      const uiMs = performance.now() - start
      assert.ok(wire)
      const persisted = await page.request.get(draft.href)
      assert.equal(persisted.status(), 200)
      const operations = await persisted.json()
      assert.equal(operations.length, revision)
      assert.deepEqual(applyContactPatch(blank, operations).phones.map(row => row.number), expected)
      assert.deepEqual(await inputs.evaluateAll(elements => elements.map(input => input.value)), expected)
      return { frontend, format: merge ? 'Merge Patch' : 'JSON Patch', scenario, uiMs, ...wire }
    }

    const seeded = []
    for (const number of numbers) {
      await measure('Setup', () => form.getByRole('button', { name: 'Add phone', exact: true }).click(), [...seeded, ''])
      seeded.push(number)
      await measure('Setup', () => inputs.last().fill(number), seeded)
    }
    const edited = '+12025550123'
    const samples = [
      await measure('Edit a phone number', () => inputs.first().fill(edited), [edited, numbers[1], numbers[2]]),
      await measure('Move a phone', () => form.getByRole('button', { name: 'Move phone 1 down', exact: true }).click(),
        [numbers[1], edited, numbers[2]]),
      await measure('Delete a phone', () => form.getByRole('button', { name: 'Remove phone 2', exact: true }).click(),
        [numbers[1], numbers[2]]),
    ]
    assert.equal((await page.request.delete(draft.href)).status(), 204)
    return samples
  } finally {
    await page.close()
  }
}

export async function benchmarkUi(browser, origin) {
  const samples = []
  for (let round = 0; round <= 7; round++) {
    for (const [frontend, selector] of [['Angular', 'angular-contact-form'], ['Vaadin', 'contact-form']]) {
      for (const merge of round % 2 ? [true, false] : [false, true]) {
        const run = await runUi(browser, origin, frontend, selector, merge)
        if (round) samples.push(...run)
      }
    }
  }
  const grouped = Map.groupBy(samples, row => `${row.frontend}/${row.format}/${row.scenario}`)
  const ui = [...grouped.values()].map(rows => {
    const { frontend, format, scenario } = rows[0]
    return {
      frontend, format, scenario, payloadBytes: summarize(rows.map(row => row.bytes)),
      uiMs: summarize(rows.map(row => row.uiMs)), httpMs: summarize(rows.map(row => row.httpMs)),
      adapterMs: summarize(rows.map(row => row.adapterMs)),
    }
  })
  console.log(JSON.stringify({ measuredRounds: 7, warmupRounds: 1, failures: 0, patch: benchmarkPatch(), ui }, null, 2))
}
