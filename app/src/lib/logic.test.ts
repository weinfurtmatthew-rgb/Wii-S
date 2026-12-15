import { describe, expect, it } from 'vitest'
import sample from '../dev/sample-data.json'
import { buildCsv, csvField } from './csv'
import { addDays, addMonths, diffDays, fmtLong, fmtShort, isDateKey, weekday } from './date'
import {
  applyEdit,
  dayInfo,
  deleteOutcome,
  entryKey,
  isScheduled,
  matchesRecurrence,
  phaseOf,
  scheduleSummary,
  scheduledOn,
  tally,
} from './schedule'
import type { Backup, Challenge, Data, Habit, HabitVersion } from './types'
import { changeSince, convert, displayValue, fmtDelta, progressModel, round1, sevenDayMean } from './weight'

function dataFrom(b: Backup): Data {
  const challenges = b.challenges
  const weighIns = [...b.weighIns].sort((a, c) => a.date.localeCompare(c.date))
  return {
    settings: { id: 'app', ...(b.settings as object) } as Data['settings'],
    challenges,
    challenge: challenges.find((c) => c.endedAt === null) ?? null,
    habits: [...b.habits].sort((a, c) => a.order - c.order),
    entries: new Map(b.entries.map((e) => [entryKey(e.habitId, e.date), e])),
    weighIns,
    weighMap: new Map(weighIns.map((w) => [w.date, w])),
  }
}
const data = dataFrom(sample as unknown as Backup)
const TODAY = '2026-12-01'

describe('dates', () => {
  it('diffDays across the DST change (2027-03-14) and New Year', () => {
    expect(diffDays('2027-03-13', '2027-03-15')).toBe(2)
    expect(diffDays('2027-03-14', '2027-03-15')).toBe(1)
    expect(diffDays('2026-12-31', '2027-01-01')).toBe(1)
    expect(diffDays('2026-11-10', '2027-01-23')).toBe(74)
    expect(diffDays('2027-01-23', '2026-11-10')).toBe(-74)
  })
  it('addDays across month, year and leap boundaries', () => {
    expect(addDays('2026-11-30', 1)).toBe('2026-12-01')
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2028-02-28', 1)).toBe('2028-02-29')
    expect(addDays('2027-03-14', -14)).toBe('2027-02-28')
    expect(addMonths('2026-12-15', 1)).toBe('2027-01-01')
  })
  it('weekday and formatting do not shift with the local zone', () => {
    expect(weekday('2026-12-01')).toBe(2)
    expect(fmtLong('2026-12-01')).toBe('Tuesday, December 1')
    expect(fmtShort('2027-01-23')).toBe('Sat, Jan 23')
  })
  it('validates keys', () => {
    expect(isDateKey('2026-02-29')).toBe(false)
    expect(isDateKey('2028-02-29')).toBe(true)
    expect(isDateKey('2026-1-1')).toBe(false)
  })
})

const ch: Challenge = { id: 'c', startDate: '2026-11-10', endDate: '2027-01-23', createdAt: '', endedAt: null }
const ver = (recurrence: HabitVersion['recurrence'], extra: Partial<HabitVersion> = {}): HabitVersion => ({
  from: '2026-11-10',
  name: 'x',
  kind: 'check',
  target: null,
  unit: null,
  recurrence,
  countsTowardDay: true,
  ...extra,
})

describe('recurrence', () => {
  it('once', () => {
    expect(matchesRecurrence({ type: 'once', date: '2026-12-04' }, '2026-12-04')).toBe(true)
    expect(matchesRecurrence({ type: 'once', date: '2026-12-04' }, '2026-12-05')).toBe(false)
  })
  it('daily', () => expect(matchesRecurrence({ type: 'daily' }, '2026-12-05')).toBe(true))
  it('weekly (Sunday = 0)', () => {
    expect(matchesRecurrence({ type: 'weekly', weekday: 0 }, '2026-11-29')).toBe(true)
    expect(matchesRecurrence({ type: 'weekly', weekday: 0 }, '2026-11-30')).toBe(false)
  })
  it('weekdays', () => {
    const r = { type: 'weekdays', weekdays: [2, 4] } as const
    expect(matchesRecurrence(r, '2026-12-01')).toBe(true) // Tue
    expect(matchesRecurrence(r, '2026-12-03')).toBe(true) // Thu
    expect(matchesRecurrence(r, '2026-12-02')).toBe(false)
  })
  it('interval anchors on its first day', () => {
    const r = { type: 'interval', every: 3, anchor: '2026-12-01' } as const
    expect(matchesRecurrence(r, '2026-11-28')).toBe(false)
    expect(matchesRecurrence(r, '2026-12-01')).toBe(true)
    expect(matchesRecurrence(r, '2026-12-02')).toBe(false)
    expect(matchesRecurrence(r, '2026-12-04')).toBe(true)
    expect(matchesRecurrence(r, '2027-01-03')).toBe(true) // 33 days on, across the year
  })
})

describe('versioning and archiving', () => {
  const h: Habit = { id: 'h', order: 0, archivedFrom: null, versions: [ver({ type: 'daily' })] }
  it('uses the latest version on or before the day', () => {
    const edited = applyEdit(h, { ...ver({ type: 'daily' }), name: 'new', countsTowardDay: false }, '2026-11-20')
    expect(edited.versions).toHaveLength(2)
    expect(isScheduled(edited, '2026-11-19', ch)?.countsTowardDay).toBe(true)
    expect(isScheduled(edited, '2026-11-20', ch)?.countsTowardDay).toBe(false)
  })
  it('updates in place when the latest version starts today', () => {
    const a = applyEdit(h, { ...ver({ type: 'daily' }), name: 'a' }, '2026-11-20')
    const b = applyEdit(a, { ...ver({ type: 'daily' }), name: 'b' }, '2026-11-20')
    expect(b.versions).toHaveLength(2)
    expect(b.versions[1].name).toBe('b')
  })
  it('archived habits stay on past days only', () => {
    const arch = { ...h, archivedFrom: '2026-12-01' }
    expect(isScheduled(arch, '2026-11-30', ch)).toBeDefined()
    expect(isScheduled(arch, '2026-12-01', ch)).toBeUndefined()
  })
  it('is never scheduled outside the challenge or before its first version', () => {
    expect(isScheduled(h, '2026-11-09', ch)).toBeUndefined()
    expect(isScheduled(h, '2027-01-24', ch)).toBeUndefined()
    const late = { ...h, versions: [ver({ type: 'daily' }, { from: '2026-11-15' })] }
    expect(isScheduled(late, '2026-11-14', ch)).toBeUndefined()
  })
  it('removes a habit created today with no entries, archives otherwise', () => {
    const fresh = { ...h, versions: [ver({ type: 'daily' }, { from: '2026-12-01' })] }
    expect(deleteOutcome(fresh, '2026-12-01', false)).toBe('remove')
    expect(deleteOutcome(fresh, '2026-12-01', true)).toBe('archive')
    expect(deleteOutcome(h, '2026-12-01', false)).toBe('archive')
  })
})

describe('day status (sample data, today = 2026-12-01)', () => {
  const info = (d: string, t = TODAY) => dayInfo(d, t, data.challenge!, data)
  it('today is in progress with 3 of 8 done', () => {
    const i = info(TODAY)
    expect(i.status).toBe('progress')
    expect([i.done, i.total]).toEqual([3, 8])
  })
  it('Nov 26 is missed at 6 of 8; Nov 18 missed', () => {
    const i = info('2026-11-26')
    expect(i.status).toBe('missed')
    expect([i.done, i.total]).toEqual([6, 8])
    expect(info('2026-11-18').status).toBe('missed')
  })
  it('tally: 19 complete, 2 missed', () => {
    expect(tally(data.challenge!, TODAY, data)).toEqual({ complete: 19, missed: 2 })
  })
  it('outside / upcoming', () => {
    expect(info('2026-11-09').status).toBe('outside')
    expect(info('2026-12-02').status).toBe('upcoming')
  })
  it('a day with no counting habits is complete', () => {
    const empty = { habits: [], entries: new Map(), weighMap: new Map() }
    expect(dayInfo('2026-11-20', TODAY, ch, empty).status).toBe('complete')
  })
  it('optional habits never change N, M or the status', () => {
    const optional: Habit = { id: 'o', order: 0, archivedFrom: null, versions: [ver({ type: 'daily' }, { countsTowardDay: false })] }
    const i = dayInfo('2026-11-20', TODAY, ch, { habits: [optional], entries: new Map(), weighMap: new Map() })
    expect([i.status, i.total, i.optional.length]).toEqual(['complete', 0, 1])
  })
  it('Pilates tags Tue, Thu; Hair mask and Book dentist are not on Dec 1', () => {
    const names = scheduledOn(data.habits, TODAY, data.challenge!).map((s) => s.version.name)
    expect(names).toContain('Pilates')
    expect(names).not.toContain('Hair mask')
    expect(names).not.toContain('Book dentist')
    expect(names).toHaveLength(8)
  })
  it('Dec 2: Hair mask appears as optional', () => {
    const i = info('2026-12-02', '2026-12-02')
    expect(i.optional.map((s) => s.version.name)).toEqual(['Hair mask'])
  })
  it('phases', () => {
    expect(phaseOf(ch, '2026-11-09')).toBe('before')
    expect(phaseOf(ch, '2027-01-23')).toBe('active')
    expect(phaseOf(ch, '2027-01-24')).toBe('finished')
  })
})

describe('summaries', () => {
  it('matches the spec', () => {
    expect(scheduleSummary(ver({ type: 'weekdays', weekdays: [4, 2] }), true)).toBe('Tue, Thu')
    expect(scheduleSummary(ver({ type: 'weekly', weekday: 0 }), true)).toBe('Weekly, Sun')
    expect(scheduleSummary(ver({ type: 'interval', every: 3, anchor: '2026-12-01' }, { countsTowardDay: false }), true)).toBe('Every 3 days, optional')
    expect(scheduleSummary(ver({ type: 'once', date: '2026-12-04' }, { countsTowardDay: false }), true)).toBe('Once, Dec 4, optional')
    expect(scheduleSummary(ver({ type: 'daily' }, { kind: 'count', target: 8 }), true)).toBe('Count to 8')
    expect(scheduleSummary(ver({ type: 'daily' }, { kind: 'weighIn' }), true)).toBe('Morning prompt')
  })
})

describe('weight', () => {
  it('kg conversion and rounding', () => {
    expect(round1(convert(147.8, 'lb', 'kg'))).toBe(67)
    expect(convert(100, 'kg', 'lb')).toBeCloseTo(220.46, 2)
    expect(round1(0.05)).toBe(0.1)
    expect(round1(-0.45)).toBe(-0.5)
    const w = data.weighMap.get(TODAY)!
    expect(displayValue(w, 'kg').toFixed(1)).toBe('67.0')
  })
  it('deltas use the real minus sign', () => {
    expect(fmtDelta(-0.4)).toBe('−0.4')
    expect(fmtDelta(0.2)).toBe('+0.2')
    expect(fmtDelta(0)).toBe('0.0')
    expect(changeSince(-0.4, 'lb', '2026-11-30', TODAY)).toBe('−0.4 lb since yesterday')
    expect(changeSince(-0.4, 'lb', '2026-11-28', TODAY)).toBe('−0.4 lb since Sat, Nov 28')
    expect(changeSince(0, 'lb', '2026-11-30', TODAY)).toBe('No change since yesterday')
  })
  it('progress math matches the acceptance checklist', () => {
    const all = progressModel(data.weighIns, 'lb', '2026-11-10', TODAY, 'all')
    expect(round1(all.current!)).toBe(147.8)
    expect(all.changeText).toBe('−4.6 lb since Nov 10')
    expect(round1(all.start!)).toBe(152.4)
    expect(round1(all.lowest!)).toBe(147.8)
    expect(round1(all.avgNow!)).toBe(148.8)
    const seven = progressModel(data.weighIns, 'lb', '2026-11-10', TODAY, '7')
    expect(seven.changeText).toBe('−1.2 lb in the last 7 days')
    expect(seven.xLabels).toHaveLength(7)
  })
  it('7-day average window is [d − 6, d]', () => {
    const ws = [
      { date: '2026-12-01', value: 150, unit: 'lb' as const, createdAt: '' },
      { date: '2026-12-07', value: 148, unit: 'lb' as const, createdAt: '' },
      { date: '2026-12-08', value: 146, unit: 'lb' as const, createdAt: '' },
    ]
    expect(sevenDayMean(ws, '2026-12-07', 'lb')).toBe(149) // Dec 1 is d − 6: included
    expect(sevenDayMean(ws, '2026-12-08', 'lb')).toBe(147) // Dec 1 drops out
  })
})

describe('csv', () => {
  it('quotes fields with commas and quotes', () => {
    expect(csvField('plain')).toBe('plain')
    expect(csvField('a,b')).toBe('"a,b"')
    expect(csvField('say "hi"')).toBe('"say ""hi"""')
  })
  it('has a header plus 22 rows for the sample', () => {
    const lines = buildCsv(data, TODAY).trimEnd().split('\r\n')
    expect(lines).toHaveLength(23)
    expect(lines[0].startsWith('date,day,status,weight,unit,Weigh myself,30 min exercise')).toBe(true)
    expect(lines[22].startsWith('2026-12-01,22,in progress,147.8,lb,1,')).toBe(true)
  })
})
