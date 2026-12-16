# Spec Delta

## ADDED Requirements

### Requirement: Typed purge confirmation
The existing tracking-data purge dialog SHALL require the user to enter exactly `confirm` before submitting the purge. The dialog SHALL show a localized instruction identifying that same word in English and German. The purge action SHALL remain disabled when the input does not match, while loading is not ready, or while a purge is pending.

#### Scenario: Open the purge dialog
- **WHEN** the user opens the existing purge dialog
- **THEN** the existing irreversible-deletion warning and cancel action remain visible, the confirmation input is empty, and the purge action is disabled

#### Scenario: Enter the confirmation word
- **WHEN** the user enters exactly `confirm` and tracking data is ready
- **THEN** the purge action becomes available and requires a separate press to start the existing purge

#### Scenario: Invalid or changed input
- **WHEN** the input is empty, incomplete, differs in capitalization, or contains extra characters
- **THEN** the purge action is disabled and no data is deleted

#### Scenario: Localized instructions
- **WHEN** the dialog is displayed in English or German
- **THEN** its instruction is localized and identifies `confirm` as the required word in both languages

#### Scenario: Dismiss and reopen
- **WHEN** the user cancels or dismisses a non-pending purge dialog and later opens it again
- **THEN** data remains unchanged and the new confirmation input is empty

#### Scenario: Rotation or failed purge
- **WHEN** the device rotates with the dialog open or a purge fails
- **THEN** the matching confirmation input and existing failure or pending state remain available without automatically submitting another purge
