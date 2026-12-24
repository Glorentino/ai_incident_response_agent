import { useQuery } from "@tanstack/react-query"
import { useSearchParams } from "react-router"
import { fetchIncidents } from "../api/incidents"
import { Link } from "react-router"

export default function IncidentsPage() {

  const [searchParams, setSearchParams] = useSearchParams()
  const status = searchParams.get('status') ?? ''
  const severity = searchParams.get('severity') ?? ''

  const { data, isPending, isError } = useQuery({
    queryKey: ['incidents', { status, severity}],
    queryFn: () => fetchIncidents({ status, severity}),
  })
  function updateFilter(name: string, value: string) {
    const next = new URLSearchParams(searchParams)
    if (value) next.set(name, value)
    else next.delete(name)
    setSearchParams(next)
  }
  return (
      <>
      <h1>Incidents</h1>

      <div className="filters">
        <select value={status} onChange={(e) => updateFilter('status', e.target.value)}>
          <option value="">All statuses</option>
          <option value="OPEN">Open</option>
          <option value="INVESTIGATING">Investigating</option>
          <option value="RESOLVED">Resolved</option>
          <option value="CLOSED">Closed</option>
        </select>
        <select value={severity} onChange={(e) => updateFilter('severity', e.target.value)}>
          <option value="">All severities</option>
          <option value="LOW">Low</option>
          <option value="MINOR">Minor</option>
          <option value="MAJOR">Major</option>
          <option value="CRITICAL">Critical</option>
        </select>
      </div>

      {isPending && <p>Loading…</p>}
      {isError && <p>Could not load incidents.</p>}
      {data && (
        data.content.length === 0
          ? <p>No incidents match these filters.</p>
          : <table>
              <thead>
                <tr><th>Title</th><th>Service</th><th>Severity</th><th>Status</th><th>Created</th></tr>
              </thead>
              <tbody>
                {data.content.map((incident) => (
                  <tr key={incident.id}>
                    <td><Link to={`/incidents/${incident.id}`}>{incident.title}</Link></td>
                    <td>{incident.serviceName}</td>
                    <td><span className={`badge severity-${incident.severity}`}>{incident.severity}</span></td>
                    <td>{incident.status}</td>
                    <td>{new Date(incident.createdAt).toLocaleString()}</td>
                  </tr>
                ))}
              </tbody>
            </table>
      )}
    </>
  )
}
