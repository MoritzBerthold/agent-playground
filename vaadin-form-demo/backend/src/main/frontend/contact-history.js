/** @template T */
export class ContactHistory {
  /** @type {Record<'undo' | 'redo', { undo: T, redo: T }[]>} */
  #stacks = { undo: [], redo: [] }

  /** @param {T} undo @param {T} redo */
  record(undo, redo) {
    this.#stacks.undo.push({ undo, redo })
    this.#stacks.redo = []
  }

  /** @param {'undo' | 'redo'} direction */
  step(direction) {
    const entry = this.#stacks[direction].pop()
    if (!entry) return
    this.#stacks[direction === 'undo' ? 'redo' : 'undo'].push(entry)
    return entry[direction]
  }

  /** @param {'undo' | 'redo'} direction */
  entries(direction) {
    return this.#stacks[direction].map(entry => entry[direction])
  }

  /** @param {'undo' | 'redo'} direction */
  has(direction) {
    return this.#stacks[direction].length > 0
  }

  /** @param {{ undo: T, redo: T }[]} undo @param {{ undo: T, redo: T }[]} redo */
  restore(undo, redo) {
    this.#stacks = { undo, redo }
  }
}
