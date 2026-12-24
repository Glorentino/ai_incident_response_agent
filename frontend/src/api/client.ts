async function handle<T>(res: Response): Promise<T> {
    if (!res.ok) {
        // Spring's ProblemDetail has a "detail" message; fall back if the body isn't JSON
        const body = await res.json().catch(() => null)
        throw new Error(body?.detail ?? `Request failed: ${res.status}`)
    }
    return res.json()
}

export async function apiGet<T>(path: string): Promise<T> {
    return handle<T>(await fetch(path))
}

export async function apiPatch<T>(path: string, body: unknown): Promise<T> {
    return handle<T>(await fetch(path, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
    }))
}
