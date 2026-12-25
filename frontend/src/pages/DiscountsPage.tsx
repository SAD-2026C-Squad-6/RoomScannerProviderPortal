import { useState } from 'react'

import { AsyncContent, useReturnFocus } from '@/headless'
import { PackageForm, PackageList, packageLabel, RoomPolicyList, useDiscountPackages, useRoomPolicies, type DiscountPackage } from '@/modules/discounts'
import { Button, PageHeader, PlusIcon, StatusLine } from '@/ui'

type FormState = { open: false } | { open: true; editing: DiscountPackage | null }

/**
 * Premium discount packages and the rooms on them (PP-DISCOUNT-S01): add, edit and cancel
 * packages, and give each room one package or none.
 */
export default function DiscountsPage() {
  const packages = useDiscountPackages()
  const rooms = useRoomPolicies()
  const [form, setForm] = useState<FormState>({ open: false })
  const [note, setNote] = useState<string | null>(null)
  const list = packages.data ?? []
  const focus = useReturnFocus()
  const open = (editing: DiscountPackage | null) => {
    focus.remember()
    setNote(null)
    setForm({ open: true, editing })
  }
  const close = () => {
    setForm({ open: false })
    focus.restore()
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeader
        title="Discounts"
        description="Lower prices for Premium members, until you cancel the package."
        actions={
          <Button aria-expanded={form.open && !form.editing} onClick={() => open(null)}>
            <PlusIcon size={16} aria-hidden="true" />
            New package
          </Button>
        }
      />
      {note && <StatusLine>{note}</StatusLine>}
      {form.open && (
        <PackageForm
          key={form.editing?.id ?? 'new'}
          editing={form.editing}
          packages={list}
          onClose={close}
          onSaved={(pkg, created) => {
            close()
            setNote(created ? `${pkg.name} is ready. Put it on rooms below.` : `${pkg.name} is saved. New quotes use it; bookings already made keep their price.`)
          }}
        />
      )}
      <AsyncContent status={packages.status} error={packages.error} onRetry={packages.refetch}>
        <PackageList
          packages={list}
          editingId={form.open ? form.editing?.id : null}
          onEdit={open}
          onCancelled={(pkg, roomCount) => {
            if (form.open && form.editing?.id === pkg.id) setForm({ open: false })
            setNote(`${pkg.name} is cancelled.${roomCount ? ' Its rooms are back to full price.' : ''}`)
          }}
        />
        <AsyncContent status={rooms.status} error={rooms.error} onRetry={rooms.refetch}>
          <RoomPolicyList
            rooms={rooms.data ?? []}
            packages={list}
            onAssigned={(room, pkg) => setNote(pkg ? `${room.roomName} is on ${packageLabel(pkg)}.` : `${room.roomName} is back to full price.`)}
          />
        </AsyncContent>
      </AsyncContent>
    </div>
  )
}
