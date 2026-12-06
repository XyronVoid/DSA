import { solve } from './solver'
import { headOf, rayCells, type Level } from './types'

export interface LevelReport {
  /** A full solution: the order the arrows can leave in. */
  order: number[]
  /** For each step of `order`, which wave of moves it belongs to (0 = free from the start). */
  wave: number[]
  /** Waves needed: how many times the player must wait for one move to open up the next. */
  depth: number
  /** Arrows free to leave at the start. */
  openers: number
  cells: number
  used: number
  avgLen: number
  longest: number
}

/** Everything the developer Level Inspector shows about a board. */
export function inspectLevel(level: Level): LevelReport {
  const { order, openers } = solve(level)
  const { w, h, arrows } = level
  // Replay the solution in waves: everything free at once leaves together.
  const occ = new Int16Array(w * h).fill(-1)
  for (const a of arrows) for (const c of a.cells) occ[c] = a.id
  const waveOf = new Int16Array(arrows.length).fill(-1)
  let depth = 0
  for (let left = arrows.length; left > 0; depth++) {
    const batch = arrows.filter((a) => waveOf[a.id] < 0 && rayCells(w, h, headOf(a), a.dir).every((c) => occ[c] === -1))
    if (!batch.length) break
    for (const a of batch) {
      waveOf[a.id] = depth
      for (const c of a.cells) occ[c] = -1
      left--
    }
  }
  const lens = arrows.map((a) => a.cells.length)
  const used = lens.reduce((s, n) => s + n, 0)
  return {
    order,
    wave: order.map((id) => waveOf[id]),
    depth,
    openers,
    cells: level.mask.reduce((s, v) => s + v, 0),
    used,
    avgLen: used / Math.max(1, arrows.length),
    longest: Math.max(0, ...lens),
  }
}
