import { apiGet } from './client'
import type { MonitoredService } from './types'

export function fetchServices() {
    return apiGet<MonitoredService[]>('/api/monitored_services')
}
