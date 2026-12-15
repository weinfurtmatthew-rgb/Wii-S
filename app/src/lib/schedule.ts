import { addDays, diffDays, fmtMonthDay, WEEKDAY_SHORT, weekday } from './date'
import type {
  Challenge,
  Data,
  DateKey,
  Entry,
  Habit,
  HabitVersion,
  Recurrence,
  WeighIn,
} from './types'

// ---------- challenge ----------

export type Phase = 'before' | 'active' | 'finished'

export const challengeLength = (c: Challenge) => diffDays(c.startDate, c.endDate) + 1
export const dayNumber = (c: Challenge, d: DateKey) => diffDays(c.startDate, d) + 1
export const daysToGo = (c: Challenge, today: DateKey) => diffDays(today, c.endDate)

export function phaseOf(c: Challenge, today: DateKey): Phase {
  if (today < c.startDate) return 'before'
  if (today > c.endDate) return 'finished'
  return 'active'
}

export const inChallenge = (c: Challenge, d: DateKey) => d >= c.startDate && d <= c.endDate

// ---------- schedule ----------

export function matchesRecurrence(r: Recurrence, d: DateKey): boolean {
  switch (r.type) {
    case 'once':
      return d === r.date
    case 'daily':
      return true
    case 'weekly':
      return weekday(d) === r.weekday
    case 'weekdays':
      return r.weekdays.includes(weekday(d))
    case 'interval': {
      const n = diffDays(r.anchor, d)
      return n >= 0 && n % r.every === 0
    }
  }
}

/** The latest version whose `from` is on or before d, or undefined. */
export function versionOn(h: Habit, d: DateKey): HabitVersion | undefined {
  let found: HabitVersion | undefined
  for (const v of h.versions) if (v.from <= d) found = v
  return found
}

export function isScheduled(h: Habit, d: DateKey, c: Challenge): HabitVersion | undefined {
  if (!inChallenge(c, d)) return undefined
  const v = versionOn(h, d)
  if (!v) return undefined
  if (h.archivedFrom !== null && d >= h.archivedFrom) return undefined
  return matchesRecurrence(v.recurrence, d) ? v : undefined
}

export interface Scheduled {
  habit: Habit
  version: HabitVersion
}

/** Habits scheduled on d, in display order. */
export function scheduledOn(habits: Habit[], d: DateKey, c: Challenge): Scheduled[] {
  const out: Scheduled[] = []
  for (const habit of habits) {
    const version = isScheduled(habit, d, c)
    if (version) out.push({ habit, version })
  }
  return out.sort((a, b) => a.habit.order - b.habit.order)
}

// ---------- done / status ----------

export const entryKey = (habitId: string, d: DateKey) => `${habitId}|${d}`

export function isDone(
  s: Scheduled,
  d: DateKey,
  entries: Map<string, Entry>,
  weighMap: Map<string, WeighIn>,
): boolean {
  const { habit, version } = s
  switch (version.kind) {
    case 'check':
      return entries.get(entryKey(habit.id, d))?.done === true
    case 'count':
      return (entries.get(entryKey(habit.id, d))?.count ?? 0) >= (version.target ?? 1)
    case 'weighIn':
      return weighMap.has(d)
  }
}

export type DayStatus = 'outside' | 'upcoming' | 'complete' | 'missed' | 'progress'

export interface DayInfo {
  status: DayStatus
  /** scheduled habits that count toward the day, split by done */
  done: number
  total: number
  counting: Scheduled[]
  optional: Scheduled[]
}

export function dayInfo(
  d: DateKey,
  today: DateKey,
  c: Challenge,
  d_: Pick<Data, 'habits' | 'entries' | 'weighMap'>,
): DayInfo {
  const sched = scheduledOn(d_.habits, d, c)
  const counting = sched.filter((s) => s.version.countsTowardDay)
  const optional = sched.filter((s) => !s.version.countsTowardDay)
  const done = counting.filter((s) => isDone(s, d, d_.entries, d_.weighMap)).length
  const total = counting.length
  const complete = done === total
  let status: DayStatus
  if (!inChallenge(c, d)) status = 'outside'
  else if (d > today) status = 'upcoming'
  else if (complete) status = 'complete'
  else status = d < today ? 'missed' : 'progress'
  return { status, done, total, counting, optional }
}

export interface Tally {
  complete: number
  missed: number
}

/** Complete / missed days from the start through min(today, end). */
export function tally(c: Challenge, today: DateKey, data: Data): Tally {
  let complete = 0
  let missed = 0
  const last = today < c.endDate ? today : c.endDate
  for (let d = c.startDate; d <= last; d = addDays(d, 1)) {
    const { status } = dayInfo(d, today, c, data)
    if (status === 'complete') complete++
    else if (status === 'missed') missed++
  }
  return { complete, missed }
}

// ---------- summaries ----------

/** Schedule text; '' for daily with nothing to say. */
export function scheduleSummary(v: HabitVersion, withOptional: boolean): string {
  const r = v.recurrence
  let text = ''
  switch (r.type) {
    case 'daily':
      text = v.kind === 'count' ? `Count to ${v.target}` : v.kind === 'weighIn' ? 'Morning prompt' : ''
      break
    case 'weekdays':
      text = [...r.weekdays]
        .sort((a, b) => a - b)
        .map((w) => WEEKDAY_SHORT[w])
        .join(', ')
      break
    case 'weekly':
      text = `Weekly, ${WEEKDAY_SHORT[r.weekday]}`
      break
    case 'interval':
      text = `Every ${r.every} days`
      break
    case 'once':
      text = `Once, ${fmtMonthDay(r.date)}`
      break
  }
  if (withOptional && !v.countsTowardDay) text = text ? `${text}, optional` : 'Optional'
  return text
}

/** Tag shown on Today rows (daily habits have none). */
export function todayTag(v: HabitVersion): string {
  if (v.recurrence.type === 'daily') return ''
  return scheduleSummary(v, false)
}

export function currentVersion(h: Habit): HabitVersion {
  return h.versions[h.versions.length - 1]
}

// ---------- versioning ----------

export type HabitDef = Omit<HabitVersion, 'from'>

/** Apply an edit made today: update in place if the latest version starts today, else append. */
export function applyEdit(h: Habit, def: HabitDef, today: DateKey): Habit {
  const versions = h.versions.map((v) => ({ ...v }))
  const last = versions[versions.length - 1]
  if (last.from === today) {
    versions[versions.length - 1] = { ...def, from: today }
  } else if (last.from > today) {
    // Created before the challenge starts: the first version simply moves.
    versions[versions.length - 1] = { ...def, from: last.from }
  } else {
    versions.push({ ...def, from: today })
  }
  return { ...h, versions }
}

/** What a delete should do. */
export function deleteOutcome(h: Habit, today: DateKey, hasEntries: boolean): 'remove' | 'archive' {
  const createdToday = h.versions[0].from >= today
  return createdToday && !hasEntries ? 'remove' : 'archive'
}

/** Habits that still exist today (not deleted). */
export function activeHabits(habits: Habit[], today: DateKey): Habit[] {
  return habits.filter((h) => h.archivedFrom === null || h.archivedFrom > today)
}
