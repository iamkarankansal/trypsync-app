export function decodeJwt(token: string): { sub?: string; exp?: number } | null {
  try {
    const part = token.split('.')[1]
    const json = atob(part.replace(/-/g, '+').replace(/_/g, '/').padEnd(Math.ceil(part.length / 4) * 4, '='))
    return JSON.parse(json)
  } catch {
    return null
  }
}

export function isExpired(token: string) {
  const exp = decodeJwt(token)?.exp
  return !exp || exp * 1000 < Date.now()
}
