import { useEffect, useState } from 'react'
import { Mark } from './Mark'

/** Copies of the logo stacked along the depth axis give it a solid, extruded body. */
const LAYERS = 18
const LAYER_GAP = 1.5
/** When the intro starts to fade, and when it is gone. */
const FADE_AT = 2150
const GONE_AT = 2500

/** The opening shot: the logo tumbles in as a 3D object, settles, and gives way to the game. */
export function Splash({ onDone }: { onDone: () => void }) {
  const [leaving, setLeaving] = useState(false)

  useEffect(() => {
    const fade = setTimeout(() => setLeaving(true), FADE_AT)
    const gone = setTimeout(onDone, GONE_AT)
    return () => {
      clearTimeout(fade)
      clearTimeout(gone)
    }
    // Runs once; onDone only ever hides this screen.
  }, [])

  return (
    // A tap skips the intro.
    <div className={`splash${leaving ? ' leaving' : ''}`} onClick={onDone} aria-hidden>
      <div className="splash-stage">
        <span className="splash-ring" />
        <div className="logo3d">
          {/* Back to front, so the bright face is also the last one painted. */}
          {Array.from({ length: LAYERS }, (_, k) => {
            const depth = LAYERS - 1 - k
            return <Mark key={depth} className={depth ? 'side' : undefined} style={{ transform: `translateZ(${-depth * LAYER_GAP}px)` }} />
          })}
        </div>
      </div>
      <strong className="splash-name">ArrowLight</strong>
    </div>
  )
}
