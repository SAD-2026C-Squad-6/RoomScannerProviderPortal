import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'

import { roomStatusDisplay, roomTypeLabels } from '@/config/reference'
import { paths } from '@/config/routes'
import { AsyncContent } from '@/headless'
import { RoomBookingHistory } from '@/modules/bookings'
import { RoomPackageCard } from '@/modules/discounts'
import {
  ArchiveRoomCard,
  EditRoomForm,
  guestsText,
  RoomPhotosCard,
  RoomPriceCard,
  useBranches,
  useCatalogueReference,
  useRoomDetails,
  type ArchivedRoom,
} from '@/modules/rooms'
import { Badge, buttonStyles, PageHeader, PageMessage } from '@/ui'

/** One room: photos, details, and what guests pay (PP-ROOM-S03, S05, S06). */
export default function RoomDetailsPage() {
  const { roomId = '' } = useParams()
  const details = useRoomDetails(roomId)
  const reference = useCatalogueReference()
  const branches = useBranches()
  const room = details.data
  const branch = room && branches.data?.find((entry) => entry.id === room.branchId)
  const [archived, setArchived] = useState<ArchivedRoom | null>(null)

  if (archived)
    return (
      <PageMessage
        titleAs="h1"
        focusTitle
        eyebrow="Archived"
        tone="success"
        title={`${archived.name} is archived`}
        actions={
          <>
            <Link to={paths.rooms} className={buttonStyles({ size: 'lg' })}>
              All rooms
            </Link>
            <Link to={paths.archivedRooms} className={buttonStyles({ variant: 'secondary', size: 'lg' })}>
              Archived rooms
            </Link>
          </>
        }
      >
        Guests can no longer find or book it. Bookings already made stay as they are.
      </PageMessage>
    )

  return (
    <div className="flex flex-col gap-6">
      <AsyncContent
        status={details.status}
        error={details.error}
        onRetry={details.refetch}
        errorActions={<Link to={paths.rooms}>All rooms</Link>}
      >
        {room && (
          <>
            <PageHeader
              back={
                <Link to={`${paths.rooms}?branch=${encodeURIComponent(room.branchId)}`} className="text-sm font-semibold">
                  All rooms
                </Link>
              }
              title={room.name}
              description={`${branch ? `${branch.name}, ` : ''}${roomTypeLabels[room.type].toLowerCase()}, ${guestsText(room.capacity)}`}
              actions={
                <Badge size="lg" tone={roomStatusDisplay[room.status].tone}>
                  {roomStatusDisplay[room.status].label}
                </Badge>
              }
            />
            {room.status === 'refused' && room.statusReason && (
              <p role="alert" className="m-0 rounded-panel bg-danger-50 px-4 py-3.5 text-sm text-danger">
                <strong>This room isn’t on sale.</strong> {room.statusReason}
              </p>
            )}
            <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
              <div className="flex min-w-0 flex-col gap-6">
                <RoomPhotosCard room={room} onChanged={details.applyPhotos} onConflict={() => void details.reload()} />
                <AsyncContent status={reference.status} error={reference.error} onRetry={reference.refetch}>
                  {reference.data && (
                    <EditRoomForm room={room} reference={reference.data} onSaved={details.applySaved} onReload={details.reload} reloading={details.reloading} />
                  )}
                </AsyncContent>
                <RoomBookingHistory roomId={room.id} />
              </div>
              <div className="flex flex-col gap-6">
                <RoomPriceCard room={room} onFound={details.applyPrice} />
                {room.status === 'on-sale' && room.sellable && (
                  <RoomPackageCard roomId={room.id} roomName={room.name} packageId={room.sellable.discount?.packageId ?? null} price={room.sellable.pricePerNight} />
                )}
                {room.status !== 'archiving' && <ArchiveRoomCard room={room} onArchived={setArchived} />}
              </div>
            </div>
          </>
        )}
      </AsyncContent>
    </div>
  )
}
