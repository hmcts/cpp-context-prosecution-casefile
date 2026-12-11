package uk.gov.moj.cpp.prosecution.casefile.command.api;

import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.justice.services.messaging.Envelope.envelopeFrom;
import static uk.gov.justice.services.messaging.Envelope.metadataBuilder;
import static uk.gov.moj.cpp.prosecution.casefile.util.FileUtil.resourceToString;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.justice.services.core.sender.Sender;
import uk.gov.justice.services.messaging.Envelope;
import uk.gov.moj.cpp.prosecution.casefile.command.api.service.CaseDetailsEnrichmentService;
import uk.gov.moj.cpp.prosecution.casefile.command.api.service.ExistingCaseUrnService;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.OffenceReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.ProsecutorsReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.refdata.defendant.DefendantRefDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.refdata.proscase.CaseRefDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;
import uk.gov.moj.cps.prosecutioncasefile.command.api.InitiateGroupProsecution;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import javax.enterprise.inject.Instance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;

@ExtendWith(MockitoExtension.class)
class InitiateGroupProsecutionApiTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapperProducer().objectMapper();
    private static final String INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA_COMMAND = "prosecutioncasefile.command.initiate-group-prosecution-with-reference-data";
    private static final String POLICE_SYSTEM_ID = "00301PoliceCaseSystem";

    @Captor
    private ArgumentCaptor<Envelope<GroupProsecutionList>> envelopeArgumentCaptor;

    @InjectMocks
    private InitiateGroupProsecutionApi initiateGroupProsecutionApi;
    @Mock
    private Sender sender;
    @Mock
    private ReferenceDataQueryService referenceDataQueryService;
    @Mock
    private Instance<CaseRefDataEnricher> caseRefDataEnrichers;
    @Mock
    private Instance<DefendantRefDataEnricher> defendantRefDataEnrichers;
    @Mock
    private CaseDetailsEnrichmentService caseDetailsEnrichmentService;
    @Mock
    private ExistingCaseUrnService existingCaseUrnService;
    @Captor
    private ArgumentCaptor<Collection<String>> caseUrnsCaptor;

    private static final String SUMMONS = "S";

    @Test
    void shouldSendReceiveGroupProsecutionWithReferenceDataCommandWithCorrectPayload() throws Exception {
        final CaseDetails caseDetails = CaseDetails.caseDetails()
                .withCaseId(UUID.fromString("51cac7fb-387c-4d19-9c80-8963fa8cf222"))
                .withInitiationCode("C")
                .withPoliceSystemId(POLICE_SYSTEM_ID)
                .build();
        when(this.caseDetailsEnrichmentService.enrichCaseDetails(any(), any())).thenReturn(caseDetails);
        when(this.referenceDataQueryService.retrieveOffenceDataList(any(), any())).thenReturn(singletonList(OffenceReferenceData.offenceReferenceData()
                .withLocationRequired("N")
                .build()));

        final ProsecutorsReferenceData prosecutorsReferenceData = new ProsecutorsReferenceData.Builder()
                .withShortName("OWTW")
                .build();
        when(this.referenceDataQueryService.getProsecutorsByOuCode(any(), any())).thenReturn(prosecutorsReferenceData);

        final InitiateGroupProsecution initiateGroupProsecution = initiateGroupProsecutionPayloadFromFile("json/initiateGroupProsecution.json", "MCC");
        final Envelope<InitiateGroupProsecution> envelope = envelope(initiateGroupProsecution);

        this.initiateGroupProsecutionApi.initiateGroupProsecution(envelope);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final Envelope<GroupProsecutionList> groupProsecutionDetailsEnvelope = this.envelopeArgumentCaptor.getValue();
        assertThat(groupProsecutionDetailsEnvelope.metadata().name(), is(INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA_COMMAND));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getCaseDetails().getCaseId(), is(caseDetails.getCaseId()));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getPaymentReference(), is(initiateGroupProsecution.getGroupProsecutions().get(0).getPaymentReference()));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getDefendants().size(), is(1));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getCaseDetails().getPoliceSystemId(), is(POLICE_SYSTEM_ID));
        assertThat(groupProsecutionDetailsEnvelope.payload().getExternalId(), is(notNullValue()));
        final Offence offence = groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getDefendants().get(0).getOffences().get(0);
        assertThat(offence.getOffenceLegislation(), is("Contrary to section 1 in accordance with X"));
        assertThat(offence.getOffenceLegislationWelsh(), is("Yn groes i adran 1 yn unol ag X"));
    }

    @Test
    void shouldGetProsecutorByIdWhenOUCodeIsNull() throws Exception {
        final CaseDetails caseDetails = CaseDetails.caseDetails()
                .withCaseId(UUID.fromString("51cac7fb-387c-4d19-9c80-8963fa8cf222"))
                .withPoliceSystemId(POLICE_SYSTEM_ID)
                .build();
        when(this.caseDetailsEnrichmentService.enrichCaseDetails(any(), any())).thenReturn(caseDetails);

        when(this.referenceDataQueryService.retrieveOffenceDataList(any(), any())).thenReturn(singletonList(OffenceReferenceData.offenceReferenceData()
                .withLocationRequired("N")
                .build()));

        final InitiateGroupProsecution initiateGroupProsecution = initiateGroupProsecutionPayloadFromFile("json/initiateGroupProsecution.json", "MCC");
        final Envelope<InitiateGroupProsecution> envelope = envelope(initiateGroupProsecution);

        this.initiateGroupProsecutionApi.initiateGroupProsecution(envelope);

        verify(this.sender).send(this.envelopeArgumentCaptor.capture());
        final Envelope<GroupProsecutionList> groupProsecutionDetailsEnvelope = this.envelopeArgumentCaptor.getValue();
        assertThat(groupProsecutionDetailsEnvelope.metadata().name(), is(INITIATE_GROUP_PROSECUTION_WITH_REFERENCE_DATA_COMMAND));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getCaseDetails().getCaseId(), is(caseDetails.getCaseId()));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getPaymentReference(), is(initiateGroupProsecution.getGroupProsecutions().get(0).getPaymentReference()));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getDefendants().size(), is(1));
        assertThat(groupProsecutionDetailsEnvelope.payload().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getCaseDetails().getPoliceSystemId(), is(POLICE_SYSTEM_ID));
        assertThat(groupProsecutionDetailsEnvelope.payload().getExternalId(), is(notNullValue()));
    }

    @Test
    void summonsGroup_should_flagOnlyCasesWhoseUrnIsAlreadyUsedInCp() throws Exception {
        stubEnrichmentAndOffenceReferenceData();
        when(existingCaseUrnService.findExistingCaseUrns(any(), any())).thenReturn(Set.of("PAR-2"));

        initiateGroupProsecutionApi.initiateGroupProsecution(envelope(groupProsecutionWithCases(SUMMONS, "PAR-1", "PAR-2", "PAR-3")));

        verify(existingCaseUrnService).findExistingCaseUrns(any(), caseUrnsCaptor.capture());
        assertThat(caseUrnsCaptor.getValue(), containsInAnyOrder("PAR-1", "PAR-2", "PAR-3"));
        assertThat(sentFlags(), contains(nullValue(), is(Boolean.TRUE), nullValue()));
    }

    @Test
    void summonsGroup_should_matchUsedUrnsCaseInsensitively() throws Exception {
        stubEnrichmentAndOffenceReferenceData();
        when(existingCaseUrnService.findExistingCaseUrns(any(), any())).thenReturn(Set.of("PAR-2"));

        initiateGroupProsecutionApi.initiateGroupProsecution(envelope(groupProsecutionWithCases(SUMMONS, "par-2")));

        assertThat(sentFlags(), contains(is(Boolean.TRUE)));
    }

    @Test
    void nonSummonsGroup_should_notCheckUrnsAgainstProgression() throws Exception {
        stubEnrichmentAndOffenceReferenceData();

        initiateGroupProsecutionApi.initiateGroupProsecution(envelope(groupProsecutionWithCases("O", "PAR-1", "PAR-2")));

        verifyNoInteractions(existingCaseUrnService);
        assertThat(sentFlags(), contains(nullValue(), nullValue()));
    }

    @Test
    void summonsGroup_whenProgressionLookupFails_should_propagateAndSendNothing() throws Exception {
        stubEnrichmentAndOffenceReferenceData();
        when(existingCaseUrnService.findExistingCaseUrns(any(), any())).thenThrow(new IllegalStateException("progression unavailable"));
        final Envelope<InitiateGroupProsecution> envelope = envelope(groupProsecutionWithCases(SUMMONS, "PAR-1"));

        assertThrows(IllegalStateException.class, () -> initiateGroupProsecutionApi.initiateGroupProsecution(envelope));
        verify(sender, never()).send(any());
    }

    @Test
    void mixedInitiationCodes_should_checkAndFlagOnlyCasesWhoseOwnCodeIsSummons() throws Exception {
        stubEnrichmentAndOffenceReferenceData();
        when(existingCaseUrnService.findExistingCaseUrns(any(), any())).thenReturn(Set.of("PAR-1", "PAR-2"));
        final InitiateGroupProsecution group = groupProsecutionWithCases(SUMMONS, "PAR-1", "PAR-2");
        final InitiateGroupProsecution mixed = withInitiationCodeOfSecondCase(group, "O");

        initiateGroupProsecutionApi.initiateGroupProsecution(envelope(mixed));

        verify(existingCaseUrnService).findExistingCaseUrns(any(), caseUrnsCaptor.capture());
        assertThat(caseUrnsCaptor.getValue(), contains("PAR-1"));
        assertThat(sentFlags(), contains(is(Boolean.TRUE), nullValue()));
    }

    private InitiateGroupProsecution withInitiationCodeOfSecondCase(final InitiateGroupProsecution group, final String initiationCode) {
        final ObjectNode root = OBJECT_MAPPER.valueToTree(group);
        ((ObjectNode) root.get("groupProsecutions").get(1).get("caseDetails")).put("initiationCode", initiationCode);
        try {
            return OBJECT_MAPPER.treeToValue(root, InitiateGroupProsecution.class);
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void stubEnrichmentAndOffenceReferenceData() {
        when(caseDetailsEnrichmentService.enrichCaseDetails(any(), any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(referenceDataQueryService.retrieveOffenceDataList(any(), any())).thenReturn(singletonList(OffenceReferenceData.offenceReferenceData()
                .withLocationRequired("N")
                .build()));
    }

    private List<Boolean> sentFlags() {
        verify(sender).send(envelopeArgumentCaptor.capture());
        return envelopeArgumentCaptor.getValue().payload().getGroupProsecutionWithReferenceDataList().stream()
                .map(GroupProsecutionWithReferenceData::getCaseUrnExistsInCp)
                .collect(Collectors.toList());
    }

    /** The fixture's single case used as a template for one case per given reference. */
    private InitiateGroupProsecution groupProsecutionWithCases(final String initiationCode, final String... caseReferences) throws Exception {
        final ObjectNode root = (ObjectNode) OBJECT_MAPPER.readTree(resourceToString("json/initiateGroupProsecution.json", "MCC"));
        final ArrayNode groupProsecutions = (ArrayNode) root.get("groupProsecutions");
        final JsonNode template = groupProsecutions.get(0);
        groupProsecutions.removeAll();
        for (final String caseReference : caseReferences) {
            final ObjectNode groupProsecution = template.deepCopy();
            final ObjectNode caseDetails = (ObjectNode) groupProsecution.get("caseDetails");
            caseDetails.put("caseId", randomUUID().toString());
            caseDetails.put("initiationCode", initiationCode);
            caseDetails.put("prosecutorCaseReference", caseReference);
            groupProsecutions.add(groupProsecution);
        }
        return OBJECT_MAPPER.treeToValue(root, InitiateGroupProsecution.class);
    }

    private Envelope<InitiateGroupProsecution> envelope(final InitiateGroupProsecution initiateGroupProsecution) {
        return envelopeFrom(metadataBuilder().withName("Command").withId(randomUUID()), initiateGroupProsecution);
    }

    private InitiateGroupProsecution initiateGroupProsecutionPayloadFromFile(final String inputPayloadFile, final String channel) throws Exception {
        return OBJECT_MAPPER.readValue(resourceToString(inputPayloadFile, channel), InitiateGroupProsecution.class);
    }
}
