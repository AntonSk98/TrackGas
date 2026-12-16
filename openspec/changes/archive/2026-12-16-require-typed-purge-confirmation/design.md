# Design

## Context

The existing `PurgeTrackingDataDialog` shows the warning and invokes `TrackerViewModel.purge()`, which checks loading and pending state before starting the repository operation. The dialog is keyed by session and dialog identity; `ReplacementForm` demonstrates saveable text input. See the proposal and delta specification for scope and behavior.

## Goals / Non-Goals

**Goals:**
- Make the extra confirmation survive configuration changes and failed attempts without leaking into a new dialog.
- Prevent a direct or stale confirmation callback from bypassing the input check.

**Non-Goals:**
- Change purge transaction semantics, data scope, or retained preferences.
- Prevent clipboard use or claim that entering a word proves identity.

## Decisions

- Keep the existing responsive dialog and add a single-line text field, initially empty, with saveable state scoped to the current session and dialog. Disable editing during a pending operation. Preserve the value on failure and clear it by discarding the dialog on dismissal or success. This follows the existing form pattern rather than adding a second dialog or persistent storage.
- Match the exact lowercase literal `confirm`, without trimming or case folding. Use localized resources to explain the required word in both languages, without translating the word itself; keep the required token and instructions consistent. Disable the destructive button unless the input matches and existing readiness conditions hold.
- Pass the current input and dialog/session identity to the purge submission handler and check both against the active dialog before creating a request. A UI-only disabled button would not guard direct or stale calls. Keep all existing load, pending, transaction, completion, and retry guards.
- Adapt existing view-model tests to any changed submission signature and verify the confirmation behavior manually in both languages and across recreation. Do not introduce new frontend tests or a UI test framework.

## Risks / Trade-offs

- [Exact matching rejects capitalization or extra spaces] -> Show the required literal clearly, disable confirmation until it matches, and avoid automatic keyboard capitalization.
- [Restored text could authorize a different dialog] -> Scope saved input to the existing session and dialog identity and verify reopening starts empty.
- [Input and submission checks diverge] -> Use the same exact matching rule in both places and manually verify rejected and accepted submissions.
