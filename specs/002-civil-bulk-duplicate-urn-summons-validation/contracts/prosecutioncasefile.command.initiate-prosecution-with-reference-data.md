# Contract change (Part D): `prosecutioncasefile.command.initiate-cc-prosecution-with-reference-data`

**File**: `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/raml/json/schema/prosecutioncasefile.command.initiate-prosecution-with-reference-data.json` (the schema the messaging RAML maps to `application/vnd.prosecutioncasefile.command.initiate-cc-prosecution-with-reference-data+json`).

**Status**: specified 2026-12-07, implemented 2026-12-09.

This is an additive, optional field, so it is backward compatible: existing senders (SPI, CPPI, MCC, civil) and stored commands still validate. The schema has no `additionalProperties: false`, but the field is declared explicitly (Constitution Principle I), mirroring the group schema.

```diff
     "externalId": {
       "$ref": "http://justice.gov.uk/domain/core/common/definitions.json#/definitions/uuid",
       "description": "ID originating from the client (SPI or CPPI) for referencing the original message"
-    }
+    },
+    "caseUrnExistsInCp": {
+      "type": "boolean",
+      "description": "Set to true by the command API, for a single-case civil case (CIVIL, MCC or CPPI channel; initiation code S or O) only, when progression reports the prosecutorCaseReference as already used in Common Platform by an existing case. Absent otherwise."
+    }
   },
```

Optionally add `"caseUrnExistsInCp": true` to the sample `src/raml/json/prosecutioncasefile.command.initiate-prosecution-with-reference-data.json` (check the sample exists first).

**Not changed**: `CcCaseReceived`, `CcCaseReceivedWithWarnings`, `DefendantsParkedForSummonsApplicationApproval` and `CcProsecutionRejected` event schemas (the flag never reaches accepted events; the rejection carries `prosecution` only), both `subscriptions-descriptor.yaml` files, `event-sources.yaml`, and the public `initiate-cc-prosecution` command API schema (the flag is set inside PCF, never by the sender).
