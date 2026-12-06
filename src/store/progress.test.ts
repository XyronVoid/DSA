import { describe, expect, it } from 'vitest'
import { MAX_LEVEL } from '../game/difficulty'
import { ALBUM, unlockLevel } from '../game/album'
import { buyTheme, claimSet, completeLevel, currentSave, decode, encode, MAX_HINTS, sanitize, selectTheme, setDev, spendHint, starBalance, START_HINTS } from './progress'

describe('save', () => {
  it('survives a round trip unchanged', () => {
    const save = sanitize({
      unlocked: 42,
      stars: { 3: 2, 1: 3, 41: 1 },
      pictures: { mango: 3, heart: 2 },
      hints: 7,
      sound: false,
      theme: 'neon',
      seenHelp: true,
      daily: { last: '2026-10-07', streak: 4, stars: { '2026-10-07': 3 } },
    })
    expect(decode(encode(save))).toEqual(save)
    expect(save.hints).toBe(7)
  })

  it('turns garbage into a clean new save', () => {
    for (const bad of [null, '', 'not json', '[]', '42', '"x"', '{"unlocked":"9","stars":[1,2],"daily":7}']) {
      const s = decode(bad)
      expect(s.unlocked).toBe(1)
      expect(s.hints).toBe(START_HINTS)
      expect(s.stars).toEqual({})
      expect(s.theme).toBe('kajal')
    }
  })

  it('clamps every value to what the game allows', () => {
    const s = sanitize({
      unlocked: 50000,
      hints: 1e9,
      stars: { 1: 99, 0: 3, 10001: 3, abc: 3, 7: -2, 8: 2.9, __proto__: 3 },
      pictures: { heart: 3, nope: 3 },
      theme: 'hacked',
      daily: { last: 'yesterday', streak: -5, stars: { '2026-01-01': 3, bad: 3 } },
    })
    expect(s.unlocked).toBe(MAX_LEVEL)
    expect(s.hints).toBe(MAX_HINTS)
    expect(s.stars).toEqual({ 1: 3, 7: 0, 8: 2 })
    expect(s.pictures).toEqual({ heart: 3 })
    expect(s.theme).toBe('kajal')
    expect(s.daily).toEqual({ last: '', streak: 0, stars: { '2026-01-01': 3 } })
  })

  it('does not accept hints edited in by hand', () => {
    const stored = JSON.parse(encode(sanitize({ unlocked: 12, hints: 0, stars: { 1: 3 } })))
    const edited = decode(JSON.stringify({ ...stored, hints: 99 }))
    expect(edited.hints).toBe(0)
    // Progress is never thrown away over it.
    expect(edited.unlocked).toBe(12)
    expect(edited.stars).toEqual({ 1: 3 })
  })

  it('sells themes for stars, once each', () => {
    expect(buyTheme('neon')).toBe('short')
    for (let n = 1; n <= 5; n++) completeLevel(n, 3)
    expect(starBalance(currentSave())).toBe(15)
    expect(buyTheme('neon')).toBe('bought')
    expect(starBalance(currentSave())).toBe(3)
    expect(currentSave().theme).toBe('neon')
    expect(buyTheme('neon')).toBe('owned')
    expect(buyTheme('kagaz')).toBe('short')
    selectTheme('jungle')
    expect(currentSave().theme).toBe('neon')
    selectTheme('kajal')
    expect(currentSave().theme).toBe('kajal')
    // What was bought survives a save and load.
    expect(decode(encode(currentSave())).owned).toEqual(['kajal', 'neon', 'classic'])
  })

  it('keeps the theme an older save was using, without charging for it', () => {
    const old = sanitize({ unlocked: 3, stars: { 1: 3 }, theme: 'jungle' })
    expect(old.owned).toEqual(['kajal', 'jungle', 'classic'])
    expect(starBalance(old)).toBe(3)
    expect(sanitize({ owned: ['neon', 'nope', 7], spent: -5 }).owned).toEqual(['kajal', 'neon', 'classic'])
  })

  it('accepts an older save that has no checksum', () => {
    const old = decode(JSON.stringify({ unlocked: 9, stars: { 1: 3 }, theme: 'neon' }))
    expect(old.unlocked).toBe(9)
    expect(old.hints).toBe(START_HINTS)
    expect(old.theme).toBe('neon')
  })

  it('pays an album page reward once, and only for a finished page', () => {
    const desi = ALBUM.find((a) => a.id === 'desi')!
    const before = currentSave().hints
    expect(claimSet('desi')).toBe(false)
    for (const id of desi.pictures) completeLevel(unlockLevel(id), 1)
    expect(claimSet('desi')).toBe(true)
    expect(currentSave().hints).toBe(Math.min(MAX_HINTS, before + 5))
    expect(currentSave().owned.includes('diwali')).toBe(true)
    expect(claimSet('desi')).toBe(false)
    // The unlocked theme survives a save round trip; a forged one does not.
    expect(decode(encode(currentSave())).owned.includes('diwali')).toBe(true)
    expect(sanitize({ owned: ['diwali'] }).owned.includes('diwali')).toBe(false)
  })

  it('keeps stars for levels in the thousands', () => {
    completeLevel(9999, 2)
    expect(decode(encode(currentSave())).stars[9999]).toBe(2)
    expect(currentSave().unlocked).toBe(MAX_LEVEL)
  })

  it('gives developer mode unlimited hints, and keeps it off by default', () => {
    expect(sanitize({}).dev).toBe(false)
    setDev(true)
    const before = currentSave().hints
    for (let i = 0; i < 5; i++) expect(spendHint()).toBe(true)
    expect(currentSave().hints).toBe(before)
    expect(decode(encode(currentSave())).dev).toBe(true)
    setDev(false)
  })
})
