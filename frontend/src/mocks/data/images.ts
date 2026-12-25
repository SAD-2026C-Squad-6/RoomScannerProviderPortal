/** Placeholder photos as inline SVG, so mock mode needs no network and no image files. */
const palettes = [
  ['#78B6A3', '#1F5A4A'],
  ['#DCEDE6', '#2E7461'],
  ['#FCF0D4', '#8A6A1F'],
  ['#E4E5E2', '#3A3D3B'],
  ['#C9CCC8', '#121212'],
  ['#FBE7E7', '#A12B2F'],
] as const

export function placeholderPhoto(label: string, seed: number): string {
  const [background, ink] = palettes[seed % palettes.length]!
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="600" viewBox="0 0 800 600">` +
    `<rect width="800" height="600" fill="${background}"/>` +
    `<path d="M0 470 L230 300 L400 430 L560 330 L800 480 L800 600 L0 600 Z" fill="${ink}" opacity="0.35"/>` +
    `<circle cx="640" cy="150" r="60" fill="${ink}" opacity="0.3"/>` +
    `<text x="40" y="80" font-family="sans-serif" font-size="40" font-weight="700" fill="${ink}">${label.replace(/[<&>]/g, '')}</text>` +
    `</svg>`
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
}
