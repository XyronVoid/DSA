import { describe, expect, it } from 'vitest'
import { ALBUM, campaignLevels, collectedCount, isCollected, nextPictureLevel, pictureForLevel, pictureStars, unlockLevel } from './album'
import { levelSpec } from './difficulty'
import { PICTURES } from './pictures'

describe('album', () => {
  it('puts every picture on exactly one page', () => {
    const seen = new Map<string, number>()
    for (const set of ALBUM) for (const id of set.pictures) seen.set(id, (seen.get(id) ?? 0) + 1)
    for (const p of PICTURES) expect(seen.get(p.id), p.id).toBe(1)
    expect(seen.size).toBe(PICTURES.length)
  })

  it('knows which campaign level shows each picture', () => {
    for (const p of PICTURES) {
      for (const n of campaignLevels(p.id)) {
        expect(levelSpec(n).picture?.id).toBe(p.id)
        expect(pictureForLevel(n)?.id).toBe(p.id)
      }
      expect(campaignLevels(p.id)[0]).toBe(unlockLevel(p.id))
    }
  })

  it('collects a picture from the campaign or from an album replay', () => {
    const save = { stars: { [unlockLevel('mango')]: 2 } as Record<number, number>, pictures: { heart: 3 } as Record<string, number> }
    expect(isCollected(save, 'mango')).toBe(true)
    expect(pictureStars(save, 'mango')).toBe(2)
    expect(isCollected(save, 'heart')).toBe(true)
    expect(isCollected(save, 'taj')).toBe(false)
    expect(collectedCount(save)).toBe(2)
  })

  it('points to the next picture level', () => {
    expect(nextPictureLevel(1)).toBe(5)
    expect(nextPictureLevel(4)).toBe(5)
    expect(nextPictureLevel(5)).toBe(10)
    expect(nextPictureLevel(996)).toBe(1000)
    expect(nextPictureLevel(9996)).toBe(10000)
    expect(nextPictureLevel(10000)).toBe(null)
  })
})
