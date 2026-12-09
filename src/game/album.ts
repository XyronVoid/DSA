import { MAX_LEVEL } from './difficulty'
import { PICTURES, type Picture } from './pictures'

/**
 * The Picture Album: every picture belongs to one page. A picture joins the album when the player
 * clears its campaign level (every 5th level) or plays it from the album.
 */
export interface AlbumSet {
  id: string
  name: string
  /** One line under the name. */
  blurb: string
  pictures: string[]
  /** A theme the finished page unlocks, on top of the hints. */
  theme?: string
}

export const SET_REWARD_HINTS = 5

export const ALBUM: AlbumSet[] = [
  {
    id: 'desi',
    name: 'Taste of India',
    blurb: 'Mango, tea, samosa and the Taj Mahal',
    pictures: ['mango', 'diya', 'bat', 'lotus', 'feather', 'kite', 'chai', 'samosa', 'taj'],
    theme: 'diwali',
  },
  { id: 'jashn', name: 'Party Time', blurb: 'Things to celebrate with', pictures: ['heart', 'star', 'bell', 'gift', 'balloon', 'cupcake', 'moon', 'trophy'] },
  { id: 'khana', name: 'Fruit Basket', blurb: 'Sweet, juicy and crunchy', pictures: ['icecream', 'apple', 'strawberry', 'carrot', 'pineapple', 'pumpkin', 'watermelon'] },
  { id: 'janwar', name: 'Animal Friends', blurb: 'Furry and feathered friends', pictures: ['cat', 'dog', 'rabbit', 'panda', 'owl', 'penguin', 'bird', 'paw'] },
  { id: 'bagiya', name: 'Garden Pond', blurb: 'Down by the pond', pictures: ['butterfly', 'bee', 'frog', 'turtle', 'fish', 'duck', 'tulip', 'mushroom'] },
  { id: 'prakriti', name: 'Nature', blurb: 'Sun, rain and everything green', pictures: ['tree', 'leaf', 'sun', 'drop', 'cactus', 'rain', 'umbrella', 'snowman'] },
  { id: 'safar', name: 'Adventure', blurb: 'Rockets, robots and treasure', pictures: ['rocket', 'car', 'boat', 'house', 'robot', 'ghost', 'gem', 'lightning', 'crown'] },
  { id: 'ocean', name: 'Under the Sea', blurb: 'Whales, crabs and a yellow submarine', pictures: ['whale', 'octopus', 'crab', 'starfish', 'jellyfish', 'shell', 'anchor', 'submarine'] },
  { id: 'snacks', name: 'Snack Bar', blurb: 'Donuts, pizza and something sweet', pictures: ['donut', 'pizza', 'burger', 'lollipop', 'cherries', 'cookie', 'popsicle', 'candy'] },
  { id: 'play', name: 'Play Time', blurb: 'Music, games and a camera', pictures: ['guitar', 'note', 'headphones', 'gamepad', 'dice', 'basketball', 'cube', 'camera'] },
  { id: 'space', name: 'Outer Space', blurb: 'Planets, aliens and a moon rover', pictures: ['saturn', 'alien', 'ufo', 'comet', 'earth', 'satellite', 'astronaut', 'rover'] },
]

const INDEX = new Map(PICTURES.map((p, i) => [p.id, i]))

export const pictureById = (id: string): Picture | undefined => PICTURES[INDEX.get(id) ?? -1]

/** The first campaign level that shows this picture. */
export const unlockLevel = (id: string) => 5 * ((INDEX.get(id) ?? 0) + 1)

/** Every campaign level that shows this picture (the list of pictures repeats after it runs out). */
export function campaignLevels(id: string): number[] {
  const out: number[] = []
  for (let n = unlockLevel(id); n <= MAX_LEVEL; n += 5 * PICTURES.length) out.push(n)
  return out
}

interface Progress {
  stars: Record<number, number>
  pictures: Record<string, number>
}

/** Best stars for the picture from either the campaign or the album, or undefined if not collected. */
export function pictureStars(save: Progress, id: string): number | undefined {
  let best = save.pictures[id]
  for (const n of campaignLevels(id)) {
    const s = save.stars[n]
    if (s !== undefined) best = Math.max(best ?? 0, s)
  }
  return best
}

export const isCollected = (save: Progress, id: string) => pictureStars(save, id) !== undefined

export const collectedCount = (save: Progress, set?: AlbumSet) =>
  (set ? set.pictures : PICTURES.map((p) => p.id)).filter((id) => isCollected(save, id)).length

export const setOf = (id: string) => ALBUM.find((s) => s.pictures.includes(id))

/** The picture a campaign level shows, if it is a picture level. */
export function pictureForLevel(n: number): Picture | null {
  return n % 5 === 0 ? PICTURES[(n / 5 - 1) % PICTURES.length] : null
}

/** The next campaign picture level after n, or null past the last one. */
export function nextPictureLevel(n: number): number | null {
  const m = n - (n % 5) + 5
  return m <= MAX_LEVEL ? m : null
}
