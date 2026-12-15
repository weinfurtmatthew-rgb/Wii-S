import { useState } from 'react'
import { startChallenge } from '../lib/actions'
import { addDays, diffDays, fmtFull } from '../lib/date'
import type { DateKey } from '../lib/types'
import { MonthCalendar } from '../components/MonthCalendar'

const CHIPS = [30, 60, 75, 90]

export function Setup({ today, onDone, onCancel }: { today: DateKey; onDone: () => void; onCancel?: () => void }) {
  const [start, setStart] = useState(today)
  const [end, setEnd] = useState(addDays(today, 74))
  const [editing, setEditing] = useState<'start' | 'end'>('end')
  const [month, setMonth] = useState(end)
  const L = diffDays(start, end) + 1

  const pickStart = (d: DateKey) => {
    // Moving the start keeps the length.
    setStart(d)
    setEnd(addDays(d, L - 1))
  }

  return (
    <main className="screen" style={{ display: 'flex', flexDirection: 'column' }}>
      <div className="header">
        <p className="setup-eyebrow" style={{ height: 44 }}>Seventy-Five</p>
        {onCancel && <button type="button" className="btn-text press" style={{ marginRight: -16 }} onClick={onCancel}>Cancel</button>}
      </div>
      <h1 className="title-36">Set your dates</h1>
      <section className="setup-card" aria-label="Challenge dates">
        <button type="button" className="setup-row press" aria-pressed={editing === 'start'} onClick={() => { setEditing('start'); setMonth(start) }}>
          <span className="k">Start</span>
          <span className="v">{fmtFull(start)}</span>
        </button>
        <button type="button" className="setup-row press" aria-pressed={editing === 'end'} onClick={() => { setEditing('end'); setMonth(end) }}>
          <span className="k">End</span>
          <span className="v" style={{ fontWeight: 600 }}>{fmtFull(end)}</span>
        </button>
        <div className="setup-chips" role="group" aria-label="Length">
          {CHIPS.map((n) => (
            <button key={n} type="button" className="chip press" aria-pressed={L === n} onClick={() => { setEnd(addDays(start, n - 1)); setEditing('end'); setMonth(addDays(start, n - 1)) }}>
              {n} days
            </button>
          ))}
        </div>
        {editing === 'end' ? (
          <MonthCalendar
            month={month}
            onMonth={setMonth}
            selected={end}
            band={L > 1 ? [start, addDays(end, -1)] : undefined}
            disabledBefore={start}
            onPick={setEnd}
          />
        ) : (
          <MonthCalendar
            month={month}
            onMonth={setMonth}
            selected={start}
            band={L > 1 ? [addDays(start, 1), end] : undefined}
            onPick={pickStart}
          />
        )}
      </section>
      <p className="footnote" style={{ fontSize: 'var(--fs-secondary)', margin: '14px 0 0' }}>
        {L} days. Tap a date to {editing === 'end' ? 'end on a different day' : 'start on a different day'}.
      </p>
      <div style={{ flex: 1 }} />
      <div className="setup-foot">
        <button type="button" className="btn-primary" onClick={async () => { await startChallenge(start, end); location.hash = '/today'; onDone() }}>
          Start
        </button>
      </div>
    </main>
  )
}
