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

> **Superseded for civil group summons by R15 (2026-12-07).** Step 3 below does not happen for these applications, so `court_application_case` has no row for them.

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

> **Reverted 2026-12-07 (R15).** The repository method, the query's use of it, and the index were removed from progression `team/civil-bulk`; the changelog `add-index-court-application-case-upper-case-reference.xml` and its include were deleted outright (it never ran in production, so no drop changeset is needed).

- **Decision**: add `CourtApplicationCaseRepository.findCaseReferencesIn(List<String>)`, a DeltaSpike `@Query("select distinct upper(e.caseReference) from CourtApplicationCaseEntity e where upper(e.caseReference) in (:caseUrns)")`. Add a progression viewstore Liquibase changelog creating the index `idx_court_application_case_upper_case_reference ON court_application_case (UPPER(case_reference))`.
- **Rationale**: `case_reference` is stored as received (not upper-cased, see `processCourtApplicationAddedToCase`), so matching must be case-insensitive. No index exists on this column, and without one each batch of 400 would scan the whole table.
- **Note**: a functional index needs a `<sql>` changeset. It must be registered in the progression viewstore liquibase master file, otherwise it never applies (CLAUDE.md gotcha 3, which applies to progression too).

## R13. Union semantics and response

> **Reverted 2026-12-07**: the view returns `search_prosecution_case.reference` matches only.

- **Decision** (original): the view returns the distinct, upper-cased union of (1) `search_prosecution_case.reference` and (2) `court_application_case.case_reference`. The response does not say which source matched.
- **Rationale**: PCF treats both the same way (same flag, same rule, same `DUPLICATED_PROSECUTION`). Non-summons applications linked to existing cases are already covered by (1), so including them in (2) changes nothing.
- **Known window**: `court_application_case` is written asynchronously. A second submission that arrives seconds after the first can slip through; the backstop after approval (`civil-case-exists`) still applies.

## R14. Code-review follow-ups (2026-11-30)

- **Fail-closed covers an empty or odd response.** `ExistingCaseUrnService` throws `IllegalStateException` when progression returns no payload (e.g. a 404 or routing mismatch) or a payload without a `caseUrns` array. Previously that would have read as "no URN used".
- **Summons scope is decided per case.** `InitiateGroupProsecutionApi` looks up and flags only cases whose *own* `initiationCode` is `S`. That is the same per-case decision the receiver uses to choose case rules, so a non-summons case in a mixed group can never carry `TRUE`.
- **Case-insensitivity is confirmed on both sides.** PCF sends upper-cased URNs and compares upper-cased. Progression stores `search_prosecution_case.reference` upper-cased and matches `court_application_case` with `UPPER()` on both sides (R4, R12).
- **Known limitations (state them in the PR):**
  - Nothing is re-checked when a parked group is approved. The `civil-case-exists` backstop covers cases.
  - Two summons submissions with the same URN that are both in flight before progression has projected the first application can both pass. The backstop applies.

## R15. `court_application_case` is empty for civil group summons applications; options (2026-12-03, decided 2026-12-07)

- **Finding** (verified on progression `team/civil-bulk`, 2026-12-03): PCF sends civil group summons applications with a `FIRST_HEARING` application type. `ApplicationAggregate.isApplicationLinkedToCase()` excludes `FIRST_HEARING`, so `court-application-added-to-case` is never raised and `court_application_case` never gets a row. R11 step 3 does not apply; the progression lookup cannot see these application URNs.
- **Options considered**:
  - **A.** Query `court_application.payload` with `CAST(payload AS jsonb)` (optionally with an expression index). **Rejected by the user**: full-table JSON parsing on a large table.
  - **B.** A new indexed `application_reference` column in progression, plus a backfill. Works, but needs another progression schema change and release.
  - **C.** Make progression write `court_application_case` for `FIRST_HEARING`. Changes the table's meaning for every consumer. Not recommended.
  - **D.** PCF-only: check the incoming master case's own `ProsecutionCaseFile` aggregate. **Chosen 2026-12-07.**
- **Why D works** (code references):
  1. staging-civil `ProsecutionEventProcessor.selectGroupMaster()` marks `groupProsecutions.get(0)` as master; one-case submissions go to `initiate-cc-prosecution` instead (`initiatePCFCommand`).
  2. staging-civil `SystemIdMapperService.getCppCaseIdMapFor()` → `resolveTargetIdFor()` reuses an existing URN→caseId mapping (random UUID only for a new URN), so the same master URN gives the same `caseId` and the same PCF stream.
  3. PCF `GroupCasesParkedForApprovalEventProcessor.sendPrivateCommandRecordGroupId()` → `RecordGroupIdForSummonsApplicationHandler` → `ProsecutionCaseFile.recordGroupIdForSummonsApplication()` applies `GroupIdRecordedForSummonsApplication` on the master stream (`ProsecutionCaseFile.java` ~1420 sets `groupId`).
  4. No mutator clears `groupId`, including `SummonsApplicationRejected`. `SummonsApplicationHandler.approveCaseDefendantsAsSummonsApplicationApproved` routes on `isNull(getGroupId())`.
  5. Approval never re-runs `receiveCCCase` / `receiveSjpProsecution` on the master stream (their only callers are `CcProsecutionHandler`, `SjpProsecutionHandler` and SPI error correction), so adding `groupId` to `summonsApplicationAlreadyExistsForUrn()` cannot reject an approved group's own cases.
- **Side benefit**: today a later one-case summons that reused a group's master URN would be parked on the same stream and, on approval, routed to the **old** group via `getGroupId()`. Part C rejects it at creation.
- **Limits**: master position only (spec O1); exact-match URN mapping (O2); deletion in progression doesn't free the URN (O3); short async window before `groupId` is recorded (backstop applies).

## R16. Where the master check runs (2026-12-07)

- **Decision**: in `GroupProsecutionHandler`, **after** `GroupProsecutionReceiver.evaluate(...)`. If the master URN is used, post-process the evaluated events with `GroupProsecutionReceiver.rejectForMasterUrnInUse(...)`.
- **Rationale**: commit `494e533b` (2026-10-28) moved the group aggregate load after `evaluate` because "an event-store connection opened first sits idle in the transaction and is closed by Postgres" for large groups. Loading the master aggregate first would reintroduce that. Re-running `evaluate` after setting the flag was rejected for the same reason (the connection would then be open during the second evaluation).
- **Read-only**: the handler never appends to the master stream, so there is no extra optimistic-lock contention on it.
- **Idempotency**: if the master stream's `groupId` equals the incoming `groupId`, the command is a redelivery of the same application and is not rejected.

## R17. Removing the `court_application_case` source from progression (2026-12-07)

- **Decision** (user): remove it on progression `team/civil-bulk`, since that table never records civil group summons applications.
- **Changes**: `ProsecutionCaseQuery.caseExistsByCaseUrnList` queries `searchCaseRepository.findReferencesIn` only; `CourtApplicationCaseRepository.findCaseReferencesIn` and its repository tests removed; view tests now assert the court-application repository is never touched by this query; the two court-application ITs in `CaseExistByCaseUrnListIT` removed; RAML and response-schema descriptions say "existing prosecution case".
- **Liquibase**: `add-index-court-application-case-upper-case-reference.xml` and its include in `view-store-db-changelog.xml` were **deleted** (user decision): the changeset never ran in production, so no drop changeset is needed. A dev or local database that ran a CIVIL-BULK snapshot (17.0.318 onwards) may keep an unused `idx_court_application_case_upper_case_reference` (and a `databasechangelog` row); both are harmless.
- **No coverage lost**: non-summons applications in `court_application_case` (breach and similar) are linked to cases that already exist, so `search_prosecution_case` already reports those URNs.

## R18. What a single-case civil summons is checked against today (2026-12-07, Part D)

**Route**: staging-civil `ProsecutionEventProcessor.initiatePCFCommand` sends a one-case submission as `prosecutioncasefile.command.initiate-cc-prosecution` (`initiateCCProsecutionCommand`, `isCivil = true`, `isGroupMaster/Member = false`), not as a group. The case id comes from `SystemIdMapperService.getCppCaseIdMapFor`, which reuses a URN→caseId mapping added by staging-civil (`SOURCE_TYPE`) or found by `getCppCaseIdFor`'s SPI fallback (`SPI_SOURCE_TYPE`), and otherwise creates a random id.

**PCF**: `InitiateCCProsecutionApi` makes **no** progression call (`ExistingCaseUrnService` is used only by `InitiateGroupProsecutionApi`). `ProsecutionCaseFile.receiveCCCase` rejects with `DUPLICATED_PROSECUTION` only when `(messageFromCppiOrMccOrCivil && prosecutionReceived) || summonsApplicationAlreadyExistsForUrn()`, i.e. state on **its own stream**. `CaseUrnAlreadyExistsValidationRule` is in `getCaseValidationRulesForCivil("S")`, but `caseUrnExistsInCp` is `null` on this path.

| URN already used by… | Rejected today? |
|---|---|
| a civil case already received for this URN | yes (same case id, `prosecutionReceived`) |
| a pending or SR-rejected single summons | yes (`applicationIdToDefendantIdsMap` / `isSummonsCaseRejected`) |
| a civil bulk summons application's master | yes (Part C, `groupId`) |
| an SPI case | usually (staging-civil reuses the SPI case id) |
| a case from another channel or created in CP without a civil/SPI mapping | **no** (fresh stream) |
| a court application in progression | **no** |
| a member row of a civil bulk summons application | **no** (O1) |

Part D closes the "other channel" row by running the Part A lookup. The last two rows stay open.

**Scope update 2026-12-09 (O4)**: the same gap exists for civil cases on MCC and CPPI, and for civil non-summons (`O`; civil uses `O`, not `C`). The user chose to cover `isCivil` on CIVIL, MCC and CPPI for `S` and `O`, and to leave SPI unchanged. Checked consequences: (1) `GroupProsecutionReceiver` shares `getCaseValidationRulesForCivil`, so adding the rule to the `O` list (D7) reaches group `O`, but the group API sets the flag only for `S`, so it stays a no-op there. (2) MCC/CPPI follow-up messages for the same URN are already rejected by the aggregate guard (`InitiateSummonsProsecutionIT` asserts this), so Part D only adds a second problem, which D3 removes. (3) MCC/CPPI rejections use `caseErrors`, CIVIL uses `civilCaseErrors`. (4) Error correction (`receiveCCCase(..., true)`) only serves SPI's failed-validation cases, so excluding SPI leaves no correction-path gap.

## R19. The flag would be dropped inside the aggregate (2026-12-07, Part D)

`receiveCCCase` does not validate the `ProsecutionWithReferenceData` it was given. It validates a rebuilt one:

1. `ProsecutionCaseFileHelper.setCivilFees(...)`: for `isCivil`, returns `new ProsecutionWithReferenceData(updatedProsecution, referenceDataVO, externalId)`. **Always runs for civil.**
2. `ProsecutionCaseFile.getDeduplicatedProsecution(...)`: same 3-arg rebuild when duplicate defendants are found.
3. `ProsecutionCaseFile.updateInitiationCodeForNewDefendantsForSpi(...)`: same rebuild, run whenever `!firstMessageFromSpi`, which is **always** true for the civil channel.

None copies `caseUrnExistsInCp`, so a flag set by the command API would never reach `CaseUrnAlreadyExistsValidationRule`. (The group path is unaffected: `GroupProsecutionCaseFile.convertToProsecutionWithReferenceData` sets the flag on the object `GroupProsecutionReceiver` validates directly.) Part D must copy the flag in all three places (D2), and the first aggregate test should fail for exactly this reason.

**Event payloads**: `ProsecutionWithReferenceData` is embedded in `CcCaseReceived`, `CcCaseReceivedWithWarnings` and `DefendantsParkedForSummonsApplicationApproval`. Because the flag is only ever `TRUE` when the rule rejects, accepted events never carry it (the R7 invariant). `CcProsecutionRejected` embeds only `prosecution`, not the wrapper.

**ITs**: the group ITs install `ProgressionStub.stubCaseExistByCaseUrnListNoneUsed()` per test (`InitiateGroupProsecutionIT` `@BeforeEach`); it is not a global WireMock mapping. Single-civil-summons ITs (`InitiateCCProsecutionIT`, `InitiateSummonsProsecutionIT`, `ValidationErrorIT`, `CpsServeMaterialIT` reference the CC helper and civil payloads) will need it once D1 lands.

## R21. Who reads the `DUPLICATED_PROSECUTION` problem key (2026-12-09, Part D, O5)

The key depends on the check, not the channel. The guard in `ProsecutionCaseFile.receiveCCCase` raises `newProblem(DUPLICATED_PROSECUTION, "urn", urn)`, i.e. `ProblemValue(null, "urn", <urn>)`. `CaseUrnAlreadyExistsValidationRule.duplicatedProsecution` raises `ProblemValue(<urn>, "prosecutorCaseReference", <urn>)`. The channel only picks the container: `civilCaseErrors` (CIVIL, via `toCivilCaseErrors`, which leaves problems as they are) or `caseErrors` (MCC, CPPI). `ProsecutionRejectedProcessor` then picks the public event:

| Channel | Public event | Consumer | Reads the key? |
|---|---|---|---|
| CIVIL | `public.prosecutioncasefile.civil-prosecution-rejected` | staging-prosecutors-civil `ProsecutionEventProcessor.handleCivilProsecutionRejected` stores the problems unchanged; `SubmissionErrorDetailsCsvBuilder` writes them to the error CSV | Display only: the key is the CSV field column. For complaints-file uploads `ProsecutionCaseFileFieldToCsvColumn` maps `prosecutorCaseReference` → URN column; `urn` has no mapping and is printed raw |
| MCC | `public.prosecutioncasefile.manual-case-received` (with errors) | `cpp-ui-prosecution-casefile` and `cpp-ui-prosecutor` `manual-case-details.effects.ts`; notification forwards it | No: `errors.some(e => e.code === 'DUPLICATED_PROSECUTION')` |
| CPPI | `public.prosecutioncasefile.prosecution-rejected` | staging-prosecutors `ProsecutionRejectedProcessor` → `ProsecutionRejectedToRejectSubmissionConverter` | Passed through unchanged to the CPPI submission rejection (external prosecutor system; its use of the key is not visible) |

staging-prosecutors-civil findings verified on `team/civil-bulk` (`fa248202`).

Conclusion (O5): change no key. Keeping the guard's problem when both fire leaves every repeat-submission rejection unchanged, which matters most for CPPI's external consumers.

## R20. Self-defined ethnicity rules are not run for civil bulk summons (2026-12-08, Part E)

Both problem codes come only from `SelfDefinedEthnicityValidationAndEnricherRule` (`DEFENDANT_SELF_DEFINED_ETHNICITY_INVALID`, key `individual_selfDefinedInformation_ethnicity`) and `ParentGuardianSelfDefinedEthnicityValidationAndEnricherRule` (`DEFENDANT_PARENT_GUARDIAN_SELF_DEFINED_ETHNICITY_INVALID`, key `individual_parentGuardianInformation_selfDefinedEthnicity`). In `CcProsecutionValidationRuleProvider` they are registered in `COMMON_DEFENDANT_RULE_SET`, `SJP_DEFENDANT_RULE_SET` and `SPI_DEFENDANT_RULE_SET_FOR_INITIATION_CODE`.

- **Single civil summons**: `ProsecutionCaseFile` calls `validateDefendantErrors(..., isCivil, Boolean.FALSE)`. With the CIVIL channel that selects `defendantValidationMapForSingleCivilCases`, whose `S` and `O` entries both include `COMMON_DEFENDANT_RULE_SET`, so **both rules run**.
- **Civil bulk**: `GroupProsecutionReceiver.validateDefendants` calls `validateDefendantErrors(..., isCivil, Boolean.TRUE)`. That selects `defendantValidationMapForGroupCivilCases`, which maps both `SUMMONS` and `OTHER` to `GROUP_CIVIL_DEFENDANT_RULE_SET`. That set has neither rule (nor `COMMON_DEFENDANT_RULE_SET`), so **neither runs**.
- **What happens to a bad code today**: `GroupProsecutionHandler` still injects all `DefendantRefDataEnricher`s, including `SelfDefineEthnictyRefDataEnricher`. That enricher keeps only the reference entries matching the submitted codes. An unknown code matches nothing, and the processor converters look the code up in `ReferenceDataVO`, so progression receives the defendant with **no** self-defined ethnicity. The input is silently lost.
- **Effect of adding the rules**: any defendant problem on the group path rejects the whole submission (`GroupProsecutionReceiver.evaluate` → `GroupProsecutionRejected.defendantErrors`). For bulk `O` that also applies (defendant problems reject before `GroupCasesReceived` is built), so adding the rules to the shared set would change `O` too (spec O6).
- **IT data**: every bulk command payload under `prosecutioncasefile-integration-test/src/test/resources/command-json/*group*` uses `selfDefinedEthnicity: "W1"`, which is present in `stub-data/referencedata.ethnicity.json` (`W1`, `W2`, `A1`). Existing bulk ITs should stay green.
- **Case sensitivity**: the defendant rule compares codes case-sensitively (`equals`), while the parent/guardian rule and its enricher branch use `equalsIgnoreCase`. This is unchanged by Part E and matches the single path.

**Bulk vs single civil defendant rules (for O7, 2026-12-08).** Single civil `S` = `SINGLE_CIVIL_CASE_ONLY_RULE_SET_FOR_SUMMONS` + `COMMON_DEFENDANT_RULE_SET` + `SPI_DEFENDANT_RULE_SET`; single `O` = the same with `SINGLE_CIVIL_CASE_ONLY_RULE_SET_FOR_OTHER`. Bulk `S` and `O` = `GROUP_CIVIL_DEFENDANT_RULE_SET`. Case-level rules are identical (`getCaseValidationRulesForCivil` on both paths). Rules run for single civil but not for bulk:

| Area | Rule | Problem code(s) |
|---|---|---|
| Ethnicity | `SelfDefinedEthnicityValidationAndEnricherRule` (**Part E**) | `DEFENDANT_SELF_DEFINED_ETHNICITY_INVALID` |
| | `ParentGuardianSelfDefinedEthnicityValidationAndEnricherRule` (**Part E**) | `DEFENDANT_PARENT_GUARDIAN_SELF_DEFINED_ETHNICITY_INVALID` |
| | `ObservedEthnicityValidationAndEnricherRule` | `DEFENDANT_OBSERVED_ETHNICITY_INVALID` |
| | `ParentGuardianObservedEthnicityValidationAndEnricherRule` | `DEFENDANT_PARENT_GUARDIAN_OBSERVED_ETHNICITY_INVALID` |
| Email | `IndividualDefendantPrimaryEmailAddressValidationRule`, `CorporateDefendantPrimaryEmailAddressValidationRule` | `DEFENDANT_PRIMARY_EMAIL_ADDRESS_INVALID` |
| | `IndividualDefendantSecondaryEmailAddressValidationRule`, `CorporateDefendantSecondaryEmailAddressValidationRule` | `DEFENDANT_SECONDARY_EMAIL_ADDRESS_INVALID` |
| | `ParentGuardianPrimaryEmailAddressValidationRule` | `DEFENDANT_PARENT_GUARDIAN_PRIMARY_EMAIL_ADDRESS_INVALID` |
| | `ParentGuardianSecondaryEmailAddressValidationRule` | `DEFENDANT_PARENT_GUARDIAN_SECONDARY_EMAIL_ADDRESS_INVALID` |
| Defendant | `DefendantPerceivedBirthYearValidationRule` | `DEFENDANT_PERCEIVED_BIRTH_YEAR_IN_FUTURE` |
| | `PostCodeValidationRule` | `INVALID_DEFENDANT_INDIVIDUAL_POST_CODE`, `INVALID_DEFENDANT_POST_CODE`, `INVALID_GUARDIAN_POST_CODE` |
| | `PncIdSpiValidationRule` | `INVALID_PNC_ID` |
| | `CroNumberSpiValidationRule` | `INVALID_CRO_NUMBER` |
| | `DefendantInitiationCodeValidationRule` | `DEFENDANT_INITIATION_CODE_INVALID` |
| Hearing | `DateOfHearingValidationAndEnricherRule` | `DATE_OF_HEARING_EARLIER_THAN_OFFENCE_COMMITTED_DATE` |
| | single `O` only: `DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule` | `DATE_OF_HEARING_MORE_THAN_31DAYS_IN_PAST` (bulk `O` uses `DateOfHearingPastDateValidationAndEnricherRule`, `DATE_OF_HEARING_IN_THE_PAST`, which is stricter) |
| Offence | `OffenceAlcoholLevelValidationAndEnricherRule` | `ALCOHOL_DRUG_LEVEL_METHOD_INVALID` |
| | `OffenceDrugLevelMethodValidationAndEnricherRule` | `ALCOHOL_DRUG_LEVEL_METHOD_MISSING` |
| | `OffenceDrugLevelAmountValidationAndEnricherRule` | `ALCOHOL_DRUG_LEVEL_AMOUNT_MISSING` |
| | `OffenceBackDutyValidationRuleAndEnricherRule` | `BACK_DUTY_AMOUNT_MISSING`, `BACK_DUTY_DATE_RANGE_INVALID` |
| | `OffenceGenericValidationAndEnricherRule` | `OFFENCE_CODE_IS_GENERIC` |

No rule runs for bulk but not for single civil `S`. (Bulk `O` has `DateOfHearingPastDateValidationAndEnricherRule` where single `O` has the 31-day variant.) Several of these are also enrichers, so dropping them on the bulk path can lose enriched reference data, not just the error: observed ethnicity, alcohol/drug level and back duty.

**MCC civil overlap (2026-12-08)**: `defendantValidationMapMCCCivil` = `GROUP_CIVIL_DEFENDANT_RULE_SET` + `COMMON_DEFENDANT_RULE_SET` + …, and `ValidationRuleExecutor.validate` simply concatenates every rule's problems, without de-duplicating. Adding the ethnicity rules to `GROUP_CIVIL_DEFENDANT_RULE_SET` would therefore report each ethnicity problem twice for MCC civil. The IT expectation `expected/mcc_civil_all_defendant_level_errors_problem.json` has exactly one of each. Part E therefore uses a separate bulk-only list (E1).

**Decision (O7, 2026-12-08, revised the same day)**: apply the ethnicity (4), email (6), perceived birth year and post code rules to civil bulk `S` and `O` (12 rules, spec Part E). Exclude all offence rules, plus PNC, CRO, defendant initiation code and `DateOfHearingValidationAndEnricherRule`. The user excluded that last rule because civil offences don't carry `offenceCommittedDate` (it is optional in `pcf-offence.json`). The bulk `O` hearing-date difference is left as is. The existing bulk IT payloads pass all 12 rules: emails and post codes are well formed, observed `1` and self-defined `W1` are in the stubs, and there is no `perceivedBirthYear`.

**Side note (not in scope)**: `DateOfHearingValidationAndEnricherRule` calls `dateOfHearing.isBefore(offence.getOffenceCommittedDate())` without a null check, and `LocalDate.isBefore(null)` throws `NullPointerException`. The rule is in `COMMON_DEFENDANT_RULE_SET`, which **single** civil cases run. If a single civil offence really arrives without `offenceCommittedDate`, that command would fail rather than be validated. Worth confirming separately; the civil IT payloads all set it, so the ITs would not show it.
