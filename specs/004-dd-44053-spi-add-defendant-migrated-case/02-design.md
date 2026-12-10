# 02 — Design

- **Story:** DD-44053. Inputs: `00-input-brief.md`, `01-requirements.md`.
- **Shape:** prosecutioncasefile only, base `team/libra4`. Two parts:
  - make the SPI add-defendants path safe on a stream recorded by `MigratedCaseRecorded`;
  - record the migrated case's initiation code.
- **No new event and no new command.** One optional field is added to an existing private event and to
  the existing command. No listener or viewstore change, and no public-event change.

## Flow

```mermaid
sequenceDiagram
    participant SPI as staging-prosecutors-spi
    participant API as InitiateCCProsecutionApi
    participant H as CcProsecutionHandler
    participant A as ProsecutionCaseFile (re-migrated case stream)
    participant P as ProsecutionDefendantsAddedEventProcessor
    participant PR as progression

    Note over A: MigratedCaseRecorded (DD-33260)<br/>received + accepted, defendants,<br/>initiationCode (new, C1)
    SPI->>API: initiate-cc-prosecution (channel SPI, caseId = re-migrated case)
    API->>H: initiate-cc-prosecution-with-reference-data
    H->>A: receiveCCCase
    Note over A: firstMessageFromSpi = false (prosecutionReceived)<br/>initiation-code check null-safe (C2)<br/>dedupe vs recorded defendants (unchanged)
    A-->>P: ProsecutionDefendantsAdded (channel SPI, C3)
    P->>PR: progression.command.add-defendants-to-court-proceedings
```

## Changes

### C1 — Record the initiation code of a migrated case (FR-5, G4)

| Layer | File | Change |
|---|---|---|
| Command contract | `prosecutioncasefile-command-handler/src/raml/json/schema/prosecutioncasefile.command.record-migrated-case.json` (+ example `../prosecutioncasefile.command.record-migrated-case.json`) | Optional `"initiationCode": {"type": "string"}` |
| Event contract | `prosecutioncasefile-domain-event/.../json/schema/prosecutioncasefile.events.migrated-case-recorded.json` | Optional `initiationCode` (not in `required`). Older events stay valid |
| Converter | `ProsecutionCaseToRecordMigratedCaseConverter.convert` | `.withInitiationCode(prosecutionCase.getString("initiationCode", null))` |
| Handler | `RecordMigratedCaseHandler` | Pass `initiationCode` through to `recordMigratedCase(...)` |
| Aggregate | `ProsecutionCaseFile.recordMigratedCase(...)` + `MigratedCaseRecorded` mutator | New parameter, put on the event. The mutator sets `this.initiationCode = e.getInitiationCode()` |

The generated `RecordMigratedCase` and `MigratedCaseRecorded` classes pick up the field from the schemas.

### C2 — Initiation-code checks are null-safe (FR-1, FR-6, G1, G2)

`ProsecutionCaseFile`:
- `shouldCaseBeRejectedBasedOnInitiationCode(received)` (`:607-610`):
  - returns `false` when `this.initiationCode` is null, because the original code is unknown (a stream from
    before C1);
  - otherwise behaves as today.
- `isSummonsCase(newCode)` (`:889-892`):
  - returns `false` when `this.caseDetails` is null (a migrated case, which is never parked; decision 1);
  - otherwise behaves as today.

### C3 — Channel for SPI-added defendants on a migrated case (FR-1, FR-4, G3)

`addDefendants` is only reached from SPI paths:
- `receiveCCCase`, inside `if (SPI.equals(prosecutionChannel))`;
- `addErrorCorrectedDefendantsForSPI`.

At the top of `addDefendants`, resolve `final Channel addChannel = nonNull(this.channel) ? this.channel : SPI;`
and use `addChannel` in place of `channel`:
- in the `CPPI` warnings check;
- in the `SPI` valid-defendant filter;
- in `ProsecutionDefendantsAdded.withChannel`.

A native case's `channel` is always set, so its behaviour doesn't change. On a migrated case, SPI validation
errors are now filtered out, and the processor runs its SPI steps (IDPC, submission response).

Whether `MigratedCaseRecorded` should set `this.channel` was considered and rejected: the migrated case did not
arrive through SPI, and other code reads `channel` as "how the case arrived".

### C4 — Tests

**Unit: `ProsecutionCaseFileMigratedCaseTest`.**
- It already records a migrated case, but it only drives CPS material today, not `receiveCCCase`.
- For the SPI `receiveCCCase` call, reuse the enricher, reference-data mocks and SPI prosecution builders from
  the existing SPI aggregate tests rather than building new fixtures.
- The existing `recordMigratedCase(...)` calls in this class (`:81-257`) gain the `initiationCode` argument
  from C1.

Add:

| Test | AC |
|---|---|
| `shouldAddSpiDefendantToMigratedCase`: migrated case with 1 defendant (recorded with initiation code `O`); SPI `receiveCCCase` with 1 new defendant → one `ProsecutionDefendantsAdded`, `channel SPI`, that defendant | AC-1 |
| `shouldAddSeveralSpiDefendantsToMigratedCaseWithSeveralDefendants`: 2 recorded, SPI adds 2 → one event with both | AC-2 |
| `shouldNotAddExistingMigratedDefendantResentBySpi`: SPI re-sends a recorded defendant (same ASN) plus 1 new → `CaseReceivedWithDuplicateDefendants` for the existing one, `ProsecutionDefendantsAdded` with only the new one | AC-3 |
| `shouldNotAddSpiDefendantWithValidationErrorToMigratedCase`: one valid, one invalid → only the valid one added | AC-4 |
| `shouldAddSpiDefendantToMigratedCaseRecordedWithoutInitiationCode`: replay a `MigratedCaseRecorded` with no `initiationCode` → no exception, defendant added | AC-5 |
| `shouldRejectSpiUpdateWithDifferentSjpCodeOnMigratedCase`: recorded `J`, SPI sends `O` → `ProsecutionCaseUnsupported`, as on a native case | FR-5 |

Before C2 and C3, the first five fail with an NPE. The last one fails because the initiation code is not
recorded.

**Unit: elsewhere.**
- `ProsecutionCaseToRecordMigratedCaseConverterTest`: the initiation code is mapped, and is absent when the
  case has none.
- `RecordMigratedCaseHandlerTest`: the code is passed through to the event.

**IT: `RecordMigratedCaseIT`.** Reuse the DD-33263 setup (`givenSpiCaseAcceptedAndEjected` + a LIBRA
`prosecution-case-created` with the same URN and a new case id). Add:
- `shouldAddSpiDefendantsToMigratedCaseAndNotToEjectedCaseWithSameUrn`:
  - send `initiate-cc-prosecution` (channel SPI) for the **migrated** case id with 2 new defendants;
  - assert `prosecutioncasefile.events.prosecution-defendants-added` on the migrated case id with both;
  - assert Progression's `add-defendants-to-court-proceedings` WireMock request for the migrated case;
  - assert no defendants-added event for the ejected case id.

  This covers AC-1, AC-2 and FR-7. One new defendant is covered by the unit test.

The URN → case-id choice happens in staging-prosecutors-spi and stagingdlrm, outside this repo. PCF ITs
address the case by id. Their tests cover the remap (stagingdlrm `SystemMapperServiceTest`); this story only
relies on it.

## Not changed

- `firstMessageFromSpi` logic, `getDeduplicatedProsecution`, the processor, and the Progression command.
- `recordMigratedCase`'s "already known" guard.
- The ejected case's stream and `isCaseEjected` handling.
- staging-prosecutors-spi, stagingdlrm, pcfdlrm and progression.

## Risks

| Risk | Mitigation |
|---|---|
| Aggregate `serialVersionUID`: is a bump needed for new mutator state? | No new field; `initiationCode` already exists. Keep the UID, following DD-33260's rule: bump only on field changes |
| Snapshot or replay of old `migrated-case-recorded` events | Field optional; C2 null-safe; AC-5 test replays an event without it |
| Progression behaviour for add-defendants on a migrated case (hearings, listing for new defendants) is not covered by PCF ITs | Verify in an environment (DEV) with the four ticket scenarios after merge; record the result on the ticket |
| Sonar complexity in `receiveCCCase` / `addDefendants` (already suppressed for S3776) | Changes are one-line null guards and one local variable; no new branches in `receiveCCCase` |
