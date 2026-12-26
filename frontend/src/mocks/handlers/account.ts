import { http, HttpResponse } from 'msw'

import { endpoints } from '@/config/endpoints'
import type { PatchProfileRequest, PmsCheckoutRequest, PmsCheckoutResponse, ProviderType } from '@/shared/contract'

import { db } from '../db'
import { accountError, apiError, latency, mockTiming, readJson, requireAuth, serviceDown } from '../respond'

const providerTypes: ProviderType[] = ['RESORT', 'HOTEL', 'MOTEL_HOSTEL', 'HOMESTAY']

export const accountHandlers = [
  http.get(endpoints.account.me, async ({ request }) => {
    await latency()
    return requireAuth(request) ?? serviceDown('account') ?? HttpResponse.json(db.profile)
  }),

  http.patch(endpoints.account.me, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('account')
    if (blocked) return blocked
    const body = await readJson<PatchProfileRequest>(request)
    if (!body || typeof body.version !== 'number') return accountError(400, 'Some fields are invalid.', { version: { code: 'REQUIRED', message: 'Required' } })
    if (body.version !== db.profile.version)
      return accountError(409, 'The profile was changed in the meantime. Reload it and try again.', { version: { code: 'OUTDATED', message: 'This is not the latest version' } })
    if (body.providerType && !providerTypes.includes(body.providerType)) return accountError(400, 'The request body is not valid JSON or has a field with the wrong type.')
    const blank = (['phoneDialCode', 'phoneNumber', 'country', 'companyName', 'address'] as const).filter((field) => field in body && !body[field]?.trim())
    if (blank.length) return accountError(400, 'Some fields are invalid.', Object.fromEntries(blank.map((field) => [field, { code: 'REQUIRED', message: 'Required' }])))
    if (body.phoneNumber?.startsWith('999'))
      return accountError(409, 'The email or phone number is already registered.', { phoneNumber: { code: 'OCCUPIED', message: 'Phone number has already been registered' } })
    const { version: _version, ...changes } = body
    db.profile = { ...db.profile, ...changes, version: db.profile.version + 1 }
    return HttpResponse.json(db.profile)
  }),

  http.put(endpoints.account.logo, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('account')
    if (blocked) return blocked
    const file = (await request.formData()).get('file')
    if (!(file instanceof File)) return apiError(400, 'INVALID_REQUEST', 'Attach an image.', [{ field: 'file', issue: 'Required.' }])
    if (!['image/jpeg', 'image/png'].includes(file.type)) return apiError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Use a JPEG or PNG.')
    if (file.size > 5 * 1024 * 1024) return apiError(413, 'PAYLOAD_TOO_LARGE', 'The image is over 5 MB.')
    if (file.name.includes('damaged')) return accountError(400, 'Some fields are invalid.', { file: { code: 'INVALID_VALUE', message: 'The image is damaged' } })
    const logoUrl = typeof URL.createObjectURL === 'function' ? URL.createObjectURL(file) : `mock://logo/${file.name}`
    db.profile = { ...db.profile, logoUrl, version: db.profile.version + 1 }
    return HttpResponse.json(db.profile)
  }),

  http.get(endpoints.account.pmsSubscription, async ({ request }) => {
    await latency()
    return requireAuth(request) ?? serviceDown('account') ?? HttpResponse.json(db.pms)
  }),

  // Stripe is skipped: the "checkout" returns to the app, and the subscription turns ACTIVE a
  // moment later, as it would after the signed webhook (so the return page polls).
  http.post(endpoints.account.pmsCheckout, async ({ request }) => {
    await latency()
    const blocked = requireAuth(request) ?? serviceDown('account')
    if (blocked) return blocked
    if (db.pms.status === 'ACTIVE') return apiError(409, 'CONFLICT', 'The subscription is already active.')
    const returnUrl = (await readJson<PmsCheckoutRequest>(request))?.returnUrl
    if (!returnUrl) return apiError(400, 'INVALID_REQUEST', 'Send where to come back to.', [{ field: 'returnUrl', issue: 'Required.' }])
    setTimeout(() => {
      const start = new Date()
      const end = new Date(start)
      end.setFullYear(end.getFullYear() + 1)
      db.pms = { ...db.pms, status: 'ACTIVE', periodStart: start.toISOString(), periodEnd: end.toISOString() }
    }, mockTiming.settleMs)
    const back = new URL(returnUrl, 'http://localhost')
    back.searchParams.set('status', 'success')
    // An app path, so the mock stays in the single-page app: Stripe would send a full URL.
    const body: PmsCheckoutResponse = { checkoutUrl: `${back.pathname}${back.search}` }
    return HttpResponse.json(body)
  }),
]
