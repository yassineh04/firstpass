# 0022. Pull request commands, for those who can push, answered with a comment

- Status: Accepted
- Date: 2026-12-18

## Context

People need to steer FirstPass on a pull request without the dashboard. They may want a full review after incremental ones ([ADR 0021](0021-incremental-review-of-pull-request-hunks.md)), another try after the AI providers were unavailable, or no more reviews on a pull request that is still moving a lot.

A comment is the natural place for this, and four facts from GitHub's documentation shape the design:

- Comments on a pull request's conversation arrive as [`issue_comment`](https://docs.github.com/en/webhooks/webhook-events-and-payloads#issue_comment) events, which require at least read access to the **Issues** permission. GitHub marks the issue of a pull request with a `pull_request` key.
- Adding a reaction to a comment requires **Issues** write. Posting a comment on a pull request only requires **Pull requests** write, which the app already has ([permissions for GitHub Apps](https://docs.github.com/en/rest/authentication/permissions-required-for-github-apps)).
- [Get repository permissions for a user](https://docs.github.com/en/rest/collaborators/collaborators#get-repository-permissions-for-a-user) answers with `permission`: `admin`, `write`, `read` or `none`. It reports maintain as write and triage as read, and it needs only **Metadata** read.
- On a public repository, anyone can comment. A comment is untrusted input.

## Decision

Four commands, written at the start of the first line of a new comment on a pull request, in any case: `/firstpass review`, `pause`, `resume` and `help`. `/firstpass` alone shows the help. The rest of the comment is ignored.

The webhook handler queues a command job only for a new comment (action `created`) on a pull request, written by an account of type `User`, whose first line holds a known command. The job carries the command's name, the author's login and the pull request, never the text of the comment. Edited comments, comments on issues, comments by bots and unknown commands are dropped there.

The worker runs a command only when all of these hold. Otherwise it does nothing and writes nothing:

- the installation is active and FirstPass reviews the repository;
- the author has `admin` or `write` access, checked with the permissions endpoint;
- the pull request is open.

What each command does:

- **review**: a full review of the current head, now. It ignores what only matters to automatic reviews: a pause, a head already reviewed, a draft, a pull request opened by a bot. It still respects settings that turn reviews off, the size limit and the daily quotas, and it uses the quota like any review. The check run acknowledges the command, and the usual publishing rules apply.
- **pause** and **resume**: record whether new pushes are reviewed, then reply with a comment. Resuming does not start a review: `/firstpass review` does.
- **help**: replies with the list of commands and who can use them.

Replies are written in the repository's review language, mention nobody and link to the page that explains how FirstPass works.

## Alternatives considered

- **Acknowledge with an "eyes" reaction.** It is quieter than a comment, but it needs Issues write, which would also let the app open, edit and close issues. A reply comment needs no permission beyond the ones FirstPass already has, so the reaction is not worth the wider access.
- **Trust the payload's `author_association`.** It says how the author is associated with the repository (owner, member, collaborator), not which access they have. The permissions endpoint answers the actual question for one more call.
- **Tell refused authors why nothing happened.** Anyone could then make the bot write on any public pull request, which turns it into a spam relay. The help text says who can use the commands instead.
- **Review when a pull request is resumed.** It would spend quota on every resume, and a review is one explicit command away.

## Consequences

- Positive: the app gains only Issues read. Nothing from the comment but a command name reaches the queue, the logs or the database.
- Positive: anyone who can push gets a full review on demand, also after an outage, and can stop and restart reviews on one pull request.
- Positive: the dashboard shows the reviews started by a command, with their own trigger.
- Negative: installations made before this change must accept the new permission. Until then, GitHub sends no comment events and commands do nothing.
- Negative: a command costs one or two extra GitHub calls (the author's access, the pull request), and a review on demand counts against the daily quota.
- Negative: a refused or misspelled command gets no answer at all.
