package uk.gov.moj.cpp.prosecution.casefile.refdata;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.OffenceReferenceData.offenceReferenceData;

import uk.gov.moj.cpp.prosecution.casefile.domain.DefendantsWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.refdata.defendant.OffenceDataRefDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * CIMD-4534: for SPI cases the enricher must not look up a blank offence code. The offences-list query
 * returns the whole offence catalogue for an empty code, which would then be copied into the case's
 * reference data. Other channels keep the existing behaviour.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CIMD-4534: OffenceDataRefDataEnricher with a blank offence code")
class OffenceDataRefDataEnricherBlankOffenceCodeTest {

    private static final String VALID_CODE = "TH68001";

    @Mock
    private ReferenceDataQueryService referenceDataQueryService;

    @InjectMocks
    private OffenceDataRefDataEnricher offenceDataRefDataEnricher;

    @Test
    void enrich_spiCaseWithEmptyOffenceCode_should_notLookUpOffenceAndAddNoReferenceData() {
        assertNoLookupForSpiBlankCode("");
    }

    @Test
    void enrich_spiCaseWithWhitespaceOffenceCode_should_notLookUpOffenceAndAddNoReferenceData() {
        assertNoLookupForSpiBlankCode("   ");
    }

    @Test
    void enrich_spiCaseWithNullOffenceCode_should_notLookUpOffenceAndAddNoReferenceData() {
        assertNoLookupForSpiBlankCode(null);
    }

    private void assertNoLookupForSpiBlankCode(final String blankCode) {
        final DefendantsWithReferenceData defendantsWithReferenceData = defendantsWithOffences(true, blankCode);

        offenceDataRefDataEnricher.enrich(singletonList(defendantsWithReferenceData));

        verify(referenceDataQueryService, never()).retrieveOffenceDataList(any(), any());
        assertThat(defendantsWithReferenceData.getReferenceDataVO().getOffenceReferenceData(), hasSize(0));
    }

    @Test
    void enrich_spiCaseWithBlankAndValidOffenceCodes_should_lookUpOnlyTheValidCode() {
        when(referenceDataQueryService.retrieveOffenceDataList(eq(singletonList(VALID_CODE)), any()))
                .thenReturn(singletonList(offenceReferenceData().withCjsOffenceCode(VALID_CODE).build()));
        final DefendantsWithReferenceData defendantsWithReferenceData = defendantsWithOffences(true, "", VALID_CODE);

        offenceDataRefDataEnricher.enrich(singletonList(defendantsWithReferenceData));

        verify(referenceDataQueryService, never()).retrieveOffenceDataList(eq(singletonList("")), any());
        assertThat(defendantsWithReferenceData.getReferenceDataVO().getOffenceReferenceData(), hasSize(1));
        assertThat(defendantsWithReferenceData.getReferenceDataVO().getOffenceReferenceData().get(0).getCjsOffenceCode(), is(VALID_CODE));
        assertThat(defendantsWithReferenceData.getDefendants().get(0).getOffences(), hasSize(2));
    }

    @Test
    void enrich_nonSpiCaseWithBlankOffenceCode_should_keepLookingUpTheCode() {
        when(referenceDataQueryService.retrieveOffenceDataList(any(), any())).thenReturn(new ArrayList<>());
        final DefendantsWithReferenceData defendantsWithReferenceData = defendantsWithOffences(false, "");

        offenceDataRefDataEnricher.enrich(singletonList(defendantsWithReferenceData));

        verify(referenceDataQueryService).retrieveOffenceDataList(eq(singletonList("")), any());
    }

    private DefendantsWithReferenceData defendantsWithOffences(final boolean isSpi, final String... offenceCodes) {
        final List<Offence> offences = new ArrayList<>();
        for (final String offenceCode : offenceCodes) {
            offences.add(Offence.offence().withOffenceCode(offenceCode).build());
        }
        final Defendant defendant = new Defendant.Builder().withId("D1").withOffences(offences).withInitiationCode("C").build();
        final DefendantsWithReferenceData defendantsWithReferenceData = new DefendantsWithReferenceData(new ArrayList<>(asList(defendant)), "ShortName");
        defendantsWithReferenceData.setCaseDetails(CaseDetails.caseDetails().withInitiationCode("C").build());
        defendantsWithReferenceData.setSpi(isSpi);
        return defendantsWithReferenceData;
    }
}
