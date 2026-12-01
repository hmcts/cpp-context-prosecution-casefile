package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.util.Arrays.asList;
import static java.util.Collections.singletonList;
import static java.util.Optional.of;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.core.dispatcher.SystemUserProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.apache.http.StatusLine;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CourtSchedulerServiceTest {

    private static final String BASE_URI = "http://localhost:8080/listingcourtscheduler-api/rest/courtscheduler";
    private static final UUID SYSTEM_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Mock
    private SystemUserProvider systemUserProvider;
    @Mock
    private HttpClientBuilder httpClientBuilder;
    @Mock
    private CloseableHttpClient httpClient;
    @Mock
    private CloseableHttpResponse httpResponse;
    @Mock
    private StatusLine statusLine;

    @InjectMocks
    private CourtSchedulerService courtSchedulerService;

    @BeforeEach
    void setUp() {
        courtSchedulerService.baseUri = BASE_URI;
        when(systemUserProvider.getContextSystemUserId()).thenReturn(of(SYSTEM_USER_ID));
    }

    private String schedulesJson(final String id, final boolean weekCommencing) {
        return "{\"courtSchedules\":[{\"id\":\"" + id + "\",\"isWeekCommencing\":" + weekCommencing + "}]}";
    }

    @Nested
    class FetchWeekCommencingSessionIds {

        @Test
        void withWeekCommencingTrue_shouldReturnScheduleId() throws Exception {
            final String scheduleId = "schedule-id-1";

            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(200);
                when(httpResponse.getEntity()).thenReturn(new StringEntity(schedulesJson(scheduleId, true), StandardCharsets.UTF_8));

                final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(singletonList(scheduleId));

                assertThat(result, contains(scheduleId));
                verify(httpResponse).close();
            }
        }

        @Test
        void withWeekCommencingFalse_shouldReturnEmptyList() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(200);
                when(httpResponse.getEntity()).thenReturn(new StringEntity(schedulesJson("schedule-id-1", false), StandardCharsets.UTF_8));

                final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(singletonList("schedule-id-1"));

                assertTrue(result.isEmpty());
                verify(httpResponse).close();
            }
        }

        @Test
        void withMultipleSchedules_shouldReturnOnlyWeekCommencingIds() throws Exception {
            final String id1 = "schedule-id-1";
            final String id2 = "schedule-id-2";
            final String body = "{\"courtSchedules\":["
                    + "{\"id\":\"" + id1 + "\",\"isWeekCommencing\":true},"
                    + "{\"id\":\"" + id2 + "\",\"isWeekCommencing\":false}]}";

            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(200);
                when(httpResponse.getEntity()).thenReturn(new StringEntity(body, StandardCharsets.UTF_8));

                final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(asList(id1, id2));

                assertThat(result, contains(id1));
                verify(httpResponse).close();
            }
        }

        @Test
        void withEmptyCourtSchedules_shouldReturnEmptyList() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(200);
                when(httpResponse.getEntity()).thenReturn(new StringEntity("{\"courtSchedules\":[]}", StandardCharsets.UTF_8));

                final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(singletonList("some-id"));

                assertTrue(result.isEmpty());
                verify(httpResponse).close();
            }
        }

        @Test
        void withMissingCourtSchedulesKey_shouldReturnEmptyList() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(200);
                when(httpResponse.getEntity()).thenReturn(new StringEntity("{}", StandardCharsets.UTF_8));

                final List<String> result = courtSchedulerService.fetchWeekCommencingSessionIds(singletonList("some-id"));

                assertTrue(result.isEmpty());
                verify(httpResponse).close();
            }
        }

        @Test
        void withNon200Status_shouldThrowCourtSchedulerUnavailableException() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(503);

                assertThrows(CourtSchedulerUnavailableException.class,
                        () -> courtSchedulerService.fetchWeekCommencingSessionIds(singletonList("id-1")));
                verify(httpResponse).close();
            }
        }

        @Test
        void withIoException_shouldThrowCourtSchedulerUnavailableException() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenThrow(new IOException("connection refused"));

                assertThrows(CourtSchedulerUnavailableException.class,
                        () -> courtSchedulerService.fetchWeekCommencingSessionIds(singletonList("id-1")));
            }
        }
    }
}
