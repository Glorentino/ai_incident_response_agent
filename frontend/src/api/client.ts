/** An HTTP error from the API, keeping the status and any per-field validation messages. */
export class ApiError extends Error {
    status: number
    fieldErrors: Record<string, string>

    constructor(message: string, status: number, fieldErrors: Record<string, string> = {}) {
        super(message)
        this.status = status
        this.fieldErrors = fieldErrors
    }
}

async function handle<T>(res: Response): Promise<T> {
    if (!res.ok) {
        // Spring's ProblemDetail has a "detail" message, and validation errors add an "errors" map.
        // Fall back to the status code if the body isn't JSON.
        const body = await res.json().catch(() => null)
        throw new ApiError(body?.detail ?? `Request failed: ${res.status}`, res.status, body?.errors)
    }
    return res.json()
}

export async function apiGet<T>(path: string): Promise<T> {
    return handle<T>(await fetch(path))
}

export async function apiPost<T>(path: string, body: unknown): Promise<T> {
    return sendJson<T>('POST', path, body)
}

export async function apiPatch<T>(path: string, body: unknown): Promise<T> {
    return sendJson<T>('PATCH', path, body)
}

async function sendJson<T>(method: string, path: string, body: unknown): Promise<T> {
    return handle<T>(await fetch(path, {
        method,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
    }))
}
