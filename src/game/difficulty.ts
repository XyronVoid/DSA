import type { GenConfig } from './generator'
import { CAMPAIGN_SHAPES, MASKS } from './masks'
import { PICTURES } from './pictures'
import { hashSeed, mulberry32 } from './rng'

export type LevelKind = 'normal' | 'picture' | 'boss' | 'daily'

export interface LevelSpec extends GenConfig {
  seed: number
  kind: LevelKind
}

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v))

/** The campaign ends here; every level up to it is generated from its number. */
export const MAX_LEVEL = 10_000

/** Every 5th level is a picture; the level right before each 10 is a boss. */
export const kindOf = (n: number): LevelKind => (n % 5 === 0 ? 'picture' : n % 10 === 9 ? 'boss' : 'normal')

export type Tier = 'easy' | 'normal' | 'hard' | 'expert' | 'master'

const TIERS: [number, Tier][] = [
  [2001, 'master'],
  [601, 'expert'],
  [151, 'hard'],
  [31, 'normal'],
  [1, 'easy'],
]

/** The difficulty band a campaign level belongs to, shown on its header. */
export const tierOf = (n: number): Tier => TIERS.find(([from]) => n >= from)?.[1] ?? 'easy'

/** Normal levels from here on are sometimes cut into a shape, like a heart or a cloud. */
const SHAPES_FROM = 40

export function levelSpec(n: number): LevelSpec {
  const seed = hashSeed(n)
  const kind = kindOf(n)
  const t = Math.min(1, (n - 1) / 80)
  // Grows fast early, then flattens out.
  const e = 1 - (1 - t) * (1 - t)
  const wobble = n > 10 ? (seed % 3) - 1 : 0
  let w = clamp(Math.round(5 + 9 * e) + wobble, 5, 14)
  let h = clamp(Math.round(6 + 14 * e), 6, 20)
  if (n === 1) [w, h] = [4, 5]
  let minLen = n < 8 ? 2 : 3
  let maxLen = Math.round(3 + 9 * e)
  let tangle = n < 4 ? 0 : 0.1 + 0.6 * t
  let straight = 0.55

  // The board is full size by level 80. After that, depth keeps raising the challenge all the way
  // to the last level, quickly at first and then slowly: longer, more winding arrows, more of them
  // in each other's way, and boards that vary in size from one level to the next.
  const depth = n <= 80 ? 0 : Math.min(1, Math.log(n / 80) / Math.log(MAX_LEVEL / 80))
  if (depth > 0) {
    const rng = mulberry32(seed ^ 0x51ab)
    w = clamp(Math.round(12 + 3 * depth + rng() * 3 - 1.5), 11, 15)
    h = clamp(Math.round(17 + 6 * depth + rng() * 4 - 2), 15, 23)
    minLen = 3 + Math.round(2 * depth)
    maxLen = Math.round(12 + 8 * depth)
    tangle = 0.7 + 0.15 * depth
    straight = 0.55 - 0.25 * depth
    // The first level of every ten is a breather before the climb to the next boss.
    if (n % 10 === 1) {
      w -= 3
      h -= 4
      minLen = 3
      maxLen -= 4
      tangle -= 0.2
    }
  }

  let mask: LevelSpec['mask'] = null
  if (n >= SHAPES_FROM && kind === 'normal' && n % 10 !== 1 && seed % 3 === 0) {
    mask = CAMPAIGN_SHAPES[(seed >>> 4) % CAMPAIGN_SHAPES.length]
    // A shape cuts away the corners, so the board grows to keep about as many arrows.
    w = Math.min(16, w + 2)
    h = Math.min(23, h + 2)
  }

  const spec: LevelSpec = {
    seed,
    kind,
    w,
    h,
    minLen,
    maxLen,
    tangle,
    straight,
    mask,
  }
  if (kind === 'picture') {
    const picture = PICTURES[(n / 5 - 1) % PICTURES.length]
    spec.picture = picture
    spec.w = picture.rows[0].length
    spec.h = picture.rows.length
    spec.minLen = 2
    spec.maxLen = clamp(spec.maxLen, 4, 9)
  } else if (kind === 'boss') {
    spec.w = Math.min(16, w + 2)
    spec.h = Math.min(24, h + 4)
    spec.tangle = Math.min(0.9, spec.tangle + 0.15)
  }
  return spec
}

/** A puzzle from the picture gallery; later pictures are bigger and more tangled. */
export function pictureSpec(id: string): LevelSpec {
  const i = Math.max(0, PICTURES.findIndex((p) => p.id === id))
  const picture = PICTURES[i]
  const t = i / (PICTURES.length - 1)
  return {
    seed: hashSeed(5000 + i),
    kind: 'picture',
    w: picture.rows[0].length,
    h: picture.rows.length,
    minLen: 2,
    maxLen: Math.round(5 + 4 * t),
    tangle: 0.2 + 0.45 * t,
    straight: 0.55,
    mask: null,
    picture,
  }
}

/** date is a local YYYY-MM-DD key. */
export function dailySpec(date: string): LevelSpec {
  const seed = hashSeed(Number(date.replaceAll('-', '')) || 1)
  const shaped = seed % 3 === 0
  return {
    seed,
    kind: 'daily',
    w: shaped ? 15 : 13,
    h: shaped ? 15 : 18,
    minLen: 3,
    maxLen: 10,
    tangle: 0.6,
    straight: 0.55,
    mask: shaped ? MASKS[(seed >>> 3) % MASKS.length] : null,
  }
}
