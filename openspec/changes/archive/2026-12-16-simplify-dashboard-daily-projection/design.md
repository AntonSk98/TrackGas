# Design

## Context

`dailyConsumptionRates` already maps covered dates to timestamp-normalized rates. `Dashboard` and `weeklyRows` currently derive absolute amounts, while `ChartProjection` chooses between those amounts and daily rates. Year chart bars are monthly means of eligible daily rates. Temperature presentation selects interval or daily means with the chart mode.

## Goals / Non-Goals

**Goals:** Use one daily-rate source for Dashboard values and remove mode-specific presentation and state without changing saved data.

**Non-Goals:** Change History, timestamp normalization, weather fetching or persistence, CSV exchange, or the Year chart's monthly-average semantics.

## Decisions

- Aggregate the unrounded date-keyed rates over the selected period and each displayed row's clipped range. Represent absence separately from a zero sum. This keeps totals consistent across Week, Month and Year, unlike summing Year chart bars, which are monthly averages rather than daily values.
- Retain the existing daily chart calculation, including Year monthly means, date gaps, and inspection. Remove the absolute chart branch and switch/state wiring where no longer used. Preserve unrelated interval calculations where still consumed instead of deleting shared behavior blindly.
- Use the daily temperature map for chart, period mean, and rows. Keep existing interval weather synchronization and storage unchanged; removing it would be a separate behavioral and data-lifecycle change.
- Identify sums as estimates in localized text and accessibility semantics. Their sum is a projected amount, not the actual metered period consumption; do not label it as a 24-hour rate.

## Risks / Trade-offs

- A Year bar is a monthly average while its row is a monthly sum → retain rate units on the chart and use distinct estimated-total labeling for sums.
- Existing mode tests and specs encode absolute values → replace affected assertions and reconcile dependent requirements, while preserving coverage for History and reading storage.
- Period boundaries, missing days and replacement baselines can expose false totals → aggregate eligible rates within the exact range and preserve the distinction between no data and zero.

## Migration Plan

No persisted data or schema changes are needed. Releasing the UI switches to projections immediately; rollback restores the old presentation using the same readings and weather data.
