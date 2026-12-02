# Implementation Plan: Duplicate URN Validation for Civil Bulk Summons Applications

**Branches**: progression `dev/CAD-1997-case-exist-by-caseurn-list`, PCF `dev/CAD-1997-bulk-summons-duplicate-urn` (both cut from `team/civil-bulk`, with PRs back into it) | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)
**Input**: Feature specification from `specs/002-civil-bulk-duplicate-urn-summons-validation/spec.md`

## Summary

Reject a civil bulk **summons** group at creation when any case URN is already **used** in Common Platform, either by an existing **case** or by an existing **court application**. The second case covers a previously created summons application whose URN (its `applicationReference`, the master case URN) is searchable on the UI and AAAG, whether it is pending, approved or rejected. Today this is only caught after approval, via `civil-case-exists`, and only for cases.

- **Progression** gets a new bulk query, `progression.query.case-exist-by-caseurn-list`. It takes comma-separated `caseUrns` on the `GET /search` resource and returns `{caseUrns:[used…]}`, the distinct union of `search_prosecution_case.reference` (cases) and `court_application_case.case_reference` (applications). A new functional index on `UPPER(case_reference)` supports it.
- **PCF command API** de-duplicates the URNs, calls that query in batches of at most 400 URNs or 7168 encoded characters (at most 13 calls for 5000 URNs), and sets `caseUrnExistsInCp = TRUE` on each matching case.
- **A new case-level rule** (`CaseUrnAlreadyExistsValidationRule`, summons branch only) raises `DUPLICATED_PROSECUTION`. The rejection appears in `GroupProsecutionRejected.caseErrors` under each offending `prosecutorCaseReference`.
- **The backstop after approval is unchanged.** Progression unavailable means fail-closed.

## Technical Context

**Language/Version**: Java 17 (both repos)
**Primary Dependencies**: CPP `service-parent-pom` (PCF 17.103.x; progression 17.104.x), CDI, framework `Requester` and `rest-client-generator-plugin`, DeltaSpike Data (progression repository), Drools access control (progression)
**Storage**: PCF none. Progression reads the existing `search_prosecution_case.reference` and `court_application_case.case_reference`, plus **one Liquibase changelog** adding an index on `UPPER(court_application_case.case_reference)` (R12).
**Testing**: JUnit 5 + Mockito (unit); progression repository test (existing `*RepositoryTest` harness); PCF ITs with WireMock via `./runIntegrationTests.sh`
**Target Platform**: WildFly WAR (Docker)
**Project Type**: two CQRS/event-sourced CPP context services
**Performance Goals**: a 5000-URN submission makes ≤13 sequential progression calls; each call is one indexed `IN` query
**Constraints**: the URN of a rejected application stays used; request URL under 8 KB (≤400 URNs / ≤7168 encoded chars per batch); fail-closed; no change to persisted event payloads for accepted cases
**Scale/Scope**: up to 5000 URNs per submission. About 6 production files plus 1 Liquibase changelog in progression, and about 9 in PCF, plus tests.

No NEEDS CLARIFICATION remains. Planning research is in [research.md](research.md) (R1–R13).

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
├── research.md      # code walkthrough + Phase 0 decisions R1–R13
├── data-model.md
├── quickstart.md
├── contracts/
│   ├── progression.query.case-exist-by-caseurn-list.md
│   └── prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.md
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

   PCF can't tell a case match from an application match, so "application URN reused" is the same stubbed response as a case match. The **two-source behaviour is proven in the progression tests** (PR 1 steps 4–5).
10. `mvn clean install`, then `./runIntegrationTests.sh`, then the review loop and PR.

## Risks

| Risk | Mitigation |
|---|---|
| Progression version-line mismatch (`17.104.308` pinned vs `17.0.317-CIVIL-BULK-SNAPSHOT`) | Confirm the release strategy with the progression owner before PR 2. Step 1 of PR 2 fails fast if it can't resolve. |
| The framework mapper writes `null` fields, which would change event payloads | Step 6 serialisation test, with `@JsonInclude(NON_NULL)` as the fallback. |
| Existing summons ITs fail closed with no stub | Register a default `{caseUrns:[]}` stub in the IT setup. |
| Progression index lag (a case or application created just before submission) | The backstop after approval stays in place (User Story 2). |
| `court_application_case` row deleted (hearing deletion or BDF) frees the URN | Expected: the application no longer exists. SR rejection does not delete it (R11). |
| Index build on a large `court_application_case` in production | Use `CREATE INDEX CONCURRENTLY` if the progression team's Liquibase conventions allow it (it needs `runInTransaction="false"`). Confirm with the progression owners. |
| Latency for 5000 URNs (13 sequential calls) | Accepted for v1. Log the batch count and timing at INFO, and revisit parallelism if it becomes a problem. |

## Complexity Tracking

No constitution violations, so this section is intentionally empty.
