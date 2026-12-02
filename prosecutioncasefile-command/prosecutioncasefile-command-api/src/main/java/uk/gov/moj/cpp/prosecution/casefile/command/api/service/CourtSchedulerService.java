package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.lang.String.join;
import static javax.ws.rs.core.HttpHeaders.ACCEPT;

import uk.gov.justice.services.common.configuration.Value;
import uk.gov.justice.services.common.converter.StringToJsonObjectConverter;
import uk.gov.justice.services.core.dispatcher.SystemUserProvider;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.ws.rs.core.Response;

import org.apache.http.HttpStatus;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.utils.URIBuilder;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.util.EntityUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fetches court schedule data from the Court Scheduler service using raw Apache HttpClient.
 *
 * <p>The CPP {@code rest-client-generator-plugin} requires a base URI with exactly eight path
 * segments, but the court scheduler base URI has only six. This constraint makes the framework's
 * {@code Requester} pattern inapplicable. This implementation follows the same pattern established
 * by {@code CourtScheduleService} in {@code cpp-context-progression}.
 */
@ApplicationScoped
public class CourtSchedulerService {

    private static final Logger LOGGER = LoggerFactory.getLogger(CourtSchedulerService.class);

    private static final String ACCEPT_VALUE = "application/vnd.courtscheduler.search.court-schedules-by-id+json";
    private static final String CPP_ACTION = "CPP-ACTION";
    private static final String CPP_ACTION_VALUE = "courtscheduler.search.court-schedules-by-id";
    private static final String CJSCPPUID = "CJSCPPUID";
    private static final String SESSIONS_PATH = "/sessions";
    private static final String IDS_QUERY_PARAM = "ids";

    @Inject
    SystemUserProvider systemUserProvider;

    @Inject
    StringToJsonObjectConverter stringToJsonObjectConverter;

    @Inject
    @Value(key = "courtscheduler.base.url", defaultValue = "http://localhost:8080/listingcourtscheduler-api/rest/courtscheduler")
    protected String baseUri;

    @Inject
    @Value(key = "courtscheduler.timeout.connect.ms", defaultValue = "5000")
    protected String connectTimeoutMs;

    @Inject
    @Value(key = "courtscheduler.timeout.ms", defaultValue = "10000")
    protected String socketTimeoutMs;

    public Response getCourtSchedulesById(final List<String> scheduleIds) {
        LOGGER.info("Retrieving court schedules by id '{}'", scheduleIds);

        try (CloseableHttpClient httpClient = HttpClientBuilder.create()
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(Integer.parseInt(connectTimeoutMs))
                        .setConnectionRequestTimeout(Integer.parseInt(connectTimeoutMs))
                        .setSocketTimeout(Integer.parseInt(socketTimeoutMs))
                        .build())
                .build()) {
            final URIBuilder uriBuilder = new URIBuilder(baseUri + SESSIONS_PATH)
                    .addParameter(IDS_QUERY_PARAM, join(",", scheduleIds));
            final HttpGet request = new HttpGet(uriBuilder.build());
            request.addHeader(ACCEPT, ACCEPT_VALUE);
            request.addHeader(CPP_ACTION, CPP_ACTION_VALUE);
            request.addHeader(CJSCPPUID, getUserId().toString());

            try (CloseableHttpResponse httpResponse = httpClient.execute(request)) {
                final String body = httpResponse.getEntity() == null ? "" : EntityUtils.toString(httpResponse.getEntity());

                if (httpResponse.getStatusLine().getStatusCode() == Response.Status.OK.getStatusCode()) {
                    return Response.status(HttpStatus.SC_OK)
                            .entity(stringToJsonObjectConverter.convert(body))
                            .build();
                }
                LOGGER.error("Retrieve court schedules by id failed with status code: {}",
                        httpResponse.getStatusLine().getStatusCode());
                return Response.status(HttpStatus.SC_INTERNAL_SERVER_ERROR).entity(body).build();
            }
        } catch (final URISyntaxException | IOException ex) {
            LOGGER.error("Exception thrown on trying to retrieve court schedules by id", ex);
            return Response.status(HttpStatus.SC_INTERNAL_SERVER_ERROR).entity(ex.getMessage()).build();
        }
    }

    private UUID getUserId() {
        return systemUserProvider.getContextSystemUserId()
                .orElseThrow(() -> new IllegalStateException("Context system user ID not available"));
    }
}
