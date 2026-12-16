# Tasks

## 1. Projection and aggregation

- [x] 1.1 Derive Dashboard totals and daily, weekly, and monthly rows from unrounded eligible daily rates; extend existing JVM projection tests for 4 + 6 = 10, partial periods, cross-boundary intervals, multiple meters, zero versus missing, and rounding.
- [x] 1.2 Keep Year chart bars as covered-day-weighted monthly averages while yearly totals and monthly rows sum daily projections; verify both results with unequal daily rates and partial months in the existing chart tests.

## 2. Dashboard presentation and state

- [x] 2.1 Remove the interval/daily switch and obsolete mode-specific chart and state wiring; show the daily chart and verify fresh launch, period navigation, rotation, and inspection using the existing relevant JVM tests.
- [x] 2.2 Show projected totals and row sums with concise English/German estimated labeling and accessible chart values; verify empty and zero states, localized resources, and layout at narrow and enlarged text sizes.
- [x] 2.3 Use full-day temperature means throughout Dashboard while preserving weather synchronization and storage; update existing temperature/projection tests to verify chart, row, and period mean behavior.

## 3. Integration

- [x] 3.1 Verify that reading edits, History, CSV exchange, and meter replacements retain their existing behavior with focused existing tests, then run the relevant Android build and JVM test tasks.
