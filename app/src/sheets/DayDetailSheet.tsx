import { useApp } from '../lib/ctx'
import { fmtLong } from '../lib/date'
import { dayInfo, dayNumber } from '../lib/schedule'
import type { DateKey } from '../lib/types'
import { displayValue, fmtNum } from '../lib/weight'
import { HabitRow } from '../components/HabitRow'
import { Icon } from '../components/Icon'
import { Sheet } from '../components/Sheet'
import { useSheet } from '../components/sheetCtx'

export function DayDetailSheet({ date, onClosed }: { date: DateKey; onClosed: () => void }) {
  return (
    <Sheet label={fmtLong(date)} height={620} onClosed={onClosed}>
      <Body date={date} />
    </Sheet>
  )
}

function Body({ date }: { date: DateKey }) {
  const { data, today, openSheet } = useApp()
  const { close } = useSheet()
  const c = data.challenge
  if (!c) return null
  const info = dayInfo(date, today, c, data)
  const w = data.weighMap.get(date)
  const unit = data.settings.unit
  const pill =
    info.status === 'complete' ? { cls: 'complete', text: 'Complete' } : info.status === 'missed' ? { cls: 'missed', text: 'Missed' } : { cls: 'progress', text: 'In progress' }
  return (
    <>
      <div className="sheet-top">
        <p>{fmtLong(date)}</p>
        <button type="button" className="icon-btn press" style={{ marginRight: -7 }} aria-label="Close" onClick={close}>
          <span className="disc"><Icon name="close" size={14} stroke={2} /></span>
        </button>
      </div>
      <div className="dd-title-row">
        <h1>Day {dayNumber(c, date)}</h1>
        <span className={`pill ${pill.cls}`}>{pill.text}</span>
      </div>
      <p className="dd-sub">{info.done} of {info.total} done</p>
      <button type="button" className="dd-weight press" onClick={() => openSheet({ kind: 'weighIn', date })} aria-label={`Morning weight, ${w ? `${fmtNum(displayValue(w, unit))} ${unit}` : 'not logged'}. Edit`}>
        <span className="l">Morning weight</span>
        <span className="v tab">{w ? <>{fmtNum(displayValue(w, unit))} <small>{unit}</small></> : <small>Add</small>}</span>
      </button>
      <div className="dd-habits">
        {info.counting.map((s) => (
          <HabitRow key={s.habit.id} s={s} date={date} variant="sheet" />
        ))}
        {info.optional.length > 0 && (
          <>
            <p className="opt-label">Optional</p>
            {info.optional.map((s) => (
              <HabitRow key={s.habit.id} s={s} date={date} variant="sheet" />
            ))}
          </>
        )}
      </div>
    </>
  )
}
