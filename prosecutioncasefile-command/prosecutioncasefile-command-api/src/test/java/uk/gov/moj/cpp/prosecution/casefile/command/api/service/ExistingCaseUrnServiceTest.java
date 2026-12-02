package uk.gov.moj.cpp.prosecution.casefile.command.api.service;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.Envelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;

import uk.gov.justice.services.core.requester.Requester;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.Metadata;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.json.JsonArrayBuilder;
import javax.json.JsonObject;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExistingCaseUrnServiceTest {

    private static final String QUERY_NAME = "progression.query.case-exist-by-caseurn-list";

    @Mock
    private Requester requester;

    @Captor
    private ArgumentCaptor<Envelope<JsonObject>> queryCaptor;

    @InjectMocks
    private ExistingCaseUrnService existingCaseUrnService;

    private final Metadata metadata = metadataBuilder().withId(randomUUID()).withName("prosecutioncasefile.command.initiate-group-prosecution").build();

    @Test
    void findExistingCaseUrns_withNoUrns_should_notCallProgression() {
        assertThat(existingCaseUrnService.findExistingCaseUrns(metadata, Collections.emptyList()), is(empty()));
        verifyNoInteractions(requester);
    }

    @Test
    void findExistingCaseUrns_withOneUrn_should_callProgressionOnceWithQueryNameAndCommaJoinedParameter() {
        progressionReturns();

        existingCaseUrnService.findExistingCaseUrns(metadata, List.of("PAR-1"));

        verify(requester).requestAsAdmin(queryCaptor.capture(), eq(JsonObject.class));
        assertThat(queryCaptor.getValue().metadata().name(), is(QUERY_NAME));
        assertThat(queryCaptor.getValue().payload().getString("caseUrns"), is("PAR-1"));
    }

    @Test
    void findExistingCaseUrns_with400Urns_should_callProgressionOnce() {
        progressionReturns();
        existingCaseUrnService.findExistingCaseUrns(metadata, urns(400, 10));
        verify(requester, times(1)).requestAsAdmin(any(), eq(JsonObject.class));
    }

    @Test
    void findExistingCaseUrns_with401Urns_should_callProgressionTwice() {
        progressionReturns();
        existingCaseUrnService.findExistingCaseUrns(metadata, urns(401, 10));
        verify(requester, times(2)).requestAsAdmin(any(), eq(JsonObject.class));
    }

    @Test
    void findExistingCaseUrns_with5000Urns_should_callProgression13Times() {
        progressionReturns();
        existingCaseUrnService.findExistingCaseUrns(metadata, urns(5000, 10));
        verify(requester, times(13)).requestAsAdmin(any(), eq(JsonObject.class));
    }

    @Test
    void findExistingCaseUrns_withLongUrns_should_splitBeforeTheEncodedLengthLimit() {
        progressionReturns();

        existingCaseUrnService.findExistingCaseUrns(metadata, urns(400, 30));

        verify(requester, times(2)).requestAsAdmin(queryCaptor.capture(), eq(JsonObject.class));
        final List<Integer> encodedLengths = queryCaptor.getAllValues().stream()
                .map(query -> URLEncoder.encode(query.payload().getString("caseUrns"), StandardCharsets.UTF_8).length())
                .collect(Collectors.toList());
        assertThat(encodedLengths, everyItem(lessThanOrEqualTo(7168)));
    }

    @Test
    void findExistingCaseUrns_withSingleUrnLongerThanTheLimit_should_sendItInItsOwnBatch() {
        progressionReturns();
        final String hugeUrn = "X".repeat(8000);

        existingCaseUrnService.findExistingCaseUrns(metadata, List.of("PAR-1", hugeUrn, "PAR-2"));

        verify(requester, times(3)).requestAsAdmin(queryCaptor.capture(), eq(JsonObject.class));
        assertThat(queryCaptor.getAllValues().stream().anyMatch(query -> query.payload().getString("caseUrns").equals(hugeUrn)), is(true));
    }

    @Test
    void findExistingCaseUrns_should_dedupeCaseInsensitivelyAndDropBlanks() {
        progressionReturns();

        existingCaseUrnService.findExistingCaseUrns(metadata, Arrays.asList("par-1", "PAR-1", " ", null, "par-1"));

        verify(requester).requestAsAdmin(queryCaptor.capture(), eq(JsonObject.class));
        assertThat(queryCaptor.getValue().payload().getString("caseUrns"), is("PAR-1"));
    }

    @Test
    void findExistingCaseUrns_should_mergeAndUpperCaseResultsAcrossBatches() {
        when(requester.requestAsAdmin(any(), eq(JsonObject.class)))
                .thenReturn(response("PAR-1"))
                .thenReturn(response("par-401"));

        final Set<String> existing = existingCaseUrnService.findExistingCaseUrns(metadata, urnsFrom(1, 401));

        assertThat(existing, containsInAnyOrder("PAR-1", "PAR-401"));
    }

    @Test
    void findExistingCaseUrns_whenProgressionFails_should_propagate() {
        when(requester.requestAsAdmin(any(), eq(JsonObject.class))).thenThrow(new IllegalStateException("progression unavailable"));

        assertThrows(IllegalStateException.class, () -> existingCaseUrnService.findExistingCaseUrns(metadata, List.of("PAR-1")));
    }

    @Test
    void findExistingCaseUrns_whenProgressionReturnsNoPayload_should_failClosed() {
        when(requester.requestAsAdmin(any(), eq(JsonObject.class))).thenReturn(envelopeFrom(metadata, (JsonObject) null));

        assertThrows(IllegalStateException.class, () -> existingCaseUrnService.findExistingCaseUrns(metadata, List.of("PAR-1")));
    }

    @Test
    void findExistingCaseUrns_whenProgressionResponseHasNoCaseUrns_should_failClosed() {
        when(requester.requestAsAdmin(any(), eq(JsonObject.class))).thenReturn(envelopeFrom(metadata, createObjectBuilder().build()));

        assertThrows(IllegalStateException.class, () -> existingCaseUrnService.findExistingCaseUrns(metadata, List.of("PAR-1")));
    }

    private void progressionReturns(final String... existingUrns) {
        when(requester.requestAsAdmin(any(), eq(JsonObject.class))).thenReturn(response(existingUrns));
    }

    private Envelope<JsonObject> response(final String... existingUrns) {
        final JsonArrayBuilder caseUrns = createArrayBuilder();
        Arrays.stream(existingUrns).forEach(caseUrns::add);
        return envelopeFrom(metadata, createObjectBuilder().add("caseUrns", caseUrns).build());
    }

    /** {@code count} distinct URNs, each exactly {@code length} characters long. */
    private static List<String> urns(final int count, final int length) {
        return IntStream.rangeClosed(1, count)
                .mapToObj(i -> "P" + String.format("%0" + (length - 1) + "d", i))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static List<String> urnsFrom(final int from, final int to) {
        return IntStream.rangeClosed(from, to).mapToObj(i -> "PAR-" + i).collect(Collectors.toList());
    }
}
