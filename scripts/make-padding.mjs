// Writes android/padding/extra.bin: random filler that only makes the app download bigger.
// The game never reads it. Random bytes cannot be compressed, so the APK grows by the full amount.
// Usage: node scripts/make-padding.mjs [MiB]   (default 73, so the APK shows at least 72 MB)
import { randomBytes } from 'node:crypto'
import { closeSync, mkdirSync, openSync, statSync, writeSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const mib = Number(process.argv[2] ?? 73)
if (!(mib > 0 && mib <= 150)) {
  console.error('Give a size in MiB between 1 and 150.')
  process.exit(1)
}
const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const out = join(root, 'android', 'padding', 'extra.bin')
mkdirSync(dirname(out), { recursive: true })
const fd = openSync(out, 'w')
const chunk = 1024 * 1024
for (let i = 0; i < mib; i++) writeSync(fd, randomBytes(chunk))
closeSync(fd)
console.log(`Wrote ${out} (${(statSync(out).size / 1024 / 1024).toFixed(0)} MiB)`)
