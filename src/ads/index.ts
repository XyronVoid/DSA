import * as sfx from '../audio/sfx'
import { dayKey } from '../store/progress'
import { AD_CONFIG } from './config'
import { GoogleAds } from './google'
import { afterInterstitial, afterRewarded, afterWin, interstitialDue, normalise, rewardBlock, type AdStats } from './policy'

const KEY = 'teer-ads-v1'

/** 'network' shows real ads; 'house' is the built-in wait screen used until a publisher id is set. */
export const adMode: 'network' | 'house' = AD_CONFIG.client ? 'network' : 'house'

export type RewardResult = 'granted' | 'dismissed' | 'unavailable' | 'cooldown' | 'daily-limit'

function load(): AdStats {
  let raw: unknown = null
  try {
    raw = JSON.parse(localStorage.getItem(KEY) ?? 'null')
  } catch {
    // Unreadable stats just start over.
  }
  return normalise(raw, dayKey(), Date.now())
}

function store(s: AdStats) {
  try {
    localStorage.setItem(KEY, JSON.stringify(s))
  } catch {
    // The caps still hold for this session through the copy in memory.
  }
}

let stats = load()
/** Re-reads the day so a tab left open overnight gets fresh daily counters. */
const current = () => (stats = normalise(stats, dayKey(), Date.now()))
const commit = (s: AdStats) => store((stats = s))

let google: GoogleAds | null = null
let busy = false

/** Starts the ad network, if one is configured. Safe to call more than once. */
export function initAds() {
  if (google || adMode !== 'network') return
  try {
    google = new GoogleAds(AD_CONFIG.client, AD_CONFIG.test, {
      onAdStart: () => sfx.hold(true),
      onAdEnd: () => sfx.hold(false),
    })
  } catch {
    google = null
  }
}

/** Call when the "watch an ad" button comes on screen, so the ad is loaded before the tap. */
export function prepareReward() {
  if (!rewardBlock(current(), Date.now(), AD_CONFIG)) google?.prepare()
}

/** Why the reward cannot be offered right now, or null. */
export const rewardBlocked = () => rewardBlock(current(), Date.now(), AD_CONFIG)

/** The one place a reward is handed out; `give` is what the player earned (hints, a heart). */
function grant(give: () => void) {
  commit(afterRewarded(current(), Date.now()))
  give()
}

/** Shows a rewarded ad and calls `give` only if it was watched to the end. */
export async function watchAd(give: () => void): Promise<RewardResult> {
  const block = rewardBlocked()
  if (block) return block
  if (!google || busy) return 'unavailable'
  busy = true
  try {
    const outcome = await google.rewarded()
    if (outcome === 'granted') grant(give)
    return outcome
  } catch {
    return 'unavailable'
  } finally {
    busy = false
    sfx.hold(false)
  }
}

let houseStartedAt = 0

/** House mode: the wait screen opened. Returns the block reason if it may not. */
export function beginHouseWait(): RewardResult | null {
  const block = rewardBlocked()
  if (block) return block
  houseStartedAt = Date.now()
  return null
}

/** House mode: the wait screen finished. The reward is given only if the full wait really passed. */
export function finishHouseWait(give: () => void): RewardResult {
  const waited = Date.now() - houseStartedAt
  if (adMode !== 'house' || !houseStartedAt || waited < AD_CONFIG.houseWaitSecs * 1000 - 250) return 'unavailable'
  houseStartedAt = 0
  const block = rewardBlocked()
  if (block) return block
  grant(give)
  return 'granted'
}

/** Call once for every level win; it feeds the interstitial pacing. */
export function noteWin() {
  commit(afterWin(current()))
}

/** Shows a between-levels ad when the pacing rules allow one. Always resolves; never throws. */
export async function interstitialBeforeLevel(level: number): Promise<void> {
  if (!google || busy || !interstitialDue(current(), Date.now(), level, AD_CONFIG)) return
  busy = true
  try {
    if (await google.interstitial()) commit(afterInterstitial(current(), Date.now()))
  } catch {
    // No ad, no problem.
  } finally {
    busy = false
    sfx.hold(false)
  }
}
