import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import { createIncident } from '../api/incidents'
import { fetchServices } from '../api/services'
import { fetchUsers } from '../api/users'
import type { Severity } from '../api/types'

const EMPTY_FORM = {
  title: '',
  serviceId: '',
  severity: '',
  userId: '',
  description: '',
}

type FormField = keyof typeof EMPTY_FORM

export default function NewIncidentPage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [form, setForm] = useState(EMPTY_FORM)

  const users = useQuery({ queryKey: ['users'], queryFn: fetchUsers })
  const services = useQuery({ queryKey: ['services'], queryFn: fetchServices })

  const mutation = useMutation({
    mutationFn: createIncident,
    onSuccess: (created) => {
      queryClient.invalidateQueries({ queryKey: ['incidents'] })
      // The details page finds it in the cache, so there's no loading flash or extra GET.
      queryClient.setQueryData(['incident', created.id], created)
      navigate(`/incidents/${created.id}`)
    },
  })

  function update(field: FormField, value: string) {
    setForm((prev) => ({ ...prev, [field]: value }))
  }

  function handleSubmit(e: React.SubmitEvent<HTMLFormElement>) {
    e.preventDefault() // a normal form submit would reload the page
    mutation.mutate({
      ...form,
      severity: form.severity as Severity,
      description: form.description.trim() || undefined, // store NULL, not ""
    })
  }

  if (users.isPending || services.isPending) return <p>Loading…</p>
  if (users.isError) return <p className="error">{users.error.message}</p>
  if (services.isError) return <p className="error">{services.error.message}</p>

  if (services.data.length === 0) {
    return (
      <>
        <h1>New incident</h1>
        <p>No monitored services yet. Create one through the API first.</p>
      </>
    )
  }

  const fieldErrors = mutation.error instanceof ApiError ? mutation.error.fieldErrors : {}
  // Per-field problems show under their input; anything else (e.g. a 404) shows by the button.
  const generalError =
    mutation.isError && Object.keys(fieldErrors).length === 0 ? mutation.error.message : null

  return (
    <>
      <h1>New incident</h1>

      <form className="incident-form" onSubmit={handleSubmit}>
        <label>
          Title *
          <input
            value={form.title}
            onChange={(e) => update('title', e.target.value)}
            required
            maxLength={200}
          />
          {fieldErrors.title && <span className="error">{fieldErrors.title}</span>}
        </label>

        <label>
          Service *
          <select value={form.serviceId} onChange={(e) => update('serviceId', e.target.value)} required>
            <option value="">Select a service…</option>
            {services.data.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name} ({s.environment})
              </option>
            ))}
          </select>
          {fieldErrors.serviceId && <span className="error">{fieldErrors.serviceId}</span>}
        </label>

        <label>
          Severity *
          <select value={form.severity} onChange={(e) => update('severity', e.target.value)} required>
            <option value="">Select a severity…</option>
            <option value="LOW">Low</option>
            <option value="MINOR">Minor</option>
            <option value="MAJOR">Major</option>
            <option value="CRITICAL">Critical</option>
          </select>
          {fieldErrors.severity && <span className="error">{fieldErrors.severity}</span>}
        </label>

        <label>
          Reported by *
          <select value={form.userId} onChange={(e) => update('userId', e.target.value)} required>
            <option value="">Select a person…</option>
            {users.data.map((u) => (
              <option key={u.id} value={u.id}>
                {u.firstName} {u.lastName}
              </option>
            ))}
          </select>
          {fieldErrors.userId && <span className="error">{fieldErrors.userId}</span>}
        </label>

        <label>
          Description
          <textarea
            value={form.description}
            onChange={(e) => update('description', e.target.value)}
            rows={5}
            maxLength={2000}
          />
          {fieldErrors.description && <span className="error">{fieldErrors.description}</span>}
        </label>

        <div>
          <button type="submit" disabled={mutation.isPending}>
            {mutation.isPending ? 'Creating…' : 'Create incident'}
          </button>
          {generalError && <p className="error">{generalError}</p>}
        </div>
      </form>
    </>
  )
}
