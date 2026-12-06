import AuditLogCard from './AuditLogCard'
import type { NoticeProps } from './format'
import JobRunsCard from './JobRunsCard'
import ShowsRefreshCard from './ShowsRefreshCard'
import SpotifyAccessCard from './SpotifyAccessCard'
import SpotifyQuotaCard from './SpotifyQuotaCard'
import UsersAndFlags from './UsersAndFlags'

export default function AdminPage({ onNotice }: NoticeProps) {
  return (
    <div className="stack admin-page">
      <SpotifyAccessCard onNotice={onNotice} />
      <UsersAndFlags onNotice={onNotice} />
      <JobRunsCard />
      <ShowsRefreshCard onNotice={onNotice} />
      <SpotifyQuotaCard />
      <AuditLogCard />
    </div>
  )
}
