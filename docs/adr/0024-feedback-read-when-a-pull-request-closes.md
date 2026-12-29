# 0024. Feedback on inline comments, read when a pull request closes

- Status: Accepted
- Date: 2026-12-24

## Context

The Metrics tab shows how many inline comments people accepted or rejected ([ADR 0023](0023-hand-written-charts-with-tables.md)), but nothing filled those counters yet. People already react to a review comment with 👍 or 👎, and they resolve its thread when they have dealt with it. FirstPass has to read those signals, decide on one verdict per comment, and count it without counting anything twice.

Facts from GitHub's documentation shape the design:

- [Create a review for a pull request](https://docs.github.com/en/rest/pulls/reviews#create-a-review-for-a-pull-request) returns the review and its `id`, not the ids of the comments it created. [List comments for a pull request review](https://docs.github.com/en/rest/pulls/reviews#list-comments-for-a-pull-request-review) returns them, with `path`, `line`, `start_line`, `body` and `html_url`. Its order is not documented, and `line` is not always set.
- [List review comments on a pull request](https://docs.github.com/en/rest/pulls/comments#list-review-comments-on-a-pull-request) returns up to 100 comments per page, each with a `reactions` field that counts every reaction, `+1` and `-1` included. [List reactions for a pull request review comment](https://docs.github.com/en/rest/reactions/reactions#list-reactions-for-a-pull-request-review-comment) lists them one comment at a time.
- Whether a thread is resolved only shows in the GraphQL API: [`PullRequestReviewThread`](https://docs.github.com/en/graphql/reference/objects#pullrequestreviewthread) has `isResolved` and its `comments`. A [`PullRequestReviewComment`](https://docs.github.com/en/graphql/reference/objects#pullrequestreviewcomment) has `fullDatabaseId`, the REST id, as a `BigInt` encoded as a string. `reviewThreads` takes at most 100 threads per page. An installation has 5,000 points per hour ([rate limits](https://docs.github.com/en/graphql/overview/rate-limits-and-query-limits-for-the-graphql-api)).
- The three REST calls need the **Pull requests** read permission ([permissions for GitHub Apps](https://docs.github.com/en/rest/authentication/permissions-required-for-github-apps)), which the app already has. That page does not cover GraphQL.

## Decision

**At publication.** When GitHub accepts a review with inline comments, the worker lists that review's comments and finds the one GitHub created for each comment sent: same path and lines, then the same body, then the order of the list. Each inline finding keeps its comment's id and address. This is best effort: if GitHub cannot list them, the review stays published and those comments get no link and no feedback, rather than the job failing and publishing the review twice.

**At closing.** When a pull request closes, the worker reads the thumbs of its review comments from the REST list and the resolved threads from GraphQL, then gives each comment FirstPass published one verdict:

- more 👍 than 👎: accepted;
- more 👎 than 👍: rejected, even when the thread was resolved, because the votes win;
- tied votes, none at all included: accepted if the thread is resolved, no feedback otherwise;
- a comment GitHub no longer has: no feedback.

Each finding's verdict is written first, only if the finding still has the verdict that was read. The difference is then added to the accepted and rejected counters of the UTC day the review started, and reviews are counted on the day they started too. A crash in between leaves a verdict uncounted, never counted twice. A replayed job changes nothing. A pull request reopened and closed again is read again, and a verdict that changed moves from one counter to the other.

Only the verdict is stored, never who reacted. Nothing is read for a suspended installation, and GitHub is not called when no review of the pull request has a linked comment.

## Alternatives considered

- **One reactions call per comment.** It lists who reacted, which FirstPass does not need, and costs one call per comment. The `reactions` field gives the counts for a hundred comments per call.
- **A resolved thread wins over the votes.** A thread is also resolved to dismiss a comment, so it says less than an explicit 👎.
- **Count the feedback on the day of the closing.** A day could then show more accepted comments than comments posted that day. On the review's day, the acceptance rate of a period stays a share of the comments posted in it.
- **Match the comments only at closing, from the review id.** A comment's `line` may be missing by then, after new pushes. Matching right after publication is reliable, and it gives the dashboard a link to each comment while the pull request is open.
- **Match by order alone.** The order of the list is not documented.

## Consequences

- Positive: the acceptance rate on the Metrics tab gets real data, with no new permission for the REST calls and no new AWS service.
- Positive: replays and reopenings keep the counters right, and each inline finding has a link to its comment for the dashboard.
- Negative: one more GitHub call per published review with inline comments. A closing costs one REST call per hundred comments, one GraphQL call per hundred threads, one index query and one query per review with inline comments, then one write per changed verdict and one per day.
- Negative: reactions given after the closing are not read until the pull request is closed again.
- Negative: whether GraphQL accepts the installation token with the current permissions is not in the documentation. The first closing on the sandbox repository confirms it. Until then, a refusal fails the closing job, which is retried and then goes to the dead-letter queue.
- Negative: two comments at the same place whose bodies GitHub changed are matched in the order of the list, so their links could be swapped.
