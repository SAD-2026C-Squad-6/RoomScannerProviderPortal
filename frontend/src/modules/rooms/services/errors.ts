// Hooks may not import @/shared/http, so they read error details through their module's service layer.
export { ApiErrorCode, isApiError } from '@/shared/http'
export type { ApiError } from '@/shared/http'
