import { useLayoutEffect, useRef, useState } from 'react'
import { Back } from '../components/icons'
import { kindOf, levelSpec, MAX_LEVEL, tierOf, type Tier } from '../game/difficulty'
import { generateLevel } from '../game/generator'
import type { Level } from '../game/types'
import type { Nav } from '../nav'
import { drawArrow, drawShape, pathPoints } from '../render/draw'
import { useProgress } from '../store/progress'
import { themeById, type Theme } from '../theme'

const COLS = 2
const GAP = 10
const PAD = 14
/** Board area height as a share of the card's width. */
const ASPECT = 1.4
const LABEL = 30
/** Rows kept drawn above and below the screen, so a fast scroll shows no blanks. */
const OVERSCAN = 2
const TIER_STARTS: [Tier, number][] = [
  ['easy', 1],
  ['normal', 31],
  ['hard', 151],
  ['expert', 601],
  ['master', 2001],
]

// Boards scrolled past recently, so scrolling back up does not rebuild them.
const cache = new Map<number, Level>()
function boardFor(n: number): Level {
  let level = cache.get(n)
  if (!level) {
    const spec = levelSpec(n)
    level = generateLevel(spec.seed, spec)
    cache.set(n, level)
    if (cache.size > 300) cache.delete(cache.keys().next().value as number)
  }
  return level
}

function drawBoard(canvas: HTMLCanvasElement, level: Level, theme: Theme) {
  const dpr = window.devicePixelRatio || 1
  const W = canvas.clientWidth
  const H = canvas.clientHeight
  if (!W || !H) return
  canvas.width = Math.round(W * dpr)
  canvas.height = Math.round(H * dpr)
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  const { w, h, mask, arrows } = level
  const scale = Math.min((W - 12) / w, (H - 12) / h)
  ctx.setTransform(dpr * scale, 0, 0, dpr * scale, (dpr * (W - w * scale)) / 2, (dpr * (H - h * scale)) / 2)
  const occ = new Uint8Array(w * h)
  for (const a of arrows) for (const c of a.cells) occ[c] = 1
  // Empty board cells show as dots, so a board's shape reads even where no arrow lies.
  for (let c = 0; c < w * h; c++) if (mask[c] && !occ[c]) drawShape(ctx, 4, (c % w) + 0.5, Math.floor(c / w) + 0.5, 1.4, theme.dot)
  const wt = theme.weight ?? 1
  for (const a of arrows) {
    const color = theme.palette ? theme.palette[a.id % theme.palette.length] : theme.line
    drawArrow(ctx, pathPoints(a, w, 0, a.cells.length - 1), color, 0, wt)
  }
}

function Card({ n, theme, done, onOpen }: { n: number; theme: Theme; done?: number; onOpen: () => void }) {
  const ref = useRef<HTMLCanvasElement>(null)
  useLayoutEffect(() => {
    if (ref.current) drawBoard(ref.current, boardFor(n), theme)
  }, [n, theme])
  const spec = levelSpec(n)
  const kind = kindOf(n)
  const label = spec.picture ? spec.picture.name : kind === 'boss' ? 'Boss' : spec.mask ? spec.mask : tierOf(n)
  return (
    <button className={`gal-card ${kind}`} onClick={onOpen} aria-label={`Level ${n}, ${label}`}>
      <canvas ref={ref} aria-hidden />
      <span className="gal-label">
        <b>{n}</b>
        <span>{label}</span>
        {done !== undefined && <i>{'★'.repeat(done)}</i>}
      </span>
    </button>
  )
}

/** Developer mode: every level's board in one long scrolling grid, 1 to 10,000. */
export function Gallery({ nav }: { nav: Nav }) {
  const save = useProgress()
  const theme = themeById(save.theme)
  const scroller = useRef<HTMLDivElement>(null)
  const [view, setView] = useState({ w: 0, h: 0, top: 0 })
  const [jump, setJump] = useState('')

  const cardW = Math.max(0, (view.w - PAD * 2 - GAP * (COLS - 1)) / COLS)
  const rowH = cardW * ASPECT + LABEL + GAP
  const rows = Math.ceil(MAX_LEVEL / COLS)

  useLayoutEffect(() => {
    const el = scroller.current!
    const measure = () => setView({ w: el.clientWidth, h: el.clientHeight, top: el.scrollTop })
    measure()
    const ro = new ResizeObserver(measure)
    ro.observe(el)
    return () => ro.disconnect()
  }, [])

  const scrollTo = (n: number) => {
    const el = scroller.current
    if (!el || !rowH) return
    el.scrollTop = Math.floor((Math.min(MAX_LEVEL, Math.max(1, n)) - 1) / COLS) * rowH
  }

  const first = rowH ? Math.max(0, Math.floor(view.top / rowH) - OVERSCAN) : 0
  const last = rowH ? Math.min(rows - 1, Math.ceil((view.top + view.h) / rowH) + OVERSCAN) : -1
  const cards: number[] = []
  for (let r = first; r <= last; r++) for (let c = 0; c < COLS; c++) if (r * COLS + c < MAX_LEVEL) cards.push(r * COLS + c + 1)
  const showing = rowH ? Math.min(MAX_LEVEL, Math.floor(view.top / rowH) * COLS + 1) : 1

  return (
    <div className="screen gallery-screen">
      <header className="bar">
        <button className="icon-btn" onClick={nav.back} aria-label="Back">
          <Back />
        </button>
        <div className="bar-title">
          <strong>All Levels</strong>
          <span className="tag">from {showing.toLocaleString('en-IN')}</span>
        </div>
        <form
          className="gal-go"
          onSubmit={(e) => {
            e.preventDefault()
            const n = Math.floor(Number(jump))
            if (n >= 1) scrollTo(n)
            setJump('')
          }}
        >
          <input
            type="number"
            inputMode="numeric"
            min={1}
            max={MAX_LEVEL}
            placeholder="Go to…"
            value={jump}
            onChange={(e) => setJump(e.target.value)}
            aria-label="Go to level"
          />
        </form>
      </header>
      <div className="gal-tools">
        {TIER_STARTS.map(([tier, n]) => (
          <button key={tier} className={`gal-tier${tierOf(showing) === tier ? ' on' : ''}`} onClick={() => scrollTo(n)}>
            {tier}
          </button>
        ))}
      </div>
      <div className="gal-scroll" ref={scroller} onScroll={(e) => {
          const top = e.currentTarget.scrollTop
          setView((v) => (v.top === top ? v : { ...v, top }))
        }}>
        <div className="gal-track" style={{ height: rows * rowH + PAD }}>
          {cardW > 0 &&
            cards.map((n) => {
              const i = n - 1
              return (
                <div
                  key={n}
                  className="gal-slot"
                  style={{
                    top: Math.floor(i / COLS) * rowH + PAD / 2,
                    left: PAD + (i % COLS) * (cardW + GAP),
                    width: cardW,
                    height: rowH - GAP,
                  }}
                >
                  <Card n={n} theme={theme} done={save.stars[n]} onOpen={() => nav.go({ name: 'inspect', n })} />
                </div>
              )
            })}
        </div>
      </div>
    </div>
  )
}
