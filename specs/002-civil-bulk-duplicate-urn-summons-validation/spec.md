# Feature Specification: Duplicate URN Validation for Civil Bulk Summons Applications

**Feature Branch**: `dev/CAD-1997-…` branches cut from `team/civil-bulk` in PCF and progression, with PRs back into `team/civil-bulk`.
**Created**: 2026-11-26 | **Updated**: 2026-11-30
**Status**: Implemented and green locally in both repos: unit tests, ITs and reviews (2026-11-30). Committed locally, not pushed. Waiting on: the progression civil-bulk release (T003/T023), replacing the TEMP progression pin (T024), and the PRs (T049).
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

A civil summons application that passes validation and is created becomes a court application in progression. Its `applicationReference` is the **master case URN** (e.g. `TVL8812345`), and that URN is how users find it in UI search and open the AAAG page. Until approval, no *case* with that URN exists. As a civil prosecutor, I want a **second** summons application that includes `TVL8812345` rejected at creation with the **same** `DUPLICATED_PROSECUTION` case-level error, because the URN is already used by an existing application. This holds **even if the first application was later rejected (SR)**: the application still exists with that reference.

**Acceptance Scenarios**:

1. **Given** summons application A was created with master case URN `TVL8812345` (pending approval), **When** summons application B containing `TVL8812345` is submitted, **Then** B is rejected with `GroupProsecutionRejected.caseErrors[TVL8812345]` → `DUPLICATED_PROSECUTION`, and B is not parked.
2. **Given** application A with URN `TVL8812345` was **rejected (SR)**, **When** B containing `TVL8812345` is submitted, **Then** B is still rejected in the same way.
3. **Given** application A with URN `TVL8812345` was approved and its cases created, **When** B containing `TVL8812345` is submitted, **Then** B is rejected (now matched by both sources: case and application).
4. **Given** B contains `TVL8812345` (used by application A) and `TFL4359536` (an existing case), **Then** `caseErrors` has one entry for each.
5. **Given** A's *member* (non-master) URNs, which are not linked to the court application, **Then** they are **not** blocked until their cases exist after approval. Only the application's URN is reserved.

### User Story 2: Backstop remains (Priority: P2)

If a URN is created in Common Platform **between** submission and approval, the existing path after approval (`public.progression.events.civil-case-exists` → `RejectGroupCaseHandler`) still rejects the group. This path is **not** removed.

### Edge Cases

- **Index lag**: progression's `search_prosecution_case` can lag slightly behind a case that was just created, which is why User Story 2's backstop is kept.
- **URN of an already-created summons application**: covered by User Story 1b, because the progression query also matches `court_application_case.case_reference` (Decision 3).
- **Two applications for the same URN submitted seconds apart**: progression's `court_application_case` row is written asynchronously by its listener after application A is created, so B can slip through during that short window. The backstop after approval (User Story 2) still applies.
- **Application deleted in progression** (`court-application-hearing-deleted` or a BDF `court-application-deleted-bdf`): its `court_application_case` row is removed and the URN becomes usable again. This is expected, because the application no longer exists. SR rejection does **not** remove the row.
- **Non-summons applications linked to existing cases** (breach and similar) also have `court_application_case` rows. Those cases already exist, so reporting their URN as used agrees with the existing-case check.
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
| 3 | URN already used by a created summons application | **In scope** (updated 2026-11-30). The progression query also matches `court_application_case.case_reference`, i.e. the URN linked to an existing court application. This applies whatever the application's status (pending, approved or **rejected**). Only the application's URN (the master case) is reserved; member URNs are blocked once their cases exist. |
| 4 | Single-case path | **Bulk only**. Spec 001 owns single-case. |
| 5 | Progression unavailable | **Fail-closed**. The exception propagates and the framework redelivers. |
| 6 | Error placement | **Case-level**: one `caseErrors` entry per offending `prosecutorCaseReference`, not a group-level error. |
| 7 | Volume | **Up to 5000 URNs** per submission. Batch at **400 URNs or ~7 KB of encoded parameter, whichever comes first** (8 KB URL limit). |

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

New query **`progression.query.case-exist-by-caseurn-list`**. A URN counts as **used** when it matches **either** source:

| Source | Table / column | Covers |
|---|---|---|
| Existing case | `search_prosecution_case.reference` | Cases in CP (e.g. after SA approval, or from other channels) |
| Existing court application | `court_application_case.case_reference` | The URN linked to a created application. For a civil group summons this is the master case URN, which is also the application's `applicationReference` shown in UI search and on AAAG. It stays used when the application is pending, approved or rejected (SR). |

| Item | Detail |
|---|---|
| RAML | New `(mapping)` on the existing `GET /search` resource in `progression-query/progression-query-api/src/raml/progression-query-api.raml`, next to `progression.query.case-exist-by-caseurn`. Response type `application/vnd.progression.query.case-exist-by-caseurn-list+json`. |
| Request | Query parameter `caseUrns`: a comma-separated string of URNs, e.g. `X01,Y02,Z03`. |
| Response | `{ "caseUrns": ["X01", "Y02"] }`: the subset that is used (case **or** application), as stored in CP (upper-case). An empty array when none exist. Response JSON schema added alongside the RAML. |
| Query API | `ProsecutionCaseQueryApi`: `@Handles("progression.query.case-exist-by-caseurn-list")` pass-through, as for the existing query. |
| Query view | `ProsecutionCaseQuery`: split on `,`, trim, drop blanks, upper-case, de-dupe, then make **two** repository calls (cases and applications) and return the **distinct union**, upper-cased. |
| Repository | (1) `SearchProsecutionCaseRepository.findReferencesIn(List<String>)`: `IN (...)` on `search_prosecution_case.reference` (the existing `findByCaseUrn` matches this column). (2) **New** `CourtApplicationCaseRepository.findCaseReferencesIn(List<String>)`: `select distinct upper(case_reference) … where upper(case_reference) in (:caseUrns)`. |
| Liquibase | **New** progression viewstore changelog: index `idx_court_application_case_upper_case_reference` on `UPPER(case_reference)`. No index exists today. The changelog must be registered in the progression viewstore master changelog. |
| Access control | New rule in `query-access-control.drl` mirroring the `case-exist-by-caseurn` rule (same groups, so PCF's `requestAsAdmin` is allowed). |
| Tests | Query view unit test (none, some or all exist; case-only, application-only, both; mixed case; blanks; duplicates), repository tests for **both** methods, and an access-control test if the module has them. |

#### Contract examples

Assume `TFL4359536` is an existing **case**, `TVL8812345` is the URN of an existing summons **application** (pending or rejected, no case yet), and `GAE1234567` is unused.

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

- `TFL4359536` is matched by `search_prosecution_case`, and `TVL8812345` by `court_application_case`. The response does not say which source matched (PCF doesn't need it).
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

### Three-layer impact (Constitution Principle II)

| Layer | Impact |
|---|---|
| Command side | **Changed**: command API lookup, command payload schema (an optional per-case field), new case-level rule and its registration, flag carried through the domain value objects. |
| Event listener | **None**: no new or changed event. `GroupProsecutionRejected` (including `caseErrors`) is already projected. |
| Event processor | **None**: the existing rejection processing is reused. The `group-cases-*` payloads are unchanged because of the `TRUE`/`null` guard. |

### Alternatives considered and rejected

- **One progression call per URN** (the existing `case-exist-by-caseurn`): up to 5000 remote calls per submission. Rejected in favour of the bulk query (Decision 1).
- **Group-level error with an `existingCaseUrns` list**: simpler wiring, but errors would carry `prosecutorCaseReference = null`, so they couldn't be attributed per case or row. Rejected (Decision 6).
- **POST endpoint for the bulk lookup**: avoids URL limits, but doesn't fit progression's query RAML pattern. Batching handles the 8 KB limit instead.
- **Check the system-id-mapper in staging-civil**: a URN is mapped even when its submission was rejected, so this would block valid resubmissions.
- **Check PCF's own viewstore**: it doesn't see cases created through other channels. Progression is the source of truth.
- **A new PCF viewstore reservation table** (projecting `group-cases-parked-for-approval`) for application URNs: rejected in favour of progression's existing `court_application_case`. The PCF table would need a new listener, query and table, plus a CATCHUP to cover applications that already exist. Progression already holds the data, so existing applications are covered on day one.
- **Query unified search (Elasticsearch)** for the application reference: that is a cross-context read of a search index, not the source of truth. Rejected.
- **Check only in staging-civil**: the requirement is a PCF rule, and putting it in PCF covers both the API and CSV routes.
- **Look up by case ID (`progression.query.prosecutioncase`)**: mirrors progression's real check more closely, but URN is what users understand. staging-civil maps each URN to a stable case ID, so both lookups agree in practice.

## Open Items

- **Ticket**: CAD-1997.

**Branching (agreed)**: in each repo, cut a `dev/CAD-1997-…` branch from `team/civil-bulk` and raise a PR back into `team/civil-bulk`. Progression's PR merges and releases first.

## Implementation Plan (outline; detailed in plan.md / tasks.md)

Follow `.claude/rules/workflow.md`: Spec → Write → code-reviewer → qa → spec-validator → Fix. TDD is mandatory (failing test first, failing for the right reason).

**Progression first** (PCF depends on it):
1. Failing tests for `ProsecutionCaseQuery.caseExistsByCaseUrnList`, `SearchProsecutionCaseRepository.findReferencesIn` and `CourtApplicationCaseRepository.findCaseReferencesIn`.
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

## Success Criteria

- A bulk summons application containing any URN that already exists in CP is rejected at creation, with a `DUPLICATED_PROSECUTION` error under **each** offending case.
- A 5000-URN submission makes ≤13 progression calls, and no request exceeds 8 KB.
- A summons application reusing the URN of an already-created application (pending, approved or rejected) is rejected at creation with the same error.
- No change in behaviour or event payload for submissions with only new URNs, or for non-summons civil groups.
- The rejection after approval keeps working as a backstop.
