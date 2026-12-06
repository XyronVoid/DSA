import { headOf, rayCells, type Level } from './types'

export interface Solution {
  solved: boolean
  /** A valid removal order (complete only when solved). */
  order: number[]
  /** How many arrows can leave before anything else has moved. */
  openers: number
}

/**
 * Greedy and exact: removing an arrow only ever frees cells, so taking any arrow
 * that can leave right now never makes the board worse.
 */
export function solve(level: Level): Solution {
  const { w, h, arrows } = level
  const occ = new Int16Array(w * h).fill(-1)
  for (const a of arrows) for (const c of a.cells) occ[c] = a.id
  const rays = arrows.map((a) => rayCells(w, h, headOf(a), a.dir))
  const gone = new Uint8Array(arrows.length)
  const order: number[] = []
  let openers = -1
  for (;;) {
    const batch = arrows.filter((a) => !gone[a.id] && rays[a.id].every((c) => occ[c] === -1))
    if (openers < 0) openers = batch.length
    if (!batch.length) break
    for (const a of batch) {
      gone[a.id] = 1
      order.push(a.id)
      for (const c of a.cells) occ[c] = -1
    }
  }
  return { solved: order.length === arrows.length, order, openers }
}
