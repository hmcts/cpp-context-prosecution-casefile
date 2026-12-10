package uk.gov.moj.cpp.prosecution.casefile.event.listener.converter;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseDefendant.migratedCaseDefendant;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseOffence.migratedCaseOffence;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecutor.prosecutor;

import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.MigratedCaseDefendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecution;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.MigratedCaseRecorded;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class MigratedCaseRecordedToProsecutionTest {

    private static final String REFERENCE = "20GD0001234";

    private final MigratedCaseRecordedToProsecution converter = new MigratedCaseRecordedToProsecution();

    private final UUID caseId = randomUUID();
    private final UUID personDefendantId = randomUUID();
    private final UUID organisationDefendantId = randomUUID();
    private final UUID offenceId = randomUUID();

    @Test
    void convert_libraCaseWithCaseDetails_should_buildTheCaseAndItsDefendants() {
        final Prosecution prosecution = converter.convert(migratedCase(asList(personDefendant(), organisationDefendant()))
                .withInitiationCode("C")
                .withOriginatingOrganisation("G01FT01AB")
                .withProsecutor(prosecutor().withProsecutingAuthority("TFL").build())
                .build());

        final CaseDetails caseDetails = prosecution.getCaseDetails();
        assertThat(caseDetails.getCaseId(), is(caseId));
        assertThat(caseDetails.getProsecutorCaseReference(), is(REFERENCE));
        assertThat(caseDetails.getInitiationCode(), is("C"));
        assertThat(caseDetails.getOriginatingOrganisation(), is("G01FT01AB"));
        assertThat(caseDetails.getProsecutor().getProsecutingAuthority(), is("TFL"));
        assertThat(prosecution.getDefendants(), hasSize(2));

        final Defendant person = prosecution.getDefendants().get(0);
        assertThat(person.getId(), is(personDefendantId.toString()));
        assertThat(person.getProsecutorDefendantReference(), is("DEF-REF-1"));
        assertThat(person.getAsn(), is("ASN-0001"));
        assertThat(person.getIndividual().getPersonalInformation().getFirstName(), is("Jane"));
        assertThat(person.getIndividual().getPersonalInformation().getLastName(), is("Doe"));
        assertThat(person.getIndividual().getSelfDefinedInformation().getDateOfBirth(), is(LocalDate.of(1980, 5, 17)));
        assertThat(person.getOffences(), hasSize(1));
        final Offence offence = person.getOffences().get(0);
        assertThat(offence.getOffenceId(), is(offenceId));
        assertThat(offence.getOffenceCode(), is("TFL001"));
        assertThat(offence.getOffenceSequenceNumber(), is(1));
        assertThat(offence.getOffenceWording(), is("No Travel Card"));
        assertThat(offence.getOffenceCommittedDate(), is(LocalDate.of(2018, 1, 1)));
        assertThat(offence.getChargeDate(), is(LocalDate.of(2018, 1, 2)));

        final Defendant organisation = prosecution.getDefendants().get(1);
        assertThat(organisation.getId(), is(organisationDefendantId.toString()));
        assertThat(organisation.getOrganisationName(), is("Example Ltd"));
        assertThat(organisation.getIndividual(), is(nullValue()));
        assertThat(organisation.getOffences(), is(empty()));
    }

    @Test
    void convert_libraCaseRecordedBeforeTheEventCarriedCaseDetails_should_buildTheCaseWithAnEmptyProsecutor() {
        final Prosecution prosecution = converter.convert(migratedCase(singletonList(organisationDefendant())).build());

        final CaseDetails caseDetails = prosecution.getCaseDetails();
        assertThat(caseDetails.getCaseId(), is(caseId));
        assertThat(caseDetails.getProsecutorCaseReference(), is(REFERENCE));
        assertThat(caseDetails.getInitiationCode(), is(nullValue()));
        assertThat(caseDetails.getProsecutor(), is(notNullValue()));
        assertThat(caseDetails.getProsecutor().getProsecutingAuthority(), is(nullValue()));
        assertThat(prosecution.getDefendants(), hasSize(1));
    }

    private MigratedCaseRecorded.Builder migratedCase(final List<MigratedCaseDefendant> defendants) {
        return MigratedCaseRecorded.migratedCaseRecorded()
                .withCaseId(caseId)
                .withProsecutionCaseReference(REFERENCE)
                .withMigrationSourceSystemName("LIBRA")
                .withMigrationSourceSystemCaseIdentifier("LIB-100002")
                .withDefendants(defendants);
    }

    private MigratedCaseDefendant personDefendant() {
        return migratedCaseDefendant()
                .withId(personDefendantId)
                .withProsecutorDefendantReference("DEF-REF-1")
                .withAsn("ASN-0001")
                .withFirstName("Jane")
                .withLastName("Doe")
                .withDateOfBirth(LocalDate.of(1980, 5, 17))
                .withOffences(singletonList(migratedCaseOffence()
                        .withOffenceId(offenceId)
                        .withOffenceCode("TFL001")
                        .withOffenceSequenceNumber(1)
                        .withOffenceWording("No Travel Card")
                        .withOffenceCommittedDate(LocalDate.of(2018, 1, 1))
                        .withChargeDate(LocalDate.of(2018, 1, 2))
                        .build()))
                .build();
    }

    private MigratedCaseDefendant organisationDefendant() {
        return migratedCaseDefendant()
                .withId(organisationDefendantId)
                .withOrganisationName("Example Ltd")
                .build();
    }
}
