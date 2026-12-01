package uk.gov.moj.cpp.prosecution.casefile.it;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.randomUUID;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.equalTo;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_DEFENDANT_VALIDATION_FAILED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.PUBLIC_PROSECUTIONCASEFILE_DEFENDANT_VALIDATION_FAILED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.QueryHelper.verifyCaseErrors;
import static uk.gov.moj.cpp.prosecution.casefile.helper.ValidationErrorHelper.assertErrorsExpected;
import static uk.gov.moj.cpp.prosecution.casefile.helper.ValidationErrorHelper.queryAndVerifyCasesAreEmptyCollection;
import static uk.gov.moj.cpp.prosecution.casefile.stub.TestUtils.readFile;

import uk.gov.justice.services.common.converter.LocalDates;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecution.casefile.helper.InitiateCCProsecutionHelper;
import uk.gov.moj.cpp.prosecution.casefile.helper.ResolveCaseErrorsHelper;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * CIMD-4534: an SPI case whose offence code is blank is accepted into the SPI error queue with
 * OFFENCE_CODE_IS_INVALID (no reference-data lookup for the blank code), and a caseworker can fix it.
 */
@DisplayName("CIMD-4534: SPI case with a blank offence code")
class SpiBlankOffenceCodeIT extends BaseIT {

    private static final String OFFENCE_ID = "032575aa-85e7-11e9-bc42-526af7764f64";
    private static final String VALID_OFFENCE_CODE = "OFCODE12";

    private final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

    private String caseUrn;
    private String defendantId;
    private UUID externalId;

    @BeforeEach
    void setUp() {
        caseUrn = randomAlphanumeric(10);
        defendantId = randomUUID().toString();
        externalId = randomUUID();
    }

    @ParameterizedTest(name = "code=[{0}]")
    @ValueSource(strings = {"", "   "})
    void initiateCCProsecution_spiCaseWithBlankOffenceCode_should_raiseOffenceCodeIsInvalidAndAppearInErrorList(final String blankCode) {
        final UUID caseId = randomUUID();

        initiateCCProsecutionHelper.initiateCCProsecution(spiPayload(caseId, blankCode));

        final Optional<JsonEnvelope> defendantValidationFailed = initiateCCProsecutionHelper.retrieveEvent(EVENT_SELECTOR_DEFENDANT_VALIDATION_FAILED);
        assertThat(defendantValidationFailed.isPresent(), is(true));
        assertErrorsExpected("expected/spi_blank_offence_code_problem.json", defendantValidationFailed.get());
        initiateCCProsecutionHelper.thenEventsShouldBeRaised(new String[]{PUBLIC_PROSECUTIONCASEFILE_DEFENDANT_VALIDATION_FAILED});

        verifyCaseErrors(caseId, allOf(
                withJsonPath("$.cases[0].id", equalTo(caseId.toString())),
                withJsonPath("$.cases[0].defendants[0].offences[0].errors[0].fieldName", equalTo("offence_offenceCode")),
                withJsonPath("$.cases[0].defendants[0].offences[0].errors[0].displayName", equalTo("OFFENCE_CODE_IS_INVALID"))));
    }

    @Test
    void resolveErrors_spiCaseWithBlankOffenceCodeFixed_should_createCaseAndClearErrorList() {
        final UUID caseId = randomUUID();
        final ResolveCaseErrorsHelper resolveCaseErrorsHelper = new ResolveCaseErrorsHelper(initiateCCProsecutionHelper);
        resolveCaseErrorsHelper.initiateCCProsecution(spiPayload(caseId, ""));
        assertThat(resolveCaseErrorsHelper.getDefendantValidationFailedEvent().isPresent(), is(true));

        final String offenceCodeCorrection = readFile("command-json/prosecutioncasefile.command.resolve-errors-offence-code.json")
                .replace("DEF_ID", defendantId)
                .replace("OFFENCE_ID", OFFENCE_ID)
                .replace("OFCODE12", VALID_OFFENCE_CODE);
        resolveCaseErrorsHelper.submitErrorCorrections(offenceCodeCorrection, caseId.toString());

        assertThat(resolveCaseErrorsHelper.getPrivateEvent(caseId).isPresent(), is(true));
        queryAndVerifyCasesAreEmptyCollection(caseId);
    }

    private String spiPayload(final UUID caseId, final String offenceCode) {
        return readFile("command-json/prosecutioncasefile.command.initiate-cc-prosecution-spi-with-blank-offence-code.json")
                .replace("OFFENCE_CODE", offenceCode)
                .replace("CASE-ID", caseId.toString())
                .replace("CASE-URN", caseUrn)
                .replace("DEFENDANT_ID1", defendantId)
                .replace("DEFENDANT_REFERENCE1", defendantId)
                .replace("DATE_OF_HEARING", LocalDates.to(LocalDate.now().plusMonths(2)))
                .replace("DATE_RECEIVED", LocalDates.to(LocalDate.now()))
                .replace("EXTERNAL_ID", externalId.toString());
    }
}
