import { describe, expect, it } from 'vitest'
import { chaseTarget, freshInnings, playBall, runsFor } from './cricket'
import type { Level } from './types'

describe('daily chase', () => {
  it('scores longer arrows higher', () => {
    expect([2, 3, 4, 5, 6, 7, 8, 10].map(runsFor)).toEqual([1, 1, 2, 3, 4, 4, 6, 6])
  })

  it('sets the target to every run on the board', () => {
    const level = { arrows: [{ cells: [0, 1, 2, 3] }, { cells: new Array(9).fill(0) }] } as unknown as Level
    expect(chaseTarget(level)).toBe(8)
  })

  it('keeps the scorecard and calls the big moments', () => {
    let inn = freshInnings()
    let r = playBall(inn, 'escape', 9)
    expect(r.call).toBe('SIX!')
    inn = r.innings
    r = playBall(inn, 'blocked', 9)
    expect(r.call).toBe('OUT!')
    inn = r.innings
    expect(inn).toEqual({ runs: 6, balls: 2, wickets: 1, fours: 0, sixes: 1 })
    inn = { ...inn, runs: 47 }
    expect(playBall(inn, 'escape', 5).call).toBe('FIFTY!')
    expect(playBall(inn, 'escape', 2).call).toBe(null)
  })
})
