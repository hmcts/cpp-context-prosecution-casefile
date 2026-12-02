package uk.gov.moj.cpp.prosecution.casefile.stub;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.apache.http.HttpStatus.SC_INTERNAL_SERVER_ERROR;
import static org.apache.http.HttpStatus.SC_OK;

public class CourtSchedulerStub extends StubUtil {

    private static final String SESSIONS_PATH = "/listingcourtscheduler-api/rest/courtscheduler/sessions";
    private static final String ACCEPT_HEADER = "Accept";
    private static final String ACCEPT_VALUE = "application/vnd.courtscheduler.search.court-schedules-by-id+json";

    public static void stubGetSessionsIsWeekCommencing(final String scheduleId) {
        stubFor(get(urlPathEqualTo(SESSIONS_PATH))
                .withHeader(ACCEPT_HEADER, equalTo(ACCEPT_VALUE))
                .willReturn(aResponse()
                        .withStatus(SC_OK)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"courtSchedules\":[{\"courtScheduleId\":\"" + scheduleId + "\",\"isWeekCommencing\":true}]}")));
    }

    public static void stubGetSessionsReturns500() {
        stubFor(get(urlPathEqualTo(SESSIONS_PATH))
                .withHeader(ACCEPT_HEADER, equalTo(ACCEPT_VALUE))
                .willReturn(aResponse()
                        .withStatus(SC_INTERNAL_SERVER_ERROR)));
    }
}
