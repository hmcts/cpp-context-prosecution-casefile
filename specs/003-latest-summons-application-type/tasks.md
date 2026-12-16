# Tasks: Use the latest MC80804 application type for single and bulk summons applications

**Input**: [spec.md](spec.md), [plan.md](plan.md), [research.md](research.md)
**Tests**: required (constitution Principle VIII, TDD).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: can run in parallel (different files, no dependencies)
- **[Story]**: US1 = bulk, US2 = single

PP = `prosecutioncasefile-event/prosecutioncasefile-event-processor/src`

## Phase 1: Setup

- [x] T001 Confirm the baseline: both converter test classes green on `dev/CAD-764` (8 + 12 tests).
- [x] T002 Write spec, research, plan, quickstart, tasks and checklist under `specs/003-latest-summons-application-type/`.

## Phase 2: Foundational, the shared selector (blocks US1 and US2)

### Tests first

- [x] T003 Write `PP/test/.../service/SummonsApplicationTypeServiceTest.java`: latest of several MC80804 versions;
  other codes ignored, even when they come first; future and expired rows excluded; missing `validFrom` ranks lowest;
  ties broken by `id`; code matched ignoring case and whitespace; no match → `IllegalStateException`; empty or null list → `IllegalStateException`.
  Run it and see it fail (class missing → add an empty stub class, then see the assertions fail).

### Implementation

- [x] T004 Add `PP/main/.../service/SummonsApplicationTypeService.java` (`getLatestSummonsApplicationType()`,
  constant `SUMMONS_APPLICATION_TYPE_CODE = "MC80804"`, framework `Clock`, SLF4J error on no-match). T003 green.

## Phase 3: User Story 1, bulk (P1) 🎯

- [x] T005 [US1] In `GroupCasesParkedForApprovalToCourtApplicationProceedingsConverterTest`, stub `SummonsApplicationTypeService`
  and assert that the court application's `type` is the one it returns; add a test that a service failure propagates. Run it and see it fail.
- [x] T006 [US1] `GroupCasesParkedForApprovalToCourtApplicationProceedingsConverter`: inject the service and remove
  `getApplicationTypeForFirstHearing()` (`findFirst`). T005 green.

## Phase 4: User Story 2, single (P1)

- [x] T007 [P] [US2] In `DefendantsParkedToCourtApplicationProceedingsConverterTest`, stub the service instead of
  `getApplicationType(FIRST_HEARING_APPLICATION_ID)`; assert the type; add a failure-propagation test; verify that
  `getApplicationType(...)` is never called. Run it and see it fail.
- [x] T008 [US2] `DefendantsParkedToCourtApplicationProceedingsConverter`: inject the service and remove
  `FIRST_HEARING_APPLICATION_ID` and `getApplicationTypeForFirstHearing()`. T007 green.

## Phase 5: Integration tests

- [x] T009 `stub-data/referencedata.application-types.json`: keep `CJ06463` first and add MC80804 versions
  `validFrom 2019-04-01` (id `bfa61811-…`) and `validFrom 2024-01-01` (new id).
- [x] T010 Remove the by-id stub (`stubFirstHearingApplicationType`, its URL/media-type constants, the call in
  `WiremockTestHelper`, and `referencedata.first-hearing-application-type.json`).
- [x] T011 Update the six `expected/*initiate-summons-application-*.json` files: `type.id` / `type.code` → the `2024-01-01` MC80804.
- [ ] T012 Run `InitiateSummonsProsecutionIT` and `InitiateGroupProsecutionIT` against Docker (`./runIntegrationTests.sh`). **Not run locally.**

## Phase 6: Polish

- [x] T013 Full event-processor unit test suite green.
- [ ] T014 Run the reviewers (`code-reviewer`, `qa`, `spec-validator`) per Principle IV.
- [ ] T015 Verify spec open item O1 (latest MC80804 `summonsTemplateType` per environment) with the BA/reference-data owner.
- [ ] T016 Commit (Conventional Commits; tests before or with production code) and raise the PR; the description must state the principles touched (II: processor only, VIII).

## Dependencies & Execution Order

- T003 → T004 → (T005 → T006) and (T007 → T008), which are independent of each other → T009–T011 → T012 → T013–T016.
