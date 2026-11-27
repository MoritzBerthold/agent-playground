import assert from 'node:assert/strict'

const profile = [
  { path: 'fullName', label: 'Full name', column: 'full_name', values: ['Person A', 'Person B'] },
  { path: 'notes', label: 'Notes', column: 'notes', values: ['First line\nSecond line', 'Other note'] },
]
const email = { path: 'email', label: 'Email', column: 'email', values: ['email-a@example.test', 'email-b@example.test'] }
const modal = [
  { path: 'details.organization', label: 'Organization', column: 'organization', values: ['Organization A', 'Organization B'] },
  { path: 'details.mailingAddress.street', label: 'Street address', column: 'mailing_street', values: ['street-a', 'street-b'] },
  { path: 'details.mailingAddress.city', label: 'City', column: 'mailing_city', values: ['city-a', 'city-b'] },
  { path: 'details.mailingAddress.postalCode', label: 'Postal code', column: 'mailing_postal_code', values: ['ZIP-A', 'ZIP-B'] },
]
const preferences = [
  { path: 'preferences.preferredChannel', label: 'Preferred channel', column: 'preferred_channel', kind: 'select',
    values: ['EMAIL', 'MAIL'], options: { EMAIL: 'Email', PHONE: 'Phone', MAIL: 'Mail' } },
  { path: 'preferences.contactWindow', label: 'Best time to contact', column: 'contact_window', kind: 'radio',
    values: ['MORNING', 'EVENING'], options: { ANYTIME: 'Any time', MORNING: 'Morning', EVENING: 'Evening' }, optional: 'ANYTIME' },
  { path: 'preferences.emailUpdates', label: 'Receive email updates', column: 'email_updates', kind: 'check', values: [false, true] },
  { path: 'preferences.followUpDate', label: 'Follow-up date', column: 'follow_up_date', kind: 'date',
    values: ['2030-05-17', '2031-11-21'], optional: null },
  { path: 'preferences.priority', label: 'Priority (1–5)', column: 'contact_priority', values: ['2', '5'], optional: null },
]
const interestOptions = [
  { code: 'NEWS', label: 'News', values: [true, false] },
  { code: 'EVENTS', label: 'Events', values: [false, true] },
  { code: 'PRODUCT_UPDATES', label: 'Product updates', values: [true, false] },
].map((option) => ({ ...option, path: `preferences.interests.${option.code}`, kind: 'check', optional: false }))
const references = [
  { code: 'CRM_ID', label: 'CRM ID', values: ['CRM-A', 'CRM-B'] },
  { code: 'MEMBER_ID', label: 'Member ID', values: ['MEMBER-A', 'MEMBER-B'] },
].map((field) => ({ ...field, path: `references.${field.code}`, optional: null }))
const phoneRows = ['MOBILE', 'WORK'].map((type, index) => [
  { path: `phones[${index}].type`, label: 'Phone type', kind: 'select', values: [type, 'HOME'],
    options: { MOBILE: 'Mobile', WORK: 'Work', HOME: 'Home' } },
  { path: `phones[${index}].number`, label: 'Phone number', values: [`+1202555012${index}`, `+1202555013${index}`] },
])

export const contactColumns = [...profile, email, ...modal, ...preferences]
export const fields = [...contactColumns, ...phoneRows.flat(), ...interestOptions, ...references]
export const schemaPaths = [...contactColumns.map(({ path }) => path), 'details.mailingAddress',
  'phones', 'phones[]', 'phones[].type', 'phones[].number', 'preferences.interests', 'preferences.interests[]', 'references', 'references.*']

const inputs = ':is(input:not([type=hidden]), textarea, select, vaadin-select-value-button, [contenteditable=true]):not([data-contact-chat] *):visible'

async function fillField(page, scope, field, value) {
  if (field.kind === 'check') {
    await scope.getByRole('checkbox', { name: field.label, exact: true }).setChecked(value)
  } else if (field.kind === 'radio') {
    await scope.getByRole('radio', { name: field.options[value], exact: true }).check()
  } else if (field.kind === 'select') {
    const nativeSelect = scope.getByRole('combobox', { name: field.label, exact: true })
    const vaadinSelect = scope.locator('vaadin-select')
      .filter({ has: page.getByText(field.label, { exact: true }) }).locator('vaadin-select-value-button')
    const input = nativeSelect.or(vaadinSelect)
    if (await input.evaluate((element) => element.tagName === 'SELECT')) {
      await input.selectOption(value)
    } else {
      await input.click()
      await page.locator('vaadin-select-item')
        .and(page.getByRole('option', { name: field.options[value], exact: true })).click()
    }
  } else {
    const input = scope.getByLabel(field.label, { exact: true })
      .and(scope.locator('input, textarea, [contenteditable=true]'))
    await input.fill(value ?? '')
    if (field.kind === 'date' && await input.evaluate((element) => element.type !== 'date')) {
      await input.press('Enter')
    }
  }
}

async function fillFields(page, scope, assigned, values) {
  for (const field of assigned) await fillField(page, scope, field, values.get(field.path))
}

async function checkInventory(scope, assigned, description) {
  const expected = assigned.reduce((count, field) => count + (field.kind === 'radio' ? Object.keys(field.options).length : 1), 0)
  assert.equal(await scope.locator(inputs).count(), expected, `${description} visible inputs`)
}

function caseValues(changed, optional) {
  return new Map(fields.map((field) => [field.path, optional && 'optional' in field ? field.optional : field.values[Number(field.path === changed)]]))
}

async function openTab(form, name) {
  const tab = form.getByRole('tab', { name, exact: true })
  await tab.click({ timeout: 60000 })
  await form.getByRole('tab', { name, exact: true, selected: true }).waitFor()
}

async function editPhones(page, form, test, values, extraRow) {
  const add = form.getByRole('button', { name: 'Add phone' })
  const visibleRows = form.getByRole('group', { name: /^Phone \d+$/ })
  for (let index = 0; index < phoneRows.length; index++) {
    await add.click()
    const row = visibleRows.nth(index)
    await row.waitFor()
    await fillFields(page, row, phoneRows[index], values)
  }
  if (extraRow) {
    await add.click()
    await add.click()
    await form.getByRole('group', { name: 'Phone 4', exact: true }).waitFor()
    assert.equal(await add.isEnabled(), false, `${test} phone limit`)
    await form.getByRole('button', { name: 'Remove phone 1' }).click()
    await form.getByRole('button', { name: 'Remove phone 3' }).click()
    await form.getByRole('group', { name: 'Phone 3', exact: true }).waitFor({ state: 'hidden' })
    await fillFields(page, visibleRows.nth(1), phoneRows[0], values)
  }
  await checkInventory(form, [email, ...phoneRows.flat()], `${test} Reachability`)
}

export async function exerciseForm(browser, origin, name, selector, saves) {
  const page = await browser.newPage()
  try {
    await page.goto(origin)
    const form = page.locator(selector)
    const addDetails = form.getByRole('button', { name: 'Add contact details' })
    const save = form.getByRole('button', { name: 'Save contact' })
    const dialog = page.getByRole('dialog', { name: 'Contact details' })
    const apply = dialog.getByRole('button', { name: 'Apply changes' })
    const cancel = dialog.getByRole('button', { name: 'Cancel' })
    const confirmation = form.getByText(/^Saved contact #\d+\.$/)

    const cases = [
      { description: 'all fields at baseline' },
      ...fields.map(({ path }) => ({ description: `vary ${path}`, changed: path })),
      { description: 'omit optional values', optional: true },
      { description: 'remove and reorder phones', extraRow: true },
    ]
    for (const { description, changed, optional, extraRow } of cases) {
      const test = `${name}, ${description}`
      const values = caseValues(changed, optional)
      await openTab(form, 'Profile')
      const fullName = form.getByRole('textbox', { name: 'Full name', exact: true })
      await fullName.waitFor()
      await checkInventory(form, profile, `${test} Profile`)
      await fillFields(page, form, profile, values)
      if (name === 'Vaadin') {
        await form.locator('vaadin-text-field[data-change-source="You"]')
          .getByRole('textbox', { name: 'Full name', exact: true }).waitFor()
      }
      if (description === 'all fields at baseline') {
        const notes = form.getByRole('textbox', { name: 'Notes', exact: true })
        const undo = form.getByRole('button', { name: 'Undo change' })
        const redo = form.getByRole('button', { name: 'Redo change' })
        const marker = (source) => name === 'Angular'
          ? notes.locator('..').getByText('Changed by ' + source, { exact: true })
          : form.locator('vaadin-text-area[data-change-source="' + source + '"]')
        await marker('You').waitFor()
        await form.getByLabel('Simulated AI chat', { exact: true }).fill('Suggested by chat')
        await form.getByRole('button', { name: 'Send to AI chat' }).click()
        await marker('AI chat').waitFor()
        assert.equal(await notes.inputValue(), 'Suggested by chat', 'AI patch overlays notes')
        assert.equal(await fullName.inputValue(), values.get('fullName'))
        await form.getByText('Draft saved.', { exact: true }).waitFor()
        await page.reload()
        await form.getByText('Draft restored.', { exact: true }).waitFor()
        assert.equal(await notes.inputValue(), 'Suggested by chat', 'Reload restores the draft')
        await marker('AI chat').waitFor()
        await undo.click()
        await marker('You').waitFor()
        assert.equal(await notes.inputValue(), values.get('notes'), 'Undo restores the user value after reload')
        await form.getByText('Draft saved.', { exact: true }).waitFor()
        await page.reload()
        await form.getByText('Draft restored.', { exact: true }).waitFor()
        await redo.click()
        await marker('AI chat').waitFor()
        assert.equal(await notes.inputValue(), 'Suggested by chat', 'Redo restores the AI edit after reload')
        await undo.click()
        await marker('You').waitFor()
        await notes.fill('')
        await notes.blur()
        await marker('You').waitFor({ state: 'hidden' })
        assert.equal(await redo.isEnabled(), false, 'A new edit clears redo history')
        await undo.click()
        await marker('You').waitFor()
        assert.equal(await notes.inputValue(), values.get('notes'), 'Undo preserves the new history branch')
      }
      if (!optional) {
        await addDetails.click()
        await apply.waitFor()
        if (description === 'all fields at baseline') {
          await apply.click()
          await dialog.getByText('Enter a city.', { exact: true }).waitFor()
          const city = dialog.getByLabel('City', { exact: true })
          await city.fill('Discarded city')
          await cancel.click()
          await apply.waitFor({ state: 'hidden' })
          await addDetails.click()
          assert.equal(await city.inputValue(), '', `${test} Cancel discards modal edits`)
        }
        await checkInventory(dialog, modal, `${test} modal`)
        await fillFields(page, dialog, modal, values)
        await apply.click()
        await apply.waitFor({ state: 'hidden' })
      }

      await openTab(form, 'Reachability')
      await fillFields(page, form, [email], values)
      if (name === 'Vaadin') {
        await form.locator('vaadin-text-field[data-change-source="You"]')
          .getByRole('textbox', { name: 'Email', exact: true }).waitFor()
      }
      if (optional) await checkInventory(form, [email], `${test} Reachability`)
      else await editPhones(page, form, test, values, extraRow)

      await openTab(form, 'Preferences')
      await form.getByLabel('Follow-up date', { exact: true }).waitFor()
      await checkInventory(form, [...preferences, ...interestOptions], `${test} Preferences`)
      await fillFields(page, form, [...preferences, ...interestOptions], values)

      await openTab(form, 'References')
      await form.getByLabel('CRM ID', { exact: true }).waitFor()
      await checkInventory(form, references, `${test} References`)
      await fillFields(page, form, references, values)

      if (description === 'all fields at baseline') {
        const crmId = form.getByLabel('CRM ID', { exact: true })
        await crmId.fill('x'.repeat(81))
        await openTab(form, 'Profile')
        await save.click()
        await form.getByRole('tab', { name: 'References', selected: true }).waitFor()
        await form.getByText('Use 80 characters or fewer.', { exact: true }).waitFor()
        assert.equal(await confirmation.count(), 0, `${test} invalid reference must block outer save`)
        await crmId.fill(values.get('references.CRM_ID'))

        await openTab(form, 'Preferences')
        const priority = form.getByLabel('Priority (1–5)', { exact: true })
        await priority.fill('6')
        await openTab(form, 'References')
        await save.click()
        await form.getByRole('tab', { name: 'Preferences', selected: true }).waitFor()
        await form.getByText('Use a priority of at most 5.', { exact: true }).waitFor()
        assert.equal(await confirmation.count(), 0, `${test} invalid priority must block outer save`)
        await priority.fill(values.get('preferences.priority'))
      }

      const [previousConfirmation] = await confirmation.allTextContents()
      await save.click()
      const saved = previousConfirmation ? confirmation.filter({ hasNotText: previousConfirmation }) : confirmation
      const message = await saved.innerText({ timeout: 5000 }).catch(async (error) => {
        const statuses = await form.getByRole('status').allTextContents()
        const tab = await form.getByRole('tab', { selected: true }).textContent()
        const invalid = await form.locator('[invalid]').evaluateAll((fields) =>
          fields.map((field) => field.errorMessage ? field.errorMessage + ' [' + field.value + ']' : ''))
        throw new Error(`${test}: save did not complete in ${tab}: ${[...statuses, ...invalid].join(' ')}`, { cause: error })
      })
      const id = Number(message.match(/#(\d+)/)[1])
      assert.equal(await form.locator('.change-source, [data-change-source]').count(), 0, 'Save clears change indicators')
      assert.equal(await form.getByRole('button', { name: 'Undo change' }).isEnabled(), false, 'Save clears undo history')
      assert.equal(await form.getByRole('button', { name: 'Redo change' }).isEnabled(), false, 'Save clears redo history')
      const storedPhones = optional ? [] : phoneRows.map((row) => row.map(({ path }) => values.get(path)))
      if (extraRow) storedPhones.reverse()
      saves.push({ id, test, values, optional, storedPhones,
        storedInterests: interestOptions.filter(({ path }) => values.get(path)).map(({ code }) => code),
        storedReferences: references.filter(({ path }) => values.get(path) !== null).map(({ code, path }) => [code, values.get(path)]),
      })
    }
  } finally {
    await page.close()
  }
}
