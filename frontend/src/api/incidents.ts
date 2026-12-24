import { apiGet } from "./client";
import type { Page, Incident } from "./types";

export interface IncidentFilters { status?: string; severity?: string; page?: number}

export function fetchIncidents(filters: IncidentFilters) {
    const params = new URLSearchParams()
    if (filters.status) params.set('status', filters.status)
    if (filters.severity) params.set('severity', filters.severity)
    params.set('page', String(filters.page ?? 0))
    return apiGet<Page<Incident>>(`/api/incidents?${params}`)
}