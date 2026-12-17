interface ClickLike {
  button: number
  metaKey: boolean
  ctrlKey: boolean
  shiftKey: boolean
  altKey: boolean
  defaultPrevented: boolean
  preventDefault: () => void
}

/**
 * Click handler for a real link that navigates inside the app. A plain left click runs
 * `navigate`; a modified click (new tab, new window) is left to the browser.
 */
export function inAppClick(navigate: () => void) {
  return (event: ClickLike) => {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return
    event.preventDefault()
    navigate()
  }
}
