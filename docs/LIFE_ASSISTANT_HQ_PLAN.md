# Life Assistant HQ — Implementation Plan

## Project
A private, local-first Android personal organisation app based on the Flux project.

## Constraints
- Preserve upstream Flux history and license notices.
- Develop on the `life-assistant-hq` branch; do not modify `master` directly.
- Local storage is the primary storage model.
- Backups are manual and user-initiated.
- Core functions must work offline.
- Do not remove existing user data or silently change backup formats.

## Planned stages
1. Establish a reproducible baseline Android build.
2. Inspect and document the existing database, backup/import/export, navigation, and workspace models.
3. Rename app branding and package identity safely, retaining a separate install from Flux.
4. Implement the Today dashboard and date-scoped daily checklist.
5. Verify recurring task instances and historical completion.
6. Improve calendar, journal, notes, events, and document attachment workflows.
7. Evaluate PocketPal local API integration.
8. Test manual backup and full restore, including attachments.
9. Build and test a release APK.

## Acceptance criteria
- Offline core operation.
- No loss of existing records.
- Independent daily task instances.
- Reliable manual backup and restore.
- Date/time display in dd/MM/yyyy and 24-hour format.
- A successful clean Android build and installation test.

## Current status
- Fork created: `lord1-stack/Flux`.
- Development branch: `life-assistant-hq`.
- Baseline build validation: pending.
