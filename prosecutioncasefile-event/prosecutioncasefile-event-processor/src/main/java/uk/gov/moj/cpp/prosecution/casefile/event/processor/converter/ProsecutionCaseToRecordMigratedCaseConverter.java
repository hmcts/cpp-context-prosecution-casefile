package uk.gov.moj.cpp.prosecution.casefile.event.processor.converter;

import static java.util.Collections.emptyList;
import static java.util.Objects.nonNull;
import static java.util.UUID.fromString;
import static java.util.stream.Collectors.toList;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseDefendant.migratedCaseDefendant;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseOffence.migratedCaseOffence;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecutor.prosecutor;
import static uk.gov.moj.cps.prosecutioncasefile.command.handler.RecordMigratedCase.recordMigratedCase;

import uk.gov.justice.services.common.converter.Converter;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseDefendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseOffence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecutor;
import uk.gov.moj.cps.prosecutioncasefile.command.handler.RecordMigratedCase;

import java.time.LocalDate;
import java.util.List;

import javax.json.JsonObject;

public class ProsecutionCaseToRecordMigratedCaseConverter implements Converter<JsonObject, RecordMigratedCase> {

    private static final String FIELD_ID = "id";
    private static final String FIELD_PROSECUTION_AUTHORITY_ID = "prosecutionAuthorityId";

    @Override
    public RecordMigratedCase convert(final JsonObject prosecutionCase) {
        final JsonObject migrationSourceSystem = prosecutionCase.getJsonObject("migrationSourceSystem");
        final JsonObject prosecutionCaseIdentifier = prosecutionCase.getJsonObject("prosecutionCaseIdentifier");

        return recordMigratedCase()
                .withCaseId(fromString(prosecutionCase.getString(FIELD_ID)))
                .withProsecutionCaseReference(prosecutionCaseReference(prosecutionCaseIdentifier))
                .withMigrationSourceSystemName(migrationSourceSystem.getString("migrationSourceSystemName"))
                .withMigrationSourceSystemCaseIdentifier(migrationSourceSystem.getString("migrationSourceSystemCaseIdentifier", null))
                .withInitiationCode(prosecutionCase.getString("initiationCode", null))
                .withOriginatingOrganisation(prosecutionCase.getString("originatingOrganisation", null))
                .withProsecutor(prosecutorOf(prosecutionCaseIdentifier))
                .withDefendants(defendants(prosecutionCase))
                .build();
    }

    // prosecutionCaseIdentifier is oneOf caseURN / prosecutionAuthorityReference in core-domain
    private String prosecutionCaseReference(final JsonObject prosecutionCaseIdentifier) {
        return prosecutionCaseIdentifier.containsKey("caseURN")
                ? prosecutionCaseIdentifier.getString("caseURN")
                : prosecutionCaseIdentifier.getString("prosecutionAuthorityReference");
    }

    private Prosecutor prosecutorOf(final JsonObject prosecutionCaseIdentifier) {
        return prosecutor()
                .withProsecutingAuthority(prosecutionCaseIdentifier.getString("prosecutionAuthorityCode", null))
                .withProsecutionAuthorityId(hasValue(prosecutionCaseIdentifier, FIELD_PROSECUTION_AUTHORITY_ID)
                        ? fromString(prosecutionCaseIdentifier.getString(FIELD_PROSECUTION_AUTHORITY_ID))
                        : null)
                .build();
    }

    private List<MigratedCaseDefendant> defendants(final JsonObject prosecutionCase) {
        return prosecutionCase.getJsonArray("defendants").getValuesAs(JsonObject.class).stream()
                .map(this::defendant)
                .collect(toList());
    }

    private MigratedCaseDefendant defendant(final JsonObject defendant) {
        final MigratedCaseDefendant.Builder builder = migratedCaseDefendant()
                .withId(fromString(defendant.getString(FIELD_ID)))
                .withProsecutorDefendantReference(defendant.getString("prosecutionAuthorityReference", null))
                .withOffences(offences(defendant));

        final JsonObject personDefendant = defendant.getJsonObject("personDefendant");
        if (nonNull(personDefendant)) {
            builder.withAsn(personDefendant.getString("arrestSummonsNumber", null));
            final JsonObject personDetails = personDefendant.getJsonObject("personDetails");
            if (nonNull(personDetails)) {
                builder.withFirstName(personDetails.getString("firstName", null))
                        .withLastName(personDetails.getString("lastName", null))
                        .withDateOfBirth(date(personDetails, "dateOfBirth"));
            }
        }

        final JsonObject legalEntityDefendant = defendant.getJsonObject("legalEntityDefendant");
        if (nonNull(legalEntityDefendant) && nonNull(legalEntityDefendant.getJsonObject("organisation"))) {
            builder.withOrganisationName(legalEntityDefendant.getJsonObject("organisation").getString("name", null));
        }

        return builder.build();
    }

    private List<MigratedCaseOffence> offences(final JsonObject defendant) {
        if (!hasValue(defendant, "offences")) {
            return emptyList();
        }
        return defendant.getJsonArray("offences").getValuesAs(JsonObject.class).stream()
                .map(offence -> migratedCaseOffence()
                        .withOffenceId(fromString(offence.getString(FIELD_ID)))
                        .withOffenceCode(offence.getString("offenceCode", null))
                        .withOffenceSequenceNumber(hasValue(offence, "orderIndex") ? offence.getJsonNumber("orderIndex").intValue() : null)
                        .withOffenceWording(offence.getString("wording", null))
                        .withOffenceCommittedDate(date(offence, "startDate"))
                        .withChargeDate(date(offence, "chargeDate"))
                        .build())
                .toList();
    }

    private LocalDate date(final JsonObject jsonObject, final String key) {
        final String value = jsonObject.getString(key, null);
        return nonNull(value) ? LocalDate.parse(value) : null;
    }

    // present and not an explicit JSON null
    private static boolean hasValue(final JsonObject jsonObject, final String key) {
        return jsonObject.containsKey(key) && !jsonObject.isNull(key);
    }
}
