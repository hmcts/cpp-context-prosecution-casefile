# Requirements Checklist: Use the latest MC80804 application type (CAD-764)

**Purpose**: check the spec's quality and completeness before and after implementation
**Created**: 2026-12-16
**Feature**: [spec.md](../spec.md)

## Content quality

- [x] CHK001 The problem states current behaviour for both paths, with file references
- [x] CHK002 The programme decision is recorded verbatim in intent ("latest MC80804 for single and bulk")
- [x] CHK003 Out-of-scope items (UI pre-population, AC5 validation, `reuseOfInformation`) are named explicitly

## Requirement completeness

- [x] CHK004 Every FR is testable and maps to a unit test (FR-002/003/004/005 → `SummonsApplicationTypeServiceTest`; FR-001 → both converter tests)
- [x] CHK005 Edge cases covered: several versions, future/expired, missing `validFrom`, ties, code case, no match
- [x] CHK006 Failure behaviour is defined (FR-005) and matches the existing single-path behaviour
- [x] CHK007 No contract change is claimed (FR-006) and the constitution check confirms it

## Open items

- [ ] CHK008 O1: the latest MC80804 in each environment has `summonsTemplateType` other than `NOT_APPLICABLE` (blocks AC1–AC4 sign-off, not the PR)
- [ ] CHK009 ITs run green against Docker (T012)

## Notes

- AC1–AC5 of CAD-764 are met end-to-end only when CHK008 holds; this PR removes the nondeterminism that made them fail for bulk applications.
