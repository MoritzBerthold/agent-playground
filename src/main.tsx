import { StrictMode, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import { maxFormulaLength, truthTable } from './logic'
import './style.css'

const examples = [
  { name: 'Modus ponens', formula: '((P → Q) ∧ P) → Q' },
  { name: 'De Morgan', formula: '¬(P ∧ Q) ↔ (¬P ∨ ¬Q)' },
  { name: 'Contradiction', formula: 'P ∧ ¬P' },
  { name: 'Contingent', formula: 'P → Q' },
]
const operators = [
  ['¬', 'Negation'], ['∧', 'Conjunction'], ['∨', 'Disjunction'],
  ['→', 'Implication'], ['↔', 'Equivalence'], ['(', 'Open parenthesis'], [')', 'Close parenthesis'],
]

function BooleanValue({ value }: { value: boolean }) {
  return <span className={value ? 'boolean true' : 'boolean false'}>{value ? 'True' : 'False'}</span>
}

function App() {
  const [formula, setFormula] = useState(examples[0].formula)
  const [table, setTable] = useState(() => truthTable(examples[0].formula))
  const [error, setError] = useState('')
  const input = useRef<HTMLInputElement>(null)

  function evaluate(source: string) {
    try {
      setTable(truthTable(source))
      setError('')
    } catch (problem) {
      setError(problem instanceof Error ? problem.message : 'Could not evaluate the formula.')
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    evaluate(formula)
  }

  function insert(symbol: string) {
    const field = input.current
    if (!field) return
    const start = field.selectionStart ?? formula.length
    const end = field.selectionEnd ?? start
    const next = formula.slice(0, start) + symbol + formula.slice(end)
    if (next.length > maxFormulaLength) return
    setFormula(next)
    setError('')
    field.focus()
    requestAnimationFrame(() => field.setSelectionRange(start + symbol.length, start + symbol.length))
  }

  return (
    <main className="workspace">
      <header className="hero">
        <span className="mark" aria-hidden="true">⊢</span>
        <h1>Formal proof<br />playground<span>.</span></h1>
        <p>Explore propositional logic, one truth table at a time.</p>
      </header>

      <section className="panel editor" aria-label="Formula editor">
        <form onSubmit={submit}>
          <label htmlFor="formula">Propositional formula</label>
          <div className="input-row">
            <input
              id="formula"
              ref={input}
              value={formula}
              onChange={(event) => { setFormula(event.target.value); setError('') }}
              maxLength={maxFormulaLength}
              autoComplete="off"
              spellCheck={false}
              aria-invalid={Boolean(error)}
              aria-describedby={error ? 'formula-error operator-help' : 'operator-help'}
            />
            <button className="evaluate" type="submit">Evaluate <span aria-hidden="true">↵</span></button>
          </div>
          <div className="operator-row" aria-label="Insert an operator">
            {operators.map(([symbol, name]) => (
              <button type="button" key={symbol} aria-label={name} title={name} onClick={() => insert(symbol)}>
                {symbol}
              </button>
            ))}
          </div>
          <p className="help" id="operator-help">Keyboard operators <code>!</code> <code>&amp;&amp;</code> <code>||</code> <code>-&gt;</code> <code>&lt;-&gt;</code></p>
          {error && <p className="error" id="formula-error" role="alert">{error}</p>}
        </form>

        <div className="examples">
          <span>Try an example</span>
          {examples.map(({ name, formula: example }) => (
            <button className={table.source === example ? 'selected' : ''} key={name} type="button" onClick={() => {
              setFormula(example)
              evaluate(example)
            }}>{name}</button>
          ))}
        </div>
      </section>

      <section className="panel results" aria-labelledby="results">
        <div className="results-header">
          <div>
            <h2 id="results">Truth table</h2>
            <p className="evaluated-formula">{table.source}</p>
          </div>
          <div className="classification" role="status">
            <strong>{table.classification}</strong>
            <span>{table.trueCount} of {table.rows.length} assignments true</span>
          </div>
        </div>
        <div className="table-scroll">
          <table aria-labelledby="results">
            <thead><tr>
              {table.variables.map((variable) => <th scope="col" key={variable}>{variable}</th>)}
              <th scope="col">Result</th>
            </tr></thead>
            <tbody>
              {table.rows.map(({ values, result }, index) => (
                <tr key={index}>
                  {values.map((value, column) => <td key={table.variables[column]}><BooleanValue value={value} /></td>)}
                  <td><BooleanValue value={result} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </main>
  )
}

createRoot(document.getElementById('root')!).render(<StrictMode><App /></StrictMode>)
