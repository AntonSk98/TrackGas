# Proposal

## Why

The Dashboard mixes 24-hour projections with consumption calculated for the actual time between meter readings. Showing only projections makes its numbers consistent and removes an unnecessary mode switch.

## What Changes

- Show the existing 24-hour projection in the Dashboard chart without an interval-consumption switch.
- Sum the available daily projected values for the selected period and for each Dashboard list row. For example, two daily projections of 4 and 6 produce a total of 10.
- Keep the existing Year chart's monthly average daily projections; calculate its total and monthly rows from the underlying daily projections, not by adding monthly averages.
- Use daily temperature means throughout the Dashboard and identify projected totals as estimates.
- Preserve meter readings, History, reading management, data exchange, and weather storage and synchronization.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `gas-consumption-tracking`: Replace Dashboard interval-mode and absolute-amount presentation with 24-hour projections and sums of available daily projections.
- `average-temperature`: Use daily temperature means for Dashboard presentation without a mode-dependent source.

## Impact

- Dashboard projection, chart, rows, UI state, English/German labels, and related JVM tests.
- No reading or temperature data migration, CSV format change, or new dependency. History remains unchanged.
