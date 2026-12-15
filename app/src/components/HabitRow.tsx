import { setCheck, setCount } from '../lib/actions'
import { useApp } from '../lib/ctx'
import { entryKey, isDone, type Scheduled, todayTag } from '../lib/schedule'
import type { DateKey } from '../lib/types'
import { displayValue, fmtNum } from '../lib/weight'
import { Check, CountRing } from './Controls'
import { Icon } from './Icon'

interface Props {
  s: Scheduled
  date: DateKey
  variant?: 'card' | 'sheet'
  /** Rows without a checkbox, used before the challenge starts. */
  plain?: boolean
}

/** One habit on one day: check, count (ring + stepper) or weigh-in. Shared by Today and Day detail. */
export function HabitRow({ s, date, variant = 'card', plain }: Props) {
  const { data, openSheet } = useApp()
  const { habit, version } = s
  const done = isDone(s, date, data.entries, data.weighMap)
  const cls = `habit${variant === 'sheet' ? ' in-sheet' : ''}${done ? ' is-done' : ''}`
  const tag = variant === 'card' ? todayTag(version) : ''

  if (plain) {
    return (
      <div className="habit">
        <span className="name">{version.name}</span>
        {tag && <span className="tag">{tag}</span>}
      </div>
    )
  }

  if (version.kind === 'count') {
    const target = version.target ?? 1
    const noun = version.unit === 'cups' ? 'a cup' : 'one'
    const count = data.entries.get(entryKey(habit.id, date))?.count ?? 0
    return (
      <div className={`${cls} count`}>
        {done ? <Check done /> : <CountRing count={count} target={target} />}
        <span className="name">{version.name}</span>
        {tag && <span className="tag">{tag}</span>}
        <div className="stepper">
          <button type="button" className="minus press" aria-label={`Remove ${noun}`} disabled={count <= 0} onClick={() => setCount(habit.id, date, Math.max(0, count - 1))}>
            <Icon name="minus" size={18} stroke={1.8} />
          </button>
          <span className="val">{count}/{target}</span>
          <button type="button" className="plus press" aria-label={`Add ${noun}`} disabled={count >= target} onClick={() => setCount(habit.id, date, Math.min(target, count + 1))}>
            <span className="disc"><Icon name="plus" size={16} stroke={1.8} /></span>
          </button>
        </div>
      </div>
    )
  }

  const w = data.weighMap.get(date)
  const onClick =
    version.kind === 'weighIn'
      ? () => openSheet({ kind: 'weighIn', date })
      : () => setCheck(habit.id, date, !done)

  return (
    <button type="button" className={`${cls} press`} aria-pressed={done} onClick={onClick}>
      <Check done={done} />
      <span className="name">{version.name}</span>
      {version.kind === 'weighIn' && w && (
        <span className="meta">{fmtNum(displayValue(w, data.settings.unit))} {data.settings.unit}</span>
      )}
      {tag && <span className="tag">{tag}</span>}
    </button>
  )
}
