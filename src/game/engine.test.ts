import { describe, expect, it } from 'vitest'
import { hintArrow, MAX_HEARTS, newGame, probe, revive, tap } from './engine'
import type { Level } from './types'

// 4x1 row: arrow 0 (cells 0,1) points right at arrow 1 (cells 2,3), which points right off the board.
const level = (): Level => ({
  w: 4,
  h: 1,
  mask: new Uint8Array(4).fill(1),
  arrows: [
    { id: 0, cells: [0, 1], dir: 1 },
    { id: 1, cells: [2, 3], dir: 1 },
  ],
})

describe('engine', () => {
  it('a heart refill lets a lost game carry on, and only a lost game', () => {
    const g = newGame(level())
    expect(revive(g)).toBe(false)
    for (let i = 0; i < MAX_HEARTS; i++) tap(g, 0)
    expect(g.hearts).toBe(0)
    expect(tap(g, 1)).toBe(null)
    expect(revive(g)).toBe(true)
    expect(g.hearts).toBe(1)
    expect(tap(g, 1)).toEqual({ kind: 'escape', ray: 0 })
    expect(tap(g, 0)).toEqual({ kind: 'escape', ray: 2 })
    expect(g.left).toBe(0)
    expect(revive(g)).toBe(false)
  })

  it('a blocked tap costs a heart and leaves the arrow in place', () => {
    const g = newGame(level())
    expect(probe(g, 0)).toEqual({ free: 0, blocker: 1 })
    expect(tap(g, 0)).toEqual({ kind: 'blocked', free: 0, blocker: 1 })
    expect(g.hearts).toBe(MAX_HEARTS - 1)
    expect(g.alive[0]).toBe(1)
    expect(g.left).toBe(2)
  })

  it('a clear ray removes the arrow and frees its cells', () => {
    const g = newGame(level())
    expect(hintArrow(g)).toBe(1)
    expect(tap(g, 1)).toEqual({ kind: 'escape', ray: 0 })
    expect(g.left).toBe(1)
    expect([...g.occ]).toEqual([0, 0, -1, -1])
    expect(tap(g, 0)).toEqual({ kind: 'escape', ray: 2 })
    expect(g.left).toBe(0)
    expect(g.hearts).toBe(MAX_HEARTS)
    expect(hintArrow(g)).toBe(-1)
  })

  it('ignores taps on removed arrows and after the hearts run out', () => {
    const g = newGame(level())
    tap(g, 0)
    tap(g, 0)
    tap(g, 0)
    expect(g.hearts).toBe(0)
    expect(tap(g, 1)).toBeNull()
    expect(g.left).toBe(2)
  })

  it('a shield forgives the first blocked tap without costing a heart', () => {
    const g = newGame(level(), 1)
    expect(tap(g, 0)).toEqual({ kind: 'blocked', free: 0, blocker: 1, shielded: true })
    expect(g.hearts).toBe(MAX_HEARTS)
    expect(tap(g, 0)).toEqual({ kind: 'blocked', free: 0, blocker: 1 })
    expect(g.hearts).toBe(MAX_HEARTS - 1)
  })
})
