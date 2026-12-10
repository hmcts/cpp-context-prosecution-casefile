# 00 — Input Brief

> **Self-contained**: everything an SDLC stage needs for this story is in this directory.

| | |
|---|---|
| Epic | [DD-36221](https://tools.hmcts.net/jira/browse/DD-36221): Re-process CPP Ejected Libra cases from DLRM |
| Story | [DD-44053](https://tools.hmcts.net/jira/browse/DD-44053): Adding a new defendant to a migrated case via the SPI (the ejected case scenario). 13 points, DLRM Sprint 70. Reporter Dan O'Connor |
| Repo | `cpp-context-prosecution-casefile`. Base branch `team/libra4` (has DD-33260 and DD-33263) |
| Related | DD-33260 (record a migrated LIBRA case in PCF, `specs/003-dd-33260-libra-cps-material/`). DD-33263 (CPS material on migrated vs ejected case with the same URN) |

## Epic framing

DD-36221 handles LIBRA cases that were on CP, were **ejected**, and are then **re-migrated** from LIBRA
through DLRM:
- `stagingdlrm` → `pcfdlrm` → `progression`;
- after re-migration, CP holds two cases with the same URN, and one of them is ejected.

## Request (as given)

**As a** member of the police force
**I want** to use the CP case-creation interface (SPI) to add one or more defendants to a case that was ejected
from CP and then re-migrated from LIBRA
**so that** I can add defendants to migrated-from-LIBRA cases the same way I do for cases still in LIBRA, even
in unusual circumstances.

All four scenarios start from the same position: a case was ejected, and the same URN has since been
re-migrated from LIBRA, so CP has two cases with that URN.

| # | Defendants on the case | SPI adds | Then |
|---|---|---|---|
| 1 | 1 | 1 | The new defendant and all their details are added to the case that has **not** been ejected |
| 2 | 1 | 2 or more | The new defendants and all their details are added to the case |
| 3 | More than 1 | 2 or more | Added to the case that has **not** been ejected |
| 4 | More than 1 | 2 or more | The new defendants and all their details are added to the case |

## Current behaviour (traced)

Branches read:

| Repo | Branch |
|---|---|
| staging-prosecutors-spi | `main` (only branch) |
| prosecutioncasefile | `team/libra4` |
| system-id-mapper | `main` (only branch) |
| progression | `team/libra4` |
| stagingdlrm | `team/libra4` |

### 1. Re-migration re-points the URN (stagingdlrm, already done)

`SystemMapperService.getCaseIdForPtiURN` (`stagingdlrm-event-processor/.../service/SystemMapperService.java:40-69`),
called from `StagingDlrmEventProcessor.java:92` with `caseDetails.prosecutorCaseReference`:
- It reads the `OU_URN` → `CASE_FILE_ID` mapping and the case's `caseStatus` from Progression.
- If the status is `EJECTED`:
  - it renames the old mapping's source id to `<URN>_Ejected`;
  - it adds a **new** mapping, URN → a new case id, and pcfdlrm creates the re-migrated case under that id.
- system-id-mapper allows one mapping per `(source_id, source_type, target_type)`, so the plain URN then
  resolves to the re-migrated case only.

### 2. SPI resolves the URN to that mapping

- `StagingProsecutorsSpiCommandHandler.processProsecutionCase` (`:94-102`) calls
  `SystemMapperService.getCaseIdForPtiURNAndOriginatingOrganisation(policeCase.caseDetails.ptiurn)`. That is a
  get-or-create on the same `OU_URN` → `CASE_FILE_ID` key.
- `SpiProsecutionCaseProcessor` (`:51-64`) sends `prosecutioncasefile.command.initiate-cc-prosecution`
  (channel `SPI`) with `caseId` = the resolved id, which is the re-migrated case.

### 3. PCF knows the re-migrated case (DD-33260, `team/libra4`)

- `ProgressionPublicEventProcessor.handleProsecutionCaseCreated` sends `record-migrated-case` for a LIBRA
  `public.progression.prosecution-case-created`. The re-migrated case is a new case id, so its stream is empty,
  and `ProsecutionCaseFile.recordMigratedCase` raises `MigratedCaseRecorded`.
- The mutator (`ProsecutionCaseFile.java:1322-1329`) sets:
  - `caseId`;
  - `caseType CC`;
  - `prosecutionReceived` and `prosecutionAccepted` to true;
  - `prosecutorCaseReference`;
  - `defendants` (id, prosecutor reference, ASN, names).
- It does **not** set `initiationCode`, `caseDetails` or `channel`.

### 4. SPI on that stream reaches the add-defendants path, then fails: **the gap**

`receiveCCCase` (`ProsecutionCaseFile.java:499-575`):
- `prosecutionReceived` is true, so `firstMessageFromSpi` is false. The message is an update, and goes to
  `addDefendants`, the right route.
- **Before** that, `:523` calls `shouldCaseBeRejectedBasedOnInitiationCode` (`:607-610`), which runs
  `this.initiationCode.equals(...)`. On a migrated stream `initiationCode` is null, so this throws a
  **NullPointerException**. The SPI message fails and no defendant is added.
- Even past that point, `addDefendants` (`:854-887`) has two more problems on a migrated stream:
  - `isSummonsCase` (`:889-892`) runs `this.caseDetails.getInitiationCode()` with `caseDetails` null,
    another **NPE**.
  - `channel == SPI ? validDefendants(...) : all` uses the case's `channel`, which is null. Defendants with
    validation errors would not be filtered out, and `ProsecutionDefendantsAdded.channel` would be null. The
    processor (`ProsecutionDefendantsAddedEventProcessor.java:65`) then skips the SPI IDPC step, and the
    submission responses carry no channel.
- Duplicate checking works: `getDeduplicatedProsecution` (`:630-668`) compares incoming defendants with
  `this.defendants` from `MigratedCaseRecorded`, by prosecutor reference, ASN and names. Existing migrated
  defendants re-sent by the police are reported as duplicates and not added again.
- No test sends an SPI message to a migrated case: `ProsecutionCaseFileMigratedCaseTest`,
  `RecordMigratedCaseIT` and `SpiAddDefendantsValidationErrorIT` don't.

### 5. Ejected case

- The ejected case keeps its own PCF stream, with `isCaseEjected` set by `CaseEjected`.
- After re-migration, SPI no longer resolves the URN to it (point 1), so it is not touched.
- `RecordMigratedCaseIT.givenSpiCaseAcceptedAndEjected` (DD-33263) already builds a case that is ejected and
  has a migrated twin with the same URN. It is a ready fixture for this story's IT.

### 6. Progression

`progression.command.add-defendants-to-court-proceedings` → `AddDefendantsToCourtProceedingsHandler`
(`:62-85`) loads `CaseAggregate` by `prosecutionCaseId` and adds the defendants. It doesn't care how the case
was created. PCF ITs stub Progression, so end-to-end behaviour in Progression is verified in an environment,
not in this repo's ITs.
