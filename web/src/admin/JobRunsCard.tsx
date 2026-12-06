import type { JobRun } from '../api'
import { useApiGet } from '../useApiGet'
import { formatDateTime } from './format'

export default function JobRunsCard() {
  const { data: runs, error } = useApiGet<JobRun[]>('/admin/job-runs')

  if (!runs) return error ? <p className="error">{error}</p> : null

  return (
    <div className="card admin-card">
      <h2>Weekly Runs</h2>
      {runs.length === 0 ? (
        <p className="muted">No runs yet.</p>
      ) : (
        <div className="table-scroll">
          <table className="admin-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Status</th>
                <th>Artists</th>
                <th>Playlists</th>
                <th>Emails</th>
                <th>Finished</th>
              </tr>
            </thead>
            <tbody>
              {runs.map((run) => (
                <tr key={run.id}>
                  <td>{run.runDate}</td>
                  <td>
                    <span className={`badge ${run.status.toLowerCase()}`}>{statusLabel(run.status)}</span>
                    {run.attempts > 1 && <small className="muted">{run.attempts} attempts</small>}
                    {run.error && <small className="error">{run.error}</small>}
                  </td>
                  <td>{withFailures(run.artistsChecked, run.artistFailures)}</td>
                  <td>{withFailures(run.playlistsBuilt, run.playlistFailures)}</td>
                  <td>{withFailures(run.emailsSent, run.emailsFailed)}</td>
                  <td>{run.finishedAt ? formatDateTime(run.finishedAt) : '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}

function statusLabel(status: JobRun['status']): string {
  return { RUNNING: 'Running', SUCCEEDED: 'Succeeded', FAILED: 'Failed' }[status]
}

function withFailures(count: number, failures: number): string {
  return failures > 0 ? `${count} (${failures} failed)` : String(count)
}
