import { ChipGroup } from '@/headless/ChipGroup'

import { useAmenityOptions, useRoomAmenities, type Room } from '../hooks'
import { ErrorNotice, RoomSection, StaleNotice } from './RoomSection'
import { button, notice, skeleton, surface } from './rooms.styles'

interface AmenityChipsProps {
  room: Room
  onSaved: (room: Room) => void
  /** Reload the room after a version conflict. */
  onReload: () => void
}

/** Add or remove a room's amenities from the fixed list (PP-ROOM-S06, M01). */
export function AmenityChips({ room, onSaved, onReload }: AmenityChipsProps) {
  const options = useAmenityOptions()
  const amenities = useRoomAmenities(room, onSaved)
  const saving = amenities.status === 'saving'

  return (
    <RoomSection title="Amenities" description="Guests can filter search results by these.">
      {options.status === 'loading' && (
        <div className="flex flex-wrap gap-2" aria-busy="true" aria-label="Loading amenities">
          {[0, 1, 2, 3].map((i) => (
            <span key={i} className={`${skeleton.block} h-[38px] w-28 rounded-full`} />
          ))}
        </div>
      )}

      {options.error && <ErrorNotice message={options.error} onRetry={options.reload} />}

      {options.status === 'success' && options.options.length === 0 && <p className={notice.info}>No amenities are offered yet.</p>}

      {options.status === 'success' && options.options.length > 0 && (
        <>
          <ChipGroup
            label={`Amenities for ${room.name}`}
            hideLabel
            options={options.options.map((option) => ({ value: option.code, label: option.label }))}
            value={amenities.selected}
            onChange={amenities.setSelected}
            disabled={!amenities.canEdit || saving}
          />

          {!amenities.canEdit && <p className={notice.info}>Amenities can be changed once the room is active.</p>}

          {amenities.isConflict ? (
            <StaleNotice onReload={onReload} />
          ) : (
            amenities.error && <ErrorNotice message={amenities.error} onRetry={() => void amenities.save()} />
          )}

          {amenities.canEdit && (
            <div className={surface.actions}>
              <button type="button" className={button.primary} onClick={() => void amenities.save()} disabled={!amenities.isDirty || saving} aria-busy={saving}>
                {saving ? 'Saving…' : 'Save amenities'}
              </button>
              {amenities.isDirty && (
                <button type="button" className={button.secondary} onClick={amenities.reset} disabled={saving}>
                  Discard changes
                </button>
              )}
              <span role="status" className={notice.success}>
                {amenities.status === 'saved' && !amenities.isDirty ? 'Amenities saved.' : ''}
              </span>
            </div>
          )}
        </>
      )}
    </RoomSection>
  )
}
