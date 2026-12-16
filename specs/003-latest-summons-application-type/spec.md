# Feature Specification: Use the latest MC80804 application type for single and bulk summons applications

**Feature Branch**: `dev/CAD-764`
**Created**: 2026-12-16
**Status**: Implemented (unit tests green locally); ITs not yet run against Docker
**Jira**: CAD-764: "Prosecutor's Email address should be auto populated from reference data"
**Research**: [research.md](research.md) is a code walkthrough with file references.
**Repos touched**: `cpp-context-prosecution-casefile` (PCF) only.

## Problem

When a summons application is resulted **SA** (Summons Approved) or **SR** (Summons Rejected), the results
screen should pre-populate the **Prosecutor's email address** prompt with the applicant prosecutor's
primary email from reference data (Prosecutors table, or Non-Standard Prosecutors table).

The results screen (`cpp-ui-hearing`) already does this, but **only when the summons application's
type has a `summonsTemplateType` other than `NOT_APPLICABLE`**. The application type is chosen by PCF
when it parks the summons application for approval, and today the two paths choose differently:

| Path | Converter | How the type is chosen today |
|------|-----------|------------------------------|
| Single summons application | `DefendantsParkedToCourtApplicationProceedingsConverter` | Fixed id `bfa61811-b917-3bce-9cc1-7ea8e554bd3b` (an MC80804 version), looked up by id. The lookup applies **no** `validFrom` / `validTo` filter, so an expired version can be returned. |
| Bulk (group) civil summons application | `GroupCasesParkedForApprovalToCourtApplicationProceedingsConverter` | `findFirst()` over **every** currently valid application type whose `linkType` is `FIRST_HEARING`. Reference data returns that list **unordered**, so the type is effectively random. |

So for bulk applications the prompt is pre-populated or not depending on which type happens to come
back first. For single applications it depends on whether the pinned id is still the current version.

**Decision (CAD-764)**: single and bulk summons applications both use the **latest MC80804**
application type. Reference data can hold **several MC80804 rows** (versions), so PCF must pick the latest.

## User Scenarios & Testing *(mandatory)*

### User Story 1: Bulk civil summons applications always get the latest MC80804 (Priority: P1)

As a legal adviser resulting a bulk civil summons application with SA or SR, I want the application to
carry the same, current MC80804 application type every time, so that the Prosecutor's email address
prompt is pre-populated consistently.

**Why this priority**: today's behaviour is nondeterministic. This is the defect behind the decision.

**Independent Test**: a converter unit test where reference data returns other FIRST_HEARING types
*before* several MC80804 versions, asserting that the newest MC80804 is used.

**Acceptance Scenarios**:

1. **Given** reference data returns a FIRST_HEARING type `CJ06463` first and MC80804 versions with
   `validFrom` `2019-04-01` and `2024-01-01`, **When** a group of cases is parked for approval,
   **Then** the court application's `type` is the MC80804 row with `validFrom 2024-01-01`.
2. **Given** reference data returns no MC80804 row, **When** a group is parked, **Then** conversion fails
   with `IllegalStateException` and an error is logged (no court application with a wrong type is sent).

### User Story 2: Single summons applications use the latest MC80804, not a pinned id (Priority: P1)

As a legal adviser resulting a single (criminal or civil) summons application, I want it to carry the
current MC80804 version rather than a version pinned by id that may have expired.

**Why this priority**: same decision; keeps single and bulk identical.

**Independent Test**: a converter unit test with several MC80804 versions, asserting that the newest
is used and that the by-id lookup is no longer called.

**Acceptance Scenarios**:

1. **Given** MC80804 versions with `validFrom` `2019-04-01` and `2024-01-01`, **When** defendants are
   parked for summons application approval, **Then** the court application's `type` is the
   `2024-01-01` row.
2. **Given** no MC80804 row, **Then** conversion fails with `IllegalStateException`, as it does today when
   the pinned id is missing.

### Edge Cases

- **Version not yet valid or already expired**: reference data's `application-types` query already
  excludes rows outside `validFrom`..`validTo` for today. PCF applies the same filter again, so a cached
  or stale response cannot select a future or expired row.
- **Missing `validFrom`**: ranks lowest, so a dated version wins.
- **Two versions with the same `validFrom`**: the tie is broken by `id` (string order), so the result is
  deterministic.
- **Code case / whitespace**: the code match ignores case and surrounding whitespace.
- **Other application types**: `SubmitCCApplicationApi` and other callers of `retrieveApplicationTypes()`
  are unchanged.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Both converters MUST obtain the summons application type from one shared component,
  `SummonsApplicationTypeService#getLatestSummonsApplicationType()`.
- **FR-002**: Candidates MUST be the rows of `referencedata.query.application-types` whose `code` equals
  `MC80804` (ignoring case and surrounding whitespace).
- **FR-003**: Candidates that are not valid today (`validFrom` after today, or `validTo` before today)
  MUST be ignored.
- **FR-004**: The selected type MUST be the candidate with the latest `validFrom`. A missing `validFrom`
  ranks lowest, and ties are broken by `id`.
- **FR-005**: If no candidate remains, the service MUST log an error and throw `IllegalStateException`.
- **FR-006**: No RAML, JSON schema, event, subscription or viewstore change. The `type` object on
  `InitiateCourtApplicationProceedings.courtApplication` keeps its existing shape. Only its value changes.

### Key Entities

- **CourtApplicationType** (core-domain, reference data): `id`, `code`, `linkType`,
  `summonsTemplateType`, `validFrom`, `validTo` (ISO dates as strings).

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: For the same reference data, single and bulk summons applications carry the **same**
  application type id.
- **SC-002**: Repeated bulk submissions carry the same application type id regardless of the order of
  the reference-data response.
- **SC-003**: Unit tests cover selection among several MC80804 versions, exclusion of future/expired rows,
  missing `validFrom`, ties and the no-match failure. Both converter suites stay green.

## Assumptions & Out of Scope

- **Prompt pre-population itself is not changed here.** It lives in `cpp-ui-hearing`
  (`getApplicantEmailForSummonsApplication`, prompt `prosecutorsEmailAddressUsedSummonsNotification`) and
  reads `applicant.prosecutingAuthority.contact.primaryEmail`, which PCF already populates from prosecutor
  reference data (`contactEmailAddress`; standard prosecutor first, then non-standard prosecutor).
- **Open item O1 (must confirm before closing CAD-764)**: the latest MC80804 in each environment must have
  a `summonsTemplateType` other than `NOT_APPLICABLE`. Otherwise the UI still won't pre-populate, and a
  `cpp-ui-hearing` change (or a reference-data correction) is needed. Older test fixtures show an MC80804
  version with `NOT_APPLICABLE` and `validTo 2021-12-31`.
- **AC5 (blank email, then validation)** is behaviour of the result prompt in hearing/UI and is not
  affected by this change.
- The UI only pre-populates for users with the `reuseOfInformation` feature.
