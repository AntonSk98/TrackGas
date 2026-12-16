# Design

## Context

History previously loaded pages of readings to discover month headings. With expandable sections this can load readings for months the user never opens. Load the month index separately, then fetch the complete contents of each expanded month.

## Decisions

- Query distinct recorded months in descending order without loading reading rows. Load all readings and the predecessor context needed for estimates for an expanded month. The newest month opens and loads automatically on a fresh session.
- Cache successfully loaded months for the current History session. Independent month loading and retry states keep a failure in one section from hiding other sections. Expanding a failed section allows retry without reloading successful sections.
- Preserve saveable expansion choices through navigation and configuration changes. After a committed mutation, invalidate the index and month caches, reload the index, and reload currently expanded months that still exist.
- Continue to use the existing Material appearance, chronological ordering, estimates, meter markers and reading actions. No persisted data migration or new dependency is required.

## Trade-offs

Each expanded month is loaded in full, including unusually large months. The lightweight month index is loaded independently so older headings remain reachable without fetching readings from collapsed months.
