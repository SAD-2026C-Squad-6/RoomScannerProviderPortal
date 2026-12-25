/** Money on the wire is `{ amount, currency }` with `amount` in whole minor units (contract `Money`). */
export interface MoneyValue {
  amount: number
  currency: string
}

function minorDigits(currency: string): number {
  return new Intl.NumberFormat('en', { style: 'currency', currency }).resolvedOptions().maximumFractionDigits ?? 2
}

/** "US$50.00" for { amount: 5000, currency: 'USD' }; "₫500,000" for VND (no minor unit). */
export function formatMoney({ amount, currency }: MoneyValue, locale = 'en-AU'): string {
  try {
    const digits = minorDigits(currency)
    return new Intl.NumberFormat(locale, { style: 'currency', currency, minimumFractionDigits: digits, maximumFractionDigits: digits }).format(
      amount / 10 ** digits,
    )
  } catch {
    // An unknown currency code: still show the number rather than nothing.
    return `${amount} ${currency}`
  }
}
