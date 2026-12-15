import { addMonths, daysInMonth, fmtFull, fmtMonthYear, monthStart, parseKey, toKey, WEEKDAY_INITIAL, weekday } from '../lib/date'
import type { DateKey } from '../lib/types'
import { Icon } from './Icon'

interface Props {
  month: DateKey // any day in the visible month
  onMonth: (m: DateKey) => void
  selected: DateKey
  /** inclusive band behind days (the challenge span) */
  band?: [DateKey, DateKey]
  disabledBefore?: DateKey
  onPick: (d: DateKey) => void
}

export function MonthCalendar({ month, onMonth, selected, band, disabledBefore, onPick }: Props) {
  const first = monthStart(month)
  const { y, m } = parseKey(first)
  const lead = weekday(first)
  const n = daysInMonth(y, m)
  const cells = []
  for (let i = 0; i < lead; i++) cells.push(<span key={`b${i}`} style={{ height: 44 }} />)
  for (let d = 1; d <= n; d++) {
    const k = toKey(y, m, d)
    const col = (lead + d - 1) % 7
    const inBand = !!band && k >= band[0] && k <= band[1]
    const capS = inBand && (k === band![0] || col === 0 || d === 1)
    const capE = inBand && (k === band![1] || col === 6 || d === n)
    const disabled = !!disabledBefore && k < disabledBefore
    const sel = k === selected
    cells.push(
      <button
        key={k}
        type="button"
        className={`mcal-day${sel ? ' is-sel' : ''}`}
        disabled={disabled}
        aria-label={fmtFull(k)}
        aria-pressed={sel}
        onClick={() => onPick(k)}
      >
        {inBand && <span className={`band${capS ? ' s' : ''}${capE ? ' e' : ''}`} />}
        {sel && <span className="sel" />}
        <span className="n">{d}</span>
      </button>,
    )
  }
  return (
    <div className="mcal">
      <div className="mcal-head">
        <button type="button" className="press" aria-label="Previous month" onClick={() => onMonth(addMonths(first, -1))}>
          <Icon name="left" size={18} stroke={1.8} />
        </button>
        <h2>{fmtMonthYear(first)}</h2>
        <button type="button" className="press" aria-label="Next month" onClick={() => onMonth(addMonths(first, 1))}>
          <Icon name="right" size={18} stroke={1.8} />
        </button>
      </div>
      <div className="mcal-wd" aria-hidden="true">
        {WEEKDAY_INITIAL.map((l, i) => <span key={i}>{l}</span>)}
      </div>
      <div className="mcal-grid">{cells}</div>
    </div>
  )
}

