import { addDays } from '../lib/date'
import { challengeLength, dayInfo } from '../lib/schedule'
import type { Challenge, Data, DateKey } from '../lib/types'

export function DayStrip({ challenge, today, data }: { challenge: Challenge; today: DateKey; data: Data }) {
  const n = challengeLength(challenge)
  const ticks = []
  for (let i = 0; i < n; i++) {
    const d = addDays(challenge.startDate, i)
    const { status } = dayInfo(d, today, challenge, data)
    let h = 10
    let c = 'var(--color-tick)'
    if (status === 'complete') {
      h = d === today ? 22 : 14
      c = 'var(--color-matcha)'
    } else if (status === 'missed') {
      h = 6
      c = 'var(--color-latte-light)'
    } else if (status === 'progress') {
      h = 22
      c = 'var(--color-espresso)'
    }
    ticks.push(<i key={d} style={{ height: h, background: c }} />)
  }
  return (
    <div className={`strip${n > 120 ? ' dense' : ''}`} aria-hidden="true">
      {ticks}
    </div>
  )
}
