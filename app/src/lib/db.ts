import Dexie, { type EntityTable } from 'dexie'
import type { Challenge, Entry, Habit, Settings, WeighIn } from './types'

export class SeventyFiveDB extends Dexie {
  settings!: EntityTable<Settings, 'id'>
  challenges!: EntityTable<Challenge, 'id'>
  habits!: EntityTable<Habit, 'id'>
  entries!: Dexie.Table<Entry, [string, string]>
  weighIns!: EntityTable<WeighIn, 'date'>

  constructor(name = 'seventy-five') {
    super(name)
    this.version(1).stores({
      settings: 'id',
      challenges: 'id, startDate',
      habits: 'id, order',
      entries: '[habitId+date], date',
      weighIns: 'date',
    })
  }
}

export const db = new SeventyFiveDB()
