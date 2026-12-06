import { describe, expect, it } from 'vitest'
import { dailySpec, kindOf, levelSpec, MAX_LEVEL, tierOf } from './difficulty'
import { generateLevel } from './generator'
import { PICTURES } from './pictures'
import { solve } from './solver'
import { DX, DY, type Level } from './types'

function check(level: Level) {
  const { w, h, mask, arrows } = level
  const seen = new Set<number>()
  arrows.forEach((a, i) => {
    expect(a.id).toBe(i)
    expect(a.cells.length).toBeGreaterThanOrEqual(2)
    for (const c of a.cells) {
      expect(c).toBeGreaterThanOrEqual(0)
      expect(c).toBeLessThan(w * h)
      expect(mask[c]).toBe(1)
      expect(seen.has(c)).toBe(false)
      seen.add(c)
    }
    for (let k = 1; k < a.cells.length; k++) {
      const dx = (a.cells[k] % w) - (a.cells[k - 1] % w)
      const dy = Math.floor(a.cells[k] / w) - Math.floor(a.cells[k - 1] / w)
      expect(Math.abs(dx) + Math.abs(dy)).toBe(1)
      if (k === a.cells.length - 1) expect([dx, dy]).toEqual([DX[a.dir], DY[a.dir]])
    }
  })
  expect(solve(level).solved).toBe(true)
  return seen.size / mask.reduce((s, v) => s + v, 0)
}

describe('generateLevel', () => {
  it('builds valid, solvable, well-filled boards for every campaign level', () => {
    let fill = 0
    let worst = 1
    for (let n = 1; n <= MAX_LEVEL; n++) {
      const spec = levelSpec(n)
      const f = check(generateLevel(spec.seed, spec))
      fill += f
      worst = Math.min(worst, f)
    }
    console.log(`fill: avg ${((fill / MAX_LEVEL) * 100).toFixed(1)}%, worst ${(worst * 100).toFixed(1)}%`)
    expect(fill / MAX_LEVEL).toBeGreaterThan(0.85)
  }, 120_000)

  it('builds valid daily boards', () => {
    for (let d = 1; d <= 28; d++) {
      for (let m = 1; m <= 12; m++) {
        const spec = dailySpec(`2026-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`)
        check(generateLevel(spec.seed, spec))
      }
    }
  }, 60_000)

  it('makes every 5th level a picture and walks the whole picture list', () => {
    const seen = new Set<string>()
    for (let n = 1; n <= MAX_LEVEL; n++) {
      const spec = levelSpec(n)
      expect(kindOf(n) === 'picture').toBe(n % 5 === 0)
      expect(Boolean(spec.picture)).toBe(n % 5 === 0)
      if (spec.picture) seen.add(spec.picture.id)
    }
    expect(levelSpec(5).picture?.id).toBe('heart')
    expect(seen.size).toBe(PICTURES.length)
  })

  it('is deterministic for a level number', () => {
    const a = generateLevel(levelSpec(42).seed, levelSpec(42))
    const b = generateLevel(levelSpec(42).seed, levelSpec(42))
    expect(a.arrows).toEqual(b.arrows)
  })

  it('gets harder: later levels start with a smaller share of free arrows', () => {
    const share = (from: number, to: number) => {
      let s = 0
      for (let n = from; n <= to; n++) {
        const spec = levelSpec(n)
        const level = generateLevel(spec.seed, spec)
        s += solve(level).openers / level.arrows.length
      }
      return s / (to - from + 1)
    }
    const early = share(1, 10)
    const late = share(81, 100)
    console.log(`free at start: levels 1-10 ${(early * 100).toFixed(0)}%, levels 81-100 ${(late * 100).toFixed(0)}%`)
    expect(late).toBeLessThan(early)
  })

  it('names a difficulty for every level, rising through the campaign', () => {
    expect([1, 30, 31, 150, 151, 600, 601, 2000, 2001, MAX_LEVEL].map(tierOf)).toEqual([
      'easy', 'easy', 'normal', 'normal', 'hard', 'hard', 'expert', 'expert', 'master', 'master',
    ])
  })

  it('uses longer arrows and bigger boards deep into the campaign', () => {
    const avg = (from: number, to: number) => {
      let len = 0
      let count = 0
      for (let n = from; n <= to; n++) {
        if (kindOf(n) !== 'normal') continue
        const spec = levelSpec(n)
        const level = generateLevel(spec.seed, spec)
        len += level.arrows.reduce((s, a) => s + a.cells.length, 0) / level.arrows.length
        count++
      }
      return len / count
    }
    expect(avg(9000, 9100)).toBeGreaterThan(avg(100, 200))
  })
})
