# Implementation Plan: Duplicate URN Validation for Civil Bulk Summons Applications

**Branches**: progression `dev/CAD-1997-case-exist-by-caseurn-list`, PCF `dev/CAD-1997-bulk-summons-duplicate-urn`, PCF Part C `dev/CAD-1997-master-urn-application-check` (all cut from `team/civil-bulk`, with PRs back into it) | **Date**: 2026-11-30, amended 2026-12-07 | **Spec**: [spec.md](spec.md)
**Input**: Feature specification from `specs/002-civil-bulk-duplicate-urn-summons-validation/spec.md`

## Summary

Reject a civil bulk **summons** group at creation when any case URN is already **used** in Common Platform, either by an existing **case** (progression lookup) or, for the master URN, by an existing **summons application** (Part C, PCF). The second case covers a previously created summons application whose URN (its `applicationReference`, the master case URN) is searchable on the UI and AAAG, whether it is pending, approved or rejected. Today this is only caught after approval, via `civil-case-exists`, and only for cases.

- **Progression** gets a new bulk query, `progression.query.case-exist-by-caseurn-list`. It takes comma-separated `caseUrns` on the `GET /search` resource and returns `{caseUrns:[used…]}`, the distinct union of `search_prosecution_case.reference` (cases) and `court_application_case.case_reference` (applications). A new functional index on `UPPER(case_reference)` supports it.
  - **Corrected 2026-12-07**: the query now reads `search_prosecution_case.reference` only. The `court_application_case` source and its index were removed (R15); the changelog `add-index-court-application-case-upper-case-reference.xml` and its include were deleted outright (it never ran in production, so no drop changeset is needed).
- **PCF command API** de-duplicates the URNs, calls that query in batches of at most 400 URNs or 7168 encoded characters (at most 13 calls for 5000 URNs), and sets `caseUrnExistsInCp = TRUE` on each matching case.
- **A new case-level rule** (`CaseUrnAlreadyExistsValidationRule`, summons branch only) raises `DUPLICATED_PROSECUTION`. The rejection appears in `GroupProsecutionRejected.caseErrors` under each offending `prosecutorCaseReference`.
- **The backstop after approval is unchanged.** Progression unavailable means fail-closed.
- **Part C (amendment 2026-12-07, PR 3)**: progression's `court_application_case` is never written for civil group summons applications (R15), so the application-URN half is done in PCF: after `evaluate`, `GroupProsecutionHandler` reads the master case's own `ProsecutionCaseFile` (same URN → same `caseId`) and, if it records another summons application, turns the result into `GroupProsecutionRejected` with `caseErrors[masterUrn]` (R16). No contract change.

- **Part D (amendment 2026-12-07, PR 4, CAD-2042, implemented 2026-12-09)**: single-case civil cases (`initiate-cc-prosecution`, `isCivil`, channel CIVIL/MCC/CPPI, initiation code `S` or `O`; SPI excluded, decided 2026-12-09) get the same progression lookup in `InitiateCCProsecutionApi`; the flag is carried through three `ProsecutionWithReferenceData` rebuilds in the aggregate (R19) so the existing rule can reject with `CcProsecutionRejected`. One optional schema field; no event, subscription or progression change.

## Technical Context

**Language/Version**: Java 17 (both repos)
**Primary Dependencies**: CPP `service-parent-pom` (PCF 17.103.x; progression 17.104.x), CDI, framework `Requester` and `rest-client-generator-plugin`, DeltaSpike Data (progression repository), Drools access control (progression)
**Storage**: PCF none. Progression reads the existing `search_prosecution_case.reference`. No Liquibase change (the index changelog added on 2026-11-30 was deleted, R17).
**Testing**: JUnit 5 + Mockito (unit); progression repository test (existing `*RepositoryTest` harness); PCF ITs with WireMock via `./runIntegrationTests.sh`
**Target Platform**: WildFly WAR (Docker)
**Project Type**: two CQRS/event-sourced CPP context services
**Performance Goals**: a 5000-URN submission makes ≤13 sequential progression calls; each call is one indexed `IN` query
**Constraints**: the URN of a rejected application stays used; request URL under 8 KB (≤400 URNs / ≤7168 encoded chars per batch); fail-closed; no change to persisted event payloads for accepted cases
**Scale/Scope**: up to 5000 URNs per submission. About 6 production files plus 1 Liquibase changelog in progression, and about 9 in PCF, plus tests.

Planning research is in [research.md](research.md) (R1–R16). Part C leaves three open items for the user (spec O1–O3); none blocks implementation.

## Constitution Check

*GATE: checked before Phase 0 research and re-checked after Phase 1 design.*

| Principle | Status | Notes |
|---|---|---|
| I. Contract First | ✅ PASS | Progression RAML mapping, query param and response schema, and the PCF command schema (an optional `caseUrnExistsInCp`), all land **before** Java (tasks are ordered that way). See [contracts/](contracts/). |
| II. Three-Layer Discipline | ✅ PASS | Command side only. **Listener**: no change, because no new or changed event and `GroupProsecutionRejected` is already projected. **Processor**: no change, because the existing rejection processing is reused and the `group-cases-*` payloads are unchanged (R7). |
| III. Framework Idioms | ✅ PASS | `Requester.requestAsAdmin` through the generated REST client; no hand-rolled HTTP, JDBC or ObjectMapper. The rule implements the framework `ValidationRule`. Progression uses DeltaSpike repositories, `@Handles` and a **Liquibase** changelog for the index (no manual DDL). |
| IV. Build Loop | ✅ PASS (pending) | code-reviewer → qa → spec-validator must all PASS for each repo's PR. |
| V. HMCTS CPP Standards | ✅ PASS | Maven, WildFly, Azure DevOps unchanged. One cross-context pin bump (`progression.version`) together with its raml classifier, which follow the same property (CLAUDE.md gotcha 4). |
| VI. Schema-Subscription Symmetry | ✅ PASS | No subscription added or removed. The new progression query has a schema; PCF's changed command schema is the one the handler RAML references. |
| VII. SLF4J only | ✅ PASS | One INFO log per submission (URN count, batch count, existing count). **No URNs logged at INFO** (PII-adjacent), and no URN values in WARN or ERROR either. |
| VIII. TDD | ✅ PASS (planned) | Every production change is preceded by a failing test (see the task order below). |

**Gate result**: all pass and there are no violations. Re-checked after Phase 1 design: still all pass. One **risk**, not a violation: the progression version-line mismatch (R2).

## Project Structure

### Documentation (this feature)

```text
specs/002-civil-bulk-duplicate-urn-summons-validation/
├── spec.md
├── plan.md          # this file
├── research.md      # code walkthrough + Phase 0 decisions R1–R19
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── progression.query.case-exist-by-caseurn-list.md
│   ├── prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.md
│   └── prosecutioncasefile.command.initiate-prosecution-with-reference-data.md   # Part D
└── tasks.md         # /speckit-tasks (not created yet)
```

### Source Code

```text
cpp-context-progression/                                   (PR 1, merges first)
├── progression-query/progression-query-api/
│   ├── src/raml/progression-query-api.raml                 + mapping, + caseUrns param, + response body
│   ├── src/raml/json/progression.query.case-exist-by-caseurn-list.json          (example, new)
│   ├── src/raml/json/schema/progression.query.case-exist-by-caseurn-list.json   (schema, new)
│   ├── src/main/java/.../query/api/ProsecutionCaseQueryApi.java                 + @Handles pass-through
│   └── src/main/resources/.../accesscontrol/query-access-control.drl            + rule
├── progression-query/progression-query-view/
│   └── src/main/java/.../query/ProsecutionCaseQuery.java                        + caseExistsByCaseUrnList
└── progression-viewstore/progression-viewstore-persistence/
    └── src/main/java/.../repository/
        ├── SearchProsecutionCaseRepository.java                                 + findReferencesIn
        └── CourtApplicationCaseRepository.java                                  + findCaseReferencesIn
└── progression-viewstore/progression-viewstore-liquibase/src/main/resources/liquibase/
    ├── <nnn>-add-court-application-case-reference-index.xml                     new (UPPER(case_reference) index)
    └── <master changelog>                                                        register it

cpp-context-prosecution-casefile/                          (PR 2, after the progression release)
├── pom.xml                                                                       progression.version bump
├── prosecutioncasefile-command/prosecutioncasefile-command-handler/src/raml/json/
│   ├── schema/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json  + caseUrnExistsInCp
│   └── prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json         sample
├── prosecutioncasefile-command/prosecutioncasefile-command-api/src/main/java/.../command/api/
│   ├── InitiateGroupProsecutionApi.java                                          summons-gated lookup + flag
│   └── service/ExistingCaseUrnService.java                                       new: batching + Requester
├── prosecutioncasefile-domain/prosecutioncasefile-domain-event/src/main/java/.../domain/
│   ├── GroupProsecutionWithReferenceData.java                                    + Boolean caseUrnExistsInCp
│   └── ProsecutionWithReferenceData.java                                         + Boolean caseUrnExistsInCp
├── prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/main/java/.../
│   ├── aggregate/GroupProsecutionCaseFile.java                                   convertTo… copies the flag
│   ├── validation/rules/CaseUrnAlreadyExistsValidationRule.java                  new
│   └── validation/provider/CcProsecutionValidationRuleProvider.java              register in summons branch
└── prosecutioncasefile-integration-test/src/test/java/.../
    ├── stub/ProgressionStub.java                                                 + stubCaseExistByCaseUrnList
    └── it/InitiateGroupProsecutionIT.java                                        + scenarios, default empty stub
```

**Structure decision**: use the existing modules only. The PCF lookup lives in command-api `service/` (R1), not in `prosecutioncasefile-progression-service`.

## Implementation Order (TDD; detailed tasks come from `/speckit-tasks`)

### PR 1: progression (`dev/CAD-1997-case-exist-by-caseurn-list`)

1. **Contract**: RAML mapping, `caseUrns` query param, example and schema JSON.
2. **Liquibase**: the `UPPER(case_reference)` index changelog, registered in the viewstore master changelog.
3. **Red, then green**: `SearchProsecutionCaseRepositoryTest.findReferencesIn` (none, some, all), then the method.
4. **Red, then green**: `CourtApplicationCaseRepositoryTest.findCaseReferencesIn`: a mixed-case stored `case_reference` matches an upper-case input; duplicates across several applications come back as one; unknown URNs return nothing. Then the method.
5. **Red**: `ProsecutionCaseQueryTest.caseExistsByCaseUrnList`:
   - none used;
   - case-only;
   - **application-only** (a pending or rejected summons application, no case);
   - both sources, de-duplicated;
   - mixed case; blanks; duplicates;
   - missing param → `{caseUrns:[]}`.
6. **Green**: the view method (union of both repositories). Then the `ProsecutionCaseQueryApi` pass-through and its test.
7. **Access control**: DRL rule, plus a DRL test if the module has `*AccessControlTest`.
8. `mvn clean install`, then the review loop, PR, merge and release a `*-CIVIL-BULK` version.

### PR 3: PCF Part C (`dev/CAD-1997-master-urn-application-check`), see tasks Phase 10

1. **Red, then green**: `ProsecutionCaseFileTest` for `isUrnUsedBySummonsApplication()` and the `receiveCCCase` rejection when `groupId` is recorded; then C1.
2. **Red, then green**: rule test for `duplicatedProsecution(urn)`; then C3.
3. **Red, then green**: receiver tests for `rejectForMasterUrnInUse`; then C2.
4. **Red, then green**: `GroupProsecutionHandlerTest` (rejection, unchanged, same-groupId, non-summons skip, read-only, load after evaluate); then C4.
5. **IT**: group A parked → wait for `group-id-recorded-for-summons-application` → group B with A's master URN as master is rejected.
6. `mvn clean install`, `./runIntegrationTests.sh`, review loop, PR.

Files: `ProsecutionCaseFile.java`, `GroupProsecutionReceiver.java`, `CaseUrnAlreadyExistsValidationRule.java`, `GroupProsecutionHandler.java`, their tests, and `InitiateGroupProsecutionIT.java`. Constitution check unchanged: no contract or event change (I, VI), command side only (II), no new logging of URNs (VII), TDD (VIII).

### PR 4: PCF Part D (CAD-2042, branch to be cut from `team/civil-bulk`), see tasks Phase 11

1. **Contract first**: optional `caseUrnExistsInCp` on `prosecutioncasefile.command.initiate-prosecution-with-reference-data.json` (D4).
2. **Red, then green**: `ProsecutionCaseFileTest` civil summons with the flag → `CcProsecutionRejected.civilCaseErrors[urn]` `DUPLICATED_PROSECUTION`. Red today because the flag is dropped (R19). Then D2 (copy the flag in `setCivilFees`, `getDeduplicatedProsecution`, `updateInitiationCodeForNewDefendantsForSpi`).
3. **Red, then green**: `CcProsecutionValidationRuleProviderTest`: `CaseUrnAlreadyExistsValidationRule` in the civil `O` list (D7); then the aggregate test for civil `O` on CIVIL (`civilCaseErrors`) and MCC (`caseErrors`).
3a. **Red, then green**: one problem per URN when the aggregate guard also fires (D3, O5 decided): the guard's `key = urn` problem is kept and the rule's is dropped; rule-only keeps `key = prosecutorCaseReference`.
4. **Red, then green**: accepted single civil summons → no `caseUrnExistsInCp` in `CcCaseReceived` / `DefendantsParkedForSummonsApplicationApproval` payloads (D5).
5. **Red, then green**: `InitiateCCProsecutionApiTest` (D1): civil `S`/`O` on CIVIL, MCC, CPPI used/unused; SPI, non-civil, other initiation code, blank URN → no call; exception propagates, nothing sent.
6. **ITs** (D6): default `stubCaseExistByCaseUrnListNoneUsed()` in every single-civil-summons IT; new reject/accept scenarios in `InitiateCCProsecutionIT`.
7. `mvn clean install`, the affected ITs, then the full suite, review loop, PR.

Files: `InitiateCCProsecutionApi.java`, `ProsecutionCaseFileHelper.java`, `ProsecutionCaseFile.java`, `CcProsecutionValidationRuleProvider.java`, the command schema (and sample), their tests, `InitiateCCProsecutionIT.java` and the other single-civil-summons ITs. Constitution: I (schema first), II (command side only; listener and processor unchanged), VI (no subscription change), VII (no URNs in logs), VIII (TDD).

### PR 5: PCF Part E (CAD-2042, branch to be cut from `team/civil-bulk`), see tasks Phase 12

1. **Red, then green**: `CcProsecutionValidationRuleProviderTest`: bulk civil `S` and `O` defendant rules contain each of the 12 Part E rules once and none of the excluded ones (O6, O7 decided); single civil and MCC civil lists unchanged.
2. **Red, then green**: `GroupProsecutionReceiverTest`: one test per Part E area (ethnicity, email, perceived birth year, post code) → `GroupProsecutionRejected.defendantErrors` with that code; valid → parked; bulk `O` invalid → rejected, valid → `GroupCasesReceived`.
3. E1: new `GROUP_CIVIL_BULK_DEFENDANT_RULE_SET` (`GROUP_CIVIL_DEFENDANT_RULE_SET` + 12 rules) mapped to `SUMMONS` and `OTHER` in `defendantValidationMapForGroupCivilCases`. `GROUP_CIVIL_DEFENDANT_RULE_SET` itself is unchanged, so MCC civil doesn't get duplicate problems.
4. Fix any existing unit-test fixtures the new rules reject (test data only).
5. **ITs** (E5): reject scenarios in `InitiateGroupProsecutionIT` for bulk `S` and bulk `O`; existing bulk ITs and the MCC civil IT stay green.
6. `mvn clean install`, the affected ITs, then the full suite, review loop, PR.

Files (as built 2026-12-08): `CcProsecutionValidationRuleProvider.java`, `CcProsecutionValidationRuleProviderTest.java` (existing test rewritten), `GroupProsecutionCaseFileTest.java` (one parameterised test), `InitiateGroupProsecutionIT.java` and the existing `initiate-civil-group-prosecution-invalid-offence-code.json` (extended, no new payload). Constitution: I and VI (no contract change), II (command side only), VIII (TDD). Independent of PR 4; can ship in either order.

### PR 2: PCF (`dev/CAD-1997-bulk-summons-duplicate-urn`)

1. **Pin**: bump `progression.version` to the PR 1 release and check that the build resolves (R2 risk).
2. **Contract**: command schema `caseUrnExistsInCp` and the sample.
3. **Red, then green**: `CaseUrnAlreadyExistsValidationRuleTest` (TRUE → problem with the URN; null → valid), then the rule.
4. **Red, then green**: `CcProsecutionValidationRuleProviderTest`: the summons civil list contains the rule and the non-summons list doesn't. Then register it.
5. **Red, then green**: `GroupProsecutionCaseFileTest` / `GroupProsecutionReceiverTest`:
   - the flag is copied by `convertToProsecutionWithReferenceData`;
   - two flagged cases produce `GroupProsecutionRejected` with two `caseErrors` entries keyed by URN;
   - a flagged case plus a `SummonsCodeValidationRule` failure produces both under one entry;
   - no flags means `GroupCasesParkedForApproval` is unchanged.

   Then add the fields and the copy.
6. **Red, then green**: a serialisation test where `GroupProsecutionList` with a `null` flag has no `caseUrnExistsInCp` key (R7). Add `@JsonInclude(NON_NULL)` only if the test fails.
7. **Red, then green**: `ExistingCaseUrnServiceTest`:
   - 0 / 1 / 400 / 401 / 5000 URNs make 0 / 1 / 1 / 2 / 13 calls;
   - the length guard splits before 400 when URNs are long, and a single over-long URN gets its own batch;
   - case-insensitive de-dupe; blanks dropped;
   - the results of all batches are merged and upper-cased;
   - a requester exception propagates.

   Then implement the service.
8. **Red, then green**: `InitiateGroupProsecutionApiTest`:
   - summons: only existing cases are flagged, other cases are `null`, and the sent envelope carries the flags;
   - non-summons: the service is never called;
   - service exception: nothing is sent.

   Then wire up the API.
9. **IT**: `ProgressionStub.stubCaseExistByCaseUrnList`, plus a default empty stub in the setup, plus scenarios:
   - an existing URN, rejected with `caseErrors[urn]`;
   - two existing URNs and one new one;
   - all URNs new, parked (regression).

   PCF can't tell a case match from an application match, so "application URN reused" is the same stubbed response as a case match. **Corrected 2026-12-07**: progression no longer reports application URNs; application-URN reuse is proven by the Part C IT (tasks T058).
10. `mvn clean install`, then `./runIntegrationTests.sh`, then the review loop and PR.

## Risks

| Risk | Mitigation |
|---|---|
| Progression version-line mismatch (`17.104.308` pinned vs `17.0.317-CIVIL-BULK-SNAPSHOT`) | Confirm the release strategy with the progression owner before PR 2. Step 1 of PR 2 fails fast if it can't resolve. |
| The framework mapper writes `null` fields, which would change event payloads | Step 6 serialisation test, with `@JsonInclude(NON_NULL)` as the fallback. |
| Existing summons ITs fail closed with no stub | Register a default `{caseUrns:[]}` stub in the IT setup. |
| Progression index lag (a case or application created just before submission) | The backstop after approval stays in place (User Story 2). |
| ~~`court_application_case` deletion / index build~~ | No longer applicable: the source and its index changelog were removed 2026-12-07. A local or dev database that ran a CIVIL-BULK snapshot may keep an unused index; drop it by hand if needed (not run in production). |
| Part C misses an application URN reused as a **member** row (spec O1) | Documented as a known limitation; user decision pending. |
| Part C async window: `groupId` is recorded by the processor after parking | Backstop after approval; same class of window as the progression lookup. |
| Part C extra aggregate load per summons group | One small stream read after `evaluate`, so no idle-connection risk (R16). |
| Part D: flag set in the API but dropped in the aggregate (R19) | First aggregate test exercises the full `receiveCCCase` path with civil fees and SPI-initiation-code rebuilds; it must fail before D2. |
| Part D: existing single-civil-summons ITs fail closed (no progression stub) | Add the default stub to each such IT before enabling D1 (D6). |
| Part D: a progression outage now also blocks single civil cases on CIVIL, MCC and CPPI | Same fail-closed decision as the group path (Decision 5); SPI and non-civil cases never call progression. |
| Part D: adding the rule to the civil `O` list changes group `O` | It doesn't: the rule is a no-op while the flag is `null`, and the group API sets it only for `S`. A `GroupProsecutionCaseFileTest` assertion proves a group `O` case is unaffected. |
| Part E: one bad defendant value now rejects a whole bulk submission (up to 5000 cases), including non-summons (`O`) groups that were previously received | Same behaviour as every other defendant rule on the group path; staging-civil already handles `GroupProsecutionRejected.defendantErrors`. |
| Part E: staging-civil sends data that the 12 rules reject (unknown ethnicity codes, malformed emails or post codes) | Confirm with staging-civil before release. Today these are accepted (or silently dropped), so the first rejections may surface existing bad data. |
| Part E: existing unit-test fixtures may break under the new rules | Fix the test data (tasks T085), never weaken the rules. |
| Latency for 5000 URNs (13 sequential calls) | Accepted for v1. Log the batch count and timing at INFO, and revisit parallelism if it becomes a problem. |

## Complexity Tracking

No constitution violations, so this section is intentionally empty.
