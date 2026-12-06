import { useState, type FormEvent } from 'react'
import { useApi, type Me, type Settings } from './api'
import LocationFields from './LocationFields'
import { isValidZip, skipZipPrompt } from './settings'

type Props = {
  me: Me
  onSaved: (me: Me) => void
  onSkip: () => void
}

export default function ZipPrompt({ me, onSaved, onSkip }: Props) {
  const api = useApi()
  const [zip, setZip] = useState('')
  const [radiusMiles, setRadiusMiles] = useState(me.radiusMiles)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const save = async (event: FormEvent) => {
    event.preventDefault()
    setError(null)
    setBusy(true)
    try {
      const body: Settings = { zip, radiusMiles, emailsEnabled: !me.unsubscribed }
      onSaved(await api<Me>('/me/settings', { method: 'PUT', body }))
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  const skip = () => {
    skipZipPrompt(me)
    onSkip()
  }

  return (
    <form className="card settings-card" onSubmit={save}>
      <h2>Shows Near You</h2>
      <p className="muted">
        Add your zip code to see when your artists play nearby. You can change it anytime in Settings.
      </p>
      <LocationFields zip={zip} radiusMiles={radiusMiles} onZipChange={setZip} onRadiusChange={setRadiusMiles} />
      {!isValidZip(zip) && <p className="error">Enter a 5-digit zip code</p>}
      <div className="actions">
        <button className="primary small" type="submit" disabled={busy || zip.length !== 5}>
          {busy ? 'Saving…' : 'Continue'}
        </button>
        <button className="link-button" type="button" onClick={skip} disabled={busy}>
          Skip for Now
        </button>
      </div>
      {error && <p className="error">{error}</p>}
    </form>
  )
}
