package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static org.slf4j.LoggerFactory.getLogger;

import java.util.Collections;
import java.util.List;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;

import org.slf4j.Logger;

@ApplicationScoped
public class WeekCommencingSessionService {

    private static final Logger LOGGER = getLogger(WeekCommencingSessionService.class);

    @Inject
    private CourtSchedulerService courtSchedulerService;

    public List<String> getWeekCommencingSessionIds(final List<String> scheduleIds) {
        if (scheduleIds == null || scheduleIds.isEmpty()) {
            return Collections.emptyList();
        }
        final List<String> weekCommencingIds = courtSchedulerService.fetchWeekCommencingSessionIds(scheduleIds);
        if (weekCommencingIds.size() < scheduleIds.size()) {
            LOGGER.warn("Court scheduler returned {} week-commencing id(s) for {} requested id(s)",
                    weekCommencingIds.size(), scheduleIds.size());
        }
        return weekCommencingIds;
    }
}
