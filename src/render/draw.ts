import { DX, DY, headOf, type Arrow } from '../game/types'

// All sizes are in cells; the board sets the canvas transform so one unit is one cell.
const LINE = 0.2
const RADIUS = 0.32
const TIP = 0.32
const BASE = 0.12
const HALF = 0.27

/** Point at arc length `a` along the arrow's cells, carrying on straight past the head. */
function pointAt(arrow: Arrow, w: number, a: number, out: number[]) {
  const n = arrow.cells.length
  if (a >= n - 1) {
    const head = headOf(arrow)
    const over = a - (n - 1)
    out.push((head % w) + 0.5 + DX[arrow.dir] * over, Math.floor(head / w) + 0.5 + DY[arrow.dir] * over)
    return
  }
  const i = Math.floor(a)
  const f = a - i
  const p = arrow.cells[i]
  const q = arrow.cells[i + 1]
  const px = p % w
  const py = Math.floor(p / w)
  out.push(px + 0.5 + ((q % w) - px) * f, py + 0.5 + (Math.floor(q / w) - py) * f)
}

/**
 * The stretch of the arrow's track between arc lengths `from` and `to`, as flat [x, y, ...].
 * At rest that is 0..len-1; a sliding arrow is the same window shifted forward.
 */
export function pathPoints(arrow: Arrow, w: number, from: number, to: number): number[] {
  const out: number[] = []
  pointAt(arrow, w, from, out)
  for (let i = Math.floor(from) + 1; i < to && i <= arrow.cells.length - 1; i++) {
    const c = arrow.cells[i]
    out.push((c % w) + 0.5, Math.floor(c / w) + 0.5)
  }
  pointAt(arrow, w, to, out)
  return out
}

/**
 * `weight` is the theme's arrow thickness (1 is standard); `widen` adds to it, for the halo drawn
 * under arrows that cross artwork.
 */
export function drawArrow(ctx: CanvasRenderingContext2D, pts: number[], color: string, widen = 0, weight = 1) {
  // Drop collinear points so every interior vertex is a real corner.
  const p = [pts[0], pts[1]]
  for (let i = 2; i < pts.length - 2; i += 2) {
    const ax = pts[i] - p[p.length - 2]
    const ay = pts[i + 1] - p[p.length - 1]
    const bx = pts[i + 2] - pts[i]
    const by = pts[i + 3] - pts[i + 1]
    if (Math.abs(ax * by - ay * bx) > 1e-6) p.push(pts[i], pts[i + 1])
  }
  p.push(pts[pts.length - 2], pts[pts.length - 1])
  const m = p.length / 2
  const ex = p[2 * m - 2]
  const ey = p[2 * m - 1]
  let ux = ex - p[2 * m - 4]
  let uy = ey - p[2 * m - 3]
  const len = Math.hypot(ux, uy)
  if (len < 1e-6) return
  ux /= len
  uy /= len

  ctx.strokeStyle = color
  ctx.fillStyle = color
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  ctx.lineWidth = LINE * weight + widen
  ctx.beginPath()
  ctx.moveTo(p[0], p[1])
  for (let i = 1; i < m - 1; i++) {
    const a = Math.hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1])
    const b = Math.hypot(p[2 * i + 2] - p[2 * i], p[2 * i + 3] - p[2 * i + 1])
    // Inner segments share their length between the corners at both ends.
    const r = Math.min(RADIUS, i === 1 ? a : a / 2, i === m - 2 ? b : b / 2)
    ctx.arcTo(p[2 * i], p[2 * i + 1], p[2 * i + 2], p[2 * i + 3], r)
  }
  ctx.lineTo(ex, ey)
  ctx.stroke()

  // Thin arrows keep a head big enough to read the direction at a glance.
  const k = 0.6 + 0.4 * weight
  ctx.beginPath()
  ctx.moveTo(ex + ux * TIP * k, ey + uy * TIP * k)
  ctx.lineTo(ex - ux * BASE * k - uy * HALF * k, ey - uy * BASE * k + ux * HALF * k)
  ctx.lineTo(ex - ux * BASE * k + uy * HALF * k, ey - uy * BASE * k - ux * HALF * k)
  ctx.closePath()
  ctx.lineWidth = 0.07 * weight + widen
  ctx.fill()
  ctx.stroke()
}

/** One cell of revealed artwork, centred on (x, y); `size` 1 fills the cell. */
export function drawShape(ctx: CanvasRenderingContext2D, shape: number, x: number, y: number, size: number, color: string) {
  ctx.fillStyle = color
  ctx.beginPath()
  switch (shape) {
    case 1: {
      // Tile, with a small diamond cut out of its middle like a rangoli stamp.
      const s = 0.9 * size
      if (ctx.roundRect) ctx.roundRect(x - s / 2, y - s / 2, s, s, 0.16 * size)
      else ctx.rect(x - s / 2, y - s / 2, s, s)
      const r = 0.13 * size
      ctx.moveTo(x, y - r)
      ctx.lineTo(x + r, y)
      ctx.lineTo(x, y + r)
      ctx.lineTo(x - r, y)
      ctx.closePath()
      break
    }
    case 2:
      // Dot
      ctx.arc(x, y, 0.36 * size, 0, Math.PI * 2)
      break
    case 3: {
      // Diamond, with a dot cut out of its middle.
      const r = 0.5 * size
      ctx.moveTo(x, y - r)
      ctx.lineTo(x + r, y)
      ctx.lineTo(x, y + r)
      ctx.lineTo(x - r, y)
      ctx.closePath()
      ctx.moveTo(x + 0.1 * size, y)
      ctx.arc(x, y, 0.1 * size, 0, Math.PI * 2)
      break
    }
    case 4:
      // Speck
      ctx.arc(x, y, 0.15 * size, 0, Math.PI * 2)
      break
    case 5: {
      // Pixel
      const s = 0.9 * size
      if (ctx.roundRect) ctx.roundRect(x - s / 2, y - s / 2, s, s, 0.16 * size)
      else ctx.rect(x - s / 2, y - s / 2, s, s)
      break
    }
    default:
      return
  }
  ctx.fill('evenodd')
}
