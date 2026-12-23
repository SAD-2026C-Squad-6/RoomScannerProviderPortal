import { accountHandlers } from './account'
import { authHandlers } from './auth'
import { catalogueHandlers } from './catalogue'
import { ratingsHandlers } from './ratings'
import { searchHandlers } from './search'

/** Every mocked endpoint. Booking and discount handlers join when those modules are built. */
export const handlers = [...authHandlers, ...accountHandlers, ...catalogueHandlers, ...searchHandlers, ...ratingsHandlers]
