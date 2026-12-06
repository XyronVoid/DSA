import { useState } from 'react'
import { MAX_LEVEL } from '../game/difficulty'
import type { Nav } from '../nav'
import { collectAlbum, setDev, unlockAll } from '../store/progress'

/** The Developer Mode section of Settings: jump to any level and fill in progress for testing. */
export function DevTools({ nav, say }: { nav: Nav; say: (text: string) => void }) {
  const [n, setN] = useState('')

  const play = () => {
    const level = Math.floor(Number(n))
    if (!(level >= 1 && level <= MAX_LEVEL)) return say(`Enter a level from 1 to ${MAX_LEVEL}.`)
    nav.go({ name: 'game', mode: { kind: 'level', n: level } })
  }

  return (
    <section className="dev">
      <h3 className="kicker">Developer Mode</h3>
      <p className="dev-note">Hints are unlimited, and every level has a Solve button that plays it for you. Open any level here:</p>
      <form
        className="dev-jump"
        onSubmit={(e) => {
          e.preventDefault()
          play()
        }}
      >
        <input
          type="number"
          inputMode="numeric"
          min={1}
          max={MAX_LEVEL}
          placeholder={`Level 1 to ${MAX_LEVEL}`}
          value={n}
          onChange={(e) => setN(e.target.value)}
          aria-label="Level number"
        />
        <button className="btn primary" type="submit">
          Play
        </button>
      </form>
      <button className="btn primary dev-inspect" onClick={() => nav.go({ name: 'gallery' })}>
        See All {MAX_LEVEL.toLocaleString('en-IN')} Levels
      </button>
      <button
        className="btn ghost dev-inspect"
        onClick={() => {
          const level = Math.floor(Number(n))
          nav.go({ name: 'inspect', n: level >= 1 && level <= MAX_LEVEL ? level : 1 })
        }}
      >
        Open Level Inspector
      </button>
      <div className="dev-grid">
        <button
          className="btn ghost"
          onClick={() => {
            unlockAll()
            say(`All ${MAX_LEVEL.toLocaleString('en-IN')} levels are unlocked.`)
          }}
        >
          Unlock All Levels
        </button>
        <button
          className="btn ghost"
          onClick={() => {
            collectAlbum()
            say('Every picture is in the album now.')
          }}
        >
          Fill the Album
        </button>
      </div>
      <p className="dev-note">Easy 1–30 · Normal 31–150 · Hard 151–600 · Expert 601–2,000 · Master 2,001–10,000</p>
      <button
        className="btn ghost danger"
        onClick={() => {
          setDev(false)
          say('Developer mode is off.')
        }}
      >
        Turn Off Developer Mode
      </button>
    </section>
  )
}
