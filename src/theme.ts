import { nativeTheme } from './native'

export interface Theme {
  id: string
  name: string
  /** Price in stars; 0 is free. */
  cost: number
  bg: string
  panel: string
  text: string
  muted: string
  line: string
  dot: string
  accent: string
  onAccent: string
  danger: string
  /** Per-arrow colours; arrows use `line` when absent. */
  palette?: string[]
  /** Not sold for stars: finishing this album page unlocks it. */
  album?: string
  /** Arrow thickness, 1 being the standard weight. */
  weight?: number
}

export const THEMES: Theme[] = [
  {
    id: 'kajal', name: 'Midnight', cost: 0,
    bg: '#0b0b0f', panel: '#16161d', text: '#f2efe6', muted: '#8b8896',
    line: '#f2efe6', dot: '#2b2b37', accent: '#ffb23e', onAccent: '#0b0b0f', danger: '#ff4d5e',
  },
  {
    id: 'neon', name: 'Neon', cost: 12,
    bg: '#06070d', panel: '#11131f', text: '#e9f1ff', muted: '#7682a3',
    line: '#e9f1ff', dot: '#1d2135', accent: '#3df2c8', onAccent: '#06070d', danger: '#ff3d81',
    palette: ['#3df2c8', '#6aa8ff', '#c58bff', '#ff7ac3', '#ffd84d'],
  },
  {
    id: 'kagaz', name: 'Paper', cost: 30,
    bg: '#efe9dc', panel: '#e2dac8', text: '#17171c', muted: '#787262',
    line: '#17171c', dot: '#cdc4af', accent: '#e5482d', onAccent: '#fff8ee', danger: '#b3122f',
  },
  {
    id: 'jungle', name: 'Jungle', cost: 60,
    bg: '#07100b', panel: '#101d15', text: '#e3f5d5', muted: '#7d9483',
    line: '#d9f5c5', dot: '#1c2e21', accent: '#c8f53c', onAccent: '#07100b', danger: '#ff6a4d',
  },
  {
    id: 'classic', name: 'Classic', cost: 0, weight: 0.62,
    bg: '#ffffff', panel: '#f1f3f8', text: '#121a33', muted: '#6a7187',
    line: '#14203f', dot: '#d8dce6', accent: '#2f6fed', onAccent: '#ffffff', danger: '#e5383b',
  },
  {
    id: 'diwali', name: 'Diwali', cost: 0, album: 'desi',
    bg: '#140a12', panel: '#22121d', text: '#fff1dc', muted: '#a8909a',
    line: '#ffe2b0', dot: '#3a2231', accent: '#ffb000', onAccent: '#140a12', danger: '#ff4d6d',
    palette: ['#ffb000', '#ff7a45', '#ff4d8d', '#ffd166', '#c77dff'],
  },
]

export const themeById = (id: string) => THEMES.find((t) => t.id === id) ?? THEMES[0]

/** #rrggbb at the given opacity, for browsers too old for color-mix(). */
function alpha(hex: string, a: number): string {
  const n = parseInt(hex.slice(1), 16)
  return `rgba(${(n >> 16) & 255}, ${(n >> 8) & 255}, ${n & 255}, ${a})`
}

/** A solid colour the given share of the way from one #rrggbb to another. */
function blend(from: string, to: string, share: number): string {
  const a = parseInt(from.slice(1), 16)
  const b = parseInt(to.slice(1), 16)
  const ch = (shift: number) => Math.round(((a >> shift) & 255) + (((b >> shift) & 255) - ((a >> shift) & 255)) * share)
  return `rgb(${ch(16)}, ${ch(8)}, ${ch(0)})`
}

export function applyTheme(t: Theme) {
  const s = document.documentElement.style
  s.setProperty('--bg', t.bg)
  s.setProperty('--panel', t.panel)
  s.setProperty('--text', t.text)
  s.setProperty('--muted', t.muted)
  s.setProperty('--line', t.line)
  s.setProperty('--dot', t.dot)
  s.setProperty('--accent', t.accent)
  s.setProperty('--on-accent', t.onAccent)
  s.setProperty('--danger', t.danger)
  s.setProperty('--edge', alpha(t.text, 0.13))
  s.setProperty('--edge-strong', alpha(t.text, 0.24))
  s.setProperty('--cloud', blend(t.bg, t.text, 0.15))
  s.setProperty('--cloud-far', blend(t.bg, t.text, 0.08))
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', t.bg)
  nativeTheme(t.bg, t.id === 'kagaz')
}
