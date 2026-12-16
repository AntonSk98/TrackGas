# Tasks

## 1. Typed purge confirmation

- [x] 1.1 Add an initially empty, dialog-scoped saveable confirmation field and English/German instructions to the existing purge dialog; manually verify the existing warning and cancel action remain visible and the word `confirm` is shown in both languages.
- [x] 1.2 Gate the purge button on exact lowercase `confirm` and the existing ready/non-pending conditions; manually verify empty, partial, capitalized, and extra-character inputs cannot submit, while the exact word enables a separate purge press.
- [x] 1.3 Pass the input and current session/dialog identity to the submission handler and reject mismatches before creating a request; adapt existing view-model tests for the changed signature and run `.\gradlew.bat :app:testDebugUnitTest --tests "*TrackerViewModelTest"`.
- [x] 1.4 Preserve the current value through rotation and failed or pending purge, disable editing while pending, and discard it on dismissal or success; manually verify retry, rotation, cancel/reopen, and no duplicate purge.

## 2. Integration

- [x] 2.1 Build the app with `.\gradlew.bat :app:assembleDebug` and manually verify a confirmed purge retains the existing deletion scope, success behavior, and app language.
