import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { Back } from '../components/icons'
import { kindOf, levelSpec, MAX_LEVEL, tierOf } from '../game/difficulty'
import { generateLevel } from '../game/generator'
import { inspectLevel } from '../game/inspect'
import { artFor, type Art } from '../game/rangoli'
import type { Level } from '../game/types'
import type { Nav } from '../nav'
import { drawArrow, drawShape, pathPoints } from '../render/draw'
import { useProgress } from '../store/progress'
import { themeById, type Theme } from '../theme'

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v))
const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1)
/** Time between steps while the solution plays. */
const PLAY_MS = 140
/** How far a finger must travel sideways to change level. */
const SWIPE_PX = 50

/** Draws the board with the first `steps` arrows of the solution gone and the next one lit. */
function render(canvas: HTMLCanvasElement, level: Level, art: Art, theme: Theme, order: number[], steps: number) {
  const dpr = window.devicePixelRatio || 1
  const W = canvas.clientWidth
  const H = canvas.clientHeight
  if (!W || !H) return
  canvas.width = Math.round(W * dpr)
  canvas.height = Math.round(H * dpr)
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  const { w, h, mask, arrows } = level
  const scale = Math.min((W - 24) / w, (H - 24) / h)
  const ox = (W - w * scale) / 2
  const oy = (H - h * scale) / 2
  ctx.setTransform(dpr * scale, 0, 0, dpr * scale, dpr * ox, dpr * oy)
  ctx.clearRect(-ox / scale, -oy / scale, W / scale, H / scale)

  const gone = new Uint8Array(arrows.length)
  for (let i = 0; i < steps; i++) gone[order[i]] = 1
  const occ = new Int16Array(w * h).fill(-1)
  for (const a of arrows) if (!gone[a.id]) for (const c of a.cells) occ[c] = a.id

  for (let c = 0; c < w * h; c++) {
    if (!mask[c] || occ[c] !== -1) continue
    const x = (c % w) + 0.5
    const y = Math.floor(c / w) + 0.5
    if (art.shapes[c]) drawShape(ctx, art.shapes[c], x, y, 1, art.colors[c] ?? theme.line)
    else drawShape(ctx, 4, x, y, 1, theme.dot)
  }
  const wt = theme.weight ?? 1
  const next = steps < order.length ? order[steps] : -1
  for (const a of arrows) {
    if (gone[a.id] || a.id === next) continue
    const pts = pathPoints(a, w, 0, a.cells.length - 1)
    drawArrow(ctx, pts, theme.bg, 0.16 * wt, wt)
    drawArrow(ctx, pts, theme.palette ? theme.palette[a.id % theme.palette.length] : theme.line, 0, wt)
  }
  if (next >= 0) {
    const a = arrows[next]
    const pts = pathPoints(a, w, 0, a.cells.length - 1)
    ctx.shadowColor = theme.accent
    ctx.shadowBlur = 14 * dpr
    drawArrow(ctx, pts, theme.accent, 0, wt)
    ctx.shadowBlur = 0
  }
}

/** Developer mode: swipe through every level, scrub through its solution and read its numbers. */
export function Inspector({ start, nav }: { start: number; nav: Nav }) {
  const save = useProgress()
  const theme = themeById(save.theme)
  const [n, setN] = useState(clamp(start, 1, MAX_LEVEL))
  const [steps, setSteps] = useState(0)
  const [playing, setPlaying] = useState(false)
  const [jump, setJump] = useState('')
  const canvas = useRef<HTMLCanvasElement>(null)
  const swipe = useRef<{ x: number; y: number } | null>(null)

  const spec = useMemo(() => levelSpec(n), [n])
  const level = useMemo(() => generateLevel(spec.seed, spec), [spec])
  const art = useMemo(() => artFor(level, spec.seed), [level, spec])
  const report = useMemo(() => inspectLevel(level), [level])
  const total = report.order.length

  const goTo = (m: number) => {
    setN(clamp(Math.round(m), 1, MAX_LEVEL))
    setSteps(0)
    setPlaying(false)
  }

  useLayoutEffect(() => {
    const el = canvas.current
    if (!el) return
    const draw = () => render(el, level, art, theme, report.order, steps)
    draw()
    const ro = new ResizeObserver(draw)
    ro.observe(el)
    return () => ro.disconnect()
  }, [level, art, theme, report, steps])

  useEffect(() => {
    if (!playing) return
    if (steps >= total) return setPlaying(false)
    const t = setTimeout(() => setSteps((s) => s + 1), PLAY_MS)
    return () => clearTimeout(t)
  }, [playing, steps, total])

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.target instanceof HTMLInputElement) return
      if (e.key === 'ArrowLeft') goTo(n - 1)
      if (e.key === 'ArrowRight') goTo(n + 1)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  })

  const kind = kindOf(n)
  const wave = steps > 0 ? report.wave[steps - 1] + 1 : 0
  const facts: [string, string][] = [
    ['Tier', cap(tierOf(n))],
    ['Type', cap(spec.picture ? `picture · ${spec.picture.name}` : spec.mask ? `${kind} · ${spec.mask}` : kind)],
    ['Board', `${level.w} × ${level.h}`],
    ['Arrows', String(level.arrows.length)],
    ['Length', `avg ${report.avgLen.toFixed(1)} · max ${report.longest}`],
    ['Filled', `${Math.round((report.used / report.cells) * 100)}% of ${report.cells}`],
    ['Free at start', `${report.openers} (${Math.round((report.openers / level.arrows.length) * 100)}%)`],
    ['Solve depth', `${report.depth} waves`],
    ['Seed', String(spec.seed)],
  ]

  return (
    <div className="screen inspector">
      <header className="bar">
        <button className="icon-btn" onClick={nav.back} aria-label="Back">
          <Back />
        </button>
        <div className="bar-title">
          <strong>Level {n}</strong>
          <span className="tag">{kind === 'normal' ? tierOf(n) : kind}</span>
        </div>
        <span className="chip">Inspector</span>
      </header>

      <div
        className="insp-stage"
        onPointerDown={(e) => (swipe.current = { x: e.clientX, y: e.clientY })}
        onPointerUp={(e) => {
          const s = swipe.current
          swipe.current = null
          if (!s) return
          const dx = e.clientX - s.x
          if (Math.abs(dx) > SWIPE_PX && Math.abs(dx) > Math.abs(e.clientY - s.y)) goTo(n + (dx < 0 ? 1 : -1))
        }}
      >
        <canvas ref={canvas} aria-label={`Level ${n} board`} />
        <button className="insp-side left" onClick={() => goTo(n - 1)} disabled={n <= 1} aria-label="Previous level">
          ‹
        </button>
        <button className="insp-side right" onClick={() => goTo(n + 1)} disabled={n >= MAX_LEVEL} aria-label="Next level">
          ›
        </button>
      </div>

      <div className="insp-panel">
        <div className="insp-scrub">
          <button className="pill" onClick={() => setSteps((s) => Math.max(0, s - 1))} aria-label="Step back">
            ‹
          </button>
          <input
            type="range"
            min={0}
            max={total}
            value={steps}
            onChange={(e) => {
              setPlaying(false)
              setSteps(Number(e.target.value))
            }}
            aria-label="Solution step"
          />
          <button className="pill" onClick={() => setSteps((s) => Math.min(total, s + 1))} aria-label="Step forward">
            ›
          </button>
        </div>
        <p className="insp-step">
          Step {steps} of {total} · wave {wave} of {report.depth}
          {steps < total ? ' · the lit arrow leaves next' : ' · solved'}
        </p>
        <div className="insp-actions">
          <button
            className="btn ghost"
            onClick={() => {
              if (steps >= total) setSteps(0)
              setPlaying((p) => !p)
            }}
          >
            {playing ? 'Pause' : steps >= total ? 'Replay' : 'Play Solution'}
          </button>
          <button className="btn primary" onClick={() => nav.go({ name: 'game', mode: { kind: 'level', n } })}>
            Play Level
          </button>
        </div>
        <dl className="insp-facts">
          {facts.map(([k, v]) => (
            <div key={k}>
              <dt>{k}</dt>
              <dd>{v}</dd>
            </div>
          ))}
        </dl>
        <form
          className="dev-jump"
          onSubmit={(e) => {
            e.preventDefault()
            const m = Math.floor(Number(jump))
            if (m >= 1 && m <= MAX_LEVEL) goTo(m)
            setJump('')
          }}
        >
          <input
            type="number"
            inputMode="numeric"
            min={1}
            max={MAX_LEVEL}
            placeholder="Go to level…"
            value={jump}
            onChange={(e) => setJump(e.target.value)}
            aria-label="Go to level"
          />
          <button className="btn primary" type="submit">
            Go
          </button>
        </form>
        <p className="dev-note">Swipe the board left or right for the next or previous level.</p>
      </div>
    </div>
  )
}
