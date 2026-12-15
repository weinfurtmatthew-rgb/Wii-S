import type { ReactNode } from 'react'

const P: Record<string, ReactNode> = {
  sun: (<><circle cx="12" cy="12" r="4" /><path d="M12 2.5v2.2M12 19.3v2.2M2.5 12h2.2M19.3 12h2.2M5.3 5.3l1.6 1.6M17.1 17.1l1.6 1.6M5.3 18.7l1.6-1.6M17.1 6.9l1.6-1.6" /></>),
  calendar: (<><rect x="3.5" y="5" width="17" height="15.5" rx="3" /><path d="M3.5 10h17M8.5 3v4M15.5 3v4" /></>),
  progress: (<><path d="M3.5 16l5-5.5 4 3.5 8-8.5" /><path d="M3.5 20.5h17" /></>),
  sliders: (<><path d="M4 7h9.5M18.5 7H20M4 17h3.5M12.5 17H20" /><circle cx="16" cy="7" r="2.5" /><circle cx="10" cy="17" r="2.5" /></>),
  plus: <path d="M12 5v14M5 12h14" />,
  minus: <path d="M5 12h14" />,
  check: <path d="M5 12.5l4.5 4.5L19 7.5" />,
  left: <path d="M15 5l-7 7 7 7" />,
  right: <path d="M9 5l7 7-7 7" />,
  close: <path d="M6 6l12 12M18 6L6 18" />,
  drag: <path d="M5 8.5h14M5 15.5h14" />,
  share: (<><path d="M12 3.5v11M8 7.5l4-4 4 4" /><path d="M6.5 11H6a1.5 1.5 0 0 0-1.5 1.5v6A1.5 1.5 0 0 0 6 20h12a1.5 1.5 0 0 0 1.5-1.5v-6A1.5 1.5 0 0 0 18 11h-.5" /></>),
  addHome: (<><rect x="4" y="4" width="16" height="16" rx="4" /><path d="M12 8.5v7M8.5 12h7" /></>),
  toggle: (<><rect x="2.5" y="7.5" width="19" height="9" rx="4.5" /><circle cx="16.5" cy="12" r="2" /></>),
}

interface Props {
  name: keyof typeof P
  size?: number
  stroke?: number
}

/** Inline SVG icon: 24 box, currentColor, round caps and joins. */
export function Icon({ name, size = 22, stroke = 1.6 }: Props) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={stroke} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      {P[name]}
    </svg>
  )
}
