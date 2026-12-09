import type { CSSProperties } from 'react'

/** The logo's three-by-three board; the top-left tile is still dark, the rest are lit. */
const TILES = [
  [null, '#ff7eb6', '#ff5a6e'],
  ['#4da3ff', '#a97bff', '#ffcf3a'],
  ['#3ecf8e', '#ffcf3a', '#ff9838'],
]

/** The app's logo, as on the launcher icon: an arrow lighting up a picture as it leaves the board. */
export function Mark({ className, style }: { className?: string; style?: CSSProperties }) {
  return (
    <svg className={className} style={style} viewBox="80 44 424 388" aria-hidden>
      {TILES.flatMap((row, r) =>
        row.map((fill, c) => (
          <rect
            key={`${r}-${c}`}
            className={fill ? 'tile' : 'tile blank'}
            x={86 + c * 118}
            y={86 + r * 118}
            width={104}
            height={104}
            rx={24}
            fill={fill ?? undefined}
          />
        )),
      )}
      <path className="stem" d="M138 380V256H256V138H322" />
      <path className="tip" d="M440 138L316 56V220Z" />
      <path className="spark" d="M452 300l9 -27 9 27 27 9 -27 9 -9 27 -9 -27 -27 -9z" />
    </svg>
  )
}
