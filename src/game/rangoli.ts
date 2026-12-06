import { mulberry32 } from './rng'
import type { Level } from './types'

/**
 * What a cleared cell turns into. Every board hides artwork under its arrows: picture levels hide
 * their picture, every other level hides a rangoli made for that board. Each arrow that escapes
 * paints the cells it was lying on.
 */
export const Shape = {
  None: 0,
  Tile: 1,
  Dot: 2,
  Diamond: 3,
  /** A small kolam dot. */
  Speck: 4,
  /** A plain square: one pixel of a picture. */
  Pixel: 5,
} as const
export type Shape = (typeof Shape)[keyof typeof Shape]

export interface Art {
  kind: 'rangoli' | 'picture'
  /** One colour per cell; null means the theme's line colour, so it stays visible on light themes. */
  colors: (string | null)[]
  shapes: Uint8Array
}

// Festival colours. Each has four strong colours plus the theme's own line colour.
const PALETTES: (string | null)[][] = [
  ['#ff8c1a', '#ffd23f', '#e63946', '#2a9d8f', null], // genda: marigold garlands
  ['#ff4fa3', '#7b5cff', '#22c1ee', '#ffd23f', null], // holi
  ['#0fa3a3', '#2f6fed', '#36c46f', '#f6c12c', null], // mor: peacock
  ['#ffb000', '#ff6b35', '#e0245e', '#9d4edd', null], // diwali
  ['#e5383b', '#ff9e00', '#f6c12c', '#4da3ff', null], // kumkum
  ['#3ecf8e', '#ff5a5f', '#ffd23f', '#a97bff', null], // mehendi
]

// Band styles, walked outward from the centre.
const STYLES: Shape[][] = [
  [Shape.Tile, Shape.Dot, Shape.Diamond, Shape.Speck],
  [Shape.Diamond, Shape.Tile, Shape.Speck, Shape.Dot],
  [Shape.Tile, Shape.Diamond, Shape.Dot, Shape.Tile, Shape.Speck],
  [Shape.Dot, Shape.Tile, Shape.Tile, Shape.Speck, Shape.Diamond],
]

type Metric = (x: number, y: number) => number

// x and y are whole-cell distances from the centre, so every pattern is mirrored both ways.
const METRICS: Metric[] = [
  (x, y) => x + y, // diamond rings
  (x, y) => Math.max(x, y), // square rings
  (x, y) => Math.round(Math.hypot(x, y)), // circles
  (x, y) => Math.max(x, y) + Math.floor(Math.min(x, y) / 2), // eight-point star
  (x, y) => x + y + (x === y ? 1 : 0), // diamonds with petals on the diagonals
]

/** A rangoli sized to this board; the same seed always gives the same design. */
export function rangoliArt(seed: number, w: number, h: number, mask: Uint8Array): Art {
  const rng = mulberry32(seed ^ 0x5eed)
  const palette = PALETTES[Math.floor(rng() * PALETTES.length)]
  const styles = STYLES[Math.floor(rng() * STYLES.length)]
  const metric = METRICS[Math.floor(rng() * METRICS.length)]
  const band = 1 + Math.floor(rng() * 2)
  const shift = Math.floor(rng() * palette.length)
  const spokes = rng() < 0.6
  const cx = (w - 1) / 2
  const cy = (h - 1) / 2

  const colors: (string | null)[] = new Array(w * h).fill(null)
  const shapes = new Uint8Array(w * h)
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const c = y * w + x
      if (!mask[c]) continue
      const ix = Math.floor(Math.abs(x - cx))
      const iy = Math.floor(Math.abs(y - cy))
      const b = Math.floor(metric(ix, iy) / band)
      let shape = styles[b % styles.length]
      let color = palette[(b + shift) % palette.length]
      if (ix + iy === 0) {
        // The centre is always a solid flower.
        shape = Shape.Tile
        color = palette[shift % palette.length] ?? palette[0]
      } else if (spokes && (ix === iy || ix === 0 || iy === 0) && b % 2 === 1) {
        // Spokes along the axes and diagonals cut across the rings, like the lines of a kolam.
        shape = Shape.Diamond
        color = palette[(b + shift + 2) % palette.length]
      } else if (shape === Shape.Dot && (ix + iy) % 2 === 1) {
        shape = Shape.Speck
      }
      shapes[c] = shape
      colors[c] = color
    }
  }
  return { kind: 'rangoli', colors, shapes }
}

/** The hidden artwork for a level: its picture when it has one, otherwise a rangoli. */
export function artFor(level: Level, seed: number): Art {
  if (level.cellColors) {
    const shapes = new Uint8Array(level.w * level.h)
    for (let c = 0; c < shapes.length; c++) if (level.mask[c]) shapes[c] = Shape.Pixel
    return { kind: 'picture', colors: level.cellColors, shapes }
  }
  return rangoliArt(seed, level.w, level.h, level.mask)
}
