import { useId } from 'react'

import { cx } from '@/utils/cx'

import { imageUploaderStyles as s } from './ImageUploader.styles'
import type { ImageUploaderProps, UploaderImage, UploaderTileState } from './types'
import { describeTypes, formatMegabytes, useImageUploader } from './useImageUploader'

function DefaultTile({ image, state }: { image: UploaderImage; state: UploaderTileState }) {
  return (
    <>
      <img src={image.src} alt={image.alt} className={s.image} loading="lazy" />
      {state.isCover && <span className={s.cover}>Cover</span>}
    </>
  )
}

/**
 * Photo gallery uploader: the photos in order (the first is the cover and shows larger), add by
 * picker or drag and drop, move earlier / later, make cover, remove. Files are checked for type,
 * size and count before `onUpload`; the upload itself is the consumer's callback.
 */
export function ImageUploader(props: ImageUploaderProps) {
  const {
    label,
    headingLevel = 3,
    images,
    maxImages,
    maxBytes,
    acceptedTypes,
    onRemove,
    onReorder,
    disabled,
    disabledReason,
    pending = [],
    busyIds = [],
    renderImage,
  } = props
  const titleId = useId()
  const uploader = useImageUploader(props)
  const Heading = headingLevel === 2 ? 'h2' : 'h3'
  const editable = !disabled && Boolean(onReorder || onRemove)

  return (
    <section className={s.root} aria-labelledby={titleId} aria-busy={uploader.isUploading || busyIds.length > 0}>
      <div className={s.header}>
        <Heading id={titleId} className={s.title}>
          {label}
        </Heading>
        <span className={s.rules} aria-live="polite">
          {describeTypes(acceptedTypes)}, up to {formatMegabytes(maxBytes)} each.{' '}
          <strong className={s.count}>
            {uploader.used} of {maxImages}
          </strong>
        </span>
      </div>

      {images.length === 0 && pending.length === 0 && disabled ? (
        <p className={s.empty}>No photos yet.</p>
      ) : (
        <ul className={s.grid}>
          {images.map((image, index) => {
            const busy = busyIds.includes(image.id)
            const state: UploaderTileState = {
              index,
              isCover: index === 0,
              busy,
              canMoveEarlier: !disabled && !busy && index > 0,
              canMoveLater: !disabled && !busy && index < images.length - 1,
            }
            const name = `photo ${index + 1}`
            return (
              <li key={image.id} className={cx(s.tile, state.isCover && s.coverTile, busy && s.tileBusy)} aria-busy={busy}>
                {renderImage ? renderImage(image, state) : <DefaultTile image={image} state={state} />}
                {editable && onRemove && (
                  <button type="button" className={s.remove} onClick={() => onRemove(image.id)} disabled={busy} aria-label={`Remove ${name}`}>
                    Remove
                  </button>
                )}
                {editable && onReorder && (state.canMoveEarlier || state.canMoveLater) && (
                  <span className={s.controls}>
                    {state.canMoveEarlier && (
                      <button type="button" className={s.control} onClick={() => uploader.move(image.id, -1)} aria-label={`Move ${name} earlier`}>
                        Earlier
                      </button>
                    )}
                    {state.canMoveLater && (
                      <button type="button" className={s.control} onClick={() => uploader.move(image.id, 1)} aria-label={`Move ${name} later`}>
                        Later
                      </button>
                    )}
                    {!state.isCover && (
                      <button type="button" className={s.control} onClick={() => uploader.makeCover(image.id)} aria-label={`Make ${name} the cover`}>
                        Make cover
                      </button>
                    )}
                  </span>
                )}
              </li>
            )
          })}

          {pending.map((name, index) => (
            <li key={`pending-${index}-${name}`} className={s.pendingTile}>
              <span className={s.spinner} aria-hidden="true" />
              <span>Uploading {name}…</span>
            </li>
          ))}

          {!disabled && uploader.remaining > 0 && (
            <li className="contents">
              <button
                type="button"
                {...uploader.dropzoneProps}
                className={cx(s.addTile, uploader.dragActive ? s.addActive : s.addIdle)}
                onClick={uploader.openPicker}
                disabled={!uploader.canAdd}
                data-testid="image-dropzone"
              >
                {images.length === 0 ? 'Add photos' : 'Add more'}
                <span className={s.addHint}>Pick several at once, or drop them here</span>
              </button>
              <input {...uploader.inputProps} className={s.hiddenInput} aria-label={`Choose ${label.toLowerCase()} to upload`} />
            </li>
          )}
        </ul>
      )}

      {disabled && disabledReason && <p className={s.notice}>{disabledReason}</p>}
      {!disabled && uploader.remaining === 0 && pending.length === 0 && (
        <p className={s.notice}>That’s the most photos a room can have. Remove one to add another.</p>
      )}

      {uploader.rejected.length > 0 && (
        <div className={s.rejected}>
          {uploader.rejected.map((file, index) => (
            <span key={`${index}-${file.name}`} role="alert" className={s.rejectedLine}>
              {file.reason}
            </span>
          ))}
          <button type="button" className={s.dismiss} onClick={uploader.clearRejected}>
            Dismiss
          </button>
        </div>
      )}
    </section>
  )
}
