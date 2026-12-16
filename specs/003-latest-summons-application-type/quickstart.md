# Quickstart: verify CAD-764

## Unit tests

```bash
mvn -pl prosecutioncasefile-event/prosecutioncasefile-event-processor -am test \
  -Dtest='SummonsApplicationTypeServiceTest,DefendantsParkedToCourtApplicationProceedingsConverterTest,GroupCasesParkedForApprovalToCourtApplicationProceedingsConverterTest' \
  -Dsurefire.failIfNoSpecifiedTests=false
```

## Integration tests (Docker)

```bash
./runIntegrationTests.sh            # full run, or once the env is up:
mvn -pl prosecutioncasefile-integration-test test -Dit.test=InitiateSummonsProsecutionIT
mvn -pl prosecutioncasefile-integration-test test -Dit.test=InitiateGroupProsecutionIT
```

The stub `referencedata.application-types.json` lists `CJ06463` (FIRST_HEARING) **first**, followed by two
MC80804 versions. The summons ITs expect the newer MC80804 (`validFrom 2024-01-01`), which proves that neither
"first FIRST_HEARING" nor "oldest MC80804" is picked.

## Environment check (spec open item O1)

On the target environment, list the application types and inspect the MC80804 rows:

```
GET /referencedata-service/query/api/rest/referencedata/application-types
Accept: application/vnd.referencedata.query.application-types+json
```

The MC80804 row with the latest `validFrom` must have `summonsTemplateType` other than `NOT_APPLICABLE`;
otherwise the results screen will not pre-populate the Prosecutor's email address.

## Manual check (AC1–AC4)

1. Create a single civil summons application and a bulk civil summons application, plus a criminal summons application.
2. Result each in box work with **SA**, then with **SR** (as a user with `reuseOfInformation`).
3. The "Prosecutor's email address" prompt shows the applicant prosecutor's `contactEmailAddress` from reference data.
4. For a prosecutor with no email (AC5) the field is blank and must be entered before proceeding.
