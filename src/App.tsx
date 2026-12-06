import { useEffect, useLayoutEffect, useMemo, useState } from 'react'
import * as sfx from './audio/sfx'
import { Splash } from './components/Splash'
import { navDepth, type Nav, type Route } from './nav'
import { Album } from './screens/Album'
import { Gallery } from './screens/Gallery'
import { Game } from './screens/Game'
import { Inspector } from './screens/Inspector'
import { Home } from './screens/Home'
import { Levels } from './screens/Levels'
import { Settings } from './screens/Settings'
import { useProgress, type Save } from './store/progress'
import { nativeReminders } from './native'
import { applyTheme, themeById } from './theme'

const firstLaunch = (s: Save) => !s.dev && s.unlocked === 1 && !s.seenHelp && Object.keys(s.stars).length === 0

export default function App() {
  const save = useProgress()
  // A brand-new player skips the menu and starts on level 1; Back still leads home.
  const [stack, setStack] = useState<Route[]>(() =>
    firstLaunch(save) ? [{ name: 'home' }, { name: 'game', mode: { kind: 'level', n: 1 } }] : [{ name: 'home' }],
  )
  const [intro, setIntro] = useState(true)

  // Each screen is a history entry, so the phone's back button walks the stack.
  useEffect(() => {
    if (stack.length > 1 && navDepth.n === 0) {
      history.pushState(null, '')
      navDepth.n++
    }
    const pop = () => {
      navDepth.n = Math.max(0, navDepth.n - 1)
      setStack((s) => (s.length > 1 ? s.slice(0, -1) : s))
    }
    window.addEventListener('popstate', pop)
    return () => window.removeEventListener('popstate', pop)
  }, [])

  const nav = useMemo<Nav>(
    () => ({
      go: (r) => {
        sfx.click()
        history.pushState(null, '')
        navDepth.n++
        setStack((s) => [...s, r])
      },
      replace: (r) => setStack((s) => [...s.slice(0, -1), r]),
      back: () => {
        sfx.click()
        history.back()
      },
    }),
    [],
  )

  useLayoutEffect(() => applyTheme(themeById(save.theme)), [save.theme])
  useEffect(() => sfx.configure(save.sound, save.haptics), [save.sound, save.haptics])
  // The reminder is first set up (and its permission asked for) once the player has won a level, not on first launch.
  const played = save.unlocked > 1
  useEffect(() => {
    if (played) nativeReminders(save.reminders)
  }, [played, save.reminders])

  const route = stack[stack.length - 1]
  return (
    <div className="app">
      {route.name === 'home' && <Home nav={nav} />}
      {route.name === 'levels' && <Levels nav={nav} />}
      {route.name === 'album' && <Album nav={nav} />}
      {route.name === 'settings' && <Settings nav={nav} />}
      {route.name === 'inspect' && <Inspector start={route.n} nav={nav} />}
      {route.name === 'gallery' && <Gallery nav={nav} />}
      {/* The key gives every level a fresh screen. */}
      {route.name === 'game' && <Game key={JSON.stringify(route.mode)} mode={route.mode} nav={nav} />}
      {intro && <Splash onDone={() => setIntro(false)} />}
    </div>
  )
}
