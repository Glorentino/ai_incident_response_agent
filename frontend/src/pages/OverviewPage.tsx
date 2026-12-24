import { useQueries, useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchIncidents } from '../api/incidents'
import type { IncidentStatus } from '../api/types'

const STATUS_CARDS: { status: IncidentStatus; label: string }[] = [
  { status: 'OPEN', label: 'Open' },
  { status: 'INVESTIGATING', label: 'Investigating' },
  { status: 'RESOLVED', label: 'Resolved' },
  { status: 'CLOSED', label: 'Closed' },
]

const RECENT_COUNT = 5

export default function OverviewPage() {
  // One tiny request per status: size=1 keeps the body small, and totalElements is the count.
  // Keys start with 'incidents', so creating or updating an incident refreshes these too.
  const counts = useQueries({
    queries: STATUS_CARDS.map(({ status }) => ({
      queryKey: ['incidents', { status, size: 1 }],
      queryFn: () => fetchIncidents({ status, size: 1 }),
    })),
  })

  const recent = useQuery({
    queryKey: ['incidents', { size: RECENT_COUNT }],
    queryFn: () => fetchIncidents({ size: RECENT_COUNT }),
  })

  const countsError = counts.find((q) => q.isError)?.error

  return (
    <>
      <h1>Overview</h1>

      {countsError ? (
        <p className="error">Could not load incident counts: {countsError.message}</p>
      ) : (
        <div className="stat-grid">
          {STATUS_CARDS.map(({ status, label }, i) => (
            <Link key={status} to={`/incidents?status=${status}`} className="stat-card">
              <span className="stat-label">{label}</span>
              <span className="stat-value">{counts[i].data?.page.totalElements ?? '…'}</span>
            </Link>
          ))}
        </div>
      )}

      <section>
        <div className="section-header">
          <h2>Recent incidents</h2>
          <Link to="/incidents">View all →</Link>
        </div>

        {recent.isPending && <p>Loading…</p>}
        {recent.isError && <p className="error">{recent.error.message}</p>}
        {recent.data &&
          (recent.data.content.length === 0 ? (
            <p>
              No incidents yet. <Link to="/incidents/new">Report the first one</Link>.
            </p>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Title</th>
                  <th>Severity</th>
                  <th>Status</th>
                  <th>Created</th>
                </tr>
              </thead>
              <tbody>
                {recent.data.content.map((incident) => (
                  <tr key={incident.id}>
                    <td>
                      <Link to={`/incidents/${incident.id}`}>{incident.title}</Link>
                    </td>
                    <td>
                      <span className={`badge severity-${incident.severity}`}>{incident.severity}</span>
                    </td>
                    <td>{incident.status}</td>
                    <td>{new Date(incident.createdAt).toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ))}
      </section>
    </>
  )
}
