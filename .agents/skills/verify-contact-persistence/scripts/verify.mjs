import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { basename, delimiter, join } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

const backend = fileURLToPath(new URL('../../../../vaadin-form-demo/backend/', import.meta.url))
const frontend = fileURLToPath(new URL('../../../../vaadin-form-demo/frontend/', import.meta.url))
const readRows = fileURLToPath(new URL('./ReadRows.java', import.meta.url))
const classpathFile = 'target/contact-binding-classpath.txt'
const javaBin = process.platform === 'win32' ? 'java.exe' : 'java'
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', javaBin) : javaBin
const fields = [
  { path: 'fullName', label: 'Full name', column: 'full_name' },
  { path: 'email', label: 'Email', column: 'email' },
  { path: 'notes', label: 'Notes', column: 'notes' },
  { path: 'details.organization', label: 'Organization', column: 'organization' },
  { path: 'details.mailingAddress.street', label: 'Street address', column: 'mailing_street' },
  { path: 'details.mailingAddress.city', label: 'City', column: 'mailing_city' },
  { path: 'details.mailingAddress.postalCode', label: 'Postal code', column: 'mailing_postal_code' },
]
const outerFields = fields.filter(({ path }) => !path.startsWith('details.'))
const modalFields = fields.filter(({ path }) => path.startsWith('details.'))
const inputs = 'input:not([type=hidden]):visible, textarea:visible, select:visible, [contenteditable=true]:visible'

function launch(command, args, options = {}) {
  const child = spawn(command, args, { ...options, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] })
  let output = ''
  for (const stream of [child.stdout, child.stderr]) {
    stream.setEncoding('utf8').on('data', (chunk) => { output = (output + chunk).slice(-16000) })
  }
  const finished = new Promise((resolve) => {
    child.on('error', (error) => resolve({ success: false, output: error.message }))
    child.on('close', (code) => resolve({ success: code === 0, output }))
  })
  return { child, finished, output: () => output }
}

async function run(command, args, options) {
  const result = await launch(command, args, options).finished
  if (!result.success) throw new Error(`${command} failed\n${result.output}`)
  return result.output
}

async function stop(process) {
  if (process.child.exitCode === null && process.child.signalCode === null) process.child.kill()
  await process.finished
}

async function freePort() {
  const server = createServer()
  try {
    await new Promise((resolve, reject) => server.on('error', reject).listen(0, '127.0.0.1', resolve))
    return server.address().port
  } finally {
    server.close()
  }
}

async function fetchWhenReady(url, service) {
  const deadline = Date.now() + 120000
  while (Date.now() < deadline && service.child.exitCode === null && service.child.signalCode === null && service.child.pid) {
    const response = await fetch(url, { signal: AbortSignal.timeout(2000) }).catch(() => undefined)
    if (response?.ok) return response
    await delay(250)
  }
  throw new Error(`Could not start ${url}\n${service.output()}`)
}

function sentinel({ path, column }, variant) {
  return path === 'email' ? `email-${variant}@example.test` : `${column.replace(/^mailing_/, '')}-${variant}`
}

async function fillFields(scope, assignedFields, values, description) {
  assert.equal(await scope.locator(inputs).count(), assignedFields.length, `${description} input count`)
  for (const field of assignedFields) {
    const input = scope.getByLabel(field.label, { exact: true })
    assert.equal(await input.count(), 1, `${description} ${field.path} input count`)
    await input.fill(values.get(field.path))
  }
}

async function exerciseForm(browser, origin, name, selector, saves) {
  const page = await browser.newPage()
  try {
    await page.goto(origin)
    const form = page.locator(selector)
    const addDetails = form.getByRole('button', { name: 'Add contact details' })
    const save = form.getByRole('button', { name: 'Save contact' })
    const dialog = page.getByRole('dialog', { name: 'Contact details' })
    const apply = dialog.getByRole('button', { name: 'Apply changes' })
    const confirmation = form.getByText(/^Saved contact #\d+\.$/)

    const cases = [
      { description: 'all fields at baseline', useDetails: true },
      ...fields.map(({ path }) => ({ description: `vary ${path}`, useDetails: true, changed: path })),
      { description: 'omit details', useDetails: false },
    ]
    for (const { description, useDetails, changed } of cases) {
      const test = `${name}, ${description}`
      const values = new Map(fields.map((field) => [field.path, sentinel(field, field.path === changed ? 'b' : 'a')]))
      await addDetails.waitFor({ timeout: 60000 })
      await fillFields(form, outerFields, values, `${test}, outer form`)
      if (useDetails) {
        await addDetails.click()
        await apply.waitFor()
        await fillFields(dialog, modalFields, values, `${test}, modal`)
        await apply.click()
        await apply.waitFor({ state: 'hidden' })
      }
      await save.click()
      const saved = saves.length === 0 ? confirmation : confirmation.filter({ hasNotText: `#${saves.at(-1).id}.` })
      const id = Number((await saved.innerText()).match(/#(\d+)/)[1])
      saves.push({ id, test, values, useDetails })
    }
  } finally {
    await page.close()
  }
}

async function verifyRows(jars, database, saves) {
  const h2 = jars.find((jar) => /^h2-.+\.jar$/.test(basename(jar)))
  assert.ok(h2, 'H2 driver in backend classpath')
  const columns = fields.map(({ column }) => column).join(', ')
  const result = await run(java, ['-cp', h2, readRows, `${database};IFEXISTS=TRUE;ACCESS_MODE_DATA=r`,
    `SELECT id, ${columns} FROM contacts ORDER BY id`])
  const rows = new Map(result.split(/\r?\n/).filter(Boolean).map((line) => {
    const [id, ...values] = line.split('\t')
    return [Number(id), values.map((value) => value === '-' ? null : Buffer.from(value, 'base64').toString('utf8'))]
  }))
  assert.deepEqual([...rows.keys()], saves.map(({ id }) => id), 'Exactly one row per outer save')
  for (const { id, test, values, useDetails } of saves) {
    for (const [index, { path, column }] of fields.entries()) {
      const expected = useDetails || !path.startsWith('details.') ? values.get(path) : null
      assert.equal(rows.get(id)[index], expected, `${test}, row ${id}: ${path} → contacts.${column}`)
    }
  }
}

const scratch = await mkdtemp(join(tmpdir(), 'verify-contact-persistence-'))
const services = []
try {
  const mavenArgs = ['-B', '-ntp', '-q', 'compile', 'dependency:build-classpath', `-Dmdep.outputFile=${classpathFile}`]
  if (process.platform === 'win32') {
    await run('cmd.exe', ['/d', '/s', '/c', `mvn ${mavenArgs.join(' ')}`], { cwd: backend })
  } else {
    await run('mvn', mavenArgs, { cwd: backend })
  }
  const jars = (await readFile(join(backend, classpathFile), 'utf8')).trim().split(delimiter)
  const backendPort = await freePort()
  const backendOrigin = `http://127.0.0.1:${backendPort}`
  const database = `jdbc:h2:file:${join(scratch, 'contacts').replaceAll('\\', '/')}`
  const api = launch(java, ['-cp', [join(backend, 'target', 'classes'), ...jars].join(delimiter), 'playground.contact.ContactApplication'], {
    cwd: backend,
    env: { ...process.env, SERVER_PORT: String(backendPort), SPRING_DATASOURCE_URL: database,
      SPRING_DATASOURCE_USERNAME: 'sa', SPRING_DATASOURCE_PASSWORD: '' },
  })
  services.push(api)
  const schema = await (await fetchWhenReady(`${backendOrigin}/vaadin/api/contacts/schema`, api)).json()
  const paths = Object.keys(schema.fields)
  const leafPaths = paths.filter((path) => !paths.some((other) => other.startsWith(`${path}.`)))
  assert.deepEqual(leafPaths.sort(), fields.map(({ path }) => path).sort(), 'DTO and verification field inventories')

  const proxy = join(scratch, 'proxy.json')
  await writeFile(proxy, JSON.stringify({ '/vaadin/**': { target: backendOrigin, ws: true } }))
  const webPort = await freePort()
  const origin = `http://127.0.0.1:${webPort}`
  const web = launch(process.execPath, ['node_modules/@angular/cli/bin/ng.js', 'serve', '--host', '127.0.0.1',
    '--port', String(webPort), '--proxy-config', proxy], { cwd: frontend })
  services.push(web)
  await fetchWhenReady(origin, web)

  const saves = []
  const browser = await chromium.launch()
  try {
    await exerciseForm(browser, origin, 'Angular', 'angular-contact-form', saves)
    await exerciseForm(browser, origin, 'Vaadin', 'contact-form', saves)
  } finally {
    await browser.close()
  }
  await stop(api)
  await verifyRows(jars, database, saves)
  console.log(`Verified ${fields.length} bound inputs in both forms across ${saves.length} committed rows.`)
} finally {
  await Promise.all(services.map(stop))
  await rm(scratch, { recursive: true, force: true, maxRetries: 3 })
}
