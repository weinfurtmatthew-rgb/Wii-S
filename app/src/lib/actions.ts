import { db } from './db'
import { applyEdit, deleteOutcome, type HabitDef } from './schedule'
import {
  type Backup,
  type Challenge,
  type Data,
  DEFAULT_SETTINGS,
  type DateKey,
  type Entry,
  type Habit,
  type Settings,
  type Unit,
  type WeighIn,
} from './types'
import { round1 } from './weight'
import { entryKey } from './schedule'

const now = () => new Date().toISOString()
const uuid = () => crypto.randomUUID()

// ---------- loading ----------

export async function loadData(): Promise<Data> {
  const [settings, challenges, habits, entries, weighIns] = await Promise.all([
    db.settings.get('app'),
    db.challenges.toArray(),
    db.habits.toArray(),
    db.entries.toArray(),
    db.weighIns.orderBy('date').toArray(),
  ])
  const entryMap = new Map(entries.map((e) => [entryKey(e.habitId, e.date), e]))
  return {
    settings: settings ?? DEFAULT_SETTINGS,
    challenges,
    challenge: challenges.find((c) => c.endedAt === null) ?? null,
    habits: habits.sort((a, b) => a.order - b.order),
    entries: entryMap,
    weighMap: new Map(weighIns.map((w) => [w.date, w])),
    weighIns,
  }
}

// ---------- settings ----------

export async function updateSettings(patch: Partial<Omit<Settings, 'id'>>) {
  const cur = (await db.settings.get('app')) ?? DEFAULT_SETTINGS
  await db.settings.put({ ...cur, ...patch, id: 'app' })
}

// ---------- first run / challenges ----------

export const DEFAULT_HABITS: { name: string; kind: 'weighIn' | 'check' | 'count' }[] = [
  { name: 'Weigh myself', kind: 'weighIn' },
  { name: '30 min exercise', kind: 'check' },
  { name: '5 min stretch', kind: 'check' },
  { name: '8 cups of water', kind: 'count' },
  { name: 'Clean meals', kind: 'check' },
  { name: '1 hour walking', kind: 'check' },
  { name: '10+ pages of a book', kind: 'check' },
]

function seedHabits(from: DateKey): Habit[] {
  return DEFAULT_HABITS.map((h, order) => ({
    id: uuid(),
    order,
    archivedFrom: null,
    versions: [
      {
        from,
        name: h.name,
        kind: h.kind,
        target: h.kind === 'count' ? 8 : null,
        unit: h.kind === 'count' ? 'cups' : null,
        recurrence: { type: 'daily' },
        countsTowardDay: true,
      },
    ],
  }))
}

/** Start a challenge. Ends the active one first; seeds the 7 habits only when there are none. */
export async function startChallenge(startDate: DateKey, endDate: DateKey) {
  await db.transaction('rw', db.settings, db.challenges, db.habits, async () => {
    const active = await db.challenges.filter((c) => c.endedAt === null).toArray()
    for (const c of active) await db.challenges.update(c.id, { endedAt: now() })
    await db.challenges.add({ id: uuid(), startDate, endDate, createdAt: now(), endedAt: null })
    if (!(await db.settings.get('app'))) await db.settings.put({ ...DEFAULT_SETTINGS })
    if ((await db.habits.count()) === 0) await db.habits.bulkAdd(seedHabits(startDate))
  })
  navigator.storage?.persist?.().catch(() => {})
}

export async function updateChallengeDates(c: Challenge, startDate: DateKey, endDate: DateKey) {
  await db.transaction('rw', db.challenges, db.habits, async () => {
    await db.challenges.update(c.id, { startDate, endDate })
    if (startDate !== c.startDate) {
      // Habits that began with the challenge follow its start date.
      for (const h of await db.habits.toArray()) {
        if (h.versions[0].from !== c.startDate) continue
        const versions = h.versions.map((v, i) => {
          if (i !== 0) return v
          const r = v.recurrence
          return {
            ...v,
            from: startDate,
            recurrence: r.type === 'interval' && r.anchor === c.startDate ? { ...r, anchor: startDate } : r,
          }
        })
        await db.habits.put({ ...h, versions })
      }
    }
  })
}

// ---------- entries ----------

export async function setCheck(habitId: string, date: DateKey, done: boolean) {
  await db.entries.put({ habitId, date, done, updatedAt: now() })
}

export async function setCount(habitId: string, date: DateKey, count: number) {
  await db.entries.put({ habitId, date, count, updatedAt: now() })
}

// ---------- weigh-ins ----------

export async function saveWeighIn(date: DateKey, value: number, unit: Unit) {
  const existing = await db.weighIns.get(date)
  await db.weighIns.put({ date, value: round1(value), unit, createdAt: existing?.createdAt ?? now() })
}

// ---------- habits ----------

export async function addHabit(def: HabitDef, today: DateKey, challenge: Challenge | null) {
  const from = challenge && today < challenge.startDate ? challenge.startDate : today
  const all = await db.habits.toArray()
  const order = all.reduce((m, h) => Math.max(m, h.order), -1) + 1
  await db.habits.add({
    id: uuid(),
    order,
    archivedFrom: null,
    versions: [{ ...def, from, recurrence: anchorFor(def, from) }],
  })
}

// An interval's anchor is its first day: "First: …" on the habit sheet.
function anchorFor(def: HabitDef, from: DateKey) {
  const r = def.recurrence
  return r.type === 'interval' ? { ...r, anchor: r.anchor < from ? from : r.anchor } : r
}

export async function editHabit(habitId: string, def: HabitDef, today: DateKey) {
  const h = await db.habits.get(habitId)
  if (!h) return
  await db.habits.put(applyEdit(h, def, today))
}

export async function deleteHabit(habitId: string, today: DateKey) {
  const h = await db.habits.get(habitId)
  if (!h) return
  const hasEntries = (await db.entries.filter((e) => e.habitId === habitId).count()) > 0
  if (deleteOutcome(h, today, hasEntries) === 'remove') await db.habits.delete(habitId)
  else await db.habits.put({ ...h, archivedFrom: today })
}

export async function reorderHabits(orderedIds: string[]) {
  await db.transaction('rw', db.habits, async () => {
    for (const [order, id] of orderedIds.entries()) await db.habits.update(id, { order })
  })
}

// ---------- backup / restore ----------

export async function buildBackup(): Promise<Backup> {
  const [settings, challenges, habits, entries, weighIns] = await Promise.all([
    db.settings.get('app'),
    db.challenges.toArray(),
    db.habits.toArray(),
    db.entries.toArray(),
    db.weighIns.toArray(),
  ])
  const { id: _id, ...s } = settings ?? DEFAULT_SETTINGS
  void _id
  return {
    format: 'seventy-five-backup',
    version: 1,
    exportedAt: now(),
    settings: s,
    challenges,
    habits,
    entries,
    weighIns,
  }
}

export function parseBackup(text: string): Backup | null {
  try {
    const b = JSON.parse(text)
    if (!b || b.format !== 'seventy-five-backup' || b.version !== 1) return null
    if (!b.settings || !Array.isArray(b.challenges) || !Array.isArray(b.habits)) return null
    if (!Array.isArray(b.entries) || !Array.isArray(b.weighIns)) return null
    return b as Backup
  } catch {
    return null
  }
}

export async function restoreBackup(b: Backup) {
  await db.transaction('rw', [db.settings, db.challenges, db.habits, db.entries, db.weighIns], async () => {
    await Promise.all([db.settings.clear(), db.challenges.clear(), db.habits.clear(), db.entries.clear(), db.weighIns.clear()])
    await db.settings.put({ ...DEFAULT_SETTINGS, ...b.settings, id: 'app' })
    await db.challenges.bulkPut(b.challenges)
    await db.habits.bulkPut(b.habits)
    await db.entries.bulkPut(b.entries as Entry[])
    await db.weighIns.bulkPut(b.weighIns as WeighIn[])
  })
}
