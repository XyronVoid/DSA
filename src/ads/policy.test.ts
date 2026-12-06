import { describe, expect, it } from 'vitest'
import { afterInterstitial, afterRewarded, afterWin, freshStats, interstitialDue, normalise, rewardBlock } from './policy'

const RULES = {
  rewardedPerDay: 3,
  rewardedGapMs: 20_000,
  interstitialFromLevel: 6,
  interstitialEveryWins: 3,
  interstitialGapMs: 150_000,
  interstitialPerDay: 2,
}
const T = 1_800_000_000_000
const DAY = '2026-10-07'

describe('ad pacing', () => {
  it('allows a rewarded ad, then enforces the gap and the daily limit', () => {
    let s = freshStats(DAY)
    expect(rewardBlock(s, T, RULES)).toBe(null)
    s = afterRewarded(s, T)
    expect(rewardBlock(s, T + 5_000, RULES)).toBe('cooldown')
    expect(rewardBlock(s, T + 20_000, RULES)).toBe(null)
    s = afterRewarded(afterRewarded(s, T + 30_000), T + 60_000)
    expect(rewardBlock(s, T + 600_000, RULES)).toBe('daily-limit')
  })

  it('resets the daily counters on a new day', () => {
    const s = afterRewarded(afterRewarded(afterRewarded(freshStats(DAY), T), T), T)
    expect(rewardBlock(normalise(s, '2026-10-08', T + 86_400_000), T + 86_400_000, RULES)).toBe(null)
  })

  it('cannot be skipped by moving the clock or editing the stats', () => {
    const future = normalise({ day: DAY, rewarded: -4, lastAdAt: T + 9e9, winsSinceAd: 'many' }, DAY, T)
    expect(future).toEqual({ day: DAY, rewarded: 0, interstitials: 0, lastAdAt: T, winsSinceAd: 0 })
    expect(rewardBlock(future, T + 1_000, RULES)).toBe('cooldown')
    expect(normalise('junk', DAY, T)).toEqual(freshStats(DAY))
  })

  it('paces interstitials: not early, not back to back, not right after a rewarded ad', () => {
    let s = freshStats(DAY)
    const win = (n: number) => {
      for (let i = 0; i < n; i++) s = afterWin(s)
    }
    win(3)
    expect(interstitialDue(s, T, 5, RULES)).toBe(false)
    expect(interstitialDue(s, T, 6, RULES)).toBe(true)

    s = afterInterstitial(s, T)
    win(3)
    expect(interstitialDue(s, T + 60_000, 9, RULES)).toBe(false)
    expect(interstitialDue(s, T + 150_000, 9, RULES)).toBe(true)

    s = afterRewarded(s, T + 200_000)
    win(2)
    expect(interstitialDue(s, T + 900_000, 12, RULES)).toBe(false)
    win(1)
    expect(interstitialDue(s, T + 250_000, 12, RULES)).toBe(false)
    expect(interstitialDue(s, T + 900_000, 12, RULES)).toBe(true)

    s = afterInterstitial(s, T + 900_000)
    win(3)
    expect(interstitialDue(s, T + 5_000_000, 20, RULES)).toBe(false)
  })
})
