import { useMemo, useState } from 'react'
import { addHabit, deleteHabit, editHabit } from '../lib/actions'
import { useApp } from '../lib/ctx'
import { addDays, fmtShort, WEEKDAY_INITIAL, WEEKDAY_LONG, weekday } from '../lib/date'
import { currentVersion, type HabitDef, matchesRecurrence } from '../lib/schedule'
import type { Recurrence } from '../lib/types'
import { Segmented, Switch } from '../components/Controls'
import { Icon } from '../components/Icon'
import { Sheet } from '../components/Sheet'
import { useSheet } from '../components/sheetCtx'

type RepeatType = Recurrence['type']
const REPEATS: { value: RepeatType; label: string }[] = [
  { value: 'once', label: 'Once' },
  { value: 'daily', label: 'Daily' },
  { value: 'weekly', label: 'Weekly' },
  { value: 'weekdays', label: 'Specific days' },
  { value: 'interval', label: 'Every few days' },
]

export function HabitSheet({ habitId, onClosed }: { habitId: string | null; onClosed: () => void }) {
  return (
    <Sheet label={habitId ? 'Edit habit' : 'New habit'} height={650} onClosed={onClosed}>
      <Body habitId={habitId} />
    </Sheet>
  )
}

function Body({ habitId }: { habitId: string | null }) {
  const { data, today, openSheet } = useApp()
  const { close } = useSheet()
  const habit = habitId ? data.habits.find((h) => h.id === habitId) : undefined
  const cur = habit ? currentVersion(habit) : undefined
  const challenge = data.challenge
  const from = challenge && today < challenge.startDate ? challenge.startDate : today

  const [name, setName] = useState(cur?.name ?? '')
  const [kind, setKind] = useState<'check' | 'count'>(cur?.kind === 'count' ? 'count' : 'check')
  const [target, setTarget] = useState(cur?.target ?? 8)
  const r = cur?.recurrence
  const [rep, setRep] = useState<RepeatType>(r?.type ?? 'daily')
  const [onceDate, setOnceDate] = useState(r?.type === 'once' ? r.date : from)
  const [wkOne, setWkOne] = useState(r?.type === 'weekly' ? r.weekday : weekday(from))
  const [wkMulti, setWkMulti] = useState<number[]>(r?.type === 'weekdays' ? r.weekdays : [])
  const [every, setEvery] = useState(r?.type === 'interval' ? r.every : 3)
  const [counts, setCounts] = useState(cur?.countsTowardDay ?? true)
  const isWeigh = cur?.kind === 'weighIn'

  const recurrence: Recurrence = useMemo(() => {
    switch (rep) {
      case 'once': return { type: 'once', date: onceDate }
      case 'daily': return { type: 'daily' }
      case 'weekly': return { type: 'weekly', weekday: wkOne }
      case 'weekdays': return { type: 'weekdays', weekdays: [...wkMulti].sort((a, b) => a - b) }
      case 'interval': {
        // Keep the phase when only other fields changed; otherwise start from the first day.
        const keep = r?.type === 'interval' && r.every === every ? r.anchor : from
        return { type: 'interval', every, anchor: keep }
      }
    }
  }, [rep, onceDate, wkOne, wkMulti, every, r, from])

  const needsDays = rep === 'weekdays' && wkMulti.length === 0
  const canSave = name.trim().length > 0 && !needsDays

  let preview = ''
  if (needsDays) preview = 'Pick at least one day'
  else {
    let first: string | null = null
    for (let i = 0; i < 400 && !first; i++) {
      const d = addDays(from, i)
      if (matchesRecurrence(recurrence, d)) first = d
    }
    if (rep === 'once') first = onceDate
    if (first) {
      preview = `First: ${first === today ? 'today, ' : ''}${fmtShort(first)}`
      if (rep === 'weekly') preview += `, then every ${WEEKDAY_LONG[wkOne]}`
      if (rep === 'interval') preview += `, then every ${every} days`
    }
  }

  const save = async () => {
    if (!canSave) return
    const def: HabitDef = isWeigh
      ? { ...cur!, name: name.trim(), countsTowardDay: counts }
      : {
          name: name.trim(),
          kind,
          target: kind === 'count' ? target : null,
          unit: kind === 'count' ? (cur?.unit ?? null) : null,
          recurrence,
          countsTowardDay: counts,
        }
    const { from: _f, ...rest } = def as HabitDef & { from?: string }
    void _f
    if (habitId) await editHabit(habitId, rest, today)
    else await addHabit(rest, today, challenge)
    close()
  }

  const toggleDay = (i: number) =>
    setWkMulti((xs) => (xs.includes(i) ? xs.filter((x) => x !== i) : [...xs, i]))

  return (
    <>
      <div className="sh-head">
        <button type="button" className="l press" onClick={close}>Cancel</button>
        <h1>{habit ? 'Edit habit' : 'New habit'}</h1>
        <button type="button" className="r press" disabled={!canSave} onClick={save}>{habit ? 'Save' : 'Add'}</button>
      </div>

      <label className="lbl first" htmlFor="habit-name">Name</label>
      <input
        id="habit-name"
        className="field"
        type="text"
        autoCapitalize="sentences"
        autoComplete="off"
        maxLength={60}
        value={name}
        onChange={(e) => setName(e.target.value)}
      />

      {!isWeigh && (
        <>
          <p className="lbl">Track as</p>
          <Segmented full label="Track as" value={kind} onChange={setKind} options={[{ value: 'check', label: 'Check off' }, { value: 'count', label: 'Count' }]} />
          {kind === 'count' && (
            <div className="fieldrow sub-ctl">
              <span>Target per day</span>
              <span className="ctl">
                <button type="button" aria-label="Lower target" disabled={target <= 1} onClick={() => setTarget((t) => Math.max(1, t - 1))}><Icon name="minus" size={18} stroke={1.8} /></button>
                <span className="v">{target}</span>
                <button type="button" aria-label="Raise target" disabled={target >= 40} onClick={() => setTarget((t) => Math.min(40, t + 1))}><Icon name="plus" size={18} stroke={1.8} /></button>
              </span>
            </div>
          )}

          <p className="lbl">Repeat</p>
          <div className="chips" role="group" aria-label="Repeat">
            {REPEATS.map((o) => (
              <button key={o.value} type="button" className="chip press" aria-pressed={rep === o.value} onClick={() => setRep(o.value)}>{o.label}</button>
            ))}
          </div>
          <div className="sub-ctl">
            {rep === 'once' && (
              <button
                type="button"
                className="fieldrow btn press"
                onClick={() => openSheet({ kind: 'datePicker', title: 'Date', value: onceDate, min: from, onSave: setOnceDate })}
              >
                <span className="grow">Date</span>
                <span className="val">{fmtShort(onceDate)}</span>
                <span className="val"><Icon name="right" size={16} stroke={1.8} /></span>
              </button>
            )}
            {rep === 'daily' && (
              <p className="fieldrow" style={{ paddingRight: 14 }}>
                {challenge ? `Every day until ${fmtShort(challenge.endDate)}` : 'Every day'}
              </p>
            )}
            {(rep === 'weekly' || rep === 'weekdays') && (
              <div className="wk" role="group" aria-label="Days of the week">
                {WEEKDAY_INITIAL.map((l, i) => (
                  <button
                    key={i}
                    type="button"
                    className="press"
                    aria-label={WEEKDAY_LONG[i]}
                    aria-pressed={rep === 'weekly' ? wkOne === i : wkMulti.includes(i)}
                    onClick={() => (rep === 'weekly' ? setWkOne(i) : toggleDay(i))}
                  >
                    {l}
                  </button>
                ))}
              </div>
            )}
            {rep === 'interval' && (
              <div className="fieldrow">
                <span>Every</span>
                <span className="ctl">
                  <button type="button" aria-label="Fewer days" disabled={every <= 2} onClick={() => setEvery((e) => Math.max(2, e - 1))}><Icon name="minus" size={18} stroke={1.8} /></button>
                  <span className="v" style={{ minWidth: 64 }}>{every} days</span>
                  <button type="button" aria-label="More days" disabled={every >= 30} onClick={() => setEvery((e) => Math.min(30, e + 1))}><Icon name="plus" size={18} stroke={1.8} /></button>
                </span>
              </div>
            )}
          </div>
        </>
      )}

      <div className="divider-row">
        <span id="counts-label">Counts toward a complete day</span>
        <Switch checked={counts} onChange={setCounts} labelledBy="counts-label" />
      </div>
      {!isWeigh && <p className="first-line" aria-live="polite">{preview}</p>}

      {habit && (
        <button
          type="button"
          className="danger-btn press"
          onClick={() =>
            openSheet({
              kind: 'confirm',
              title: 'Delete habit?',
              text: `${cur!.name} is removed from today on. Past days keep it.`,
              confirmLabel: 'Delete habit',
              onConfirm: async () => {
                await deleteHabit(habit.id, today)
                close()
              },
            })
          }
        >
          Delete habit
        </button>
      )}
      {/* spacer so the last control clears the keyboard */}
      <div style={{ minHeight: 16, flex: 'none' }} />
    </>
  )
}

