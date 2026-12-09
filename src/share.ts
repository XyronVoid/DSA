import { isNative } from './native'

export const STORE_LINK = 'https://play.google.com/store/apps/details?id=arrowlightpicturepuzzle.app'

/**
 * Sends a message to WhatsApp (or the phone's share sheet in a browser). In the Android app any
 * outside link is handed to the phone, and WhatsApp opens wa.me links itself.
 */
export async function shareText(text: string): Promise<boolean> {
  const url = `https://wa.me/?text=${encodeURIComponent(text)}`
  if (isNative) {
    location.href = url
    return true
  }
  if (navigator.share) {
    try {
      await navigator.share({ text })
      return true
    } catch {
      return false
    }
  }
  window.open(url, '_blank', 'noopener')
  return true
}

const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/** "2026-12-04" as "4 Dec". */
export const shortDate = (key: string) => `${Number(key.slice(8, 10))} ${MONTHS[Number(key.slice(5, 7)) - 1] ?? ''}`
