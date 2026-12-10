# 03 — Stories

One story, one repo (`cpp-context-prosecution-casefile`), branched from `team/libra4`.

## DD-44053 — Add defendants via SPI to a re-migrated LIBRA case (ejected case scenario)

**As a** member of the police force
**I want** defendants I send through SPI for a URN whose case was ejected and re-migrated from LIBRA to be
added to the re-migrated case
**so that** I can add defendants to migrated-from-LIBRA cases the same way as for any other case.

### Acceptance criteria

- **AC-1: one new defendant (scenarios 1 and 3).**
  - GIVEN an ejected case, AND a re-migrated LIBRA case with the same URN recorded in PCF, with 1 or more
    defendants,
  - WHEN SPI sends 1 new defendant for the re-migrated case,
  - THEN it is added to the re-migrated case (`ProsecutionDefendantsAdded`, channel SPI), Progression is asked
    to add it, and nothing happens on the ejected case.
- **AC-2: two or more new defendants (scenarios 2 and 4).** As AC-1, with all the new defendants added.
- **AC-3: existing defendants.** Migrated defendants re-sent by SPI are reported as duplicates and not added.
- **AC-4: invalid defendants.** An SPI defendant with a validation error is not added; the valid ones are.
- **AC-5: older recorded cases.** A migrated case recorded without an initiation code accepts SPI defendants
  without error.
- **AC-6: no regression.** All unit tests and ITs pass.

### Tasks

| # | Task | Design ref | AC |
|---|------|-----------|----|
| T1 | Aggregate tests first: the six `ProsecutionCaseFileMigratedCaseTest` cases. See them fail (NPE, or initiation code missing) | C4 | AC-1–5 |
| T2 | Contracts: optional `initiationCode` on the `record-migrated-case` command schema + example, and on the `migrated-case-recorded` event schema | C1 | AC-5 |
| T3 | Converter, handler and aggregate: map, pass and record `initiationCode`. Add converter and handler test cases | C1 | FR-5 |
| T4 | Aggregate: null-safe `shouldCaseBeRejectedBasedOnInitiationCode` and `isSummonsCase`, and the channel fallback in `addDefendants`. T1 goes green | C2, C3 | AC-1–5 |
| T5 | IT `shouldAddSpiDefendantsToMigratedCaseAndNotToEjectedCaseWithSameUrn` in `RecordMigratedCaseIT` | C4 | AC-1, AC-2 |
| T6 | Run module tests, the full unit build, `RecordMigratedCaseIT`, then the full IT suite (`./runIntegrationTests.sh`) | — | AC-6 |

### Definition of done

- T1–T6 green locally. One squashed commit, and a PR against `team/libra4` with a short description.
- After merge and deployment: check the four ticket scenarios end to end in DEV (SPI through Progression),
  and note the result on the ticket.
- Decision 1 in `01-requirements.md` (summons migrated case added directly, not parked) is raised with the
  TA/TL. It doesn't block.

### Out of scope

- URN resolution: stagingdlrm and SPI already handle it.
- SPI messages between eject and re-migration.
- Progression-side changes.
