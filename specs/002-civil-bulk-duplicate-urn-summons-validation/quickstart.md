# Quickstart: spec 002 (civil bulk duplicate URN)

## Branches

| Repo | Branch (cut from `team/civil-bulk`) | PR → |
|---|---|---|
| `cpp-context-progression` | `dev/CAD-1997-case-exist-by-caseurn-list` | `team/civil-bulk` |
| `cpp-context-prosecution-casefile` | `dev/CAD-1997-bulk-summons-duplicate-urn` | `team/civil-bulk` |

Progression merges and releases **first**.

## 1. Progression

```bash
cd ~/work/github-codebase/cpp-context-progression
git checkout team/civil-bulk && git pull && git checkout -b dev/CAD-1997-case-exist-by-caseurn-list
mvn -pl progression-query/progression-query-view -am test -Dtest=ProsecutionCaseQueryTest
mvn -pl progression-viewstore/progression-viewstore-persistence -am test -Dtest='SearchProsecutionCaseRepositoryTest'
mvn clean install
```

Manual check against a running progression:

```
GET /progression-service/query/api/rest/progression/search?caseUrns=<existing>,<new>
Accept: application/vnd.progression.query.case-exist-by-caseurn-list+json
→ {"caseUrns":["<EXISTING>"]}

Also check with the URN of a pending or rejected summons application (no case yet). It must be returned too.
```

## 2. PCF

```bash
cd ~/work/github-codebase/cpp-context-prosecution-casefile
git checkout team/civil-bulk && git pull && git checkout -b dev/CAD-1997-bulk-summons-duplicate-urn
# bump progression.version in the root pom.xml to the progression civil-bulk release containing the new query

mvn -pl prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate -am test \
  -Dtest='CaseUrnAlreadyExistsValidationRuleTest,CcProsecutionValidationRuleProviderTest,GroupProsecutionReceiverTest'
mvn -pl prosecutioncasefile-command/prosecutioncasefile-command-api -am test \
  -Dtest='ExistingCaseUrnServiceTest,InitiateGroupProsecutionApiTest'
mvn clean install

./runIntegrationTests.sh            # full
mvn -pl prosecutioncasefile-integration-test test -Dit.test=InitiateGroupProsecutionIT
```

## 2b. PCF Part D (single-case civil cases on CIVIL/MCC/CPPI, `S` and `O`, CAD-2042, implemented 2026-12-09)

```bash
git checkout team/civil-bulk && git pull && git checkout -b dev/CAD-2042-<name>   # see tasks Phase 11
mvn -pl prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate -am test -Dtest='ProsecutionCaseFileTest,CcProsecutionValidationRuleProviderTest,GroupProsecutionCaseFileTest'
mvn -pl prosecutioncasefile-command/prosecutioncasefile-command-api -am test -Dtest='InitiateCCProsecutionApiTest'
mvn -pl prosecutioncasefile-integration-test test -Dit.test='InitiateCCProsecutionIT,InitiateSummonsProsecutionIT,ValidationErrorIT'
```

## 2c. PCF Part E (defendant rule parity for civil bulk, CAD-2042, not started)

```bash
git checkout team/civil-bulk && git pull && git checkout -b dev/CAD-2042-<name>   # see tasks Phase 12
mvn -pl prosecutioncasefile-domain/prosecutioncasefile-domain-aggregate -am test -Dtest='CcProsecutionValidationRuleProviderTest,GroupProsecutionReceiverTest'
mvn -pl prosecutioncasefile-integration-test test -Dit.test=InitiateGroupProsecutionIT
# plus the MCC civil IT that asserts mcc_civil_all_defendant_level_errors_problem.json (must stay green)
```

## 3. Review loop (`.claude/rules/workflow.md`)

code-reviewer → qa → spec-validator. Repeat until all return PASS / COMPLIANT.
