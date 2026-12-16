# Spec Delta

## MODIFIED Requirements

### Requirement: Calendar dashboard periods
The dashboard SHALL initially select the current Monday-to-Sunday week in the device's local date. It SHALL offer weekly, calendar-month, and calendar-year views with previous/next navigation and a visible period heading. The heading SHALL show the week range, month and year, or year, with year context kept out of individual bucket labels. Changing view type SHALL select the period containing today. Weekly and monthly views SHALL use daily chart positions; yearly views SHALL use monthly chart positions. All Dashboard gas values SHALL use 24-hour projections or sums of those projections.

#### Scenario: Launch and navigate periods
- **WHEN** the user opens the app on October 26, 2026
- **THEN** Weekly is selected for October 26 through November 1, and Previous selects October 19 through October 25

#### Scenario: Switch view types
- **WHEN** the user switches to Monthly and then Yearly
- **THEN** the app selects October 2026 and then 2026, and navigation advances by a calendar month or year respectively

#### Scenario: Navigate below chart content
- **WHEN** the user views a populated or empty Dashboard period
- **THEN** Weekly/Monthly/Yearly remains above the summary card, while previous/next arrows and the centred date-range heading appear inside the card below the chart or empty message, before any numeric rows, and remain usable in either state

#### Scenario: Device timezone changes during the session
- **WHEN** the device timezone changes while the app process remains alive and the user selects a period type
- **THEN** the selected period contains today in the device's new timezone, without discarding existing readings or resetting the selected tab

#### Scenario: Compact labels with unambiguous year context
- **WHEN** the user views a week, month, or year
- **THEN** chart and row labels show localized weekday names, day numbers, or month names respectively, with the selected year in the period heading rather than repeated on every bucket

#### Scenario: Week crossing a year boundary
- **WHEN** the selected week starts in December and ends in January of the following year
- **THEN** its heading identifies both years, while the individual daily labels remain weekdays

### Requirement: Covered consumption rows
The dashboard SHALL display only buckets containing an eligible daily projection, including known zero. Week views SHALL list covered days and Year views SHALL list covered months. Month views SHALL list calendar weeks (Monday–Sunday, clipped to the selected month) with at least one eligible day. Each row SHALL sum its eligible daily projections before display rounding. Entirely uncovered days, weeks, or months SHALL be omitted.

#### Scenario: Unknown days differ from zero usage
- **WHEN** readings of 100 on October 1 and 100 on October 2 are the only readings
- **THEN** the October weekly row covering October 1–4 shows zero without Unknown labels, weeks with no eligible days are omitted, and the total is zero

#### Scenario: Compact monthly and yearly consumption
- **WHEN** daily projections for October 2, 3, and 4 are each 4 cubic metres
- **THEN** the October dashboard lists one week row of 12 cubic metres and the yearly dashboard lists October with 12 cubic metres

#### Scenario: Fully covered month is compact
- **WHEN** all 31 days of a month have projections
- **THEN** the list shows at most six week rows, the first and last rows are clipped to the month boundaries, and the week rows sum to the projected period total before rounding

#### Scenario: Partially covered week
- **WHEN** only some days of a calendar week have projections
- **THEN** its row sums only those projections, with no value invented for uncovered days

### Requirement: Minimal consumption presentation
Consumption content SHALL show dates or months, projected cubic-metre row sums, a clearly identified estimated period total, and a separately titled daily-projection bar chart above the numeric list. It SHALL NOT display interval-consumption values, coverage counts, or allocation explanations. History and underlying readings remain unchanged.

#### Scenario: Uncluttered skipped-day consumption
- **WHEN** the user views projections derived from readings several days apart
- **THEN** the chart, rows, and estimated total show their numeric values without coverage counts or allocation explanations

#### Scenario: No coverage in selected period
- **WHEN** the user navigates to a period outside all recorded reading intervals
- **THEN** consumption content is empty even if readings exist elsewhere

### Requirement: Aggregate covered consumption across boundaries
Dashboard period and row totals SHALL sum eligible unrounded 24-hour daily projections on dates within their respective ranges, including projections from intervals whose readings lie outside them. Uncovered dates SHALL NOT contribute. Display rounding SHALL occur only after summing, and the resulting amount SHALL be identified as estimated rather than measured consumption.

#### Scenario: Month boundary without an in-month note
- **WHEN** an interval projects 1 cubic metre per day onto each February date
- **THEN** February shows an estimated total of 28 cubic metres and no February meter reading is fabricated

#### Scenario: Non-terminating daily average
- **WHEN** daily projections have more precision than their displayed values
- **THEN** the period and row sums use the unrounded projections rather than adding rounded display values

#### Scenario: Sum available projections
- **WHEN** a selected month contains only two eligible daily projections of 4 and 6 cubic metres
- **THEN** its estimated total is 10 cubic metres, without filling missing dates

### Requirement: Skipped-day allocation and provenance
For a gap of N calendar days, the app SHALL retain the measured interval total and its calendar coverage without extrapolating beyond available intervals. The Dashboard SHALL display timestamp-normalized daily projections rather than measured allocations. No synthetic readings or distribution explanations SHALL appear.

#### Scenario: Three-day gap
- **WHEN** readings are 1000 on October 1 and 1012 exactly 72 hours later on October 4
- **THEN** October 2, 3, and 4 each show a daily projection of 4 cubic metres, with no value inferred for October 5

#### Scenario: Original readings do not become synthetic notes
- **WHEN** skipped days receive daily projections
- **THEN** history still contains only the actual entered readings, not fabricated daily meter notes

### Requirement: Period consumption bar chart
Dashboard SHALL display the existing 24-hour daily projections as daily bars for Week/Month and covered-date-weighted monthly averages for Year. Bars SHALL be date-positioned within the selected range with a zero-based value scale and rate-appropriate units. Missing projections SHALL have no plotted mark, not a zero value. Known zero SHALL remain identifiable.

#### Scenario: Daily and monthly charts agree with values
- **WHEN** October 2, 3, and 4 each have a daily projection of 4 cubic metres
- **THEN** the Month chart plots each day at 4 and the Year chart plots October's daily average at 4, while the October row and total are 12

#### Scenario: Missing coverage is not zero
- **WHEN** only October 2 has a known zero projection
- **THEN** October 2 has an identifiable zero mark, its week row and the estimated total show zero, and uncovered dates have no marks

#### Scenario: Empty or baseline-only data
- **WHEN** there are no eligible projections in the selected period
- **THEN** no chart or numeric total is shown, an explanatory empty state is visible, and period controls and Add remain available

#### Scenario: Narrow monthly chart
- **WHEN** all 31 days are covered in a Month view on a compact screen
- **THEN** all covered marks fit without horizontal chart scrolling, date ticks remain readable without requiring every date label, and the week rows are available in the scrollable list

#### Scenario: Update after reading changes
- **WHEN** a valid reading is added, edited, or deleted
- **THEN** the chart, projected numeric list, and estimated total reflect the same updated snapshot without resetting the selected period or tab

#### Scenario: Preserve precision and accessible values
- **WHEN** eligible daily projections contain fractional values
- **THEN** totals and row sums use unrounded values, and dates and projected values remain accessible without relying on chart color or pixel heights

### Requirement: Inspect consumption bars
Long-pressing a covered bar or known-zero mark SHALL show a tooltip at the chart top, clear of the finger, with its localized weekday (Week), two-digit day (Month), or month name (Year) and projected value. Values SHALL use original unrounded projected amounts and existing localized rounding, never normalized coordinates. Ordinary swipes SHALL navigate pages, including over the chart. Inspection SHALL reset on release, cancellation, or new data/period snapshots.

#### Scenario: Inspect a monthly day
- **WHEN** the user long-presses the October 4 bar with a 4 cubic metre daily projection
- **THEN** the tooltip displays `04` and the approximate value in the active locale

#### Scenario: Inspect a weekly or yearly bar
- **WHEN** the user long-presses a covered bar in Week or Year
- **THEN** the tooltip displays its weekday or month name respectively, with its projected value and no repeated year

#### Scenario: Inspect genuine zero
- **WHEN** the user long-presses a covered known-zero mark
- **THEN** the tooltip shows that bucket's date label and zero, never an unknown bucket or a positive normalized value

#### Scenario: Keep inspection clear of the finger
- **WHEN** the user long-presses a short bar or a zero mark near the chart baseline
- **THEN** the tooltip remains at the top of the chart rather than following the bar height or overlapping the pressing finger

#### Scenario: Navigate after inspection
- **WHEN** the user swipes horizontally outside the chart, drags vertically from the chart, or changes the period or reading snapshot
- **THEN** page navigation and scrolling continue to work and no obsolete tooltip survives the snapshot change

#### Scenario: Switch mode during inspection
- **WHEN** a chart is inspected
- **THEN** only the daily projection is available and no mode switch is shown

### Requirement: Temperature granularity and gaps
Week and Month SHALL plot the full-calendar-day temperature mean for each covered consumption date; Year SHALL plot the covered-date-weighted monthly mean. Buckets without temperature SHALL have no point and the line SHALL NOT bridge them.

#### Scenario: Missing temperature day
- **WHEN** a covered date in the middle of the period has no daily mean
- **THEN** that day has no temperature point and the line is broken there

#### Scenario: Year view
- **WHEN** October has two covered dates with daily temperatures of 8 and 10 degrees Celsius
- **THEN** the Year chart plots October at 9 degrees Celsius

#### Scenario: Multi-day interval
- **WHEN** a reading interval covers three calendar dates
- **THEN** the chart uses each date's full-day mean rather than the interval mean

#### Scenario: Multi-day interval in Daily projection
- **WHEN** one reading interval covers three calendar dates with daily means of 4, 6, and 8 degrees Celsius
- **THEN** those dates use their respective full-day means

### Requirement: Temperature inspection and consumption rows
Long-pressing a consumption bar SHALL show its date and consumption only. Long-pressing a temperature point SHALL show its date and daily temperature only. Each consumption row SHALL show the covered-date-weighted daily temperature mean beside its projected consumption when a value exists.

#### Scenario: Inspect consumption
- **WHEN** the user long-presses a consumption bar for a bucket with a temperature
- **THEN** the tooltip shows the date and consumption without temperature

#### Scenario: Inspect temperature
- **WHEN** the user long-presses a temperature point
- **THEN** the tooltip shows the date and daily temperature in degrees Celsius without consumption

#### Scenario: Consumption row shows mean temperature
- **WHEN** a consumption row has daily temperatures for its covered dates
- **THEN** it shows their covered-date-weighted mean temperature beside consumption

### Requirement: Preserve calendar consumption semantics with timestamps
Observation times SHALL determine weather windows, History's 24-hour estimates, and Dashboard daily projections. Consecutive readings SHALL retain the existing earlier-date-exclusive, later-date-inclusive calendar coverage. A starting value SHALL NOT create a weather interval or daily estimate without two actual readings.

#### Scenario: Morning measurements
- **WHEN** readings are taken on November 6 at 08:00 and November 7 at 08:00
- **THEN** the daily chart shows the interval's normalized rate on November 7 and History retains the recorded readings

#### Scenario: Correct only an observation time
- **WHEN** a valid observation-time edit leaves dates and meter values unchanged
- **THEN** affected interval temperature means are invalidated and History estimates and Dashboard projections are recalculated

#### Scenario: Opening consumption without an interval
- **WHEN** a replacement meter has only its first reading on its start date
- **THEN** no temperature or daily estimate is invented for that reading

### Requirement: Derived history estimate freshness
History estimates SHALL derive from the same committed tracker snapshot as their readings and refresh after committed additions, meter-value or observation-time edits, deletions, imports, and reloads. Failed or cancelled mutations SHALL retain prior estimates. Estimates SHALL remain independent of Dashboard period selection and SHALL NOT be persisted or added to CSV exports.

#### Scenario: Insert and delete a middle reading
- **WHEN** a backdated reading is committed between two readings in an installation
- **THEN** the old estimate is replaced by estimates for the two resulting consecutive pairs, and deleting the middle reading restores the estimate for the remaining pair

#### Scenario: Edit time without changing calendar consumption
- **WHEN** a committed observation-time correction changes an interval's elapsed duration without changing dates or meter values
- **THEN** affected History estimates and Dashboard projections refresh

#### Scenario: Import, restart, and navigation
- **WHEN** valid timestamped readings are imported or restored offline after restart, or the selected Dashboard period changes
- **THEN** History estimates reflect the committed readings regardless of the selected Dashboard period without requiring extra stored or exported fields

#### Scenario: Failed or cancelled edit
- **WHEN** an edit fails to commit or the user cancels it
- **THEN** History retains its estimates from the last committed tracker snapshot

### Requirement: Installation-local estimate availability
A 24-hour estimate SHALL exist only when a reading has a chronological predecessor in its own installation. The first reading in each installation SHALL have no estimate or reserved estimate placeholder. History estimates SHALL NOT bridge installations, create synthetic readings, or extrapolate values onto unobserved dates.

#### Scenario: Empty history and baseline
- **WHEN** the tracker has no readings or a single baseline reading
- **THEN** no 24-hour estimate is displayed and existing empty-history or baseline presentation remains available

#### Scenario: Independent meter replacement
- **WHEN** a new installation has its first reading and another installation already has readings
- **THEN** the new installation's first reading has no estimate even if it is on the replacement date, and its second reading uses only its own predecessor

### Requirement: Timestamp-normalized daily chart values
The Dashboard SHALL use each consecutive same-installation pair's meter difference multiplied by 86,400 and divided by actual elapsed seconds. Its unrounded rate SHALL be projected onto each covered calendar date after the earlier reading through the later reading. Calculation SHALL preserve decimal precision and use absolute observation instants.

#### Scenario: Thirty-nine-hour interval
- **WHEN** readings increase from 1000 on November 6 at 08:00 to 1013 on November 7 at 23:00 without an offset change
- **THEN** the November 7 bar, row, and estimated total show approximately 8 cubic metres, not the 13-cubic-metre interval difference

#### Scenario: Multi-day interval
- **WHEN** readings increase by 12 cubic metres over exactly 72 hours and cover three calendar dates
- **THEN** each of those dates has a daily estimate of 4 cubic metres per day without creating synthetic readings

#### Scenario: Short and fractional intervals
- **WHEN** readings on different recorded dates increase by 7 cubic metres over 10 hours and 30 minutes
- **THEN** the daily projection shows 16 cubic metres per day without truncating elapsed time to whole hours

#### Scenario: Daylight-saving and timezone changes
- **WHEN** an interval crosses a daylight-saving transition or its readings retain different recording timezones
- **THEN** daily normalization uses actual elapsed seconds between absolute instants, including 24 cubic metres per day for a 23-cubic-metre increase over 23 hours

### Requirement: Daily estimate availability
Daily estimates SHALL exist only on dates covered by actual consecutive same-installation readings. A baseline without an observation pair SHALL have no rate and SHALL NOT be mixed into another interval's rate. Missing rates SHALL remain absent and known zero rates SHALL remain inspectable.

#### Scenario: Baseline-only period
- **WHEN** the selected period has no eligible daily projections
- **THEN** the Dashboard shows the localized empty state without a fabricated bar, total, or row

#### Scenario: Opening-only consumption
- **WHEN** the selected period contains only a replacement meter's starting reading
- **THEN** no daily estimate, total, or row is invented

#### Scenario: Opening usage beside an eligible interval
- **WHEN** a replacement date includes an eligible old-meter interval and a new-meter starting reading
- **THEN** the daily projection uses only the old-meter interval's rate and excludes the starting value

#### Scenario: Baselines and independent meters
- **WHEN** readings have no same-installation predecessor or the selected dates are outside all eligible intervals
- **THEN** no daily rate is invented, no interval bridges installations, and no rate is extrapolated onto uncovered dates

#### Scenario: Zero and missing remain distinct
- **WHEN** an eligible interval has equal meter readings while adjacent dates are uncovered
- **THEN** its dates have identifiable, inspectable zero-rate marks and the adjacent dates have no marks

### Requirement: Localized accessible chart mode control
The Dashboard SHALL show the daily-projection chart without a mode switch. Its heading, estimated total, axis, tooltips, and accessibility text SHALL distinguish projected consumption from a measured interval amount in English and German. Daily axes SHALL use cubic metres per day; daily tooltips SHALL show the approximation sign, value, and cubic metres without a per-day suffix. Content SHALL remain usable on narrow screens and with enlarged text.

#### Scenario: German daily presentation
- **WHEN** German Dashboard shows projections
- **THEN** the chart heading is "Tagesprojektion", its axis uses cubic metres per day, and its tooltip shows an approximate cubic-metre value without "/Tag"

#### Scenario: German absolute presentation
- **WHEN** the German Dashboard is shown
- **THEN** no interval-consumption switch or absolute interval chart is displayed

#### Scenario: Absolute presentation
- **WHEN** the Dashboard is shown in English
- **THEN** no interval-consumption switch or absolute interval chart is displayed

#### Scenario: Separate the total from the chart
- **WHEN** projected values are displayed
- **THEN** the estimated period total remains above the separately titled daily chart, with no interval-consumption switch

#### Scenario: Compact accessible layout
- **WHEN** the display is narrow or text is enlarged
- **THEN** headings and values remain readable without clipping or overlap and the projection is available to assistive technology

#### Scenario: Smooth mode transition
- **WHEN** readings or the selected period change
- **THEN** the daily chart and temperature presentation update for the current snapshot without an outgoing mode overlay

### Requirement: Temperature basis label
The Dashboard SHALL label the temperature chart with a concise, localized description of its full-calendar-day temperature basis. The label SHALL be available to assistive technology and SHALL remain associated with the temperature presentation.

#### Scenario: English interval label
- **WHEN** the app language is English
- **THEN** the temperature presentation identifies its values as daily means, not interval means

#### Scenario: German interval label
- **WHEN** the app language is German
- **THEN** the temperature presentation identifies its values as daily means, not interval means

#### Scenario: Daily label
- **WHEN** the Dashboard shows temperature data
- **THEN** the temperature presentation identifies its values as daily means in the active language

## REMOVED Requirements

### Requirement: Chart-only consumption mode selection
**Reason**: The Dashboard no longer displays interval consumption or offers a mode switch.
**Migration**: Show daily projections on every launch and preserve the existing selected period and tab behavior.
