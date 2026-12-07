package uk.gov.moj.cpp.prosecution.casefile.command.handler;


import static com.google.common.collect.Lists.newArrayList;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_HANDLER;
import static uk.gov.justice.services.core.enveloper.Enveloper.toEnvelopeWithMetadataFrom;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile.INITIATION_CODE_FOR_SUMMONS;

import uk.gov.justice.services.core.aggregate.AggregateService;
import uk.gov.justice.services.core.annotation.Handles;
import uk.gov.justice.services.core.annotation.ServiceComponent;
import uk.gov.justice.services.eventsourcing.source.core.EventSource;
import uk.gov.justice.services.eventsourcing.source.core.EventStream;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile;
import uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionReceiver;
import uk.gov.moj.cpp.prosecution.casefile.aggregate.ProsecutionCaseFile;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;
import uk.gov.moj.cpp.prosecution.casefile.refdata.defendant.DefendantRefDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.refdata.proscase.GroupCasesReferenceDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import javax.enterprise.inject.Instance;
import javax.inject.Inject;
import javax.json.JsonValue;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ServiceComponent(COMMAND_HANDLER)
public class GroupProsecutionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(GroupProsecutionHandler.class);
    @Inject
    private EventSource eventSource;

    @Inject
    private AggregateService aggregateService;

    @Inject
    private Instance<DefendantRefDataEnricher> defendantRefDataEnrichers;

    @Inject
    private Instance<GroupCasesReferenceDataEnricher> groupCasesReferenceDataEnrichers;

    @Inject
    private ReferenceDataQueryService referenceDataQueryService;


    @Handles("prosecutioncasefile.command.initiate-group-prosecution-with-reference-data")
    public void handleInitiateGroupProsecutionWithReferenceData(final Envelope<GroupProsecutionList> envelope) throws EventStreamException {
        final GroupProsecutionList groupProsecutionList = envelope.payload();
        final UUID groupId = groupProsecutionList.getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getGroupId();
        LOGGER.info("prosecutioncasefile.command.initiate-group-prosecution-with-reference-data for submission id {} and GroupId {}", groupProsecutionList.getExternalId(), groupId);
        // Enrich and validate before loading the aggregate: for large groups this takes long enough that an
        // event-store connection opened first sits idle in the transaction and is closed by Postgres.
        final List<Object> evaluatedEvents = rejectIfMasterUrnUsedByAnotherApplication(groupProsecutionList,
                GroupProsecutionReceiver.evaluate(groupProsecutionList, newArrayList(this.groupCasesReferenceDataEnrichers.iterator()), newArrayList(this.defendantRefDataEnrichers.iterator()), this.referenceDataQueryService));
        final EventStream eventStream = this.eventSource.getStreamById(groupId);
        final GroupProsecutionCaseFile groupProsecution = this.aggregateService.get(eventStream, GroupProsecutionCaseFile.class);
        final Stream<Object> events = groupProsecution.receiveGroupProsecution(evaluatedEvents);
        final JsonEnvelope jsonEnvelope = JsonEnvelope.envelopeFrom(envelope.metadata(), JsonValue.NULL);
        eventStream.append(events.map(toEnvelopeWithMetadataFrom(jsonEnvelope)));
    }

    /**
     * CAD-1997 Part C: a civil summons group's master URN is the application's reference. The same URN always maps to
     * the same master case id, so the master case's own aggregate shows whether another summons application already
     * uses that URN (pending, approved or rejected). Read-only: nothing is appended to the master case stream. Runs
     * after evaluation, so no event-store connection is held while a large group is validated.
     */
    private List<Object> rejectIfMasterUrnUsedByAnotherApplication(final GroupProsecutionList groupProsecutionList, final List<Object> evaluatedEvents) {
        final Optional<GroupProsecution> masterCase = groupProsecutionList.getGroupProsecutionWithReferenceDataList().stream()
                .map(GroupProsecutionWithReferenceData::getGroupProsecution)
                .filter(groupProsecution -> Boolean.TRUE.equals(groupProsecution.getIsGroupMaster()))
                .findFirst();
        if (evaluatedEvents.isEmpty() || masterCase.isEmpty()
                || !INITIATION_CODE_FOR_SUMMONS.equals(masterCase.get().getCaseDetails().getInitiationCode())) {
            return evaluatedEvents;
        }

        final ProsecutionCaseFile masterCaseFile = this.aggregateService.get(
                this.eventSource.getStreamById(masterCase.get().getCaseDetails().getCaseId()), ProsecutionCaseFile.class);
        final boolean usedByAnotherApplication = masterCaseFile.isUrnUsedBySummonsApplication()
                && !Objects.equals(masterCaseFile.getGroupId(), masterCase.get().getGroupId());
        if (!usedByAnotherApplication) {
            return evaluatedEvents;
        }

        LOGGER.info("Rejecting summons group {} for submission id {}: master case URN is already used by another summons application",
                masterCase.get().getGroupId(), groupProsecutionList.getExternalId());
        return GroupProsecutionReceiver.rejectForMasterUrnInUse(evaluatedEvents, groupProsecutionList);
    }
}
