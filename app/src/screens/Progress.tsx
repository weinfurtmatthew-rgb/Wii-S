import { useState } from 'react'
import { useApp } from '../lib/ctx'
import { fmtShort } from '../lib/date'
import { displayValue, fmtDelta, fmtNum, type ProgressRange, progressModel, round1 } from '../lib/weight'
import { Segmented } from '../components/Controls'
import { WeightChart } from '../components/WeightChart'

export function Progress() {
  const { data, today, openSheet } = useApp()
  const c = data.challenge!
  const unit = data.settings.unit
  const [range, setRange] = useState<ProgressRange>('all')
  const m = progressModel(data.weighIns, unit, c.startDate, today, range)
  const base = data.weighIns.filter((w) => w.date >= c.startDate && w.date <= today)
  const recent = [...base].reverse().map((w, i, arr) => {
    const prev = arr[i + 1]
    return {
      w,
      value: round1(displayValue(w, unit)),
      delta: prev ? fmtDelta(round1(displayValue(w, unit)) - round1(displayValue(prev, unit))) : '',
    }
  })

  if (!base.length) {
    return (
      <main className="screen has-tabs">
        <header className="header">
          <h1 className="title-34">Progress</h1>
          <span className="sub">Morning weight</span>
        </header>
        <p className="empty-note">No weigh-ins yet</p>
        <button type="button" className="btn-primary" onClick={() => openSheet({ kind: 'weighIn', date: today })}>Add today's weight</button>
      </main>
    )
  }

  return (
    <main className="screen has-tabs">
      <header className="header">
        <h1 className="title-34">Progress</h1>
        <span className="sub">Morning weight</span>
      </header>
      <div className="pr-top">
        <div className="pr-val">
          <span className="n">{fmtNum(m.current!)}</span>
          <span className="u">{unit}</span>
        </div>
        <Segmented className="range" label="Range" value={range} onChange={setRange} options={[{ value: '7', label: '7 days' }, { value: 'all', label: 'All' }]} />
      </div>
      <p className="pr-change">{m.changeText}</p>
      <WeightChart model={m} unit={unit} />
      <div className="chart-legend" aria-hidden="true">
        <span><i style={{ display: 'block', width: 6, height: 6, borderRadius: 3, background: 'var(--color-latte-light)' }} />Daily weigh-in</span>
        <span><i style={{ display: 'block', width: 16, height: 2, borderRadius: 1, background: 'var(--color-espresso)' }} />7-day average</span>
      </div>
      <div className="stat-card">
        <div><p className="k">Start</p><p className="v">{fmtNum(m.start!)}</p></div>
        <div><p className="k">Lowest</p><p className="v">{fmtNum(m.lowest!)}</p></div>
        <div><p className="k">7-day avg</p><p className="v">{m.avgNow === null ? '—' : fmtNum(m.avgNow)}</p></div>
      </div>
      <h2 className="h22">Recent</h2>
      <div>
        {recent.map((r) => (
          <button key={r.w.date} type="button" className="recent press" onClick={() => openSheet({ kind: 'weighIn', date: r.w.date })} aria-label={`${fmtShort(r.w.date)}, ${fmtNum(r.value)} ${unit}${r.delta ? `, change ${r.delta}` : ''}. Edit`}>
            <span>{fmtShort(r.w.date)}</span>
            <span className="tab">{fmtNum(r.value)} {unit}</span>
            <span className="d">{r.delta}</span>
          </button>
        ))}
      </div>
    </main>
  )
}
