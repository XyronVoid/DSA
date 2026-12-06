const env = import.meta.env
const client: string = env.VITE_ADSENSE_CLIENT ?? ''

/** Every number that decides how often a player sees an ad lives here. */
export const AD_CONFIG = {
  /** AdSense publisher id. Empty or malformed means no ad network is loaded at all. */
  client: /^ca-pub-\d{10,20}$/.test(client) ? client : '',
  /** Google's test ads: always on in development, opt-in for a build with VITE_ADS_TEST=1. */
  test: env.DEV || env.VITE_ADS_TEST === '1',

  /** Hints given for one finished rewarded ad. */
  rewardHints: 2,
  /** Rewarded ads one device may finish in a day. */
  rewardedPerDay: 20,
  /** Shortest wait between two rewarded ads. */
  rewardedGapMs: 5_000,
  /** Seconds of the built-in wait screen used when no ad network is set up. */
  houseWaitSecs: 5,

  /** No interstitial before the player has reached this level: the first session stays ad-free. */
  interstitialFromLevel: 12,
  /** Level wins needed between two interstitials. */
  interstitialEveryWins: 3,
  /** Shortest wait after any ad (rewarded included) before an interstitial. */
  interstitialGapMs: 150_000,
  interstitialPerDay: 12,
} as const

export type AdConfig = typeof AD_CONFIG
