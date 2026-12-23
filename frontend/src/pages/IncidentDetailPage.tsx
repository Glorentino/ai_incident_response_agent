import { useParams } from 'react-router'

export default function IncidentDetailPage() {
  const { id } = useParams()
  return <h1>Incident {id}</h1>
}
