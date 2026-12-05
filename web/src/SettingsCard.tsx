import { useState, type FormEvent } from 'react'
import { useApi, type Me, type Settings } from './api'

const RADIUS_OPTIONS = [10, 25, 50, 100, 250]

type Props = {
  me: Me
  showConcertSettings: boolean
  onSaved: (me: Me) => void
  onNotice: (message: string) => void
}

export default function SettingsCard({ me, showConcertSettings, onSaved, onNotice }: Props) {
  const api = useApi()
  const [zip, setZip] = useState(me.zip ?? '')
  const [radiusMiles, setRadiusMiles] = useState(me.radiusMiles)
  const [emailsEnabled, setEmailsEnabled] = useState(!me.unsubscribed)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const changed = zip !== (me.zip ?? '') || radiusMiles !== me.radiusMiles || emailsEnabled === me.unsubscribed
  const zipValid = zip === '' || /^\d{5}$/.test(zip)

  const save = async (event: FormEvent) => {
    event.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const body: Settings = { zip: zip || null, radiusMiles, emailsEnabled }
      onSaved(await api<Me>('/me/settings', { method: 'PUT', body }))
      onNotice('Settings saved')
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <form className="card settings-card" onSubmit={save}>
      <h2>Settings</h2>
      <label className="toggle">
        <input type="checkbox" checked={emailsEnabled} onChange={(e) => setEmailsEnabled(e.target.checked)} />
        Send me the weekly email on Fridays
      </label>
      {showConcertSettings && (
        <div className="fields">
          <label>
            Zip Code
            <input
              inputMode="numeric"
              maxLength={5}
              placeholder="e.g. 10001"
              value={zip}
              onChange={(e) => setZip(e.target.value.replace(/\D/g, ''))}
            />
          </label>
          <label>
            Show Concerts Within
            <select value={radiusMiles} onChange={(e) => setRadiusMiles(Number(e.target.value))}>
              {(RADIUS_OPTIONS.includes(radiusMiles) ? RADIUS_OPTIONS : [...RADIUS_OPTIONS, radiusMiles].sort((a, b) => a - b)).map(
                (miles) => (
                  <option key={miles} value={miles}>
                    {miles} miles
                  </option>
                ),
              )}
            </select>
          </label>
        </div>
      )}
      {!zipValid && <p className="error">Enter a 5-digit zip code</p>}
      <button className="primary small" type="submit" disabled={busy || !changed || !zipValid}>
        {busy ? 'Saving…' : 'Save'}
      </button>
      {error && <p className="error">{error}</p>}
    </form>
  )
}
