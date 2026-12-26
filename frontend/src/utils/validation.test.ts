import {
  identifierKind,
  isValidEmail,
  passwordChecks,
  phoneDigits,
  splitInternationalPhone,
  toE164,
  validateEmail,
  validatePassword,
  validatePhone,
  validateRepeatPassword,
  validateRequired,
} from './validation'

const codes = new Set(['+84', '+66', '+1'])

describe('passwords (PP-REG-M01)', () => {
  it('reports each rule', () => {
    expect(passwordChecks('abc').map((check) => check.met)).toEqual([false, false, false, false])
    expect(passwordChecks('Abcdefg1!').map((check) => check.met)).toEqual([true, true, true, true])
    expect(passwordChecks('ABCDEFGH1').find((check) => check.id === 'symbol')?.met).toBe(false)
    // Account counts neither a space nor an accented letter as a symbol.
    expect(passwordChecks('Café 2026').find((check) => check.id === 'symbol')?.met).toBe(false)
  })

  it.each([
    ['', 'Enter a password.'],
    ['Short1!', 'The password needs every rule below.'],
    ['lowercase1!', 'The password needs every rule below.'],
    ['NoDigits!!', 'The password needs every rule below.'],
    ['NoSymbol12', 'The password needs every rule below.'],
    ['Valid#Pass1', null],
  ])('%j → %j', (password, message) => {
    expect(validatePassword(password)).toBe(message)
  })

  it('checks the repeat', () => {
    expect(validateRepeatPassword('', 'A')).toBe('Enter the password again.')
    expect(validateRepeatPassword('B', 'A')).toBe('The two passwords do not match.')
    expect(validateRepeatPassword('A', 'A')).toBeNull()
  })
})

describe('emails (PP-REG-M02)', () => {
  it.each([
    ['owner@sunrise.vn', true],
    ['front_desk-2@hotel.co.th', true],
    ['first.last@hotel.com', false],
    ['name+tag@hotel.com', false],
    ['no-at.example.com', false],
    ['two@@hotel.com', false],
    ['a@b@hotel.com', false],
    ['owner@localhost', false],
    ['owner@hotel..com', false],
    ['owner@hotel.com.', false],
    ['ow ner@hotel.com', false],
    [`${'a'.repeat(250)}@b.com`, false],
  ])('%s → %s', (email, valid) => {
    expect(isValidEmail(email)).toBe(valid)
  })

  it('explains what is wrong', () => {
    expect(validateEmail('  ')).toBe('Enter your email.')
    expect(validateEmail('first.last@hotel.com')).toMatch(/name@business\.com/)
    expect(validateEmail(' owner@sunrise.vn ')).toBeNull()
  })
})

describe('phones (PP-REG-M03)', () => {
  it.each([
    [null, '912345678', 'Choose a country code.'],
    ['+999', '912345678', 'Choose a country code.'],
    ['+84', '', 'Enter your phone number.'],
    ['+84', '91a345678', 'Use digits only.'],
    ['+84', '1234567890123', 'Enter up to 12 digits, without the country code.'],
    ['+84', '123456789012', null],
    ['+84', '912 345-678', null],
  ])('%s %s → %j', (dialCode, number, message) => {
    expect(validatePhone(dialCode, number, codes)).toBe(message)
  })

  it('normalises to +<code><digits>', () => {
    expect(phoneDigits('(091) 234-5678')).toBe('0912345678')
    expect(toE164('+84', '0912 345 678')).toBe('+84912345678')
  })
})

it('checks required text', () => {
  expect(validateRequired('  ', 'Enter your business name.')).toBe('Enter your business name.')
  expect(validateRequired('Sunrise', 'x')).toBeNull()
})

describe('sign-in identifiers', () => {
  it('splits international phones by the longest dial code', () => {
    const known = new Set(['+84', '+855', '+1', '+8'])
    expect(splitInternationalPhone('+855 12 345 678', known)).toEqual({ dialCode: '+855', number: '12345678' })
    expect(splitInternationalPhone('+84 (912) 345-678', known)).toEqual({ dialCode: '+84', number: '912345678' })
    expect(splitInternationalPhone('0912 345 678', known)).toBeNull()
    expect(splitInternationalPhone('+999 1', new Set(['+84']))).toBeNull()
  })

  it('tells emails from phones', () => {
    expect(identifierKind('owner@sunrise.vn')).toBe('EMAIL')
    expect(identifierKind('+84 912 345 678')).toBe('PHONE')
    expect(identifierKind('0912345678')).toBe('PHONE')
  })
})
