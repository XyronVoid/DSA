// All sounds are synthesised, so there are no audio files to load.
let ctx: AudioContext | null = null
let soundOn = true
let hapticsOn = true
let held = false

export function configure(sound: boolean, haptics: boolean) {
  soundOn = sound
  hapticsOn = haptics
}

/** Silences the game while something else (an ad) has the screen. */
export function hold(on: boolean) {
  held = on
}

interface ToneOpts {
  type?: OscillatorType
  gain?: number
  /** Frequency change over the note, in Hz. */
  slide?: number
  delay?: number
}

function tone(freq: number, dur: number, { type = 'sine', gain = 0.12, slide = 0, delay = 0 }: ToneOpts = {}) {
  if (!soundOn || held) return
  try {
    ctx ??= new AudioContext()
    if (ctx.state === 'suspended') void ctx.resume()
    const t = ctx.currentTime + delay
    const osc = ctx.createOscillator()
    const amp = ctx.createGain()
    osc.type = type
    osc.frequency.setValueAtTime(freq, t)
    if (slide) osc.frequency.linearRampToValueAtTime(Math.max(30, freq + slide), t + dur)
    amp.gain.setValueAtTime(0, t)
    amp.gain.linearRampToValueAtTime(gain, t + 0.008)
    amp.gain.exponentialRampToValueAtTime(0.0001, t + dur)
    osc.connect(amp).connect(ctx.destination)
    osc.start(t)
    osc.stop(t + dur + 0.02)
  } catch {
    // Audio is a nice-to-have; never let it break the game.
  }
}

const PENTATONIC = [1, 9 / 8, 5 / 4, 3 / 2, 5 / 3]

/** Each clean escape in a row climbs one step up the scale. */
export function whoosh(combo: number) {
  const step = Math.min(combo - 1, 14)
  const f = 392 * PENTATONIC[step % 5] * 2 ** Math.floor(step / 5)
  tone(f, 0.2, { type: 'triangle', gain: 0.13, slide: f * 0.35 })
}

export function bump() {
  tone(120, 0.2, { type: 'square', gain: 0.09, slide: -60 })
  tone(82, 0.26, { type: 'sawtooth', gain: 0.06, slide: -30 })
}

export function win() {
  ;[523, 659, 784, 1047, 1319].forEach((f, i) => tone(f, 0.32, { type: 'triangle', gain: 0.11, delay: i * 0.09 }))
}

/** The finished artwork glowing: a soft run of bells. */
export function bloom() {
  ;[1047, 1319, 1568, 2093, 2637].forEach((f, i) => tone(f, 0.55, { gain: 0.045, delay: 0.04 + i * 0.075 }))
}

/** A big hit in the daily cricket chase. */
export function boundary(six: boolean) {
  const notes = six ? [659, 880, 1175, 1568] : [659, 880, 1175]
  notes.forEach((f, i) => tone(f, 0.16, { type: 'triangle', gain: 0.09, delay: 0.12 + i * 0.06 }))
}

export function lose() {
  ;[330, 262, 196].forEach((f, i) => tone(f, 0.34, { type: 'triangle', gain: 0.1, delay: i * 0.16 }))
}

export function click() {
  tone(620, 0.05, { gain: 0.05 })
}

export function hint() {
  tone(880, 0.1, { gain: 0.07 })
  tone(1175, 0.14, { gain: 0.07, delay: 0.09 })
}

/** A purchase going through: a quick bright run upward. */
export function buy() {
  ;[784, 988, 1175, 1568].forEach((f, i) => tone(f, 0.16, { type: 'triangle', gain: 0.1, delay: i * 0.07 }))
  tone(2093, 0.32, { gain: 0.06, delay: 0.3 })
}

/** Not enough stars. */
export function deny() {
  tone(196, 0.12, { type: 'square', gain: 0.06 })
  tone(165, 0.16, { type: 'square', gain: 0.06, delay: 0.11 })
}

export function buzz(pattern: number | number[]) {
  if (hapticsOn && !held) navigator.vibrate?.(pattern)
}
