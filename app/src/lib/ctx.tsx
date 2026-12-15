import { createContext, useContext } from 'react'
import type { DateKey, Data } from './types'

export type SheetSpec =
  | { kind: 'weighIn'; date: DateKey; auto?: boolean }
  | { kind: 'day'; date: DateKey }
  | { kind: 'habit'; habitId: string | null }
  | { kind: 'datePicker'; title: string; value: DateKey; min?: DateKey; onSave: (d: DateKey) => void }
  | {
      kind: 'confirm'
      title: string
      text?: string
      confirmLabel: string
      cancelLabel?: string
      onConfirm: () => void
    }

export interface AppCtx {
  data: Data
  today: DateKey
  openSheet: (s: SheetSpec) => void
  go: (route: string) => void
  startNewChallenge: () => void
}

export const Ctx = createContext<AppCtx | null>(null)

export function useApp(): AppCtx {
  const c = useContext(Ctx)
  if (!c) throw new Error('useApp outside provider')
  return c
}
