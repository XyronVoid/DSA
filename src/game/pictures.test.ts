import { describe, expect, it } from 'vitest'
import { pictureSpec } from './difficulty'
import { generateLevel } from './generator'
import { PICTURE_COLORS, PICTURES } from './pictures'
import { solve } from './solver'

describe('pictures', () => {
  it('are well-formed grids of known colours', () => {
    const ids = new Set(PICTURES.map((p) => p.id))
    expect(ids.size).toBe(PICTURES.length)
    for (const p of PICTURES) {
      for (const row of p.rows) {
        expect(row.length, `${p.id} row "${row}"`).toBe(p.rows[0].length)
        for (const ch of row) expect(ch === '.' || ch in PICTURE_COLORS, `${p.id} has "${ch}"`).toBe(true)
      }
    }
  })

  it('become solvable boards whose arrows each stay in one colour', () => {
    const report: string[] = []
    for (const p of PICTURES) {
      const spec = pictureSpec(p.id)
      const level = generateLevel(spec.seed, spec)
      expect(solve(level).solved).toBe(true)
      let used = 0
      for (const a of level.arrows) {
        used += a.cells.length
        const chars = new Set(a.cells.map((c) => p.rows[Math.floor(c / level.w)][c % level.w]))
        expect(chars.size, `${p.id} arrow ${a.id} crosses colours`).toBe(1)
        expect(chars.has('.')).toBe(false)
      }
      const cells = level.mask.reduce((s, v) => s + v, 0)
      report.push(`${p.id} ${level.w}x${level.h}: ${level.arrows.length} arrows, ${Math.round((used / cells) * 100)}% filled`)
      expect(used / cells, `${p.id} fill`).toBeGreaterThan(0.8)
    }
    console.log(report.join('\n'))
  })
})
