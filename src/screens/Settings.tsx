import { useEffect, useRef, useState, type CSSProperties } from 'react'
import { AD_CONFIG } from '../ads/config'
import * as sfx from '../audio/sfx'
import { DevTools } from '../components/DevTools'
import { Back, Lock, Star } from '../components/icons'
import { ALBUM } from '../game/album'
import { isNative } from '../native'
import type { Nav } from '../nav'
import { buyTheme, resetProgress, selectTheme, setDev, starBalance, update, useProgress } from '../store/progress'
import { THEMES, type Theme } from '../theme'
import { APP_VERSION } from '../version'

/** Taps on the version line that switch developer mode, like Android's build number. */
const DEV_TAPS = 7

function Toggle({ label, on, onChange }: { label: string; on: boolean; onChange: (v: boolean) => void }) {
  return (
    <button className="toggle" role="switch" aria-checked={on} onClick={() => onChange(!on)}>
      {label}
      <span className={`switch${on ? ' on' : ''}`} />
    </button>
  )
}

export function Settings({ nav }: { nav: Nav }) {
  const save = useProgress()
  const stars = starBalance(save)
  const [confirming, setConfirming] = useState(false)
  const [note, setNote] = useState('')
  const taps = useRef({ count: 0, at: 0 })

  const tapVersion = () => {
    const now = Date.now()
    const t = taps.current
    t.count = now - t.at < 1500 ? t.count + 1 : 1
    t.at = now
    if (t.count >= DEV_TAPS) {
      t.count = 0
      setDev(!save.dev)
      sfx.buy()
      setNote(save.dev ? 'Developer mode is off.' : 'Developer mode is on. Its tools are at the bottom of Settings.')
    } else if (t.count >= 3) {
      setNote(`${DEV_TAPS - t.count} more ${DEV_TAPS - t.count === 1 ? 'tap' : 'taps'} to ${save.dev ? 'leave' : 'enter'} developer mode.`)
    }
  }

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(''), 2800)
    return () => clearTimeout(t)
  }, [note])

  const buy = (t: Theme) => {
    if (buyTheme(t.id) === 'bought') {
      sfx.buy()
      sfx.buzz([12, 40, 24])
      setNote(`${t.name} is yours.`)
    } else {
      sfx.deny()
      setNote(`You need ${t.cost - stars} more ${t.cost - stars === 1 ? 'star' : 'stars'} for ${t.name}.`)
    }
  }

  return (
    <div className="screen">
      <header className="bar">
        <button className="icon-btn" onClick={nav.back} aria-label="Back">
          <Back />
        </button>
        <div className="bar-title">
          <strong>Settings</strong>
        </div>
        <span className="chip">
          <Star /> {stars}
        </span>
      </header>

      <div className="settings">
        <section>
          <h3 className="kicker">Preferences</h3>
          <Toggle
            label="Sound"
            on={save.sound}
            onChange={(v) => {
              update((s) => ({ ...s, sound: v }))
              if (v) setTimeout(sfx.click, 0)
            }}
          />
          <Toggle label="Vibration" on={save.haptics} onChange={(v) => update((s) => ({ ...s, haptics: v }))} />
          {isNative && <Toggle label="Daily reminder" on={save.reminders} onChange={(v) => update((s) => ({ ...s, reminders: v }))} />}
        </section>

        <section>
          <h3 className="kicker">Theme</h3>
          <p className="theme-note">Buy themes with the stars you earn. You have {stars} to spend.</p>
          <div className="themes">
            {THEMES.map((t) => {
              const active = save.theme === t.id
              const owned = save.owned.includes(t.id)
              // Each card is painted in its own theme, button included.
              const paint = { background: t.bg, color: t.text, '--card-accent': t.accent, '--card-on': t.onAccent } as CSSProperties
              return (
                <div key={t.id} className={`theme-card${active ? ' on' : ''}`} style={paint}>
                  <svg className="art" viewBox="0 0 120 44" aria-hidden>
                    <path d="M8 34H44V12H84" stroke={t.palette?.[1] ?? t.line} />
                    <path d="M112 12l-26-13v26z" fill={t.accent} stroke="none" />
                  </svg>
                  <span className="theme-name">{t.name}</span>
                  {active ? (
                    <span className="theme-btn used">In Use</span>
                  ) : owned ? (
                    <button
                      className="theme-btn plain"
                      onClick={() => {
                        sfx.click()
                        selectTheme(t.id)
                      }}
                    >
                      Use
                    </button>
                  ) : t.album ? (
                    <button
                      className="theme-btn short"
                      aria-label={`${t.name} is unlocked by an album page`}
                      onClick={() => {
                        sfx.deny()
                        setNote(`Finish the ${ALBUM.find((a) => a.id === t.album)?.name ?? ''} page of the Album to unlock ${t.name}.`)
                      }}
                    >
                      <Lock /> Album
                    </button>
                  ) : (
                    <button
                      className={`theme-btn${stars < t.cost ? ' short' : ''}`}
                      aria-label={`Buy ${t.name} for ${t.cost} stars`}
                      onClick={() => buy(t)}
                    >
                      <Star /> {t.cost}
                    </button>
                  )}
                </div>
              )
            })}
          </div>
        </section>

        <section>
          <h3 className="kicker">How to Play</h3>
          <ol className="how">
            <li>Tap an arrow to slide it off the board in the direction it points.</li>
            <li>If another arrow blocks its path, it collides and you lose a heart.</li>
            <li>Clear every arrow before your three hearts run out.</li>
            <li>Each heart remaining at the end earns one star. Pinch or scroll to zoom on larger boards.</li>
            <li>Every board hides a glowing pattern under its arrows. Each arrow you clear lights up the cells it was lying on.</li>
            <li>Every 5th level hides a picture instead. Clear it to collect the picture in your Picture Album.</li>
            <li>The Daily Chase is a cricket run chase: long arrows score fours and sixes, and a blocked arrow is a wicket.</li>
            <li>Hints carry over between levels. When you run out, you can refill {AD_CONFIG.rewardHints} at a time.</li>
          </ol>
        </section>

        {save.dev && <DevTools nav={nav} say={setNote} />}

        <section>
          <button className="btn ghost danger" onClick={() => setConfirming(true)}>
            Reset Progress
          </button>
          <a
            className="legal"
            href="/privacy.html"
            onClick={(e) => {
              e.preventDefault()
              location.replace('/privacy.html')
            }}
          >
            Privacy Policy
          </a>
          <button className="version" onClick={tapVersion}>
            ArrowLight v{APP_VERSION}
            {save.dev ? ' · developer' : ''}
          </button>
        </section>
      </div>
      {note && (
        <div className="toast low" role="status">
          {note}
        </div>
      )}
      {confirming && (
        <div className="scrim top">
          <div className="sheet" role="alertdialog" aria-label="Reset progress">
            <span className="kicker">This cannot be undone</span>
            <h2 className="sheet-title">Erase all progress?</h2>
            <p className="sheet-note">
              Every completed level, star, picture and daily streak will be removed. Your hints and bought themes are kept.
            </p>
            <button className="btn primary" onClick={() => setConfirming(false)}>
              Keep My Progress
            </button>
            <HoldButton
              onDone={() => {
                resetProgress()
                setConfirming(false)
                setNote('Progress erased.')
              }}
            />
          </div>
        </div>
      )}
    </div>
  )
}

const HOLD_MS = 2500

/** Erasing takes a long, deliberate press; a stray tap or two does nothing. */
function HoldButton({ onDone }: { onDone: () => void }) {
  const [holding, setHolding] = useState(false)
  const timer = useRef(0)
  const stop = () => {
    clearTimeout(timer.current)
    setHolding(false)
  }
  useEffect(() => () => clearTimeout(timer.current), [])

  return (
    <button
      className={`btn ghost danger hold${holding ? ' holding' : ''}`}
      onPointerDown={() => {
        setHolding(true)
        timer.current = window.setTimeout(onDone, HOLD_MS)
      }}
      onPointerUp={stop}
      onPointerLeave={stop}
      onPointerCancel={stop}
      onContextMenu={(e) => e.preventDefault()}
    >
      <i />
      <span>{holding ? 'Keep holding\u2026' : 'Hold to Erase'}</span>
    </button>
  )
}
