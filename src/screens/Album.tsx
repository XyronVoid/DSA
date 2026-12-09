import { useEffect, useState } from 'react'
import * as sfx from '../audio/sfx'
import { Back, Lock, Star } from '../components/icons'
import { PictureThumb } from '../components/PictureThumb'
import { ALBUM, collectedCount, pictureById, pictureStars, SET_REWARD_HINTS, unlockLevel } from '../game/album'
import { PICTURES } from '../game/pictures'
import type { Nav } from '../nav'
import { claimSet, useProgress } from '../store/progress'
import { THEMES } from '../theme'

/** The Picture Album: pictures collected from every 5th level, in themed pages with rewards. */
export function Album({ nav }: { nav: Nav }) {
  const save = useProgress()
  const [note, setNote] = useState('')

  useEffect(() => {
    if (!note) return
    const t = setTimeout(() => setNote(''), 3000)
    return () => clearTimeout(t)
  }, [note])

  const claim = (id: string) => {
    const set = ALBUM.find((s) => s.id === id)
    if (!set || !claimSet(id)) return
    sfx.buy()
    sfx.buzz([12, 40, 24])
    const theme = THEMES.find((t) => t.id === set.theme)
    setNote(`+${SET_REWARD_HINTS} hints added.${theme ? ` The ${theme.name} theme is now yours in Settings.` : ''}`)
  }

  return (
    <div className="screen">
      <header className="bar">
        <button className="icon-btn" onClick={nav.back} aria-label="Back">
          <Back />
        </button>
        <div className="bar-title">
          <strong>Picture Album</strong>
        </div>
        <span className="chip">
          {collectedCount(save)}/{PICTURES.length}
        </span>
      </header>
      <p className="lede">Every 5th level hides a picture under its arrows. Clear it to stick it in your album, and finish a page to win {SET_REWARD_HINTS} hints.</p>
      <div className="album">
        {ALBUM.map((set) => {
          const got = collectedCount(save, set)
          const full = got === set.pictures.length
          const claimed = save.album.includes(set.id)
          const theme = THEMES.find((t) => t.id === set.theme)
          return (
            <section key={set.id} className={`album-page${full ? ' full' : ''}`}>
              <div className="page-head">
                <div>
                  <h3 className="page-name">{set.name}</h3>
                  <span className="page-blurb">{set.blurb}</span>
                </div>
                <span className="page-count">
                  {got}/{set.pictures.length}
                </span>
              </div>
              <div className="progress-bar">
                <i style={{ width: `${(got / set.pictures.length) * 100}%` }} />
              </div>
              {full && !claimed ? (
                <button className="btn primary page-claim" onClick={() => claim(set.id)}>
                  Claim +{SET_REWARD_HINTS} hints{theme ? ` & ${theme.name} theme` : ''}
                </button>
              ) : (
                <p className="page-reward">
                  {claimed
                    ? 'Page complete. Reward collected.'
                    : `Reward: +${SET_REWARD_HINTS} hints${theme ? ` and the ${theme.name} theme` : ''}`}
                </p>
              )}
              <div className="album-grid">
                {set.pictures.map((id) => {
                  const p = pictureById(id)
                  if (!p) return null
                  const stars = pictureStars(save, id)
                  if (stars === undefined) {
                    const at = unlockLevel(id)
                    return (
                      <button
                        key={id}
                        className="card locked"
                        aria-label={`Hidden picture, collected at level ${at}`}
                        onClick={() => {
                          sfx.deny()
                          setNote(`Clear level ${at} to collect this picture.`)
                        }}
                      >
                        <PictureThumb picture={p} muted />
                        <span className="card-name">
                          <Lock /> Lvl {at}
                        </span>
                        <span />
                      </button>
                    )
                  }
                  return (
                    <button
                      key={id}
                      className="card done"
                      aria-label={`${p.name}, ${stars} stars`}
                      onClick={() => nav.go({ name: 'game', mode: { kind: 'picture', id } })}
                    >
                      <PictureThumb picture={p} />
                      <span className="card-name">{p.name}</span>
                      <span className="tile-stars">
                        {[0, 1, 2].map((s) => (
                          <span key={s} className={s < stars ? 'on' : ''}>
                            <Star />
                          </span>
                        ))}
                      </span>
                    </button>
                  )
                })}
              </div>
            </section>
          )
        })}
      </div>
      {note && (
        <div className="toast low" role="status">
          {note}
        </div>
      )}
    </div>
  )
}
