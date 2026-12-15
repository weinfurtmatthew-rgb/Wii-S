import { useRef, useState } from 'react'
import { buildBackup, parseBackup, restoreBackup, updateChallengeDates, updateSettings } from '../lib/actions'
import { buildCsv } from '../lib/csv'
import { useApp } from '../lib/ctx'
import { fmtFull } from '../lib/date'
import { deliverFile } from '../lib/files'
import { activeHabits, challengeLength, currentVersion } from '../lib/schedule'
import { Icon } from '../components/Icon'
import { Segmented, Switch } from '../components/Controls'
import sample from '../dev/sample-data.json'

export function Settings() {
  const { data, today, openSheet, startNewChallenge, go } = useApp()
  const c = data.challenge!
  const fileRef = useRef<HTMLInputElement>(null)
  const [error, setError] = useState('')
  const habits = activeHabits(data.habits, today)
  const daily = habits.filter((h) => currentVersion(h).recurrence.type === 'daily').length
  const custom = habits.length - daily

  const confirmRestore = (text: string) => {
    const b = parseBackup(text)
    if (!b) {
      setError("That file isn't a Seventy-Five backup.")
      return
    }
    setError('')
    openSheet({
      kind: 'confirm',
      title: 'Replace all data on this iPhone?',
      confirmLabel: 'Replace data',
      onConfirm: () => void restoreBackup(b),
    })
  }

  const row = (label: string, value: string, onClick: () => void) => (
    <button type="button" className="list-row press" onClick={onClick}>
      <span className="grow">{label}</span>
      <span className="val">{value}</span>
      <span className="chev"><Icon name="right" size={16} stroke={1.8} /></span>
    </button>
  )

  return (
    <main className="screen push">
      <a className="back press" href="#/today"><Icon name="left" size={22} stroke={1.8} />Today</a>
      <h1 className="title-36">Settings</h1>

      <p className="section-label first">Challenge ({challengeLength(c)} days)</p>
      <div className="group">
        {row('Start date', fmtFull(c.startDate), () =>
          openSheet({
            kind: 'datePicker',
            title: 'Start date',
            value: c.startDate,
            onSave: (d) => void updateChallengeDates(c, d, d > c.endDate ? d : c.endDate),
          }),
        )}
        {row('End date', fmtFull(c.endDate), () =>
          openSheet({
            kind: 'datePicker',
            title: 'End date',
            value: c.endDate,
            min: c.startDate,
            onSave: (d) => void updateChallengeDates(c, c.startDate, d),
          }),
        )}
      </div>

      <p className="section-label">Habits</p>
      <div className="group">{row('Edit habits', `${daily} daily, ${custom} custom`, () => go('/settings/habits'))}</div>

      <p className="section-label">Morning weigh-in</p>
      <div className="group">
        <div className="list-row tall">
          <span className="grow" id="ask-label">Ask when I first open the app</span>
          <Switch checked={data.settings.askWeighIn} onChange={(v) => void updateSettings({ askWeighIn: v })} labelledBy="ask-label" />
        </div>
        <div className="list-row taller">
          <span className="grow">Units</span>
          <Segmented label="Units" value={data.settings.unit} onChange={(u) => void updateSettings({ unit: u })} options={[{ value: 'lb', label: 'lb' }, { value: 'kg', label: 'kg' }]} />
        </div>
      </div>

      <p className="section-label">Data</p>
      <div className="group">
        <button type="button" className="list-row press" onClick={() => void deliverFile(`seventy-five-${today}.csv`, 'text/csv', buildCsv(data, today))}>Export as CSV</button>
        <button type="button" className="list-row press" onClick={async () => void deliverFile(`seventy-five-backup-${today}.json`, 'application/json', JSON.stringify(await buildBackup(), null, 2))}>Back up data</button>
        <button type="button" className="list-row press" onClick={() => fileRef.current?.click()}>Restore from backup</button>
        <button
          type="button"
          className="list-row press"
          onClick={() =>
            openSheet({
              kind: 'confirm',
              title: 'Start a new challenge?',
              text: 'Your past days and weights stay saved.',
              confirmLabel: 'Start new challenge',
              onConfirm: startNewChallenge,
            })
          }
        >
          Start a new challenge
        </button>
        {import.meta.env.DEV && (
          <button type="button" className="list-row press" onClick={() => confirmRestore(JSON.stringify(sample))}>Load sample data</button>
        )}
      </div>
      <input
        ref={fileRef}
        type="file"
        accept="application/json,.json"
        hidden
        onChange={async (e) => {
          const f = e.target.files?.[0]
          e.target.value = ''
          if (f) confirmRestore(await f.text())
        }}
      />
      {error && <p className="row-error" role="alert">{error}</p>}
      <p className="footnote">Everything is saved on this iPhone. Nothing is sent anywhere.</p>
    </main>
  )
}
