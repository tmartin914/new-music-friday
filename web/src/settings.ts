import type { Me } from './api'

export const isValidZip = (zip: string) => zip === '' || /^\d{5}$/.test(zip)

const zipSkippedKey = (me: Me) => `nmf.zip-skipped.${me.id}`

/** The sign-up zip prompt is skipped once per device; the zip can still be set in Settings. */
export const zipPromptSkipped = (me: Me) => localStorage.getItem(zipSkippedKey(me)) !== null

export const skipZipPrompt = (me: Me) => localStorage.setItem(zipSkippedKey(me), new Date().toISOString())
