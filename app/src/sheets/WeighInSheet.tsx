import { useState } from 'react'
import { saveWeighIn, updateSettings } from '../lib/actions'
import { useApp } from '../lib/ctx'
import { fmtLong } from '../lib/date'
import type { DateKey } from '../lib/types'
import { changeSince, displayValue, fmtNum, inRange, previousWeighIn, round1 } from '../lib/weight'
import { Icon } from '../components/Icon'
import { Ruler } from '../components/Ruler'
import { Sheet } from '../components/Sheet'
import { useSheet } from '../components/sheetCtx'

const DEFAULT_CENTER = { lb: 150, kg: 68 }

export function WeighInSheet({ date, onClosed }: { date: DateKey; onClosed: () => void }) {
  const { data, today } = useApp()
  const w = data.weighMap.get(date)
  const dismissIfFirst = () => {
    if (date === today && !w) void updateSettings({ weighInDismissedOn: today })
  }
  return (
    <Sheet label="Morning weigh-in" height={500} onClosed={onClosed} onDismiss={dismissIfFirst}>
      <Body date={date} />
    </Sheet>
  )
}

function Body({ date }: { date: DateKey }) {
  const { data, today } = useApp()
  const { close } = useSheet()
  const unit = data.settings.unit
  const existing = data.weighMap.get(date)
  const prev = previousWeighIn(data.weighIns, date)
  const seed = existing ?? prev ?? data.weighIns[data.weighIns.length - 1]
  const [text, setText] = useState(seed ? fmtNum(displayValue(seed, unit)) : '')

  const parsed = text.trim() === '' ? null : Number(text)
  const value = parsed !== null && Number.isFinite(parsed) ? parsed : null
  const valid = value !== null && inRange(value, unit)
  const center = value ?? DEFAULT_CENTER[unit]
  const [lo, hi] = unit === 'lb' ? [50, 700] : [23, 318]
  const set = (v: number) => setText(fmtNum(Math.min(hi, Math.max(lo, v))))
  const step = (d: number) => set(round1(center + d))

  const prevShown = prev ? displayValue(prev, unit) : null
  const change = valid && prevShown !== null && prev ? changeSince(round1(value) - prevShown, unit, prev.date, date) : ''
  const word = unit === 'lb' ? 'pound' : 'kilogram'
  const isToday = date === today

  return (
    <>
      <p className="sheet-date">{fmtLong(date)}</p>
      <h1 className="sheet-title">Morning weigh-in</h1>
      <div className="wi-row">
        <button type="button" className="wi-btn press" aria-label={`Decrease by 0.1 ${word}`} onClick={() => step(-0.1)}>
          <Icon name="minus" size={20} stroke={1.8} />
        </button>
        <div className="wi-val">
          <label className="vh" htmlFor="wi-input">Weight in {word}s</label>
          <input
            id="wi-input"
            className="wi-input"
            type="text"
            inputMode="decimal"
            autoComplete="off"
            autoFocus={!seed}
            maxLength={6}
            value={text}
            placeholder="0.0"
            onChange={(e) => setText(e.target.value.replace(',', '.').replace(/[^0-9.]/g, '').replace(/(\..*)\./g, '$1'))}
            onBlur={() => valid && setText(fmtNum(value))}
          />
          <span className="wi-unit">{unit}</span>
        </div>
        <button type="button" className="wi-btn press" aria-label={`Increase by 0.1 ${word}`} onClick={() => step(0.1)}>
          <Icon name="plus" size={20} stroke={1.8} />
        </button>
      </div>
      <Ruler value={round1(center)} onChange={set} />
      <p className="wi-change" aria-live="polite">{change}</p>
      <div className="flex1" />
      <button
        type="button"
        className="btn-primary"
        disabled={!valid}
        onClick={async () => {
          if (!valid) return
          await saveWeighIn(date, value, unit)
          close()
        }}
      >
        Save
      </button>
      <button
        type="button"
        className="btn-text press"
        style={{ alignSelf: 'center', marginTop: 6 }}
        onClick={async () => {
          if (isToday && !existing) await updateSettings({ weighInDismissedOn: today })
          close()
        }}
      >
        {isToday && !existing ? 'Skip today' : 'Cancel'}
      </button>
    </>
  )
}
