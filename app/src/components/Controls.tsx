import type { ReactNode } from 'react'
import { Icon } from './Icon'

export function Switch({ checked, onChange, labelledBy, label }: { checked: boolean; onChange: (v: boolean) => void; labelledBy?: string; label?: string }) {
  return (
    <button type="button" role="switch" aria-checked={checked} aria-labelledby={labelledBy} aria-label={label} className="switch" onClick={() => onChange(!checked)}>
      <i />
    </button>
  )
}

export function Segmented<T extends string>({ value, options, onChange, label, full, className }: { className?: string; value: T; options: { value: T; label: string }[]; onChange: (v: T) => void; label: string; full?: boolean }) {
  return (
    <div role="group" aria-label={label} className={`seg${full ? ' full' : ''}${className ? ` ${className}` : ''}`}>
      {options.map((o) => (
        <button key={o.value} type="button" aria-pressed={value === o.value} onClick={() => onChange(o.value)}>
          {o.label}
        </button>
      ))}
    </div>
  )
}

export function Check({ done }: { done: boolean }) {
  return done ? (
    <span className="box on"><Icon name="check" size={16} stroke={2.4} /></span>
  ) : (
    <span className="box" />
  )
}

/** 26px ring: oat track, matcha arc from 12 o'clock. */
export function CountRing({ count, target }: { count: number; target: number }) {
  const len = 72.26
  return (
    <svg className="ring" width="26" height="26" viewBox="0 0 26 26" aria-hidden="true">
      <circle cx="13" cy="13" r="11.5" fill="none" stroke="var(--color-oat)" strokeWidth="2.5" />
      <circle className="arc" cx="13" cy="13" r="11.5" fill="none" stroke="var(--color-matcha)" strokeWidth="2.5" strokeLinecap="round" strokeDasharray={`${(len * Math.min(count, target)) / target} 100`} transform="rotate(-90 13 13)" />
    </svg>
  )
}

export function IconButton({ label, onClick, children, dark, href }: { label: string; onClick?: () => void; children: ReactNode; dark?: boolean; href?: string }) {
  const inner = <span className={`disc${dark ? ' dark' : ''}`}>{children}</span>
  return href ? (
    <a className="icon-btn press" href={href} aria-label={label}>{inner}</a>
  ) : (
    <button type="button" className="icon-btn press" aria-label={label} onClick={onClick}>{inner}</button>
  )
}
