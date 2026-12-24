import { apiGet, apiPatch, apiPost } from "./client";
import type { CreateIncidentRequest, Incident, IncidentStatus, Page } from "./types";

export interface IncidentFilters {
    status?: string
    severity?: string
    page?: number
    size?: number
}

export function fetchIncidents(filters: IncidentFilters) {
    const params = new URLSearchParams()
    if (filters.status) params.set('status', filters.status)
    if (filters.severity) params.set('severity', filters.severity)
    params.set('page', String(filters.page ?? 0))
    if (filters.size) params.set('size', String(filters.size))
    return apiGet<Page<Incident>>(`/api/incidents?${params}`)
}

export function fetchIncident(id: string) {
    return apiGet<Incident>(`/api/incidents/${id}`)
}

export function updateIncidentStatus(id: string, status: IncidentStatus) {
    return apiPatch<Incident>(`/api/incidents/${id}`, { status })
}

export function createIncident(request: CreateIncidentRequest) {
    return apiPost<Incident>('/api/incidents', request)
}
