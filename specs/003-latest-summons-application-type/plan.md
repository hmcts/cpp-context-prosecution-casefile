# Implementation Plan: Use the latest MC80804 application type for single and bulk summons applications

**Branch**: `dev/CAD-764` | **Date**: 2026-12-16 | **Spec**: [spec.md](spec.md)
**Input**: Feature specification from `/specs/003-latest-summons-application-type/spec.md`

## Summary

Add `SummonsApplicationTypeService` to the event processor. It reads `referencedata.query.application-types`,
keeps the rows with code `MC80804` that are valid today, and returns the one with the latest `validFrom`.
Both summons converters (single and bulk) use it instead of their own lookups (pinned id / `findFirst()`).
Update the unit tests, the IT reference-data stub and the expected IT payloads.

## Technical Context

**Language/Version**: Java 17
**Primary Dependencies**: CPP framework (`service-parent-pom`), core-domain `CourtApplicationType`, `ReferenceDataQueryService` (`prosecutioncasefile-refdata`), framework `Clock`
**Storage**: N/A (no viewstore or event-store change)
**Testing**: JUnit 5 + Mockito (unit); `InitiateSummonsProsecutionIT`, `InitiateGroupProsecutionIT` (Docker IT)
**Target Platform**: WildFly (WAR)
**Project Type**: CQRS context service
**Performance Goals**: no change. The same single `application-types` query per parked application that the bulk path already makes; the single path swaps a by-id query for the list query.
**Constraints**: no contract change (FR-006)
**Scale/Scope**: 1 new class, 2 converters, their tests, IT stubs/expected files

## Constitution Check

| Principle | Assessment |
|-----------|------------|
| I. RAML / JSON-Schema contract first | No contract changes. The `type` object shape is unchanged; only its value differs. |
| II. CQRS three-layer discipline | **Processor only.** Command side: unchanged (no event change). Listener: unchanged (it does not project the application type). Processor: the two converters that build `InitiateCourtApplicationProceedings`. |
| III. Framework idioms | CDI `@Inject` bean; framework `Clock`; existing `ReferenceDataQueryService` requester. No hand-rolled clients. |
| IV. Spec-driven build loop | This spec, plan and tasks; reviewers to run before merge. |
| V. HMCTS CPP standards | Maven, Java 17, JUnit/Mockito. |
| VI. Schema-subscription symmetry | No event added, removed or renamed. |
| VII. SLF4J only | The error on no-match is logged via SLF4J. |
| VIII. TDD | Tests written first and seen failing (see tasks T003–T005), then implementation. |

**Result**: PASS, no deviations.

## Project Structure

### Documentation (this feature)

```text
specs/003-latest-summons-application-type/
├── spec.md
├── research.md
├── plan.md
├── quickstart.md
├── tasks.md
└── checklists/requirements.md
```

No `data-model.md` or `contracts/`: no data or contract changes.

### Source Code (repository root)

```text
prosecutioncasefile-event/prosecutioncasefile-event-processor/
├── src/main/java/uk/gov/moj/cpp/prosecution/casefile/event/processor/
│   ├── service/SummonsApplicationTypeService.java                                   (new)
│   └── converter/
│       ├── DefendantsParkedToCourtApplicationProceedingsConverter.java               (uses service; pinned id removed)
│       └── GroupCasesParkedForApprovalToCourtApplicationProceedingsConverter.java    (uses service; findFirst removed)
└── src/test/java/uk/gov/moj/cpp/prosecution/casefile/event/processor/
    ├── service/SummonsApplicationTypeServiceTest.java                               (new)
    └── converter/
        ├── DefendantsParkedToCourtApplicationProceedingsConverterTest.java
        └── GroupCasesParkedForApprovalToCourtApplicationProceedingsConverterTest.java

prosecutioncasefile-integration-test/src/test/
├── java/uk/gov/moj/cpp/prosecution/casefile/stub/ReferenceDataStub.java              (by-id stub removed)
├── java/uk/gov/moj/cpp/prosecution/casefile/helper/WiremockTestHelper.java           (by-id stub call removed)
└── resources/
    ├── stub-data/referencedata.application-types.json                               (+2 MC80804 versions)
    ├── stub-data/referencedata.first-hearing-application-type.json                  (deleted)
    └── expected/*initiate-summons-application-*.json                                (type id/code → latest MC80804)
```

**Structure Decision**: the selection logic lives in the event processor's `service` package next to
`ReferenceDataService`, because both callers are processor converters (research D1).

## Selection algorithm

```text
today = clock.now().toLocalDate()
retrieveApplicationTypes()
  .filter(code.trim().equalsIgnoreCase("MC80804"))
  .filter(validFrom == null || validFrom <= today)
  .filter(validTo   == null || validTo   >= today)
  .max(by validFrom (null = lowest), then by id)
  .orElseThrow(IllegalStateException)   // logged
```

## Risks

- **IT expected payloads**: the six summons expected files change `type.id`/`type.code` to the new stub row.
  The stub row copies the other fields of the old `CJ06463` row, so only `id` and `code` change.
- **Environment data (spec O1)**: if the latest MC80804 has `summonsTemplateType NOT_APPLICABLE`, the UI
  still won't pre-populate. Verify before closing the ticket.

## Complexity Tracking

None.
