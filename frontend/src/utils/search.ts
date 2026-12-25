/**
 * Lower-cases and strips diacritics so "Đà Lạt" matches "da lat". NFD splits most accents off
 * their letters; đ/Đ have no decomposition, so they are mapped by hand.
 */
export function normalizeSearchText(value: string): string {
  return value
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[đĐ]/g, 'd')
    .toLowerCase()
    .replace(/\s+/g, ' ')
    .trim()
}

/** True when every word of the query appears in one of the texts (accent- and case-insensitive). */
export function matchesSearch(query: string, ...texts: (string | null | undefined)[]): boolean {
  const words = normalizeSearchText(query).split(' ').filter(Boolean)
  if (words.length === 0) return true
  const haystack = normalizeSearchText(texts.filter(Boolean).join(' '))
  return words.every((word) => haystack.includes(word))
}
