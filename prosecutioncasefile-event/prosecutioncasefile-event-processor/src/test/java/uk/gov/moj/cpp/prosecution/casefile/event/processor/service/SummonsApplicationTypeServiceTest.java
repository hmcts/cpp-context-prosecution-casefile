package uk.gov.moj.cpp.prosecution.casefile.event.processor.service;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.UUID.fromString;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;

import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.core.courts.LinkType;
import uk.gov.justice.services.common.util.Clock;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SummonsApplicationTypeServiceTest {

    private static final String MC80804 = "MC80804";
    private static final UUID OLD_MC80804_ID = fromString("bfa61811-b917-3bce-9cc1-7ea8e554bd3b");
    private static final UUID NEW_MC80804_ID = fromString("6c1c2e9e-4f43-4a5f-9a8e-3c0a1d2b7e41");
    private static final UUID OTHER_FIRST_HEARING_ID = fromString("cb05a560-48f9-415d-b230-55b78f8cb4a8");

    @Mock
    private ReferenceDataQueryService referenceDataQueryService;

    @Mock
    private Clock clock;

    @InjectMocks
    private SummonsApplicationTypeService service;

    @BeforeEach
    void setUp() {
        given(clock.now()).willReturn(ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, ZoneOffset.UTC));
    }

    @Test
    void shouldReturnTheMc80804WithTheLatestValidFromWhenSeveralVersionsExist() {
        final CourtApplicationType older = type(OLD_MC80804_ID, MC80804, "2019-04-01", null);
        final CourtApplicationType newer = type(NEW_MC80804_ID, MC80804, "2024-01-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(older, newer));

        assertThat(service.getLatestSummonsApplicationType(), is(newer));
    }

    @Test
    void shouldIgnoreOtherApplicationTypesEvenWhenTheyComeFirst() {
        final CourtApplicationType otherFirstHearing = type(OTHER_FIRST_HEARING_ID, "CJ06463", "2025-06-01", null);
        final CourtApplicationType mc80804 = type(OLD_MC80804_ID, MC80804, "2019-04-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(otherFirstHearing, mc80804));

        assertThat(service.getLatestSummonsApplicationType(), is(mc80804));
    }

    @Test
    void shouldIgnoreVersionsThatAreNotYetValid() {
        final CourtApplicationType current = type(OLD_MC80804_ID, MC80804, "2019-04-01", null);
        final CourtApplicationType future = type(NEW_MC80804_ID, MC80804, "2027-01-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(future, current));

        assertThat(service.getLatestSummonsApplicationType(), is(current));
    }

    @Test
    void shouldIgnoreVersionsThatHaveExpired() {
        final CourtApplicationType expired = type(NEW_MC80804_ID, MC80804, "2024-01-01", "2025-12-31");
        final CourtApplicationType current = type(OLD_MC80804_ID, MC80804, "2019-04-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(expired, current));

        assertThat(service.getLatestSummonsApplicationType(), is(current));
    }

    @Test
    void shouldTreatTodayAsWithinTheValidityPeriod() {
        final CourtApplicationType validFromToday = type(NEW_MC80804_ID, MC80804, "2026-12-16", "2026-12-16");
        final CourtApplicationType older = type(OLD_MC80804_ID, MC80804, "2019-04-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(older, validFromToday));

        assertThat(service.getLatestSummonsApplicationType(), is(validFromToday));
    }

    @Test
    void shouldRankAMissingValidFromLowest() {
        final CourtApplicationType undated = type(NEW_MC80804_ID, MC80804, null, null);
        final CourtApplicationType dated = type(OLD_MC80804_ID, MC80804, "2019-04-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(dated, undated));

        assertThat(service.getLatestSummonsApplicationType(), is(dated));
    }

    @Test
    void shouldBreakTiesOnValidFromByIdSoTheResultIsDeterministic() {
        final CourtApplicationType first = type(NEW_MC80804_ID, MC80804, "2024-01-01", null);
        final CourtApplicationType second = type(OLD_MC80804_ID, MC80804, "2024-01-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(first, second));
        final CourtApplicationType resultInOneOrder = service.getLatestSummonsApplicationType();

        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(second, first));
        final CourtApplicationType resultInOtherOrder = service.getLatestSummonsApplicationType();

        assertThat(resultInOneOrder, is(second));
        assertThat(resultInOtherOrder, is(second));
    }

    @Test
    void shouldMatchTheCodeIgnoringCaseAndSurroundingWhitespace() {
        final CourtApplicationType mc80804 = type(OLD_MC80804_ID, " mc80804 ", "2019-04-01", null);
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(asList(mc80804));

        assertThat(service.getLatestSummonsApplicationType(), is(mc80804));
    }

    @Test
    void shouldThrowWhenNoMc80804IsAvailable() {
        given(referenceDataQueryService.retrieveApplicationTypes())
                .willReturn(asList(type(OTHER_FIRST_HEARING_ID, "CJ06463", "2019-04-01", null)));

        assertThrows(IllegalStateException.class, () -> service.getLatestSummonsApplicationType());
    }

    @Test
    void shouldThrowWhenReferenceDataReturnsNoApplicationTypes() {
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(emptyList());

        assertThrows(IllegalStateException.class, () -> service.getLatestSummonsApplicationType());
    }

    @Test
    void shouldThrowWhenReferenceDataReturnsNull() {
        given(referenceDataQueryService.retrieveApplicationTypes()).willReturn(null);

        assertThrows(IllegalStateException.class, () -> service.getLatestSummonsApplicationType());
    }

    private static CourtApplicationType type(final UUID id, final String code, final String validFrom, final String validTo) {
        return CourtApplicationType.courtApplicationType()
                .withId(id)
                .withCode(code)
                .withLinkType(LinkType.FIRST_HEARING)
                .withValidFrom(validFrom)
                .withValidTo(validTo)
                .build();
    }
}
