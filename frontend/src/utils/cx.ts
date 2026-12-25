/** A class name, or a falsy value to leave out. */
export type ClassValue = string | false | null | undefined | 0

/** Joins class names, skipping falsy values: cx('a', isOn && 'b') → 'a b' or 'a'. */
export function cx(...values: ClassValue[]): string {
  return values.filter(Boolean).join(' ')
}
