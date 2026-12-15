import { useApp } from '../lib/ctx'
import { addDays, diffDays, fmtMonthShort, fmtShort, parseKey, weekday } from '../lib/date'
import { challengeLength, dayInfo, dayNumber, daysToGo, phaseOf, tally } from '../lib/schedule'
import type { DateKey } from '../lib/types'

export function Calendar() {
  const { data, today, openSheet, go } = useApp()
  const c = data.challenge!
  const phase = phaseOf(c, today)
  const L = challengeLength(c)
  const t = tally(c, today, data)

  const gridStart = addDays(c.startDate, -weekday(c.startDate))
  const gridEnd = addDays(c.endDate, 6 - weekday(c.endDate))
  const rows: DateKey[][] = []
  for (let d = gridStart, r = 0; d <= gridEnd; d = addDays(d, 7), r++) {
    rows.push(Array.from({ length: 7 }, (_, i) => addDays(d, i)))
  }

  const status = (d: DateKey) => dayInfo(d, today, c, data).status
  const isComplete = (d: DateKey | undefined) => !!d && status(d) === 'complete'

  const sub = phase === 'active' ? `Day ${dayNumber(c, today)} of ${L}` : phase === 'before' ? `Starts ${fmtShort(c.startDate)}` : 'Finished'
  const left = phase === 'before' ? diffDays(today, c.startDate) : Math.max(0, daysToGo(c, today))
  const leftLabel = phase === 'before' ? 'days to start' : 'days left'

  return (
    <main className="screen has-tabs">
      <header className="header">
        <h1 className="title-34">Calendar</h1>
        <span className="sub">{sub}</span>
      </header>
      <div className="cal-hero">
        <div className="lhs">
          <span className="num">{left}</span>
          <span className="lab">{leftLabel}</span>
        </div>
        <div className="stats">
          <span><i className="dot matcha" />{t.complete} complete</span>
          <span style={{ color: 'var(--color-latte)' }}><i className="dot oat" />{t.missed} missed</span>
        </div>
      </div>
      <div className="cal-grid cal-wd" aria-hidden="true">
        <span />
        {['S', 'M', 'T', 'W', 'T', 'F', 'S'].map((l, i) => <span key={i}>{l}</span>)}
      </div>
      <div className="cal-rows">
        {rows.map((row, ri) => {
          // month name on the first row and on each row that holds the 1st of a month
          const firstOfMonth = row.find((d) => parseKey(d).d === 1 && d >= c.startDate && d <= c.endDate)
          const label = ri === 0 ? fmtMonthShort(row.find((d) => d >= c.startDate) ?? row[0]) : firstOfMonth ? fmtMonthShort(firstOfMonth) : ''
          return (
            <div key={row[0]} className="cal-grid">
              <span className="cal-month">{label}</span>
              {row.map((d, i) => {
                if (d < c.startDate || d > c.endDate) return <span key={d} />
                const st = status(d)
                const n = parseKey(d).d
                const label = `${fmtShort(d)}, ${st === 'progress' ? 'in progress' : st}`
                if (st === 'complete') {
                  const prevC = i > 0 && isComplete(row[i - 1]) && row[i - 1] >= c.startDate
                  const nextC = i < 6 && isComplete(row[i + 1]) && row[i + 1] <= c.endDate
                  const act = d === today ? () => go('/today') : () => openSheet({ kind: 'day', date: d })
                  return (
                    <button key={d} type="button" className="cal-cell complete press" aria-label={label} onClick={act}>
                      <span className={`band${prevC ? '' : ' s'}${nextC ? '' : ' e'}`} />
                      <span className="n">{n}</span>
                    </button>
                  )
                }
                if (st === 'missed')
                  return (
                    <button key={d} type="button" className="cal-cell press" aria-label={label} onClick={() => openSheet({ kind: 'day', date: d })}>
                      <span className="circ missed">{n}</span>
                    </button>
                  )
                if (st === 'progress')
                  return (
                    <button key={d} type="button" className="cal-cell press" aria-label={label} onClick={() => go('/today')}>
                      <span className="circ today">{n}</span>
                    </button>
                  )
                if (d === c.endDate)
                  return (
                    <span key={d} className="cal-cell" aria-label={`${fmtShort(d)}, end date`}>
                      <span className="circ end">{n}</span>
                    </span>
                  )
                return <span key={d} className="cal-cell upcoming" aria-label={`${fmtShort(d)}, upcoming`}>{n}</span>
              })}
            </div>
          )
        })}
      </div>
      <div className="legend" aria-hidden="true">
        <span><i className="c" />Complete</span>
        <span><i className="m" />Missed</span>
        <span><i className="t" />Today</span>
        <span><i className="e" />End</span>
      </div>
    </main>
  )
}
