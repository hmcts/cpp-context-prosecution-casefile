# Plan: DD-44052

**Branch**: `dev/DD-44052-spi-add-defendant-migrated-case` off `team/libra4 @ d7b0bebe` · **Requirements**: [requirements.md](requirements.md)

## Cause
`PCF` = `ProsecutionCaseFile.java`; line numbers at `d7b0bebe`.

- `MigratedCaseRecorded` (PCF:1322) sets `prosecutionReceived = true`. So an SPI message always goes to `addDefendants` → `prosecution-defendants-added` → progression `add-defendants-to-court-proceedings`, and no second case is created.
- That mutator never sets `initiationCode`, `caseDetails` or `channel`, and the migrated case is not in the viewstore, which causes:

| # | Where | Failure |
|---|---|---|
| F1 | `shouldCaseBeRejectedBasedOnInitiationCode` PCF:607 | NPE (confirmed on STE21) |
| F2/F3 | `addDefendants` PCF:856, :879 | channel null: invalid defendants not filtered out; event `channel` (required) missing |
| F4 | `isSummonsCase` PCF:889 | NPE on `caseDetails` |
| F6 | `ProsecutionReceivedListener.prosecutionDefendantsAddedReceived` | NPE: case not in viewstore |
| F7 | `receiveErrorCorrections` PCF:366 | NPE when correcting a held defendant |
| F8 | error screen (viewstore) | a held defendant's case has no row, so the case's defendants are missing |

## Design
No new command or event. Optional fields only, so stored events still replay.

| # | Change | Fixes |
|---|---|---|
| 1 | Initiation-code check null-safe (SJP still rejected) | F1 |
| 2 | `isSummonsCase` false when `caseDetails` is null | F4 |
| 3 | `addDefendants` uses the incoming channel when the case has none | F2, F3 |
| 4 | `migrated-case-recorded` carries initiation code, originating organisation, prosecutor, and each defendant's date of birth and offences (new `migrated-case-offence.json`); the processor maps them from progression | F7, F8 |
| 5 | Aggregate sets `caseDetails` from that event (`initiationCode` left unset, so SPI routing is unchanged) → corrections work | F7 |
| 6 | Listener subscribes to `migrated-case-recorded` and saves the case and defendants via `ProsecutionReceivedToCase`; shared `MigratedCaseMapper` | F8, F6 |
| 7 | `case_details.migration_source_system_name` (Liquibase 037); URN queries skip migrated rows, so URN lookups (CPS serve forms) are unchanged | — |
| 8 | Guards kept for a case without `caseDetails` or a viewstore row | F6, F7 |

| Layer | Touched |
|---|---|
| Command side | Yes: 1, 2, 3, 5; command schema and handler (4) |
| Listener | Yes: 6, 7, 8; new subscription and schema |
| Processor | Yes: `ProsecutionCaseToRecordMigratedCaseConverter` maps the new fields (4); `ProsecutionDefendantsAddedEventProcessor` unchanged |

An `S` (summons) message takes the existing summons-application route; on approval the defendants are added to the existing case. Unchanged by this ticket (Q9).

Known limitation: a corrected defendant is re-validated against the migrated case's details, not the SPI message's (Q8).

## Tests
- **Aggregate** (`ProsecutionCaseFileTest`, `ProsecutionCaseFileMigratedCaseTest`):
  - AC1–AC4: migrated case with 1 or 2 defendants, SPI adds 1 or 2 → added with channel SPI; never `CcCaseReceived`;
  - migrated defendants unchanged;
  - resend, or a migrated defendant in the message → duplicate only;
  - invalid defendant held, valid one added;
  - held defendant corrected → added to the existing case, resolved case has a court location;
  - case recorded without case details → correction emits nothing;
  - offences and date of birth held on migrated defendants;
  - `J` → unsupported; `S` → parked;
  - regressions: SPI, SJP and CPPI cases that weren't migrated.
- **Handler, processor converter** (incl. JSON nulls), **listener** (`ProsecutionReceivedListenerTest`, `MigratedCaseRecordedToProsecutionTest`), **repository** (`CaseDetailsRepositoryTest`: URN queries skip migrated rows).
- **IT** (`RecordMigratedCaseIT`):
  - 1 or 2 migrated defendants × adding 1 or 2, plus a resend; each asserts the add to progression and **no** `initiate-court-proceedings`;
  - migrated case and defendants readable from the viewstore;
  - held SPI defendant on a migrated case: error screen lists the migrated defendant; after correction it is added to the existing case;
  - ejected and migrated case on one URN: URN lookup returns the ejected case.
- **Results**: unit 1535 run, 0 failures, 12 skipped; IT 253 run, 0 failures, 2 skipped.
