import { useEffect, useMemo, useReducer, useRef, useState } from 'react'
import {
  adMode,
  beginHouseWait,
  finishHouseWait,
  interstitialBeforeLevel,
  noteWin,
  prepareReward,
  watchAd,
  type RewardResult,
} from '../ads'
import { AD_CONFIG } from '../ads/config'
import * as sfx from '../audio/sfx'
import { ArtThumb } from '../components/ArtThumb'
import { ArrowRight, Back, Bulb, Grid, Heart, PlayAd, Restart, Share, Star } from '../components/icons'
import { collectedCount, isCollected, nextPictureLevel, setOf } from '../game/album'
import { chaseTarget, freshInnings, playBall, type Innings } from '../game/cricket'
import { dailySpec, levelSpec, MAX_LEVEL, pictureSpec, tierOf } from '../game/difficulty'
import { MAX_HEARTS, newGame, revive } from '../game/engine'
import { generateLevel } from '../game/generator'
import { PICTURES } from '../game/pictures'
import { artFor } from '../game/rangoli'
import type { Mode, Nav } from '../nav'
import { Board, type MoveEvent } from '../render/board'
import { shareText, shortDate, STORE_LINK } from '../share'
import {
  addHints,
  completeDaily,
  completeLevel,
  completePicture,
  currentSave,
  currentStreak,
  spendHint,
  update,
  useProgress,
} from '../store/progress'
import { themeById } from '../theme'

const REWARD = AD_CONFIG.rewardHints
/** What a rewarded ad can pay for. */
type Reward = 'hints' | 'heart' | 'solve'
const GRANTED: Record<Reward, string> = {
  hints: `${REWARD} hints added.`,
  heart: 'One heart restored. Keep going.',
  solve: 'Sit back and watch it solve itself.',
}
/** A level solved by the Solve button, after an ad, counts as cleared with this many stars. */
const HELPED_STARS = 1
/** The Solve button appears from this level on, so the first levels stay clean. */
const SOLVE_FROM = 3
const REWARD_NOTES: Record<Exclude<RewardResult, 'granted'>, string> = {
  dismissed: 'The ad was closed early, so no reward was given.',
  unavailable: 'No ad is available right now. Please try again shortly.',
  cooldown: 'Please wait a few seconds and try again.',
  'daily-limit': 'Today’s refill limit has been reached. More hints are available tomorrow.',
}
const WIN_TITLES = ['Level Complete', 'Well Done', 'Perfect Clear']
/** Levels up to this one forgive the first blocked tap. */
const SHIELD_UNTIL = 10
/** Quiet time before the hint button starts to glow. */
const NUDGE_MS = 10_000

const clock = (secs: number) => `${Math.floor(secs / 60)}:${String(secs % 60).padStart(2, '0')}`

const specFor = (mode: Mode) =>
  mode.kind === 'level' ? levelSpec(mode.n) : mode.kind === 'daily' ? dailySpec(mode.date) : pictureSpec(mode.id)

/** Where the big button on the win sheet goes, or null when there is nothing after this. */
function nextMode(mode: Mode): Mode | null {
  if (mode.kind === 'level') return mode.n < MAX_LEVEL ? { kind: 'level', n: mode.n + 1 } : null
  if (mode.kind === 'daily') return null
  // Album replays walk on through the pictures already collected.
  const save = currentSave()
  const from = PICTURES.findIndex((p) => p.id === mode.id)
  const next = PICTURES.slice(from + 1).find((p) => isCollected(save, p.id))
  return next ? { kind: 'picture', id: next.id } : null
}

interface Result {
  won: boolean
  stars: number
  secs: number
  /** A picture that joined the album with this win. */
  collected: boolean
  /** The Solve button finished the level. */
  helped: boolean
}

export function Game({ mode, nav }: { mode: Mode; nav: Nav }) {
  const save = useProgress()
  const theme = themeById(save.theme)
  const canvasRef = useRef<HTMLCanvasElement>(null)
  const boardRef = useRef<Board | null>(null)
  const started = useRef(0)
  const [attempt, setAttempt] = useState(0)
  const [, refresh] = useReducer((x: number) => x + 1, 0)
  const [waiting, setWaiting] = useState<Reward | null>(null)
  /** One heart refill per attempt. */
  const revived = useRef(false)
  const [adBusy, setAdBusy] = useState(false)
  const [note, setNote] = useState('')
  const [call, setCall] = useState<{ text: string; id: number } | null>(null)
  const [nudge, setNudge] = useState(false)
  /** The move a hint was last paid for, so showing the same hint again is free. */
  const paidHint = useRef('')
  const leaving = useRef(false)
  const [result, setResult] = useState<Result | null>(null)
  const innings = useRef<Innings>(freshInnings())
  /** The auto-solver, while it runs. */
  const solving = useRef(0)
  const [autoOn, setAutoOn] = useState(false)
  /** This attempt was finished by the Solve button after an ad. */
  const helped = useRef(false)

  const spec = useMemo(() => specFor(mode), [mode])
  const level = useMemo(() => generateLevel(spec.seed, spec), [spec])
  const art = useMemo(() => artFor(level, spec.seed), [level, spec])
  const shield = mode.kind === 'level' && mode.n <= SHIELD_UNTIL ? 1 : 0
  // A new attempt is a fresh game on the same level.
  const game = useMemo(() => newGame(level, shield), [level, attempt, shield])
  const chase = mode.kind === 'daily'
  const target = useMemo(() => chaseTarget(level), [level])
  const picture = spec.picture ?? null
  const set = picture ? setOf(picture.id) : undefined

  const onEnd = useRef((_won: boolean) => {})
  onEnd.current = (won) => {
    const collected = won && picture !== null && !isCollected(currentSave(), picture.id)
    const stars = helped.current ? Math.min(HELPED_STARS, game.hearts) : game.hearts
    if (won && mode.kind === 'level') {
      completeLevel(mode.n, stars)
      noteWin()
    }
    if (won && mode.kind === 'daily') completeDaily(mode.date, stars)
    if (won && mode.kind === 'picture') completePicture(mode.id, stars)
    if (collected) sfx.buy()
    stopSolving()
    setResult({ won, stars, secs: Math.round((performance.now() - started.current) / 1000), collected, helped: helped.current })
  }

  const onMove = useRef((_m: MoveEvent) => {})
  onMove.current = (m) => {
    if (m.shielded) setNote('Saved! Your first slip on this level is free.')
    if (!chase) return
    const ball = playBall(innings.current, m.kind, m.arrow.cells.length)
    innings.current = ball.innings
    if (ball.call) {
      setCall({ text: ball.call, id: performance.now() })
      if (m.kind === 'escape') sfx.boundary(ball.call !== 'FOUR!')
    }
  }

  useEffect(() => {
    const board = new Board(canvasRef.current!, theme, {
      onChange: refresh,
      onMove: (m) => onMove.current(m),
      onEnd: (won) => onEnd.current(won),
    })
    boardRef.current = board
    return () => board.destroy()
    // The board lives for the whole screen; theme changes go through setTheme below.
  }, [])

  const stopSolving = () => {
    clearInterval(solving.current)
    solving.current = 0
    setAutoOn(false)
  }
  useEffect(() => stopSolving, [])

  useEffect(() => {
    stopSolving()
    helped.current = false
    boardRef.current?.load(game, art)
    started.current = performance.now()
    revived.current = false
    innings.current = freshInnings()
    setCall(null)
    setResult(null)
  }, [game, art])

  useEffect(() => {
    boardRef.current?.setTheme(theme)
  }, [theme])

  useEffect(() => {
    if (game.moves > 0 && !save.seenHelp) update((s) => ({ ...s, seenHelp: true }))
  })

  // A player who has gone quiet gets a gentle glow on the hint button.
  useEffect(() => {
    setNudge(false)
    if (result) return
    const t = setTimeout(() => setNudge(true), NUDGE_MS)
    return () => clearTimeout(t)
  }, [game, game.moves, result])

  useEffect(() => {
    if (!call) return
    const t = setTimeout(() => setCall(null), 1000)
    return () => clearTimeout(t)
  }, [call])

  const total = level.arrows.length
  const title = mode.kind === 'level' ? `Level ${mode.n}` : mode.kind === 'daily' ? 'Daily Chase' : (picture?.name ?? 'Picture')
  const tag = spec.kind === 'boss' ? 'boss' : picture ? 'album' : mode.kind === 'level' ? tierOf(mode.n) : null
  const next = nextMode(mode)

  const hints = save.hints
  const hintKey = `${attempt}:${game.moves}`

  // Load the rewarded ad as soon as a button that offers one is about to appear.
  const lost = result !== null && !result.won
  useEffect(() => {
    if (hints === 0 || lost) prepareReward()
  }, [hints, lost])

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(''), 3200)
    return () => clearTimeout(t)
  }, [note])

  const useHint = () => {
    if (result || !boardRef.current) return
    const paid = paidHint.current === hintKey
    if (!paid && hints === 0) return
    if (!boardRef.current.showHint()) return
    if (!paid && !spendHint()) return
    paidHint.current = hintKey
    setNudge(false)
    sfx.hint()
  }

  const give = (what: Reward) => () => {
    if (what === 'hints') return addHints(REWARD)
    if (what === 'solve') {
      helped.current = true
      return autoSolve()
    }
    if (!revive(game)) return
    revived.current = true
    boardRef.current?.revive()
    setResult(null)
  }

  const announce = (r: RewardResult, what: Reward) => {
    if (r === 'granted') sfx.hint()
    // A granted solve speaks for itself: the Solving chip is already showing.
    if (r === 'granted' && what === 'solve') return
    setNote(r === 'granted' ? GRANTED[what] : REWARD_NOTES[r])
  }

  /** Hints are refilled during play; a heart is offered once per attempt, after the last one is lost. */
  const claim = async (what: Reward) => {
    if (adBusy || waiting) return
    if (what === 'heart' ? !lost || revived.current : result || solving.current) return
    sfx.click()
    if (adMode === 'house') {
      const block = beginHouseWait()
      if (block) announce(block, what)
      else setWaiting(what)
      return
    }
    setAdBusy(true)
    const r = await watchAd(give(what))
    setAdBusy(false)
    announce(r, what)
  }

  const goNext = async (to: Mode) => {
    if (leaving.current) return
    leaving.current = true
    if (to.kind === 'level') await interstitialBeforeLevel(to.n)
    nav.replace({ name: 'game', mode: to })
  }
  const restart = () => {
    sfx.click()
    setAttempt((a) => a + 1)
  }

  /** Plays the level out, one safe arrow at a time: free in developer mode, after an ad for everyone else. */
  function autoSolve() {
    if (solving.current || result) return
    setAutoOn(true)
    solving.current = window.setInterval(() => {
      if (!boardRef.current?.autoStep()) stopSolving()
    }, 90)
  }

  const inn = innings.current
  const score = `${inn.runs}/${inn.wickets}`

  const share = () => {
    if (!result) return
    sfx.click()
    const stars = '⭐'.repeat(result.stars)
    let text: string
    if (mode.kind === 'daily') {
      const streak = currentStreak(currentSave())
      text = [
        `🏏 Teer Daily Chase · ${shortDate(mode.date)}`,
        result.won
          ? `Target ${target} chased! ${score} in ${inn.balls} balls ⏱ ${clock(result.secs)}`
          : `All out for ${score} chasing ${target} 😬`,
        `6️⃣ ×${inn.sixes}   4️⃣ ×${inn.fours}`,
        ...(result.won && streak > 1 ? [`🔥 ${streak} din ki streak`] : []),
        'Kya tum kam wicket me chase kar sakte ho? 🏹',
        STORE_LINK,
      ].join('\n')
    } else if (picture) {
      text = [
        `🏹 Teer · ${title} ${stars}`,
        `Arrows hataye aur ${picture.name} nikal aaya! 🖼️`,
        'Tum kitni tasveerein jama kar paoge?',
        STORE_LINK,
      ].join('\n')
    } else {
      text = [
        `🏹 Teer · ${title} ${stars} ⏱ ${clock(result.secs)}`,
        'Har arrow ke neeche chhupi rangoli 🌸 maine poori bana di!',
        'Tum kitne star loge?',
        STORE_LINK,
      ].join('\n')
    }
    void shareText(text)
  }

  const upNext = mode.kind === 'level' && !picture ? nextPictureLevel(mode.n) : null
  const toGo = upNext !== null && mode.kind === 'level' ? upNext - mode.n : 0
  const winKicker = !result?.won
    ? chase
      ? `All out · ${score}`
      : 'No hearts remaining'
    : result.collected && set
      ? `New in your album · ${set.name}`
      : result.helped
        ? `${title} · solved for you`
      : mode.kind === 'daily'
        ? `Daily Chase · ${shortDate(mode.date)}`
        : `${title} completed`
  const winTitle = !result?.won
    ? chase
      ? 'All Out'
      : 'Game Over'
    : chase
      ? 'Chased!'
      : result.helped
        ? 'Solved!'
        : WIN_TITLES[result.stars - 1]
  /** Levels that carry the Solve button keep a strip above the board for it. */
  const solveStrip = !chase && (mode.kind !== 'level' || mode.n >= SOLVE_FROM)
  const offerSolve = !save.dev && solveStrip && !result && !autoOn && game.left > 0

  return (
    <div className="screen game">
      <header className="bar">
        <button className="icon-btn" onClick={nav.back} aria-label="Back">
          <Back />
        </button>
        <div className="bar-title">
          <strong>{title}</strong>
          {tag && <span className="tag">{tag}</span>}
        </div>
        <div className="hearts" aria-label={`${game.hearts} of ${MAX_HEARTS} hearts left`}>
          {Array.from({ length: MAX_HEARTS }, (_, i) => (
            <span key={i} className={i < game.hearts ? 'heart' : 'heart lost'}>
              <Heart />
            </span>
          ))}
        </div>
      </header>

      <div className={`stage${save.dev || solveStrip ? ' has-bar' : ''}`}>
        <canvas ref={canvasRef} aria-label="Game board" />
        {save.dev && (
          <div className="dev-bar">
            <span>
              {level.w}×{level.h} · {total} arrows{spec.mask ? ` · ${spec.mask}` : ''}
            </span>
            <span className="dev-btns">
              {mode.kind === 'level' && <button onClick={() => nav.go({ name: 'inspect', n: mode.n })}>Inspect</button>}
              {!result && (
                <button onClick={autoSolve} disabled={autoOn}>
                  ⚡ Solve
                </button>
              )}
            </span>
          </div>
        )}
        {offerSolve && (
          <button
            className="solve-chip"
            onClick={() => claim('solve')}
            disabled={adBusy}
            aria-label={adMode === 'network' ? 'Watch an ad and the level solves itself' : 'Solve this level for me'}
          >
            {adMode === 'network' ? <PlayAd /> : <span aria-hidden>⚡</span>} Solve
          </button>
        )}
        {autoOn && !save.dev && <div className="solve-chip on">Solving…</div>}
        {call && (
          <div key={call.id} className={`call${call.text === 'OUT!' ? ' out' : ''}`} aria-live="polite">
            {call.text}
          </div>
        )}
        {!chase && !save.seenHelp && game.moves === 0 && (
          <div className="coach">
            <b>Tap an arrow.</b> It slides the way it points and paints the rangoli hidden under it. If another arrow is in the way, you lose a
            heart.
          </div>
        )}
        {chase && game.moves === 0 && !result && (
          <div className="coach">
            <b>Daily Chase: target {target}.</b> Every arrow is a ball. Long arrows hit fours and sixes; a blocked arrow is a wicket.
          </div>
        )}
      </div>

      <footer className="dock">
        <button className="pill" onClick={restart} aria-label="Restart level">
          <Restart />
        </button>
        <div className="progress">
          <div className="progress-bar">
            <i style={{ width: `${(chase ? Math.min(1, inn.runs / target) : (total - game.left) / total) * 100}%` }} />
          </div>
          {chase ? (
            <span className="scoreline">
              <b>{score}</b> · {inn.runs >= target ? 'chased' : `need ${target - inn.runs}`}
            </span>
          ) : (
            <span>
              {game.left} of {total} remaining
            </span>
          )}
        </div>
        {hints > 0 || paidHint.current === hintKey ? (
          <button className={`pill${nudge ? ' nudge' : ''}`} onClick={useHint}>
            <Bulb /> Hint <b>{hints}</b>
          </button>
        ) : (
          <button
            className={`pill refill${nudge ? ' nudge' : ''}`}
            onClick={() => claim('hints')}
            disabled={adBusy}
            aria-label={adMode === 'network' ? `Watch an ad to get ${REWARD} hints` : `Get ${REWARD} free hints`}
          >
            <PlayAd /> {adMode === 'network' ? 'Watch Ad' : 'Get Hints'} <b>+{REWARD}</b>
          </button>
        )}
      </footer>

      {note && (
        <div className="toast top" role="status">
          {note}
        </div>
      )}

      {result && result.won && (
        <div className="scrim win">
          <div
            className={`win-art${result.collected ? ' new' : ''}`}
            style={{ aspectRatio: `${level.w} / ${level.h}` }}
            aria-label={picture ? picture.name : 'Your finished rangoli'}
          >
            <ArtThumb art={art} w={level.w} h={level.h} />
          </div>
          <div className="sheet win-sheet">
            <span className="kicker">{winKicker}</span>
            <h2>{winTitle}</h2>
            {picture && <p className="sheet-name">{picture.name}</p>}
            {!chase && (
              <div className="stars" aria-label={`${result.stars} of 3 stars`}>
                {[0, 1, 2].map((i) => (
                  <span key={i} className={i < result.stars ? 'star on' : 'star'} style={{ animationDelay: `${300 + i * 130}ms` }}>
                    <Star />
                  </span>
                ))}
              </div>
            )}
            <p className="win-stats">
              {chase ? (
                <>
                  <span>
                    <b>{score}</b> score
                  </span>
                  <span>
                    <b>{inn.balls}</b> balls
                  </span>
                  <span>
                    <b>{clock(result.secs)}</b> time
                  </span>
                </>
              ) : (
                <>
                  <span>
                    <b>{clock(result.secs)}</b> time
                  </span>
                  <span>
                    <b>{game.moves}</b> moves
                  </span>
                  <span>
                    <b>{MAX_HEARTS - game.hearts}</b> {MAX_HEARTS - game.hearts === 1 ? 'mistake' : 'mistakes'}
                  </span>
                </>
              )}
            </p>
            {chase && (
              <div className="win-next">
                <span className="win-next-text">
                  6s <b>{inn.sixes}</b> · 4s <b>{inn.fours}</b> · streak <b>{currentStreak(save)}</b>
                </span>
                <span className="win-next-end">New chase tomorrow</span>
              </div>
            )}
            {set && (
              <div className="win-next">
                <span className="win-next-text">
                  {set.name} <b>{collectedCount(save, set)}</b>/{set.pictures.length}
                </span>
                <span className="win-bar">
                  <i style={{ width: `${(collectedCount(save, set) / set.pictures.length) * 100}%` }} />
                </span>
                {collectedCount(save, set) === set.pictures.length && !save.album.includes(set.id) && (
                  <span className="win-next-end">Claim in Album</span>
                )}
              </div>
            )}
            {upNext !== null && (
              <div className="win-next">
                <span className="win-q" aria-hidden>
                  ?
                </span>
                <span className="win-next-text">{toGo === 1 ? 'Album picture next level' : 'Next album picture'}</span>
                <span className="win-dots" aria-label={`${toGo} levels to go`}>
                  {[0, 1, 2, 3, 4].map((i) => (
                    <i key={i} className={i < 5 - toGo ? 'on' : ''} />
                  ))}
                </span>
              </div>
            )}
            {chase ? (
              <button className="btn primary" onClick={share}>
                <Share /> Share Score
              </button>
            ) : next ? (
              <button className="btn primary" onClick={() => goNext(next)}>
                {next.kind === 'picture' ? 'Next Picture' : 'Next Level'} <ArrowRight />
              </button>
            ) : (
              <button className="btn primary" onClick={nav.back}>
                Done
              </button>
            )}
            <div className="win-row">
              <button className="btn ghost" onClick={restart}>
                <Restart /> Replay
              </button>
              {!chase && next && (
                <button className="btn ghost" onClick={share}>
                  <Share /> Share
                </button>
              )}
              {(next || chase) && (
                <button className="btn ghost" onClick={nav.back}>
                  <Grid /> Menu
                </button>
              )}
            </div>
          </div>
        </div>
      )}

      {result && !result.won && (
        <div className="scrim">
          <div className="sheet">
            <span className="kicker">{winKicker}</span>
            <h2>{winTitle}</h2>
            <div className="stats">
              {chase ? (
                <>
                  <div>
                    <b>{score}</b>
                    <span>Score</span>
                  </div>
                  <div>
                    <b>{inn.balls}</b>
                    <span>Balls</span>
                  </div>
                </>
              ) : (
                <>
                  <div>
                    <b>{game.moves}</b>
                    <span>Moves</span>
                  </div>
                  <div>
                    <b>{total - game.left}</b>
                    <span>Cleared</span>
                  </div>
                </>
              )}
              <div>
                <b>{clock(result.secs)}</b>
                <span>Time</span>
              </div>
            </div>
            {!revived.current ? (
              <button className="btn primary" onClick={() => claim('heart')} disabled={adBusy}>
                {adMode === 'network' ? <PlayAd /> : <Heart />} {adMode === 'network' ? 'Watch Ad' : 'Continue'} · +1 Heart
              </button>
            ) : (
              <button className="btn primary" onClick={restart}>
                Try Again
              </button>
            )}
            <div className="btn-row">
              {!revived.current && (
                <button className="btn ghost" onClick={restart}>
                  Try Again
                </button>
              )}
              {chase && (
                <button className="btn ghost" onClick={share}>
                  <Share /> Share
                </button>
              )}
              <button className="btn ghost" onClick={nav.back}>
                Menu
              </button>
            </div>
          </div>
        </div>
      )}

      {waiting && (
        <RewardWait
          what={waiting}
          onDone={() => {
            const what = waiting
            setWaiting(null)
            announce(finishHouseWait(give(what)), what)
          }}
          onCancel={() => setWaiting(null)}
        />
      )}
    </div>
  )
}

const WAIT_TITLES: Record<Reward, string> = { hints: 'Free Hints', heart: 'Extra Heart', solve: 'Auto Solve' }
const WAIT_NOTES: Record<Reward, string> = {
  hints: `${REWARD} hints will be added when the timer ends. A hint highlights an arrow that is safe to tap.`,
  heart: 'One heart will be restored when the timer ends, and you carry on from where you stopped.',
  solve: `When the timer ends, the level plays itself out and counts as cleared with ${HELPED_STARS} star.`,
}

/** Stands in for a rewarded ad while no ad network is configured: a short wait, then the reward. */
function RewardWait({ what, onDone, onCancel }: { what: Reward; onDone: () => void; onCancel: () => void }) {
  const [left, setLeft] = useState<number>(AD_CONFIG.houseWaitSecs)
  const done = useRef(onDone)
  done.current = onDone

  useEffect(() => {
    if (left <= 0) return done.current()
    const t = setTimeout(() => setLeft((l) => l - 1), 1000)
    return () => clearTimeout(t)
  }, [left])

  return (
    <div className="scrim top">
      <div className="sheet" role="dialog" aria-label={WAIT_TITLES[what]}>
        <span className="kicker">{WAIT_TITLES[what]}</span>
        <h2 className="countdown">{Math.max(left, 0)}</h2>
        <p className="sheet-note">{WAIT_NOTES[what]}</p>
        <button className="btn ghost" onClick={onCancel}>
          Cancel
        </button>
      </div>
    </div>
  )
}
