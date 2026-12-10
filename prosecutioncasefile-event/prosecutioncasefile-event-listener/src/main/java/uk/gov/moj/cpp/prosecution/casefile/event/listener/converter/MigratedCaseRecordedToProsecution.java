package uk.gov.moj.cpp.prosecution.casefile.event.listener.converter;

import static java.util.Objects.isNull;
import static uk.gov.moj.cpp.prosecution.casefile.domain.MigratedCaseMapper.toCaseDetails;
import static uk.gov.moj.cpp.prosecution.casefile.domain.MigratedCaseMapper.toDefendants;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecution.prosecution;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecutor.prosecutor;

import uk.gov.justice.services.common.converter.Converter;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecution;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.MigratedCaseRecorded;

/**
 * Builds the prosecution of a case migrated from another system (e.g. Libra), so it is
 * projected to the viewstore the same way as a case received by this context.
 */
public class MigratedCaseRecordedToProsecution implements Converter<MigratedCaseRecorded, Prosecution> {

    @Override
    public Prosecution convert(final MigratedCaseRecorded migratedCaseRecorded) {
        return prosecution()
                .withCaseDetails(caseDetails(migratedCaseRecorded))
                .withDefendants(toDefendants(migratedCaseRecorded))
                .build();
    }

    // a case recorded before the event carried a prosecutor still gets a row, with no prosecutor details
    private CaseDetails caseDetails(final MigratedCaseRecorded migratedCaseRecorded) {
        final CaseDetails caseDetails = toCaseDetails(migratedCaseRecorded);
        if (isNull(caseDetails.getProsecutor())) {
            return CaseDetails.caseDetails()
                    .withValuesFrom(caseDetails)
                    .withProsecutor(prosecutor().build())
                    .build();
        }
        return caseDetails;
    }
}
