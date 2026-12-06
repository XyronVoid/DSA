/** What the frequency rules need to remember; one record per device. */
export interface AdStats {
  /** Local day the daily counters belong to. */
  day: string
  rewarded: number
  interstitials: number
  /** Epoch ms of the last ad of any kind. */
  lastAdAt: number
  winsSinceAd: number
}

type Rules = Record<
  'rewardedPerDay' | 'rewardedGapMs' | 'interstitialFromLevel' | 'interstitialEveryWins' | 'interstitialGapMs' | 'interstitialPerDay',
  number
>

export const freshStats = (day: string): AdStats => ({ day, rewarded: 0, interstitials: 0, lastAdAt: 0, winsSinceAd: 0 })

const count = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) && v > 0 ? Math.floor(v) : 0)

/** Rebuilds stats from stored data and starts the daily counters over on a new day. */
export function normalise(raw: unknown, day: string, now: number): AdStats {
  const r = (typeof raw === 'object' && raw !== null ? raw : {}) as Record<string, unknown>
  const sameDay = r.day === day
  return {
    day,
    rewarded: sameDay ? count(r.rewarded) : 0,
    interstitials: sameDay ? count(r.interstitials) : 0,
    // A time in the future means the clock was moved; treat it as "just now" so it cannot skip a wait.
    lastAdAt: Math.min(count(r.lastAdAt), now),
    winsSinceAd: Math.min(count(r.winsSinceAd), 1000),
  }
}

export type RewardBlock = 'daily-limit' | 'cooldown' | null

/** Why a rewarded ad may not start right now, or null when it may. */
export function rewardBlock(s: AdStats, now: number, rules: Rules): RewardBlock {
  if (s.rewarded >= rules.rewardedPerDay) return 'daily-limit'
  if (now - s.lastAdAt < rules.rewardedGapMs) return 'cooldown'
  return null
}

/**
 * Interstitials only come after a win, never in the first levels, never back to back, and
 * never soon after a rewarded ad the player chose to watch.
 */
export function interstitialDue(s: AdStats, now: number, level: number, rules: Rules): boolean {
  return (
    level >= rules.interstitialFromLevel &&
    s.winsSinceAd >= rules.interstitialEveryWins &&
    s.interstitials < rules.interstitialPerDay &&
    now - s.lastAdAt >= rules.interstitialGapMs
  )
}

export const afterRewarded = (s: AdStats, now: number): AdStats => ({ ...s, rewarded: s.rewarded + 1, lastAdAt: now, winsSinceAd: 0 })

export const afterInterstitial = (s: AdStats, now: number): AdStats => ({
  ...s,
  interstitials: s.interstitials + 1,
  lastAdAt: now,
  winsSinceAd: 0,
})

export const afterWin = (s: AdStats): AdStats => ({ ...s, winsSinceAd: Math.min(s.winsSinceAd + 1, 1000) })
