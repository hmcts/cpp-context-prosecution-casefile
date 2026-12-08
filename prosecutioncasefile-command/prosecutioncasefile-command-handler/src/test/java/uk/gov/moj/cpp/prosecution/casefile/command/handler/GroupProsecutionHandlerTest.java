package uk.gov.moj.cpp.prosecution.casefile.command.handler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.justice.cps.prosecutioncasefile.InitialHearing;
import uk.gov.justice.services.core.aggregate.AggregateService;
import uk.gov.justice.services.eventsourcing.source.core.EventSource;
import uk.gov.justice.services.eventsourcing.source.core.EventStream;
import uk.gov.justice.services.eventsourcing.source.core.exception.EventStreamException;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile;
import uk.gov.moj.cpp.prosecution.casefile.aggregate.ProsecutionCaseFile;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.domain.ReferenceDataVO;
import uk.gov.moj.cpp.prosecution.casefile.event.GroupCasesParkedForApproval;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseProblem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Channel;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Individual;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.OrganisationUnitWithCourtroomReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.SelfDefinedInformation;
import uk.gov.moj.cpp.prosecution.casefile.refdata.defendant.DefendantRefDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.refdata.proscase.GroupCasesReferenceDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.GroupProsecutionRejected;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import javax.enterprise.inject.Instance;

import static java.util.Arrays.asList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.core.annotation.Component.COMMAND_HANDLER;
import static uk.gov.justice.services.test.utils.core.matchers.HandlerMatcher.isHandler;
import static uk.gov.justice.services.test.utils.core.matchers.HandlerMethodMatcher.method;
import static uk.gov.justice.services.test.utils.core.messaging.MetadataBuilderFactory.metadataWithRandomUUID;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile.INITIATION_CODE_CIVIL_CASE;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile.INITIATION_CODE_FOR_SUMMONS;
import static uk.gov.moj.cpp.prosecution.casefile.validation.rules.CaseUrnAlreadyExistsValidationRule.duplicatedProsecution;

@ExtendWith(MockitoExtension.class)
public class GroupProsecutionHandlerTest {

    private static final String INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA = "prosecutioncasefile.command.initiate-group-prosecution-with-reference-data";
    private static final String COURT_HEARING_LOCATION = "C55BN00";
    private static final String MASTER_URN = "TVL8812345";

    @Mock
    private EventSource eventSource;

    @Mock
    private AggregateService aggregateService;

    @Mock
    private EventStream eventStream;

    @Mock
    private Instance<DefendantRefDataEnricher> defendantRefDataEnrichers;

    @Mock
    private Instance<GroupCasesReferenceDataEnricher> groupCasesReferenceDataEnrichers;

    @Mock
    private GroupCasesReferenceDataEnricher groupCasesReferenceDataEnricher;

    @Mock
    private ReferenceDataQueryService referenceDataQueryService;

    @InjectMocks
    private GroupProsecutionHandler groupProsecutionHandler;

    @Test
    public void shouldHandleInitiateGroupProsecutionWithReferenceData() {
        assertThat(groupProsecutionHandler, isHandler(COMMAND_HANDLER)
                .with(method("handleInitiateGroupProsecutionWithReferenceData")
                        .thatHandles(INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA)
                ));
    }

    @Test
    public void shouldEnrichGroupCasesBeforeLoadingTheGroupEventStream() throws EventStreamException {
        final UUID groupId = randomUUID();
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(List.of(buildMasterCase(groupId)));
        groupProsecutionList.setChannel(Channel.CIVIL);

        when(groupCasesReferenceDataEnrichers.iterator()).thenReturn(List.of(groupCasesReferenceDataEnricher).iterator());
        when(defendantRefDataEnrichers.iterator()).thenReturn(Collections.emptyIterator());
        when(eventSource.getStreamById(groupId)).thenReturn(eventStream);
        when(aggregateService.get(eventStream, GroupProsecutionCaseFile.class)).thenReturn(new GroupProsecutionCaseFile());

        groupProsecutionHandler.handleInitiateGroupProsecutionWithReferenceData(
                Envelope.envelopeFrom(metadataWithRandomUUID(INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA), groupProsecutionList));

        final InOrder inOrder = inOrder(groupCasesReferenceDataEnricher, eventSource, aggregateService, eventStream);
        inOrder.verify(groupCasesReferenceDataEnricher).enrich(anyList());
        inOrder.verify(eventSource).getStreamById(groupId);
        inOrder.verify(aggregateService).get(eventStream, GroupProsecutionCaseFile.class);
        inOrder.verify(eventStream).append(any());
    }

    @Nested
    @DisplayName("CAD-1997 Part C: master URN already used by another summons application")
    class MasterUrnUsedByAnotherApplication {

        private final UUID groupId = randomUUID();
        private final UUID masterCaseId = randomUUID();
        private final GroupProsecutionList summonsGroup = summonsGroup(groupId, masterCaseId);

        @Mock
        private EventStream masterCaseStream;

        @Mock
        private ProsecutionCaseFile masterCaseFile;

        @Mock
        private GroupProsecutionCaseFile groupProsecutionCaseFile;

        @Captor
        private ArgumentCaptor<List<Object>> eventsCaptor;

        @Test
        void handle_masterUrnUsedByAnotherGroupApplication_should_rejectAgainstTheMasterUrn() throws EventStreamException {
            givenMasterCase(true, randomUUID());

            handle(summonsGroup);

            final GroupProsecutionRejected rejected = rejectionIn(capturedEvents());
            final CaseProblem masterError = rejected.getCaseErrors().stream().filter(e -> MASTER_URN.equals(e.getProsecutorCaseReference())).findFirst()
                    .orElseThrow(() -> new AssertionError("no case error for the master URN"));
            assertThat(masterError.getProblems(), hasItem(duplicatedProsecution(MASTER_URN)));
        }

        @Test
        void handle_masterUrnUsedBySingleSummonsApplication_should_reject() throws EventStreamException {
            givenMasterCase(true, null);

            handle(summonsGroup);

            assertThat(capturedEvents().stream().anyMatch(GroupProsecutionRejected.class::isInstance), is(true));
        }

        @Test
        void handle_masterUrnUnused_should_parkTheGroupUnchanged() throws EventStreamException {
            givenMasterCase(false, null);

            handle(summonsGroup);

            assertThat(capturedEvents().stream().anyMatch(GroupCasesParkedForApproval.class::isInstance), is(true));
            assertThat(capturedEvents().stream().noneMatch(GroupProsecutionRejected.class::isInstance), is(true));
        }

        @Test
        void handle_masterRecordsTheSameGroupId_should_notRejectARedelivery() throws EventStreamException {
            givenMasterCase(true, groupId);

            handle(summonsGroup);

            assertThat(capturedEvents().stream().anyMatch(GroupCasesParkedForApproval.class::isInstance), is(true));
        }

        @Test
        void handle_masterCaseStream_should_beReadAfterEvaluationAndNeverAppended() throws EventStreamException {
            givenMasterCase(true, randomUUID());

            handle(summonsGroup);

            final InOrder inOrder = inOrder(groupCasesReferenceDataEnricher, eventSource);
            inOrder.verify(groupCasesReferenceDataEnricher).enrich(anyList());
            inOrder.verify(eventSource).getStreamById(masterCaseId);
            verify(masterCaseStream, never()).append(any());
        }

        @Test
        void handle_masterCaseLoadFails_should_propagate() throws EventStreamException {
            givenEnrichersAndGroupStream();
            when(eventSource.getStreamById(masterCaseId)).thenReturn(masterCaseStream);
            when(aggregateService.get(masterCaseStream, ProsecutionCaseFile.class)).thenThrow(new IllegalStateException("event store down"));

            assertThrows(IllegalStateException.class, () -> handle(summonsGroup));
            verify(eventStream, never()).append(any());
        }

        @Test
        void handle_nonSummonsGroup_should_notLoadTheMasterCase() throws EventStreamException {
            final GroupProsecutionList civilCaseGroup = new GroupProsecutionList(List.of(buildMasterCase(groupId)));
            civilCaseGroup.setChannel(Channel.CIVIL);
            givenEnrichersAndGroupStream();

            handle(civilCaseGroup);

            verify(aggregateService, never()).get(any(), eq(ProsecutionCaseFile.class));
        }

        private void givenMasterCase(final boolean urnUsed, final UUID recordedGroupId) {
            givenEnrichersAndGroupStream();
            when(eventSource.getStreamById(masterCaseId)).thenReturn(masterCaseStream);
            when(aggregateService.get(masterCaseStream, ProsecutionCaseFile.class)).thenReturn(masterCaseFile);
            when(masterCaseFile.isUrnUsedBySummonsApplication()).thenReturn(urnUsed);
            lenient().when(masterCaseFile.getGroupId()).thenReturn(recordedGroupId);
        }

        private void givenEnrichersAndGroupStream() {
            when(groupCasesReferenceDataEnrichers.iterator()).thenReturn(List.of(groupCasesReferenceDataEnricher).iterator());
            when(defendantRefDataEnrichers.iterator()).thenReturn(Collections.emptyIterator());
            lenient().when(referenceDataQueryService.retrieveOrganisationUnitWithCourtroom(COURT_HEARING_LOCATION))
                    .thenReturn(Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build()));
            lenient().when(eventSource.getStreamById(groupId)).thenReturn(eventStream);
            lenient().when(aggregateService.get(eventStream, GroupProsecutionCaseFile.class)).thenReturn(groupProsecutionCaseFile);
            lenient().when(groupProsecutionCaseFile.receiveGroupProsecution(anyList())).thenReturn(Stream.empty());
        }

        private List<Object> capturedEvents() {
            verify(groupProsecutionCaseFile).receiveGroupProsecution(eventsCaptor.capture());
            return eventsCaptor.getValue();
        }

        private GroupProsecutionRejected rejectionIn(final List<Object> events) {
            return events.stream().filter(GroupProsecutionRejected.class::isInstance).map(GroupProsecutionRejected.class::cast).findFirst()
                    .orElseThrow(() -> new AssertionError("GroupProsecutionRejected not raised, got " + events));
        }

        private void handle(final GroupProsecutionList groupProsecutionList) throws EventStreamException {
            groupProsecutionHandler.handleInitiateGroupProsecutionWithReferenceData(
                    Envelope.envelopeFrom(metadataWithRandomUUID(INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA), groupProsecutionList));
        }
    }

    private GroupProsecutionList summonsGroup(final UUID groupId, final UUID masterCaseId) {
        final GroupProsecutionWithReferenceData master = buildCase(groupId, masterCaseId, true, INITIATION_CODE_FOR_SUMMONS, MASTER_URN);
        final GroupProsecutionWithReferenceData member = buildCase(groupId, randomUUID(), false, INITIATION_CODE_FOR_SUMMONS, "TVL8812346");
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(new ArrayList<>(List.of(master, member)));
        groupProsecutionList.setChannel(Channel.CIVIL);
        return groupProsecutionList;
    }

    private GroupProsecutionWithReferenceData buildMasterCase(final UUID groupId) {
        return buildCase(groupId, randomUUID(), true, INITIATION_CODE_CIVIL_CASE, "URN1");
    }

    private GroupProsecutionWithReferenceData buildCase(final UUID groupId, final UUID caseId, final boolean master, final String initiationCode, final String urn) {
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(asList(initiationCode));

        final GroupProsecutionWithReferenceData masterCase = new GroupProsecutionWithReferenceData(GroupProsecution.groupProsecution()
                .withGroupId(groupId)
                .withIsCivil(true)
                .withIsGroupMaster(master)
                .withIsGroupMember(!master)
                .withCaseDetails(CaseDetails.caseDetails()
                        .withCaseId(caseId)
                        .withInitiationCode(initiationCode)
                        .withSummonsCode(INITIATION_CODE_FOR_SUMMONS.equals(initiationCode) ? "A" : null)
                        .withProsecutorCaseReference(urn)
                        .build())
                .withDefendants(asList(Defendant.defendant()
                        .withId(randomUUID().toString())
                        .withIndividual(Individual.individual()
                                .withSelfDefinedInformation(SelfDefinedInformation.selfDefinedInformation()
                                        .withDateOfBirth(LocalDate.now().minusYears(30))
                                        .build())
                                .build())
                        .withOffences(asList(Offence.offence()
                                .withOffenceId(randomUUID())
                                .withOffenceCode("998A")
                                .withChargeDate(LocalDate.now().minusDays(2))
                                .withOffenceCommittedDate(LocalDate.now().minusDays(2))
                                .withStatementOfFacts("statements")
                                .build()))
                        .withInitialHearing(InitialHearing.initialHearing()
                                .withCourtHearingLocation(COURT_HEARING_LOCATION)
                                .withDateOfHearing(LocalDate.now().plusDays(2).toString())
                                .withTimeOfHearing("09:05:01.001")
                                .build())
                        .build()))
                .build());
        masterCase.setReferenceDataVO(referenceDataVO);
        return masterCase;
    }
}
