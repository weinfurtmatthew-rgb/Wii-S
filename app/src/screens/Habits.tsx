import { useRef, useState } from 'react'
import { reorderHabits } from '../lib/actions'
import { useApp } from '../lib/ctx'
import { activeHabits, currentVersion, scheduleSummary } from '../lib/schedule'
import type { Habit } from '../lib/types'
import { Icon } from '../components/Icon'

const ROW = 45 // 44 + 1px divider

export function Habits() {
  const { data, today, openSheet } = useApp()
  const habits = activeHabits(data.habits, today)
  const isDaily = (h: Habit) => currentVersion(h).recurrence.type === 'daily'
  return (
    <main className="screen push">
      <div className="header">
        <a className="back press" href="#/settings"><Icon name="left" size={22} stroke={1.8} />Settings</a>
        <button type="button" className="icon-btn press" style={{ marginRight: -7 }} aria-label="New habit" onClick={() => openSheet({ kind: 'habit', habitId: null })}>
          <span className="disc dark"><Icon name="plus" size={16} stroke={2} /></span>
        </button>
      </div>
      <h1 className="title-36">Habits</h1>
      <Group title="Every day" first habits={habits.filter(isDaily)} all={data.habits} />
      {habits.some((h) => !isDaily(h)) && <Group title="Custom" habits={habits.filter((h) => !isDaily(h))} all={data.habits} />}
    </main>
  )
}

function Group({ title, habits, all, first }: { title: string; habits: Habit[]; all: Habit[]; first?: boolean }) {
  const { openSheet } = useApp()
  const [local, setLocal] = useState<Habit[] | null>(null)
  const [drag, setDrag] = useState<{ id: string; dy: number } | null>(null)
  const st = useRef<{ id: string; startY: number; list: Habit[] } | null>(null)
  const list = local ?? habits

  const onDown = (e: React.PointerEvent, h: Habit) => {
    e.currentTarget.setPointerCapture(e.pointerId)
    st.current = { id: h.id, startY: e.clientY, list: [...list] }
    setLocal([...list])
    setDrag({ id: h.id, dy: 0 })
  }
  const onMove = (e: React.PointerEvent) => {
    const s = st.current
    if (!s) return
    const idx = s.list.findIndex((x) => x.id === s.id)
    const dy = e.clientY - s.startY
    const target = Math.max(0, Math.min(s.list.length - 1, idx + Math.round(dy / ROW)))
    if (target !== idx) {
      const [m] = s.list.splice(idx, 1)
      s.list.splice(target, 0, m)
      s.startY += (target - idx) * ROW
      setLocal([...s.list])
    }
    setDrag({ id: s.id, dy: e.clientY - s.startY })
  }
  const onUp = async () => {
    const s = st.current
    st.current = null
    setDrag(null)
    if (!s) return
    // put the group's new order back into its slots in the global order
    const ids = new Set(s.list.map((x) => x.id))
    const queue = [...s.list]
    const full = [...all].sort((a, b) => a.order - b.order).map((h) => (ids.has(h.id) ? queue.shift()!.id : h.id))
    await reorderHabits(full)
    setLocal(null)
  }

  return (
    <>
      <p className={`section-label${first ? ' first' : ''}`}>{title}</p>
      <ul className="group">
        {list.map((h) => {
          const v = currentVersion(h)
          return (
            <li key={h.id} className={`habit-li${drag?.id === h.id ? ' dragging' : ''}`} style={drag?.id === h.id ? { transform: `translateY(${drag.dy}px)` } : undefined}>
              <button type="button" className="nm press" onClick={() => openSheet({ kind: 'habit', habitId: h.id })}>{v.name}</button>
              <span className="sm">{scheduleSummary(v, true)}</span>
              <span
                className="grip"
                role="img"
                aria-label="Drag to reorder"
                onPointerDown={(e) => onDown(e, h)}
                onPointerMove={onMove}
                onPointerUp={onUp}
                onPointerCancel={onUp}
              >
                <Icon name="drag" size={18} />
              </span>
            </li>
          )
        })}
      </ul>
    </>
  )
}
