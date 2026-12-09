# Data Model: Civil Bulk Duplicate URN (spec 002)

No new aggregate state, domain events, viewstore tables or Liquibase changelogs. The changes are confined to transient value objects carried on the command and through validation, plus (Part C) a read of **existing** `ProsecutionCaseFile` state.

## PCF value objects (`prosecutioncasefile-domain-event/.../domain/`)

### GroupProsecutionWithReferenceData (modified)

| Field | Type | Notes |
|---|---|---|
| `groupProsecution` | `GroupProsecution` | existing |
| `referenceDataVO` | `ReferenceDataVO` | existing |
| **`caseUrnExistsInCp`** | `Boolean` | **new**. `TRUE` when progression reports this case's `prosecutorCaseReference` as held by an existing case; otherwise `null`. Never `FALSE` (R7). Set by the command API, read when converting to `ProsecutionWithReferenceData`. |

### ProsecutionWithReferenceData (modified)

| Field | Type | Notes |
|---|---|---|
| `prosecution`, `referenceDataVO`, `externalId` | existing | |
| **`caseUrnExistsInCp`** | `Boolean` | **new**. Copied by `GroupProsecutionCaseFile.convertToProsecutionWithReferenceData`, and read by `CaseUrnAlreadyExistsValidationRule`. `null` on every non-group path until Part D, which sets it in `InitiateCCProsecutionApi` for single civil summons and must keep it through the three aggregate rebuilds (R19). |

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

No entity change. The query reads one existing table:

| Table | Column | Meaning |
|---|---|---|
| `search_prosecution_case` | `reference` | URN of an existing case (stored upper-case) |

`court_application_case` was a second source until 2026-12-07; it was removed because it is never written for civil group summons applications (R15, R17). Its index changelog was deleted (never run in production).

PCF's flag `caseUrnExistsInCp` therefore means "the URN is held by an existing case in CP". Application-URN reuse is detected separately by Part C.

## State / flow

```
command API: URNs ─dedupe/upper─▶ batches(≤400, ≤7168 chars) ─▶ progression ×N ─▶ Set<existing>
           └▶ for each case: if existing.contains(upper(urn)) → caseUrnExistsInCp = TRUE
handler: convert → ProsecutionWithReferenceData(flag) → case rules → CaseProblem per URN → GroupProsecutionRejected
```

## Part C: existing aggregate state read by the master-URN check (2026-12-07)

`ProsecutionCaseFile` stream = master `caseId` (same URN → same `caseId` via staging-civil's system-id-mapper, R15). No field is added.

| Field | Set by | Meaning for Part C |
|---|---|---|
| `groupId` | `GroupIdRecordedForSummonsApplication` (sent by the processor after `GroupCasesParkedForApproval`) | A civil **group** summons application already uses this URN as its master. Never cleared. |
| `applicationIdToDefendantIdsMap` | `DefendantsParkedForSummonsApplicationApproval`; entries removed by `SummonsApplicationRejected` | A **single-case** summons application is pending on this URN. |
| `isSummonsCaseRejected` | `SummonsApplicationRejected` | A single-case summons on this URN was rejected (SR); the URN stays used. |

New query method: `ProsecutionCaseFile.isUrnUsedBySummonsApplication()` = `groupId != null || !applicationIdToDefendantIdsMap.isEmpty() || isSummonsCaseRejected`.

### Resulting event when only the master check fires (existing schema)

`GroupCasesParkedForApproval` is replaced by:

```json
{
  "groupProsecutions": [ "...unchanged..." ],
  "channel": "CIVIL",
  "externalId": "<submission id>",
  "caseErrors": [
    { "prosecutorCaseReference": "TVL8812345",
      "problems": [ { "code": "DUPLICATED_PROSECUTION",
                      "values": [ { "id": "TVL8812345", "key": "prosecutorCaseReference", "value": "TVL8812345" } ] } ] }
  ],
  "groupCaseErrors": [],
  "defendantErrors": []
}
```

## Part D: single-case civil cases (2026-12-07, scope revised and implemented 2026-12-09)

Scope: `isCivil` on CIVIL, MCC, CPPI; initiation codes `S` and `O`; SPI excluded.

| Object | Change |
|---|---|
| `prosecutioncasefile.command.initiate-prosecution-with-reference-data.json` | optional `caseUrnExistsInCp: boolean` (D4) |
| `ProsecutionWithReferenceData` | no new field (added by Part B); its value must survive `setCivilFees`, `getDeduplicatedProsecution`, `updateInitiationCodeForNewDefendantsForSpi` (D2) |
| `CaseUrnAlreadyExistsValidationRule` | class unchanged; already in `getCaseValidationRulesForCivil("S")`, **added** to the `O` list (D7) |
| `ProsecutionCaseFile` aggregate state | unchanged; no new event or mutator |

**Resulting event (existing schema)**: `CcProsecutionRejected` with `civilCaseErrors = [{ prosecutorCaseReference: <urn>, problems: [DUPLICATED_PROSECUTION] }]` (built by `toCivilCaseErrors`) for the CIVIL channel, or `caseErrors = [DUPLICATED_PROSECUTION]` for MCC and CPPI. One `DUPLICATED_PROSECUTION` per URN even when the aggregate guard also fires (D3). Keys (O5, decided): guard → `(null, "urn", <urn>)` (unchanged); rule only → `(<urn>, "prosecutorCaseReference", <urn>)`; both → the guard's.

## Part E: defendant rule parity for civil bulk submissions (2026-12-08, not implemented)

| Object | Change |
|---|---|
| `CcProsecutionValidationRuleProvider` | new `GROUP_CIVIL_ONLY_DEFENDANT_RULE_SET` (the 12 Part E rules) and `GROUP_CIVIL_BULK_DEFENDANT_RULE_SET` = `GROUP_CIVIL_DEFENDANT_RULE_SET` + that set, mapped to `SUMMONS` and `OTHER` in `defendantValidationMapForGroupCivilCases` (E1; O6, O7 decided). `GROUP_CIVIL_DEFENDANT_RULE_SET` is unchanged (MCC civil uses it) |
| Rules, schemas, events, aggregate state | unchanged |

**Resulting event (existing schema)**: `GroupProsecutionRejected` with `defendantErrors = [{ prosecutorDefendantReference: <ref>, problems: [{ code: <rule's code>, values: [{ key: <field key>, value: <submitted value> }] }] }]`. Example: `DEFENDANT_SELF_DEFINED_ETHNICITY_INVALID` / `individual_selfDefinedInformation_ethnicity`.
