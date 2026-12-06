// Google's Ad Placement API for web games (AdSense H5). Nothing here runs unless a publisher id is configured.

export type AdOutcome = 'granted' | 'dismissed' | 'unavailable'

interface BreakInfo {
  breakStatus?: string
}

interface Hooks {
  /** The game goes quiet while an ad is on screen. */
  onAdStart: () => void
  onAdEnd: () => void
}

declare global {
  interface Window {
    adsbygoogle?: unknown[]
  }
}

const OFFER_WAIT_MS = 5_000
/** How long an interstitial may take to appear before the game moves on without it. */
const START_WAIT_MS = 2_500
/** No ad break is longer than this; it stops a broken ad from locking the hint button for good. */
const BREAK_LIMIT_MS = 180_000

export class GoogleAds {
  private offer: (() => void) | null = null
  private preparing = false
  private settle: ((o: AdOutcome) => void) | null = null
  private offerWaiters: (() => void)[] = []

  constructor(
    client: string,
    test: boolean,
    private hooks: Hooks,
  ) {
    window.adsbygoogle = window.adsbygoogle || []
    const s = document.createElement('script')
    s.async = true
    s.src = 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js'
    s.crossOrigin = 'anonymous'
    s.dataset.adClient = client
    s.dataset.adFrequencyHint = '120s'
    if (test) s.dataset.adbreakTest = 'on'
    document.head.appendChild(s)
    this.push({ preloadAdBreaks: 'on', sound: 'on' })
  }

  private push(o: object) {
    try {
      window.adsbygoogle?.push(o)
    } catch {
      // A blocked or broken ad script must never take the game down with it.
    }
  }

  /** Asks Google for a rewarded ad ahead of time, so it can start straight from the player's tap. */
  prepare() {
    if (this.offer || this.preparing) return
    this.preparing = true
    this.push({
      type: 'reward',
      name: 'hint_refill',
      beforeAd: this.hooks.onAdStart,
      afterAd: this.hooks.onAdEnd,
      beforeReward: (show: () => void) => {
        this.offer = show
        this.preparing = false
        this.offerWaiters.splice(0).forEach((f) => f())
      },
      adDismissed: () => {},
      adViewed: () => {},
      adBreakDone: (info: BreakInfo) => {
        this.offer = null
        this.preparing = false
        this.offerWaiters.splice(0).forEach((f) => f())
        const done = this.settle
        this.settle = null
        done?.(info?.breakStatus === 'viewed' ? 'granted' : info?.breakStatus === 'dismissed' ? 'dismissed' : 'unavailable')
      },
    })
  }

  private waitForOffer(): Promise<void> {
    if (this.offer) return Promise.resolve()
    this.prepare()
    return new Promise((resolve) => {
      const t = setTimeout(resolve, OFFER_WAIT_MS)
      this.offerWaiters.push(() => {
        clearTimeout(t)
        resolve()
      })
    })
  }

  /** Resolves 'granted' only when Google reports the ad was watched to the end. */
  async rewarded(): Promise<AdOutcome> {
    if (this.settle) return 'unavailable'
    await this.waitForOffer()
    const show = this.offer
    if (!show || this.settle) return 'unavailable'
    this.offer = null
    return new Promise<AdOutcome>((resolve) => {
      const t = setTimeout(() => {
        if (this.settle === finish) this.settle = null
        this.hooks.onAdEnd()
        resolve('unavailable')
      }, BREAK_LIMIT_MS)
      const finish = (o: AdOutcome) => {
        clearTimeout(t)
        resolve(o)
      }
      this.settle = finish
      try {
        show()
      } catch {
        this.settle = null
        finish('unavailable')
      }
    })
  }

  /** A break between levels. Resolves true if an ad was actually shown. */
  interstitial(): Promise<boolean> {
    return new Promise((resolve) => {
      let showing = false
      let finished = false
      const finish = (shown: boolean) => {
        if (finished) return
        finished = true
        clearTimeout(quick)
        clearTimeout(limit)
        resolve(shown)
      }
      // With the script blocked nothing ever calls back, so the next level is never held hostage.
      const quick = setTimeout(() => showing || finish(false), START_WAIT_MS)
      const limit = setTimeout(() => {
        this.hooks.onAdEnd()
        finish(false)
      }, BREAK_LIMIT_MS)
      this.push({
        type: 'next',
        name: 'level_complete',
        beforeAd: () => {
          showing = true
          this.hooks.onAdStart()
        },
        afterAd: this.hooks.onAdEnd,
        adBreakDone: (info: BreakInfo) => finish(info?.breakStatus === 'viewed'),
      })
    })
  }
}
