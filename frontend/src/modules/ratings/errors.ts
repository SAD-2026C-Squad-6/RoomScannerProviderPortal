/** Customer Portal didn't answer after Provider Portal's retries (PP-RATING-U02), or the wait ran out. */
export class RatingsUnavailable extends Error {
  constructor(options: { cause?: unknown } = {}) {
    super('Ratings are unavailable right now.', options)
    this.name = 'RatingsUnavailable'
  }
}
