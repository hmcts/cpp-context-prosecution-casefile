package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.util.Arrays.asList;
import static java.util.Optional.of;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.core.dispatcher.SystemUserProvider;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.apache.http.HttpHost;
import org.apache.http.HttpRequest;
import org.apache.http.StatusLine;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.conn.ClientConnectionManager;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.params.HttpParams;
import org.apache.http.protocol.HttpContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CourtSchedulerServiceTest {

    private static final UUID USER_ID = randomUUID();
    private static final String BASE_URL = "http://test-courtscheduler";

    @Mock
    private SystemUserProvider systemUserProvider;

    @InjectMocks
    private CourtSchedulerService courtSchedulerService;

    @BeforeEach
    void setUp() {
        courtSchedulerService.baseUrl = BASE_URL;
    }

    private FakeHttpClient stubClient(final String responseJson) throws IOException {
        final StatusLine statusLine = mock(StatusLine.class);
        when(statusLine.getStatusCode()).thenReturn(200);
        final CloseableHttpResponse response = mock(CloseableHttpResponse.class);
        when(response.getStatusLine()).thenReturn(statusLine);
        when(response.getEntity()).thenReturn(new StringEntity(responseJson, "UTF-8"));
        return new FakeHttpClient(response);
    }

    private FakeHttpClient stubClientWithErrorStatus(final int statusCode) {
        final StatusLine statusLine = mock(StatusLine.class);
        when(statusLine.getStatusCode()).thenReturn(statusCode);
        final CloseableHttpResponse response = mock(CloseableHttpResponse.class);
        when(response.getStatusLine()).thenReturn(statusLine);
        return new FakeHttpClient(response);
    }

    static class FakeHttpClient extends CloseableHttpClient {
        final CloseableHttpResponse response;
        HttpUriRequest lastRequest;

        FakeHttpClient(final CloseableHttpResponse response) {
            this.response = response;
        }

        @Override
        protected CloseableHttpResponse doExecute(final HttpHost target, final HttpRequest request, final HttpContext context) throws IOException {
            lastRequest = (HttpUriRequest) request;
            return response;
        }

        @Override
        public HttpParams getParams() { return null; }

        @Override
        public ClientConnectionManager getConnectionManager() { return null; }

        @Override
        public void close() {}
    }

    static class ThrowingHttpClient extends CloseableHttpClient {
        private final IOException exception;

        ThrowingHttpClient(final IOException exception) {
            this.exception = exception;
        }

        @Override
        protected CloseableHttpResponse doExecute(final HttpHost target, final HttpRequest request, final HttpContext context) throws IOException {
            throw exception;
        }

        @Override
        public HttpParams getParams() { return null; }

        @Override
        public ClientConnectionManager getConnectionManager() { return null; }

        @Override
        public void close() {}
    }

    @Nested
    class FetchWeekCommencingSessionIds {

        @Test
        void withWeekCommencingSession_shouldReturnMatchingId() throws IOException {
            final String scheduleId = "schedule-id-1";
            final String responseJson = "{\"courtSchedules\":[{\"id\":\"" + scheduleId + "\",\"isWeekCommencing\":true}]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = stubClient(responseJson);

            final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(asList(scheduleId));

            assertThat(result, contains(scheduleId));
        }

        @Test
        void withNoWeekCommencingSession_shouldReturnEmptyList() throws IOException {
            final String scheduleId = "schedule-id-2";
            final String responseJson = "{\"courtSchedules\":[{\"id\":\"" + scheduleId + "\",\"isWeekCommencing\":false}]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = stubClient(responseJson);

            final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(asList(scheduleId));

            assertTrue(result.isEmpty());
        }

        @Test
        void withMixedSessions_shouldReturnOnlyWeekCommencingIds() throws IOException {
            final String wcId = "schedule-wc";
            final String nonWcId = "schedule-non-wc";
            final String responseJson = "{\"courtSchedules\":["
                    + "{\"id\":\"" + wcId + "\",\"isWeekCommencing\":true},"
                    + "{\"id\":\"" + nonWcId + "\",\"isWeekCommencing\":false}"
                    + "]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = stubClient(responseJson);

            final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(asList(wcId, nonWcId));

            assertThat(result, contains(wcId));
        }

        @Test
        void withEmptySchedules_shouldReturnEmptyList() throws IOException {
            final String responseJson = "{\"courtSchedules\":[]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = stubClient(responseJson);

            final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(asList("some-id"));

            assertTrue(result.isEmpty());
        }

        @Test
        void shouldConstructUrlWithCommaSeparatedIds() throws IOException {
            final String id1 = "id-one";
            final String id2 = "id-two";
            final String responseJson = "{\"courtSchedules\":[]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            final FakeHttpClient fakeClient = stubClient(responseJson);
            courtSchedulerService.httpClient = fakeClient;

            courtSchedulerService.fetchWeekCommencingSessionIds(asList(id1, id2));

            assertThat(fakeClient.lastRequest.getURI().toString(),
                    is(BASE_URL + "/sessions?ids=id-one%2Cid-two"));
        }

        @Test
        void shouldSetAcceptHeaderOnRequest() throws IOException {
            final String responseJson = "{\"courtSchedules\":[]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            final FakeHttpClient fakeClient = stubClient(responseJson);
            courtSchedulerService.httpClient = fakeClient;

            courtSchedulerService.fetchWeekCommencingSessionIds(asList("id-1"));

            assertThat(fakeClient.lastRequest.getFirstHeader("Accept").getValue(),
                    is("application/vnd.courtscheduler.search.court-schedules-by-id+json"));
        }

        @Test
        void shouldSetCppActionHeaderOnRequest() throws IOException {
            final String responseJson = "{\"courtSchedules\":[]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            final FakeHttpClient fakeClient = stubClient(responseJson);
            courtSchedulerService.httpClient = fakeClient;

            courtSchedulerService.fetchWeekCommencingSessionIds(asList("id-1"));

            assertThat(fakeClient.lastRequest.getFirstHeader("CPP-ACTION").getValue(),
                    is("courtscheduler.search.court-schedules-by-id"));
        }

        @Test
        void shouldSetCjscppuidHeader() throws IOException {
            final String responseJson = "{\"courtSchedules\":[]}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            final FakeHttpClient fakeClient = stubClient(responseJson);
            courtSchedulerService.httpClient = fakeClient;

            courtSchedulerService.fetchWeekCommencingSessionIds(asList("id-1"));

            assertThat(fakeClient.lastRequest.getFirstHeader("CJSCPPUID").getValue(),
                    is(USER_ID.toString()));
        }

        @Test
        void whenUserIdAbsent_shouldThrowIllegalStateException() {
            when(systemUserProvider.getContextSystemUserId()).thenReturn(Optional.empty());

            assertThrows(IllegalStateException.class,
                    () -> courtSchedulerService.fetchWeekCommencingSessionIds(asList("id-1")));
        }

        @Test
        void onHttpError_shouldThrowCourtSchedulerUnavailableException() {
            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = new ThrowingHttpClient(new IOException("connection refused"));

            final CourtSchedulerUnavailableException thrown = assertThrows(CourtSchedulerUnavailableException.class,
                    () -> courtSchedulerService.fetchWeekCommencingSessionIds(asList("id-1")));
            assertThat(thrown.getMessage(), containsString("Failed to fetch sessions from court scheduler"));
        }

        @Test
        void onNon200Response_shouldThrowCourtSchedulerUnavailableException() {
            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = stubClientWithErrorStatus(503);

            final CourtSchedulerUnavailableException thrown = assertThrows(CourtSchedulerUnavailableException.class,
                    () -> courtSchedulerService.fetchWeekCommencingSessionIds(asList("id-1")));
            assertThat(thrown.getMessage(), containsString("Failed to fetch sessions from court scheduler"));
        }

        @Test
        void withMissingCourtSchedulesKey_shouldReturnEmptyList() throws IOException {
            final String responseJson = "{}";

            when(systemUserProvider.getContextSystemUserId()).thenReturn(of(USER_ID));
            courtSchedulerService.httpClient = stubClient(responseJson);

            final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(asList("some-id"));

            assertTrue(result.isEmpty());
        }
    }
}
