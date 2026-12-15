import { useLiveQuery } from 'dexie-react-hooks'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { TabBar } from './components/TabBar'
import { loadData } from './lib/actions'
import { Ctx, type AppCtx, type SheetSpec } from './lib/ctx'
import { isIOS, isStandalone, useHashRoute, useToday } from './lib/hooks'
import { phaseOf } from './lib/schedule'
import { Calendar } from './screens/Calendar'
import { Habits } from './screens/Habits'
import { Install } from './screens/Install'
import { Progress } from './screens/Progress'
import { Settings } from './screens/Settings'
import { Setup } from './screens/Setup'
import { Today } from './screens/Today'
import { ConfirmSheet } from './sheets/ConfirmSheet'
import { DatePickerSheet } from './sheets/DatePickerSheet'
import { DayDetailSheet } from './sheets/DayDetailSheet'
import { HabitSheet } from './sheets/HabitSheet'
import { WeighInSheet } from './sheets/WeighInSheet'

interface Open { id: number; spec: SheetSpec }
let nextId = 1

/** Lifts sheets above the on-screen keyboard (iOS resizes the visual viewport only). */
function useKeyboardInset() {
  useEffect(() => {
    const vv = window.visualViewport
    if (!vv) return
    const set = () => {
      const kb = Math.max(0, window.innerHeight - vv.height - vv.offsetTop)
      document.documentElement.style.setProperty('--kb', `${kb > 80 ? kb : 0}px`)
    }
    set()
    vv.addEventListener('resize', set)
    vv.addEventListener('scroll', set)
    return () => {
      vv.removeEventListener('resize', set)
      vv.removeEventListener('scroll', set)
    }
  }, [])
}

export default function App() {
  const today = useToday()
  const [route, setRoute] = useHashRoute()
  const data = useLiveQuery(loadData, [])
  const [sheets, setSheets] = useState<Open[]>([])
  const [newChallenge, setNewChallenge] = useState(false)
  useKeyboardInset()

  // Each screen starts at the top (the page itself scrolls).
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [route, newChallenge, data?.challenge?.id])

  const openSheet = useCallback((spec: SheetSpec) => setSheets((s) => [...s, { id: nextId++, spec }]), [])
  const closeSheet = useCallback((id: number) => setSheets((s) => s.filter((x) => x.id !== id)), [])

  // Morning weigh-in: the first time the app is in front on a new day (SPEC §6.7).
  useEffect(() => {
    if (!data || !data.challenge || newChallenge || sheets.length) return
    const { settings, challenge, weighMap } = data
    if (!settings.askWeighIn || phaseOf(challenge, today) !== 'active') return
    if (weighMap.has(today) || settings.weighInDismissedOn === today) return
    // Syncs the UI with the clock and stored data, so setting state here is intended.
    // oxlint-disable-next-line react/set-state-in-effect
    openSheet({ kind: 'weighIn', date: today, auto: true })
  }, [data, today, sheets.length, newChallenge, openSheet])

  const ctx: AppCtx | undefined = useMemo(
    () =>
      data && {
        data,
        today,
        openSheet,
        go: setRoute,
        startNewChallenge: () => {
          setNewChallenge(true)
          location.hash = '/today'
        },
      },
    [data, today, openSheet, setRoute],
  )

  const devScreen = import.meta.env.DEV ? new URLSearchParams(location.search).get('screen') : null
  if (!data || !ctx) return null

  if ((isIOS() && !isStandalone()) || devScreen === 'install') return <Install />

  if (!data.challenge || newChallenge)
    return <Setup today={today} onDone={() => setNewChallenge(false)} onCancel={data.challenge ? () => setNewChallenge(false) : undefined} />

  const tab = route === '/calendar' ? <Calendar /> : route === '/progress' ? <Progress /> : null
  let screen = tab
  if (route === '/settings') screen = <Settings />
  else if (route === '/settings/habits') screen = <Habits />
  else if (!screen) screen = <Today />
  const showTabs = !route.startsWith('/settings')
  const tabRoute = route === '/calendar' || route === '/progress' ? route : '/today'

  return (
    <Ctx.Provider value={ctx}>
      {screen}
      {showTabs && <TabBar route={tabRoute} />}
      {sheets.map(({ id, spec }) => {
        const onClosed = () => closeSheet(id)
        switch (spec.kind) {
          case 'weighIn': return <WeighInSheet key={id} date={spec.date} onClosed={onClosed} />
          case 'day': return <DayDetailSheet key={id} date={spec.date} onClosed={onClosed} />
          case 'habit': return <HabitSheet key={id} habitId={spec.habitId} onClosed={onClosed} />
          case 'datePicker': return <DatePickerSheet key={id} title={spec.title} value={spec.value} min={spec.min} onSave={spec.onSave} onClosed={onClosed} />
          case 'confirm': return <ConfirmSheet key={id} {...spec} onClosed={onClosed} />
        }
      })}
    </Ctx.Provider>
  )
}
