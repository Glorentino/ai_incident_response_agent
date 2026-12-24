import { apiGet } from './client'
import type { User } from './types'

export function fetchUsers() {
    return apiGet<User[]>('/api/users')
}
