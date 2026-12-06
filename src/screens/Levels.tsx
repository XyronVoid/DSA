import { useLayoutEffect, useRef, useState } from 'react'
import { ArrowRight, Back, Star } from '../components/icons'
import { PictureThumb } from '../components/PictureThumb'
import { kindOf, levelSpec, MAX_LEVEL } from '../game/difficulty'
import type { Nav } from '../nav'
import { starBalance, useProgress } from '../store/progress'

/** Distance between two levels along the map, in px. */
const STEP = 88
const PAD_TOP = 120
/** Extra room at the top for the clouds that hide the levels still to come. */
const CLOUD_ROOM = 120
const PAD_BOTTOM = 96
/** The path swings left, right and back once every 8 levels. */
const SWING = Math.PI / 4
/** Levels just off screen are kept drawn so scrolling never shows a gap. */
const OVERSCAN = 260

const clamp = (v: number, lo: number, hi: number) => Math.max(lo, Math.min(hi, v))

/** The campaign as a winding path: level 1 at the bottom, the player's position marked on it. */
export function Levels({ nav }: { nav: Nav }) {
  const save = useProgress()
  const scroller = useRef<HTMLDivElement>(null)
  const raf = useRef(0)
  const [size, setSize] = useState({ w: 0, h: 0 })
  const [win, setWin] = useState({ lo: 1, hi: 1 })
  /** Which way the player's level lies when it has scrolled out of view: -1 up, 1 down, 0 in view. */
  const [away, setAway] = useState(0)

  const here = save.unlocked
  // The map always runs a little past the player's furthest level.
  const count = Math.min(MAX_LEVEL, Math.max(20, Math.ceil((here + 12) / 10) * 10))
  const more = count < MAX_LEVEL
  const height = PAD_TOP + (more ? CLOUD_ROOM : 0) + (count - 1) * STEP + PAD_BOTTOM
  const reach = Math.min(size.w * 0.3, 150)

  // Both take fractions, so the path can be drawn between levels.
  const yOf = (n: number) => height - PAD_BOTTOM - (n - 1) * STEP
  const xOf = (n: number) => size.w / 2 + reach * Math.sin((n - 1) * SWING)

  // Only the levels near the screen exist in the page, so level 900 scrolls as well as level 9.
  const sync = () => {
    const el = scroller.current
    if (!el) return
    const top = el.scrollTop
    const h = el.clientHeight
    const levelAt = (y: number) => 1 + (height - PAD_BOTTOM - y) / STEP
    const lo = clamp(Math.floor(levelAt(top + h + OVERSCAN)), 1, count)
    const hi = clamp(Math.ceil(levelAt(top - OVERSCAN)), 1, count)
    setWin((w) => (w.lo === lo && w.hi === hi ? w : { lo, hi }))
    const off = yOf(here) - (top + h / 2)
    setAway(Math.abs(off) > h * 0.65 ? Math.sign(off) : 0)
  }

  const centre = (smooth: boolean) => {
    const el = scroller.current
    if (!el) return
    const top = yOf(here) - el.clientHeight / 2
    if (smooth && el.scrollTo) el.scrollTo({ top, behavior: 'smooth' })
    else el.scrollTop = top
  }

  useLayoutEffect(() => {
    const el = scroller.current!
    const measure = () =>
      setSize((s) => (s.w === el.clientWidth && s.h === el.clientHeight ? s : { w: el.clientWidth, h: el.clientHeight }))
    measure()
    centre(false)
    sync()
    const ro = new ResizeObserver(() => {
      measure()
      sync()
    })
    ro.observe(el)
    return () => {
      ro.disconnect()
      cancelAnimationFrame(raf.current)
    }
    // Runs once: the map is rebuilt every time this screen opens.
  }, [])

  const onScroll = () => {
    if (raf.current) return
    raf.current = requestAnimationFrame(() => {
      raf.current = 0
      sync()
    })
  }

  // The stretch of path on screen, drawn one level past each end so it never looks cut off.
  const from = Math.max(1, win.lo - 1)
  // With more levels to come, the path runs on up into the clouds.
  const to = win.hi >= count ? count + (more ? 2.5 : 0) : win.hi + 1
  const pathTop = yOf(to) - 30
  const points = (a: number, b: number) => {
    let out = ''
    for (let t = a; t <= b + 1e-6; t += 0.125) out += `${xOf(t).toFixed(1)},${(yOf(t) - pathTop).toFixed(1)} `
    return out
  }
  const walked = Math.min(to, here)

  const levels: number[] = []
  for (let n = win.lo; n <= win.hi; n++) levels.push(n)
  const cleared = Object.keys(save.stars).length

  return (
    <div className="screen">
      <header className="bar">
        <button className="icon-btn" onClick={nav.back} aria-label="Back">
          <Back />
        </button>
        <div className="bar-title">
          <strong>Levels</strong>
          <span className="tag">
            {cleared} / {MAX_LEVEL}
          </span>
        </div>
        <span className="chip">
          <Star /> {starBalance(save)}
        </span>
      </header>

      <div className="map" ref={scroller} onScroll={onScroll}>
        <div className="map-track" style={{ height }}>
          {more && (
            <div className="map-clouds" aria-hidden>
              <i />
              <i />
            </div>
          )}
          <p className="map-cap">{more ? `More levels ahead · ${MAX_LEVEL} in total` : `Level ${MAX_LEVEL} is the final level`}</p>

          {size.w > 0 && (
            <svg className="map-path" style={{ top: pathTop, height: (to - from) * STEP + 60 }} aria-hidden>
              <polyline className="ahead" points={points(from, to)} />
              {walked > from && <polyline className="walked" points={points(from, walked)} />}
            </svg>
          )}

          {size.w > 0 &&
            levels.map((n) => {
              const kind = kindOf(n)
              const stars = save.stars[n]
              const done = stars !== undefined
              const locked = n > here
              const current = n === here && !done
              const picture = kind === 'picture' ? levelSpec(n).picture : null
              const x = xOf(n)
              const state = locked ? ', locked' : done ? `, ${stars} of 3 stars` : ', not completed'
              return (
                <button
                  key={n}
                  className={`stop ${kind}${locked ? ' locked' : ''}${done ? ' done' : ''}${current ? ' current' : ''}`}
                  style={{ left: x, top: yOf(n) }}
                  disabled={locked}
                  aria-label={`Level ${n}${picture ? `, ${picture.name} picture` : kind === 'boss' ? ', boss' : ''}${state}`}
                  onClick={() => nav.go({ name: 'game', mode: { kind: 'level', n } })}
                >
                  <span className="stop-face">
                    {picture ? <PictureThumb picture={picture} muted={!done} /> : <span className="stop-n">{n}</span>}
                  </span>
                  {current && <span className={`stop-flag ${x < size.w / 2 ? 'right' : 'left'}`}>Play</span>}
                  {(done || kind !== 'normal') && (
                    <span className="stop-tag">
                      {picture && <span>{n}</span>}
                      {done ? (
                        <span className="stop-stars">
                          {[0, 1, 2].map((s) => (
                            <span key={s} className={s < stars ? 'on' : ''}>
                              <Star />
                            </span>
                          ))}
                        </span>
                      ) : (
                        <span>{picture ? picture.name : 'Boss'}</span>
                      )}
                    </span>
                  )}
                </button>
              )
            })}
        </div>
      </div>

      {away !== 0 && (
        <button className={`map-jump ${away > 0 ? 'down' : 'up'}`} onClick={() => centre(true)}>
          Level {here} <ArrowRight />
        </button>
      )}
    </div>
  )
}
