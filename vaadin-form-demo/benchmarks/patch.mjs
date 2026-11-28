import assert from 'node:assert/strict'
import { performance } from 'node:perf_hooks'
import { applyContactMerge, applyContactPatch, diffContact, diffContactMerge } from '../backend/src/main/frontend/contact-patch.js'

export const formats = {
  'JSON Patch': { diff: diffContact, apply: applyContactPatch },
  'Merge Patch': { diff: diffContactMerge, apply: applyContactMerge },
}

export function summarize(values) {
  const sorted = [...values].sort((a, b) => a - b)
  return {
    median: sorted[Math.floor(sorted.length / 2)],
    min: sorted[0],
    max: sorted.at(-1),
  }
}

const phones = Array.from({ length: 4 }, (_, index) => ({ type: 'MOBILE', number: `+1202555012${index}` }))
const before = { fullName: 'Benchmark contact', notes: 'Before', phones }
const scenarios = {
  'Edit a scalar': { ...before, notes: 'After' },
  'Edit a phone number': { ...before, phones: [...phones.slice(0, 3), { ...phones[3], number: '+12025550124' }] },
  'Move a phone': { ...before, phones: [phones[1], phones[2], phones[3], phones[0]] },
  'Delete a phone': { ...before, phones: phones.slice(1) },
}

function timed(action) {
  let result
  const iterations = 10000
  const start = performance.now()
  for (let index = 0; index < iterations; index++) result = action()
  return { result, micros: (performance.now() - start) * 1000 / iterations }
}

export function benchmarkPatch() {
  const report = []
  for (const [scenario, target] of Object.entries(scenarios)) {
    const measurements = Object.entries(formats).map(([format, functions]) => ({
      format, ...functions, generation: [], application: [],
    }))
    for (let round = 0; round <= 7; round++) {
      for (const run of round % 2 ? [...measurements].reverse() : measurements) {
        const generated = timed(() => run.diff(before, target))
        const applied = timed(() => run.apply(before, generated.result))
        assert.deepEqual(applied.result, target)
        if (round) {
          run.generation.push(generated.micros)
          run.application.push(applied.micros)
        }
        run.bytes = Buffer.byteLength(JSON.stringify(generated.result))
      }
    }
    for (const run of measurements) report.push({
      scenario, format: run.format, payloadBytes: run.bytes,
      generateUs: summarize(run.generation), applyUs: summarize(run.application),
    })
  }
  return report
}

if (import.meta.main) console.log(JSON.stringify({ measuredRounds: 7, iterationsPerRound: 10000, patch: benchmarkPatch() }, null, 2))
