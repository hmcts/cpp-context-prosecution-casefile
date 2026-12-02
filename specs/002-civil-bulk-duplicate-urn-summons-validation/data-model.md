# Data Model: Civil Bulk Duplicate URN (spec 002)

No new aggregate state, domain events, viewstore tables or Liquibase changelogs. The changes are confined to transient value objects carried on the command and through validation.

## PCF value objects (`prosecutioncasefile-domain-event/.../domain/`)

### GroupProsecutionWithReferenceData (modified)

| Field | Type | Notes |
|---|---|---|
| `groupProsecution` | `GroupProsecution` | existing |
| `referenceDataVO` | `ReferenceDataVO` | existing |
| **`caseUrnExistsInCp`** | `Boolean` | **new**. `TRUE` when progression reports this case's `prosecutorCaseReference` as existing; otherwise `null`. Never `FALSE` (R7). Set by the command API, read when converting to `ProsecutionWithReferenceData`. |

### ProsecutionWithReferenceData (modified)

| Field | Type | Notes |
|---|---|---|
| `prosecution`, `referenceDataVO`, `externalId` | existing | |
| **`caseUrnExistsInCp`** | `Boolean` | **new**. Copied by `GroupProsecutionCaseFile.convertToProsecutionWithReferenceData`, and read by `CaseUrnAlreadyExistsValidationRule`. `null` on every non-group path. |

### GroupProsecutionList: unchanged

## Validation

### CaseUrnAlreadyExistsValidationRule (new)

`ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>`

| Input | Result |
|---|---|
| `caseUrnExistsInCp == TRUE` | `Problem{code: DUPLICATED_PROSECUTION, values: [{id: <urn>, key: "prosecutorCaseReference", value: <urn>}]}` |
| `null` / `FALSE` | `VALID` |

It is registered only in the summons (`S`) branch of `getCaseValidationRulesForCivil`.

### Resulting event (existing, unchanged schema): `GroupProsecutionRejected`

```json
{
  "caseErrors": [
    {
      "prosecutorCaseReference": "TFL4359536",
      "problems": [
        { "code": "DUPLICATED_PROSECUTION",
          "values": [ { "id": "TFL4359536", "key": "prosecutorCaseReference", "value": "TFL4359536" } ] }
      ]
    }
  ],
  "groupCaseErrors": [],
  "defendantErrors": []
}
```

## Progression (`cpp-context-progression`)

No entity change. The query reads two existing tables:

| Table | Column | Meaning |
|---|---|---|
| `search_prosecution_case` | `reference` | URN of an existing case (stored upper-case) |
| `court_application_case` | `case_reference` | URN linked to an existing court application. For a civil group summons this is the master URN, which equals `applicationReference`. Stored as received, so it is matched with `UPPER()`. Deleted only on application or hearing deletion or BDF, **not** on SR rejection. |

**New index** (Liquibase): `idx_court_application_case_upper_case_reference` on `UPPER(case_reference)`.

PCF's flag `caseUrnExistsInCp` therefore means "the URN is **used** in CP, by a case or by an application". The name is kept for brevity and documented in the schema description.

## State / flow

```
command API: URNs ─dedupe/upper─▶ batches(≤400, ≤7168 chars) ─▶ progression ×N ─▶ Set<existing>
           └▶ for each case: if existing.contains(upper(urn)) → caseUrnExistsInCp = TRUE
handler: convert → ProsecutionWithReferenceData(flag) → case rules → CaseProblem per URN → GroupProsecutionRejected
```
