export interface LogoProps {
  /** Text beside the mark: "RoomScanner" in the app, "RoomScanner for hosts" on sign-in pages. */
  wordmark?: string
  /** Hide the text below the sm breakpoint (mobile header). */
  compact?: boolean
  size?: number
  className?: string
}
