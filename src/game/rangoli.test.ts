import { describe, expect, it } from 'vitest'
import { dailySpec, levelSpec } from './difficulty'
import { generateLevel } from './generator'
import { artFor, rangoliArt } from './rangoli'

describe('rangoli', () => {
  it('covers every board cell, and only board cells', () => {
    for (let n = 1; n <= 120; n++) {
      const spec = levelSpec(n)
      const level = generateLevel(spec.seed, spec)
      const art = artFor(level, spec.seed)
      expect(art.kind).toBe(spec.picture ? 'picture' : 'rangoli')
      for (let c = 0; c < level.w * level.h; c++) expect(art.shapes[c] > 0, `level ${n} cell ${c}`).toBe(level.mask[c] === 1)
    }
  })

  it('is mirrored left to right and top to bottom', () => {
    for (let seed = 1; seed < 60; seed++) {
      const w = 5 + (seed % 9)
      const h = 6 + (seed % 13)
      const art = rangoliArt(seed * 7919, w, h, new Uint8Array(w * h).fill(1))
      for (let y = 0; y < h; y++) {
        for (let x = 0; x < w; x++) {
          const c = y * w + x
          const mx = y * w + (w - 1 - x)
          const my = (h - 1 - y) * w + x
          expect(art.shapes[c]).toBe(art.shapes[mx])
          expect(art.colors[c]).toBe(art.colors[mx])
          expect(art.shapes[c]).toBe(art.shapes[my])
          expect(art.colors[c]).toBe(art.colors[my])
        }
      }
    }
  })

  it('gives the same design for the same board, and varies between boards', () => {
    const spec = dailySpec('2026-12-04')
    const level = generateLevel(spec.seed, spec)
    expect(artFor(level, spec.seed)).toEqual(artFor(level, spec.seed))
    const designs = new Set<string>()
    for (let seed = 0; seed < 40; seed++) designs.add(JSON.stringify(rangoliArt(seed * 104729, 9, 9, new Uint8Array(81).fill(1))))
    expect(designs.size).toBeGreaterThan(20)
  })
})
