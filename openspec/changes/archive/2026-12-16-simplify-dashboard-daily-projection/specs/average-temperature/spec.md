# Spec Delta

## MODIFIED Requirements

### Requirement: Durable local temperatures
The app SHALL persist one interval mean per consecutive same-installation reading interval and one full-calendar-day mean per covered consumption date for the saved location. Both kinds of mean SHALL remain available offline; Dashboard SHALL display the daily means. Raw hourly weather SHALL NOT be persisted, and interval means SHALL NOT be stored for synthetic readings or cross-installation intervals.

#### Scenario: Restart
- **WHEN** the app restarts after interval and daily means have been fetched
- **THEN** Dashboard displays the available daily means without fetching completed data again and stored interval means remain available

#### Scenario: One-day interval storage
- **WHEN** hourly weather for two readings exactly 24 hours apart contains all 24 required samples
- **THEN** one interval mean is stored for that pair and none of the 24 samples is persisted

#### Scenario: Daily means are shared by date
- **WHEN** a covered consumption date has a stored daily mean
- **THEN** every Dashboard projection of that date uses the same date-keyed mean rather than duplicating it per reading interval

### Requirement: Mean temperature aggregation
Each covered consumption date SHALL use its full-calendar-day temperature mean. Rows, chart buckets, and the selected period SHALL average known values by covered-date count, ignoring missing temperatures and uncovered dates. A bucket without known values SHALL show none.

#### Scenario: Weekly row mean
- **WHEN** a week row has three covered dates with daily means of 4, 6, and 8 degrees Celsius
- **THEN** the row shows a mean of 6 degrees Celsius

#### Scenario: Weekly row mean in Daily projection
- **WHEN** a week row has three covered dates with daily means of 4, 6, and 8 degrees Celsius
- **THEN** the row shows a mean of 6 degrees Celsius

#### Scenario: Year month mean
- **WHEN** October has two covered dates with daily temperatures of 8 and 10 degrees Celsius
- **THEN** the Year view shows October at 9 degrees Celsius

#### Scenario: Bucket without data
- **WHEN** a row's covered dates have no daily means
- **THEN** that row shows no temperature

#### Scenario: Unequal interval lengths
- **WHEN** one reading interval contributes three covered dates and another contributes one, with daily means of 4, 4, 4, and 8 degrees Celsius respectively
- **THEN** a bucket containing those four dates shows 5 degrees Celsius, not an unweighted mean of interval means

#### Scenario: Clip an interval at a period boundary
- **WHEN** an interval projects to three covered dates but only one belongs to the selected period
- **THEN** only that date's daily mean contributes to the period's temperature aggregation

### Requirement: Mean temperature between charts
When the selected period has known daily temperatures for covered consumption dates, the Dashboard SHALL show their covered-date-weighted mean between the consumption and temperature charts, and each consumption row SHALL show its corresponding mean in degrees Celsius with the active locale's number format. Without any known daily temperature, no temperature text is shown.

#### Scenario: Period average between charts
- **WHEN** the selected week has three covered dates with daily means of 4, 6, and 8 degrees Celsius
- **THEN** the text between the consumption and temperature charts shows a mean of 6 degrees Celsius

#### Scenario: Period average in Daily projection
- **WHEN** the selected week has three covered dates with daily means of 4, 6, and 8 degrees Celsius
- **THEN** the text between the consumption and temperature charts shows a mean of 6 degrees Celsius

#### Scenario: No temperatures
- **WHEN** the selected period has no known daily temperatures
- **THEN** no temperature text is shown and gas projections and totals are unchanged
