import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { basename, delimiter, join } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'
import { contactColumns, exerciseForm, fields, schemaPaths, verifyMergeDraft } from './scenarios.mjs'

const backend = fileURLToPath(new URL('../../../../vaadin-form-demo/backend/', import.meta.url))
const frontend = fileURLToPath(new URL('../../../../vaadin-form-demo/frontend/', import.meta.url))
const readRows = fileURLToPath(new URL('./ReadRows.java', import.meta.url))
const classpathFile = 'target/contact-binding-classpath.txt'
const javaBin = process.platform === 'win32' ? 'java.exe' : 'java'
const java = process.env.JAVA_HOME ? join(process.env.JAVA_HOME, 'bin', javaBin) : javaBin

function launch(command, args, options = {}) {
  const child = spawn(command, args, { ...options, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] })
  let output = ''
  for (const stream of [child.stdout, child.stderr]) {
    stream.setEncoding('utf8').on('data', (chunk) => { output += chunk })
  }
  const finished = new Promise((resolve) => {
    child.on('error', (error) => resolve({ success: false, output: error.message }))
    child.on('close', (code) => resolve({ success: code === 0, output }))
  })
  return { child, finished, output: () => output.slice(-16000) }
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

async function verifyRows(jars, database, saves) {
  const h2 = jars.find((jar) => /^h2-.+\.jar$/.test(basename(jar)))
  assert.ok(h2, 'H2 driver in backend classpath')
  const columns = contactColumns.map(({ column }) => column).join(', ')
  const result = await run(java, ['-cp', h2, readRows, `${database};IFEXISTS=TRUE;ACCESS_MODE_DATA=r`,
    `SELECT id, ${columns} FROM contacts ORDER BY id`,
    'SELECT contact_id, position, phone_type, phone_number FROM contact_phones ORDER BY contact_id, position',
    'SELECT contact_id, position, interest FROM contact_interests ORDER BY contact_id, position',
    'SELECT contact_id, reference_kind, reference_value FROM contact_references ORDER BY contact_id, reference_kind',
    'SELECT 0, CAST(id AS VARCHAR) FROM contact_drafts ORDER BY id'])
  const tables = Array.from({ length: 5 }, () => new Map())
  for (const line of result.split(/\r?\n/).filter(Boolean)) {
    const [query, id, ...values] = line.split('\t')
    const table = tables[Number(query)]
    const contact = Number(id)
    if (!table.has(contact)) table.set(contact, [])
    table.get(contact).push(values.map((value) => value === '-' ? null : Buffer.from(value, 'base64').toString('utf8')))
  }
  const [contacts, phones, interests, references, drafts] = tables
  assert.deepEqual([...contacts.keys()], saves.map(({ id }) => id), 'Exactly one row per outer save')
  for (const { id, test, values, optional, storedPhones, storedInterests, storedReferences } of saves) {
    const contact = contacts.get(id)
    assert.equal(contact.length, 1, `${test} contact row ${id}`)
    for (const [index, { path, column, kind }] of contactColumns.entries()) {
      const value = optional && path.startsWith('details.') ? null : values.get(path)
      const expected = value === null ? null : String(value)
      const actual = kind === 'check' ? contact[0][index]?.toLowerCase() : contact[0][index]
      assert.equal(actual, expected, `${test}, row ${id}: ${path} → contacts.${column}`)
    }
    assert.deepEqual(phones.get(id) ?? [], storedPhones.map((phone, position) => [String(position), ...phone]), `${test}, row ${id}: ordered phones`)
    assert.deepEqual(interests.get(id) ?? [], storedInterests.map((interest, position) => [String(position), interest]), `${test}, row ${id}: selected interests`)
    assert.deepEqual(references.get(id) ?? [], storedReferences, `${test}, row ${id}: reference keys and values`)
  }
  const remainingDrafts = (drafts.get(0) ?? []).flat().map(id => {
    const saved = saves.find(save => save.savedDraftId === id)
    if (saved) return `${id} was active during ${saved.test}`
    const next = saves.find(save => save.nextDraftId === id)
    return next ? `${id} was active after ${next.test}` : `${id} did not match a browser draft ID`
  })
  assert.deepEqual(remainingDrafts, [], 'Successful saves remove all drafts created by the scenario')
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
    // The browser gets a commit response before the default H2 flush, and Windows can kill Java without a shutdown hook.
    env: { ...process.env, SERVER_PORT: String(backendPort), SPRING_DATASOURCE_URL: `${database};WRITE_DELAY=0`,
      SPRING_DATASOURCE_USERNAME: 'sa', SPRING_DATASOURCE_PASSWORD: '' },
  })
  services.push(api)
  const schema = await (await fetchWhenReady(`${backendOrigin}/vaadin/api/contacts/schema`, api)).json()
  assert.deepEqual(Object.keys(schema.fields).sort(), [...schemaPaths].sort(), 'DTO and verification field inventories')

  const proxy = join(scratch, 'proxy.json')
  await writeFile(proxy, JSON.stringify({ '/vaadin/**': { target: backendOrigin, ws: true } }))
  const webPort = await freePort()
  const origin = `http://127.0.0.1:${webPort}`
  const web = launch(process.execPath, ['node_modules/@angular/cli/bin/ng.js', 'serve', '--host', '127.0.0.1',
    '--port', String(webPort), '--proxy-config', proxy], { cwd: frontend })
  services.push(web)
  await fetchWhenReady(origin, web)

  const saves = []
  const mergeFailures = []
  const benchmarking = process.argv.includes('--benchmark')
  const browser = await chromium.launch()
  try {
    if (benchmarking) {
      const { benchmarkUi } = await import('../../../../vaadin-form-demo/benchmarks/ui.mjs')
      await benchmarkUi(browser, origin)
    } else {
      await exerciseForm(browser, origin, 'Angular', 'angular-contact-form', saves)
      await exerciseForm(browser, origin, 'Vaadin', 'contact-form', saves)
      for (const [name, selector] of [['Angular', 'angular-contact-form'], ['Vaadin', 'contact-form']]) {
        try {
          await verifyMergeDraft(browser, origin, name, selector)
          console.log(`Verified Merge Patch replay, subsequent edits, and draft reset in ${name}.`)
        } catch (error) {
          mergeFailures.push(new Error(`${name} Merge Patch draft verification failed`, { cause: error }))
        }
      }
    }
  } finally {
    await browser.close()
  }
  await stop(api)
  if (!benchmarking) {
    await verifyRows(jars, database, saves)
    console.log(`Verified ${fields.length} bound inputs in both forms across ${saves.length} committed rows.`)
    if (mergeFailures.length) throw new AggregateError(mergeFailures, 'Merge Patch draft verification failed')
  }
} finally {
  await Promise.all(services.map(stop))
  await rm(scratch, { recursive: true, force: true, maxRetries: 3 })
}
