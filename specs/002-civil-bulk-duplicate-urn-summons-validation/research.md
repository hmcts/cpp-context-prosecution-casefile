# Research: Civil Bulk Duplicate URN (spec 002)

Explored on 2026-11-26. Branches: PCF `team/civil-bulk`, staging-prosecutors-civil `team/civil-bulk`, progression `team/civil-bulk` (all are sibling checkouts under `~/work/github-codebase/`).

## Current end-to-end flow

1. **staging-civil** converts the summons application into a group prosecution
   (`stagingprosecutorscivil-event-processor/.../converter/ProsecutionCaseToGroupProsecutionConverterForSummons.java`)
   and sends `prosecutioncasefile.command.initiate-group-prosecution`.
   - Case IDs come from `SystemIdMapperService.getCppCaseIdMapFor`, which maps URN → case ID (`OU_URN` → `CASE_FILE_ID`). **The same URN always resolves to the same existing case ID.**
   - The CSV path already rejects a URN repeated within the same file (`SummonsProsecutionCsvToJsonConverter` → `ComplaintsFileValidationError.DUPLICATE_CASE_URN`).
2. **PCF command API** `InitiateGroupProsecutionApi` enriches the cases and defendants with reference data, then sends `prosecutioncasefile.command.initiate-group-prosecution-with-reference-data`.
3. **PCF command handler** `GroupProsecutionHandler` → `GroupProsecutionReceiver.evaluate(...)`:
   - `validate(groupProsecutionList, referenceDataQueryService, getGroupCasesValidationRules())`
   - Rules (`CcProsecutionValidationRuleProvider.getGroupCasesValidationRules`): `CaseCountValidationRule`, `OneDefendantPerProsecutionCaseValidationRule`, `OneOffencePerDefendantValidationRule`, `SameOffenceCodeValidationRule`, `HearingDateValidationRule`, `DuplicateProsecutionReferenceValidationRule`.
   - `DuplicateProsecutionReferenceValidationRule` only detects a URN repeated **within the submission**.
   - On errors it emits `GroupProsecutionRejected`. Otherwise, for initiation code `S` it emits `GroupCasesParkedForApproval`, and for civil it emits `GroupCasesReceived`.
   - Rules only receive `ReferenceDataQueryService` as context. **There is no access to progression**, so data from progression has to be put on the `GroupProsecutionList` beforehand.
4. **Approval (SA)**: PCF processor → `progression.command.initiate-court-proceedings-for-group-cases`.
5. **Progression** `InitiateCourtProceedingsForGroupCasesHandler.verifyCaseCreationEvent` (line ~90):
   - For each case **ID**, it checks `eventSource.getStreamById(caseId).size() > 0`, and returns the **first** case ID that already has a stream.
   - If one is found: `GroupCaseAggregate.raiseGroupCaseExists` → `progression.event.civil-case-exists` → `CivilCaseExistsProcessor` → `public.progression.events.civil-case-exists`.
   - Single (non-group) civil: `CaseAggregate` line ~1100 raises `civilCaseExists()`.
6. **PCF** `ProgressionPublicEventProcessor.handleCivilCaseExists` → `prosecutioncasefile.command.handler.reject-group-cases` → `RejectGroupCaseHandler` → `GroupProsecutionCaseFile.rejectGroupProsecution([DUPLICATED_PROSECUTION, urn])`.

## Progression queries available (team/civil-bulk)

- `progression.query.case-exist-by-caseurn` (`ProsecutionCaseQuery.java:710`): takes `{caseUrn}`, upper-cases it, runs `searchCaseRepository.findByCaseUrn`, and returns `{caseId}` if found, `{}` otherwise. **One URN per call.** Already used by listing, businessprocesses and results.
- `progression.query.search-cases-by-caseurn`, `progression.query.search-cases`: search variants.
- `progression.query.prosecutioncase` (`{caseId}`): already called from the PCF command API (`SubmitCCApplicationApi`, `PleadOnlineApi`) via `requester.requestAsAdmin`.
- There is **no bulk** "which of these URNs exist" query. `team/civil-bulk` only adds `progression.query.group-cases`.
- PCF's client for remote progression queries: `prosecutioncasefile-progression-service/.../ProgressionServiceImpl.java` (`@ServiceComponent(COMMAND_API) Requester`). This is a natural place for a new `caseExistsByUrn` method.

## Related PCF single-case logic (spec 001 territory)

- `ProsecutionCaseFile` lines ~281 and ~530: `prosecutionReceived || summonsApplicationAlreadyExistsForUrn()` → `DUPLICATED_PROSECUTION`.
- `summonsApplicationAlreadyExistsForUrn()` (line ~574) uses aggregate state (`applicationIdToDefendantIdsMap`, `isSummonsCaseRejected`). This works only because the case ID is stable per URN.

## Key files to touch (proposed)

| File | Change |
|---|---|
| `prosecutioncasefile-command/prosecutioncasefile-command-api/src/main/java/.../InitiateGroupProsecutionApi.java` | Look up the URNs in progression and set `existingCaseUrns` |
| `prosecutioncasefile-progression-service/.../ProgressionService(Impl).java` | Add `caseExistsByUrn(String)` (optional; or inline the requester) |
| `prosecutioncasefile-domain/prosecutioncasefile-domain-event/.../domain/GroupProsecutionList.java` | Add an optional `existingCaseUrns` |
| `...command-handler/src/raml/json/schema/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json` (verify exact location) | Add the optional array |
| `prosecutioncasefile-domain-aggregate/.../validation/rules/groupcases/CaseUrnAlreadyExistsValidationRule.java` | New |
| `.../validation/provider/CcProsecutionValidationRuleProvider.java` | Register the rule in `getGroupCasesValidationRules()` |
| Integration test WireMock stubs | Stub for `progression.query.case-exist-by-caseurn` |

---

# Phase 0: Planning research (2026-11-30)

Each item gives the decision, the rationale, and the alternatives considered.

## R1. Where the PCF progression lookup lives

- **Decision**: a new command-api service, `prosecutioncasefile-command-api/.../command/api/service/ExistingCaseUrnService.java`, with `@Inject @ServiceComponent(COMMAND_API) Requester`. It is injected into `InitiateGroupProsecutionApi`.
- **Rationale**: the command-api module does **not** depend on `prosecutioncasefile-progression-service`. Its existing progression calls (`SubmitCCApplicationApi:162`, `PleadOnlineApi`) use an inline `Requester.requestAsAdmin`, and its helpers live in `command/api/service/` (`CaseDetailsEnrichmentService`, `IdGenerationService`). Keeping the call there avoids a new module dependency.
- **Alternatives**: add `findExistingCaseUrns` to `ProgressionServiceImpl`, which would need a new pom dependency from command-api → progression-service. Rejected as a larger blast radius for no gain. *This supersedes the spec's earlier mention of `ProgressionServiceImpl`.*

## R2. How the remote call is routed

- **Decision**: no extra wiring. Bump `progression.version` in the root `pom.xml` to a progression `team/civil-bulk` release that contains the new mapping.
- **Rationale**: `prosecutioncasefile-command-api/pom.xml:136-146` feeds the `progression-query-api` **raml classifier** at `${progression.version}` into `rest-client-generator-plugin`. The remote client for `progression.query.case-exist-by-caseurn-list` is generated from that RAML, so without the bump the requester has no route for the action name.
- **Risk**: PCF currently pins `17.104.308` (main line), while progression `team/civil-bulk` is on `17.0.317-CIVIL-BULK-SNAPSHOT` (a different version line). The bump must point at a `*-CIVIL-BULK` release, and the other progression artefacts used by PCF must stay compatible. The release owner needs to confirm this. Note that CLAUDE.md's `progression=17.0.246` is stale.

## R3. Progression request parameter

- **Decision**: a new `caseUrns` query parameter (a comma-separated string) on the existing `GET /search` resource, plus a new `(mapping)` with response type `application/vnd.progression.query.case-exist-by-caseurn-list+json`.
- **Rationale**: `/search` already has the precedent `caseIds` ("caseId(s) - comma separated", `progression-query-api.raml:483`) and `caseUrn`, and its mappings share one resource, distinguished by media type.
- **Alternatives**: a new resource path or a POST. Rejected because they don't match the query RAML conventions.

## R4. Progression repository

- **Decision**: add a `findReferencesIn` method with `@Query("from SearchProsecutionCaseEntity sc where sc.reference in (:caseUrns)")` and `@QueryParam("caseUrns") List<String>`, returning entities. The view maps them to distinct `reference` values.
- **Rationale**: the existing `findByCaseUrn` matches on the entity field **`reference`** (not `caseUrn`), with the input upper-cased by the caller. A single `IN` query per batch of at most 400 is well within Postgres limits.
- **Alternatives**: loop over `findByCaseUrn`, which would mean 400 queries per batch. Rejected.

## R5. Access control

- **Decision**: a new DRL rule in `progression-query-api/.../accesscontrol/query-access-control.drl`, copying the group list from `case-exist-by-caseurn` (line ~231), which includes "System Users".
- **Rationale**: PCF calls with `requestAsAdmin`, which runs as a system user. This is the same access the existing single-URN query grants.

## R6. Batching

- **Decision**: build batches greedily. Close a batch when adding the next URN would exceed **400 URNs** or **7168 chars** of the URL-encoded, comma-joined value (`URLEncoder.encode(..., UTF_8)`). A single URN longer than the length budget goes in a batch of its own. Batches are called sequentially. Input is de-duplicated with `toUpperCase(Locale.ROOT)` and blanks are dropped.
- **Rationale**: 5000 URNs gives at most 13 calls; the 8 KB URL limit was agreed in the spec. `prosecutorCaseReference` has no `maxLength` in `case-details.json`, so a length guard is required.
- **Alternatives**: parallel batch calls. Rejected for v1, because at most 13 sequential calls is acceptable and avoids thread-management code in a JEE component.

## R7. The flag must not change persisted event payloads

- **Decision**: `caseUrnExistsInCp` is a `Boolean` on `GroupProsecutionWithReferenceData` and `ProsecutionWithReferenceData`. It is only ever set to `TRUE` and is never assigned `FALSE`.
- **Rationale**: `GroupProsecutionWithReferenceData` is embedded in `group-cases-received` / `group-cases-parked-for-approval`, and `ProsecutionWithReferenceData` appears in `cc-prosecution-received` payloads (see the IT expected JSON). A flagged case is always rejected, so accepted events never carry `TRUE`. Those event schemas don't set `additionalProperties: false`.
- **Verification task**: I couldn't find the framework `ObjectMapperProducer` in the local `.m2`, so null-omission is **unverified**. A unit test must serialise a `GroupProsecutionList` with the framework `ObjectToJsonObjectConverter` and assert that the key is absent when the flag is null. If null fields *are* written, add `@JsonInclude(NON_NULL)` on the field.

## R8. Problem shape

- **Decision**: `ProblemCode.DUPLICATED_PROSECUTION`, with a single `ProblemValue(id = urn, key = "prosecutorCaseReference", value = urn)`.
- **Rationale**: it reuses the existing code that downstream consumers (staging-civil) already map. The value identifies the field. Case attribution comes from the enclosing `CaseProblem.prosecutorCaseReference`.

## R9. Rule package and registration

- **Decision**: `validation/rules/CaseUrnAlreadyExistsValidationRule.java`, next to `SummonsCodeValidationRule` (the case-level rules live in the root `rules` package). It is added to the summons branch of `CcProsecutionValidationRuleProvider.getCaseValidationRulesForCivil`.
- **Rationale**: this is the existing home for case-level `ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>` rules.

## R10. Integration-test stubbing

- **Decision**: a new `ProgressionStub.stubCaseExistByCaseUrnList(Set<String> existing)` that stubs `GET /progression-service/query/api/rest/progression/search` (`QUERY_SEARCH`) with `Accept` matching `application/vnd.progression.query.case-exist-by-caseurn-list+json`. A default stub returning `{"caseUrns":[]}` is registered in the `InitiateGroupProsecutionIT` setup, so the existing summons ITs keep passing.
- **Rationale**: `ProgressionStub` already defines `QUERY_SEARCH` and stubs by path and media type. Without a default stub, every existing summons group IT would fail closed.

## R11. Where an existing summons application's URN lives (added 2026-11-30, Decision 3 → in scope)

- **Decision**: match `court_application_case.case_reference` in progression's viewstore, in the same `case-exist-by-caseurn-list` query.
- **Trace**:
  1. PCF `GroupCasesParkedForApprovalToCourtApplicationProceedingsConverter.java:101` sends the court application with **one** `courtApplicationCase`, the master case, whose `caseURN` is the master `prosecutorCaseReference`.
  2. Progression `ApplicationAggregate.initiateCourtApplicationProceedings` (≈600) sets `applicationReference` from the linked case URNs (`generateApplicationReference`, ≈1125), so it equals the master URN.
  3. `ApplicationAggregate.referApplication` (≈817) raises `court-application-added-to-case` when the application is linked to a case. `CourtApplicationEventListener.processCourtApplicationAddedToCase` (124) then writes `court_application_case(application_id, case_id, case_reference = master URN)`.
  4. UI search is **unified search** (Elasticsearch), fed by `progression-event-indexer` on `court-application-created` (`ApplicationMapper` indexes `applicationReference`). AAAG reads `court_application`.
  5. `search_prosecution_case` gets applications **only when they have no linked case** (`CourtApplicationEventListener.makeStandaloneApplicationSearchable`, 466). That's why the case-only query misses group summons applications.
- **Lifecycle**: rows are deleted only by `CourtApplicationDeletedEventListener` on `court-application-hearing-deleted` and `court-application-deleted-bdf`. **SR rejection does not delete them**, so a rejected application keeps its URN in use (user requirement).
- **Alternatives**: a PCF viewstore reservation table (needs new listener, query and table plus a CATCHUP backfill), or querying unified search (a cross-context index, not the source of truth). Both rejected.

## R12. Query and index for `court_application_case`

- **Decision**: add `CourtApplicationCaseRepository.findCaseReferencesIn(List<String>)`, a DeltaSpike `@Query("select distinct upper(e.caseReference) from CourtApplicationCaseEntity e where upper(e.caseReference) in (:caseUrns)")`. Add a progression viewstore Liquibase changelog creating the index `idx_court_application_case_upper_case_reference ON court_application_case (UPPER(case_reference))`.
- **Rationale**: `case_reference` is stored as received (not upper-cased, see `processCourtApplicationAddedToCase`), so matching must be case-insensitive. No index exists on this column, and without one each batch of 400 would scan the whole table.
- **Note**: a functional index needs a `<sql>` changeset. It must be registered in the progression viewstore liquibase master file, otherwise it never applies (CLAUDE.md gotcha 3, which applies to progression too).

## R13. Union semantics and response

- **Decision**: the view returns the distinct, upper-cased union of (1) `search_prosecution_case.reference` and (2) `court_application_case.case_reference`. The response does not say which source matched.
- **Rationale**: PCF treats both the same way (same flag, same rule, same `DUPLICATED_PROSECUTION`). Non-summons applications linked to existing cases are already covered by (1), so including them in (2) changes nothing.
- **Known window**: `court_application_case` is written asynchronously. A second submission that arrives seconds after the first can slip through; the backstop after approval (`civil-case-exists`) still applies.

## R14. Code-review follow-ups (2026-11-30)

- **Fail-closed covers an empty or odd response.** `ExistingCaseUrnService` throws `IllegalStateException` when progression returns no payload (e.g. a 404 or routing mismatch) or a payload without a `caseUrns` array. Previously that would have read as "no URN used".
- **Summons scope is decided per case.** `InitiateGroupProsecutionApi` looks up and flags only cases whose *own* `initiationCode` is `S`. That is the same per-case decision the receiver uses to choose case rules, so a non-summons case in a mixed group can never carry `TRUE`.
- **Case-insensitivity is confirmed on both sides.** PCF sends upper-cased URNs and compares upper-cased. Progression stores `search_prosecution_case.reference` upper-cased and matches `court_application_case` with `UPPER()` on both sides (R4, R12).
- **Known limitations (state them in the PR):**
  - Nothing is re-checked when a parked group is approved. The `civil-case-exists` backstop covers cases.
  - Two summons submissions with the same URN that are both in flight before progression has projected the first application can both pass. The backstop applies.
