import { PICTURE_COLORS, type Picture } from '../game/pictures'

/** The picture as pixel art. `muted` hides the colours, for pictures not solved yet. */
export function PictureThumb({ picture, muted }: { picture: Picture; muted?: boolean }) {
  const paths: Record<string, string> = {}
  picture.rows.forEach((row, y) => {
    for (let x = 0; x < row.length; x++) {
      const ch = row[x]
      if (ch !== '.') paths[ch] = `${paths[ch] ?? ''}M${x + 0.06} ${y + 0.06}h.88v.88h-.88z`
    }
  })
  return (
    <svg className="thumb" viewBox={`0 0 ${picture.rows[0].length} ${picture.rows.length}`} aria-hidden>
      {Object.entries(paths).map(([ch, d]) => (
        <path key={ch} d={d} fill={muted ? 'var(--edge-strong)' : (PICTURE_COLORS[ch] ?? 'var(--line)')} />
      ))}
    </svg>
  )
}
