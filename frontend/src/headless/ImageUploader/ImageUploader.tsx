import { useState, type ChangeEvent, type ReactNode } from 'react'

import { Spinner } from '@/ui'
import { cx } from '@/utils/cx'

import { uploaderStyles } from './ImageUploader.styles'
import type { ImageUploaderProps, UploaderImage } from './types'
import { FloatingPortal, useMenu } from '../primitives'
import { useImagePicker } from './useImagePicker'

/**
 * Room photos: add several at once (checked for type, size and count before upload), remove,
 * reorder and choose the cover. Every change goes out through callbacks; on phones the ordering
 * buttons fold into a menu so a tile stays readable at 375 px.
 */
export function ImageUploader({
  images,
  limits,
  onAdd,
  onRemove,
  onMove,
  editable = true,
  busy = false,
  note,
  errors = [],
  subject = 'this room',
  className,
}: ImageUploaderProps) {
  const pick = useImagePicker(limits, images.length)
  const [refusals, setRefusals] = useState<string[]>([])
  const canAdd = editable && images.length < limits.maxCount
  const maxMb = Math.round(limits.maxBytes / (1024 * 1024))

  const handleFiles = (event: ChangeEvent<HTMLInputElement>) => {
    const files = Array.from(event.target.files ?? [])
    event.target.value = ''
    if (files.length === 0) return
    const { accepted, rejected } = pick(files)
    setRefusals(rejected.map((rejection) => rejection.message))
    if (accepted.length > 0) onAdd(accepted)
  }

  const lines: ReactNode[] = [...refusals, ...errors]

  return (
    <div className={cx(uploaderStyles.root, className)}>
      <p className={uploaderStyles.meta}>
        {`JPEG or PNG, up to ${maxMb} MB each. `}
        <strong className={uploaderStyles.metaCount}>{`${images.length} of ${limits.maxCount}`}</strong>
      </p>
      <ul className={cx(uploaderStyles.grid, 'm-0 list-none p-0')} aria-label={`Photos of ${subject}`}>
        {images.map((image, index) => (
          <PhotoTile
            key={image.id}
            image={image}
            index={index}
            count={images.length}
            editable={editable}
            busy={busy}
            subject={subject}
            onRemove={onRemove}
            onMove={onMove}
          />
        ))}
        {canAdd && (
          <li className={uploaderStyles.add}>
            Add photos
            <span className={uploaderStyles.addHint}>Pick several at once</span>
            <input
              type="file"
              accept={limits.accept.join(',')}
              multiple
              disabled={busy}
              onChange={handleFiles}
              className={uploaderStyles.file}
              aria-label={`Add photos to ${subject}`}
            />
          </li>
        )}
      </ul>
      <p role="status" className={uploaderStyles.note}>
        {note}
      </p>
      {lines.length > 0 && (
        <ul className={uploaderStyles.errors} role="alert">
          {lines.map((line, index) => (
            <li key={index} className={uploaderStyles.error}>
              {line}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

interface PhotoTileProps {
  image: UploaderImage
  index: number
  count: number
  editable: boolean
  busy: boolean
  subject: string
  onRemove: ImageUploaderProps['onRemove']
  onMove: ImageUploaderProps['onMove']
}

function PhotoTile({ image, index, count, editable, busy, subject, onRemove, onMove }: PhotoTileProps) {
  const isCover = index === 0
  const uploading = image.status === 'uploading'
  const off = busy || uploading
  const position = `photo ${index + 1} of ${subject}`
  // While a change saves, the buttons say so (aria-disabled) but keep focus; a disabled button
  // would drop keyboard focus to the page.
  const guard = (action: () => void) => () => {
    if (!off) action()
  }
  const moves = [
    index > 0 && { label: 'Earlier', name: `Move ${position} earlier`, run: guard(() => onMove(image, index - 1)) },
    index < count - 1 && { label: 'Later', name: `Move ${position} later`, run: guard(() => onMove(image, index + 1)) },
    !isCover && { label: 'Make cover', name: `Make ${position} the cover`, run: guard(() => onMove(image, 0)) },
  ].filter((move): move is Move => Boolean(move))

  return (
    <li className={cx(uploaderStyles.tile, isCover && uploaderStyles.cover, uploading && uploaderStyles.uploading)} aria-busy={uploading || undefined}>
      <img src={image.url} alt={image.alt} className={uploaderStyles.image} loading={isCover ? 'eager' : 'lazy'} />
      {isCover && <span className={uploaderStyles.badge}>Cover</span>}
      {uploading && (
        <span className={uploaderStyles.spinner}>
          <Spinner label="Uploading" />
        </span>
      )}
      {editable && !uploading && (
        <>
          <button type="button" className={cx(uploaderStyles.tileButton, uploaderStyles.remove)} aria-label={`Remove ${position}`} aria-disabled={off || undefined} onClick={guard(() => onRemove(image))}>
            Remove
          </button>
          {moves.length > 0 && (
            <>
              <span className={uploaderStyles.actions}>
                {moves.map((move) => (
                  <button key={move.label} type="button" className={uploaderStyles.tileButton} aria-label={move.name} aria-disabled={off || undefined} onClick={move.run}>
                    {move.label}
                  </button>
                ))}
              </span>
              <MoveMenu label={`Move ${position}`} moves={moves} off={off} />
            </>
          )}
        </>
      )}
    </li>
  )
}

interface Move {
  label: string
  name: string
  run: () => void
}

/** The ordering buttons folded into one menu for phones (hidden from sm up, where the buttons show). */
function MoveMenu({ label, moves, off }: { label: string; moves: Move[]; off: boolean }) {
  const menu = useMenu({ items: moves, onAction: (index) => moves[index]?.run() })

  return (
    <div className={uploaderStyles.menu}>
      <button {...menu.buttonProps} className={uploaderStyles.tileButton} aria-label={label} aria-disabled={off || undefined}>
        Move
      </button>
      {menu.open && (
        <FloatingPortal anchorRef={menu.buttonRef}>
          <div {...menu.menuProps} className={uploaderStyles.menuItems}>
            {moves.map((move, index) => (
              <button key={move.label} type="button" {...menu.itemProps(index)} className={uploaderStyles.menuItem}>
                {move.label}
              </button>
            ))}
          </div>
        </FloatingPortal>
      )}
    </div>
  )
}
