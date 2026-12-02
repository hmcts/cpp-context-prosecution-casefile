package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.nio.charset.StandardCharsets.UTF_8;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_API;
import static uk.gov.justice.services.messaging.Envelope.envelopeFrom;
import static uk.gov.justice.services.messaging.Envelope.metadataFrom;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.Metadata;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import javax.enterprise.context.ApplicationScoped;
import javax.inject.Inject;
import javax.json.JsonObject;
import javax.json.JsonString;

import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks progression which case URNs are already used in Common Platform, by an existing case or an existing court
 * application (CAD-1997). URNs go on a GET query string, so they are sent in batches of at most
 * {@value #MAX_BATCH_SIZE} URNs and at most {@value #MAX_BATCH_ENCODED_LENGTH} URL-encoded characters, to stay
 * below an 8 KB URL limit. Any failure propagates (fail-closed); the result is only returned once every batch succeeded.
 */
@ApplicationScoped
public class ExistingCaseUrnService {

    static final int MAX_BATCH_SIZE = 400;
    static final int MAX_BATCH_ENCODED_LENGTH = 7168;

    private static final Logger LOGGER = LoggerFactory.getLogger(ExistingCaseUrnService.class);
    private static final String PROGRESSION_QUERY_CASE_EXIST_BY_CASE_URN_LIST = "progression.query.case-exist-by-caseurn-list";
    private static final String CASE_URNS = "caseUrns";
    private static final String SEPARATOR = ",";
    private static final int ENCODED_SEPARATOR_LENGTH = encodedLength(SEPARATOR);

    @Inject
    @ServiceComponent(COMMAND_API)
    private Requester requester;

    public Set<String> findExistingCaseUrns(final Metadata metadata, final Collection<String> caseUrns) {
        final List<List<String>> batches = toBatches(normalise(caseUrns));

        final Set<String> existingCaseUrns = new LinkedHashSet<>();
        for (final List<String> batch : batches) {
            existingCaseUrns.addAll(queryProgression(metadata, batch));
        }

        LOGGER.info("Checked {} case URNs against progression in {} batch(es); {} already used in CP", batches.stream().mapToInt(List::size).sum(), batches.size(), existingCaseUrns.size());
        return existingCaseUrns;
    }

    private Set<String> queryProgression(final Metadata metadata, final List<String> batch) {
        final Envelope<JsonObject> query = envelopeFrom(
                metadataFrom(metadata).withName(PROGRESSION_QUERY_CASE_EXIST_BY_CASE_URN_LIST).build(),
                createObjectBuilder().add(CASE_URNS, String.join(SEPARATOR, batch)).build());

        final JsonObject response = requester.requestAsAdmin(query, JsonObject.class).payload();

        // fail-closed: no payload (e.g. a 404 or routing mismatch) or an unexpected shape must not read as "no URN used"
        if (Objects.isNull(response) || !response.containsKey(CASE_URNS) || response.isNull(CASE_URNS)) {
            throw new IllegalStateException("Unexpected response from " + PROGRESSION_QUERY_CASE_EXIST_BY_CASE_URN_LIST + ": no '" + CASE_URNS + "' array");
        }

        final Set<String> existing = new LinkedHashSet<>();
        response.getJsonArray(CASE_URNS).getValuesAs(JsonString.class)
                .forEach(caseUrn -> existing.add(caseUrn.getString().toUpperCase(Locale.ROOT)));
        return existing;
    }

    private static List<String> normalise(final Collection<String> caseUrns) {
        final Set<String> distinct = new LinkedHashSet<>();
        caseUrns.stream()
                .filter(StringUtils::isNotBlank)
                .map(caseUrn -> caseUrn.trim().toUpperCase(Locale.ROOT))
                .forEach(distinct::add);
        return new ArrayList<>(distinct);
    }

    private static List<List<String>> toBatches(final List<String> caseUrns) {
        final List<List<String>> batches = new ArrayList<>();
        List<String> current = new ArrayList<>();
        int currentEncodedLength = 0;

        for (final String caseUrn : caseUrns) {
            final int urnEncodedLength = encodedLength(caseUrn);
            final int lengthIfAdded = current.isEmpty() ? urnEncodedLength : currentEncodedLength + ENCODED_SEPARATOR_LENGTH + urnEncodedLength;

            if (!current.isEmpty() && (current.size() >= MAX_BATCH_SIZE || lengthIfAdded > MAX_BATCH_ENCODED_LENGTH)) {
                batches.add(current);
                current = new ArrayList<>();
                currentEncodedLength = 0;
            }

            currentEncodedLength = current.isEmpty() ? urnEncodedLength : currentEncodedLength + ENCODED_SEPARATOR_LENGTH + urnEncodedLength;
            current.add(caseUrn);
        }

        if (!current.isEmpty()) {
            batches.add(current);
        }
        return batches;
    }

    private static int encodedLength(final String value) {
        return URLEncoder.encode(value, UTF_8).length();
    }
}
