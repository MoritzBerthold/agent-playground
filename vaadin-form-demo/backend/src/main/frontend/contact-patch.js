/** @typedef {{op: 'add' | 'replace', path: string, value: unknown} |
 * {op: 'remove', path: string} | {op: 'move', path: string, from: string}} Operation */

export const contactApiPath = '/vaadin/api/contacts'

/** @param {unknown} value @returns {value is Record<string, unknown>} */
function object(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
}

/** Compute a merge patch for JSON objects. Null member values mean removal. */
export function diffContactMerge(before, after) {
  if (!object(after)) return after
  const old = object(before) ? before : {}
  const changes = Object.keys(old).filter(key => !Object.hasOwn(after, key)).map(key => [key, null])
  for (const [key, value] of Object.entries(after)) {
    if (JSON.stringify(old[key]) !== JSON.stringify(value)) changes.push([key, diffContactMerge(old[key], value)])
  }
  return Object.fromEntries(changes)
}

/** Apply RFC 7396 merge semantics to JSON values without mutating the input. */
export function applyContactMerge(base, patch) {
  if (!object(patch)) return patch
  const members = new Map(object(base) ? Object.entries(base) : [])
  for (const [key, value] of Object.entries(patch)) {
    if (value === null) members.delete(key)
    else members.set(key, applyContactMerge(members.get(key), value))
  }
  return Object.fromEntries(members)
}

/** @param {unknown} from @param {unknown} to */
export function diffContact(from, to) {
  /** @type {Operation[]} */
  const patch = []
  const equal = (a, b) => JSON.stringify(a) === JSON.stringify(b)
  const find = (list, item, start) => list.findIndex((value, index) => index >= start && equal(value, item))
  const child = (path, key) => path + '/' + key.replaceAll('~', '~0').replaceAll('/', '~1')
  function diff(before, after, path) {
    if (equal(before, after)) return
    if (Array.isArray(before) && Array.isArray(after)) {
      const working = [...before]
      for (const [index, item] of after.entries()) {
        if (index < working.length && equal(item, working[index])) continue
        const position = path + '/' + index
        if (working.length === after.length) {
          const destination = find(after, working[index], index + 2)
          if (destination >= 0) {
            const moved = [...working]
            moved.splice(destination, 0, ...moved.splice(index, 1))
            if (equal(moved, after)) {
              patch.push({ op: 'move', from: position, path: path + '/' + destination })
              return
            }
          }
        }
        let match = find(working, item, index + 1)
        while (match >= 0 && find(after, working[index], index + 1) < 0) {
          patch.push({ op: 'remove', path: position })
          working.splice(index, 1)
          if (--match === index) break
        }
        if (match === index) continue
        if (match >= 0) {
          patch.push({ op: 'move', from: path + '/' + match, path: position })
          working.splice(index, 0, ...working.splice(match, 1))
        } else if (index === working.length || find(after, working[index], index + 1) >= 0) {
          patch.push({ op: 'add', path: position, value: item })
          working.splice(index, 0, item)
        } else {
          diff(working[index], item, position)
          working[index] = item
        }
      }
      while (working.length > after.length) {
        patch.push({ op: 'remove', path: path + '/' + (working.length - 1) })
        working.pop()
      }
    } else if (object(before) && object(after)) {
      for (const key of Object.keys(before)) {
        if (!Object.hasOwn(after, key)) patch.push({ op: 'remove', path: child(path, key) })
      }
      for (const [key, value] of Object.entries(after)) {
        if (Object.hasOwn(before, key)) diff(before[key], value, child(path, key))
        else patch.push({ op: 'add', path: child(path, key), value })
      }
    } else {
      patch.push({ op: 'replace', path, value: after })
    }
  }
  diff(from, to, '')
  return patch
}

/** @param {unknown} base @param {unknown} patch @returns {unknown} */
export function applyContactPatch(base, patch) {
  const root = JSON.parse(JSON.stringify(base))
  function invalid() { throw new Error('Invalid contact patch operation') }
  function edit(path, value, mode) {
    if (typeof path !== 'string' || !path.startsWith('/') || /~(?![01])/.test(path)) invalid()
    const keys = path.slice(1).split('/').map(key => key.replaceAll('~1', '/').replaceAll('~0', '~'))
    const key = keys.pop()
    let parent = root
    for (const segment of keys) {
      if (parent === null || typeof parent !== 'object' || !Object.hasOwn(parent, segment)) invalid()
      parent = parent[segment]
    }
    if (Array.isArray(parent)) {
      const index = key === '-' && mode === 'add' ? parent.length : Number(key)
      if (!(key === '-' && mode === 'add') && !/^(0|[1-9][0-9]{0,8})$/.test(key)) invalid()
      if (index > parent.length || (mode !== 'add' && index === parent.length)) invalid()
      return mode === 'remove' ? parent.splice(index, 1)[0]
        : parent.splice(index, mode === 'add' ? 0 : 1, value)[0]
    }
    if (!object(parent) || (mode !== 'add' && !Object.hasOwn(parent, key))) invalid()
    const previous = parent[key]
    if (mode === 'remove') delete parent[key]
    else Object.defineProperty(parent, key, { value, enumerable: true, writable: true, configurable: true })
    return previous
  }

  if (!Array.isArray(patch)) invalid()
  for (const operation of patch) {
    if (!object(operation)) invalid()
    const { op, path, value, from } = operation
    if ((op === 'add' || op === 'replace') && Object.hasOwn(operation, 'value')) {
      edit(path, JSON.parse(JSON.stringify(value)), op)
    }
    else if (op === 'remove') edit(path, undefined, op)
    else if (op === 'move') edit(path, edit(from, undefined, 'remove'), 'add')
    else invalid()
  }
  return root
}
