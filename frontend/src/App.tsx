import { Route, Routes } from 'react-router'
import Layout from './components/Layout'
import OverviewPage from './pages/OverviewPage'
import IncidentsPage from './pages/IncidentsPage'
import NewIncidentPage from './pages/NewIncidentPage'
import IncidentDetailPage from './pages/IncidentDetailPage'

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<OverviewPage />} />
        <Route path="incidents" element={<IncidentsPage />} />
        <Route path="incidents/new" element={<NewIncidentPage />} />
        <Route path="incidents/:id" element={<IncidentDetailPage />} />
      </Route>
    </Routes>
  )
}
