# Contract change: `prosecutioncasefile.command.initiate-group-prosecution-with-reference-data`

**File**: `prosecutioncasefile-command/prosecutioncasefile-command-handler/src/raml/json/schema/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json`

This is an additive, optional field, so it is backward compatible: existing senders and the stored commands still validate.

```diff
       "items": {
         "type": "object",
         "properties": {
           "groupProsecution": {
             "$ref": "http://cpp.moj.gov.uk/prosecution/casefile/json/schemas/group-prosecution.json"
-          }
+          },
+          "caseUrnExistsInCp": {
+            "type": "boolean",
+            "description": "Set to true by the command API when progression reports this case's prosecutorCaseReference as already used in Common Platform, by an existing case or an existing court application. Absent otherwise."
+          }
         },
```

Also update the sample `src/raml/json/prosecutioncasefile.command.initiate-group-prosecution-with-reference-data.json` with one item carrying `"caseUrnExistsInCp": true`.

**Not changed**: the `group-cases-received` / `group-cases-parked-for-approval` event schemas (the flag never reaches accepted events, per R7), `GroupProsecutionRejected`, both `subscriptions-descriptor.yaml` files, and `event-sources.yaml`.
