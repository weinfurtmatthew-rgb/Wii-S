import { useRef } from 'react'
import { fmtNum, round1 } from '../lib/weight'

/** ±1.5 around the value in 0.1 steps. Dragging is a nice extra; stepper and typing are the main inputs. */
export function Ruler({ value, onChange }: { value: number; onChange: (v: number) => void }) {
  const ticks = []
  for (let i = -15; i <= 15; i++) {
    const v = round1(value + i / 10)
    const tenths = Math.round(v * 10)
    const whole = tenths % 10 === 0
    const half = tenths % 5 === 0
    ticks.push(
      <i key={i} style={{ height: whole ? 22 : half ? 15 : 9, background: whole ? 'var(--color-latte-light)' : half ? 'var(--color-disabled)' : 'var(--color-tick)' }}>
        {whole && <b>{fmtNum(v).replace(/\.0$/, '')}</b>}
      </i>,
    )
  }
  const drag = useRef<{ x: number; base: number; w: number } | null>(null)
  return (
    <div
      className="ruler"
      aria-hidden="true"
      onPointerDown={(e) => {
        drag.current = { x: e.clientX, base: value, w: e.currentTarget.clientWidth }
        e.currentTarget.setPointerCapture(e.pointerId)
      }}
      onPointerMove={(e) => {
        const d = drag.current
        if (!d) return
        const tenthsMoved = Math.round(((d.x - e.clientX) / d.w) * 30)
        onChange(round1(d.base + tenthsMoved / 10))
      }}
      onPointerUp={() => (drag.current = null)}
      onPointerCancel={() => (drag.current = null)}
    >
      <div className="ticks">{ticks}</div>
      <span className="needle" />
    </div>
  )
}
