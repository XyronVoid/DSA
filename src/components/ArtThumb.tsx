import type { Art } from '../game/rangoli'

function cellPath(shape: number, x: number, y: number): string {
  const cx = x + 0.5
  const cy = y + 0.5
  switch (shape) {
    case 1:
    case 5:
      return `M${x + 0.06} ${y + 0.06}h.88v.88h-.88z`
    case 2:
      return `M${cx - 0.36} ${cy}a.36 .36 0 1 0 .72 0a.36 .36 0 1 0 -.72 0z`
    case 3:
      return `M${cx} ${cy - 0.5}L${cx + 0.5} ${cy}L${cx} ${cy + 0.5}L${cx - 0.5} ${cy}z`
    case 4:
      return `M${cx - 0.15} ${cy}a.15 .15 0 1 0 .3 0a.15 .15 0 1 0 -.3 0z`
    default:
      return ''
  }
}

/** A finished board's artwork (rangoli or picture) as a small image. */
export function ArtThumb({ art, w, h }: { art: Art; w: number; h: number }) {
  const paths = new Map<string, string>()
  for (let c = 0; c < w * h; c++) {
    const shape = art.shapes[c]
    if (!shape) continue
    const key = art.colors[c] ?? 'var(--line)'
    paths.set(key, (paths.get(key) ?? '') + cellPath(shape, c % w, Math.floor(c / w)))
  }
  return (
    <svg className="thumb" viewBox={`0 0 ${w} ${h}`} aria-hidden>
      {[...paths].map(([fill, d]) => (
        <path key={fill} d={d} fill={fill} />
      ))}
    </svg>
  )
}
