---
description: "Task list for CAD-1997: duplicate URN validation for civil bulk summons applications"
---

# Tasks: Duplicate URN Validation for Civil Bulk Summons Applications (CAD-1997)

**Input**: Design documents from `specs/002-civil-bulk-duplicate-urn-summons-validation/`
**Prerequisites**: [plan.md](plan.md), [spec.md](spec.md), [research.md](research.md), [data-model.md](data-model.md), [contracts/](contracts/), [quickstart.md](quickstart.md)

**Tests**: **Required.** Constitution Principle VIII makes TDD mandatory. Each test task must be written first and must fail **for the right reason** (an assertion, not a compile error; add a minimal stub or signature first if needed) before its implementation task starts.

**Organization**: phases follow the **PR order** because PCF (PR 2) can't compile against the new progression query until progression (PR 1) is released (research R2). Story labels are kept on every story task:

| Label | Spec story |
|---|---|
| **[US1]** | User Story 1: reject a summons group containing the URN of an **existing case** |
| **[US2]** | User Story 1b: reject a summons group reusing the URN of an **existing summons application** (pending, approved or rejected) |
| **[US3]** | User Story 2: the backstop after approval (`civil-case-exists`) still works (regression only) |
| **[US2C]** | User Story 1b via **Part C**: the PCF master-URN check against the master's own aggregate (Phase 10, PR 3) |

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependency on an incomplete task)
- Repos: **PROG** = `~/work/github-codebase/cpp-context-progression`, **PCF** = `~/work/github-codebase/cpp-context-prosecution-casefile`
- Paths are relative to each repo root. `…/` abbreviates the standard `src/main/java/uk/gov/moj/cpp/...` package path shown in the first task that touches that module.

---

## Phase 1: Setup

**Purpose**: branches and baselines.

- [X] T001 PROG: `git checkout team/civil-bulk && git pull && git checkout -b dev/CAD-1997-case-exist-by-caseurn-list`, then run `mvn clean install -DskipTests` to confirm a green baseline
- [X] T002 [P] PCF: `git checkout team/civil-bulk && git pull && git checkout -b dev/CAD-1997-bulk-summons-duplicate-urn`, then run `mvn clean install` to record the baseline test count. Commit the `specs/002-civil-bulk-duplicate-urn-summons-validation/` docs, the `.specify/feature.json` change and the `CLAUDE.md` SPECKIT-pointer change as the first commit (`docs(CAD-1997): spec, plan and tasks for bulk summons duplicate URN`)
- [ ] T003 [P] Confirm with the progression release owner how a `team/civil-bulk` progression release is versioned (PCF pins `progression.version=17.104.308`; progression civil-bulk is `17.0.317-CIVIL-BULK-SNAPSHOT`, research R2). Record the answer in `specs/002-civil-bulk-duplicate-urn-summons-validation/research.md` under R2

---

## Phase 2: PR 1, progression contract (blocking for all progression work)

**Purpose**: contract first (Principle I). The RAML, schema and access control for `progression.query.case-exist-by-caseurn-list` (see [contracts/progression.query.case-exist-by-caseurn-list.md](contracts/progression.query.case-exist-by-caseurn-list.md)).

- [X] T004 PROG: in `progression-query/progression-query-api/src/raml/progression-query-api.raml`, on the existing `/search` `get`:
  - add a `(mapping)` with `responseType: application/vnd.progression.query.case-exist-by-caseurn-list+json`, `name: progression.query.case-exist-by-caseurn-list` (next to the `case-exist-by-caseurn` mapping, ~line 462);
  - add a `caseUrns` query parameter (`type: string`, `required: false`, description "case URN(s), comma separated, max 400 per request", example `TFL4359536,TVL8812345`) next to `caseIds`;
  - add the 200 response body entry for the new media type, with `example: !include json/progression.query.case-exist-by-caseurn-list.json` and `schema: !include json/schema/progression.query.case-exist-by-caseurn-list.json`.
- [X] T005 [P] PROG: create `progression-query/progression-query-api/src/raml/json/schema/progression.query.case-exist-by-caseurn-list.json`, copying the schema in the contract: `caseUrns` is a required array of strings, `uniqueItems`, `additionalProperties: false`
- [X] T006 [P] PROG: create the example `progression-query/progression-query-api/src/raml/json/progression.query.case-exist-by-caseurn-list.json` = `{"caseUrns":["TFL4359536","TVL8812345"]}`
- [X] T007 PROG: write a failing access-control test in `progression-query/progression-query-api/src/test/java/uk/gov/moj/cpp/progression/query/api/accesscontrol/ProgressionQueryApiAccessControlTest.java`, mirroring the existing `case-exist-by-caseurn` cases (allowed for "System Users" and the same group list; denied for others)
- [X] T008 PROG: add the rule `"Query - Access control for  progression.query.case-exist-by-caseurn-list"` to `progression-query/progression-query-api/src/main/resources/uk/gov/moj/cpp/progression/query/api/accesscontrol/query-access-control.drl`, copying the group list from the `case-exist-by-caseurn` rule (~line 231). T007 must pass

**Checkpoint**: `mvn -pl progression-query/progression-query-api -am clean install` is green, and the RAML is valid (the REST adapter generates).

---

## Phase 3: PR 1, progression: existing-case source [US1]

**Goal**: the query returns URNs that exist as **cases** (`search_prosecution_case.reference`).
**Independent test**: `ProsecutionCaseQueryViewTest` case-only scenarios pass, and a manual `GET /search?caseUrns=<existing case>,<new>` returns only the existing case URN.

- [X] T009 [US1] PROG: write a failing test `findReferencesIn` in `progression-viewstore/progression-viewstore-persistence/src/test/java/uk/gov/moj/cpp/prosecutioncase/persistence/repository/SearchProsecutionCaseRepositoryTest.java`. Persist rows with `reference` `AAA1`, `BBB2`, and two defendants for `AAA1`; query `[AAA1, CCC3]` → only `AAA1` rows; an empty result for `[CCC3]`
- [X] T010 [US1] PROG: add `@Query("from SearchProsecutionCaseEntity sc where sc.reference in (:caseUrns)") public abstract List<SearchProsecutionCaseEntity> findReferencesIn(@QueryParam("caseUrns") List<String> caseUrns);` to `progression-viewstore/progression-viewstore-persistence/src/main/java/uk/gov/moj/cpp/prosecutioncase/persistence/repository/SearchProsecutionCaseRepository.java`. T009 must pass
- [X] T011 [US1] PROG: write failing tests for `ProsecutionCaseQuery.caseExistsByCaseUrnList` in `progression-query/progression-query-view/src/test/java/uk/gov/moj/cpp/progression/query/view/ProsecutionCaseQueryViewTest.java`, with the repositories mocked:
  - payload `{"caseUrns":"tfl4359536, GAE1234567,,TFL4359536"}` → the repository is called once with `[TFL4359536, GAE1234567]` (trimmed, upper-cased, de-duplicated, blanks dropped) and the response is `{"caseUrns":["TFL4359536"]}` when the repository returns that row;
  - no match → `{"caseUrns":[]}`;
  - a missing or blank `caseUrns` → `{"caseUrns":[]}` with no repository call.
- [X] T012 [US1] PROG: implement `@Handles("progression.query.case-exist-by-caseurn-list") public JsonEnvelope caseExistsByCaseUrnList(final JsonEnvelope envelope)` in `progression-query/progression-query-view/src/main/java/uk/gov/moj/cpp/progression/query/ProsecutionCaseQuery.java`, next to `caseExistsByCaseUrn` (~line 710). Add constants `FIELD_CASE_URNS = "caseUrns"`. Return a `JsonArray` of distinct upper-cased `reference` values (use a `LinkedHashSet`). T011 must pass
- [X] T013 [US1] PROG: write a failing test in `progression-query/progression-query-api/src/test/java/uk/gov/moj/cpp/progression/query/api/ProsecutionCaseQueryApiTest.java` checking that the new API method delegates to `prosecutionCaseQuery.caseExistsByCaseUrnList(query)`
- [X] T014 [US1] PROG: add the `@Handles("progression.query.case-exist-by-caseurn-list") public JsonEnvelope searchCaseExistsByCaseUrnList(final JsonEnvelope query)` pass-through to `progression-query/progression-query-api/src/main/java/uk/gov/moj/cpp/progression/query/api/ProsecutionCaseQueryApi.java` (next to `searchCaseExistsByCaseUrn`, ~line 212). T013 must pass

**Checkpoint**: the US1 progression side works on its own (cases only).

---

## Phase 4: PR 1, progression: existing-application source [US2]

**Goal**: the query also returns URNs linked to an existing **court application** (`court_application_case.case_reference`), i.e. the master URN of a created civil summons application, whatever its status (research R11–R13).
**Independent test**: `ProsecutionCaseQueryViewTest` application-only and both-sources scenarios pass. Manually, the URN of a pending **or rejected** summons application (no case yet) is returned.

- [X] T015 [P] [US2] PROG: create `progression-viewstore/progression-viewstore-liquibase/src/main/resources/liquibase/add-index-court-application-case-upper-case-reference.xml` with a `<sql>` changeset `CREATE INDEX IF NOT EXISTS idx_court_application_case_upper_case_reference ON court_application_case (UPPER(case_reference));` and a `<rollback>` that drops it. Follow the style of `add-index-prosecution-case-group-id.xml`. If the progression owners agree (plan risk), use `CONCURRENTLY` with `runInTransaction="false"`
- [X] T016 [US2] PROG: register it by appending `<include file="liquibase/add-index-court-application-case-upper-case-reference.xml"/>` as the last include in `progression-viewstore/progression-viewstore-liquibase/src/main/resources/liquibase/view-store-db-changelog.xml`
- [X] T017 [US2] PROG: write a failing test `findCaseReferencesIn` in `progression-viewstore/progression-viewstore-persistence/src/test/java/uk/gov/moj/cpp/prosecutioncase/persistence/repository/CourtApplicationCaseRepositoryTest.java`:
  - persist two applications linked to `case_reference` `tvl8812345` (lower-case as stored) and one to `ABC0000001`;
  - query `[TVL8812345, ZZZ9999999]` → exactly `[TVL8812345]` (distinct, upper-cased);
  - query `[ZZZ9999999]` → empty.
- [X] T018 [US2] PROG: add `@Query("select distinct upper(e.caseReference) from CourtApplicationCaseEntity e where upper(e.caseReference) in (:caseUrns)") public abstract List<String> findCaseReferencesIn(@QueryParam("caseUrns") List<String> caseUrns);` to `progression-viewstore/progression-viewstore-persistence/src/main/java/uk/gov/moj/cpp/prosecutioncase/persistence/repository/CourtApplicationCaseRepository.java`. Keep the class's existing abstract/interface style. T017 must pass
- [X] T019 [US2] PROG: extend `ProsecutionCaseQueryViewTest.java` with failing tests:
  - **application-only**: `courtApplicationCaseRepository.findCaseReferencesIn` returns `[TVL8812345]` and the search repository returns nothing → `{"caseUrns":["TVL8812345"]}`;
  - **both sources**: the case repository returns `TFL4359536` and the application repository returns `TVL8812345` and `TFL4359536` → `["TFL4359536","TVL8812345"]`, each once;
  - **neither** → `[]`.
- [X] T020 [US2] PROG: in `ProsecutionCaseQuery.java`, `@Inject CourtApplicationCaseRepository` (if not already injected) and make `caseExistsByCaseUrnList` return the distinct union of `searchCaseRepository.findReferencesIn(urns)` references and `courtApplicationCaseRepository.findCaseReferencesIn(urns)`. T011 and T019 must pass
- [X] T021 [US2] PROG: update the example JSON (T006) description and the RAML `caseUrns` description to say "URNs used by an existing case or court application"

**Checkpoint (PR 1 done)**:
- [X] T022 PROG: `mvn clean install` green. Run the review loop (`code-reviewer` → `qa` → `spec-validator`, `.claude/rules/workflow.md`) against the progression diff and fix until all return PASS / COMPLIANT
- [ ] T023 PROG: open a PR `dev/CAD-1997-case-exist-by-caseurn-list` → `team/civil-bulk` listing the layers touched: query side and viewstore index only; no command, event, listener or processor change. After merge, cut the `*-CIVIL-BULK` release agreed in T003 and record the version in `specs/002-civil-bulk-duplicate-urn-summons-validation/quickstart.md`

---

## Phase 5: PR 2, PCF foundational (blocking for all PCF story work)

**Purpose**: version pin, contract first, and the value-object plumbing shared by US1 and US2.

**⚠️ Depends on T023** (the progression release exists).

- [ ] T024 ⚠️ **IN PROGRESS. The root `pom.xml` is TEMPORARILY pinned to the locally built `17.0.317-CIVIL-BULK-SNAPSHOT` (marked with a `CAD-1997 TEMP` comment) so the ITs can run. Replace it with the released version before the PR.** PCF: in the root `pom.xml`, set `<progression.version>` to the T023 release. Run `mvn -pl prosecutioncasefile-command/prosecutioncasefile-command-api -am clean install -DskipTests` and confirm the `rest-client-generator-plugin` resolves the `progression-query-api` raml classifier containing `case-exist-by-caseurn-list`. Also fix the stale `progression=17.0.246` in `CLAUDE.md` "Key version pins"
- [X] T025 PCF: add the optional `"caseUrnExistsInCp": {"type": "boolean", "description": "…used in Common Platform by an existing case or court application. Absent otherwise."}` to `groupProsecutionWithReferenceDataList.items.properties` in `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/raml/json/schema/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json`
- [X] T026 [P] PCF: add `"caseUrnExistsInCp": true` to one item in the sample `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/raml/json/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json`
- [X] T027 PCF: write failing tests in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/test/java/uk/gov/moj/cpp/prosecution/casefile/aggregate/GroupProsecutionCaseFileTest.java`: `convertToProsecutionWithReferenceData` copies `caseUrnExistsInCp` (`TRUE` → `TRUE`, `null` → `null`). First add compile-only getter/setter stubs on both value objects so the test fails on the assertion
- [X] T028 PCF: add `private Boolean caseUrnExistsInCp;` with a getter and setter to `prosecutioncasefile-domain/prosecutioncasefile-domain-event/src/main/java/uk/gov/moj/cpp/prosecution/casefile/domain/GroupProsecutionWithReferenceData.java` and `.../domain/ProsecutionWithReferenceData.java`. Copy it in `GroupProsecutionCaseFile.convertToProsecutionWithReferenceData` (`prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/main/java/uk/gov/moj/cpp/prosecution/casefile/aggregate/GroupProsecutionCaseFile.java` ~line 190). T027 must pass
- [X] T029 PCF: write an event-shape guard test (R7) in `GroupProsecutionCaseFileTest.java`, or a new `prosecutioncasefile-domain/prosecutioncasefile-domain-event/src/test/java/uk/gov/moj/cpp/prosecution/casefile/domain/GroupProsecutionListSerialisationTest.java`. Serialise a `GroupProsecutionList` whose items have `caseUrnExistsInCp == null`, using the framework `ObjectToJsonObjectConverter` (with `new ObjectMapperProducer().objectMapper()`), and assert the key `caseUrnExistsInCp` is **absent**. If it fails, add `@JsonInclude(JsonInclude.Include.NON_NULL)` to the field in both classes (T028) and re-run

**Checkpoint**: the domain module builds; existing aggregate tests are still green.

---

## Phase 6: PR 2, PCF: rule + lookup + wiring [US1] (also serves US2)

**Goal**: a summons group with any URN reported by progression is rejected with `DUPLICATED_PROSECUTION` per case.
**Independent test**: `InitiateGroupProsecutionIT` "existing URN" scenario. Unit: `CaseUrnAlreadyExistsValidationRuleTest`, `ExistingCaseUrnServiceTest`, `InitiateGroupProsecutionApiTest`.

### Rule

- [X] T030 [P] [US1] PCF: write failing tests in a new `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/test/java/uk/gov/moj/cpp/prosecution/casefile/validation/rules/CaseUrnAlreadyExistsValidationRuleTest.java`:
  - flag `TRUE`, URN `TVL8812345` → one problem with code `DUPLICATED_PROSECUTION` and one value (`id=TVL8812345`, `key=prosecutorCaseReference`, `value=TVL8812345`);
  - flag `null` → `VALID`;
  - flag `FALSE` → `VALID`.
- [X] T031 [US1] PCF: create `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/main/java/uk/gov/moj/cpp/prosecution/casefile/validation/rules/CaseUrnAlreadyExistsValidationRule.java` implementing `ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>`, following the `SummonsCodeValidationRule` style. Use `ProblemCode.DUPLICATED_PROSECUTION` and explicit imports only. T030 must pass
- [X] T032 [US1] PCF: write failing tests in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/test/java/uk/gov/moj/cpp/prosecution/casefile/validation/provider/CcProsecutionValidationRuleProviderTest.java`: `getCaseValidationRulesForCivil(CaseType.SUMMONS.getCode())` contains `CaseUrnAlreadyExistsValidationRule`, and `getCaseValidationRulesForCivil(null)` does **not**
- [X] T033 [US1] PCF: add `new CaseUrnAlreadyExistsValidationRule()` to the summons branch of `getCaseValidationRulesForCivil` in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/main/java/uk/gov/moj/cpp/prosecution/casefile/validation/provider/CcProsecutionValidationRuleProvider.java` (~line 344). T032 must pass
- [X] T034 [US1] PCF: write failing receiver-level tests in `GroupProsecutionCaseFileTest.java`, or a new `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/test/java/uk/gov/moj/cpp/prosecution/casefile/aggregate/GroupProsecutionReceiverTest.java` if receiver tests live elsewhere. For a civil summons group (initiation code `S`):
  - (a) two cases flagged `TRUE` → the stream contains `GroupProsecutionRejected` with exactly two `caseErrors`, keyed by each URN, each holding `DUPLICATED_PROSECUTION`, and **no** `GroupCasesParkedForApproval`;
  - (b) a flagged case that also has an invalid summons code → one `caseErrors` entry with both problems;
  - (c) no flags → `GroupCasesParkedForApproval` as before.

  T031 and T033 should make these pass with no receiver change; confirm.

### Lookup service

- [X] T035 [P] [US1] PCF: write failing tests in a new `prosecutioncasefile-command/prosecutioncasefile-command-api/src/test/java/uk/gov/moj/cpp/prosecution/casefile/command/api/service/ExistingCaseUrnServiceTest.java`, with `Requester` mocked and its response stubbed as `{"caseUrns":[...]}`:
  - 0 URNs → no call, empty set;
  - 1 → 1 call;
  - 400 → 1 call;
  - 401 → 2 calls;
  - 5000 distinct 10-character URNs → 13 calls;
  - 400 URNs of 30 characters → split into more than one batch by the 7168-character guard;
  - a single 8000-character URN → its own batch;
  - `["abc1","ABC1"," ","abc1"]` → one call with `caseUrns=ABC1`;
  - the results of several batches are merged into an upper-cased set;
  - a requester `RuntimeException` propagates (fail-closed);
  - the action name is `progression.query.case-exist-by-caseurn-list` and the parameter is a comma-joined `caseUrns`.

  Capture the envelopes with `ArgumentCaptor`.
- [X] T036 [US1] PCF: create `prosecutioncasefile-command/prosecutioncasefile-command-api/src/main/java/uk/gov/moj/cpp/prosecution/casefile/command/api/service/ExistingCaseUrnService.java` (`@ApplicationScoped`, `@Inject @ServiceComponent(COMMAND_API) Requester`):
  - signature: `public Set<String> findExistingCaseUrns(final Metadata metadata, final Collection<String> caseUrns)`;
  - constants: `MAX_BATCH_SIZE = 400`, `MAX_BATCH_ENCODED_LENGTH = 7168`;
  - batch greedily, measuring with `URLEncoder.encode(String.join(",", batch), UTF_8).length()`;
  - per batch: `requester.requestAsAdmin(envelopeFrom(metadataFrom(metadata).withName("progression.query.case-exist-by-caseurn-list"), createObjectBuilder().add("caseUrns", joined)), JsonObject.class)`;
  - read `caseUrns` and upper-case the results (`Locale.ROOT`);
  - log one INFO line with counts only (number of URNs, batches, matches); **never log URN values**.

  T035 must pass

### API wiring

- [X] T037 [US1] PCF: write failing tests in `prosecutioncasefile-command/prosecutioncasefile-command-api/src/test/java/uk/gov/moj/cpp/prosecution/casefile/command/api/InitiateGroupProsecutionApiTest.java`, with `ExistingCaseUrnService` mocked:
  - (a) summons (`S`) group with URNs `A1`, `B2`, `C3`, where the service returns `{B2}` → the sent `GroupProsecutionList` has `caseUrnExistsInCp == TRUE` only on `B2` and `null` on the others; the service is called once with all three URNs;
  - (b) a case-insensitive match: URN `b2` and the service returns `{B2}` → flagged;
  - (c) non-summons civil group → the service is never called and all flags are `null`;
  - (d) the service throws → the exception propagates and `sender.send` is never called.
- [X] T038 [US1] PCF: in `prosecutioncasefile-command/prosecutioncasefile-command-api/src/main/java/uk/gov/moj/cpp/prosecution/casefile/command/api/InitiateGroupProsecutionApi.java`:
  - `@Inject ExistingCaseUrnService`;
  - after building the `GroupProsecutionWithReferenceData` list, if `SUMMONS.getCode().equalsIgnoreCase(initiationCode)`: collect `getCaseDetails().getProsecutorCaseReference()` (non-blank), call `findExistingCaseUrns(envelope.metadata(), urns)`, and for each item whose upper-cased URN is in the result, `setCaseUrnExistsInCp(Boolean.TRUE)`. Never set `FALSE`.

  T037 must pass, along with all existing `InitiateGroupProsecutionApiTest` tests

### Integration test

- [X] T039 [US1] PCF: add `public static void stubCaseExistByCaseUrnList(final Set<String> usedUrns)` to `prosecutioncasefile-integration-test/src/test/java/uk/gov/moj/cpp/prosecution/casefile/stub/ProgressionStub.java`:
  - `stubFor(get(urlPathEqualTo(QUERY_SEARCH)).withQueryParam("caseUrns", matching(".*")).withHeader("Accept", containing("application/vnd.progression.query.case-exist-by-caseurn-list+json")).willReturn(okJson({"caseUrns":[...]})))`, adding the `Content-Type` header the way the other stubs do;
  - add a convenience `stubCaseExistByCaseUrnListNoneUsed()` returning `[]`.
- [X] T040 [US1] PCF: in `prosecutioncasefile-integration-test/src/test/java/uk/gov/moj/cpp/prosecution/casefile/it/InitiateGroupProsecutionIT.java`, call `ProgressionStub.stubCaseExistByCaseUrnListNoneUsed()` in the setup, so the existing summons scenarios stay green (otherwise they fail closed). Also add it to the setup of any other IT that submits a civil summons group (search for `initiate-group-prosecution` under `prosecutioncasefile-integration-test/src/test/java`)
- [X] T041 [US1] PCF: add an IT scenario `shouldRejectSummonsGroupWhenCaseUrnAlreadyUsedInCp` to `InitiateGroupProsecutionIT.java`. Stub `{<urn of case 1>}` as used, submit a civil summons group of 3 cases, and assert that the public `GroupProsecutionRejected` has one `caseErrors` entry with `prosecutorCaseReference == <urn of case 1>` and code `DUPLICATED_PROSECUTION`, and that no parked-for-approval or public summons event is raised. Use the existing `InitiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised()`

**Checkpoint**: US1 works end to end in PCF.

---

## Phase 7: PR 2, PCF: application-URN reuse [US2]

**Goal**: prove the PCF behaviour when progression reports a URN that belongs to an existing summons application. PCF code is the same as US1; the two-source logic is proven by the progression tests T017–T020.

> **Correction (2026-12-07, research R15)**: progression never writes `court_application_case` for civil group summons applications, so T042 only proves PCF's handling of a stubbed response; it does **not** prove that a real civil group application's URN is blocked. That is delivered by **Phase 10 (Part C)**. On 2026-12-07 the T042 scenario was renamed `shouldRejectSummonsGroupWithSeveralCaseUrnsUsedByExistingCases` and its comment corrected (T043), and the progression application source (T015–T021) was reverted (T062).
**Independent test**: an IT scenario where several URNs are used (case and application) and errors are reported per case.

- [X] T042 [US2] PCF: add an IT scenario `shouldRejectSummonsGroupReusingUrnOfExistingSummonsApplication` to `InitiateGroupProsecutionIT.java`. Stub `{<urn A>, <urn B>}` as used (representing a pending or rejected application's master URN and an existing case), submit a summons group with `<urn A>`, `<urn B>` and a new `<urn C>`, and assert two `caseErrors` entries (A and B) and none for C
- [X] T043 [US2] PCF: add a comment above the T042 scenario explaining that the two-source behaviour is owned by progression's `case-exist-by-caseurn-list`, with a pointer to `specs/002-civil-bulk-duplicate-urn-summons-validation/research.md` R11

---

## Phase 8: Regression: backstop after approval [US3]

**Goal**: `civil-case-exists` → `RejectGroupCaseHandler` still rejects a group whose URN appeared in CP after submission.
**Independent test**: the existing ITs and unit tests for `ProgressionPublicEventProcessor.handleCivilCaseExists` / `RejectGroupCaseHandler` stay green.

- [X] T044 [US3] PCF: run the existing backstop tests (`mvn -pl prosecutioncasefile-command/prosecutioncasefile-command-handler test -Dtest='RejectGroupCaseHandlerTest'`, plus the event-processor test for `handleCivilCaseExists`) and the related `InitiateGroupProsecutionIT` scenarios. Confirm there is no change in behaviour. No production change is expected; if anything fails, stop and report

---

## Phase 9: Polish & cross-cutting

- [X] T045 PCF: `mvn clean install` (all unit tests green, and the count is at least the T002 baseline plus the new tests), then `./runIntegrationTests.sh` (requires `CPP_DOCKER_DIR`). Record the results in the PR description
- [X] T046 PCF: run the review loop (`code-reviewer` → `qa` → `spec-validator`) against the PCF diff. Specifically ask `spec-validator` to confirm:
  - the command schema matches the `GroupProsecutionWithReferenceData` field;
  - no subscription or event-schema drift;
  - the `group-cases-*` event payloads are unchanged.

  Fix and repeat until all return PASS / COMPLIANT
- [X] T047 [P] PCF: check every new or edited Java file for explicit imports only, SLF4J only, no URN values in logs, and no `var` in public APIs
- [ ] T048 [P] Update `specs/002-civil-bulk-duplicate-urn-summons-validation/spec.md` **Status** to "Implemented" with both PR links, and add the released progression version to `plan.md` (Risks: R2 resolved)
- [ ] T049 PCF: open a PR `dev/CAD-1997-bulk-summons-duplicate-urn` → `team/civil-bulk`. In the description:
  - Three-layer section: command side changed; listener none; processor none (reason: no new event; `group-cases-*` payloads unchanged, guarded by the T029 test);
  - the progression version bump;
  - the links to PR 1, the spec and the plan.

---

## Dependencies & Execution Order

```
T001 ─┬─ Phase 2 (T004→T005/T006 ∥, T007→T008)
      ├─ Phase 3 US1-prog (T009→T010, T011→T012, T013→T014)          ← needs T004–T006
      └─ Phase 4 US2-prog (T015→T016 ∥ T017→T018, T019→T020→T021)    ← needs T012 (extends the same method)
                     └─ T022 → T023 (PR 1 merged + released)
T002, T003 (parallel with PR 1)
T023 ─► Phase 5 PCF foundational (T024 → T025/T026 ∥ → T027 → T028 → T029)
          └─► Phase 6 US1-PCF:
                rule:    T030→T031 → T032→T033 → T034
                service: T035→T036                     (∥ with the rule chain)
                api:     T037→T038                     (needs T028 + T036)
                IT:      T039→T040→T041               (needs T038)
              └─► Phase 7 US2-PCF (T042→T043)          (needs T039–T041)
              └─► Phase 8 US3 regression (T044)        (after T041)
                    └─► Phase 9 polish (T045→T046, T047 ∥, T048 ∥ → T049)

Phase 10 (PR 3, Part C) depends only on code already on team/civil-bulk (T031, T034):
  T050 → T051 → T052→T053 → T054→T055 → T056→T057 → T058 → T059 → T060 → T061
  (T052/T054/T056 test chains can be written in parallel once T051 is done)
```

- **Cross-repo gate**: no PCF Java task (T024 onwards) can start before T023. T002 and T003 can run during PR 1.
- **Within PCF**: the rule chain (T030–T034) and the service chain (T035–T036) are independent and can run in parallel. The API wiring (T037–T038) joins them.

## Parallel Examples

```text
# PR 1, after T004:
T005  schema JSON           ∥  T006  example JSON         ∥  T007  DRL test
T009  repo test (cases)     ∥  T015  Liquibase index      ∥  T017  repo test (applications)

# PR 2, after T029:
T030  CaseUrnAlreadyExistsValidationRuleTest   ∥  T035  ExistingCaseUrnServiceTest

# Polish:
T047  style/log audit  ∥  T048  spec status update
```

## Implementation Strategy

- **MVP = US1** (Phases 1–3, 5–6): blocks reuse of URNs belonging to existing **cases**. It can be shipped alone if PR 1 is cut after Phase 3. That isn't recommended, because Phase 4 is small and is in the same PR.
- **Increment = US2** (Phase 4 progression, plus Phase 7 PCF IT): blocks reuse of URNs belonging to existing **summons applications**, including rejected ones. PCF needs no extra production code.
- **US3** is regression only.
- **Delivery**: PR 1 (progression: Phases 2–4) → release → PR 2 (PCF: Phases 5–9) → PR 3 (PCF: Phase 10, Part C). PR 3 has no progression dependency. PR 4 (PCF: Phase 11, Part D, CAD-2042) reuses the Part A query and has no new progression dependency. PR 5 (PCF: Phase 12, Part E, bulk defendant rule parity, CAD-2042) is independent of all other PRs.

## Summary

| Metric | Value |
|---|---|
| Total tasks | 84 (49 + 12 for Part C + 3 for the progression correction + 13 for Part D + 7 for Part E) |
| Setup / foundational / polish | 3 / 11 (T004–T008, T024–T029) / 5 |
| [US1] | 18 (progression 6, PCF 12) |
| [US2] | 9 (progression 7, PCF 2) |
| [US3] | 1 |
| PR checkpoints | 2 (T022–T023) |
| Parallel opportunities | 10 tasks marked [P], plus the rule ∥ service chains in PCF |

---

## Phase 10: PR 3, PCF: master-URN check against the master aggregate (Part C) [US2C]

**Goal**: reject a civil summons application at creation when its **master (first) URN** is already used by another summons application (group or single; pending, approved or SR-rejected), using PCF's own `ProsecutionCaseFile` state (spec Part C, research R15/R16).
**Branch**: `dev/CAD-1997-master-urn-application-check` from `team/civil-bulk`.
**Independent test**: IT submits group A, waits for `group-id-recorded-for-summons-application`, submits group B with A's master URN as master → `GroupProsecutionRejected.caseErrors[masterUrn]`.
**Contracts**: none changed (no command, event, schema, subscription or Liquibase change), so there is no contract-first task. Confirm with `spec-validator` in T060.

### Aggregate (C1)

- [X] T050 [US2C] PCF: write failing tests in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/test/java/uk/gov/moj/cpp/prosecution/casefile/aggregate/ProsecutionCaseFileTest.java` (add a compile-only `isUrnUsedBySummonsApplication()` returning `false` first, so the tests fail on assertions):
  - fresh aggregate → `false`;
  - after `GroupIdRecordedForSummonsApplication` → `true`;
  - after `DefendantsParkedForSummonsApplicationApproval` → `true`;
  - after `DefendantsParkedForSummonsApplicationApproval` then `SummonsApplicationRejected` → `true`;
  - after `GroupIdRecordedForSummonsApplication`, `receiveCCCase` with a CIVIL summons (`initiationCode = S`) for the same URN → `CcProsecutionRejected` with `DUPLICATED_PROSECUTION` (spec 1b scenario 6).
- [X] T051 [US2C] PCF: in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/main/java/uk/gov/moj/cpp/prosecution/casefile/aggregate/ProsecutionCaseFile.java`, implement `public boolean isUrnUsedBySummonsApplication()` = `groupId != null || !applicationIdToDefendantIdsMap.isEmpty() || isSummonsCaseRejected`, and make the private `summonsApplicationAlreadyExistsForUrn()` (~line 574) delegate to it. T050 must pass, and the existing `ProsecutionCaseFileTest` classes (both packages) must stay green

### Shared problem factory (C3)

- [X] T052 [P] [US2C] PCF: write a failing test in `.../validation/rules/CaseUrnAlreadyExistsValidationRuleTest.java`: `CaseUrnAlreadyExistsValidationRule.duplicatedProsecution("X")` returns the same problem the rule raises for a flagged case (code, and one value with `id`/`value` = `X`, `key` = `prosecutorCaseReference`)
- [X] T053 [US2C] PCF: extract `public static Problem duplicatedProsecution(final String urn)` in `.../validation/rules/CaseUrnAlreadyExistsValidationRule.java` and use it from `validate`. T052 and the existing rule tests must pass

### Receiver post-processing (C2)

- [X] T054 [US2C] PCF: write failing tests for `GroupProsecutionReceiver.rejectForMasterUrnInUse(List<Object>, GroupProsecutionList)` in `.../aggregate/GroupProsecutionCaseFileTest.java` (or a new `GroupProsecutionReceiverTest.java` next to it):
  - `[GroupCasesParkedForApproval]` → `[GroupProsecutionRejected]` with the same `groupProsecutions`, `channel`, `externalId`; one `caseErrors` entry for the master URN with `duplicatedProsecution(masterUrn)`; empty group and defendant errors;
  - `[GroupProsecutionRejected]` with an entry for another URN → the master entry is appended, the other entry is untouched;
  - `[GroupProsecutionRejected]` with a master entry holding a `SummonsCodeValidationRule` problem → `DUPLICATED_PROSECUTION` is added to that same entry;
  - `[GroupProsecutionRejected]` whose master entry already has `DUPLICATED_PROSECUTION` (progression flag) → unchanged, no duplicate problem;
  - `[GroupCasesReceived]` and `[]` → returned unchanged;
  - other events in the list keep their position.
- [X] T055 [US2C] PCF: implement `rejectForMasterUrnInUse` in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/main/java/uk/gov/moj/cpp/prosecution/casefile/aggregate/GroupProsecutionReceiver.java`, building `GroupProsecutionRejected` the same way `evaluate` does. Explicit imports only. T054 must pass

### Handler wiring (C4)

- [X] T056 [US2C] PCF: write failing tests in `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/test/java/uk/gov/moj/cpp/prosecution/casefile/command/handler/GroupProsecutionHandlerTest.java`, with `EventSource`/`AggregateService` mocked to return a `ProsecutionCaseFile` for the master `caseId`:
  - master `isUrnUsedBySummonsApplication()` and a **different** `groupId` → the group stream receives `GroupProsecutionRejected` (not `GroupCasesParkedForApproval`);
  - master used by a single summons (`getGroupId() == null`) → rejected;
  - master unused → appended events unchanged;
  - master `groupId` equals the incoming `groupId` (redelivery) → unchanged;
  - non-summons group (`initiationCode` `C`/civil case) → the master stream is never loaded;
  - the master stream is never appended to;
  - order: `getStreamById(masterCaseId)` is called **after** the receiver evaluation (use Mockito `InOrder` on the enrichers / `eventSource`);
  - an exception loading the master aggregate propagates.
- [X] T057 [US2C] PCF: in `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/main/java/uk/gov/moj/cpp/prosecution/casefile/command/handler/GroupProsecutionHandler.java`, after `evaluate(...)` and before loading the group aggregate: find the master (`getIsGroupMaster()`), and if its initiation code is `S`, load its `ProsecutionCaseFile` read-only and apply `rejectForMasterUrnInUse` when the URN is used by a different application. Log at INFO with submission id and group id only (no URN). T056 must pass

### Integration test

- [X] T058 [US2C] PCF (**passed 2026-12-07**: `InitiateGroupProsecutionIT` 23/23 green against Docker): added `shouldRejectSummonsGroupWhoseMasterUrnIsUsedByAPendingSummonsApplication` and `shouldRejectSummonsGroupWhoseMasterUrnIsUsedByARejectedSummonsApplication` (instead of the single `shouldRejectSummonsGroupWhoseMasterUrnIsUsedByExistingApplication` planned) to `prosecutioncasefile-integration-test/src/test/java/uk/gov/moj/cpp/prosecution/casefile/it/InitiateGroupProsecutionIT.java`: submit group A (summons, new URNs) and wait for `EventSelector.EVENT_GROUP_ID_RECORDED_FOR_SUMMONS_APPLICATION`; submit group B with a new `groupId`/submission id, A's master URN as **master**, plus new member URNs; assert the public `GroupProsecutionRejected` has exactly one `caseErrors` entry (A's master URN, `DUPLICATED_PROSECUTION`) and no parked event for B. Keep the default `stubCaseExistByCaseUrnListNoneUsed()` so the rejection is proven to come from Part C. Add a regression scenario: B with a fresh master is parked. If a single-case civil summons IT helper exists, add spec 1b scenario 6 as well

### Close-out

- [ ] T059 PCF: `mvn clean install` green, then `./runIntegrationTests.sh` (re-run only failed ITs against the live env). Progress 2026-12-07: `mvn clean install` green (1526 unit tests); `InitiateGroupProsecutionIT` 23/23 green; full IT suite not yet run
- [ ] T060 PCF: review loop (`code-reviewer` → `qa` → `spec-validator`) on the PR 3 diff. Ask `spec-validator` to confirm: no contract artefact changed; no new event; listener and processor untouched; the master stream is read-only
- [X] T062 PROG: remove the `court_application_case` source on `team/civil-bulk` (R17), test-first:
  - view tests: assert `courtApplicationCaseRepository` is never touched by `caseExistsByCaseUrnList` (red), remove the application-only and union tests;
  - `ProsecutionCaseQuery` uses `searchCaseRepository.findReferencesIn` only (green); drop `CourtApplicationCaseRepository.findCaseReferencesIn` and its repository tests;
  - delete `add-index-court-application-case-upper-case-reference.xml` and its include in `view-store-db-changelog.xml` (never run in production, so no drop changeset);
  - RAML and response-schema descriptions: "existing prosecution case"; remove the two court-application scenarios from `CaseExistByCaseUrnListIT`.
- [ ] T063 PROG: run `CaseExistByCaseUrnListIT` against the Docker env (**done 2026-12-07**: 2/2 green; `ProsecutionCaseQueryViewTest` 60/60, `CourtApplicationCaseRepositoryTest` 3/3), commit on `team/civil-bulk`, and cut the next CIVIL-BULK snapshot; then bump PCF's progression pin (T024)
- [X] T064 PCF: correct the comments and the command-schema description that said progression reports court-application URNs (`InitiateGroupProsecutionApi`, `GroupProsecutionWithReferenceData`, `CaseUrnAlreadyExistsValidationRule`, `ProgressionStub`, the command schema JSON), and rename the T042 IT scenario
- [ ] T061 PCF: PR `dev/CAD-1997-master-urn-application-check` → `team/civil-bulk`. Three-layer section: command side only (handler + aggregate query + receiver post-processing); listener none; processor none (no new or changed event). List Open Items O1–O3 from the spec as known limitations

---

## Phase 11: PR 4, PCF: progression case lookup for single-case civil summons (Part D) [US1C]

**Status**: specified 2026-12-07, **implemented 2026-12-09** on `dev/CAD-2042-single-civil-case-urn-check` (uncommitted at time of writing).
**Goal**: reject a single civil case (`initiate-cc-prosecution`, `isCivil`, channel CIVIL/MCC/CPPI, initiation code `S` or `O`; SPI excluded) at creation when progression reports its URN as used by an existing case (spec User Story 1c).
**Branch**: new `dev/CAD-2042-…` branch from `team/civil-bulk` (after the Part C branch `dev/CAD-2042-civil-bulk-master-urn-application-check` merges, or based on it).
**Independent test**: IT with progression stubbed to report the URN → `CcProsecutionRejected.civilCaseErrors[urn]` with `DUPLICATED_PROSECUTION`; stubbed none → parked as today.
**Decided**: O4 (2026-12-09): CIVIL, MCC, CPPI; `S` and `O`; SPI unchanged. O5 (2026-12-09): no key changes; when both checks fire, keep the guard's `key = urn` problem.

### Contract (D4)

- [x] T070 [US1C] PCF: add optional `caseUrnExistsInCp` (boolean, description as in `contracts/prosecutioncasefile.command.initiate-prosecution-with-reference-data.md`) to `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/raml/json/schema/prosecutioncasefile.command.initiate-prosecution-with-reference-data.json`; optionally add it to the sample `src/raml/json/prosecutioncasefile.command.initiate-prosecution-with-reference-data.json`

### Aggregate: carry the flag (D2, D3, D5)

- [x] T071 [US1C] PCF: failing test in `prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate/src/test/java/uk/gov/moj/cps/prosecutioncasefile/ProsecutionCaseFileTest.java`: civil-channel, `isCivil`, initiation code `S` `receiveCCCase` with `caseUrnExistsInCp = TRUE` and no prior stream state → `CcProsecutionRejected` with `civilCaseErrors` = one entry for the URN containing `DUPLICATED_PROSECUTION`. Parameterise for MCC civil `S` (→ `caseErrors`). Confirm it fails because the flag is dropped (R19), not for a setup reason
- [x] T072 [US1C] PCF: failing test: same as T071 with duplicate defendants in the payload (exercises `getDeduplicatedProsecution`) → still rejected (**skipped**: `getDeduplicatedProsecution` returns early unless the channel is SPI, which Part D excludes; copying the flag there is defensive only)
- [x] T073 [US1C] PCF: failing test for `ProsecutionCaseFileHelper.setCivilFees`: the returned `ProsecutionWithReferenceData` keeps `caseUrnExistsInCp` (in the helper's existing test class, or a new `ProsecutionCaseFileHelperTest`) (**covered indirectly**: the T071 aggregate test fails without the `setCivilFees` copy; no helper test class exists)
- [x] T074 [US1C] PCF: copy `caseUrnExistsInCp` in `ProsecutionCaseFileHelper.setCivilFees`, `ProsecutionCaseFile.getDeduplicatedProsecution` and `ProsecutionCaseFile.updateInitiationCodeForNewDefendantsForSpi` (one small shared copy, e.g. a constructor or helper that keeps every wrapper field); T071–T073 green
- [x] T075 [US1C] PCF: failing test, then fix (D3): flag `TRUE` **and** prior `prosecutionReceived` on the stream → exactly one `DUPLICATED_PROSECUTION` for the URN, and it is the guard's `ProblemValue(null, "urn", <urn>)` (O5); cover CIVIL (`civilCaseErrors`) and MCC (`caseErrors`). Also assert rule-only → `ProblemValue(<urn>, "prosecutorCaseReference", <urn>)`
- [x] T090 [US1C] PCF: failing test, then fix (D7): `CcProsecutionValidationRuleProviderTest` asserts `CaseUrnAlreadyExistsValidationRule` is in `getCaseValidationRulesForCivil("O")` and non-civil lists are unchanged; `ProsecutionCaseFileTest` civil `O` on CIVIL (`civilCaseErrors`) and MCC (`caseErrors`) with the flag → rejected; `GroupProsecutionCaseFileTest` group civil `O` (flag never set) → unchanged. Then add the rule to the non-`S` branch (group `O` unchanged: `InitiateGroupProsecutionApiTest` already asserts no lookup for `O`)
- [x] T076 [US1C] PCF: test (D5): an accepted civil summons (flag `null`) → the `DefendantsParkedForSummonsApplicationApproval` payload serialised by the framework mapper has no `caseUrnExistsInCp` (done for `DefendantsParkedForSummonsApplicationApproval`; `CcCaseReceived` uses the same class and mapper)

### Command API (D1)

- [x] T077 [US1C] PCF: failing tests in `prosecutioncasefile-command/prosecutioncasefile-command-api/src/test/java/uk/gov/moj/cpp/prosecution/casefile/command/api/InitiateCCProsecutionApiTest.java` with a mocked `ExistingCaseUrnService`:
  - civil, `S` and `O`, on CIVIL, MCC and CPPI, URN reported used (mixed case / surrounding spaces in the request) → sent `ProsecutionWithReferenceData.getCaseUrnExistsInCp()` is `TRUE`;
  - civil, not reported → `null`;
  - SPI civil `S`/`O`, non-civil (any channel), other initiation code, blank URN → service never called;
  - service throws → exception propagates and `sender` is never called;
  - the URN looked up is the **enriched** `prosecutorCaseReference`.
- [x] T078 [US1C] PCF: implement D1 in `InitiateCCProsecutionApi` (inject `ExistingCaseUrnService`; set the flag only to `TRUE`; no URN in logs); T077 green

### Integration tests (D6)

- [x] T079 [US1C] PCF: find every IT that submits a single civil case (`S` or `O`) on CIVIL, MCC or CPPI through `initiate-cc-prosecution` (including MCC civil `O` scenarios and the MCC/CPPI follow-up summons scenarios; SPI-only ITs need nothing) (start with `InitiateCCProsecutionIT`, `InitiateSummonsProsecutionIT`, `ValidationErrorIT`, `CpsServeMaterialIT`) and add `ProgressionStub.stubCaseExistByCaseUrnListNoneUsed()` to their setup; they must stay green with D1 in place (done differently: default stub in `StubUtil.resetStubs()`, see spec D6 as built)
- [x] T080 [US1C] PCF: new scenarios in `prosecutioncasefile-integration-test/src/test/java/uk/gov/moj/cpp/prosecution/casefile/it/InitiateCCProsecutionIT.java`: progression stubbed to report the URN → public/private `CcProsecutionRejected` with `DUPLICATED_PROSECUTION` for the URN; stubbed none → parked (`S`) / received (`O`) as today; cover CIVIL `S`, CIVIL `O` and MCC `O`; SPI civil `S` with progression reporting the URN → unchanged (done by extending `ValidationErrorIT` and `InitiateSummonsProsecutionIT` instead, see spec D6 as built)

### Close-out

- [x] T081 PCF: `mvn clean install`; run the T079/T080 ITs against Docker, then the full suite (re-run only failed ITs; never alongside another repo's ITs)
- [x] T082 PCF: review loop (`code-reviewer` → `qa` → `spec-validator`; ask `spec-validator` to confirm only the one optional schema field changed, no event/subscription change, listener and processor untouched), commit with a `CAD-2042` message, push, and PR into `team/civil-bulk`. Three-layer section: command side only (code-reviewer and spec-validator run 2026-12-09; findings fixed; qa agent not run, tests run directly)

---

## Phase 12: PR 5, PCF: defendant rule parity for civil bulk submissions (Part E) [US1D]

**Status**: implemented 2026-12-08 on `dev/CAD-2042-civil-bulk-master-urn-application-check` (uncommitted). `mvn clean install` green (1528 unit tests); affected ITs green; code review PASS (test fixes applied: next-year perceived birth year, strict stubbing, import order). Full PCF IT suite green (T088). Remaining: commit/PR (T089). Follow-up raised by the review, not in scope: `DefendantPerceivedBirthYearValidationRule` throws `NumberFormatException` on a non-numeric `perceivedBirthYear` (schema has no pattern), which fails the whole command instead of rejecting it; this is pre-existing on single civil.
**Approach**: extend existing tests instead of adding new ones wherever possible (user direction 2026-12-08).
**Goal**: run the 12 agreed defendant rules (spec Part E table: ethnicity ×4, email ×6, perceived birth year, post code) for civil bulk `S` and `O`, as single civil cases already do (spec User Story 1d, research R20).
**Branch**: new `dev/CAD-2042-…` branch from `team/civil-bulk`. Independent of Phases 10–11.
**Independent test**: IT submitting a civil bulk with invalid defendant values → `GroupProsecutionRejected.defendantErrors` with the codes.
**Decided**: O6 (both `S` and `O`), O7 (offence rules, PNC, CRO, defendant initiation code and the hearing-vs-offence-date rule excluded), 2026-12-08.

### Rule wiring (E1)

- [X] T083 [US1D] PCF: `CcProsecutionValidationRuleProviderTest`: rewrote the existing `shouldIncludeExtraDefendantRulesForSingleCivilCaseOnly` (it asserted bulk has **no** observed ethnicity / post code) as `shouldApplySingleCivilDefendantRulesToGroupCivilCasesExceptOffencePncCroAndInitiationCodeRules`. It checks that:
  - bulk `S` and `O` contain each of the 12 rules exactly once and none of the excluded ones (five offence rules, `PncIdSpiValidationRule`, `CroNumberSpiValidationRule`, `DefendantInitiationCodeValidationRule`, `DateOfHearingValidationAndEnricherRule`);
  - no rule repeats;
  - single civil is unchanged;
  - MCC civil holds no rule twice.
  Red confirmed: `S group civil rules should contain SelfDefinedEthnicityValidationAndEnricherRule once ==> expected: <1> but was: <0>`
- [X] T084 [US1D] PCF: added one `@ParameterizedTest` (`S`, `O`), `shouldRejectCivilGroupWithDefendantProblemsThatSingleCivilCasesAlsoReport`, to `GroupProsecutionCaseFileTest`; `GroupProsecutionReceiverTest` only covers Part C post-processing. Defendant 1 breaks all 12 rules → `GroupProsecutionRejected` with exactly those 14 problems; defendant 2 is valid in the same submission → no defendant error. Red confirmed: `S` gave `GroupCasesParkedForApproval`, `O` gave `GroupCasesReceived`
- [X] T085 [US1D] PCF: `CcProsecutionValidationRuleProvider`: `GROUP_CIVIL_ONLY_DEFENDANT_RULE_SET` (12 rules) and `GROUP_CIVIL_BULK_DEFENDANT_RULE_SET` (= `GROUP_CIVIL_DEFENDANT_RULE_SET` + that set) mapped to `SUMMONS` and `OTHER`; `GROUP_CIVIL_DEFENDANT_RULE_SET` unchanged (MCC civil). T083–T084 green; aggregate module 634 tests green, no existing fixture changed

### Integration tests (E5)

- [X] T086 [US1D] PCF: combined, no new scenario. `command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-invalid-offence-code.json` now also carries `selfDefinedInformation.ethnicity = "ZZ"`, `personalInformation.observedEthnicity = 99` and `contactDetails.primaryEmail = "not-an-email"`. Its two scenarios in `InitiateGroupProsecutionIT` (bulk `O` and `S`) were renamed to `…OrDefendantDetailsAreInvalid…`; they assert `OFFENCE_CODE_NOT_SUPPORTED`, `DEFENDANT_SELF_DEFINED_ETHNICITY_INVALID`, `DEFENDANT_OBSERVED_ETHNICITY_INVALID` and `DEFENDANT_PRIMARY_EMAIL_ADDRESS_INVALID` through one shared assertion helper. Post codes are not in the IT: the command schema (`ukGovPostCode`) rejects a bad one before the rule runs
- [X] T087 [US1D] PCF: ran against Docker on 2026-12-08: `InitiateGroupProsecutionIT` 23/23 and `ValidationErrorIT` (holds the MCC civil `mcc_civil_all_defendant_level_errors_problem.json` check) 46/46, all green

### Close-out

- [X] T088 PCF: `mvn clean install` green (1528 unit tests); `InitiateGroupProsecutionIT` 23/23 and `ValidationErrorIT` 46/46; **full PCF IT suite 2026-12-08: 246 tests across 20 IT classes, 0 failures, 0 errors, 2 skipped** (fresh containers, PCF only)
- [ ] T089 PCF: review loop (`code-reviewer` → `qa` → `spec-validator`; confirm no contract artefact changed, listener and processor untouched), commit with a `CAD-2042` message, push, and PR into `team/civil-bulk`. Three-layer section: command side only
