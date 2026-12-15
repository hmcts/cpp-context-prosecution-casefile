package uk.gov.moj.cpp.prosecution.casefile.it;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.findAll;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.jayway.awaitility.Awaitility.await;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.isJson;
import static com.jayway.jsonpath.matchers.JsonPathMatchers.withJsonPath;
import static java.lang.String.format;
import static java.util.UUID.randomUUID;
import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static javax.ws.rs.core.Response.Status.OK;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClientProvider.newPrivateJmsMessageConsumerClientProvider;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMatcher.jsonEnvelope;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopeMetadataMatcher.metadata;
import static uk.gov.justice.services.test.utils.core.matchers.JsonEnvelopePayloadMatcher.payload;
import static uk.gov.justice.services.test.utils.core.matchers.ResponseStatusMatcher.status;
import static uk.gov.moj.cpp.prosecution.casefile.helper.AbstractTestHelper.USER_ID;
import static uk.gov.moj.cpp.prosecution.casefile.helper.AddMaterialHelper.PDF_MIME_TYPE;
import static uk.gov.moj.cpp.prosecution.casefile.helper.AddMaterialHelper.uploadFile;
import static uk.gov.moj.cpp.prosecution.casefile.helper.DefaultRequests.GET_CASE_DETAILS;
import static uk.gov.moj.cpp.prosecution.casefile.helper.DefaultRequests.GET_CASE_DETAILS_BY_PROSECUTION_CASE_REF;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_CASE_CREATED_SUCCESSFULLY;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_CASE_RECEIVED_WITH_DUPLICATE_DEFENDANTS;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_CC_PROSECUTION_RECEIVED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_DEFENDANT_ADDED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_DEFENDANT_VALIDATION_FAILED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_MATERIAL_ADDED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_MATERIAL_PENDING;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_MATERIAL_REJECTED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.EVENT_SELECTOR_MIGRATED_CASE_RECORDED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.PUBLIC_CASE_IS_EJECTED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.PUBLIC_PROGRESSION_CASE_CREATED_EVENT;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.PUBLIC_PROSECUTIONCASEFILE_PROSECUTION_DEFENDANTS_ADDED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.EventSelector.PUBLIC_PROSECUTIONCASEFILE_PROSECUTION_SUBMISSION_SUCCEEDED;
import static uk.gov.moj.cpp.prosecution.casefile.helper.FileUtil.readJsonResource;
import static uk.gov.moj.cpp.prosecution.casefile.helper.QueryHelper.pollForResponse;
import static uk.gov.moj.cpp.prosecution.casefile.helper.QueryHelper.verifyCaseErrors;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.ADD_DEFENDANT_TO_COURT_PROCEEDING;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.INITIATE_COURT_PROCEEDINGS_COMMAND;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubForAddDefendantsToCourtProceeding;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataOffencesStub.stubOffencesForOffenceCodeWithEitherWayModeOfTrial;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetCaseMarkersWithCode;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetDocumentsTypeAccess;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetOrganisationUnitWithOneCourtroom;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetOrganisationUnitsReturnsMag;
import static uk.gov.moj.cpp.prosecution.casefile.stub.TestUtils.readFile;
import static uk.gov.moj.cpp.prosecution.casefile.validation.ProblemCode.CASE_ALREADY_EJECTED;

import uk.gov.justice.services.integrationtest.utils.jms.JmsMessageConsumerClient;
import uk.gov.justice.services.messaging.JsonEnvelope;
import uk.gov.moj.cpp.prosecution.casefile.helper.AddMaterialHelper;
import uk.gov.moj.cpp.prosecution.casefile.helper.InitiateCCProsecutionHelper;
import uk.gov.moj.cpp.prosecution.casefile.helper.ResolveCaseErrorsHelper;

import java.io.StringReader;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import javax.json.Json;
import javax.json.JsonObject;

import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class RecordMigratedCaseIT extends BaseIT {

    private static final long RETRIEVE_TIMEOUT = 35000L;
    private static final long SECOND_ADD_WAIT = 10000L;
    private static final String DEFENDANT_LEVEL_DOCUMENT_TYPE = "SJPN";
    private static final String CASE_MARKER_CODE = "ABC";
    private static final String EVENT_SELECTOR_CASE_EJECTED = "prosecutioncasefile.events.case-ejected";

    private String caseId;
    private String caseUrn;
    private String defendantId;
    private String asn;

    @BeforeAll
    public static void setUpOnce() {
        stubGetDocumentsTypeAccess("stub-data/referencedata.get-all-document-type-access.json");
    }

    @BeforeEach
    public void setUp() {
        caseId = randomUUID().toString();
        caseUrn = randomAlphanumeric(10);
        defendantId = randomUUID().toString();
        asn = "LIBRA-ASN-" + randomAlphanumeric(6);
    }

    @Test
    public void shouldRecordMigratedCaseWhenProgressionCreatesLibraCase() {
        givenLibraMigratedCaseRecorded();
    }

    @Test
    public void shouldAddCpsMaterialMatchedByAsnForLibraMigratedCase() throws Exception {
        givenLibraMigratedCaseRecorded();

        final UUID uploadId = uploadFile(PDF_MIME_TYPE);
        final UUID submissionId = randomUUID();
        final AddMaterialHelper addMaterialHelper = new AddMaterialHelper();
        final JsonObject addCpsMaterialCommandPayload = readJsonResource("stub-data/prosecutioncasefile.add-cps-material.json",
                asn, uploadId, DEFENDANT_LEVEL_DOCUMENT_TYPE, PDF_MIME_TYPE);

        addMaterialHelper.addCpsMaterial(UUID.fromString(caseId), submissionId, addCpsMaterialCommandPayload);

        final Optional<JsonEnvelope> materialAdded = addMaterialHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_MATERIAL_ADDED,
                isJson(withJsonPath("$.caseId", is(caseId))));
        assertThat(materialAdded.isPresent(), is(true));
        assertThat(materialAdded.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_MATERIAL_ADDED), payload().isJson(allOf(
                withJsonPath("caseId", is(caseId)),
                withJsonPath("caseType", is("CC")),
                withJsonPath("documentCategory", is("Defendant level")),
                withJsonPath("prosecutorDefendantId", is(asn)),
                withJsonPath("defendantId", is(defendantId)),
                withJsonPath("material.fileStoreId", is(uploadId.toString()))
        ))));

        addMaterialHelper.verifyUploadMaterialCalled(uploadId.toString());
    }

    @Test
    public void shouldLeaveLibraCaseSubmittedViaMccUnchangedWhenProgressionCreatesIt() throws Exception {
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
        stubGetOrganisationUnitsReturnsMag("B04NM04");
        stubGetOrganisationUnitsReturnsMag("B02NM03");
        stubGetOrganisationUnitWithOneCourtroom();
        stubOffencesForOffenceCodeWithEitherWayModeOfTrial();

        final String mccLibraPayload = readFile("command-json/prosecutioncasefile.command.initiate-cc-prosecution-mcc.json")
                .replace("DEFENDANT_ID1", defendantId)
                .replace("DEFENDANT_ID2", randomUUID().toString())
                .replace("OFFENCE_ID1", randomUUID().toString())
                .replace("OFFENCE_ID2", randomUUID().toString())
                .replace("\"initiationCode\": \"C\"", "\"initiationCode\": \"J\"")
                .replace("\"channel\": \"MCC\"",
                        "\"migrationSourceSystem\": { \"migrationSourceSystemName\": \"LIBRA\" },\n  \"channel\": \"MCC\"");

        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();
        initiateCCProsecutionHelper.initiateCCProsecution(mccLibraPayload);
        final JsonObject mccCaseDetails = initiateCCProsecutionHelper.thenProsecutionReceivedEventShouldBeRaised()
                .payloadAsJsonObject()
                .getJsonObject("prosecutionWithReferenceData")
                .getJsonObject("prosecution")
                .getJsonObject("caseDetails");
        final String mccCaseId = mccCaseDetails.getString("caseId");
        final String mccCaseUrn = mccCaseDetails.getString("prosecutorCaseReference");

        sendPublicEvent(PUBLIC_PROGRESSION_CASE_CREATED_EVENT, "stub-data/public.progression.prosecution-case-created-libra.json",
                mccCaseId, mccCaseUrn, defendantId, asn, randomUUID().toString());

        final UUID uploadId = uploadFile(PDF_MIME_TYPE);
        final AddMaterialHelper addMaterialHelper = new AddMaterialHelper();
        final JsonObject addCpsMaterialCommandPayload = readJsonResource("stub-data/prosecutioncasefile.add-cps-material.json",
                asn, uploadId, DEFENDANT_LEVEL_DOCUMENT_TYPE, PDF_MIME_TYPE);

        addMaterialHelper.addCpsMaterial(UUID.fromString(mccCaseId), randomUUID(), addCpsMaterialCommandPayload);

        final Optional<JsonEnvelope> materialPending = addMaterialHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_MATERIAL_PENDING,
                isJson(withJsonPath("$.caseId", is(mccCaseId))));
        assertThat(materialPending.isPresent(), is(true));
        assertThat(materialPending.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_MATERIAL_PENDING), payload().isJson(allOf(
                withJsonPath("caseId", is(mccCaseId)),
                withJsonPath("material.fileStoreId", is(uploadId.toString()))
        ))));
    }

    @Test
    public void shouldAddCpsMaterialToMigratedCaseAndRejectOnEjectedCaseWithSameUrn() throws Exception {
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
        stubGetOrganisationUnitsReturnsMag("B04NM04");
        stubGetOrganisationUnitsReturnsMag("B02NM03");
        stubGetOrganisationUnitWithOneCourtroom();
        stubOffencesForOffenceCodeWithEitherWayModeOfTrial();

        final String ejectedCaseId = givenSpiCaseAcceptedAndEjected();
        givenLibraMigratedCaseRecorded();

        final AddMaterialHelper addMaterialHelper = new AddMaterialHelper();

        final UUID migratedCaseUploadId = uploadFile(PDF_MIME_TYPE);
        addMaterialHelper.addCpsMaterial(UUID.fromString(caseId), randomUUID(), readJsonResource("stub-data/prosecutioncasefile.add-cps-material.json",
                asn, migratedCaseUploadId, DEFENDANT_LEVEL_DOCUMENT_TYPE, PDF_MIME_TYPE));

        final Optional<JsonEnvelope> materialAdded = addMaterialHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_MATERIAL_ADDED,
                isJson(withJsonPath("$.caseId", is(caseId))));
        assertThat(materialAdded.isPresent(), is(true));
        assertThat(materialAdded.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_MATERIAL_ADDED), payload().isJson(allOf(
                withJsonPath("caseId", is(caseId)),
                withJsonPath("defendantId", is(defendantId)),
                withJsonPath("material.fileStoreId", is(migratedCaseUploadId.toString()))
        ))));

        final UUID ejectedCaseUploadId = uploadFile(PDF_MIME_TYPE);
        addMaterialHelper.addCpsMaterial(UUID.fromString(ejectedCaseId), randomUUID(), readJsonResource("stub-data/prosecutioncasefile.add-cps-material.json",
                asn, ejectedCaseUploadId, DEFENDANT_LEVEL_DOCUMENT_TYPE, PDF_MIME_TYPE));

        final Optional<JsonEnvelope> materialRejected = addMaterialHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_MATERIAL_REJECTED,
                isJson(withJsonPath("$.caseId", is(ejectedCaseId))));
        assertThat(materialRejected.isPresent(), is(true));
        assertThat(materialRejected.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_MATERIAL_REJECTED), payload().isJson(allOf(
                withJsonPath("caseId", is(ejectedCaseId)),
                withJsonPath("$.errors[*].code", hasItem(CASE_ALREADY_EJECTED.name()))
        ))));
    }

    @Test
    public void shouldAddOneSpiDefendantToMigratedCaseWithOneDefendant() {
        stubReferenceDataForSpiMessage();
        givenLibraMigratedCaseRecorded();
        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

        final List<String> spiDefendantIds = sendSpiMessage(initiateCCProsecutionHelper, 1);

        thenDefendantsAddedToExistingProgressionCase(initiateCCProsecutionHelper, spiDefendantIds);
        assertThat(initiateCCProsecutionHelper.retrieveMessageWithMatchers(PUBLIC_PROSECUTIONCASEFILE_PROSECUTION_SUBMISSION_SUCCEEDED,
                isJson(allOf(withJsonPath("$.caseId", is(caseId)), withJsonPath("$.channel", is("SPI"))))).isPresent(), is(true));
    }

    @Test
    public void shouldAddTwoSpiDefendantsToMigratedCaseWithOneDefendant() {
        stubReferenceDataForSpiMessage();
        givenLibraMigratedCaseRecorded();
        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

        final List<String> spiDefendantIds = sendSpiMessage(initiateCCProsecutionHelper, 2);

        thenDefendantsAddedToExistingProgressionCase(initiateCCProsecutionHelper, spiDefendantIds);
    }

    @Test
    public void shouldAddOneSpiDefendantToMigratedCaseWithTwoDefendants() {
        stubReferenceDataForSpiMessage();
        givenLibraMigratedCaseWithTwoDefendantsRecorded();
        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

        final List<String> spiDefendantIds = sendSpiMessage(initiateCCProsecutionHelper, 1);

        thenDefendantsAddedToExistingProgressionCase(initiateCCProsecutionHelper, spiDefendantIds);
    }

    @Test
    public void shouldAddTwoSpiDefendantsToMigratedCaseWithTwoDefendants() {
        stubReferenceDataForSpiMessage();
        givenLibraMigratedCaseWithTwoDefendantsRecorded();
        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

        final List<String> spiDefendantIds = sendSpiMessage(initiateCCProsecutionHelper, 2);

        thenDefendantsAddedToExistingProgressionCase(initiateCCProsecutionHelper, spiDefendantIds);
    }

    @Test
    public void shouldNotAddSpiDefendantAgainWhenSameMessageIsResentForMigratedCase() {
        stubReferenceDataForSpiMessage();
        givenLibraMigratedCaseRecorded();
        final String spiDefendantId = randomUUID().toString();
        final String spiDefendantReference = "SPI-DEF-" + RandomStringUtils.secure().nextAlphanumeric(6);
        final InitiateCCProsecutionHelper firstMessageHelper = new InitiateCCProsecutionHelper();
        firstMessageHelper.initiateCCProsecution(spiPayload(1, spiDefendantId, spiDefendantReference, randomUUID().toString()));
        thenDefendantsAddedToExistingProgressionCase(firstMessageHelper, List.of(spiDefendantId));

        final JmsMessageConsumerClient defendantsAddedConsumer = newPrivateJmsMessageConsumerClientProvider(CONTEXT_NAME)
                .withEventNames(EVENT_SELECTOR_DEFENDANT_ADDED)
                .getMessageConsumerClient();
        final InitiateCCProsecutionHelper resentMessageHelper = new InitiateCCProsecutionHelper();
        resentMessageHelper.initiateCCProsecution(spiPayload(1, spiDefendantId, spiDefendantReference, randomUUID().toString()));

        assertThat(resentMessageHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_CASE_RECEIVED_WITH_DUPLICATE_DEFENDANTS,
                isJson(allOf(withJsonPath("$.caseId", is(caseId)), withJsonPath("$.defendants[0].id", is(spiDefendantId))))).isPresent(), is(true));
        // the duplicate event and any defendants-added event come from the same command, so once the duplicate event is in, a second add would follow within seconds
        Optional<JsonEnvelope> defendantsAdded = defendantsAddedConsumer.retrieveMessageAsJsonEnvelope(SECOND_ADD_WAIT);
        while (defendantsAdded.isPresent()) {
            assertThat(defendantsAdded.get().payloadAsJsonObject().getString("caseId"), is(not(caseId)));
            defendantsAdded = defendantsAddedConsumer.retrieveMessageAsJsonEnvelope(SECOND_ADD_WAIT);
        }
        assertThat(findAll(postRequestedFor(urlMatching(ADD_DEFENDANT_TO_COURT_PROCEEDING))
                .withRequestBody(containing(caseId))).size(), is(1));
        assertThat(findAll(postRequestedFor(urlMatching(INITIATE_COURT_PROCEEDINGS_COMMAND))
                .withRequestBody(containing(caseId))).size(), is(0));
    }

    @Test
    public void shouldSaveMigratedCaseWithItsDefendantsToTheViewstore() {
        final String secondDefendantId = givenLibraMigratedCaseWithTwoDefendantsRecorded();

        pollForResponse(format("/cases/%s", caseId), GET_CASE_DETAILS, USER_ID, status().is(OK),
                withJsonPath("$.caseId", is(caseId)),
                withJsonPath("$.prosecutionCaseReference", is(caseUrn)),
                withJsonPath("$.prosecutionAuthority", is("TFL")),
                withJsonPath("$.defendants[*].defendantId", containsInAnyOrder(defendantId, secondDefendantId)),
                withJsonPath("$.defendants[?(@.defendantId == '" + defendantId + "')].personalInformation.lastName", contains("Kane Junior")),
                withJsonPath("$.defendants[?(@.defendantId == '" + defendantId + "')].offences[*].offenceWording", contains("No Travel Card")));
    }

    @Test
    public void shouldAddCorrectedSpiDefendantToMigratedCase() {
        stubReferenceDataForSpiMessage();
        givenLibraMigratedCaseRecorded();
        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();
        final ResolveCaseErrorsHelper resolveCaseErrorsHelper = new ResolveCaseErrorsHelper(initiateCCProsecutionHelper);
        final String spiDefendantId = randomUUID().toString();
        final JsonObject spiMessage = withFutureChargeDateOnFirstOffence(
                spiPayload(1, spiDefendantId, "SPI-DEF-" + RandomStringUtils.secure().nextAlphanumeric(6), randomUUID().toString()));
        final String spiOffenceId = spiMessage.getJsonArray("defendants").getJsonObject(0)
                .getJsonArray("offences").getJsonObject(0).getString("offenceId");

        initiateCCProsecutionHelper.initiateCCProsecution(spiMessage.toString());

        assertThat(initiateCCProsecutionHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_DEFENDANT_VALIDATION_FAILED,
                isJson(allOf(withJsonPath("$.caseId", is(caseId)), withJsonPath("$.defendant.id", is(spiDefendantId))))).isPresent(), is(true));
        // the error screen lists the migrated defendant from the viewstore alongside the held one
        verifyCaseErrors(UUID.fromString(caseId),
                allOf(withJsonPath("$.cases[0].errorCaseDetails.defendants[*].id", hasItems(defendantId, spiDefendantId))));

        resolveCaseErrorsHelper.submitErrorCorrections(chargeDateCorrection(spiDefendantId, spiOffenceId), caseId);

        thenDefendantsAddedToExistingProgressionCase(initiateCCProsecutionHelper, List.of(spiDefendantId));
        pollForResponse(format("/cases/%s", caseId), GET_CASE_DETAILS, USER_ID, status().is(OK),
                withJsonPath("$.defendants[*].defendantId", containsInAnyOrder(defendantId, spiDefendantId)));
    }

    @Test
    public void shouldFindOnlyTheEjectedCaseByUrnWhenMigratedCaseHasTheSameUrn() {
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
        stubGetOrganisationUnitsReturnsMag("B04NM04");
        stubGetOrganisationUnitsReturnsMag("B02NM03");
        stubGetOrganisationUnitWithOneCourtroom();
        stubOffencesForOffenceCodeWithEitherWayModeOfTrial();
        final String ejectedCaseId = givenSpiCaseAcceptedAndEjected();
        givenLibraMigratedCaseRecorded();
        // wait until the migrated case is in the viewstore, so the lookup below sees both cases
        pollForResponse(format("/cases/%s", caseId), GET_CASE_DETAILS, USER_ID, status().is(OK),
                withJsonPath("$.caseId", is(caseId)));

        pollForResponse(format("/cases?prosecutionCaseReference=%s", caseUrn), GET_CASE_DETAILS_BY_PROSECUTION_CASE_REF, USER_ID, status().is(OK),
                withJsonPath("$.caseId", is(ejectedCaseId)));
    }

    @Test
    public void shouldAddSpiDefendantsToMigratedCaseAndNotToEjectedCaseWithSameUrn() {
        stubReferenceDataForSpiMessage();
        final String ejectedCaseId = givenSpiCaseAcceptedAndEjected();
        givenLibraMigratedCaseRecorded();
        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();

        final List<String> spiDefendantIds = sendSpiMessage(initiateCCProsecutionHelper, 2);

        thenDefendantsAddedToExistingProgressionCase(initiateCCProsecutionHelper, spiDefendantIds);
        assertThat(findAll(postRequestedFor(urlMatching(ADD_DEFENDANT_TO_COURT_PROCEEDING))
                .withRequestBody(containing(ejectedCaseId))).size(), is(0));
    }

    private JsonObject withFutureChargeDateOnFirstOffence(final String payload) {
        final JsonObject prosecution = Json.createReader(new StringReader(payload)).readObject();
        final JsonObject defendant = prosecution.getJsonArray("defendants").getJsonObject(0);
        final JsonObject offence = defendant.getJsonArray("offences").getJsonObject(0);
        return createObjectBuilder(prosecution)
                .add("defendants", createArrayBuilder().add(createObjectBuilder(defendant)
                        .add("offences", createArrayBuilder().add(createObjectBuilder(offence)
                                .add("chargeDate", LocalDate.now().plusYears(1).toString())))))
                .build();
    }

    private static String chargeDateCorrection(final String defendantId, final String offenceId) {
        return createObjectBuilder()
                .add("defendants", createArrayBuilder().add(createObjectBuilder()
                        .add("id", defendantId)
                        .add("errors", createArrayBuilder().add(createObjectBuilder()
                                .add("fieldName", "offence_chargeDate")
                                .add("id", offenceId)
                                .add("value", "2018-12-04")))))
                .build()
                .toString();
    }

    private void stubReferenceDataForSpiMessage() {
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
        stubGetOrganisationUnitsReturnsMag("B04NM04");
        stubGetOrganisationUnitsReturnsMag("B02NM03");
        stubGetOrganisationUnitWithOneCourtroom();
        stubOffencesForOffenceCodeWithEitherWayModeOfTrial();
        stubForAddDefendantsToCourtProceeding();
    }

    private List<String> sendSpiMessage(final InitiateCCProsecutionHelper initiateCCProsecutionHelper, final int numberOfDefendants) {
        final String firstDefendantId = randomUUID().toString();
        final String secondDefendantId = randomUUID().toString();
        initiateCCProsecutionHelper.initiateCCProsecution(spiPayload(numberOfDefendants, firstDefendantId, "SPI-DEF-" + RandomStringUtils.secure().nextAlphanumeric(6), secondDefendantId));
        return numberOfDefendants == 1 ? List.of(firstDefendantId) : List.of(firstDefendantId, secondDefendantId);
    }

    private String spiPayload(final int numberOfDefendants, final String firstDefendantId, final String firstDefendantReference, final String secondDefendantId) {
        final String payload = readFile("command-json/prosecutioncasefile.command.initiate-cc-prosecution.json")
                .replace("CASE-ID", caseId)
                .replace("CASE-URN", caseUrn)
                .replace("DEFENDANT_ID1", firstDefendantId)
                .replace("DEFENDANT_REFERENCE1", firstDefendantReference)
                .replace("DEFENDANT_ID2", secondDefendantId)
                .replace("DEFENDANT_REFERENCE2", "SPI-DEF-" + RandomStringUtils.secure().nextAlphanumeric(6))
                .replace("OFFENCE_ID1", randomUUID().toString())
                .replace("OFFENCE_ID2", randomUUID().toString())
                .replace("INITIATION_CODE", "C")
                .replace("CASE_MARKER", CASE_MARKER_CODE)
                .replace("DATE_RECEIVED", LocalDate.now().toString())
                .replace("EXTERNAL_ID", randomUUID().toString());
        return numberOfDefendants == 1 ? withFirstDefendantOnly(payload) : payload;
    }

    private static String withFirstDefendantOnly(final String payload) {
        final JsonObject prosecution = Json.createReader(new StringReader(payload)).readObject();
        return createObjectBuilder(prosecution)
                .add("defendants", createArrayBuilder().add(prosecution.getJsonArray("defendants").get(0)))
                .build()
                .toString();
    }

    private void thenDefendantsAddedToExistingProgressionCase(final InitiateCCProsecutionHelper initiateCCProsecutionHelper, final List<String> spiDefendantIds) {
        final Optional<JsonEnvelope> defendantsAdded = initiateCCProsecutionHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_DEFENDANT_ADDED,
                isJson(withJsonPath("$.caseId", is(caseId))));
        assertThat(defendantsAdded.isPresent(), is(true));
        assertThat(defendantsAdded.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_DEFENDANT_ADDED), payload().isJson(allOf(
                withJsonPath("caseId", is(caseId)),
                withJsonPath("channel", is("SPI")),
                withJsonPath("$.defendants[*].id", containsInAnyOrder(spiDefendantIds.toArray()))
        ))));

        assertThat(initiateCCProsecutionHelper.retrieveMessageWithMatchers(PUBLIC_PROSECUTIONCASEFILE_PROSECUTION_DEFENDANTS_ADDED,
                isJson(withJsonPath("$.caseId", is(caseId)))).isPresent(), is(true));

        await().timeout(35, SECONDS)
                .pollInterval(500, MILLISECONDS)
                .until(() -> findAll(postRequestedFor(urlMatching(ADD_DEFENDANT_TO_COURT_PROCEEDING))
                        .withRequestBody(containing(caseId))).size(), is(not(0)));

        assertThat(findAll(postRequestedFor(urlMatching(INITIATE_COURT_PROCEEDINGS_COMMAND))
                .withRequestBody(containing(caseId))).size(), is(0));
    }

    private String givenSpiCaseAcceptedAndEjected() {
        final String ejectedCaseId = randomUUID().toString();
        final String spiPayload = readFile("command-json/prosecutioncasefile.command.initiate-cc-prosecution.json")
                .replace("CASE-ID", ejectedCaseId)
                .replace("CASE-URN", caseUrn)
                .replace("DEFENDANT_ID1", randomUUID().toString())
                .replace("DEFENDANT_REFERENCE1", asn)
                .replace("DEFENDANT_ID2", randomUUID().toString())
                .replace("DEFENDANT_REFERENCE2", randomUUID().toString())
                .replace("OFFENCE_ID1", randomUUID().toString())
                .replace("OFFENCE_ID2", randomUUID().toString())
                .replace("INITIATION_CODE", "C")
                .replace("CASE_MARKER", CASE_MARKER_CODE)
                .replace("DATE_RECEIVED", LocalDate.now().toString())
                .replace("EXTERNAL_ID", randomUUID().toString());

        final InitiateCCProsecutionHelper initiateCCProsecutionHelper = new InitiateCCProsecutionHelper();
        initiateCCProsecutionHelper.initiateCCProsecution(spiPayload);
        assertThat(initiateCCProsecutionHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_CC_PROSECUTION_RECEIVED,
                isJson(withJsonPath("$.prosecutionWithReferenceData.prosecution.caseDetails.caseId", is(ejectedCaseId)))).isPresent(), is(true));

        sendPublicEvent(PUBLIC_PROGRESSION_CASE_CREATED_EVENT, "stub-data/public.progression.prosecution-case-created.json", ejectedCaseId);
        assertThat(initiateCCProsecutionHelper.retrieveMessageWithMatchers(EVENT_SELECTOR_CASE_CREATED_SUCCESSFULLY,
                isJson(withJsonPath("$.caseId", is(ejectedCaseId)))).isPresent(), is(true));

        final JmsMessageConsumerClient caseEjectedConsumer = newPrivateJmsMessageConsumerClientProvider(CONTEXT_NAME)
                .withEventNames(EVENT_SELECTOR_CASE_EJECTED)
                .getMessageConsumerClient();
        sendPublicEvent(PUBLIC_CASE_IS_EJECTED, "stub-data/public.progression.events.case-or-application-ejected.json", ejectedCaseId);
        final Optional<JsonEnvelope> caseEjected = caseEjectedConsumer.retrieveMessageAsJsonEnvelope(RETRIEVE_TIMEOUT);
        assertThat(caseEjected.isPresent(), is(true));
        assertThat(caseEjected.get().payloadAsJsonObject().getString("caseId"), is(ejectedCaseId));

        return ejectedCaseId;
    }

    private void givenLibraMigratedCaseRecorded() {
        final JmsMessageConsumerClient migratedCaseRecordedConsumer = newPrivateJmsMessageConsumerClientProvider(CONTEXT_NAME)
                .withEventNames(EVENT_SELECTOR_MIGRATED_CASE_RECORDED)
                .getMessageConsumerClient();

        sendPublicEvent(PUBLIC_PROGRESSION_CASE_CREATED_EVENT, "stub-data/public.progression.prosecution-case-created-libra.json",
                caseId, caseUrn, defendantId, asn, randomUUID().toString());

        final Optional<JsonEnvelope> migratedCaseRecorded = migratedCaseRecordedConsumer.retrieveMessageAsJsonEnvelope(RETRIEVE_TIMEOUT);
        assertThat(migratedCaseRecorded.isPresent(), is(true));
        assertThat(migratedCaseRecorded.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_MIGRATED_CASE_RECORDED), payload().isJson(allOf(
                withJsonPath("caseId", is(caseId)),
                withJsonPath("prosecutionCaseReference", is(caseUrn)),
                withJsonPath("migrationSourceSystemName", is("LIBRA")),
                withJsonPath("migrationSourceSystemCaseIdentifier", is("LIB-IT-0001")),
                withJsonPath("defendants[0].id", is(defendantId)),
                withJsonPath("defendants[0].asn", is(asn)),
                withJsonPath("defendants[0].firstName", is("Harry")),
                withJsonPath("defendants[0].lastName", is("Kane Junior")),
                withJsonPath("defendants[0].offences[0].offenceWording", is("No Travel Card")),
                withJsonPath("initiationCode", is("C")),
                withJsonPath("originatingOrganisation", is("G01FT01AB")),
                withJsonPath("prosecutor.prosecutingAuthority", is("TFL"))
        ))));
    }

    private String givenLibraMigratedCaseWithTwoDefendantsRecorded() {
        final String secondDefendantId = randomUUID().toString();
        final String secondAsn = "LIBRA-ASN-" + RandomStringUtils.secure().nextAlphanumeric(6);
        final JmsMessageConsumerClient migratedCaseRecordedConsumer = newPrivateJmsMessageConsumerClientProvider(CONTEXT_NAME)
                .withEventNames(EVENT_SELECTOR_MIGRATED_CASE_RECORDED)
                .getMessageConsumerClient();

        sendPublicEvent(PUBLIC_PROGRESSION_CASE_CREATED_EVENT, "stub-data/public.progression.prosecution-case-created-libra-two-defendants.json",
                caseId, caseUrn, defendantId, asn, secondDefendantId, secondAsn, randomUUID().toString(), randomUUID().toString());

        final Optional<JsonEnvelope> migratedCaseRecorded = migratedCaseRecordedConsumer.retrieveMessageAsJsonEnvelope(RETRIEVE_TIMEOUT);
        assertThat(migratedCaseRecorded.isPresent(), is(true));
        assertThat(migratedCaseRecorded.get(), jsonEnvelope(metadata().withName(EVENT_SELECTOR_MIGRATED_CASE_RECORDED), payload().isJson(allOf(
                withJsonPath("caseId", is(caseId)),
                withJsonPath("defendants[0].id", is(defendantId)),
                withJsonPath("defendants[0].asn", is(asn)),
                withJsonPath("defendants[1].id", is(secondDefendantId)),
                withJsonPath("defendants[1].asn", is(secondAsn)),
                withJsonPath("defendants[1].lastName", is("Second Migrated"))
        ))));
        return secondDefendantId;
    }
}
