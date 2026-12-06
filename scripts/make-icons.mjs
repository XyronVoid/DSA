// Rasterises the app icon (same geometry as public/icons/icon.svg) to PNG without any dependencies.
import { deflateSync } from 'node:zlib'
import { existsSync, mkdirSync, writeFileSync } from 'node:fs'

const BG = [11, 11, 15]
const LINE = [242, 239, 230]
const ACCENT = [255, 178, 62]
const PATH = [[140, 372], [140, 256], [256, 256], [256, 140], [330, 140]]
const TRI = [[412, 140], [322, 78], [322, 202]]
const HALF = 22

function segDist(px, py, [ax, ay], [bx, by]) {
  const dx = bx - ax, dy = by - ay
  const t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)))
  return Math.hypot(px - ax - dx * t, py - ay - dy * t)
}

// Distance to the triangle's edges, positive inside.
function triInside(px, py) {
  let d = Infinity
  for (let i = 0; i < 3; i++) {
    const [ax, ay] = TRI[i], [bx, by] = TRI[(i + 1) % 3]
    const ex = bx - ax, ey = by - ay
    d = Math.min(d, -((ex * (py - ay) - ey * (px - ax)) / Math.hypot(ex, ey)))
  }
  return d
}

const crcTable = Array.from({ length: 256 }, (_, n) => {
  let c = n
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1
  return c >>> 0
})
function crc32(buf) {
  let c = 0xffffffff
  for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8)
  return (c ^ 0xffffffff) >>> 0
}
function chunk(type, data) {
  const body = Buffer.concat([Buffer.from(type), data])
  const out = Buffer.alloc(body.length + 8)
  out.writeUInt32BE(data.length, 0)
  body.copy(out, 4)
  out.writeUInt32BE(crc32(body), body.length + 4)
  return out
}

function png(size) {
  const k = size / 512
  const raw = Buffer.alloc(size * (size * 3 + 1))
  const mix = (a, b, t) => a + (b - a) * t
  for (let y = 0; y < size; y++) {
    const row = y * (size * 3 + 1)
    for (let x = 0; x < size; x++) {
      const px = (x + 0.5) / k, py = (y + 0.5) / k
      let d = Infinity
      for (let i = 0; i < PATH.length - 1; i++) d = Math.min(d, segDist(px, py, PATH[i], PATH[i + 1]))
      const line = Math.max(0, Math.min(1, (HALF - d) * k + 0.5))
      const tri = Math.max(0, Math.min(1, triInside(px, py) * k + 0.5))
      for (let ch = 0; ch < 3; ch++) {
        raw[row + 1 + x * 3 + ch] = Math.round(mix(mix(BG[ch], LINE[ch], line), ACCENT[ch], tri))
      }
    }
  }
  const ihdr = Buffer.alloc(13)
  ihdr.writeUInt32BE(size, 0)
  ihdr.writeUInt32BE(size, 4)
  ihdr[8] = 8
  ihdr[9] = 2
  return Buffer.concat([
    Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk('IHDR', ihdr),
    chunk('IDAT', deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ])
}

const dir = new URL('../public/icons/', import.meta.url)
mkdirSync(dir, { recursive: true })
for (const size of [192, 512]) writeFileSync(new URL(`icon-${size}.png`, dir), png(size))

// Launcher icons for Android 6 and 7; newer versions use the adaptive icon in mipmap-anydpi-v26.
const res = new URL('../android/app/src/main/res/', import.meta.url)
if (existsSync(res)) {
  for (const [density, size] of [['mdpi', 48], ['hdpi', 72], ['xhdpi', 96], ['xxhdpi', 144], ['xxxhdpi', 192]]) {
    const out = new URL(`mipmap-${density}/`, res)
    mkdirSync(out, { recursive: true })
    writeFileSync(new URL('ic_launcher.png', out), png(size))
  }
}
console.log('icons written')
