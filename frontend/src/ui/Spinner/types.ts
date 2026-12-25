export interface SpinnerProps {
  /** Pixel size of the square spinner. */
  size?: number
  className?: string
  /** Read out by screen readers. Leave empty when a parent already announces the busy state. */
  label?: string
}
