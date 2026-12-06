import { headOf, rayCells, type Level } from './types'

export const MAX_HEARTS = 3

export interface Game {
  level: Level
  /** Arrow id per cell, -1 when empty. */
  occ: Int16Array
  alive: Uint8Array
  left: number
  hearts: number
  moves: number
  /** Blocked taps that are forgiven before hearts start to go (early levels only). */
  shield: number
}

export type TapResult =
  | { kind: 'escape'; ray: number }
  | { kind: 'blocked'; free: number; blocker: number; shielded?: true }

export function newGame(level: Level, shield = 0): Game {
  const occ = new Int16Array(level.w * level.h).fill(-1)
  for (const a of level.arrows) for (const c of a.cells) occ[c] = a.id
  return {
    level,
    occ,
    alive: new Uint8Array(level.arrows.length).fill(1),
    left: level.arrows.length,
    hearts: MAX_HEARTS,
    moves: 0,
    shield,
  }
}

/** Free cells in front of the head, and what it would hit (-1 for a clear run to the edge). */
export function probe(g: Game, id: number): { free: number; blocker: number } {
  const a = g.level.arrows[id]
  const ray = rayCells(g.level.w, g.level.h, headOf(a), a.dir)
  for (let i = 0; i < ray.length; i++) {
    const b = g.occ[ray[i]]
    if (b !== -1) return { free: i, blocker: b }
  }
  return { free: ray.length, blocker: -1 }
}

export function tap(g: Game, id: number): TapResult | null {
  if (!g.alive[id] || g.hearts <= 0) return null
  g.moves++
  const { free, blocker } = probe(g, id)
  if (blocker !== -1) {
    if (g.shield > 0) {
      g.shield--
      return { kind: 'blocked', free, blocker, shielded: true }
    }
    g.hearts--
    return { kind: 'blocked', free, blocker }
  }
  g.alive[id] = 0
  g.left--
  for (const c of g.level.arrows[id].cells) g.occ[c] = -1
  return { kind: 'escape', ray: free }
}

/** Gives a game that has run out of hearts one heart back. False if the game is not out of hearts. */
export function revive(g: Game): boolean {
  if (g.hearts > 0 || g.left === 0) return false
  g.hearts = 1
  return true
}

/** An arrow that can leave right now, or -1. */
export function hintArrow(g: Game): number {
  for (const a of g.level.arrows) if (g.alive[a.id] && probe(g, a.id).blocker === -1) return a.id
  return -1
}
