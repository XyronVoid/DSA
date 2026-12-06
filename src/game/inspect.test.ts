import { describe, expect, it } from 'vitest'
import { levelSpec } from './difficulty'
import { generateLevel } from './generator'
import { inspectLevel } from './inspect'

describe('level inspector', () => {
  it('reports a full solution in waves that never go backwards', () => {
    for (const n of [1, 9, 45, 158, 777, 5002, 9999]) {
      const spec = levelSpec(n)
      const level = generateLevel(spec.seed, spec)
      const r = inspectLevel(level)
      expect(r.order.length).toBe(level.arrows.length)
      expect(new Set(r.order).size).toBe(level.arrows.length)
      for (let i = 1; i < r.wave.length; i++) expect(r.wave[i] >= r.wave[i - 1]).toBe(true)
      expect(r.wave[r.wave.length - 1] + 1).toBe(r.depth)
      expect(r.wave.filter((w) => w === 0).length).toBe(r.openers)
      expect(r.used).toBeLessThan(r.cells + 1)
    }
  })
})
