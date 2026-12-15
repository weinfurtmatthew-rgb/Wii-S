import { useApp } from '../lib/ctx'
import { diffDays, fmtLong, fmtShort } from '../lib/date'
import { challengeLength, dayInfo, dayNumber, daysToGo, phaseOf, scheduledOn, tally } from '../lib/schedule'
import { displayValue, fmtDelta, fmtNum, round1 } from '../lib/weight'
import { DayStrip } from '../components/DayStrip'
import { HabitRow } from '../components/HabitRow'
import { Icon } from '../components/Icon'
import { IconButton } from '../components/Controls'

export function Today() {
  const { data, today, openSheet, startNewChallenge } = useApp()
  const c = data.challenge!
  const phase = phaseOf(c, today)
  const L = challengeLength(c)
  const info = dayInfo(today, today, c, data)
  const complete = phase === 'active' && info.status === 'complete'
  const unit = data.settings.unit

  let hero: React.ReactNode
  let metaLeft: React.ReactNode
  let metaRight: string = `Ends ${fmtShort(c.endDate)}`

  if (phase === 'before') {
    const n = diffDays(today, c.startDate)
    hero = (
      <div className="hero-row">
        <span className="hero-num">{n}</span>
        <span className="hero-label">{n === 1 ? 'day to start' : 'days to start'}</span>
      </div>
    )
    metaLeft = <span>Day 1 is {fmtShort(c.startDate)}</span>
  } else if (phase === 'finished') {
    const t = tally(c, today, data)
    hero = (
      <div className="hero-row">
        <span className="hero-num">{t.complete}</span>
        <span className="hero-label">of {L} days complete</span>
      </div>
    )
    metaLeft = <span>Finished</span>
    metaRight = `Ended ${fmtShort(c.endDate)}`
  } else {
    const left = daysToGo(c, today)
    hero =
      left === 0 ? (
        <p className="hero-final">Final day</p>
      ) : (
        <div className="hero-row">
          <span className="hero-num">{left}</span>
          <span className="hero-label">{left === 1 ? 'day to go' : 'days to go'}</span>
        </div>
      )
    metaLeft = complete ? (
      <span className="done-msg"><Icon name="check" size={16} stroke={2.2} />Day {dayNumber(c, today)} complete</span>
    ) : (
      <span>Day {dayNumber(c, today)} of {L}</span>
    )
  }

  return (
    <main className="screen has-tabs">
      <header className="header">
        <p className="sub">{fmtLong(today)}</p>
        <a className="icon-btn press" style={{ marginRight: -11 }} href="#/settings" aria-label="Settings"><Icon name="sliders" /></a>
      </header>
      {hero}
      <div className="meta-row">
        {metaLeft}
        <span>{metaRight}</span>
      </div>
      <DayStrip challenge={c} today={today} data={data} />

      {phase === 'finished' ? <Finished /> : phase === 'before' ? (
        <section className="card" aria-label="Habits">
          <div className="card-head">
            <h2>Starts {fmtShort(c.startDate)}</h2>
            <div className="right">
              <IconButton label="Add habit" onClick={() => openSheet({ kind: 'habit', habitId: null })}><Icon name="plus" size={16} stroke={1.8} /></IconButton>
            </div>
          </div>
          {scheduledOn(data.habits, c.startDate, c).map((s) => (
            <HabitRow key={s.habit.id} s={s} date={c.startDate} plain />
          ))}
        </section>
      ) : (
        <section className="card" aria-label="Today's habits">
          <div className="card-head">
            <h2>Today</h2>
            <div className="right">
              <span className="count">{info.done} of {info.total} done</span>
              <IconButton label="Add habit" onClick={() => openSheet({ kind: 'habit', habitId: null })}><Icon name="plus" size={16} stroke={1.8} /></IconButton>
            </div>
          </div>
          {info.counting.map((s) => <HabitRow key={s.habit.id} s={s} date={today} />)}
          {info.optional.length > 0 && (
            <>
              <p className="opt-label">Optional</p>
              {info.optional.map((s) => <HabitRow key={s.habit.id} s={s} date={today} />)}
            </>
          )}
        </section>
      )}
    </main>
  )

  function Finished() {
    const t = tally(c, today, data)
    const inChallenge = data.weighIns.filter((w) => w.date >= c.startDate && w.date <= c.endDate)
    const first = inChallenge[0]
    const last = inChallenge[inChallenge.length - 1]
    const a = first ? round1(displayValue(first, unit)) : null
    const b = last ? round1(displayValue(last, unit)) : null
    return (
      <>
        <section className="summary-card" aria-label="Summary">
          <div className="row"><span>Complete</span><span className="tab">{t.complete}</span></div>
          <div className="row"><span>Missed</span><span className="tab">{t.missed}</span></div>
          {a !== null && b !== null && (
            <>
              <div className="row"><span>First weigh-in</span><span className="tab">{fmtNum(a)} {unit}</span></div>
              <div className="row"><span>Last weigh-in</span><span className="tab">{fmtNum(b)} {unit}</span></div>
              {inChallenge.length > 1 && (
                <div className="row"><span>Change</span><span className="tab">{fmtDelta(b - a)} {unit}</span></div>
              )}
            </>
          )}
        </section>
        <button type="button" className="btn-primary mt20" onClick={startNewChallenge}>Start a new challenge</button>
      </>
    )
  }
}
