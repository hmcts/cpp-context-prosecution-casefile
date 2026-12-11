package uk.gov.moj.cpp.prosecution.casefile.event.processor.utils;

import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static uk.gov.moj.cpp.prosecution.casefile.event.processor.utils.GroupCasesSummonsTemplateHelper.createTemplatePayload;

import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Individual;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.OffenceReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.PersonalInformation;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecutor;

import java.time.LocalDate;

import javax.json.JsonObject;

import org.junit.jupiter.api.Test;

class GroupCasesSummonsTemplateHelperTest {

    private static final String PAYMENT_REFERENCE = "PAYMENTREF";

    @Test
    void shouldSetFeeStatusOutstandingAndOmitFeeReferenceWhenPaymentReferenceIsNotPassed() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(null, null, true);

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("feeStatus"), is("OUTSTANDING"));
        assertThat(templatePayload.containsKey("feeReference"), is(false));
    }

    @Test
    void shouldSetFeeStatusSatisfiedAndFeeReferenceWhenPaymentReferenceIsPassed() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(PAYMENT_REFERENCE, null, true);

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("feeStatus"), is("SATISFIED"));
        assertThat(templatePayload.getString("feeReference"), is(PAYMENT_REFERENCE));
    }

    @Test
    void shouldKeepExplicitFeeStatusWhenFeeStatusIsPassed() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(PAYMENT_REFERENCE, "OUTSTANDING", true);

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("feeStatus"), is("OUTSTANDING"));
        assertThat(templatePayload.getString("feeReference"), is(PAYMENT_REFERENCE));
    }

    @Test
    void shouldKeepFeeStatusOutstandingForNonCivilCaseWhenPaymentReferenceIsPassed() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(PAYMENT_REFERENCE, null, false);

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("feeStatus"), is("OUTSTANDING"));
        assertThat(templatePayload.getString("feeReference"), is(PAYMENT_REFERENCE));
    }

    @Test
    void shouldUseSuppliedOffenceLegislationInsteadOfReferenceData() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(null, null, true, "Supplied legislation");

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("legislation"), is("Supplied legislation"));
    }

    @Test
    void shouldUseReferenceDataLegislationWhenOffenceLegislationNotSupplied() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(null, null, true, null);

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("legislation"), is("Legislation"));
    }

    @Test
    void shouldUseReferenceDataLegislationWhenSuppliedOffenceLegislationIsBlank() {
        final GroupProsecutionWithReferenceData masterCase = createMasterCase(null, null, true, " ");

        final JsonObject templatePayload = createTemplatePayload(createGroupProsecutionList(masterCase), masterCase);

        assertThat(templatePayload.getString("legislation"), is("Legislation"));
    }

    private static GroupProsecutionList createGroupProsecutionList(final GroupProsecutionWithReferenceData masterCase) {
        return new GroupProsecutionList(singletonList(masterCase));
    }

    private static GroupProsecutionWithReferenceData createMasterCase(final String paymentReference, final String feeStatus, final boolean isCivil) {
        return createMasterCase(paymentReference, feeStatus, isCivil, null);
    }

    private static GroupProsecutionWithReferenceData createMasterCase(final String paymentReference, final String feeStatus, final boolean isCivil, final String offenceLegislation) {
        return new GroupProsecutionWithReferenceData(
                GroupProsecution.groupProsecution()
                        .withIsGroupMaster(true)
                        .withIsCivil(isCivil)
                        .withGroupId(randomUUID())
                        .withPaymentReference(paymentReference)
                        .withCaseDetails(CaseDetails.caseDetails()
                                .withCaseId(randomUUID())
                                .withDateReceived(LocalDate.now())
                                .withFeeStatus(feeStatus)
                                .withProsecutor(Prosecutor.prosecutor()
                                        .withProsecutingAuthority("TFL")
                                        .build())
                                .build())
                        .withDefendants(singletonList(Defendant.defendant()
                                .withIndividual(Individual.individual()
                                        .withPersonalInformation(PersonalInformation.personalInformation()
                                                .withFirstName("John")
                                                .withLastName("Smith")
                                                .build())
                                        .build())
                                .withOffences(singletonList(Offence.offence()
                                        .withOffenceWording("Offence Wording")
                                        .withOffenceCode("Offence Code")
                                        .withOffenceLegislation(offenceLegislation)
                                        .withReferenceData(OffenceReferenceData.offenceReferenceData()
                                                .withTitle("Offence Title")
                                                .withLegislation("Legislation")
                                                .build())
                                        .build()))
                                .build()))
                        .build());
    }
}
