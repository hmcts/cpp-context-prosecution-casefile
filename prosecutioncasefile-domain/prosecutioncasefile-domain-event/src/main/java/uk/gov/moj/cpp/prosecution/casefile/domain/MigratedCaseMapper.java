package uk.gov.moj.cpp.prosecution.casefile.domain;

import static java.util.Collections.emptyList;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toCollection;

import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Individual;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseDefendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseOffence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.PersonalInformation;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.SelfDefinedInformation;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.MigratedCaseRecorded;

import java.util.ArrayList;
import java.util.List;

/**
 * Maps a case migrated from another system (e.g. Libra) to the case details and defendants
 * of this context, so the aggregate and the viewstore hold it the same way.
 */
public final class MigratedCaseMapper {

    private MigratedCaseMapper() {
    }

    public static CaseDetails toCaseDetails(final MigratedCaseRecorded migratedCase) {
        return CaseDetails.caseDetails()
                .withCaseId(migratedCase.getCaseId())
                .withProsecutorCaseReference(migratedCase.getProsecutionCaseReference())
                .withInitiationCode(migratedCase.getInitiationCode())
                .withProsecutor(migratedCase.getProsecutor())
                .withOriginatingOrganisation(migratedCase.getOriginatingOrganisation())
                .build();
    }

    // modifiable: the aggregate adds and removes defendants on this list
    public static List<Defendant> toDefendants(final MigratedCaseRecorded migratedCase) {
        return migratedCase.getDefendants().stream().map(MigratedCaseMapper::toDefendant).collect(toCollection(ArrayList::new));
    }

    public static Defendant toDefendant(final MigratedCaseDefendant migratedCaseDefendant) {
        final Defendant.Builder builder = Defendant.defendant()
                .withId(migratedCaseDefendant.getId().toString())
                .withProsecutorDefendantReference(migratedCaseDefendant.getProsecutorDefendantReference())
                .withAsn(migratedCaseDefendant.getAsn())
                .withOrganisationName(migratedCaseDefendant.getOrganisationName())
                .withOffences(toOffences(migratedCaseDefendant.getOffences()));

        if (nonNull(migratedCaseDefendant.getFirstName()) || nonNull(migratedCaseDefendant.getLastName())) {
            builder.withIndividual(Individual.individual()
                    .withPersonalInformation(PersonalInformation.personalInformation()
                            .withFirstName(migratedCaseDefendant.getFirstName())
                            .withLastName(migratedCaseDefendant.getLastName())
                            .build())
                    .withSelfDefinedInformation(SelfDefinedInformation.selfDefinedInformation()
                            .withDateOfBirth(migratedCaseDefendant.getDateOfBirth())
                            .build())
                    .build());
        }
        return builder.build();
    }

    private static List<Offence> toOffences(final List<MigratedCaseOffence> offences) {
        return ofNullable(offences).orElse(emptyList()).stream()
                .map(offence -> Offence.offence()
                        .withOffenceId(offence.getOffenceId())
                        .withOffenceCode(offence.getOffenceCode())
                        .withOffenceSequenceNumber(offence.getOffenceSequenceNumber())
                        .withOffenceWording(offence.getOffenceWording())
                        .withOffenceCommittedDate(offence.getOffenceCommittedDate())
                        .withChargeDate(offence.getChargeDate())
                        .build())
                .toList();
    }
}
