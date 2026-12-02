package uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence;

import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import uk.gov.moj.cpp.prosecution.casefile.domain.DefendantWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.domain.ReferenceDataVO;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.ValidationResult;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.ValidationRule;

import java.util.ArrayList;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * CIMD-4534: the offence rules other than {@link OffenceCodeValidationAndEnricherRule} must not look up
 * reference data for an SPI offence with a blank code, and must not add their own problems for it.
 * Non-SPI channels keep calling reference data as before.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CIMD-4534: offence rules with a blank offence code")
class OffenceRulesWithBlankOffenceCodeTest {

    @Mock
    private ReferenceDataQueryService referenceDataQueryService;

    static Stream<Arguments> rules() {
        return Stream.of(
                Arguments.of(new OffenceGenericValidationAndEnricherRule()),
                Arguments.of(new OffenceDrugLevelMethodValidationAndEnricherRule()),
                Arguments.of(new OffenceDrugLevelAmountValidationAndEnricherRule()),
                Arguments.of(new OffenceLocationValidationAndEnricherRule()),
                Arguments.of(new OffenceBackDutyValidationRuleAndEnricherRule())
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rules")
    void validate_spiCaseWithBlankOffenceCode_should_raiseNoProblemAndNotCallReferenceData(final ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService> rule) {
        final ValidationResult result = rule.validate(defendantWithBlankOffenceCode(true), referenceDataQueryService);

        assertThat(result.problems().isEmpty(), is(true));
        verifyNoInteractions(referenceDataQueryService);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rules")
    void validate_nonSpiCaseWithBlankOffenceCode_should_keepCallingReferenceData(final ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService> rule) {
        rule.validate(defendantWithBlankOffenceCode(false), referenceDataQueryService);

        verify(referenceDataQueryService, atLeastOnce()).retrieveOffenceData(any(), any());
    }

    private DefendantWithReferenceData defendantWithBlankOffenceCode(final boolean isSpi) {
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setOffenceReferenceData(new ArrayList<>());
        final CaseDetails caseDetails = CaseDetails.caseDetails().withInitiationCode("C").build();
        final Offence offence = Offence.offence()
                .withOffenceId(UUID.randomUUID())
                .withOffenceCode("")
                .withOffenceSequenceNumber(1)
                .build();
        final Defendant defendant = new Defendant.Builder().withId("D1")
                .withOffences(singletonList(offence))
                .withInitiationCode("C")
                .build();
        return new DefendantWithReferenceData(defendant, referenceDataVO, caseDetails, false, false, false, false, isSpi);
    }
}
