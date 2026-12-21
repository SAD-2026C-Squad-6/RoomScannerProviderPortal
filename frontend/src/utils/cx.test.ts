import { cx } from './cx'

describe('cx', () => {
  it('joins truthy class names', () => {
    expect(cx('a', 'b')).toBe('a b')
  })

  it('skips falsy values', () => {
    expect(cx('a', false, null, undefined, 0, '', 'b')).toBe('a b')
  })

  it('returns an empty string when nothing is left', () => {
    expect(cx(false, undefined)).toBe('')
  })
})
