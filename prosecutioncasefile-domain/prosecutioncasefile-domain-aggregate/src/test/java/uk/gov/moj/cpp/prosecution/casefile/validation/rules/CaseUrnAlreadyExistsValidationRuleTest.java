package uk.gov.moj.cpp.prosecution.casefile.validation.rules;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static uk.gov.moj.cpp.prosecution.casefile.validation.ProblemCode.DUPLICATED_PROSECUTION;

import uk.gov.moj.cpp.prosecution.casefile.domain.ProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Problem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.ProblemValue;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecution;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CaseUrnAlreadyExistsValidationRuleTest {

    private static final String CASE_REFERENCE = "PAR-100";

    @Mock
    private ReferenceDataQueryService referenceDataQueryService;

    private final CaseUrnAlreadyExistsValidationRule rule = new CaseUrnAlreadyExistsValidationRule();

    @Test
    void validate_whenCaseUrnAlreadyUsedInCp_should_returnDuplicatedProsecutionWithTheUrn() {
        final ValidationResult result = rule.validate(prosecutionWithFlag(Boolean.TRUE), referenceDataQueryService);

        assertThat(result.isValid(), is(false));
        assertThat(result.problems(), hasSize(1));
        final Problem problem = result.problems().get(0);
        assertThat(problem.getCode(), is(DUPLICATED_PROSECUTION.name()));
        assertThat(problem.getValues(), hasSize(1));
        final ProblemValue value = problem.getValues().get(0);
        assertThat(value.getId(), is(CASE_REFERENCE));
        assertThat(value.getKey(), is("prosecutorCaseReference"));
        assertThat(value.getValue(), is(CASE_REFERENCE));
    }

    @Test
    void duplicatedProsecution_should_buildTheSameProblemTheRuleRaises() {
        final Problem raisedByRule = rule.validate(prosecutionWithFlag(Boolean.TRUE), referenceDataQueryService).problems().get(0);

        assertThat(CaseUrnAlreadyExistsValidationRule.duplicatedProsecution(CASE_REFERENCE), is(raisedByRule));
    }

    @Test
    void validate_whenFlagIsNull_should_beValid() {
        assertThat(rule.validate(prosecutionWithFlag(null), referenceDataQueryService).isValid(), is(true));
    }

    @Test
    void validate_whenFlagIsFalse_should_beValid() {
        assertThat(rule.validate(prosecutionWithFlag(Boolean.FALSE), referenceDataQueryService).isValid(), is(true));
    }

    private static ProsecutionWithReferenceData prosecutionWithFlag(final Boolean caseUrnExistsInCp) {
        final ProsecutionWithReferenceData prosecutionWithReferenceData = new ProsecutionWithReferenceData(Prosecution.prosecution()
                .withCaseDetails(CaseDetails.caseDetails()
                        .withInitiationCode("S")
                        .withProsecutorCaseReference(CASE_REFERENCE)
                        .build())
                .build());
        prosecutionWithReferenceData.setCaseUrnExistsInCp(caseUrnExistsInCp);
        return prosecutionWithReferenceData;
    }
}
