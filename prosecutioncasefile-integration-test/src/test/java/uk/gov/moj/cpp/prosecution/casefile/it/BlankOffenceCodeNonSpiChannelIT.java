package uk.gov.moj.cpp.prosecution.casefile.it;

import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecution.casefile.helper.InitiateCCProsecutionHelper;

import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.util.UUID.randomUUID;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.params.provider.Arguments.arguments;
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

    static Stream<Arguments> channelsAndBlankOffenceCodes() {
        return Stream.of(
                arguments("CPPI", ""),
                arguments("CPPI", "   "),
                arguments("MCC", ""),
                arguments("MCC", "   "));
    }

    @BeforeEach
    void setUp() {
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
    }

    @ParameterizedTest(name = "channel={0}, offenceCode=[{1}]")
    @MethodSource("channelsAndBlankOffenceCodes")
    void initiateCCProsecution_blankOffenceCode_should_rejectCaseWithOffenceCodeIsInvalid(final String channel, final String offenceCode) {
        final UUID caseId = randomUUID();
        initiateCCProsecutionHelper.initiateCCProsecution(payload(caseId, channel, offenceCode));

        // select this case's event: the topic also carries cc-prosecution-rejected events from other ITs
        final Optional<JsonEnvelope> rejected = initiateCCProsecutionHelper.retrieveMessageWithMatchers(
                EVENT_SELECTOR_CC_PROSECUTION_REJECTED,
                isJson(allOf(
                        withJsonPath("$.prosecution.caseDetails.caseId", is(caseId.toString())),
                        withJsonPath("$.defendantErrors[0].problems[*].code", hasItem("OFFENCE_CODE_IS_INVALID")),
                        withJsonPath("$.defendantErrors[0].problems[*].values[*].key", hasItem("offence_offenceCode")))));
        assertThat("Expected cc-prosecution-rejected with OFFENCE_CODE_IS_INVALID for case " + caseId, rejected.isPresent(), is(true));
        verifyNoOffenceLookupWithBlankOffenceCode();
    }

    private String payload(final UUID caseId, final String channel, final String offenceCode) {
        return readFile("command-json/prosecutioncasefile.command.initiate-cc-prosecution-spi-with-blank-offence-code.json")
                .replace("\"channel\": \"SPI\"", "\"channel\": \"" + channel + "\"")
                .replace("OFFENCE_CODE", offenceCode)
                .replace("CASE-ID", caseId.toString())
                .replace("CASE-URN", randomAlphanumeric(10))
                .replace("DEFENDANT_ID1", randomUUID().toString())
                .replace("EXTERNAL_ID", randomUUID().toString());
    }
}
