import { makeMask, type MaskName } from './masks'
import { PICTURE_COLORS, type Picture } from './pictures'
import { mulberry32, randInt, shuffle, type Rng } from './rng'
import { solve } from './solver'
import { DX, DY, rayCells, type Arrow, type Dir, type Level } from './types'

export interface GenConfig {
  w: number
  h: number
  minLen: number
  maxLen: number
  /** 0..1, how often a head aims down its longest lane (more arrows end up in its way). */
  tangle: number
  /** 0..1, chance a body keeps going straight instead of turning. */
  straight: number
  mask: MaskName | null
  /** Draws the board as this image instead of a mask; w and h must match its rows. */
  picture?: Picture | null
}

export function generateLevel(seed: number, cfg: GenConfig): Level {
  for (let salt = 0; salt < 16; salt++) {
    const level = build(mulberry32(seed + salt * 7919), cfg)
    if (level.arrows.length > 1 && solve(level).solved) return level
  }
  throw new Error(`could not generate a level for seed ${seed}`)
}

/**
 * Arrow A "waits on" arrow B when B sits on A's ray. A board is solvable exactly when
 * that graph has no cycle, so every arrow (and every extra cell) is only added if it
 * keeps the graph acyclic.
 */
function build(rng: Rng, cfg: GenConfig): Level {
  const { w, h, picture } = cfg
  const mask = makeMask(picture ? null : cfg.mask, w, h)
  // Picture levels: an arrow stays inside one colour, so the image survives being cut into arrows.
  const region = picture ? new Uint8Array(w * h) : null
  const cellColors: (string | null)[] | undefined = picture ? new Array(w * h).fill(null) : undefined
  if (picture && region && cellColors) {
    for (let c = 0; c < w * h; c++) {
      const ch = picture.rows[Math.floor(c / w)][c % w]
      mask[c] = ch === '.' ? 0 : 1
      region[c] = ch.charCodeAt(0)
      cellColors[c] = PICTURE_COLORS[ch] ?? null
    }
  }
  const occ = new Int16Array(w * h).fill(-1)
  // rayCover[c]: arrows whose ray passes through cell c.
  const rayCover: number[][] = Array.from({ length: w * h }, () => [])
  // waitsOn[a]: arrows sitting on a's ray.
  const waitsOn: number[][] = []
  const arrows: Arrow[] = []

  const free = (c: number) => mask[c] === 1 && occ[c] === -1
  const sameRegion = (a: number, b: number) => !region || region[a] === region[b]

  const reach = (starts: number[]): Uint8Array => {
    const seen = new Uint8Array(arrows.length)
    const stack = starts.slice()
    for (const s of starts) seen[s] = 1
    while (stack.length) {
      for (const b of waitsOn[stack.pop()!]) {
        if (!seen[b]) {
          seen[b] = 1
          stack.push(b)
        }
      }
    }
    return seen
  }

  // A cell is safe for an arrow if nothing that arrow (transitively) waits on is aiming through it.
  const cellOk = (c: number, seen: Uint8Array) => rayCover[c].every((a) => !seen[a])

  const tryPlace = (head: number, minAccept: number): boolean => {
    const hx = head % w
    const hy = Math.floor(head / w)
    const lane = [hy, w - 1 - hx, h - 1 - hy, hx]
    const dirs = shuffle(rng, [0, 1, 2, 3] as Dir[])
    if (rng() < cfg.tangle) dirs.sort((a, b) => lane[b] - lane[a])

    for (const d of dirs) {
      const bx = hx - DX[d]
      const by = hy - DY[d]
      if (bx < 0 || by < 0 || bx >= w || by >= h) continue
      const back = by * w + bx
      if (!free(back) || !sameRegion(back, head)) continue

      const ray = rayCells(w, h, head, d)
      const outs = [...new Set(ray.map((c) => occ[c]).filter((a) => a >= 0))]
      const seen = reach(outs)
      if (!cellOk(head, seen) || !cellOk(back, seen)) continue

      const own = new Set(ray)
      const cells = [head, back]
      own.add(head).add(back)
      let cur = back
      let walk = ((d + 2) % 4) as Dir
      const target = randInt(rng, cfg.minLen, cfg.maxLen)
      while (cells.length < target) {
        const cx = cur % w
        const cy = Math.floor(cur / w)
        const opts: Dir[] = []
        for (const nd of [0, 1, 2, 3] as Dir[]) {
          const nx = cx + DX[nd]
          const ny = cy + DY[nd]
          if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
          const c = ny * w + nx
          if (free(c) && sameRegion(c, head) && !own.has(c) && cellOk(c, seen)) opts.push(nd)
        }
        if (!opts.length) break
        walk = opts.includes(walk) && rng() < cfg.straight ? walk : opts[Math.floor(rng() * opts.length)]
        cur = (cy + DY[walk]) * w + cx + DX[walk]
        cells.push(cur)
        own.add(cur)
      }
      if (cells.length < minAccept) continue

      const id = arrows.length
      arrows.push({ id, cells: cells.reverse(), dir: d })
      waitsOn.push(outs)
      for (const c of cells) {
        occ[c] = id
        for (const a of rayCover[c]) waitsOn[a].push(id)
      }
      for (const c of ray) rayCover[c].push(id)
      return true
    }
    return false
  }

  // Grow a neighbouring arrow's tail into a leftover cell.
  const extendInto = (c: number): boolean => {
    const x = c % w
    const y = Math.floor(c / w)
    for (const d of shuffle(rng, [0, 1, 2, 3])) {
      const nx = x + DX[d]
      const ny = y + DY[d]
      if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
      const id = occ[ny * w + nx]
      if (id < 0 || !sameRegion(c, ny * w + nx)) continue
      const arrow = arrows[id]
      if (arrow.cells[0] !== ny * w + nx || arrow.cells.length >= cfg.maxLen + 2) continue
      if (!cellOk(c, reach([id]))) continue
      arrow.cells.unshift(c)
      occ[c] = id
      for (const a of rayCover[c]) waitsOn[a].push(id)
      return true
    }
    return false
  }

  const pool: number[] = []
  for (let c = 0; c < w * h; c++) if (mask[c]) pool.push(c)

  let fails = 0
  while (pool.length && fails < 40) {
    const i = Math.floor(rng() * pool.length)
    const c = pool[i]
    if (occ[c] !== -1) {
      pool[i] = pool[pool.length - 1]
      pool.pop()
    } else if (tryPlace(c, cfg.minLen)) fails = 0
    else fails++
  }

  // Fill what is left: shorter arrows first, then stretch tails into the gaps.
  for (let pass = 0, changed = true; changed && pass < 6; pass++) {
    changed = false
    const rest = shuffle(rng, pool.filter((c) => occ[c] === -1))
    for (const c of rest) if (occ[c] === -1 && tryPlace(c, 2)) changed = true
    for (const c of rest) if (occ[c] === -1 && extendInto(c)) changed = true
  }

  return { w, h, mask, arrows, cellColors }
}
