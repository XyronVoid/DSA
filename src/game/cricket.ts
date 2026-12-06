import type { Level } from './types'

/**
 * The daily puzzle is a run chase. Every arrow that escapes is a ball that scores runs by its
 * length; a blocked tap is a wicket. The target is every run on the board, so finishing the board
 * is chasing it down, and the scorecard to beat is fewer wickets in less time.
 */
export const runsFor = (len: number) => (len >= 8 ? 6 : len >= 6 ? 4 : len === 5 ? 3 : len === 4 ? 2 : 1)

export const chaseTarget = (level: Level) => level.arrows.reduce((sum, a) => sum + runsFor(a.cells.length), 0)

export interface Innings {
  runs: number
  balls: number
  wickets: number
  fours: number
  sixes: number
}

export const freshInnings = (): Innings => ({ runs: 0, balls: 0, wickets: 0, fours: 0, sixes: 0 })

/** Scores one ball; `call` is what the commentator shouts, if anything. */
export function playBall(inn: Innings, kind: 'escape' | 'blocked', len: number): { innings: Innings; call: string | null } {
  if (kind === 'blocked') {
    return { innings: { ...inn, balls: inn.balls + 1, wickets: inn.wickets + 1 }, call: 'OUT!' }
  }
  const r = runsFor(len)
  const next = {
    ...inn,
    runs: inn.runs + r,
    balls: inn.balls + 1,
    fours: inn.fours + (r === 4 ? 1 : 0),
    sixes: inn.sixes + (r === 6 ? 1 : 0),
  }
  // Milestones beat boundaries: crossing 50 or 100 is the bigger moment.
  const crossed = (m: number) => inn.runs < m && next.runs >= m
  const call = crossed(100) ? 'CENTURY!' : crossed(50) ? 'FIFTY!' : r === 6 ? 'SIX!' : r === 4 ? 'FOUR!' : null
  return { innings: next, call }
}
