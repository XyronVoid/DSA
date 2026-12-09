import { useEffect, useRef } from 'react'
import { Album, ArrowRight, Calendar, Flame, Gear, Grid, Star } from '../components/icons'
import { Mark } from '../components/Mark'
import { ALBUM, collectedCount } from '../game/album'
import { newGame } from '../game/engine'
import { generateLevel, type GenConfig } from '../game/generator'
import { MAX_LEVEL } from '../game/difficulty'
import { artFor } from '../game/rangoli'
import type { Nav } from '../nav'
import { Board } from '../render/board'
import { currentStreak, dayKey, starBalance, useProgress } from '../store/progress'
import { themeById } from '../theme'

const DEMO: GenConfig = { w: 10, h: 10, minLen: 3, maxLen: 8, tangle: 0.4, straight: 0.55, mask: null }

export function Home({ nav }: { nav: Nav }) {
  const save = useProgress()
  const theme = themeById(save.theme)
  const canvasRef = useRef<HTMLCanvasElement>(null)

  // A board that keeps solving itself behind the title.
  useEffect(() => {
    const board = new Board(canvasRef.current!, theme, { demo: true })
    let seed = Math.floor(Math.random() * 1e6)
    const next = () => {
      const level = generateLevel(seed, DEMO)
      board.load(newGame(level), artFor(level, seed++))
    }
    next()
    let rest = 0
    const iv = setInterval(() => {
      if (board.autoStep()) return
      if (++rest > 3) {
        rest = 0
        next()
      }
    }, 440)
    return () => {
      clearInterval(iv)
      board.destroy()
    }
  }, [theme])

  const today = dayKey()
  const dailyDone = save.daily.stars[today] !== undefined
  const here = save.unlocked

  // The stretch the player is on: from just after the last boss up to the next one.
  const boss = here % 10 === 9 ? here : here - (here % 10) + 9
  const stretch: number[] = []
  for (let n = Math.max(1, boss - 9); n <= boss; n++) stretch.push(n)
  const cleared = stretch.filter((n) => save.stars[n] !== undefined).length
  const allDone = save.stars[here] !== undefined
  const reward = ALBUM.some((set) => collectedCount(save, set) === set.pictures.length && !save.album.includes(set.id))

  return (
    <div className="home">
      <canvas ref={canvasRef} className="home-demo" aria-hidden />
      <header className="home-top">
        <span className="chips">
          <span className="chip" aria-label={`${starBalance(save)} stars`}>
            <Star /> {starBalance(save)}
          </span>
          <span className="chip" aria-label={`Daily streak: ${currentStreak(save)} days`}>
            <Flame /> {currentStreak(save)}
          </span>
        </span>
        <button className="chip chip-btn" onClick={() => nav.go({ name: 'settings' })}>
          <Gear /> Settings
        </button>
      </header>

      <div className="home-mid">
        <Mark className="home-mark" />
        <h1 className="home-name">ArrowLight</h1>
        <p className="home-sub">Picture Puzzle</p>

        <div className="stretch">
          <div className="stretch-head">
            <span>Level {here}</span>
            <b>{allDone ? 'All levels complete' : here === boss ? 'Boss level' : `Boss at ${boss}`}</b>
          </div>
          <div className="stretch-bar" role="img" aria-label={`${cleared} of ${stretch.length} levels cleared on the way to boss level ${boss}`}>
            {stretch.map((n) => {
              const done = save.stars[n] !== undefined
              return <i key={n} className={`${n === boss ? 'boss' : ''}${done ? ' done' : n === here ? ' now' : ''}`} />
            })}
          </div>
        </div>
      </div>

      <div className="home-actions">
        <button className="btn primary" onClick={() => nav.go({ name: 'game', mode: { kind: 'level', n: here } })}>
          Play Level {here} <ArrowRight />
        </button>
        <div className="home-row">
          <button className="btn ghost stack" onClick={() => nav.go({ name: 'levels' })}>
            <Grid />
            Levels
          </button>
          <button className="btn ghost stack" onClick={() => nav.go({ name: 'album' })}>
            <Album />
            Album
            {reward && <i className="badge" aria-label="Reward ready" />}
          </button>
          <button className="btn ghost stack" onClick={() => nav.go({ name: 'game', mode: { kind: 'daily', date: today } })}>
            <Calendar />
            {dailyDone ? 'Chase Done' : 'Daily Chase'}
          </button>
        </div>
        {save.dev && (
          <button className="btn ghost dev-home" onClick={() => nav.go({ name: 'gallery' })}>
            Dev · See All {MAX_LEVEL.toLocaleString('en-IN')} Levels
          </button>
        )}
      </div>
    </div>
  )
}
