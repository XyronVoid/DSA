// Copies the built game (dist/) into the Android project, where it is packed into the APK.
import { cpSync, existsSync, mkdirSync, rmSync } from 'node:fs'

const dist = new URL('../dist/', import.meta.url)
const assets = new URL('../android/app/src/main/assets/', import.meta.url)
// Web-hosting files the app has no use for.
const SKIP = ['sw.js', '_headers', 'ads.txt']

if (!existsSync(new URL('index.html', dist))) {
  console.error('dist/ is missing. Run "npm run build" first.')
  process.exit(1)
}
rmSync(assets, { recursive: true, force: true })
mkdirSync(assets, { recursive: true })
cpSync(dist, assets, { recursive: true, filter: (src) => !SKIP.some((name) => src.replaceAll('\\', '/').endsWith(`/${name}`)) })
console.log('Game copied into android/app/src/main/assets')
