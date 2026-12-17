import { cx } from '@/utils/cx'

import { inAppClick } from '../navigation'
import { roomCardStyles as s, toneStyles } from './RoomCard.styles'
import type { RoomCardProps, RoomCardState } from './types'
import { useRoomCard } from './useRoomCard'

export function RoomStatusBadge({ status, large = false }: { status: RoomCardState['status']; large?: boolean }) {
  return (
    <span className={cx(large ? s.badgeLarge : s.badge, toneStyles[status.tone])} title={status.hint || undefined}>
      {status.label}
    </span>
  )
}

interface TemplateProps {
  state: RoomCardState
  href?: string
  onSelect?: (roomId: string) => void
  actions?: RoomCardProps['actions']
  headingLevel: 1 | 2 | 3
}

const headings = { 1: 'h1', 2: 'h2', 3: 'h3' } as const

function RowTemplate({ state, href, onSelect, actions, headingLevel }: TemplateProps) {
  const r = s.row
  const Heading = headings[headingLevel]
  const where = [state.branchName, state.summary].filter(Boolean).join(', ')

  return (
    <article className={cx(r.root, state.selected && r.selected)} aria-label={state.title}>
      {state.cover ? (
        <div className={r.media}>
          <img src={state.cover.src} alt={state.cover.alt} className={r.image} loading="lazy" />
        </div>
      ) : (
        <div className={r.placeholder}>No photos yet</div>
      )}
      <div className={r.body}>
        <Heading className={r.title}>
          {href ? (
            <a
              href={href}
              className={r.link}
              onClick={onSelect ? inAppClick(() => onSelect(state.room.id)) : undefined}
              aria-current={state.selected ? 'page' : undefined}
            >
              {state.title}
            </a>
          ) : (
            state.title
          )}
        </Heading>
        <span className={r.meta}>{where}</span>
        <span className={r.meta}>{state.amenityLabels.length > 0 ? state.amenityLabels.join(', ') : 'No amenities listed'}</span>
        {state.statusReason && <span className={r.reason}>Not published: {state.statusReason}</span>}
      </div>
      <span className={r.cell}>
        {state.imageCount} {state.imageCount === 1 ? 'photo' : 'photos'}
      </span>
      <span className={r.cellStack}>
        <RoomStatusBadge status={state.status} />
        {actions && <span className={r.actions}>{actions}</span>}
      </span>
    </article>
  )
}

function SummaryTemplate({ state, actions, headingLevel }: TemplateProps) {
  const m = s.summary
  const Heading = headings[headingLevel]
  return (
    <div className={m.root}>
      <div className={m.top}>
        <div className={m.titleBlock}>
          <Heading className={m.title}>{state.title}</Heading>
          <p className={m.meta}>{[state.branchName, state.summary].filter(Boolean).join(' · ')}</p>
        </div>
        <RoomStatusBadge status={state.status} large />
      </div>
      {state.status.hint && <p className={m.hint}>{state.status.hint}</p>}
      {state.statusReason && <p className={m.reason}>Not published: {state.statusReason}</p>}
      {actions && <div className={m.actions}>{actions}</div>}
    </div>
  )
}

/**
 * Headless business component (FE-U01): one derived state (`useRoomCard`) with two built-in
 * presentations, `row` for the rooms list and `summary` for the room's own page, or any custom
 * one through `children`. Consumers own data access, navigation and actions.
 */
export function RoomCard({ room, layout = 'row', branchName = null, selected = false, href, onSelect, actions, headingLevel = 3, children }: RoomCardProps) {
  const state = useRoomCard(room, selected, branchName)
  if (children) return <>{children(state)}</>
  const Template = layout === 'summary' ? SummaryTemplate : RowTemplate
  return <Template state={state} href={href} onSelect={onSelect} actions={actions} headingLevel={headingLevel} />
}
