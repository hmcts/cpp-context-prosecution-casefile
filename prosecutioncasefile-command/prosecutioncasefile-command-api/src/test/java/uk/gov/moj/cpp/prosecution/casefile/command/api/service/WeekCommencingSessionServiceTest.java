package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import uk.gov.justice.services.common.converter.ObjectToJsonObjectConverter;

import java.util.List;

import javax.json.Json;
import javax.json.JsonObject;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WeekCommencingSessionServiceTest {

    private static final String WEEK_COMMENCING_ID = "ccb4af70-e150-479a-954c-1c6ae98d0a34";
    private static final String ORDINARY_ID = "5b0d3a2e-8f61-4c7b-9e14-2a6f0c9d7e31";

    @Mock
    private CourtSchedulerService courtSchedulerService;

    @Mock
    private ObjectToJsonObjectConverter objectToJsonObjectConverter;

    @InjectMocks
    private WeekCommencingSessionService weekCommencingSessionService;

    @Nested
    class GetWeekCommencingSessionIds {

        @Test
        void withNullList_shouldReturnEmptyListWithoutCallingScheduler() {
            final List<String> result = weekCommencingSessionService.getWeekCommencingSessionIds(null);

            assertTrue(result.isEmpty());
            verify(courtSchedulerService, never()).getCourtSchedulesById(null);
        }

        @Test
        void withEmptyList_shouldReturnEmptyListWithoutCallingScheduler() {
            final List<String> result = weekCommencingSessionService.getWeekCommencingSessionIds(emptyList());

            assertTrue(result.isEmpty());
            verify(courtSchedulerService, never()).getCourtSchedulesById(emptyList());
        }

        @Test
        void withIds_whenSchedulerReturnsWeekCommencingSchedule_shouldReturnItsId() {
            final List<String> ids = singletonList(WEEK_COMMENCING_ID);
            final JsonObject json = schedulesJson(WEEK_COMMENCING_ID, true);
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.ok(json).build());
            when(objectToJsonObjectConverter.convert(json)).thenReturn(json);

            assertThat(weekCommencingSessionService.getWeekCommencingSessionIds(ids), is(singletonList(WEEK_COMMENCING_ID)));
        }

        @Test
        void withIds_whenSchedulerReturnsNonWeekCommencingSchedule_shouldReturnEmptyList() {
            final List<String> ids = singletonList(ORDINARY_ID);
            final JsonObject json = schedulesJson(ORDINARY_ID, false);
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.ok(json).build());
            when(objectToJsonObjectConverter.convert(json)).thenReturn(json);

            assertTrue(weekCommencingSessionService.getWeekCommencingSessionIds(ids).isEmpty());
        }

        @Test
        void withIds_whenSchedulerReturnsScheduleWithNoWeekCommencingFlag_shouldReturnEmptyList() {
            final List<String> ids = singletonList(ORDINARY_ID);
            final JsonObject json = Json.createObjectBuilder()
                    .add("courtSchedules", Json.createArrayBuilder()
                            .add(Json.createObjectBuilder().add("courtScheduleId", ORDINARY_ID)))
                    .build();
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.ok(json).build());
            when(objectToJsonObjectConverter.convert(json)).thenReturn(json);

            assertTrue(weekCommencingSessionService.getWeekCommencingSessionIds(ids).isEmpty());
        }

        @Test
        void withIds_whenSchedulerReturnsMixedSchedules_shouldReturnOnlyWeekCommencingIds() {
            final List<String> ids = asList(ORDINARY_ID, WEEK_COMMENCING_ID);
            final JsonObject json = Json.createObjectBuilder()
                    .add("courtSchedules", Json.createArrayBuilder()
                            .add(Json.createObjectBuilder().add("courtScheduleId", ORDINARY_ID).add("isWeekCommencing", false))
                            .add(Json.createObjectBuilder().add("courtScheduleId", WEEK_COMMENCING_ID).add("isWeekCommencing", true)))
                    .build();
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.ok(json).build());
            when(objectToJsonObjectConverter.convert(json)).thenReturn(json);

            assertThat(weekCommencingSessionService.getWeekCommencingSessionIds(ids), contains(WEEK_COMMENCING_ID));
        }

        @Test
        void withIds_whenSchedulerReturnsEmptySchedules_shouldReturnEmptyList() {
            final List<String> ids = singletonList(WEEK_COMMENCING_ID);
            final JsonObject json = Json.createObjectBuilder()
                    .add("courtSchedules", Json.createArrayBuilder())
                    .build();
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.ok(json).build());
            when(objectToJsonObjectConverter.convert(json)).thenReturn(json);

            assertTrue(weekCommencingSessionService.getWeekCommencingSessionIds(ids).isEmpty());
        }

        @Test
        void withIds_whenResponseHasNoCourtSchedulesKey_shouldReturnEmptyList() {
            final List<String> ids = singletonList(WEEK_COMMENCING_ID);
            final JsonObject json = Json.createObjectBuilder().build();
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.ok(json).build());
            when(objectToJsonObjectConverter.convert(json)).thenReturn(json);

            assertTrue(weekCommencingSessionService.getWeekCommencingSessionIds(ids).isEmpty());
        }

        @Test
        void withIds_whenSchedulerReturnsErrorResponse_shouldThrowCourtSchedulerUnavailableException() {
            final List<String> ids = singletonList(WEEK_COMMENCING_ID);
            when(courtSchedulerService.getCourtSchedulesById(ids)).thenReturn(Response.serverError().build());

            final CourtSchedulerUnavailableException exception = assertThrows(CourtSchedulerUnavailableException.class,
                    () -> weekCommencingSessionService.getWeekCommencingSessionIds(ids));

            assertThat(exception.getMessage(), is("Failed to fetch sessions from court scheduler"));
        }
    }

    private static JsonObject schedulesJson(final String courtScheduleId, final boolean weekCommencing) {
        return Json.createObjectBuilder()
                .add("courtSchedules", Json.createArrayBuilder()
                        .add(Json.createObjectBuilder()
                                .add("courtScheduleId", courtScheduleId)
                                .add("isWeekCommencing", weekCommencing)))
                .build();
    }
}
