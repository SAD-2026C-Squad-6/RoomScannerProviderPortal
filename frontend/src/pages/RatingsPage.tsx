import { ErrorPage, Tabs } from '@/headless'
import { RatingScores, ReviewList, TopicFeedback, topicLabels, useRatings, type RatingTopic } from '@/modules/ratings'
import { Button, cardStyles, Notice, PageHeader, Spinner, StatusLine } from '@/ui'
import { cx } from '@/utils/cx'

const topics: RatingTopic[] = ['service', 'friendliness', 'room']

/**
 * Guest ratings from Customer Portal: the overall score, each topic with the preset options guests
 * picked, and comments (PP-RATING-S01, M01). Every view and refresh is a live request (U01); when
 * Customer Portal doesn't answer, say so and let the host ask again (U02).
 */
export default function RatingsPage() {
  const ratings = useRatings()
  const unavailableNotice = (
    <Notice
      tone="error"
      actions={
        <Button variant="secondary" size="md" onClick={ratings.refresh}>
          Request again
        </Button>
      }
    >
      Ratings are unavailable right now.
    </Notice>
  )

  let content
  if (!ratings.summary) {
    if (ratings.status === 'loading')
      content = (
        <p role="status" className="m-0 flex items-center gap-3 rounded-panel bg-sunken px-5 py-4 text-sm">
          <Spinner size={18} /> Requesting the latest statistics from the customer site… This can take a few seconds.
        </p>
      )
    else if (ratings.unavailable) content = unavailableNotice
    else if (ratings.error) content = <ErrorPage error={ratings.error} onRetry={ratings.refresh} titleAs="h2" />
  } else {
    content = (
      <>
        {ratings.error && (
          <StatusLine tone="error">
            {ratings.unavailable ? 'Ratings are unavailable right now.' : ratings.error.title} These are the figures received earlier.
          </StatusLine>
        )}
        <div className="flex flex-wrap items-start gap-7">
          <div className="min-w-0 flex-[1_1_320px]">
            <RatingScores summary={ratings.summary} receivedAt={ratings.receivedAt!} refreshing={ratings.refreshing} onRefresh={ratings.refresh} />
          </div>
          <section aria-label="What guests said" className={cx(cardStyles.base, cardStyles.variants.raised, 'min-w-0 flex-[999_1_520px] p-6')}>
            <Tabs
              label="Show"
              variant="underline"
              panelClassName="pt-5"
              tabs={[
                { key: 'comments', label: 'Comments', panel: <ReviewList reviews={ratings.reviews} hasMore={ratings.hasMore} loadingMore={ratings.loadingMore} loadMoreFailed={ratings.loadMoreFailed} onLoadMore={() => void ratings.loadMore()} /> },
                ...topics.map((topic) => ({ key: topic, label: topicLabels[topic], panel: <TopicFeedback topic={topic} rating={ratings.summary!.topics[topic]} /> })),
              ]}
            />
          </section>
        </div>
      </>
    )
  }

  return (
    <div className="flex flex-col gap-6">
      <PageHeader title="Ratings" description="What guests say about your places on the customer site." />
      {content}
    </div>
  )
}
