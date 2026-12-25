/** Room wording shared by the rooms components. */

export function guestsText(capacity: number): string {
  return `sleeps ${capacity} ${capacity === 1 ? 'guest' : 'guests'}`
}

export function photosText(count: number): string {
  return count === 1 ? '1 photo' : `${count} photos`
}
