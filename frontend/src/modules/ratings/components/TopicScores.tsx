import { useState } from 'react'

import { Tabs } from '@/headless'

import type { RatingTopic, TopicKey } from '../hooks/useRatings'

const topicLabel: Record<TopicKey, string> = { FRIENDLINESS: 'Friendliness', SERVICE: 'Service', ROOM: 'Room' }

const score = (average: number | null) => (average === null ? '–' : average.toFixed(1))

/** "Scores by topic": one row per topic; picking a row shows what guests said about it. */
export function TopicScores({ topics }: { topics: readonly RatingTopic[] }) {
  const [selected, setSelected] = useState<string>(topics[0]?.key ?? '')
  if (topics.length === 0) return null

  return (
    <section aria-labelledby="topics" className="card flex flex-col gap-1 px-5 py-4">
      <h2 id="topics" className="font-display text-lg font-bold">
        Scores by topic
      </h2>
      <Tabs
        label="Scores by topic"
        vertical
        selected={selected}
        onChange={setSelected}
        classNames={{
          list: 'flex flex-col text-sm',
          tab: 'flex cursor-pointer items-center gap-3 border-b border-dashed border-line py-2.5 text-left last:border-b-0 data-[selected]:font-bold focus-visible:outline-2 focus-visible:outline-sage-600',
          panels: 'pt-2',
        }}
        tabs={topics.map((t) => ({
          key: t.key,
          label: (
            <>
              <span className="flex-[0_0_110px] font-semibold">{topicLabel[t.key]}</span>
              <span aria-hidden="true" className="flex h-2 flex-1 overflow-hidden rounded-full bg-sunken">
                <span className="h-2 rounded-full bg-sage-300" style={{ width: `${((t.average ?? 0) / 5) * 100}%` }} />
              </span>
              <span className="flex-[0_0_32px] text-right font-bold tabular-nums">{score(t.average)}</span>
            </>
          ),
          panel: (
            <div className="flex flex-col gap-1.5 text-meta">
              <p className="text-ink-3">
                {topicLabel[t.key]}: {score(t.average)} out of 5 from {t.count} {t.count === 1 ? 'review' : 'reviews'}.
              </p>
              {t.feedback.length > 0 && (
                <ul className="flex flex-col gap-1">
                  {t.feedback.map((f) => (
                    <li key={f.optionCode} className="flex justify-between gap-3">
                      <span>{f.label}</span>
                      <span className="font-semibold tabular-nums">{Math.round(f.percent)}%</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          ),
        }))}
      />
      <p className="mt-1.5 text-meta text-ink-3">Guests score each topic out of 5 when they leave a review.</p>
    </section>
  )
}
