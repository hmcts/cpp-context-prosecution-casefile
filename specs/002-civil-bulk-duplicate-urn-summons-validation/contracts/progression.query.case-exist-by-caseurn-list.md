# Contract: `progression.query.case-exist-by-caseurn-list` (progression → consumed by PCF)

**Owner**: cpp-context-progression (`team/civil-bulk`) · **Consumer**: prosecutioncasefile command API

## RAML (progression-query-api.raml, existing `/search` resource)

```yaml
        (mapping):
            responseType: application/vnd.progression.query.case-exist-by-caseurn-list+json
            name: progression.query.case-exist-by-caseurn-list
...
      queryParameters:
        caseUrns:
          description: case URN(s), comma separated, max 400 per request
          type: string
          example: TFL4359536,TVL8812345
          required: false
...
                  application/vnd.progression.query.case-exist-by-caseurn-list+json:
                    example: !include json/progression.query.case-exist-by-caseurn-list.json
                    schema: !include json/schema/progression.query.case-exist-by-caseurn-list.json
```

## Request

```
GET /progression-service/query/api/rest/progression/search?caseUrns=TFL4359536,tvl8812345,GAE1234567
Accept: application/vnd.progression.query.case-exist-by-caseurn-list+json
```

Server behaviour: split on `,`, trim, drop blanks, upper-case, de-dupe, then:

`search_prosecution_case.reference IN (:urns)` (in chunks of 500): existing **cases**. The response is the distinct matches, upper-cased.

> **Corrected 2026-12-07**: a second source, `UPPER(court_application_case.case_reference)`, was removed. That table is never written for civil group summons applications, so it could not detect their URNs (research R15, R17). PCF detects application-URN reuse itself (spec Part C).

## Response 200

```json
{ "caseUrns": ["TFL4359536", "TVL8812345"] }
```

Here `TFL4359536` and `TVL8812345` are both existing cases.

When none exist: `{ "caseUrns": [] }`. The array is always present, holds distinct values, and has no guaranteed order. Values are returned as stored in CP (upper-case).

## Response schema (`json/schema/progression.query.case-exist-by-caseurn-list.json`)

```json
{
  "$schema": "http://json-schema.org/draft-04/schema#",
  "id": "http://justice.gov.uk/progression/query/case-exist-by-caseurn-list.json",
  "type": "object",
  "properties": {
    "caseUrns": { "type": "array", "items": { "type": "string" }, "uniqueItems": true }
  },
  "required": ["caseUrns"],
  "additionalProperties": false
}
```

## Access control

New DRL rule with the same groups as `progression.query.case-exist-by-caseurn` (including "System Users").

## Errors

Any non-2xx response or a timeout makes the PCF request fail with nothing sent (fail-closed); the caller retries (REST resource, no framework redelivery).
