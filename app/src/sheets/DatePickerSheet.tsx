import { useState } from 'react'
import { MonthCalendar } from '../components/MonthCalendar'
import { Sheet } from '../components/Sheet'
import { useSheet } from '../components/sheetCtx'
import type { DateKey } from '../lib/types'
import { fmtFull } from '../lib/date'

interface Props {
  title: string
  value: DateKey
  min?: DateKey
  onSave: (d: DateKey) => void
  onClosed: () => void
}

export function DatePickerSheet({ title, value, min, onSave, onClosed }: Props) {
  return (
    <Sheet label={title} height={540} onClosed={onClosed}>
      <Body {...{ title, value, min, onSave }} />
    </Sheet>
  )
}

function Body({ title, value, min, onSave }: Omit<Props, 'onClosed'>) {
  const { close } = useSheet()
  const [sel, setSel] = useState(value)
  const [month, setMonth] = useState(value)
  return (
    <>
      <div className="sh-head">
        <button type="button" className="l press" onClick={close}>Cancel</button>
        <h1>{title}</h1>
        <button type="button" className="r press" onClick={() => { onSave(sel); close() }}>Save</button>
      </div>
      <p className="sheet-date" style={{ margin: '10px 0 6px' }}>{fmtFull(sel)}</p>
      <MonthCalendar month={month} onMonth={setMonth} selected={sel} disabledBefore={min} onPick={setSel} />
    </>
  )
}
