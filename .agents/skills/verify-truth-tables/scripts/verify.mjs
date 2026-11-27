import assert from 'node:assert/strict'
import { truthTable } from '../../../../src/logic.ts'

const variableNames = ['A', 'B', 'C', 'D', 'a', 'b', 'c', 'd']
let assignments = [[]]
let formulasChecked = 0
let rowsChecked = 0

for (let width = 0; width <= variableNames.length; width++) {
  const variables = variableNames.slice(0, width)
  const expectedRows = new Set(assignments.map((values) => JSON.stringify(values)))

  for (const assignment of assignments) {
    const target = JSON.stringify(assignment)
    const literals = variables.map((variable, index) => assignment[index] ? variable : `!${variable}`)
    const minterm = literals.reverse().join(' && ') || 'true'
    const probes = [
      { source: minterm, matches: (row) => row === target, trueCount: 1,
        classification: width === 0 ? 'Tautology' : 'Contingent' },
      { source: `(${minterm}) || true`, matches: () => true, trueCount: assignments.length,
        classification: 'Tautology' },
      { source: `(${minterm}) && false`, matches: () => false, trueCount: 0,
        classification: 'Contradiction' },
    ]

    for (const { source, matches, trueCount, classification } of probes) {
      const table = truthTable(source)
      assert.deepEqual(table.variables, variables, `${source}: variable columns`)
      assert.equal(table.rows.length, expectedRows.size, `${source}: row count`)

      const seen = new Set()
      for (const { values, result } of table.rows) {
        const row = JSON.stringify(values)
        assert(expectedRows.has(row), `${source}: invalid assignment ${row}`)
        assert(!seen.has(row), `${source}: duplicate assignment ${row}`)
        seen.add(row)
        assert.equal(result, matches(row), `${source}: result for assignment ${row}`)
        rowsChecked++
      }

      assert.equal(table.trueCount, trueCount, `${source}: true row count`)
      assert.equal(table.classification, classification, `${source}: classification`)
      formulasChecked++
    }
  }

  if (width < variableNames.length) {
    assignments = assignments.flatMap((values) => [[...values, false], [...values, true]])
  }
}

console.log(`Verified ${formulasChecked} formulas and ${rowsChecked} rows across arities 0 through ${variableNames.length}.`)
