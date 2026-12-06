const RADIUS_OPTIONS = [10, 25, 50, 100, 250]

type Props = {
  zip: string
  radiusMiles: number
  onZipChange: (zip: string) => void
  onRadiusChange: (miles: number) => void
}

export default function LocationFields({ zip, radiusMiles, onZipChange, onRadiusChange }: Props) {
  const radiusOptions = RADIUS_OPTIONS.includes(radiusMiles)
    ? RADIUS_OPTIONS
    : [...RADIUS_OPTIONS, radiusMiles].sort((a, b) => a - b)
  return (
    <div className="fields">
      <label>
        Zip Code
        <input
          inputMode="numeric"
          autoComplete="postal-code"
          maxLength={5}
          placeholder="e.g. 10001"
          value={zip}
          onChange={(e) => onZipChange(e.target.value.replace(/\D/g, ''))}
        />
      </label>
      <label>
        Show Concerts Within
        <select value={radiusMiles} onChange={(e) => onRadiusChange(Number(e.target.value))}>
          {radiusOptions.map((miles) => (
            <option key={miles} value={miles}>
              {miles} miles
            </option>
          ))}
        </select>
      </label>
    </div>
  )
}
