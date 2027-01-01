// Scope this gate to one socket. HTTP history and connection events have their own lifetimes.
export function acceptsTurn(message: { type: string; turn?: number }, active: number, strict: boolean) {
  if (message.type === 'history_page' || message.type === 'session_ready') return true
  if (message.turn == null) return !strict
  return Number.isSafeInteger(message.turn) && message.turn === active
}
