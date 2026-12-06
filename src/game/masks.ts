export type MaskName = 'diamond' | 'heart' | 'circle' | 'plus' | 'star' | 'ring' | 'hexagon' | 'drop' | 'cloud'

/** Shapes for the daily puzzle. */
export const MASKS: MaskName[] = ['diamond', 'heart', 'circle', 'plus', 'star', 'ring']

/** Shapes the campaign cuts some of its boards into. */
export const CAMPAIGN_SHAPES: MaskName[] = [...MASKS, 'hexagon', 'drop', 'cloud']

const STAR = Array.from({ length: 10 }, (_, i) => {
  const r = i % 2 ? 0.5 : 1.12
  const a = -Math.PI / 2 + (i * Math.PI) / 5
  return [Math.cos(a) * r, Math.sin(a) * r + 0.08]
})

function inPolygon(poly: number[][], x: number, y: number): boolean {
  let inside = false
  for (let i = 0, j = poly.length - 1; i < poly.length; j = i++) {
    const [xi, yi] = poly[i]
    const [xj, yj] = poly[j]
    if (yi > y !== yj > y && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) inside = !inside
  }
  return inside
}

// u, v are the cell centre in [-1, 1], v pointing down.
function inside(name: MaskName, u: number, v: number): boolean {
  switch (name) {
    case 'circle':
      return u * u + v * v <= 1.02
    case 'diamond':
      return Math.abs(u) + Math.abs(v) <= 1.05
    case 'ring': {
      const r = u * u + v * v
      return r <= 1.02 && r >= 0.17
    }
    case 'plus':
      return Math.abs(u) <= 0.4 || Math.abs(v) <= 0.4
    case 'heart': {
      const x = u * 1.2
      const y = -v * 1.15 + 0.12
      return (x * x + y * y - 1) ** 3 - x * x * y * y * y <= 0
    }
    case 'star':
      return inPolygon(STAR, u, v)
    case 'hexagon':
      return Math.abs(v) <= 0.96 && Math.abs(u) + Math.abs(v) * 0.55 <= 1.04
    case 'drop': {
      // A water drop: round at the bottom, coming to a point at the top.
      const r = 0.66
      const cy = 0.32
      if (u * u + (v - cy) ** 2 <= r * r) return true
      return v < cy && v > -1 && Math.abs(u) <= (r * (v + 1)) / (1 + cy)
    }
    case 'cloud': {
      const puff = (x: number, y: number, r: number) => (u - x) ** 2 + (v - y) ** 2 <= r * r
      return puff(-0.5, 0.25, 0.5) || puff(0.5, 0.25, 0.5) || puff(0, -0.2, 0.68) || (Math.abs(u) <= 0.55 && v >= 0 && v <= 0.72)
    }
  }
}

export function makeMask(name: MaskName | null, w: number, h: number): Uint8Array {
  const m = new Uint8Array(w * h)
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      m[y * w + x] = !name || inside(name, ((x + 0.5) / w) * 2 - 1, ((y + 0.5) / h) * 2 - 1) ? 1 : 0
    }
  }
  return m
}
