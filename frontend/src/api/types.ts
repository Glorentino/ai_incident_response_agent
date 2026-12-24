export type Severity = 'LOW' | 'MINOR' | 'MAJOR' | 'CRITICAL'
export type IncidentStatus = 'OPEN' | 'INVESTIGATING' | 'RESOLVED' | 'CLOSED'

export interface Incident {
    id: string
    userId: string
    serviceId: string
    serviceName: string
    title: string
    description: string | null
    environment: string
    severity: Severity
    status: IncidentStatus
    createdAt: string
    updatedAt: string
}

export interface Page<T> {
    content: T[]
    page: {size: number; number: number; totalElements: number; totalPages: number }
}