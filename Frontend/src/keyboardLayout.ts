// Capacitor resizes the WebView. Follow its actual viewport without subtracting the IME again.
export function installKeyboardLayout() {
  const root = document.documentElement
  const viewport = window.visualViewport
  let baseline = window.innerHeight
  let width = window.innerWidth
  let timer = 0

  function update() {
    const height = viewport?.height ?? window.innerHeight
    if (width !== window.innerWidth) {
      width = window.innerWidth
      baseline = window.innerHeight
    }
    baseline = Math.max(baseline, window.innerHeight)
    const open = baseline - height > 100 && (viewport?.scale ?? 1) === 1
    root.classList.toggle('keyboard-open', open)
    window.clearTimeout(timer)
    if (!open) return
    // Wait for the keyboard animation to settle before scrolling a nested form or sheet.
    timer = window.setTimeout(() => {
      const field = document.activeElement
      if (!(field instanceof HTMLElement) || !field.matches('input, textarea, [contenteditable=true]')) return
      const rect = field.getBoundingClientRect()
      const top = viewport?.offsetTop ?? 0
      if (rect.top < top + 8 || rect.bottom > top + height - 12) {
        field.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'instant' })
      }
    }, 120)
  }

  window.addEventListener('resize', update)
  viewport?.addEventListener('resize', update)
  document.addEventListener('focusin', update)
  update()
}
