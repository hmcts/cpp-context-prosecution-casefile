package uk.gov.moj.cpp.prosecution.casefile.stub;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.apache.http.HttpStatus.SC_OK;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static uk.gov.moj.cpp.prosecution.casefile.helper.FileUtil.resourceToString;
import static uk.gov.moj.cpp.prosecution.casefile.helper.WiremockTestHelper.waitForStubToBeReady;

import uk.gov.justice.service.wiremock.testutil.InternalEndpointMockUtils;

import java.util.UUID;

public class ReferenceDataOffencesStub extends StubUtil {

    private static final String REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL = "/referencedataoffences-service/query/api/rest/referencedataoffences/offences/all-versions";
    private static final String REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE = "application/vnd.referencedataoffences.query.offences-all-versions+json";
    private static final String REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL = "/referencedataoffences-service/query/api/rest/referencedataoffences/offences";
    private static final String REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE = "application/vnd.referencedataoffences.offences-list+json";


    public static void stubOffencesForOffenceCode() {
        stubOffencesForOffenceCode("stub-data/referencedataoffences.offences.json");
    }

    public static void stubOffencesForOffenceCodeList_NonCivilOffence() {
        stubOffencesForOffenceCodeList_NonCivilOffence("stub-data/referencedataoffences.offences-list.json");
    }

    public static void stubOffencesForMojOffenceCodeList(final String cjsOffenceCode, final String offenceId, final String sowRef) {
        stubOffencesForMojOffenceCodeList("stub-data/referencedataoffences.civil-offences-list.json", cjsOffenceCode, offenceId, sowRef);
    }

    public static void stubOffencesForOffenceCodeForGroupCases() {
        stubOffencesForOffenceCodeListWithCivilOffence("stub-data/referencedataoffences.offences-list-civil-group-case.json");
    }

    public static void stubOffencesForOffenceCodeWithEitherWayModeOfTrial() {
        stubOffencesForOffenceCode("stub-data/referencedataoffences.offences-with-mode-of-trial-either-way.json");
    }

    public static void stubOffencesForOffenceCodeWithSummaryOnlyModeOfTrial() {
        stubOffencesForOffenceCode("stub-data/referencedataoffences.offences-with-mode-of-trial-summary-only.json");
    }

    public static void stubEndorsableOffencesForOffenceCode() {
        stubOffencesForOffenceCode("stub-data/referencedataoffences.endorsable-offences.json");
    }

    private static void stubOffencesForOffenceCode(final String referenceDataOffencesStubFile) {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", matching(".*"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE)
                        .withBody(resourceToString(referenceDataOffencesStubFile))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL + "?cjsoffencecodes=CA03013&date=2018-09-10", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE);
    }


    private static void stubOffencesForOffenceCodeList_NonCivilOffence(final String referenceDataOffencesStubFile) {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .withQueryParam("cjsoffencecode", matching(".*"))
                .withQueryParam("sowRef", absent())
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE)
                        .withBody(resourceToString(referenceDataOffencesStubFile))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL + "?cjsoffencecode=CA03013", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE);
    }

    private static void stubOffencesForOffenceCodeListWithCivilOffence(final String referenceDataOffencesStubFile) {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .withQueryParam("cjsoffencecode", matching(".*"))
                .withQueryParam("sowRef", equalTo("MoJ"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE)
                        .withBody(resourceToString(referenceDataOffencesStubFile))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL + "?cjsoffencecode=CA03013", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE);
    }

    private static void stubOffencesForMojOffenceCodeList(final String referenceDataOffencesStubFile, final String cjsOffenceCode, final String offenceId, final String sowRef) {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .withQueryParam("cjsoffencecode", equalTo(cjsOffenceCode))
                .withQueryParam("sowRef", equalTo(sowRef))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE)
                        .withBody(resourceToString(referenceDataOffencesStubFile)
                                .replaceAll("OFFENCE_CODE", cjsOffenceCode)
                                .replaceAll("OFFENCE_ID", offenceId)
                        )));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL + "?cjsoffencecode="+cjsOffenceCode+"&sowRef="+sowRef, REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE);
    }

    public static void stubOffencesForOffenceCodeNoDate() {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", matching(".*"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE)
                        .withBody(resourceToString("stub-data/referencedataoffences.offences.json"))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL + "?cjsoffencecodes=CA03013&date=2018-09-10", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE);
    }

    public static void stubOffencesForOffenceLocationRequired() {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", matching(".*"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE)
                        .withBody(resourceToString("stub-data/referencedataoffences.offences-with-offence-location-required.json"))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL + "?cjsoffencecodes=CA03013&date=2018-09-10", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE);
    }

    public static void stubOffencesForOffenceLocationRequired(final String referenceDataOffencesStubFile) {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .withQueryParam("cjsoffencecode", matching(".*"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE)
                        .withBody(resourceToString(referenceDataOffencesStubFile))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL + "?cjsoffencecode=CA03013", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE);
    }

    public static void stubOffencesForGenericOffence() {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", matching(".*"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE)
                        .withBody(resourceToString("stub-data/referencedataoffences.offences-with-generic-offence-code.json"))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL + "?cjsoffencecodes=CA03013&date=2018-09-10", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE);
    }

    public static void stubOffencesWithBackDuty() {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", matching(".*"))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE)
                        .withBody(resourceToString("stub-data/referencedataoffences.offences-with-backduty.json"))));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL + "?cjsoffencecodes=CA03013&date=2019-12-04", REFERENCE_DATA_ACTION_QUERY_OFFENCES_ALL_VERSIONS_MEDIA_TYPE);
    }

    /**
     * CIMD-4534: reference data knows no offence for this code (offences-list returns an empty list).
     * Priority 1 wins over the catch-all offence stubs, which use the default priority.
     */
    public static void stubNoOffencesForOffenceCode(final String cjsOffenceCode) {
        InternalEndpointMockUtils.stubPingFor("referencedataoffences-service");

        stubFor(get(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .atPriority(1)
                .withQueryParam("cjsoffencecode", equalTo(cjsOffenceCode))
                .willReturn(aResponse().withStatus(SC_OK)
                        .withHeader("CPPID", UUID.randomUUID().toString())
                        .withHeader("Content-Type", REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE)
                        .withBody("{\"offences\": []}")));

        waitForStubToBeReady(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL + "?cjsoffencecode=" + cjsOffenceCode, REFERENCE_DATA_ACTION_QUERY_OFFENCES_MEDIA_TYPE);
    }

    /**
     * CIMD-4534: asserts that reference data never received an offence lookup with a blank offence code
     * (offences-list returns the whole catalogue for one; offences-all-versions returns 400).
     */
    public static void verifyNoOffenceLookupWithBlankOffenceCode() {
        assertThat(findAll(getRequestedFor(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .withQueryParam("cjsoffencecode", matching("^\\s*$"))), empty());
        assertThat(findAll(getRequestedFor(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", matching("^\\s*$"))), empty());
        // an HTTP client may drop an empty query parameter altogether, so a missing code also counts as blank
        assertThat(findAll(getRequestedFor(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_LIST_URL))
                .withQueryParam("cjsoffencecode", absent())), empty());
        assertThat(findAll(getRequestedFor(urlPathEqualTo(REFERENCE_DATA_ACTION_QUERY_OFFENCES_URL))
                .withQueryParam("cjsoffencecodes", absent())), empty());
    }
}
