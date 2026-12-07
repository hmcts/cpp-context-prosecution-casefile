# Feature Specification: Duplicate URN Validation for Civil Bulk Summons Applications

**Feature Branch**: `dev/CAD-1997-…` branches cut from `team/civil-bulk` in PCF and progression, with PRs back into `team/civil-bulk`.
**Created**: 2026-11-26 | **Updated**: 2026-12-07
**Status**: Implemented and green locally in both repos: unit tests, ITs and reviews (2026-11-30). Committed locally, not pushed. Waiting on: the progression civil-bulk release (T003/T023), replacing the TEMP progression pin (T024), and the PRs (T049).
**Amendment 2026-12-07 (Part C, PR 3)**: User Story 1b is **not** actually met by Parts A–B. Progression's `court_application_case` is never written for civil group summons applications (research R15), so PCF now checks the **master URN** against its own `ProsecutionCaseFile` aggregate instead (Decision 3, revised). Branch `dev/CAD-1997-master-urn-application-check`. **Implemented 2026-12-07** (T050–T058, unit tests green); `InitiateGroupProsecutionIT` 23/23 and progression `CaseExistByCaseUrnListIT` 2/2 green against Docker; full PCF IT suite not yet run; uncommitted.
**Progression correction 2026-12-07**: the `court_application_case` source has been **removed** from `progression.query.case-exist-by-caseurn-list` on progression `team/civil-bulk` (query, repository method, tests, IT), and the changelog `add-index-court-application-case-upper-case-reference.xml` and its include were deleted outright (it never ran in production, so no drop changeset is needed). The query now reports URNs of existing **cases** only. Uncommitted at the time of writing.
**Related**: [`001-duplicate-urn-summons-validation`](../001-duplicate-urn-summons-validation/spec.md) covers the **single-case** path only (`ProsecutionCaseFile`), not civil bulk.
**Research**: [research.md](research.md) is a code walkthrough across PCF, staging-civil and progression, with file references.
**Repos touched**: `cpp-context-prosecution-casefile` (PCF) and `cpp-context-progression`, both on `team/civil-bulk`.

## Problem

A civil summons application is created in `cpp-context-staging-prosecutors-civil` (via API or CSV upload) and sent to PCF as a group prosecution. PCF validates it with the group rules and parks it for approval. When the application is resulted **SA / Summons Approved**, progression tries to create the civil cases. If **one or more** case URNs already exist in Common Platform, progression raises `civil-case-exists`, and PCF rejects the group with `DUPLICATED_PROSECUTION`.

The rejection is correct, but it happens **too late**: only after approval. The duplicate URN should be detected when the summons application is **created**, through a PCF validation rule.

## User Scenarios & Testing *(mandatory)*

### User Story 1: Reject a bulk summons application containing an existing URN at creation (Priority: P1)

As a civil prosecutor submitting a bulk summons application (API or CSV), when any case URN in the submission already belongs to a case in Common Platform, I want the submission rejected **at creation**, with a `DUPLICATED_PROSECUTION` error **against each offending case**, so that I don't wait for approval to discover the failure.

**Acceptance Scenarios**:

1. **Given** a case with URN `X` exists in progression, **When** a civil summons group containing URN `X` is submitted, **Then** PCF raises `GroupProsecutionRejected` whose `caseErrors` contains an entry with `prosecutorCaseReference = X` and a problem with code `DUPLICATED_PROSECUTION`. The group is **not** parked for approval.
2. **Given** URNs `X` and `Y` both exist, **When** a group containing `X`, `Y` and new URN `Z` is submitted, **Then** `caseErrors` has one entry for `X` and one for `Y` (not just the first match, unlike progression's current check), and no entry for `Z`.
3. **Given** case `X` exists **and** has another case-level error (e.g. from `SummonsCodeValidationRule`), **Then** both problems appear under the single `caseErrors` entry for `X`. Group-level and defendant-level errors from the same submission appear in the same `GroupProsecutionRejected`.
4. **Given** no URN in the submission exists, **When** the group is submitted, **Then** behaviour is unchanged (`GroupCasesParkedForApproval`) and the event payload is byte-for-byte unchanged (no new field).
5. **Given** URN `X` appears twice in the same file, **Then** the existing `DuplicateProsecutionReferenceValidationRule` still fires (no regression).
6. **Given** a submission of 5000 URNs, **Then** PCF makes at most ⌈5000/400⌉ = 13 progression calls, and every existing URN is reported.
7. **Given** progression returns an error or times out on any batch, **Then** the command fails and the framework redelivers it. No event is raised (fail-closed).

### User Story 1b: Reject a summons application reusing the URN of an already-created application (Priority: P1)

A civil summons application that passes validation and is created becomes a court application in progression. Its `applicationReference` is the **master case URN**, i.e. the URN of the **first** case in the submission (staging-civil `selectGroupMaster` marks element 0 as master), e.g. `TVL8812345`. That URN is how users find it in UI search and open the AAAG page. Until approval, no *case* with that URN exists. As a civil prosecutor, I want a **second** summons application that includes `TVL8812345` rejected at creation with the **same** `DUPLICATED_PROSECUTION` case-level error, because the URN is already used by an existing application. This holds **even if the first application was later rejected (SR)**: the application still exists with that reference.

**Acceptance Scenarios**:

1. **Given** summons application A was created with master case URN `TVL8812345` (pending approval), **When** summons application B whose **master (first) case** is `TVL8812345` is submitted, **Then** B is rejected with `GroupProsecutionRejected.caseErrors[TVL8812345]` → `DUPLICATED_PROSECUTION`, and B is not parked.
2. **Given** application A with URN `TVL8812345` was **rejected (SR)**, **When** B with master `TVL8812345` is submitted, **Then** B is still rejected in the same way.
3. **Given** application A with URN `TVL8812345` was approved and its cases created, **When** B with master `TVL8812345` is submitted, **Then** B is rejected (matched by the PCF master check and by the progression case lookup). `caseErrors[TVL8812345]` holds **one** `DUPLICATED_PROSECUTION`, not two.
4. **Given** B's master is `TVL8812345` (used by application A) and B also contains `TFL4359536` (an existing case), **Then** `caseErrors` has one entry for each.
5. **Given** A's *member* (non-master) URNs, which are not the application's reference, **Then** they are **not** blocked until their cases exist after approval. Only the application's URN is reserved.
6. **Given** application A with master URN `TVL8812345`, **When** a civil summons submission with a **single** case `TVL8812345` is made (staging-civil sends one-case submissions as `initiate-cc-prosecution`, not as a group), **Then** it is rejected with `CcProsecutionRejected` carrying `DUPLICATED_PROSECUTION` for `TVL8812345`.
7. **Given** a single-case summons application was created with URN `TVL8812345` (spec 001 territory), **When** a summons group with master `TVL8812345` is submitted, **Then** the group is rejected as in scenario 1.
8. **Known gap (Open Item O1)**: **Given** application A with master `TVL8812345`, **When** B contains `TVL8812345` as a **member** (not first) row, **Then** B is **not** rejected at creation by Part C. See Open Items.

### User Story 2: Backstop remains (Priority: P2)

If a URN is created in Common Platform **between** submission and approval, the existing path after approval (`public.progression.events.civil-case-exists` → `RejectGroupCaseHandler`) still rejects the group. This path is **not** removed.

### Edge Cases

- **Index lag**: progression's `search_prosecution_case` can lag slightly behind a case that was just created, which is why User Story 2's backstop is kept.
- **URN of an already-created summons application**: covered by User Story 1b through Part C (the PCF master-URN check, Decision 3 revised). The progression query does not look at applications at all: its `court_application_case` source was removed (2026-12-07) because progression never writes that row for civil group summons applications (R15).
- **Two applications with the same master URN submitted seconds apart**: `GroupIdRecordedForSummonsApplication` is written to A's master stream asynchronously, by the event processor reacting to `GroupCasesParkedForApproval`, so B can slip through during that short window. The backstop after approval (User Story 2) still applies.
- **Redelivery of the same group command**: if the master stream already records the **same** `groupId` as the incoming command, Part C does not reject (it is the same application, not a second one).
- **Application deleted in progression** (`court-application-hearing-deleted` or a BDF `court-application-deleted-bdf`): PCF is not told, so the master URN **stays blocked** by Part C. See Open Item O3.
- **Master URN letter case**: Part C relies on staging-civil's system-id-mapper giving the same `caseId` for the same URN. That lookup is an exact string match, so `tvl8812345` and `TVL8812345` would map to different streams. See Open Item O2.
- **URN case**: progression upper-cases URNs before matching. PCF compares the response case-insensitively.
- **Repeated URN in the same file**: PCF de-duplicates (case-insensitively) before calling progression. The in-file rule still reports the repetition, so a case that is both repeated and existing gets both a group-level and a case-level `DUPLICATED_PROSECUTION`. This is acceptable.
- **Blank URN**: excluded from the lookup. Other rules handle the missing reference.
- **Non-summons civil groups** (`INITIATION_CODE_CIVIL_CASE`): no progression lookup and no rule (Decision 2).
- **Single (non-group) civil summons**: `getCaseValidationRules(code, isCivil=true)` also reaches the summons civil list. The flag is never set on that path (`null`), so the new rule is a no-op there.
- **Progression unavailable**: fail-closed (Decision 5).

## Agreed Decisions

| # | Decision | Outcome |
|---|---|---|
| 1 | Lookup mechanism | **New bulk query in progression**: `progression.query.case-exist-by-caseurn-list`, which returns the URNs that exist. |
| 2 | Scope | **Summons groups only** (`initiationCode = S`). The lookup and the rule are both gated on summons. |
| 3 | URN already used by a created summons application | **In scope, revised 2026-12-07.** The 2026-11-30 approach (progression's `court_application_case.case_reference`) does not work for civil group summons applications: progression never writes that row for them (R15). Instead PCF checks the incoming **master** case's own `ProsecutionCaseFile` aggregate: if it records a summons application (`groupId` set by `GroupIdRecordedForSummonsApplication`, a parked single summons, or an SR-rejected summons), the URN is used. This applies whatever the application's status (pending, approved or **rejected**). Only the application's URN (the master case) is reserved; member URNs are blocked once their cases exist. The progression `court_application_case` source has been **removed** from the query (2026-12-07): it never covered this case, and the applications it did cover (breach and similar) are linked to cases that already exist, so the case source reports those URNs anyway. |
| 4 | Single-case path | **Bulk only**, with one exception added by Part C: a one-case civil summons submission (sent as `initiate-cc-prosecution`) that reuses a group application's master URN is rejected, because `summonsApplicationAlreadyExistsForUrn()` also checks `groupId`. Spec 001 otherwise owns single-case. |
| 5 | Progression unavailable | **Fail-closed**. The exception propagates and the framework redelivers. |
| 6 | Error placement | **Case-level**: one `caseErrors` entry per offending `prosecutorCaseReference`, not a group-level error. |
| 7 | Volume | **Up to 5000 URNs** per submission. Batch at **400 URNs or ~7 KB of encoded parameter, whichever comes first** (8 KB URL limit). |
| 8 | Where the master check runs | **In `GroupProsecutionHandler`, after `GroupProsecutionReceiver.evaluate(...)`**, never before. Loading an aggregate opens an event-store connection inside the transaction; doing it before the (long) evaluation brings back the idle-in-transaction connection drop fixed in `494e533b` (R16). |

## Proposed Solution

```
staging-civil ──initiate-group-prosecution──▶ PCF command API (InitiateGroupProsecutionApi)
                                                │  NEW (summons only): collect + dedupe caseUrns
                                                │    → ExistingCaseUrnService.findExistingCaseUrns(...)
                                                │        batches of ≤400 URNs / ≤~7 KB
                                                │        → progression.query.case-exist-by-caseurn-list (×≤13)
                                                │    → set caseUrnExistsInCp = TRUE on matching cases
                                                ▼
                         initiate-group-prosecution-with-reference-data  (+ optional per-case caseUrnExistsInCp)
                                                ▼
                         GroupProsecutionHandler → GroupProsecutionReceiver.evaluate()
                                                │  per case: getCaseValidationRulesForCivil("S")
                                                │   + NEW CaseUrnAlreadyExistsValidationRule
                                                ▼
                         GroupProsecutionRejected (caseErrors[urn] → DUPLICATED_PROSECUTION), existing event and flow
```

### Part A: progression (`cpp-context-progression`, `team/civil-bulk`)

New query **`progression.query.case-exist-by-caseurn-list`**. A URN counts as **used** when an existing case holds it:

| Source | Table / column | Covers |
|---|---|---|
| Existing case | `search_prosecution_case.reference` | Cases in CP (e.g. after SA approval, or from other channels) |
| ~~Existing court application~~ | ~~`court_application_case.case_reference`~~ | **Removed 2026-12-07 (R15).** This table is never written for civil group summons applications (`FIRST_HEARING` is excluded by `ApplicationAggregate.isApplicationLinkedToCase()`), so it could not detect their reuse. Part C does that in PCF. |

| Item | Detail |
|---|---|
| RAML | New `(mapping)` on the existing `GET /search` resource in `progression-query/progression-query-api/src/raml/progression-query-api.raml`, next to `progression.query.case-exist-by-caseurn`. Response type `application/vnd.progression.query.case-exist-by-caseurn-list+json`. |
| Request | Query parameter `caseUrns`: a comma-separated string of URNs, e.g. `X01,Y02,Z03`. |
| Response | `{ "caseUrns": ["X01", "Y02"] }`: the subset held by an existing case, as stored in CP (upper-case). An empty array when none exist. Response JSON schema added alongside the RAML. |
| Query API | `ProsecutionCaseQueryApi`: `@Handles("progression.query.case-exist-by-caseurn-list")` pass-through, as for the existing query. |
| Query view | `ProsecutionCaseQuery`: split on `,`, trim, drop blanks, upper-case, de-dupe, then query `search_prosecution_case` in chunks of 500 and return the distinct values, upper-cased. |
| Repository | (1) `SearchProsecutionCaseRepository.findReferencesIn(List<String>)`: `IN (...)` on `search_prosecution_case.reference` (the existing `findByCaseUrn` matches this column). (The `CourtApplicationCaseRepository.findCaseReferencesIn` method added on 2026-11-30 was removed on 2026-12-07.) |
| Liquibase | **None.** The 2026-11-30 changelog that created `idx_court_application_case_upper_case_reference` was deleted together with its include in `view-store-db-changelog.xml` (2026-12-07). It was never run in production, so no drop changeset is added. |
| Access control | New rule in `query-access-control.drl` mirroring the `case-exist-by-caseurn` rule (same groups, so PCF's `requestAsAdmin` is allowed). |
| Tests | Query view unit test (none, some or all exist; mixed case; blanks; duplicates; chunking; court-application repository never queried), a repository test for `findReferencesIn`, and an access-control test if the module has them. |

#### Contract examples

Assume `TFL4359536` and `TVL8812345` are existing **cases**, and `GAE1234567` is unused. (The URN of a summons application with no case yet is **not** reported by progression; PCF detects it with Part C.)

**Request** (PCF → progression, one batch):

```
GET /progression-service/query/api/rest/progression/search?caseUrns=TFL4359536,tvl8812345,GAE1234567
Accept: application/vnd.progression.query.case-exist-by-caseurn-list+json
```

**Response, some URNs exist** (`200 OK`):

```json
{
  "caseUrns": [
    "TFL4359536",
    "TVL8812345"
  ]
}
```

- Both are matched by `search_prosecution_case`.
- The submitted `tvl8812345` is returned as `TVL8812345` (the upper-cased form stored in CP). PCF matches case-insensitively.
- `GAE1234567` is omitted because it is unused.
- The array lists each URN once and in no guaranteed order.

**Response, none exist** (`200 OK`):

```json
{
  "caseUrns": []
}
```

The array is always present, even when empty, so PCF never has to tell an empty result apart from a missing field.

**Errors**: any non-2xx response or a timeout makes the PCF command fail and be redelivered (fail-closed, Decision 5).

**Response JSON schema** (progression, `progression.query.case-exist-by-caseurn-list.json`):

```json
{
  "$schema": "http://json-schema.org/draft-04/schema#",
  "id": "http://justice.gov.uk/progression/query/case-exist-by-caseurn-list.json",
  "type": "object",
  "properties": {
    "caseUrns": {
      "type": "array",
      "items": { "type": "string" },
      "uniqueItems": true
    }
  },
  "required": ["caseUrns"],
  "additionalProperties": false
}
```

The existing single-URN query (`case-exist-by-caseurn`) returns `{ "caseId": "..." }` or `{}`. The bulk query deliberately returns URNs only, because that is what PCF needs to flag each case. Returning case IDs as well (`{ "cases": [ { "caseUrn", "caseId" } ] }`) was considered and left out of v1.

Progression must be released, and PCF's `progression` version pin bumped (including the matching RAML/schema classifier dependency, per CLAUDE.md), before the PCF change can be integration-tested.

### Part B: PCF (`cpp-context-prosecution-casefile`, `team/civil-bulk`)

1. **Progression client**: a new command-api service `command/api/service/ExistingCaseUrnService` (see research R1; command-api does not depend on `prosecutioncasefile-progression-service`) with `Set<String> findExistingCaseUrns(Metadata metadata, Collection<String> caseUrns)`:
   - De-duplicates case-insensitively and drops blanks.
   - Builds batches greedily: add URNs until **400 URNs** or **~7 KB** of URL-encoded `caseUrns` value (`MAX_BATCH_SIZE = 400`, `MAX_BATCH_ENCODED_LENGTH = 7168`, both constants), whichever comes first. A single URN longer than the length budget goes in a batch of its own.
   - Calls `progression.query.case-exist-by-caseurn-list` per batch via `requester.requestAsAdmin`, sequentially, and merges the results into an upper-cased `Set`.
   - Lets any exception propagate (fail-closed). The result is only used once all batches succeed, so nothing is partially applied.
2. **Command API**: `InitiateGroupProsecutionApi.initiateGroupProsecution`: when `initiationCode` is summons (`S`), collect each case's `caseDetails.prosecutorCaseReference`, call `findExistingCaseUrns`, and set `caseUrnExistsInCp = TRUE` on each matching `GroupProsecutionWithReferenceData`. For other initiation codes, make no call.
3. **Contract (schema first, Principles I and VI)**: in `prosecutioncasefile-command-handler/src/raml/json/schema/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json`, add an optional boolean `caseUrnExistsInCp` (with description) to the `groupProsecutionWithReferenceDataList` item properties. The exact JSON is in [contracts/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.md](contracts/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.md). Update the sample `src/raml/json/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json`.
4. **Domain value objects** (`prosecutioncasefile-domain-event/.../domain/`):
   - `GroupProsecutionWithReferenceData`: add `Boolean caseUrnExistsInCp` (getter and setter).
   - `ProsecutionWithReferenceData`: add the same field.
   - `GroupProsecutionCaseFile.convertToProsecutionWithReferenceData` (line ~190): copy the flag across.
   - **Event-shape guard**: the flag is only ever `TRUE` or `null`, never `FALSE`, so the framework mapper omits it. Accepted cases never carry it, which means the persisted `group-cases-received` / `group-cases-parked-for-approval` payloads are unchanged. Those event schemas have no `additionalProperties: false`, so even a stray value would not fail validation. The spec-validator should confirm this.
5. **New rule**: `validation/rules/...` (next to the civil case rules) `CaseUrnAlreadyExistsValidationRule implements ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>`:
   - If `Boolean.TRUE.equals(caseUrnExistsInCp)`, return one `Problem` with code `ProblemCode.DUPLICATED_PROSECUTION` and one `ProblemValue` (`id` = URN, `key` = `prosecutorCaseReference`, `value` = URN). Otherwise return `VALID`.
   - Register it in the **summons branch** of `CcProsecutionValidationRuleProvider.getCaseValidationRulesForCivil`.
   - `GroupProsecutionReceiver.evaluate` already wraps per-case problems in a `CaseProblem` keyed by `prosecutorCaseReference` and adds them to `GroupProsecutionRejected.caseErrors`. No change is needed there.
6. **Backstop unchanged**: `civil-case-exists` → `RejectGroupCaseHandler`.

### Part C: PCF master-URN check against its own aggregate (added 2026-12-07, PR 3)

**Why it works** (verified in code, R15):

1. **The master is the first element.** staging-civil `ProsecutionEventProcessor.selectGroupMaster()` sets `isGroupMaster = true` on `groupProsecutions.get(0)`. Its URN is the application's reference.
2. **Same URN, same `caseId`.** staging-civil `SystemIdMapperService.getCppCaseIdMapFor()` reuses an existing URN→caseId mapping and only generates a random ID for a URN it hasn't seen. A second application whose master URN is `X` therefore carries the **same** master `caseId`, so it addresses the **same** `ProsecutionCaseFile` stream as the first.
3. **PCF already marks that stream when an application is created.** On `GroupCasesParkedForApproval`, `GroupCasesParkedForApprovalEventProcessor.sendPrivateCommandRecordGroupId()` sends `record-group-id-for-summons-application`, which applies `GroupIdRecordedForSummonsApplication` (sets `groupId`) on the master's stream.
4. **Nothing clears it.** SR rejection does not reset `groupId`, so the URN stays reserved after rejection. The approval path also relies on it: `SummonsApplicationHandler` routes to the group when `getGroupId()` is non-null.

```
staging-civil ─▶ PCF command API ─▶ GroupProsecutionHandler
                                      1. events = GroupProsecutionReceiver.evaluate(...)        (unchanged, no event-store access)
                                      2. NEW, summons groups only:
                                           master = load ProsecutionCaseFile(masterCaseId)     (read-only, nothing appended)
                                           if master.isUrnUsedBySummonsApplication()
                                              && !incomingGroupId.equals(master.getGroupId())
                                                events = GroupProsecutionReceiver.rejectForMasterUrnInUse(events, list)
                                      3. load GroupProsecutionCaseFile(groupId), append events  (unchanged)
```

| # | Change | Detail |
|---|---|---|
| C1 | `ProsecutionCaseFile` | New `public boolean isUrnUsedBySummonsApplication()` returning `groupId != null \|\| !applicationIdToDefendantIdsMap.isEmpty() \|\| isSummonsCaseRejected`. The private `summonsApplicationAlreadyExistsForUrn()` (used by `receiveCCCase` and `receiveSjpProsecution`) delegates to it, which gives User Story 1b scenario 6. No new state, event or mutator. |
| C2 | `GroupProsecutionReceiver` | New `public static List<Object> rejectForMasterUrnInUse(List<Object> events, GroupProsecutionList list)`. If `events` contains `GroupCasesParkedForApproval`, replace it with a `GroupProsecutionRejected` (same `groupProsecutions`, `channel`, `externalId`; `caseErrors` = one entry for the master URN; empty group and defendant errors). If it contains `GroupProsecutionRejected`, add the problem to the master URN's existing `caseErrors` entry, or append a new entry. Skip it if that entry already has `DUPLICATED_PROSECUTION` (e.g. from the progression lookup). Any other result (`GroupCasesReceived`, empty) is returned unchanged. Other events in the list keep their order. |
| C3 | `CaseUrnAlreadyExistsValidationRule` | Expose the problem it builds as a `public static Problem duplicatedProsecution(String urn)`, used by the rule and by C2, so both paths give an identical problem shape (`DUPLICATED_PROSECUTION`, `key = prosecutorCaseReference`). |
| C4 | `GroupProsecutionHandler` | After `evaluate`, when the master's initiation code is `S` (Decision 2): load the master's `ProsecutionCaseFile` with `eventSource.getStreamById(masterCaseId)` + `aggregateService.get(...)`; apply C2 when the URN is used by a **different** application (`groupId` differs, or the use is a single summons). Never append to the master stream. Exceptions propagate (fail-closed, as Decision 5). |

**No contract change**: no new command, event, schema, subscription or Liquibase changelog. `GroupProsecutionRejected` and `CcProsecutionRejected` already exist and are already handled downstream.

### Three-layer impact (Constitution Principle II)

| Layer | Impact |
|---|---|
| Command side | **Changed**: command API lookup, command payload schema (an optional per-case field), new case-level rule and its registration, flag carried through the domain value objects. **Part C**: handler reads the master aggregate after evaluation; one new aggregate query method; one new receiver post-processing method. |
| Event listener | **None**: no new or changed event. `GroupProsecutionRejected` (including `caseErrors`) and `CcProsecutionRejected` are already projected. |
| Event processor | **None**: the existing rejection processing is reused. The `group-cases-*` payloads are unchanged because of the `TRUE`/`null` guard. |

### Alternatives considered and rejected

- **One progression call per URN** (the existing `case-exist-by-caseurn`): up to 5000 remote calls per submission. Rejected in favour of the bulk query (Decision 1).
- **Group-level error with an `existingCaseUrns` list**: simpler wiring, but errors would carry `prosecutorCaseReference = null`, so they couldn't be attributed per case or row. Rejected (Decision 6).
- **POST endpoint for the bulk lookup**: avoids URL limits, but doesn't fit progression's query RAML pattern. Batching handles the 8 KB limit instead.
- **Check the system-id-mapper in staging-civil**: a URN is mapped even when its submission was rejected, so this would block valid resubmissions.
- **Check PCF's own viewstore**: it doesn't see cases created through other channels. Progression is the source of truth.
- **A new PCF viewstore reservation table** (projecting `group-cases-parked-for-approval`) for application URNs: rejected. It would need a new listener, query and table, plus a CATCHUP to cover applications that already exist. Part C reads state the master case's aggregate already holds (`groupId`), so existing applications are covered on day one.
- **Query unified search (Elasticsearch)** for the application reference: that is a cross-context read of a search index, not the source of truth. Rejected.
- **Check only in staging-civil**: the requirement is a PCF rule, and putting it in PCF covers both the API and CSV routes.
- **(R15 option A) Query progression `court_application.payload` with `CAST(payload AS jsonb)`** to find the application reference: rejected by the user (2026-12-03) because of full-table JSON parsing on a large table, even with an expression index.
- **(R15 option B) A new indexed `application_reference` column in progression**: works for every channel, but needs a progression schema change, a backfill for existing applications, and another release. Rejected in favour of Part C, which needs no progression change.
- **(R15 option C) Make progression write `court_application_case` for FIRST_HEARING applications**: changes what "linked to a case" means for every consumer of that table. Not recommended.
- **Load the master aggregate before `evaluate`**: simplest wiring (set `caseUrnExistsInCp` on the master and let the rule fire), but it holds an event-store connection idle for the whole evaluation (R16). Rejected.
- **Check every URN in the submission against PCF aggregates** (closes O1): up to 5000 aggregate loads per submission. Not in v1.
- **Look up by case ID (`progression.query.prosecutioncase`)**: mirrors progression's real check more closely, but URN is what users understand. staging-civil maps each URN to a stable case ID, so both lookups agree in practice.

## Open Items

- **Ticket**: CAD-1997.
- **O1, member-position reuse (decision needed)**: Part C checks only the incoming **master**. If B contains A's master URN as a **member** row, B is parked. On B's approval, progression creates that case (no case with that URN exists yet), and the clash only appears when A is approved and A's master case hits `civil-case-exists`. Options: accept for v1; or check every URN's aggregate (up to 5000 reads); or reject at staging-civil when a URN already has a system-id mapping to a stream that recorded an application.
- **O2, URN letter case**: confirm staging-civil normalises URNs (or that the system-id-mapper match is case-insensitive) before relying on Part C for mixed-case input.
- **O3, application deleted in progression**: with Part C the master URN stays blocked after a hearing deletion or BDF. Confirm this is acceptable (the progression-only design would have freed it).

**Branching (agreed)**: in each repo, cut a `dev/CAD-1997-…` branch from `team/civil-bulk` and raise a PR back into `team/civil-bulk`. Progression's PR merges and releases first.

## Implementation Plan (outline; detailed in plan.md / tasks.md)

Follow `.claude/rules/workflow.md`: Spec → Write → code-reviewer → qa → spec-validator → Fix. TDD is mandatory (failing test first, failing for the right reason).

**Progression first** (PCF depends on it):
1. Failing tests for `ProsecutionCaseQuery.caseExistsByCaseUrnList` and `SearchProsecutionCaseRepository.findReferencesIn`. (The `CourtApplicationCaseRepository.findCaseReferencesIn` source was built on 2026-11-30 and removed on 2026-12-07.)
2. RAML mapping, response schema, access-control rule, Liquibase index, then the query API, view and repository code.
3. Build, release, and bump the `progression` pin and classifier dependency in PCF's `pom.xml`.

**PCF**:
4. Failing `CaseUrnAlreadyExistsValidationRuleTest`: flag `TRUE` → `DUPLICATED_PROSECUTION` with the URN; `null` / `FALSE` → valid.
5. Failing `CcProsecutionValidationRuleProviderTest`: summons civil list contains the new rule; non-summons list does not.
6. Failing `GroupProsecutionReceiverTest`: summons group with two flagged cases → `GroupProsecutionRejected` with two `caseErrors` entries keyed by URN, not `GroupCasesParkedForApproval`; flagged case plus another case error → both under one entry.
7. Failing `ExistingCaseUrnServiceTest`: batching (1, 400, 401, 5000 URNs → 1/1/2/13 calls; length guard splits long URNs before 400); de-dupe; case-insensitive merge; exception propagates.
8. Failing `InitiateGroupProsecutionApiTest`: summons → flags set only on existing cases; non-summons → progression never called.
9. Schema update, then the value objects, converter copy, rule, registration, client and API code.
10. IT: WireMock stub for `progression.query.case-exist-by-caseurn-list`; submit a civil summons group with existing URNs; assert `GroupProsecutionRejected.caseErrors` per URN.
11. `mvn clean install`, then `./runIntegrationTests.sh`.

**PCF, Part C (PR 3, branch `dev/CAD-1997-master-urn-application-check`)**:
12. Failing `ProsecutionCaseFileTest`: `isUrnUsedBySummonsApplication()` is false on a fresh aggregate and true after `GroupIdRecordedForSummonsApplication`, after `DefendantsParkedForSummonsApplicationApproval`, and after `SummonsApplicationRejected`; `receiveCCCase` rejects a civil summons with `DUPLICATED_PROSECUTION` when `groupId` is recorded.
13. Failing receiver tests for `rejectForMasterUrnInUse`: parked → rejected with one master entry; rejected → problem merged into the master's entry or appended; an existing `DUPLICATED_PROSECUTION` is not doubled; `GroupCasesReceived` and empty lists unchanged.
14. Failing `GroupProsecutionHandlerTest`: master used by another application → appended events contain `GroupProsecutionRejected`; master unused → events unchanged; same `groupId` → unchanged; non-summons → master stream never loaded; master stream never appended to; the master is loaded **after** `evaluate`.
15. C1–C4 production code.
16. IT: submit group A, wait for `group-id-recorded-for-summons-application` on A's master stream, then submit group B (new `groupId`) with A's master URN as its master → public `GroupProsecutionRejected` with `caseErrors[masterUrn]`. Plus: B with a fresh master is parked (regression).
17. `mvn clean install`, `./runIntegrationTests.sh`, then the review loop and PR.

## Success Criteria

- A bulk summons application containing any URN that already exists in CP is rejected at creation, with a `DUPLICATED_PROSECUTION` error under **each** offending case.
- A 5000-URN submission makes ≤13 progression calls, and no request exceeds 8 KB.
- A summons application whose **master URN** is the URN of an already-created application (pending, approved or rejected) is rejected at creation with the same error (Part C). Reuse in a member row is Open Item O1.
- No change in behaviour or event payload for submissions with only new URNs, or for non-summons civil groups.
- The rejection after approval keeps working as a backstop.
