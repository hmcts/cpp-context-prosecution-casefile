package uk.gov.moj.cpp.prosecution.casefile.validation.rules;

import static java.util.Collections.singletonList;
import static uk.gov.moj.cpp.prosecution.casefile.validation.ProblemCode.DUPLICATED_PROSECUTION;
import static uk.gov.moj.cpp.prosecution.casefile.validation.Problems.newProblem;
import static uk.gov.moj.cpp.prosecution.casefile.validation.rules.ValidationResult.VALID;
import static uk.gov.moj.cpp.prosecution.casefile.validation.rules.ValidationResult.newValidationResult;

import uk.gov.moj.cpp.prosecution.casefile.domain.ProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Problem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.ProblemValue;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;

/**
 * Rejects a civil case whose URN is already used in Common Platform by an existing case (CAD-1997): civil bulk
 * summons cases, and single civil cases on CIVIL, MCC and CPPI with initiation code S or O (spec 002 Part D).
 * The command API sets {@code caseUrnExistsInCp} from progression's {@code progression.query.case-exist-by-caseurn-list};
 * this rule only reads it, so no remote call happens here.
 */
public class CaseUrnAlreadyExistsValidationRule implements ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService> {

    private static final String PROSECUTOR_CASE_REFERENCE = "prosecutorCaseReference";

    @Override
    public ValidationResult validate(final ProsecutionWithReferenceData prosecutionWithReferenceData, final ReferenceDataQueryService referenceDataQueryService) {
        if (!Boolean.TRUE.equals(prosecutionWithReferenceData.getCaseUrnExistsInCp())) {
            return VALID;
        }

        final String caseUrn = prosecutionWithReferenceData.getProsecution().getCaseDetails().getProsecutorCaseReference();
        return newValidationResult(singletonList(duplicatedProsecution(caseUrn)));
    }

    /**
     * The case-level problem for a URN that is already used. Shared with the group master-URN check
     * ({@code GroupProsecutionReceiver.rejectForMasterUrnInUse}) so both paths raise an identical problem.
     */
    public static Problem duplicatedProsecution(final String caseUrn) {
        return newProblem(DUPLICATED_PROSECUTION, new ProblemValue(caseUrn, PROSECUTOR_CASE_REFERENCE, caseUrn));
    }

    /**
     * True for a problem raised by this rule (as opposed to another DUPLICATED_PROSECUTION, such as the aggregate's
     * own guard, which uses the key {@code urn}).
     */
    public static boolean isDuplicatedProsecution(final Problem problem) {
        return DUPLICATED_PROSECUTION.name().equals(problem.getCode())
                && problem.getValues() != null
                && problem.getValues().stream().anyMatch(value -> PROSECUTOR_CASE_REFERENCE.equals(value.getKey()));
    }
}
