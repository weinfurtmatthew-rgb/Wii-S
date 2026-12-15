import { useEffect, useRef, useState } from 'react'
import { fmtNum, type ProgressModel } from '../lib/weight'

const H = 200
const PL = 4
const PR = 40
const PT = 12
const PB = 28

export function WeightChart({ model, unit }: { model: ProgressModel; unit: string }) {
  const ref = useRef<HTMLDivElement>(null)
  const [W, setW] = useState(350)
  useEffect(() => {
    const el = ref.current
    if (!el) return
    const ro = new ResizeObserver(() => setW(Math.max(200, Math.round(el.clientWidth))))
    ro.observe(el)
    setW(Math.max(200, Math.round(el.clientWidth)))
    return () => ro.disconnect()
  }, [])

  const { points, avg, yMin, yMax, yTicks, xLabels } = model
  const n = points.length
  const pw = W - PL - PR
  const ph = H - PT - PB
  const X = (i: number) => (n === 1 ? PL + pw / 2 : PL + (i * pw) / (n - 1))
  const Y = (v: number) => PT + ((yMax - v) / (yMax - yMin)) * ph
  const pt = (i: number, v: number) => `${X(i).toFixed(1)} ${Y(v).toFixed(1)}`
  const line = points.map((p, i) => `${i ? 'L' : 'M'}${pt(i, p.value)}`).join('')
  const dots = points.map((p, i) => `M${pt(i, p.value)}h0`).join('')
  const avgLine = n > 1 ? avg.map((p, i) => `${i ? 'L' : 'M'}${pt(i, p.value)}`).join('') : ''
  const grid = yTicks.map((t) => `M${PL} ${Y(t).toFixed(1)}H${W - PR + 4}`).join('')
  const last = points[n - 1]
  const first = points[0]
  const label = n
    ? `Weight chart, ${n} weigh-in${n === 1 ? '' : 's'}, from ${fmtNum(first.value)} to ${fmtNum(last.value)} ${unit}`
    : 'Weight chart, no weigh-ins'

  // x labels sit under their point; thin out if they would collide
  const idx = new Map(points.map((p, i) => [p.date, i]))

  return (
    <div className="chart" ref={ref}>
      <svg width={W} height={H} viewBox={`0 0 ${W} ${H}`} role="img" aria-label={label}>
        <path d={grid} fill="none" stroke="var(--color-hairline)" strokeWidth="1" />
        <path d={line} fill="none" stroke="var(--color-chart-line)" strokeWidth="1.2" strokeLinejoin="round" />
        <path d={dots} fill="none" stroke="var(--color-latte-light)" strokeWidth="5" strokeLinecap="round" />
        <path d={avgLine} fill="none" stroke="var(--color-espresso)" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
        {last && <circle cx={X(n - 1)} cy={Y(last.value)} r="5" fill="var(--color-espresso)" stroke="var(--color-linen)" strokeWidth="2.5" />}
      </svg>
      {yTicks.map((t) => (
        <span key={t} className="tab" style={{ left: W - PR + 10, top: Y(t) - 9 }}>{t}</span>
      ))}
      {xLabels.map((x, k) => {
        const i = idx.get(x.date) ?? 0
        const firstLabel = k === 0
        return (
          <span key={x.date} style={{ top: 180, left: firstLabel ? X(i) - 2 : X(i) - 30, width: 60, textAlign: firstLabel ? 'left' : 'center' }}>
            {x.text}
          </span>
        )
      })}
    </div>
  )
}
