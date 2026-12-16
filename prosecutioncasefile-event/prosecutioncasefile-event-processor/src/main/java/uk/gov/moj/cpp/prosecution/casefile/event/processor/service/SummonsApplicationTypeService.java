package uk.gov.moj.cpp.prosecution.casefile.event.processor.service;

import static java.util.Comparator.comparing;
import static java.util.Comparator.naturalOrder;
import static java.util.Comparator.nullsFirst;
import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;
import static java.util.Optional.ofNullable;

import uk.gov.justice.core.courts.CourtApplicationType;
import uk.gov.justice.services.common.util.Clock;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import javax.inject.Inject;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves the court application type used for summons applications that are parked for approval
 * (single and bulk). Reference data can hold several versions of the type, so the version that is
 * valid today and has the latest {@code validFrom} is used.
 */
public class SummonsApplicationTypeService {

    public static final String SUMMONS_APPLICATION_TYPE_CODE = "MC80804";

    private static final Logger LOGGER = LoggerFactory.getLogger(SummonsApplicationTypeService.class);

    private static final Comparator<CourtApplicationType> BY_VALID_FROM_THEN_ID =
            comparing(SummonsApplicationTypeService::validFrom, nullsFirst(naturalOrder()))
                    .thenComparing(type -> ofNullable(type.getId()).map(Object::toString).orElse(""));

    @Inject
    private ReferenceDataQueryService referenceDataQueryService;

    @Inject
    private Clock clock;

    public CourtApplicationType getLatestSummonsApplicationType() {
        final LocalDate today = clock.now().toLocalDate();
        final List<CourtApplicationType> applicationTypes = referenceDataQueryService.retrieveApplicationTypes();

        return ofNullable(applicationTypes).stream()
                .flatMap(Collection::stream)
                .filter(type -> nonNull(type) && isSummonsApplicationType(type))
                .filter(type -> isValidOn(type, today))
                .max(BY_VALID_FROM_THEN_ID)
                .orElseThrow(() -> {
                    LOGGER.error("Reference data returned no {} application type valid on {}", SUMMONS_APPLICATION_TYPE_CODE, today);
                    return new IllegalStateException(SUMMONS_APPLICATION_TYPE_CODE + " application type cannot be null");
                });
    }

    private static boolean isSummonsApplicationType(final CourtApplicationType type) {
        return SUMMONS_APPLICATION_TYPE_CODE.equalsIgnoreCase(StringUtils.trim(type.getCode()));
    }

    private static boolean isValidOn(final CourtApplicationType type, final LocalDate date) {
        final LocalDate validFrom = validFrom(type);
        final LocalDate validTo = toDate(type.getValidTo());
        return (isNull(validFrom) || !validFrom.isAfter(date)) && (isNull(validTo) || !validTo.isBefore(date));
    }

    private static LocalDate validFrom(final CourtApplicationType type) {
        return toDate(type.getValidFrom());
    }

    private static LocalDate toDate(final String isoDate) {
        return StringUtils.isBlank(isoDate) ? null : LocalDate.parse(isoDate.trim());
    }
}
