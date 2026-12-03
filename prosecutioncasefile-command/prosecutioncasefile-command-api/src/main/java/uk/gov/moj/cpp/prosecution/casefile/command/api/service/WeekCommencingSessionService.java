package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;

import java.util.Collections;
import java.util.List;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.json.JsonObject;
import javax.ws.rs.core.Response;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ApplicationScoped
public class WeekCommencingSessionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(WeekCommencingSessionService.class);
    private static final String COURT_SCHEDULES = "courtSchedules";
    private static final String COURT_SCHEDULE_ID = "courtScheduleId";
    private static final String IS_WEEK_COMMENCING = "isWeekCommencing";

    @Inject
    private CourtSchedulerService courtSchedulerService;

    @Inject
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    public List<String> getWeekCommencingSessionIds(final List<String> scheduleIds) {
        if (scheduleIds == null || scheduleIds.isEmpty()) {
            return Collections.emptyList();
        }

        final List<JsonObject> courtSchedules = getCourtSchedulesByIds(scheduleIds);
        if (courtSchedules.size() < scheduleIds.stream().distinct().count()) {
            LOGGER.warn("Court scheduler returned {} schedule(s) for {} requested id(s)", courtSchedules.size(), scheduleIds.size());
        }

        return courtSchedules.stream()
                .filter(schedule -> schedule.getBoolean(IS_WEEK_COMMENCING, false))
                .map(schedule -> schedule.getString(COURT_SCHEDULE_ID))
                .toList();
    }

    private List<JsonObject> getCourtSchedulesByIds(final List<String> scheduleIds) {
        final Response response = courtSchedulerService.getCourtSchedulesById(scheduleIds);
        if (response.getStatus() != Response.Status.OK.getStatusCode()) {
            throw new CourtSchedulerUnavailableException("Failed to fetch sessions from court scheduler");
        }

        final JsonObject responseJson = objectToJsonObjectConverter.convert(response.getEntity());
        if (!responseJson.containsKey(COURT_SCHEDULES) || responseJson.isNull(COURT_SCHEDULES)) {
            LOGGER.warn("Court scheduler response missing '{}' array for {} requested id(s)", COURT_SCHEDULES, scheduleIds.size());
            return List.of();
        }
        return responseJson.getJsonArray(COURT_SCHEDULES).getValuesAs(JsonObject.class);
    }
}
