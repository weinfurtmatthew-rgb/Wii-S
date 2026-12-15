import type { DateKey } from './types'

// All day math goes through here. Never use `new Date('YYYY-MM-DD')`: it
// parses as UTC and shifts the day in US time zones.

const DAY_MS = 86_400_000

const pad = (n: number, w = 2) => String(n).padStart(w, '0')

export function toKey(y: number, m: number, d: number): DateKey {
  return `${pad(y, 4)}-${pad(m)}-${pad(d)}`
}

export function parseKey(k: DateKey): { y: number; m: number; d: number } {
  const [y, m, d] = k.split('-').map(Number)
  return { y, m, d }
}

export function isDateKey(v: unknown): v is DateKey {
  if (typeof v !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(v)) return false
  const { y, m, d } = parseKey(v)
  return m >= 1 && m <= 12 && d >= 1 && d <= daysInMonth(y, m)
}

export function daysInMonth(y: number, m: number): number {
  return new Date(Date.UTC(y, m, 0)).getUTCDate()
}

function utc(k: DateKey): number {
  const { y, m, d } = parseKey(k)
  return Date.UTC(y, m - 1, d)
}

/** Whole days from a to b (b − a). Correct across daylight-saving changes. */
export function diffDays(a: DateKey, b: DateKey): number {
  return Math.round((utc(b) - utc(a)) / DAY_MS)
}

export function addDays(k: DateKey, n: number): DateKey {
  const dt = new Date(utc(k) + n * DAY_MS)
  return toKey(dt.getUTCFullYear(), dt.getUTCMonth() + 1, dt.getUTCDate())
}

/** 0 = Sunday … 6 = Saturday */
export function weekday(k: DateKey): number {
  return new Date(utc(k)).getUTCDay()
}

export function keyFromLocalDate(dt: Date): DateKey {
  return toKey(dt.getFullYear(), dt.getMonth() + 1, dt.getDate())
}

export function addMonths(k: DateKey, n: number): DateKey {
  const { y, m } = parseKey(k)
  const dt = new Date(Date.UTC(y, m - 1 + n, 1))
  return toKey(dt.getUTCFullYear(), dt.getUTCMonth() + 1, 1)
}

export function monthStart(k: DateKey): DateKey {
  const { y, m } = parseKey(k)
  return toKey(y, m, 1)
}

/** Device-local today, with a dev-only `?today=YYYY-MM-DD` override. */
export function getToday(): DateKey {
  if (import.meta.env.DEV && typeof location !== 'undefined') {
    const o = new URLSearchParams(location.search).get('today')
    if (o && isDateKey(o)) return o
  }
  return keyFromLocalDate(new Date())
}

/** Milliseconds until the next local midnight. */
export function msUntilMidnight(now = new Date()): number {
  const next = new Date(now.getFullYear(), now.getMonth(), now.getDate() + 1, 0, 0, 1)
  return Math.max(1000, next.getTime() - now.getTime())
}

// ---- formatting (always from UTC parts so the local zone can't shift it) ----

const fmt = (k: DateKey, o: Intl.DateTimeFormatOptions) =>
  new Intl.DateTimeFormat('en-US', { ...o, timeZone: 'UTC' }).format(new Date(utc(k)))

/** "Tuesday, December 1" */
export const fmtLong = (k: DateKey) => fmt(k, { weekday: 'long', month: 'long', day: 'numeric' })
/** "Tue, Dec 1" */
export const fmtShort = (k: DateKey) => fmt(k, { weekday: 'short', month: 'short', day: 'numeric' })
/** "Tue, Nov 10, 2026" */
export const fmtFull = (k: DateKey) =>
  fmt(k, { weekday: 'short', month: 'short', day: 'numeric', year: 'numeric' })
/** "Dec 4" */
export const fmtMonthDay = (k: DateKey) => fmt(k, { month: 'short', day: 'numeric' })
/** "January 2027" */
export const fmtMonthYear = (k: DateKey) => fmt(k, { month: 'long', year: 'numeric' })
/** "Nov" */
export const fmtMonthShort = (k: DateKey) => fmt(k, { month: 'short' })

export const WEEKDAY_SHORT = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat']
export const WEEKDAY_INITIAL = ['S', 'M', 'T', 'W', 'T', 'F', 'S']
export const WEEKDAY_LONG = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']
