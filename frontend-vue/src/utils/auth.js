function b64urlDecode(str) {
  const s = str.replace(/-/g, '+').replace(/_/g, '/')
  const pad = s.length % 4 ? '='.repeat(4 - (s.length % 4)) : ''
  const bin = atob(s + pad)
  const bytes = Uint8Array.from(bin, (c) => c.charCodeAt(0))
  return new TextDecoder().decode(bytes)
}

export function decodeToken(token) {
  if (!token) return null
  try {
    const parts = token.split('.')
    if (parts.length !== 3) return null
    return JSON.parse(b64urlDecode(parts[1]))
  } catch (e) {
    return null
  }
}

/** 本地预检 JWT 是否有效（未过期且结构合法），避免过期 token 先闪进页面再被 401 踢回 */
export function isTokenValid(token) {
  const payload = decodeToken(token)
  if (!payload || !payload.exp) return false
  return payload.exp * 1000 > Date.now() + 5000
}
