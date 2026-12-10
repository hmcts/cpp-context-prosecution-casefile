# 01 — Requirements

- **Story:** DD-44053. See `00-input-brief.md`.
- **Repo:** `cpp-context-prosecution-casefile` (decided 2026-12-10). Base `team/libra4`.
- **Scope:** SPI adding defendants to a LIBRA case recorded in PCF by `MigratedCaseRecorded`. That covers the
  re-migrated twin of an ejected case, and any other DLRM-migrated LIBRA case.

## Finding

- **Choosing the case already works.** stagingdlrm re-points the URN to the re-migrated case, and SPI resolves
  the URN to it.
- **PCF knows the re-migrated case** through DD-33260, and routes the SPI message to `addDefendants`.
- **The add fails.** `MigratedCaseRecorded` leaves `initiationCode`, `caseDetails` and `channel` null, and the
  SPI update path dereferences them. The first is an NPE at `shouldCaseBeRejectedBasedOnInitiationCode`, so no
  defendant reaches Progression.

## Gaps

| # | Gap | Evidence |
|---|-----|----------|
| G1 | NPE: `this.initiationCode` is null on a migrated stream | `ProsecutionCaseFile.java:523, 607-610` |
| G2 | NPE: `this.caseDetails` is null in `isSummonsCase` | `:860, 889-892` |
| G3 | `this.channel` is null, so SPI defendant errors aren't filtered and the added event has no channel | `:856, 879`; processor `:65` |
| G4 | `MigratedCaseRecorded` carries no initiation code, so the original-vs-update code check (SJP mismatch) can't run for migrated cases | event schema `migrated-case-recorded.json` |
| G5 | No test covers SPI on a migrated case | — |

## Requirements

| ID | Requirement |
|----|-------------|
| FR-1 | An SPI `initiate-cc-prosecution` for a case recorded by `MigratedCaseRecorded` adds the new defendants. It raises `ProsecutionDefendantsAdded` with `channel SPI`, the new defendants, and no exception. |
| FR-2 | Works for 1 new defendant and for 2 or more, on a migrated case with 1 defendant or more than 1 (ticket scenarios 1-4). |
| FR-3 | Defendants already on the migrated case and re-sent by SPI are treated as duplicates and not added again (existing `getDeduplicatedProsecution` behaviour). |
| FR-4 | SPI defendants with validation errors are not added, the same as on a native SPI case. |
| FR-5 | The migrated case's initiation code is recorded: optional `initiationCode` on `record-migrated-case` and `migrated-case-recorded`, taken from Progression's `prosecutionCase.initiationCode`. The SJP-mismatch check then behaves as on a native case. |
| FR-6 | Streams recorded before FR-5, with no initiation code, don't throw. The SJP-mismatch check is skipped when the original code is unknown. |
| FR-7 | The ejected case is untouched: nothing is added to its stream. |
| FR-8 | Native SPI, CPPI, MCC and civil behaviour is unchanged. |

## Decisions

1. **Summons (S) migrated case.** On a native SPI S case, new defendants are parked for summons-application
   approval with the case's `caseDetails`. A migrated case has no `caseDetails` in PCF, and DD-43418 creates
   migrated LIBRA summons directly. **Proposed:** a migrated case is never parked, and its defendants are added
   directly. To confirm with TA/TL, but not blocking.
2. **SPI before re-migration** (URN still on the ejected case): out of scope. The ticket starts after re-migration.

## Acceptance criteria

- **AC-1 (scenarios 1 and 3):** GIVEN a case ejected after SPI acceptance, AND a LIBRA re-migration of the same
  URN recorded in PCF under a new case id, with 1 or more defendants, WHEN SPI sends 1 new defendant for that
  case id, THEN `ProsecutionDefendantsAdded` is raised on the re-migrated case with that defendant and
  `channel SPI`, and Progression is sent `add-defendants-to-court-proceedings` for it. Nothing happens on the
  ejected case.
- **AC-2 (scenarios 2 and 4):** as AC-1 with 2 or more new defendants. All are added in one
  `ProsecutionDefendantsAdded`.
- **AC-3:** re-sent existing migrated defendants are reported as duplicates and not added.
- **AC-4:** an SPI defendant with a validation error is not added, while the valid ones are.
- **AC-5:** a migrated stream with no recorded initiation code accepts SPI defendants without error.
- **AC-6:** all existing unit tests and ITs pass.
