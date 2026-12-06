export type Dir = 0 | 1 | 2 | 3 // up, right, down, left

export const DX = [0, 1, 0, -1] as const
export const DY = [-1, 0, 1, 0] as const

export interface Arrow {
  /** Index into Level.arrows. */
  id: number
  /** Cell indices (y * w + x), tail first, head last. */
  cells: number[]
  /** Where the head points; always the direction of the last segment. */
  dir: Dir
}

export interface Level {
  w: number
  h: number
  /** 1 where the board has a cell. */
  mask: Uint8Array
  arrows: Arrow[]
  /** Picture levels only: a colour per cell (null = the theme's line colour). */
  cellColors?: (string | null)[]
}

/** Cells in front of a head, nearest first, up to the grid edge. */
export function rayCells(w: number, h: number, head: number, dir: Dir): number[] {
  const out: number[] = []
  let x = (head % w) + DX[dir]
  let y = Math.floor(head / w) + DY[dir]
  while (x >= 0 && y >= 0 && x < w && y < h) {
    out.push(y * w + x)
    x += DX[dir]
    y += DY[dir]
  }
  return out
}

export const headOf = (a: Arrow) => a.cells[a.cells.length - 1]
