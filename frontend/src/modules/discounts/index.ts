/** Discounts: Premium-only packages, cancelling them, and one package per room (PP-DISCOUNT-S01). */
export {
  PackageForm,
  PackageList,
  PackagePicker,
  RoomPackageCard,
  RoomPolicyList,
  type PackageFormProps,
  type PackageListProps,
  type PackagePickerProps,
  type RoomPackageCardProps,
  type RoomPolicyListProps,
} from './components'
export { discountsKeys, useAssignPackage, useCancelPackage, useDiscountPackages, usePackageForm, useRoomPolicies, type PackageFormValues } from './hooks'
export { discountedPrice, offText, packageLabel } from './format'
export type { DiscountKind, DiscountPackage, PackageDraft, RoomPolicy } from './types'
