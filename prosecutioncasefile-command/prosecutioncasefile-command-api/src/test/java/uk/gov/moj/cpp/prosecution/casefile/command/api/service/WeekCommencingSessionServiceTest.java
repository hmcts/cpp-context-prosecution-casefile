package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WeekCommencingSessionServiceTest {

    @Mock
    private CourtSchedulerService courtSchedulerService;

    @InjectMocks
    private WeekCommencingSessionService weekCommencingSessionService;

    @Nested
    class GetWeekCommencingSessionIds {

        @Test
        void withNullList_shouldReturnEmptyListWithoutCallingScheduler() {
            final List<String> result = weekCommencingSessionService.getWeekCommencingSessionIds(null);

            assertTrue(result.isEmpty());
            verifyNoInteractions(courtSchedulerService);
        }

        @Test
        void withEmptyList_shouldReturnEmptyListWithoutCallingScheduler() {
            final List<String> result = weekCommencingSessionService.getWeekCommencingSessionIds(emptyList());

            assertTrue(result.isEmpty());
            verifyNoInteractions(courtSchedulerService);
        }

        @Test
        void withIds_shouldDelegateToCourtSchedulerService() {
            final List<String> ids = asList("id-1", "id-2");
            when(courtSchedulerService.fetchWeekCommencingSessionIds(ids)).thenReturn(singletonList("id-1"));

            final List<String> result = weekCommencingSessionService.getWeekCommencingSessionIds(ids);

            assertThat(result, contains("id-1"));
            verify(courtSchedulerService).fetchWeekCommencingSessionIds(ids);
        }

        @Test
        void withIds_whenSchedulerReturnsEmpty_shouldReturnEmptyList() {
            final List<String> ids = singletonList("non-wc-id");
            when(courtSchedulerService.fetchWeekCommencingSessionIds(ids)).thenReturn(emptyList());

            final List<String> result = weekCommencingSessionService.getWeekCommencingSessionIds(ids);

            assertTrue(result.isEmpty());
        }
    }
}
