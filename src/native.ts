// The Android app exposes a small object to the page. In a browser it is simply absent.
interface TeerNative {
  theme(bg: string, light: boolean): void
  reminders?(on: boolean): void
}

const native = typeof window === 'undefined' ? undefined : (window as unknown as { TeerNative?: TeerNative }).TeerNative

export const isNative = native !== undefined

/** Keeps the phone's status and navigation bars in the colour of the current theme. */
export function nativeTheme(bg: string, light: boolean) {
  try {
    native?.theme(bg, light)
  } catch {
    // Cosmetic only.
  }
}

/** Tells the app whether the player wants the one daily reminder. */
export function nativeReminders(on: boolean) {
  try {
    native?.reminders?.(on)
  } catch {
    // The game works the same without it.
  }
}
