package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.lang.String.join;
import static org.slf4j.LoggerFactory.getLogger;

import uk.gov.justice.services.common.configuration.Value;
import uk.gov.justice.services.core.dispatcher.SystemUserProvider;

import java.io.IOException;
import java.io.StringReader;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.json.Json;
import javax.json.JsonArray;
import javax.json.JsonObject;

import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;

@ApplicationScoped
public class CourtSchedulerService {

    private static final Logger LOGGER = getLogger(CourtSchedulerService.class);

    private static final String ACCEPT_HEADER = "Accept";
    private static final String ACCEPT_VALUE = "application/vnd.courtscheduler.search.court-schedules-by-id+json";
    private static final String CPP_ACTION = "CPP-ACTION";
    private static final String CPP_ACTION_VALUE = "courtscheduler.search.court-schedules-by-id";
    private static final String CJSCPPUID = "CJSCPPUID";
    private static final String SESSIONS_PATH = "/sessions";
    private static final String IDS_QUERY_PARAM = "ids";
    private static final String COURT_SCHEDULES = "courtSchedules";
    private static final String IS_WEEK_COMMENCING = "isWeekCommencing";
    private static final String ID = "id";
    private static final int HTTP_OK = 200;

    @Inject
    private SystemUserProvider systemUserProvider;

    @Inject
    @Value(key = "courtscheduler.base.url", defaultValue = "http://localhost:8080/listingcourtscheduler-api/rest/courtscheduler")
    String baseUrl;

    @Inject
    @Value(key = "courtscheduler.timeout.connect.ms", defaultValue = "5000")
    String connectTimeoutMs;

    @Inject
    @Value(key = "courtscheduler.timeout.socket.ms", defaultValue = "10000")
    String socketTimeoutMs;

    CloseableHttpClient httpClient;

    @PostConstruct
    void init() {
        final RequestConfig requestConfig = RequestConfig.custom()
                .setConnectTimeout(Integer.parseInt(connectTimeoutMs))
                .setSocketTimeout(Integer.parseInt(socketTimeoutMs))
                .build();
        httpClient = HttpClients.custom().setDefaultRequestConfig(requestConfig).build();
    }

    @PreDestroy
    void close() {
        if (httpClient != null) {
            try {
                httpClient.close();
            } catch (final IOException e) {
                LOGGER.warn("Failed to close HTTP client", e);
            }
        }
    }

    public List<String> fetchWeekCommencingSessionIds(final List<String> scheduleIds) {
        final UUID userId = systemUserProvider.getContextSystemUserId()
                .orElseThrow(() -> new IllegalStateException("Context system user ID not available"));

        try {
            final URIBuilder uriBuilder = new URIBuilder(baseUrl + SESSIONS_PATH);
            uriBuilder.addParameter(IDS_QUERY_PARAM, join(",", scheduleIds));

            final HttpGet request = new HttpGet(uriBuilder.build());
            request.addHeader(ACCEPT_HEADER, ACCEPT_VALUE);
            request.addHeader(CPP_ACTION, CPP_ACTION_VALUE);
            request.addHeader(CJSCPPUID, userId.toString());

            try (CloseableHttpResponse response = httpClient.execute(request)) {
                final int statusCode = response.getStatusLine().getStatusCode();
                if (statusCode != HTTP_OK) {
                    LOGGER.error("Unexpected status {} from court scheduler for ids: {}", statusCode, scheduleIds);
                    throw new CourtSchedulerUnavailableException("Failed to fetch sessions from court scheduler, status: " + statusCode);
                }
                return parseWeekCommencingIds(EntityUtils.toString(response.getEntity()), scheduleIds.size());
            }
        } catch (final IOException | URISyntaxException e) {
            LOGGER.error("Failed to fetch sessions from court scheduler for ids: {}", scheduleIds, e);
            throw new CourtSchedulerUnavailableException("Failed to fetch sessions from court scheduler", e);
        }
    }

    private List<String> parseWeekCommencingIds(final String body, final int requestedCount) {
        final JsonObject root = Json.createReader(new StringReader(body)).readObject();
        final JsonArray schedules = root.getJsonArray(COURT_SCHEDULES);
        if (schedules == null) {
            LOGGER.warn("Court scheduler response missing '{}' array for {} requested id(s)", COURT_SCHEDULES, requestedCount);
            return new ArrayList<>();
        }
        if (schedules.size() < requestedCount) {
            LOGGER.warn("Court scheduler returned {} schedule(s) for {} requested id(s)", schedules.size(), requestedCount);
        }
        final List<String> ids = new ArrayList<>();
        for (int i = 0; i < schedules.size(); i++) {
            final JsonObject schedule = schedules.getJsonObject(i);
            if (schedule.getBoolean(IS_WEEK_COMMENCING, false)) {
                ids.add(schedule.getString(ID));
            }
        }
        return ids;
    }
}
