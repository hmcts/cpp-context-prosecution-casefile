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

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.json.Json;
import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonReader;

import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;

/**
 * Fetches court schedule session IDs from the Court Scheduler service using raw Apache HttpClient.
 *
 * <p>The CPP {@code rest-client-generator-plugin} requires a base URI with exactly eight path
 * segments, but the court scheduler base URI has only six. Additionally, the {@code /sessions}
 * endpoint used here is not declared in the published court scheduler RAML. Both constraints
 * make the framework's {@code Requester} pattern inapplicable. This implementation follows the
 * same pattern established by {@code HearingSlotsService} in {@code cpp-context-listing}.
 */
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
    SystemUserProvider systemUserProvider;

    @Inject
    @Value(key = "courtscheduler.base.url", defaultValue = "http://localhost:8080/listingcourtscheduler-api/rest/courtscheduler")
    protected String baseUri;

    public List<String> fetchWeekCommencingSessionIds(final List<String> scheduleIds) {
        final UUID userId = systemUserProvider.getContextSystemUserId()
                .orElseThrow(() -> new IllegalStateException("Context system user ID not available"));

        try {
            final URIBuilder uriBuilder = new URIBuilder(baseUri + SESSIONS_PATH);
            uriBuilder.addParameter(IDS_QUERY_PARAM, join(",", scheduleIds));

            final HttpGet request = new HttpGet(uriBuilder.build());
            request.addHeader(ACCEPT_HEADER, ACCEPT_VALUE);
            request.addHeader(CPP_ACTION, CPP_ACTION_VALUE);
            request.addHeader(CJSCPPUID, userId.toString());

            try (CloseableHttpResponse response = execute(request)) {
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

    private static CloseableHttpResponse execute(final HttpGet request) throws IOException {
        return HttpClientBuilder.create().build().execute(request);
    }

    private List<String> parseWeekCommencingIds(final String body, final int requestedCount) {
        final JsonObject root;
        try (final JsonReader reader = Json.createReader(new StringReader(body))) {
            root = reader.readObject();
        }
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
