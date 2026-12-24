# 0023. Dashboard charts are HTML bars, each with a summary and a table

- Status: Accepted
- Date: 2026-12-23

## Context

The Metrics tab of a repository shows reviews per week, findings by severity and by category, and today's reviews against the daily limit. Every chart must work for people who cannot see it, so each one needs a text summary and the same data as a table. The dashboard also has to meet these requirements:

- WCAG 2.1 AA, including [Reflow](https://www.w3.org/WAI/WCAG21/Understanding/reflow.html): nothing scrolls sideways at 320 CSS pixels or at 200 % zoom.
- [Text spacing](https://www.w3.org/WAI/WCAG21/Understanding/text-spacing.html): text must stay readable when readers change its spacing with their own styles.
- [Non-text contrast](https://www.w3.org/WAI/WCAG21/Understanding/non-text-contrast.html): marks need 3:1 against what surrounds them.
- Light and dark themes, which the dashboard switches with CSS classes.
- English and French labels, some of them long, such as "Maintenabilité" or a range of dates.

The data is small and simple. Each chart compares at most 12 counts, and the quota is a single ratio.

## Decision

The charts are written by hand with HTML and Tailwind classes, without a chart library:

- `BarChart` draws horizontal bars on one shared scale. Each row prints its label and its value, and labels wrap; below 640 pixels, the label goes above its bar.
- `ChartWithTable` wraps a chart with a heading and a sentence that says what it shows. It also offers the same data as a table, behind a native `<details>` element. The drawing itself is hidden from screen readers (`aria-hidden`), which read the sentence and the table instead.
- The quota is a meter with the same sentence that the list of repositories shows.

Marks use one colour per chart, a step of Tailwind's blue for each theme: `blue-700` in light mode and `blue-500` in dark mode. Both reach at least 3:1 against the page and against the meter's track. There are no tooltips: every value is printed beside its bar, and the table holds the rest.

The reader picks the last 4 or 12 weeks. A week is a span of seven UTC days, and the last one ends today, so every week is whole and the API's daily counts add up exactly.

## Alternatives considered

- **Chart.js with vue-chartjs.** Chart.js draws on a canvas, so its text ignores the reader's text spacing and does not wrap at 320 pixels. Its colours are set in JavaScript, not by the theme classes. It would still need the summary and the table, and it adds two dependencies for four bar charts.
- **Hand-written SVG.** SVG text does not wrap, so long labels would need their own layout at each width. HTML wraps them by itself.
- **Calendar weeks.** A week starts on Monday or Sunday depending on the country, and the current week is always cut short. Seven-day spans that end today avoid both problems.
- **Tables shown open.** Four tables under the charts make the page long for everyone. A closed `<details>` keeps one click or key press away, in every browser, with no script.

## Consequences

- Positive: no new dependency. The charts follow the theme, the text size, the zoom and the language like the rest of the dashboard.
- Positive: every value can be read in three ways: printed beside its bar, summed up in a sentence, and listed in the table.
- Negative: the components draw only horizontal bars and a meter. A line chart, for example, would need new work.
- Negative: screen-reader users get the summary first and open the table for the details. The summary names the largest value, so the main point does not need the table.
