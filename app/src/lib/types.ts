export type DateKey = string // 'YYYY-MM-DD', local calendar day
export type Unit = 'lb' | 'kg'

export interface Settings {
  id: 'app'
  unit: Unit
  askWeighIn: boolean
  weighInDismissedOn: DateKey | null
}

export interface Challenge {
  id: string
  startDate: DateKey
  endDate: DateKey
  createdAt: string
  endedAt: string | null
}

export type Recurrence =
  | { type: 'once'; date: DateKey }
  | { type: 'daily' }
  | { type: 'weekly'; weekday: number }
  | { type: 'weekdays'; weekdays: number[] }
  | { type: 'interval'; every: number; anchor: DateKey }

export type HabitKind = 'check' | 'count' | 'weighIn'

export interface HabitVersion {
  from: DateKey
  name: string
  kind: HabitKind
  target: number | null
  unit: string | null
  recurrence: Recurrence
  countsTowardDay: boolean
}

export interface Habit {
  id: string
  order: number
  archivedFrom: DateKey | null
  versions: HabitVersion[]
}

export interface Entry {
  habitId: string
  date: DateKey
  done?: boolean
  count?: number
  updatedAt: string
}

export interface WeighIn {
  date: DateKey
  value: number
  unit: Unit
  createdAt: string
}

export interface Backup {
  format: 'seventy-five-backup'
  version: 1
  exportedAt: string
  settings: Omit<Settings, 'id'> | Settings
  challenges: Challenge[]
  habits: Habit[]
  entries: Entry[]
  weighIns: WeighIn[]
}

/** Everything the UI needs, loaded in one go (the data set is tiny). */
export interface Data {
  settings: Settings
  challenges: Challenge[]
  challenge: Challenge | null // active one (endedAt === null)
  habits: Habit[] // sorted by order
  entries: Map<string, Entry>
  weighIns: WeighIn[] // sorted by date asc
  weighMap: Map<string, WeighIn>
}

export const DEFAULT_SETTINGS: Settings = {
  id: 'app',
  unit: 'lb',
  askWeighIn: true,
  weighInDismissedOn: null,
}
