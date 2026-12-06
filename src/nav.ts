export type Mode = { kind: 'level'; n: number } | { kind: 'daily'; date: string } | { kind: 'picture'; id: string }

export type Route =
  | { name: 'home' }
  | { name: 'levels' }
  | { name: 'album' }
  | { name: 'settings' }
  | { name: 'game'; mode: Mode }
  /** Developer mode's Level Inspector, opened on level n. */
  | { name: 'inspect'; n: number }
  /** Developer mode: every level's board in one scrolling grid. */
  | { name: 'gallery' }

/** How many screens deep the player is, which is also how many history entries the game has added. */
export const navDepth = { n: 0 }

/**
 * Reloads the game from a clean slate. The history entries of the screens that were open are
 * unwound first, so Back never has to step through leftovers after the reload.
 */
export function restart() {
  if (navDepth.n > 0) {
    window.addEventListener('popstate', () => location.reload(), { once: true })
    history.go(-navDepth.n)
  } else {
    location.reload()
  }
}

export interface Nav {
  go(r: Route): void
  /** Swaps the current screen without adding a back step. */
  replace(r: Route): void
  back(): void
}
