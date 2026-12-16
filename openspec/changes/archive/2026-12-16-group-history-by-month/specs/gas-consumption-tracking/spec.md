# Spec Delta

## ADDED Requirements

### Requirement: Expandable monthly history
History SHALL group readings by their recorded calendar month and year under localized, accessible expandable headings. Months SHALL appear newest first and readings within each month SHALL retain the existing newest-first order. On the first successful load in a fresh session, only the newest month containing readings SHALL be expanded. Users SHALL be able to expand and collapse months independently.

#### Scenario: Browse readings across years
- **WHEN** History contains readings in January 2027, December 2026, and January 2026
- **THEN** the three month-and-year headings appear in that order, only January 2027 is initially expanded, and its readings appear newest first

#### Scenario: Expand and collapse a month
- **WHEN** the user expands a collapsed month or collapses an expanded month
- **THEN** that month's readings appear or hide without changing other months' expansion states or any saved reading

#### Scenario: Reading actions remain available
- **WHEN** the user expands a month containing readings from multiple installations
- **THEN** the existing dates, values, notes, estimates, meter markers, edit action, and delete confirmation remain available as before

#### Scenario: Accessible and localized headings
- **WHEN** History is displayed in English or German or used with assistive technology
- **THEN** each heading identifies its month and year, exposes its expanded or collapsed state, and can be activated with an accessible touch target

#### Scenario: Preserve expansion while navigating
- **WHEN** the user changes month expansion, switches tabs, rotates, or resizes during the same tracker session
- **THEN** the chosen expansion states remain available when History is shown again

#### Scenario: Empty history
- **WHEN** no readings exist
- **THEN** the existing empty-history message is shown without a month heading

### Requirement: On-demand monthly history
History SHALL load the available month headings independently of reading details. It SHALL load all readings for a month when that month is expanded, and SHALL NOT load readings for other collapsed months solely to discover headings. The initially expanded newest month SHALL load automatically.

#### Scenario: Open History after Dashboard startup
- **WHEN** the app starts on Dashboard with a large reading history and the user later opens History
- **THEN** Dashboard becomes ready without waiting for the full History list, and History loads the newest expanded month independently

#### Scenario: Open a month
- **WHEN** the user expands a month that has not been loaded
- **THEN** all readings in that month load in newest-first order together with the context needed for existing estimates

#### Scenario: Reading details across month boundaries
- **WHEN** an expanded month's reading has a predecessor in an earlier month or is its installation's starting reading
- **THEN** it shows the estimate calculated from its actual same-installation predecessor when eligible and the starting-value marker when applicable

#### Scenario: Browse collapsed groups
- **WHEN** History contains readings in older months
- **THEN** their headings are reachable without loading their reading details or expanding other months

#### Scenario: Month load fails
- **WHEN** a month's readings fail to load
- **THEN** other month sections and expansion states remain available and that month can be retried

#### Scenario: Refresh after a reading change
- **WHEN** a reading is added, edited, or deleted and History refreshes
- **THEN** month membership and reading details reflect the committed data, surviving month sections retain their expansion state, and no empty month heading remains

## REMOVED Requirements

### Requirement: Paginated reading history
**Reason**: History now loads readings on demand by expanded month rather than in timeline pages.
**Migration**: Use the on-demand monthly history requirement for incremental loading, reachability, and retry behavior.

### Requirement: Correct history details at page boundaries
**Reason**: Page boundaries no longer determine which History readings are loaded.
**Migration**: Use the on-demand monthly history requirement for predecessor-based estimates and starting-value markers across month boundaries.
