import { Link, useParams } from 'react-router'
import type { IncidentStatus } from '../api/types'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ApiError } from '../api/client'
import { fetchIncident, updateIncidentStatus } from '../api/incidents'

const NEXT_STATUSES: Record<IncidentStatus, IncidentStatus[]> = {
  OPEN: ['INVESTIGATING'],
  INVESTIGATING: ['RESOLVED'],
  RESOLVED: ['INVESTIGATING', 'CLOSED'],
  CLOSED: [],
}

const BUTTON_LABELS: Record<IncidentStatus, string> = {
  OPEN: 'Reopen',
  INVESTIGATING: 'Start investigating',
  RESOLVED: 'Mark resolved',
  CLOSED: 'Close',
}

export default function IncidentDetailPage() {
  const { id } = useParams()
  const queryClient = useQueryClient()

  const { data: incident, isPending, isError, error } = useQuery({
    queryKey: ['incident', id],
    queryFn: () => fetchIncident(id!),
  })

  const mutation = useMutation({
    mutationFn: (status: IncidentStatus) => updateIncidentStatus(id!, status),
    onSuccess: (updated) => {
      queryClient.setQueryData(['incident', id], updated)
      queryClient.invalidateQueries({ queryKey: ['incidents'] })
    },
  })

  if (isPending) return <p>Loading...</p>
  if (isError) {
    // A malformed id (400) and an unknown id (404) mean the same thing to a user
    const notFound = error instanceof ApiError && (error.status === 404 || error.status === 400)
    return (
      <>
        <Link to="/incidents">← Back to incidents</Link>
        <p className="error">{notFound ? 'Incident not found.' : error.message}</p>
      </>
    )
  }

  return (
    <>
      <Link to="/incidents">← Back to incidents</Link>
      <div className="detail-header">
        <h1>{incident.title}</h1>
        <span className={`badge severity-${incident.severity}`}>{incident.severity}</span>
      </div>
      <p className="meta">
        {incident.serviceName} · {incident.environment} · reported{' '}
        {new Date(incident.createdAt).toLocaleString()}
      </p>

      <section>
        <h2>Status: {incident.status}</h2>
        {NEXT_STATUSES[incident.status].length === 0 ? (
          <p>This incident is closed.</p>
        ) : (
          <div className="actions">
            {NEXT_STATUSES[incident.status].map((next) => (
              <button key={next} disabled={mutation.isPending} onClick={() => mutation.mutate(next)}>
                {BUTTON_LABELS[next]}
              </button>
            ))}
          </div>
        )}
        {mutation.isError && <p className="error">{mutation.error.message}</p>}
      </section>

      <section>
        <h2>Description</h2>
        <p>{incident.description ?? 'No description'}</p>
      </section>
    </>
  )
}
