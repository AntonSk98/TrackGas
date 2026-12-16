# Proposal

## Why

The existing purge dialog allows irreversible deletion with a single button press. Requiring a typed confirmation reduces accidental purges while retaining the familiar warning and workflow.

## What Changes

- Add a confirmation field to the existing purge dialog and require the literal word `confirm` before the purge action can be submitted.
- Explain the required word in English and German; retain the existing warning, cancel action, loading, failure, and pending behavior.
- Keep the existing definition and effects of a tracking-data purge unchanged; this is not a factory reset.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `gas-consumption-tracking`: Require typed confirmation before the existing tracking-data purge can be submitted.

## Impact

- The purge dialog, its confirmation handling, English and German string resources, and related checks.
- No change to the repository's purge transaction, data scope, or retained app settings.
