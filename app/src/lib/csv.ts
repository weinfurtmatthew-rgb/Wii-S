import { addDays } from './date'
import { dayInfo, entryKey, isScheduled, versionOn } from './schedule'
import type { Data, DateKey } from './types'
import { displayValue } from './weight'

export function csvField(v: string | number): string {
  const s = String(v)
  return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
}

const STATUS_TEXT = { complete: 'complete', missed: 'missed', progress: 'in progress' } as const

export function buildCsv(data: Data, today: DateKey): string {
  const c = data.challenge
  if (!c) return ''
  const habits = [...data.habits].sort((a, b) => a.order - b.order)
  const name = (h: (typeof habits)[number]) => (versionOn(h, today) ?? h.versions[h.versions.length - 1]).name
  const header = ['date', 'day', 'status', 'weight', 'unit', ...habits.map(name)]
  const rows: string[] = [header.map(csvField).join(',')]
  const last = today < c.endDate ? today : c.endDate
  let n = 0
  for (let d = c.startDate; d <= last; d = addDays(d, 1)) {
    n++
    const info = dayInfo(d, today, c, data)
    const w = data.weighMap.get(d)
    const cells: (string | number)[] = [
      d,
      n,
      info.status in STATUS_TEXT ? STATUS_TEXT[info.status as keyof typeof STATUS_TEXT] : '',
      w ? displayValue(w, data.settings.unit).toFixed(1) : '',
      w ? data.settings.unit : '',
    ]
    for (const h of habits) {
      const v = isScheduled(h, d, c)
      if (!v) cells.push('')
      else if (v.kind === 'weighIn') cells.push(data.weighMap.has(d) ? 1 : 0)
      else if (v.kind === 'count') cells.push(data.entries.get(entryKey(h.id, d))?.count ?? 0)
      else cells.push(data.entries.get(entryKey(h.id, d))?.done ? 1 : 0)
    }
    rows.push(cells.map(csvField).join(','))
  }
  return rows.join('\r\n') + '\r\n'
}
