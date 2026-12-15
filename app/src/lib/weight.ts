import { addDays, diffDays, fmtMonthDay, fmtShort, WEEKDAY_INITIAL, weekday } from './date'
import type { DateKey, Unit, WeighIn } from './types'

export const LB_PER_KG = 1 / 0.45359237

export const round1 = (n: number) => Math.round(n * 10 + (n < 0 ? -1e-9 : 1e-9)) / 10

export function convert(value: number, from: Unit, to: Unit): number {
  if (from === to) return value
  return from === 'lb' ? value * 0.45359237 : value * LB_PER_KG
}

/** Unrounded value of a weigh-in in the display unit (used for maths). */
export const inUnit = (w: WeighIn, unit: Unit) => convert(w.value, w.unit, unit)

/** Value as shown: converted, rounded to 0.1. */
export const displayValue = (w: WeighIn, unit: Unit) => round1(inUnit(w, unit))

export const fmtNum = (n: number) => round1(n).toFixed(1)

export const RANGE: Record<Unit, [number, number]> = { lb: [50, 700], kg: [23, 318] }

export const inRange = (v: number, unit: Unit) => v >= RANGE[unit][0] && v <= RANGE[unit][1]

/** "+0.4", "−0.4" (real minus sign), "0.0". */
export function fmtDelta(n: number): string {
  const r = round1(n)
  if (r === 0) return '0.0'
  return `${r < 0 ? '−' : '+'}${Math.abs(r).toFixed(1)}`
}

/** "−0.4 lb since yesterday" | "+0.2 lb since Sat, Nov 28" | "No change since …" */
export function changeSince(delta: number, unit: Unit, prev: DateKey, forDate: DateKey): string {
  const when = diffDays(prev, forDate) === 1 ? 'yesterday' : fmtShort(prev)
  const r = round1(delta)
  return r === 0 ? `No change since ${when}` : `${fmtDelta(r)} ${unit} since ${when}`
}

/** Most recent weigh-in strictly before `date`. */
export function previousWeighIn(weighIns: WeighIn[], date: DateKey): WeighIn | undefined {
  let found: WeighIn | undefined
  for (const w of weighIns) if (w.date < date) found = w
  return found
}

/** Mean of the weigh-ins in [d − 6, d], in `unit`. */
export function sevenDayMean(weighIns: WeighIn[], d: DateKey, unit: Unit): number | null {
  const from = addDays(d, -6)
  const xs = weighIns.filter((w) => w.date >= from && w.date <= d).map((w) => inUnit(w, unit))
  return xs.length ? xs.reduce((a, b) => a + b, 0) / xs.length : null
}

export type ProgressRange = '7' | 'all'

export interface ProgressModel {
  points: { date: DateKey; value: number }[]
  avg: { date: DateKey; value: number }[]
  current: number | null
  start: number | null
  lowest: number | null
  avgNow: number | null
  change: number | null
  changeText: string
  yMin: number
  yMax: number
  yTicks: number[]
  xLabels: { date: DateKey; text: string }[]
}

export function progressModel(
  all: WeighIn[],
  unit: Unit,
  startDate: DateKey,
  today: DateKey,
  range: ProgressRange,
): ProgressModel {
  const base = all.filter((w) => w.date >= startDate && w.date <= today)
  const inRangeW = range === '7' ? base.filter((w) => w.date >= addDays(today, -6)) : base
  const points = inRangeW.map((w) => ({ date: w.date, value: inUnit(w, unit) }))
  const avg = inRangeW.map((w) => ({ date: w.date, value: sevenDayMean(base, w.date, unit) as number }))

  const baseVals = base.map((w) => inUnit(w, unit))
  const current = base.length ? inUnit(base[base.length - 1], unit) : null
  const start = base.length ? baseVals[0] : null
  const lowest = base.length ? Math.min(...baseVals) : null
  const avgNow = sevenDayMean(base, today, unit)

  let change: number | null = null
  let changeText = ''
  if (points.length >= 2) {
    change = round1(points[points.length - 1].value) - round1(points[0].value)
    const r = round1(change)
    changeText =
      range === 'all'
        ? r === 0
          ? `No change since ${fmtMonthDay(points[0].date)}`
          : `${fmtDelta(r)} ${unit} since ${fmtMonthDay(points[0].date)}`
        : r === 0
          ? 'No change in the last 7 days'
          : `${fmtDelta(r)} ${unit} in the last 7 days`
  }

  // y axis
  const vals = [...points.map((p) => p.value), ...avg.map((p) => p.value)]
  let yMin = 0
  let yMax = 1
  let yTicks: number[] = []
  if (vals.length) {
    const lo = Math.min(...vals)
    const hi = Math.max(...vals)
    const step = hi - lo > 3 ? 2 : 1
    yMin = Math.floor((lo - 0.3) / step) * step
    yMax = Math.ceil((hi + 0.3) / step) * step
    for (let t = yMin + step; t < yMax; t += step) yTicks.push(t)
  } else yTicks = []

  // x labels
  const xLabels =
    range === 'all'
      ? points
          .filter((_, i) => i % 7 === 0)
          .map((p) => ({ date: p.date, text: fmtMonthDay(p.date) }))
      : points.map((p) => ({ date: p.date, text: WEEKDAY_INITIAL[weekday(p.date)] }))

  return { points, avg, current, start, lowest, avgNow, change, changeText, yMin, yMax, yTicks, xLabels }
}
