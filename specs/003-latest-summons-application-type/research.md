# Research: Summons application type selection (CAD-764)

All paths are in this repo unless stated otherwise.

## R1: Where PCF chooses the application type

- Single: `prosecutioncasefile-event/prosecutioncasefile-event-processor/src/main/java/uk/gov/moj/cpp/prosecution/casefile/event/processor/converter/DefendantsParkedToCourtApplicationProceedingsConverter.java`
  `getApplicationTypeForFirstHearing()` calls `ReferenceDataQueryService.getApplicationType(FIRST_HEARING_APPLICATION_ID)`,
  where the id is `bfa61811-b917-3bce-9cc1-7ea8e554bd3b`, and throws `IllegalStateException` when it is null.
- Bulk: `.../converter/GroupCasesParkedForApprovalToCourtApplicationProceedingsConverter.java`
  `getApplicationTypeForFirstHearing()` calls `retrieveApplicationTypes()` and returns
  `filter(linkType == FIRST_HEARING).findFirst().orElse(null)`. A null type is sent on without error.
- No other production code chooses a summons application type (`grep` for the id, `FIRST_HEARING_APPLICATION_ID`, `retrieveApplicationTypes`).
  `SubmitCCApplicationApi` also calls `retrieveApplicationTypes()`, but for a different purpose (matching the submitted code).

## R2: Reference-data queries (`cpp-context-reference-data`)

- `referencedata.query.application-type` (by id): `ApplicationTypeQueryView.getApplicationType` uses
  `applicationTypeRepository.findBy(id)`, with **no validity filter**.
- `referencedata.query.application-types` (list): `ApplicationTypeQueryView.getApplicationTypes` uses
  `findAllLatest(now)`: `(validFrom is null or validFrom <= now) and (validTo is null or validTo >= now)`, **no `ORDER BY`**.
- So several MC80804 rows can be returned at once (several valid versions), in any order.
- The `application_type` table has `validFrom` / `validTo`. In PCF the generated core-domain
  `uk.gov.justice.core.courts.CourtApplicationType` exposes `getCode()`, `getLinkType()`,
  `getValidFrom()` and `getValidTo()` as **ISO date strings**.

## R3: Why the type matters for CAD-764 (`cpp-ui-hearing`, read-only)

- `src/app/core/selectors/hearing.ts` `getApplicantEmailForSummonsApplication(applicationId)` returns the
  applicant's `primaryEmail` only when `courtApplication.type.summonsTemplateType !== NOT_APPLICABLE`.
- `src/app/results/core/services/prompt-handlers/prosecutorsEmailAddressUsedSummonsNotification.ts` fills
  the prompt `prosecutorsEmailAddressUsedSummonsNotification` from that selector.
- `reusable-info.service.ts` runs prompt handlers only when the user has the `reuseOfInformation` feature.

## R4: Where the email comes from (unchanged)

- `.../converter/ProsecutionCaseFileProsecutorToCourtApplicationPartyConverter.java` builds
  `applicant.prosecutingAuthority.contact.primaryEmail` from `ProsecutorsReferenceData.contactEmailAddress`
  (`getProsecutorById` or `getProsecutorsByOuCode`).
- In reference data, `ProsecutorQueryView.getProsecutor` returns the active standard prosecutor, or else
  the non-standard prosecutor (`contact_email_address`). This covers both tables named in the ticket.

## R5: Test fixtures affected

- Unit: both converter tests stub the type (`getApplicationType(FIRST_HEARING_APPLICATION_ID)` /
  `retrieveApplicationTypes()`).
- IT: `WiremockTestHelper` stubs both `application-types` (`stub-data/referencedata.application-types.json`,
  which contains only `CJ06463` as FIRST_HEARING) and the by-id URL (`referencedata.first-hearing-application-type.json`,
  which returns the `CJ06463` body under the MC80804 id). Six `expected/initiate-summons-application-*.json`
  files assert that type (`id cb05a560-…`, `code CJ06463`).

## Decision log

| # | Decision | Alternatives rejected |
|---|----------|-----------------------|
| D1 | One shared `SummonsApplicationTypeService` in the event processor, used by both converters | Adding a method to `ReferenceDataQueryService`: that also needs the aggregate test stub `ReferenceDataQueryServiceStubImpl` to change, for no benefit |
| D2 | Use the list query and filter by code `MC80804` client-side | New reference-data query by code: that would add a cross-context change for a filter PCF can do itself |
| D3 | Re-apply the validity filter in PCF using the framework `Clock` | Trusting the server filter alone: the query response is cached (`CacheInterceptor`) |
| D4 | Fail with `IllegalStateException` when there is no MC80804 | Fallback to the old pinned id or `findFirst()`: that would hide reference-data problems and reintroduce the random type |
