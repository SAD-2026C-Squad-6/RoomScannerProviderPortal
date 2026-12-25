import { accountHandlers } from './account'
import { authHandlers } from './auth'
import { bookingHandlers } from './booking'
import { catalogueHandlers } from './catalogue'
import { ratingsHandlers } from './ratings'
import { searchHandlers } from './search'

/** Every mocked endpoint. Discount handlers join when that module is built. */
export const handlers = [...authHandlers, ...accountHandlers, ...catalogueHandlers, ...searchHandlers, ...ratingsHandlers, ...bookingHandlers]
