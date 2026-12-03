package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.util.Collections.singletonList;
import static java.util.Optional.of;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.core.dispatcher.SystemUserProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import javax.json.Json;
import javax.json.JsonObject;
import javax.ws.rs.core.Response;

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
    private static final String BODY = "{\"courtSchedules\":[{\"courtScheduleId\":\"id-1\",\"isWeekCommencing\":true}]}";

    @Mock
    private SystemUserProvider systemUserProvider;
    @Mock
    private StringToJsonObjectConverter stringToJsonObjectConverter;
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
        courtSchedulerService.connectTimeoutMs = "5000";
        courtSchedulerService.socketTimeoutMs = "10000";
        when(systemUserProvider.getContextSystemUserId()).thenReturn(of(SYSTEM_USER_ID));
    }

    @Nested
    class GetCourtSchedulesById {

        @Test
        void with200Status_shouldReturnOkResponseWithJsonObjectEntity() throws Exception {
            final JsonObject expectedJson = Json.createObjectBuilder()
                    .add("courtSchedules", Json.createArrayBuilder().build())
                    .build();

            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.setDefaultRequestConfig(any())).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(200);
                when(httpResponse.getEntity()).thenReturn(new StringEntity(BODY, StandardCharsets.UTF_8));
                when(stringToJsonObjectConverter.convert(eq(BODY))).thenReturn(expectedJson);

                final Response result = courtSchedulerService.getCourtSchedulesById(singletonList("id-1"));

                assertThat(result.getStatus(), is(200));
                assertThat(result.getEntity(), is(expectedJson));
                verify(httpClientBuilder).setDefaultRequestConfig(argThat(c ->
                        c.getConnectTimeout() == 5000
                        && c.getConnectionRequestTimeout() == 5000
                        && c.getSocketTimeout() == 10000));
                verify(httpClient).close();
                verify(httpResponse).close();
            }
        }

        @Test
        void withNon200Status_shouldReturnInternalServerErrorResponse() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.setDefaultRequestConfig(any())).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenReturn(httpResponse);
                when(httpResponse.getStatusLine()).thenReturn(statusLine);
                when(statusLine.getStatusCode()).thenReturn(503);
                when(httpResponse.getEntity()).thenReturn(new StringEntity("", StandardCharsets.UTF_8));

                final Response result = courtSchedulerService.getCourtSchedulesById(singletonList("id-1"));

                assertThat(result.getStatus(), is(500));
                verify(httpClient).close();
                verify(httpResponse).close();
            }
        }

        @Test
        void withIoException_shouldReturnInternalServerErrorResponse() throws Exception {
            try (MockedStatic<HttpClientBuilder> mockedStatic = Mockito.mockStatic(HttpClientBuilder.class)) {
                mockedStatic.when(HttpClientBuilder::create).thenReturn(httpClientBuilder);
                when(httpClientBuilder.setDefaultRequestConfig(any())).thenReturn(httpClientBuilder);
                when(httpClientBuilder.build()).thenReturn(httpClient);
                when(httpClient.execute(any(HttpGet.class))).thenThrow(new IOException("connection refused"));

                final Response result = courtSchedulerService.getCourtSchedulesById(singletonList("id-1"));

                assertThat(result.getStatus(), is(500));
                verify(httpClient).close();
            }
        }
    }
}
