import { Icon } from './Icon'

const TABS = [
  { route: '/today', label: 'Today', icon: 'sun' },
  { route: '/calendar', label: 'Calendar', icon: 'calendar' },
  { route: '/progress', label: 'Progress', icon: 'progress' },
] as const

export function TabBar({ route }: { route: string }) {
  return (
    <nav className="tabbar" aria-label="Main">
      {TABS.map((t) => (
        <a key={t.route} href={`#${t.route}`} aria-current={route === t.route ? 'page' : undefined}>
          <Icon name={t.icon} />
          {t.label}
        </a>
      ))}
    </nav>
  )
}
