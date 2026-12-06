import { useSyncExternalStore } from 'react'
import { ALBUM, collectedCount, SET_REWARD_HINTS } from '../game/album'
import { MAX_LEVEL } from '../game/difficulty'
import { PICTURES } from '../game/pictures'
import { THEMES } from '../theme'

export interface Save {
  /** Highest level the player may start. */
  unlocked: number
  stars: Record<number, number>
  /** Best stars per gallery picture id. */
  pictures: Record<string, number>
  /** Hints in hand; they carry over between levels and are refilled by a reward. */
  hints: number
  sound: boolean
  haptics: boolean
  theme: string
  /** Stars paid for themes so far. What is left to spend is the stars earned minus this. */
  spent: number
  /** Ids of the themes the player owns. */
  owned: string[]
  seenHelp: boolean
  /** Android app only: one reminder notification a day. */
  reminders: boolean
  daily: { last: string; streak: number; stars: Record<string, number> }
  /** Album pages whose reward has been collected. */
  album: string[]
  /** Developer mode: any level, unlimited hints, and testing tools. */
  dev: boolean
}

export const START_HINTS = 3
export const MAX_HINTS = 99

const KEY = 'teer-save-v1'
/** The developer preview build starts with developer mode on; a real build never does. */
const DEV_DEFAULT = import.meta.env.TEER_DEV === true
const DAY = /^\d{4}-\d{2}-\d{2}$/

const fresh = (): Save => ({
  unlocked: 1,
  stars: {},
  pictures: {},
  hints: START_HINTS,
  sound: true,
  haptics: true,
  theme: 'kajal',
  spent: 0,
  owned: ['kajal'],
  seenHelp: false,
  reminders: true,
  daily: { last: '', streak: 0, stars: {} },
  album: [],
  dev: DEV_DEFAULT,
})

const isObj = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v)

const int = (v: unknown, lo: number, hi: number, fallback: number) =>
  typeof v === 'number' && Number.isFinite(v) ? Math.min(hi, Math.max(lo, Math.floor(v))) : fallback

const bool = (v: unknown, fallback: boolean) => (typeof v === 'boolean' ? v : fallback)

/** Keeps only known keys with 0-3 stars, in sorted order so the result is canonical. */
function starMap(v: unknown, known: (key: string) => boolean): Record<string, number> {
  const out: Record<string, number> = {}
  if (!isObj(v)) return out
  for (const k of Object.keys(v).sort()) {
    const n = int(v[k], 0, 3, -1)
    if (known(k) && n >= 0) out[k] = n
  }
  return out
}

/**
 * Rebuilds a save from untrusted data. Whatever is in storage (an old version, a corrupt write,
 * a hand-edited value) comes out as a valid Save, so the rest of the game never has to check.
 */
export function sanitize(raw: unknown): Save {
  const base = fresh()
  if (!isObj(raw)) return base
  const daily = isObj(raw.daily) ? raw.daily : {}
  const theme = THEMES.some((t) => t.id === raw.theme) ? (raw.theme as string) : base.theme
  const bought = Array.isArray(raw.owned) ? raw.owned : []
  const album = ALBUM.filter((set) => Array.isArray(raw.album) && raw.album.includes(set.id)).map((set) => set.id)
  return {
    unlocked: int(raw.unlocked, 1, MAX_LEVEL, base.unlocked),
    stars: starMap(raw.stars, (k) => /^\d{1,5}$/.test(k) && Number(k) >= 1 && Number(k) <= MAX_LEVEL),
    pictures: starMap(raw.pictures, (k) => PICTURES.some((p) => p.id === k)),
    hints: int(raw.hints, 0, MAX_HINTS, base.hints),
    sound: bool(raw.sound, base.sound),
    haptics: bool(raw.haptics, base.haptics),
    theme,
    spent: int(raw.spent, 0, 1_000_000, 0),
    // Free themes are always owned, and so is the one in use: saves from before themes had a price keep it.
    // Album themes are owned once their page's reward has been collected, and only then.
    owned: THEMES.filter((t) =>
      t.album ? album.includes(t.album) : t.cost === 0 || t.id === theme || bought.includes(t.id),
    ).map((t) => t.id),
    seenHelp: bool(raw.seenHelp, base.seenHelp),
    reminders: bool(raw.reminders, base.reminders),
    daily: {
      last: typeof daily.last === 'string' && DAY.test(daily.last) ? daily.last : '',
      streak: int(daily.streak, 0, 100_000, 0),
      stars: starMap(daily.stars, (k) => DAY.test(k)),
    },
    album,
    dev: bool(raw.dev, base.dev),
  }
}

/**
 * A checksum tying the hint count to the player's progress. It is not secret (nothing in a
 * browser can be), but it means editing the hint count in storage by hand no longer works.
 * It covers only these few values so that adding a field to Save later never breaks old saves.
 */
export function sign(s: Save): string {
  const text = `teer:${s.hints}:${s.unlocked}:${totalStars(s)}`
  let a = 0x811c9dc5
  let b = 0x1b873593
  for (let i = 0; i < text.length; i++) {
    const c = text.charCodeAt(i)
    a = Math.imul(a ^ c, 0x01000193)
    b = Math.imul(b + c, 0x85ebca6b) ^ (b >>> 13)
  }
  return (a >>> 0).toString(36) + (b >>> 0).toString(36)
}

/** Turns stored text back into a save. A save whose checksum does not match keeps its progress but loses its hints. */
export function decode(text: string | null): Save {
  if (!text) return fresh()
  try {
    const parsed: unknown = JSON.parse(text)
    const save = sanitize(parsed)
    const sig = isObj(parsed) ? parsed.sig : undefined
    // Saves from before hints existed have no checksum and are taken as they are.
    if (sig !== undefined && sig !== sign(save)) save.hints = 0
    return save
  } catch {
    return fresh()
  }
}

export function encode(s: Save): string {
  const clean = sanitize(s)
  return JSON.stringify({ ...clean, sig: sign(clean) })
}

function read(): Save {
  try {
    return decode(localStorage.getItem(KEY))
  } catch {
    // Private mode: storage is off, so play with a clean save for this session.
    return fresh()
  }
}

let state = read()
const subs = new Set<() => void>()

export function update(fn: (s: Save) => Save) {
  state = fn(state)
  try {
    localStorage.setItem(KEY, encode(state))
  } catch {
    // Progress still works for this session.
  }
  subs.forEach((f) => f())
}

// Another tab saved: take its state so two tabs cannot both spend the same hints.
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (e) => {
    if (e.key !== KEY && e.key !== null) return
    state = read()
    subs.forEach((f) => f())
  })
}

export const useProgress = () =>
  useSyncExternalStore(
    (f) => {
      subs.add(f)
      return () => subs.delete(f)
    },
    () => state,
  )

export function dayKey(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const yesterday = () => dayKey(new Date(Date.now() - 86_400_000))

// A declaration, not a const: sign() needs it while the module is still loading the save.
export function totalStars(s: Save): number {
  return [s.stars, s.pictures, s.daily.stars].reduce((sum, group) => sum + Object.values(group).reduce((a, b) => a + b, 0), 0)
}

/** The streak only counts while yesterday's or today's daily is done. */
export const currentStreak = (s: Save) => (s.daily.last === dayKey() || s.daily.last === yesterday() ? s.daily.streak : 0)

export function completeLevel(n: number, stars: number) {
  update((s) => ({
    ...s,
    unlocked: Math.min(MAX_LEVEL, Math.max(s.unlocked, n + 1)),
    stars: { ...s.stars, [n]: Math.max(s.stars[n] ?? 0, stars) },
  }))
}

export function completePicture(id: string, stars: number) {
  update((s) => ({ ...s, pictures: { ...s.pictures, [id]: Math.max(s.pictures[id] ?? 0, stars) } }))
}

export function completeDaily(date: string, stars: number) {
  update((s) => {
    const first = s.daily.stars[date] === undefined
    return {
      ...s,
      daily: {
        last: first ? date : s.daily.last,
        streak: first ? (s.daily.last === yesterday() ? s.daily.streak + 1 : 1) : s.daily.streak,
        stars: { ...s.daily.stars, [date]: Math.max(s.daily.stars[date] ?? 0, stars) },
      },
    }
  })
}

/** Takes one hint; false when there are none left. */
export function spendHint(): boolean {
  if (state.dev) return true
  if (state.hints <= 0) return false
  update((s) => ({ ...s, hints: s.hints - 1 }))
  return true
}

export function addHints(n: number) {
  update((s) => ({ ...s, hints: Math.min(MAX_HINTS, s.hints + Math.max(0, Math.floor(n))) }))
}

/** Stars the player can still spend. */
export const starBalance = (s: Save) => Math.max(0, totalStars(s) - s.spent)

/** The save as it is right now, for code that is not a component. */
export const currentSave = () => state

/** Pays for a theme and switches to it. 'short' means not enough stars. */
export function buyTheme(id: string): 'bought' | 'owned' | 'short' {
  const theme = THEMES.find((t) => t.id === id)
  if (!theme) return 'short'
  if (state.owned.includes(id)) return 'owned'
  if (starBalance(state) < theme.cost) return 'short'
  update((s) => ({ ...s, spent: s.spent + theme.cost, owned: [...s.owned, id], theme: id }))
  return 'bought'
}

/** Switches to a theme the player already owns. */
export function selectTheme(id: string) {
  if (state.owned.includes(id)) update((s) => ({ ...s, theme: id }))
}

/** Developer mode: unlimited hints, any level, and testing tools in Settings and in play. */
export const setDev = (on: boolean) => update((s) => ({ ...s, dev: on }))

/** Developer tool: opens every campaign level. */
export const unlockAll = () => update((s) => ({ ...s, unlocked: MAX_LEVEL }))

/** Developer tool: puts every picture in the album. */
export const collectAlbum = () =>
  update((s) => ({ ...s, pictures: Object.fromEntries(PICTURES.map((p) => [p.id, Math.max(s.pictures[p.id] ?? 0, 3)])) }))

/** Collects a finished album page's reward: hints, plus its theme if it has one. */
export function claimSet(id: string): boolean {
  const set = ALBUM.find((s) => s.id === id)
  if (!set || state.album.includes(id) || collectedCount(state, set) < set.pictures.length) return false
  update((s) => ({
    ...s,
    album: [...s.album, id],
    hints: Math.min(MAX_HINTS, s.hints + SET_REWARD_HINTS),
    owned: set.theme && !s.owned.includes(set.theme) ? [...s.owned, set.theme] : s.owned,
  }))
  return true
}

/** Hints, bought themes and collected album rewards are kept: a reset is never a way to get free hints, and what was paid for stays. */
export function resetProgress() {
  update((s) => ({ ...fresh(), sound: s.sound, haptics: s.haptics, reminders: s.reminders, hints: s.hints, theme: s.theme, owned: s.owned, album: s.album }))
}
