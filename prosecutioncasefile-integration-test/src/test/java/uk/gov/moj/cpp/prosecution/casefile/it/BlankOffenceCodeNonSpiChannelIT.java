package uk.gov.moj.cpp.prosecution.casefile.it;

import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecution.casefile.helper.InitiateCCProsecutionHelper;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static java.util.UUID.randomUUID;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_CC_PROSECUTION_REJECTED;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataOffencesStub.verifyNoOffenceLookupWithBlankOffenceCode;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetCaseMarkersWithCode;
import static uk.gov.moj.cpp.prosecution.casefile.stub.TestUtils.readFile;

/**
 * CIMD-4534: a blank offence code is invalid on every channel. A CPPI or MCC case with one is rejected with
 * OFFENCE_CODE_IS_INVALID, and reference data never receives the blank code.
 * The SPI journey (error queue) is covered by {@link SpiBlankOffenceCodeIT}.
 */
@DisplayName("CIMD-4534: CPPI / MCC case with a blank offence code")
class BlankOffenceCodeNonSpiChannelIT extends BaseIT {

    private static final String CASE_MARKER_CODE = "AB";

    private final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

    @BeforeEach
    void setUp() {
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
    }

    @ParameterizedTest(name = "channel={0}")
    @ValueSource(strings = {"CPPI", "MCC"})
    void initiateCCProsecution_blankOffenceCode_should_rejectCaseWithOffenceCodeIsInvalid(final String channel) {
        initiateCCProsecutionHelper.initiateCCProsecution(payload(randomUUID(), channel));

        final JsonEnvelope rejected = initiateCCProsecutionHelper.verifyEventRaised(EVENT_SELECTOR_CC_PROSECUTION_REJECTED);
        assertThat(rejected.payloadAsJsonObject().get("defendantErrors").toString(), containsString("OFFENCE_CODE_IS_INVALID"));
        verifyNoOffenceLookupWithBlankOffenceCode();
    }

    private String payload(final UUID caseId, final String channel) {
        return readFile("command-json/prosecutioncasefile.command.initiate-cc-prosecution-spi-with-blank-offence-code.json")
                .replace("\"channel\": \"SPI\"", "\"channel\": \"" + channel + "\"")
                .replace("OFFENCE_CODE", "")
                .replace("CASE-ID", caseId.toString())
                .replace("CASE-URN", randomAlphanumeric(10))
                .replace("DEFENDANT_ID1", randomUUID().toString())
                .replace("EXTERNAL_ID", randomUUID().toString());
    }
}
