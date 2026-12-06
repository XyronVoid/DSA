import * as sfx from '../audio/sfx'
import { hintArrow, tap, type Game } from '../game/engine'
import type { Art } from '../game/rangoli'
import { DX, DY, headOf, type Arrow } from '../game/types'
import type { Theme } from '../theme'
import { drawArrow, drawShape, pathPoints } from './draw'
import { Fx } from './fx'

const PAD = 18
const MAX_CELL = 68
// Escaping arrows: start speed and acceleration, in cells per second.
const V0 = 10
const ACC = 90
const INTRO_SPREAD = 360
const INTRO_DUR = 420
const HINT_MS = 5000
const FLASH_MS = 520
const SHAKE_MS = 280
const REVEAL_MS = 280
// Revealed artwork flashes in at full strength, then settles back to a soft background so the
// arrows stay easy to read. The win bloom (a wave of light out from the centre) brings it all back.
const SETTLE_MS = 650
const REST_ALPHA = 0.3
const REST_SIZE = 0.7
const HALO = 0.16
const BLOOM_MS = 520
const BLOOM_STEP = 55
const DRAG_PX = 8

interface Anim {
  arrow: Arrow
  kind: 'escape' | 'bump'
  t0: number
  /** Free cells ahead of the head when it was tapped. */
  free: number
  blocker: number
  hit: boolean
}

export interface MoveEvent {
  kind: 'escape' | 'blocked'
  arrow: Arrow
  /** A blocked tap that was forgiven instead of costing a heart. */
  shielded: boolean
}

export interface BoardOptions {
  /** Hearts or arrows left changed. */
  onChange?: () => void
  /** Called for every tap that counted, before onChange. */
  onMove?: (m: MoveEvent) => void
  onEnd?: (won: boolean) => void
  /** Attract mode: no input, no sound. */
  demo?: boolean
}

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v))
const easeOut = (t: number) => 1 - (1 - t) ** 3

/** Draws a game on a canvas and turns taps, drags and pinches into moves. */
export class Board {
  private ctx: CanvasRenderingContext2D
  private game: Game | null = null
  private dpr = 1
  private cw = 0
  private ch = 0
  // View: CSS px per cell, and the board's top-left in CSS px.
  private scale = 1
  private fit = 1
  private ox = 0
  private oy = 0
  private anims: Anim[] = []
  private busy = new Set<number>()
  private flash = new Map<number, number>()
  private hint = -1
  private hintT = 0
  private introT = 0
  private shakeT = -1e9
  // The hidden artwork: when each cell starts filling in, and when the last one is done.
  private art: Art | null = null
  private revealT = new Float64Array(0)
  private revealEnd = 0
  private bloomT = 0
  private bloomEnd = 0
  private combo = 0
  private over = false
  private raf = 0
  private timer = 0
  private last = 0
  private fx = new Fx()
  private pointers = new Map<number, { x: number; y: number }>()
  private drag: { x: number; y: number; ox: number; oy: number; moved: boolean } | null = null
  private pinch: { d: number; scale: number; wx: number; wy: number } | null = null
  private ro: ResizeObserver

  constructor(
    private canvas: HTMLCanvasElement,
    private theme: Theme,
    private opts: BoardOptions = {},
  ) {
    this.ctx = canvas.getContext('2d')!
    this.ro = new ResizeObserver(() => this.resize())
    this.ro.observe(canvas)
    // Browser tests only: lets a test script drive the board. A real build never sets this.
    if (import.meta.env.TEER_DEBUG && !opts.demo) (window as unknown as Record<string, unknown>).__teerBoard = this
    if (!opts.demo) {
      canvas.addEventListener('pointerdown', this.onDown)
      canvas.addEventListener('pointermove', this.onMove)
      canvas.addEventListener('pointerup', this.onUp)
      canvas.addEventListener('pointercancel', this.onUp)
      canvas.addEventListener('wheel', this.onWheel, { passive: false })
    }
    this.resize()
  }

  destroy() {
    this.ro.disconnect()
    cancelAnimationFrame(this.raf)
    clearTimeout(this.timer)
    this.canvas.removeEventListener('pointerdown', this.onDown)
    this.canvas.removeEventListener('pointermove', this.onMove)
    this.canvas.removeEventListener('pointerup', this.onUp)
    this.canvas.removeEventListener('pointercancel', this.onUp)
    this.canvas.removeEventListener('wheel', this.onWheel)
  }

  setTheme(theme: Theme) {
    this.theme = theme
    this.invalidate()
  }

  load(game: Game, art: Art | null = null) {
    clearTimeout(this.timer)
    this.game = game
    this.art = art
    this.bloomT = 0
    this.bloomEnd = 0
    this.anims = []
    this.busy.clear()
    this.flash.clear()
    this.fx.clear()
    this.hint = -1
    this.combo = 0
    this.over = false
    this.revealT = new Float64Array(game.level.w * game.level.h).fill(-1e9)
    this.revealEnd = 0
    this.introT = performance.now()
    this.fitView()
    this.invalidate()
  }

  /** The game got a heart back after running out: taps count again. */
  revive() {
    clearTimeout(this.timer)
    this.over = false
    this.invalidate()
  }

  /** Highlights an arrow that can leave right now. */
  showHint(): boolean {
    if (!this.game || this.over) return false
    const id = hintArrow(this.game)
    if (id < 0) return false
    this.hint = id
    this.hintT = performance.now()
    this.fitView()
    this.invalidate()
    return true
  }

  /** Plays one correct move; false once the board is clear. */
  autoStep(): boolean {
    if (!this.game) return false
    const id = hintArrow(this.game)
    if (id < 0) return false
    this.tapArrow(id)
    return true
  }

  tapArrow(id: number) {
    const game = this.game
    if (!game || this.over || this.busy.has(id)) return
    const res = tap(game, id)
    if (!res) return
    const arrow = game.level.arrows[id]
    const quiet = this.opts.demo
    if (this.hint === id) this.hint = -1
    if (res.kind === 'escape') {
      const now = performance.now()
      this.combo++
      this.anims.push({ arrow, kind: 'escape', t0: now, free: res.ray, blocker: -1, hit: false })
      const art = this.art
      if (art) {
        // Each cell fills in as the tail slides off it, throwing off a few sparks of its colour.
        const { w } = game.level
        arrow.cells.forEach((c, k) => {
          this.revealT[c] = now + ((Math.sqrt(V0 * V0 + 2 * ACC * (k + 0.5)) - V0) / ACC) * 1000
          this.revealEnd = Math.max(this.revealEnd, this.revealT[c] + REVEAL_MS + SETTLE_MS)
          if (art.shapes[c]) {
            const sx = this.ox + ((c % w) + 0.5) * this.scale
            const sy = this.oy + (Math.floor(c / w) + 0.5) * this.scale
            this.fx.sparks(sx, sy, art.colors[c] ?? this.theme.line, 2)
          }
        })
      }
      if (!quiet) {
        sfx.whoosh(this.combo)
        sfx.buzz(8)
      }
      if (game.left === 0) this.over = true
      this.opts.onMove?.({ kind: 'escape', arrow, shielded: false })
    } else {
      this.combo = 0
      this.busy.add(id)
      this.opts.onMove?.({ kind: 'blocked', arrow, shielded: res.shielded === true })
      this.anims.push({ arrow, kind: 'bump', t0: performance.now(), free: res.free, blocker: res.blocker, hit: false })
      if (game.hearts === 0) this.over = true
    }
    this.opts.onChange?.()
    this.invalidate()
  }

  private resize() {
    const r = this.canvas.getBoundingClientRect()
    this.dpr = Math.min(window.devicePixelRatio || 1, 3)
    this.cw = r.width
    this.ch = r.height
    this.canvas.width = Math.round(r.width * this.dpr)
    this.canvas.height = Math.round(r.height * this.dpr)
    this.fitView()
    this.invalidate()
  }

  private fitView() {
    if (!this.game) return
    const { w, h } = this.game.level
    this.fit = Math.max(4, Math.min((this.cw - PAD * 2) / w, (this.ch - PAD * 2) / h, MAX_CELL))
    this.scale = this.fit
    this.clampView()
  }

  private get maxScale() {
    return Math.max(this.fit, Math.min(this.fit * 3, 84))
  }

  private clampView() {
    if (!this.game) return
    const bw = this.game.level.w * this.scale
    const bh = this.game.level.h * this.scale
    this.ox = bw <= this.cw - PAD * 2 ? (this.cw - bw) / 2 : clamp(this.ox, this.cw - bw - PAD, PAD)
    this.oy = bh <= this.ch - PAD * 2 ? (this.ch - bh) / 2 : clamp(this.oy, this.ch - bh - PAD, PAD)
  }

  private zoomAt(x: number, y: number, scale: number) {
    const wx = (x - this.ox) / this.scale
    const wy = (y - this.oy) / this.scale
    this.scale = clamp(scale, this.fit, this.maxScale)
    this.ox = x - wx * this.scale
    this.oy = y - wy * this.scale
    this.clampView()
    this.invalidate()
  }

  private local(e: { clientX: number; clientY: number }) {
    const r = this.canvas.getBoundingClientRect()
    return { x: e.clientX - r.left, y: e.clientY - r.top }
  }

  private onDown = (e: PointerEvent) => {
    try {
      this.canvas.setPointerCapture(e.pointerId)
    } catch {
      // Capture is only there to keep drags alive outside the canvas.
    }
    const p = this.local(e)
    this.pointers.set(e.pointerId, p)
    if (this.pointers.size === 1) {
      this.drag = { ...p, ox: this.ox, oy: this.oy, moved: false }
    } else if (this.pointers.size === 2) {
      const [a, b] = [...this.pointers.values()]
      const mx = (a.x + b.x) / 2
      const my = (a.y + b.y) / 2
      this.pinch = {
        d: Math.hypot(a.x - b.x, a.y - b.y) || 1,
        scale: this.scale,
        wx: (mx - this.ox) / this.scale,
        wy: (my - this.oy) / this.scale,
      }
      if (this.drag) this.drag.moved = true
    }
  }

  private onMove = (e: PointerEvent) => {
    if (!this.pointers.has(e.pointerId)) return
    const p = this.local(e)
    this.pointers.set(e.pointerId, p)
    if (this.pinch && this.pointers.size >= 2) {
      const [a, b] = [...this.pointers.values()]
      this.scale = clamp((this.pinch.scale * Math.hypot(a.x - b.x, a.y - b.y)) / this.pinch.d, this.fit, this.maxScale)
      this.ox = (a.x + b.x) / 2 - this.pinch.wx * this.scale
      this.oy = (a.y + b.y) / 2 - this.pinch.wy * this.scale
      this.clampView()
      this.invalidate()
    } else if (this.drag) {
      const dx = p.x - this.drag.x
      const dy = p.y - this.drag.y
      if (Math.hypot(dx, dy) > DRAG_PX) this.drag.moved = true
      if (this.drag.moved && !this.pinch) {
        this.ox = this.drag.ox + dx
        this.oy = this.drag.oy + dy
        this.clampView()
        this.invalidate()
      }
    }
  }

  private onUp = (e: PointerEvent) => {
    if (!this.pointers.delete(e.pointerId)) return
    if (this.pointers.size === 0) {
      if (e.type === 'pointerup' && this.drag && !this.drag.moved) this.tapAt(this.local(e))
      this.drag = null
      this.pinch = null
    } else if (this.pointers.size === 1) {
      // One finger left after a pinch: keep panning from where it is, but never count it as a tap.
      const [p] = [...this.pointers.values()]
      this.pinch = null
      this.drag = { ...p, ox: this.ox, oy: this.oy, moved: true }
    }
  }

  private onWheel = (e: WheelEvent) => {
    e.preventDefault()
    const p = this.local(e)
    this.zoomAt(p.x, p.y, this.scale * Math.exp(-e.deltaY * 0.0015))
  }

  private tapAt(p: { x: number; y: number }) {
    const game = this.game
    if (!game) return
    const { w, h } = game.level
    const fx = (p.x - this.ox) / this.scale
    const fy = (p.y - this.oy) / this.scale
    const cx = Math.floor(fx)
    const cy = Math.floor(fy)
    const at = (x: number, y: number) => (x < 0 || y < 0 || x >= w || y >= h ? -1 : game.occ[y * w + x])
    let id = at(cx, cy)
    if (id < 0) {
      // Missed by a little: take the closest arrow cell next door.
      let best = 0.85
      for (let y = cy - 1; y <= cy + 1; y++) {
        for (let x = cx - 1; x <= cx + 1; x++) {
          const d = Math.hypot(x + 0.5 - fx, y + 0.5 - fy)
          if (d < best && at(x, y) >= 0) {
            best = d
            id = at(x, y)
          }
        }
      }
    }
    if (id >= 0) this.tapArrow(id)
  }

  private invalidate() {
    if (!this.raf) this.raf = requestAnimationFrame(this.frame)
  }

  private frame = (now: number) => {
    this.raf = 0
    const dt = clamp((now - this.last) / 1000, 0, 0.1)
    this.last = now
    if (this.draw(now, dt)) this.invalidate()
  }

  private finish(won: boolean) {
    const quiet = this.opts.demo
    let wait = won ? 750 : 400
    if (won && this.art && this.game) {
      // Let the finished artwork glow before the result sheet covers it.
      const { w, h } = this.game.level
      this.bloomT = performance.now()
      this.bloomEnd = this.bloomT + Math.hypot(w, h) * 0.5 * BLOOM_STEP + BLOOM_MS
      wait = this.opts.demo ? 0 : 1250
      if (!quiet) sfx.bloom()
    }
    if (won) {
      const t = this.theme
      const artColors = this.art ? [...new Set(this.art.colors.filter((c): c is string => c !== null))].slice(0, 6) : []
      this.fx.confetti(this.cw, this.ch, [t.accent, t.line, ...(artColors.length ? artColors : (t.palette ?? [t.danger]))])
      if (!quiet) {
        sfx.win()
        sfx.buzz([20, 60, 20, 60, 40])
      }
    } else if (!quiet) sfx.lose()
    clearTimeout(this.timer)
    this.timer = window.setTimeout(() => this.opts.onEnd?.(won), wait)
  }

  private impact(an: Anim, now: number) {
    const game = this.game!
    const { w } = game.level
    const head = headOf(an.arrow)
    this.shakeT = now
    this.flash.set(an.arrow.id, now)
    this.flash.set(an.blocker, now)
    const x = (head % w) + 0.5 + DX[an.arrow.dir] * (an.free + 0.5)
    const y = Math.floor(head / w) + 0.5 + DY[an.arrow.dir] * (an.free + 0.5)
    this.fx.sparks(this.ox + x * this.scale, this.oy + y * this.scale, this.theme.danger, 12)
    if (!this.opts.demo) {
      sfx.bump()
      sfx.buzz([30, 40, 30])
    }
  }

  private paint(a: Arrow, from: number, to: number, now: number, alpha = 1, color?: string) {
    const { ctx, theme } = this
    const level = this.game!.level
    const pts = pathPoints(a, level.w, from, to)
    // Arrows never wear the artwork's colours: what lies under them stays a surprise.
    const base = color ?? (theme.palette ? theme.palette[a.id % theme.palette.length] : theme.line)
    const wt = theme.weight ?? 1
    ctx.globalAlpha = alpha
    // A halo in the background colour keeps the arrow clear wherever it crosses painted cells.
    if (this.art) drawArrow(ctx, pts, theme.bg, HALO * wt, wt)
    drawArrow(ctx, pts, base, 0, wt)
    const f = this.flash.get(a.id)
    if (f !== undefined) {
      ctx.globalAlpha = alpha * clamp(1 - (now - f) / FLASH_MS, 0, 1)
      drawArrow(ctx, pts, theme.danger, 0, wt)
    }
    if (a.id === this.hint) {
      ctx.globalAlpha = 0.65 + 0.35 * Math.sin((now - this.hintT) / 160)
      ctx.shadowColor = theme.accent
      ctx.shadowBlur = 18 * this.dpr
      drawArrow(ctx, pts, theme.accent, 0, wt)
      ctx.shadowBlur = 0
    }
    ctx.globalAlpha = 1
  }

  /** Renders one frame; returns whether anything is still moving. */
  private draw(now: number, dt: number): boolean {
    const { ctx, dpr, game, theme } = this
    ctx.setTransform(1, 0, 0, 1, 0, 0)
    ctx.clearRect(0, 0, this.canvas.width, this.canvas.height)
    if (!game) return false
    const { w, mask, arrows } = game.level
    let moving = false

    for (const [id, t] of this.flash) if (now - t > FLASH_MS) this.flash.delete(id)
    if (this.hint >= 0 && now - this.hintT > HINT_MS) this.hint = -1
    if (this.flash.size || this.hint >= 0) moving = true

    let sx = 0
    let sy = 0
    const shake = (now - this.shakeT) / SHAKE_MS
    if (shake < 1) {
      const amp = 7 * (1 - shake) ** 2
      sx = Math.sin(now * 0.09) * amp
      sy = Math.cos(now * 0.13) * amp
      moving = true
    }
    ctx.setTransform(this.scale * dpr, 0, 0, this.scale * dpr, (this.ox + sx) * dpr, (this.oy + sy) * dpr)

    const art = this.art
    if (art) {
      // Hidden under the arrows; each cell blooms in once the arrow lying on it has left.
      const { h } = game.level
      for (let c = 0; c < mask.length; c++) {
        if (!mask[c] || game.occ[c] !== -1 || !art.shapes[c]) continue
        const age = now - this.revealT[c]
        const k = easeOut(clamp(age / REVEAL_MS, 0, 1))
        if (k <= 0) continue
        const x = (c % w) + 0.5
        const y = Math.floor(c / w) + 0.5
        const settle = easeOut(clamp((age - REVEAL_MS) / SETTLE_MS, 0, 1))
        let alpha = 0.9 * k * (1 - (1 - REST_ALPHA) * settle)
        let size = (0.4 + 0.6 * k) * (1 - (1 - REST_SIZE) * settle)
        if (this.bloomT) {
          // Once the wave reaches a cell it stays at full strength.
          const u = (now - this.bloomT - Math.hypot(x - w / 2, y - h / 2) * BLOOM_STEP) / BLOOM_MS
          const full = clamp(u * 2, 0, 1)
          const pulse = u > 0 && u < 1 ? Math.sin(u * Math.PI) : 0
          alpha += (0.92 - alpha) * full
          size = (size + (1 - size) * full) * (1 + 0.24 * pulse)
        }
        ctx.globalAlpha = Math.min(1, alpha)
        drawShape(ctx, art.shapes[c], x, y, size, art.colors[c] ?? theme.line)
      }
      ctx.globalAlpha = 1
      if (now < this.revealEnd || now < this.bloomEnd) moving = true
    } else {
      ctx.fillStyle = theme.dot
      ctx.beginPath()
      for (let c = 0; c < mask.length; c++) {
        // Dots only mark empty cells; a rounded corner would leave one peeking out.
        if (!mask[c] || game.occ[c] !== -1) continue
        const x = (c % w) + 0.5
        const y = Math.floor(c / w) + 0.5
        ctx.moveTo(x + 0.06, y)
        ctx.arc(x, y, 0.06, 0, Math.PI * 2)
      }
      ctx.fill()
    }

    const introAge = now - this.introT
    const intro = introAge < INTRO_SPREAD + INTRO_DUR
    if (intro) moving = true
    for (const a of arrows) {
      if (!game.alive[a.id] || this.busy.has(a.id)) continue
      let to = a.cells.length - 1
      if (intro) {
        // Arrows draw themselves in from the tail, one after another.
        to *= easeOut(clamp((introAge - (a.id / arrows.length) * INTRO_SPREAD) / INTRO_DUR, 0, 1))
        if (to < 0.05) continue
      }
      this.paint(a, 0, to, now)
    }

    for (let i = this.anims.length - 1; i >= 0; i--) {
      const an = this.anims[i]
      const t = (now - an.t0) / 1000
      const n = an.arrow.cells.length
      if (an.kind === 'escape') {
        const s = V0 * t + 0.5 * ACC * t * t
        const total = an.free + n + 1.5
        if (s >= total) this.anims.splice(i, 1)
        else this.paint(an.arrow, s, s + n - 1, now, clamp((total - s) / 1.5, 0, 1), theme.accent)
        continue
      }
      // Bump: run up to the blocker, hit it, slide back home.
      const reachDist = an.free + 0.3
      const tf = 0.07 + 0.03 * an.free
      const tb = 0.2 + 0.03 * an.free
      let s = reachDist * (t / tf) ** 2
      if (t >= tf) {
        if (!an.hit) {
          an.hit = true
          this.impact(an, now)
        }
        const u = (t - tf) / tb
        if (u >= 1) {
          this.anims.splice(i, 1)
          this.busy.delete(an.arrow.id)
          this.paint(an.arrow, 0, n - 1, now)
          if (game.hearts === 0) this.finish(false)
          continue
        }
        s = reachDist * (1 - easeOut(u))
      }
      this.paint(an.arrow, s, s + n - 1, now)
    }
    if (this.anims.length) moving = true
    else if (this.over && game.left === 0) {
      // The last arrow has left the screen.
      this.over = false
      this.finish(true)
    }

    ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    if (this.fx.step(dt)) moving = true
    this.fx.draw(ctx)
    return moving
  }
}
