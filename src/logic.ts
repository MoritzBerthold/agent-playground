const binaryOperators = {
  '↔': { precedence: 1, rightAssociative: false, apply: (a: boolean, b: boolean) => a === b },
  '→': { precedence: 2, rightAssociative: true, apply: (a: boolean, b: boolean) => !a || b },
  '∨': { precedence: 3, rightAssociative: false, apply: (a: boolean, b: boolean) => a || b },
  '∧': { precedence: 4, rightAssociative: false, apply: (a: boolean, b: boolean) => a && b },
} as const

const aliases: Record<string, string> = {
  '<->': '↔', '->': '→', '||': '∨', '&&': '∧', '!': '¬',
  iff: '↔', implies: '→', or: '∨', and: '∧', not: '¬',
  true: '⊤', false: '⊥',
}

export const maxFormulaLength = 300
const identifier = /^[a-z][a-z0-9_]*$/i
type Assignment = ReadonlyMap<string, boolean>
type Formula = (assignment: Assignment) => boolean

function parse(source: string) {
  const tokens = (source.match(/<->|->|\|\||&&|[a-z][a-z0-9_]*|[^\s]/gi) ?? [])
    .map((token) => Object.hasOwn(aliases, token.toLowerCase()) ? aliases[token.toLowerCase()] : token)
  const variables = new Set<string>()
  let position = 0

  function term(): Formula {
    const token = tokens[position++]
    switch (token) {
      case undefined: throw new Error('Expected a variable, constant, or parenthesized expression.')
      case '¬': {
        const operand = term()
        return (assignment) => !operand(assignment)
      }
      case '(': {
        const inner = expression(1)
        if (tokens[position++] !== ')') throw new Error('Expected a closing parenthesis.')
        return inner
      }
      case '⊤': return () => true
      case '⊥': return () => false
      default: {
        if (!identifier.test(token)) throw new Error(`Unexpected token “${token}”.`)
        variables.add(token)
        return (assignment) => assignment.get(token) === true
      }
    }
  }

  function expression(minimumPrecedence: number): Formula {
    let left = term()
    while (position < tokens.length) {
      const token = tokens[position]
      if (!Object.hasOwn(binaryOperators, token)) break
      const operator = binaryOperators[token as keyof typeof binaryOperators]
      if (operator.precedence < minimumPrecedence) break
      position++
      const right = expression(operator.precedence + (operator.rightAssociative ? 0 : 1))
      const previous = left
      left = (assignment) => operator.apply(previous(assignment), right(assignment))
    }
    return left
  }

  const evaluate = expression(1)
  if (position < tokens.length) throw new Error(`Unexpected token “${tokens[position]}”. Check for a missing operator.`)
  return { evaluate, variables: [...variables].sort() }
}

export function truthTable(source: string) {
  if (!source.trim()) throw new Error('Enter a formula to evaluate.')
  if (source.length > maxFormulaLength) throw new Error(`Use at most ${maxFormulaLength} characters.`)
  const { evaluate, variables } = parse(source)
  if (variables.length > 8) throw new Error('Use at most 8 distinct variables.')

  const rows = Array.from({ length: 2 ** variables.length }, (_, index) => {
    const values = variables.map((_, column) => Boolean(index & (1 << (variables.length - column - 1))))
    const assignment = new Map(variables.map((variable, column) => [variable, values[column]]))
    return { values, result: evaluate(assignment) }
  })
  const trueCount = rows.filter(({ result }) => result).length
  const classification = trueCount === rows.length
    ? 'Tautology'
    : trueCount === 0 ? 'Contradiction' : 'Contingent'

  return { source, variables, rows, trueCount, classification }
}
