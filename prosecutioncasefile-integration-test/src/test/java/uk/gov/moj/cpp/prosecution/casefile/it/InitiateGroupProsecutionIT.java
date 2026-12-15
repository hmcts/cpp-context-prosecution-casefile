package uk.gov.moj.cpp.prosecution.casefile.it;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.justice.services.common.converter.LocalDates;
import uk.gov.moj.cpp.prosecution.casefile.helper.InitiateGroupProsecutionHelper;
import javax.json.JsonArray;
import javax.json.JsonObject;
import javax.json.JsonValue;
import uk.gov.justice.services.messaging.JsonEnvelope;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import org.json.JSONArray;
import org.json.JSONObject;

import static java.util.Arrays.asList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static uk.gov.justice.services.messaging.JsonObjects.createArrayBuilder;
import static uk.gov.justice.services.messaging.JsonObjects.createObjectBuilder;
import static org.apache.commons.lang3.RandomStringUtils.randomAlphanumeric;
import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static uk.gov.justice.services.messaging.JsonEnvelope.envelopeFrom;
import static uk.gov.justice.services.messaging.JsonEnvelope.metadataBuilder;
import static org.apache.http.HttpStatus.SC_CONFLICT;
import static org.apache.http.HttpStatus.SC_INTERNAL_SERVER_ERROR;
import static org.apache.http.HttpStatus.SC_OK;
import static uk.gov.moj.cpp.prosecution.casefile.helper.WiremockTestHelper.createCommonMockEndpoints;
import static uk.gov.moj.cpp.prosecution.casefile.stub.CaseManagementStub.createGroupCaseRequestsFor;
import static uk.gov.moj.cpp.prosecution.casefile.stub.CaseManagementStub.stubCreateGroupCase;
import static uk.gov.moj.cpp.prosecution.casefile.stub.CaseManagementStub.waitForCreateGroupCaseRequest;
import static uk.gov.moj.cpp.prosecution.casefile.stub.DocumentGeneratorStub.stubDocumentCreate;
import static uk.gov.moj.cpp.prosecution.casefile.stub.FeatureToggleStub.setFeatureToggle;
import static uk.gov.moj.cpp.prosecution.casefile.stub.MaterialStub.stubForUploadFileCommand;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubCaseExistByCaseUrnList;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubCaseExistByCaseUrnListNoneUsed;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubForAddCourtDocument;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.verifyCaseExistByCaseUrnListRequestedFor;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubForInitiateCourtProceedings;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubForInitiateCourtProceedingsForApplication;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ProgressionStub.stubForQueryApplication;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataOffencesStub.stubOffencesForOffenceCodeForGroupCases;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubApplicationTypes;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetCaseMarkersWithCode;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetCustodyStatuses;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetHearingTypes;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetObservedEthnicities;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetOrganisationUnits;
import static uk.gov.moj.cpp.prosecution.casefile.stub.ReferenceDataStub.stubGetSelfDefinedEthnicities;
import static uk.gov.moj.cpp.prosecution.casefile.stub.TestUtils.readFile;

public class InitiateGroupProsecutionIT extends BaseIT {
    private static final String CASE_MARKER_CODE = "ABC";
    private static final String PUBLIC_COURT_APPLICATION_SUMMONS_APPROVED = "public.progression.court-application-summons-approved";
    private static final String PUBLIC_COURT_APPLICATION_SUMMONS_REJECTED = "public.progression.court-application-summons-rejected";
    private static final String PUBLIC_GROUP_PROSECUTION_CASES_CREATED = "public.progression.group-prosecution-cases-created";
    private static final String CREATE_GROUP_CASE_FEATURE = "create-or-result-bulk-complaints-lists";
    private static final String CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE = "command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-without-payment-reference.json";
    private static final String PAYMENT_REFERENCE = "PBA0012345";

    private UUID groupId;
    private UUID externalId;
    private UUID caseId1;
    private UUID caseId2;
    private UUID caseId3;
    private String caseUrn1;
    private String caseUrn2;
    private String caseUrn3;
    private String defendantId1;
    private String defendantId2;
    private String defendantId3;
    private String offenceId1;
    private String offenceId2;
    private String offenceId3;

    @BeforeAll
    public static void setUpOnce() {
        createCommonMockEndpoints();
        stubWiremocks();
    }

    @BeforeEach
    public void setUp() {
        groupId = randomUUID();
        caseId1 = randomUUID();
        caseId2 = randomUUID();
        caseId3 = randomUUID();
        caseUrn1 = randomAlphanumeric(10);
        caseUrn2 = randomAlphanumeric(10);
        caseUrn3 = randomAlphanumeric(10);
        defendantId1 = randomUUID().toString();
        defendantId2 = randomUUID().toString();
        defendantId3 = randomUUID().toString();
        offenceId1 = randomUUID().toString();
        offenceId2 = randomUUID().toString();
        offenceId3 = randomUUID().toString();
        externalId = randomUUID();
        // CAD-1850: every group that reaches group-cases-received calls case management first,
        // when the CAD-1874 toggle is on
        stubCreateGroupCase(SC_OK);
        setFeatureToggle(CREATE_GROUP_CASE_FEATURE, true);
        // CAD-1997: summons groups now ask progression which URNs are already used; default to none so existing
        // scenarios are unaffected (the lookup is fail-closed, so a missing stub would block every summons group)
        stubCaseExistByCaseUrnListNoneUsed();
    }

    @AfterAll
    public static void tearDownOnce() {
        // leave the toggle off (the default) for any IT that runs after this one
        setFeatureToggle(CREATE_GROUP_CASE_FEATURE, false);
    }


    private static void stubWiremocks() {
        stubApplicationTypes();
        stubGetOrganisationUnits();
        stubGetCaseMarkersWithCode(CASE_MARKER_CODE);
        stubGetSelfDefinedEthnicities();
        stubGetObservedEthnicities();
        stubForInitiateCourtProceedings();
        stubGetHearingTypes();
        stubGetCustodyStatuses();
        stubOffencesForOffenceCodeForGroupCases();
        stubForInitiateCourtProceedingsForApplication();
        stubDocumentCreate("PDF Document");
        stubForUploadFileCommand();
        stubForAddCourtDocument();
    }

    @Test
    public void shouldInitiateCourtProceedingsForApplication() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json");
        final String payload = replaceValues(staticPayLoad, "S"); //"S" = SUMMONS
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        initiateGroupProsecutionHelper.thenPrivateGroupIdRecorderdForSummonsApplicationEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForApplicationCommand();
        // fee status and payment reference as submitted for the master case
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForApplicationCommandHasCivilFee(caseId1.toString(), "OUTSTANDING", "payment_reference_number");
        initiateGroupProsecutionHelper.verifyCreateDocumentCalled(asList("dateReceived"));
        initiateGroupProsecutionHelper.verifyUploadMaterialCommandCalled();
        initiateGroupProsecutionHelper.verifyAddCourtDocumentCalled(caseId1.toString());

        final JsonEnvelope parkedForSummonsApplicationApprovalEvent = initiateGroupProsecutionHelper.thenPublicGroupParkedForSummonsApplicationApprovalEventShouldBeRaised();
        assertThat(parkedForSummonsApplicationApprovalEvent.payloadAsJsonObject().getString("channel"), is("CIVIL"));
        assertThat(parkedForSummonsApplicationApprovalEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));

        final UUID applicationId = randomUUID();
        stubForQueryApplication(applicationId);
        sendPublicEventCourtApplicationSummonsApproved(caseId1, applicationId);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());

        // group-submission-approved fires as soon as GroupCasesReceived is raised (i.e. as soon as
        // the box approves the summons application) — it does not wait for Progression's later
        // group-prosecution-cases-created confirmation.
        final JsonEnvelope submissionApprovedEvent = initiateGroupProsecutionHelper.thenPublicGroupSubmissionApprovedEventShouldBeRaised();
        assertThat(submissionApprovedEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));
    }


    @Test
    public void shouldRejectCourtProceedingsForApplication() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json");
        final String payload = replaceValues(staticPayLoad, "S");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        initiateGroupProsecutionHelper.thenPrivateGroupIdRecorderdForSummonsApplicationEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForApplicationCommand();
        initiateGroupProsecutionHelper.verifyCreateDocumentCalled(asList("dateReceived"));
        initiateGroupProsecutionHelper.verifyUploadMaterialCommandCalled();
        initiateGroupProsecutionHelper.verifyAddCourtDocumentCalled(caseId1.toString());
        initiateGroupProsecutionHelper.thenPublicGroupParkedForSummonsApplicationApprovalEventShouldBeRaised();

        sendPublicEventCourtApplicationSummonsRejected(caseId1, randomUUID());

        // The SA/SR box-rejection path now raises only group-submission-rejected — group-prosecution-rejected
        // is reserved for business-validation failures at initial submission (a different rejection reason).
        final JsonEnvelope submissionRejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupSubmissionRejectedEventShouldBeRaised();
        assertThat(submissionRejectedEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));
    }

    @Test
    public void shouldInitiateCourtProceedingsForGroupCases() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json");
        final String payload = replaceValues(staticPayLoad, "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());
    }

    @Test
    void shouldUseSuppliedOffenceLegislationOnGroupCasesSummonsDocument() {
        final String legislation = "Contrary to section 1 in accordance with Regulation X";
        final String payload = replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "S") //"S" = SUMMONS
                .replace("\"offenceWording\": \"TV Licence not paid\",",
                        "\"offenceWording\": \"TV Licence not paid\",\n\"offenceLegislation\": \"" + legislation + "\",");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();

        initiateGroupProsecutionHelper.verifyGroupCasesSummonsDocumentHasLegislation(legislation);
    }

    // paymentReference is optional for civil bulk cases, the same as for a single civil case
    @Test
    void shouldInitiateCourtProceedingsForApplicationWithOutstandingFeeWhenPaymentReferenceIsNotPassed() {
        final String payload = replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "S"); //"S" = SUMMONS
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForApplicationCommandHasCivilFee(caseId1.toString(), "OUTSTANDING", null);
        initiateGroupProsecutionHelper.verifyGroupCasesSummonsDocumentHasFee("OUTSTANDING", null);
        initiateGroupProsecutionHelper.verifyAddCourtDocumentCalled(caseId1.toString());

        final JsonEnvelope parkedForSummonsApplicationApprovalEvent = initiateGroupProsecutionHelper.thenPublicGroupParkedForSummonsApplicationApprovalEventShouldBeRaised();
        assertThat(parkedForSummonsApplicationApprovalEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));
    }

    @Test
    void shouldInitiateCourtProceedingsForApplicationWithSatisfiedFeeWhenPaymentReferenceIsPassed() {
        final String payload = withPaymentReference(replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "S"), PAYMENT_REFERENCE); //"S" = SUMMONS
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForApplicationCommandHasCivilFee(caseId1.toString(), "SATISFIED", PAYMENT_REFERENCE);
        initiateGroupProsecutionHelper.verifyGroupCasesSummonsDocumentHasFee("SATISFIED", PAYMENT_REFERENCE);
        initiateGroupProsecutionHelper.verifyAddCourtDocumentCalled(caseId1.toString());
    }

    @Test
    void shouldInitiateCourtProceedingsForGroupCasesWithOutstandingInitialFeeWhenPaymentReferenceIsNotPassed() {
        final String payload = replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommandHasInitialFee(caseId1.toString(), "OUTSTANDING", null);
    }

    @Test
    void shouldInitiateCourtProceedingsForGroupCasesWithSatisfiedInitialFeeWhenPaymentReferenceIsPassed() {
        final String payload = withPaymentReference(replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "O"), PAYMENT_REFERENCE);
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommandHasInitialFee(caseId1.toString(), "SATISFIED", PAYMENT_REFERENCE);
    }

    // paymentReference is optional for every group prosecution, but the group flow only accepts civil defendants,
    // so a criminal group is rejected by business validation whether or not a payment reference is passed
    @Test
    void shouldRejectCriminalGroupCasesWhenPaymentReferenceIsPassed() {
        final String payload = asCriminal(withPaymentReference(replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "O"), PAYMENT_REFERENCE));
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));
    }

    @Test
    void shouldRejectCriminalGroupCasesWhenPaymentReferenceIsNotPassed() {
        final String payload = asCriminal(replaceValues(readFile(CIVIL_GROUP_PROSECUTION_WITHOUT_PAYMENT_REFERENCE), "O"));
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));
    }

    @Test
    void shouldCreateGroupCaseInCaseManagementThenInitiateCourtProceedingsForGroupCases() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        final LoggedRequest createGroupCase = waitForCreateGroupCaseRequest(groupId);
        assertThat(createGroupCase.getHeader("CJSCPPUID").isEmpty(), is(false));
        final JSONObject body = new JSONObject(createGroupCase.getBodyAsString());
        assertThat(body.getString("groupId"), is(groupId.toString()));
        assertThat(body.getInt("caseCount"), is(3));
        assertThat(body.getJSONObject("leadCase").getString("leadCaseId"), is(caseId1.toString()));
        assertThat(body.getJSONObject("leadCase").getString("caseUrn"), is(caseUrn1));
        assertThat(body.getString("dateOfHearing"), is("2050-02-04"));
        assertThat(body.getString("courtHearingLocation"), is("C55BN00"));
        assertThat(body.has("courtCentreId"), is(true));
        assertThat(body.getString("prosecutingAuthority"), is("GAFTL00"));
        assertThat(body.getString("prosecutingAuthorityName"), is("Transport for London"));
        assertThat(body.getString("offenceType"), is("Obstruct person executing search warrant for TV receiver"));
        assertThat(body.getString("resultingIntent"), is("GRANT"));

        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());
    }

    @Test
    void shouldInitiateCourtProceedingsForGroupCasesWhenCaseManagementAlreadyHasTheGroup() {
        stubCreateGroupCase(SC_CONFLICT);
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        waitForCreateGroupCaseRequest(groupId);
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());
    }

    @Test
    void shouldNotInitiateCourtProceedingsForGroupCasesWhenCaseManagementFails() throws InterruptedException {
        stubCreateGroupCase(SC_INTERNAL_SERVER_ERROR);
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        waitForCreateGroupCaseRequest(groupId);
        initiateGroupProsecutionHelper.verifyNoInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString(), 15);
    }

    @Test
    void shouldNotCallCaseManagementButStillInitiateCourtProceedingsForGroupCasesWhenToggleIsOff() {
        setFeatureToggle(CREATE_GROUP_CASE_FEATURE, false);
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        // case management would be called before the Progression command, so once the command is seen
        // no case management request can still be on its way for this group
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());
        assertThat(createGroupCaseRequestsFor(groupId).isEmpty(), is(true));
    }

    @Test
    void shouldInitiateCourtProceedingsForGroupCasesForMandatoryValuesOnly() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution-mandatory-values-only.json");
        final String payload = replaceValues(staticPayLoad, "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());
    }

    @Test
    void shouldRaiseGroupProsecutionRejectedForCivilCaseWithMoreThanOneDefendant() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-with-multiple-defendants.json");
        final String payload = replaceValues(staticPayLoad, "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().get("groupCaseErrors").toString(),
                containsString("MORE_THAN_ONE_DEFENDANT_PER_PROSECUTION_CASE"));
    }

    @Test
    public void shouldRaiseGroupProsecutionRejectedWhenValidationFails() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution-with-one-case.json");
        final String payload = replaceValues(staticPayLoad, "S");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
    }

    @Test
    void shouldRejectSummonsGroupWhenCaseUrnAlreadyUsedInCp() {
        // CAD-1997: progression reports case 1's URN as already used by an existing case
        stubCaseExistByCaseUrnList(Set.of(caseUrn1));
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "S");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(duplicatedProsecutionCaseReferences(rejectedEvent), contains(caseUrn1));
        // PCF really asked progression about the submitted URNs (upper-cased, comma-separated)
        verifyCaseExistByCaseUrnListRequestedFor(caseUrn1);
        verifyCaseExistByCaseUrnListRequestedFor(caseUrn3);
    }

    /**
     * CAD-1997: when progression's case-exist-by-caseurn-list reports several URNs as used by existing cases, PCF must
     * report one DUPLICATED_PROSECUTION case error per used URN and none for the new one. Reuse of an existing summons
     * application's (master) URN is detected by PCF itself, not by progression: see spec 002 Part C and research.md R15.
     */
    @Test
    void shouldRejectSummonsGroupWithSeveralCaseUrnsUsedByExistingCases() {
        stubCaseExistByCaseUrnList(Set.of(caseUrn1, caseUrn2));
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "S");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();

        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);

        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(duplicatedProsecutionCaseReferences(rejectedEvent), containsInAnyOrder(caseUrn1, caseUrn2));
    }

    /**
     * CAD-1997 Part C: a second summons application whose master (first) case reuses the URN of an existing summons
     * application is rejected at creation. staging-civil maps the same URN to the same case id, so the second group's
     * master carries application A's master case id. Progression reports nothing as used (default stub), so the
     * rejection comes from PCF's own master-case check.
     */
    @Test
    void shouldRejectSummonsGroupWhoseMasterUrnIsUsedByAPendingSummonsApplication() {
        givenSummonsApplicationCreatedForMasterUrn();

        final JsonEnvelope rejectedEvent = submitSecondSummonsGroupReusingTheMasterUrn();

        assertThat(duplicatedProsecutionCaseReferences(rejectedEvent), contains(caseUrn1));
    }

    @Test
    void shouldRejectSummonsGroupWhoseMasterUrnIsUsedByARejectedSummonsApplication() {
        givenSummonsApplicationCreatedForMasterUrn();
        final InitiateGroupProsecutionHelper rejectionListener = new InitiateGroupProsecutionHelper();
        sendPublicEventCourtApplicationSummonsRejected(caseId1, randomUUID());
        rejectionListener.thenPublicGroupSubmissionRejectedEventShouldBeRaised();

        final JsonEnvelope rejectedEvent = submitSecondSummonsGroupReusingTheMasterUrn();

        assertThat(duplicatedProsecutionCaseReferences(rejectedEvent), contains(caseUrn1));
    }

    private void givenSummonsApplicationCreatedForMasterUrn() {
        final InitiateGroupProsecutionHelper firstApplication = new InitiateGroupProsecutionHelper();
        firstApplication.initiateGroupProsecution(replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "S"));
        firstApplication.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        firstApplication.thenPrivateGroupIdRecorderdForSummonsApplicationEventShouldBeRaised();
    }

    // same master case id and URN (case 1), everything else new: a different group, submission, members and defendants
    private JsonEnvelope submitSecondSummonsGroupReusingTheMasterUrn() {
        groupId = randomUUID();
        externalId = randomUUID();
        caseId2 = randomUUID();
        caseId3 = randomUUID();
        caseUrn2 = randomAlphanumeric(10);
        caseUrn3 = randomAlphanumeric(10);
        defendantId1 = randomUUID().toString();
        defendantId2 = randomUUID().toString();
        defendantId3 = randomUUID().toString();
        offenceId1 = randomUUID().toString();
        offenceId2 = randomUUID().toString();
        offenceId3 = randomUUID().toString();

        final InitiateGroupProsecutionHelper secondApplication = new InitiateGroupProsecutionHelper();
        secondApplication.initiateGroupProsecution(replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "S"));
        return secondApplication.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
    }

    private static List<String> duplicatedProsecutionCaseReferences(final JsonEnvelope rejectedEvent) {
        final JsonArray caseErrors = rejectedEvent.payloadAsJsonObject().getJsonArray("caseErrors");
        final List<String> caseReferences = new ArrayList<>();
        caseErrors.getValuesAs(JsonObject.class).stream()
                .filter(caseError -> caseError.getJsonArray("problems").getValuesAs(JsonObject.class).stream()
                        .anyMatch(problem -> "DUPLICATED_PROSECUTION".equals(problem.getString("code"))))
                .forEach(caseError -> caseReferences.add(caseError.getString("prosecutorCaseReference")));
        return caseReferences;
    }

    @Test
    void shouldPassSummonsApprovedOutcomeToProgressionWhenCivilGroupSummonsApplicationApproved() {
        final String prosecutorEmailAddress = "prosecutor@example.com";
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = parkCivilGroupForSummonsApplicationApproval();

        final UUID applicationId = randomUUID();
        stubForQueryApplication(applicationId, true);
        sendPublicEventCourtApplicationSummonsApproved(caseId1, applicationId, prosecutorEmailAddress);

        final JsonObject groupCasesReceived = initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised().payloadAsJsonObject();
        assertThat(groupCasesReceived.getJsonObject("summonsApprovedOutcome").getString("prosecutorEmailAddress"), is(prosecutorEmailAddress));

        final JSONArray listDefendantRequests = getListDefendantRequestsSentToProgression(initiateGroupProsecutionHelper);
        assertThat(listDefendantRequests.length() > 0, is(true));
        for (int i = 0; i < listDefendantRequests.length(); i++) {
            assertThat(listDefendantRequests.getJSONObject(i).getJSONObject("summonsApprovedOutcome").getString("prosecutorEmailAddress"), is(prosecutorEmailAddress));
        }
    }

    @Test
    void shouldNotPassSummonsApprovedOutcomeToProgressionWhenNonCivilGroupSummonsApplicationApproved() {
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = parkCivilGroupForSummonsApplicationApproval();

        final UUID applicationId = randomUUID();
        stubForQueryApplication(applicationId, false);
        sendPublicEventCourtApplicationSummonsApproved(caseId1, applicationId, "prosecutor@example.com");

        final JsonObject groupCasesReceived = initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised().payloadAsJsonObject();
        assertThat(groupCasesReceived.containsKey("summonsApprovedOutcome"), is(false));

        final JSONArray listDefendantRequests = getListDefendantRequestsSentToProgression(initiateGroupProsecutionHelper);
        assertThat(listDefendantRequests.length() > 0, is(true));
        for (int i = 0; i < listDefendantRequests.length(); i++) {
            assertThat(listDefendantRequests.getJSONObject(i).has("summonsApprovedOutcome"), is(false));
        }
    }

    @Test
    void shouldUseFeeDetailsEditedOnSummonsApplicationForAllGroupCasesWhenCivilGroupSummonsApplicationApproved() {
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = parkCivilGroupForSummonsApplicationApproval();

        final UUID applicationId = randomUUID();
        stubForQueryApplication(applicationId, true, "{\"feeStatus\": \"PAYMENT_UNDERTAKING_MADE\", \"paymentReference\": \"Paid123\", "
                + "\"contestedFeeStatus\": \"SATISFIED\", \"contestedPaymentReference\": \"ContPaid123\"}");
        sendPublicEventCourtApplicationSummonsApproved(caseId1, applicationId, "prosecutor@example.com");

        final JsonObject groupCasesReceived = initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised().payloadAsJsonObject();
        assertThat(groupCasesReceived.getJsonObject("courtApplicationPayment").getString("paymentReference"), is("Paid123"));

        final JSONArray prosecutionCases = initiateGroupProsecutionHelper.getInitiateCourtProceedingsForGroupCasesCommandPayload(caseId1.toString())
                .getJSONObject("courtReferral")
                .getJSONArray("prosecutionCases");
        assertThat(prosecutionCases.length() > 1, is(true));
        for (int i = 0; i < prosecutionCases.length(); i++) {
            final JSONArray civilFees = prosecutionCases.getJSONObject(i).getJSONArray("civilFees");
            final JSONObject initialFee = civilFees.getJSONObject(0);
            final JSONObject contestedFee = civilFees.getJSONObject(1);
            assertThat(initialFee.getString("feeType"), is("INITIAL"));
            assertThat(initialFee.getString("feeStatus"), is("PAYMENT_UNDERTAKING_MADE"));
            assertThat(initialFee.getString("paymentReference"), is("Paid123"));
            assertThat(contestedFee.getString("feeType"), is("CONTESTED"));
            assertThat(contestedFee.getString("feeStatus"), is("SATISFIED"));
            assertThat(contestedFee.getString("paymentReference"), is("ContPaid123"));
        }
    }

    private InitiateGroupProsecutionHelper parkCivilGroupForSummonsApplicationApproval() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json"), "S"); //"S" = SUMMONS
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        initiateGroupProsecutionHelper.thenPublicGroupParkedForSummonsApplicationApprovalEventShouldBeRaised();
        return initiateGroupProsecutionHelper;
    }

    private JSONArray getListDefendantRequestsSentToProgression(final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper) {
        return initiateGroupProsecutionHelper.getInitiateCourtProceedingsForGroupCasesCommandPayload(caseId1.toString())
                .getJSONObject("courtReferral")
                .getJSONArray("listHearingRequests")
                .getJSONObject(0)
                .getJSONArray("listDefendantRequests");
    }

    private void sendPublicEventCourtApplicationSummonsApproved(final UUID caseId, final UUID applicationId) {
        sendPublicEventCourtApplicationSummonsApproved(caseId, applicationId, "a");
    }

    private void sendPublicEventCourtApplicationSummonsApproved(final UUID caseId, final UUID applicationId, final String prosecutorEmailAddress) {
        final JsonObject payload = createObjectBuilder()
                .add("id", applicationId.toString())
                .add("prosecutionCaseId", caseId.toString())
                .add("summonsApprovedOutcome", createObjectBuilder()
                        .add("prosecutorCost", "1")
                        .add("prosecutorEmailAddress", prosecutorEmailAddress)
                        .add("summonsSuppressed", false)
                        .add("personalService", true))
                .build();

        sendPublicEvent(PUBLIC_COURT_APPLICATION_SUMMONS_APPROVED, envelopeFrom(metadataBuilder()
                .withId(randomUUID())
                .withName(PUBLIC_COURT_APPLICATION_SUMMONS_APPROVED)
                .withUserId(randomUUID().toString())
                .build(), payload));
    }

    private void sendPublicEventCourtApplicationSummonsRejected(final UUID caseId, final UUID applicationId) {
        final JsonObject payload = createObjectBuilder()
                .add("id", applicationId.toString())
                .add("prosecutionCaseId", caseId.toString())
                .add("summonsRejectedOutcome", createObjectBuilder()
                        .add("prosecutorEmailAddress", "a")
                        .add("reasons", createArrayBuilder().add("any reason")))
                .build();

        sendPublicEvent(PUBLIC_COURT_APPLICATION_SUMMONS_REJECTED, envelopeFrom(metadataBuilder()
                .withId(randomUUID())
                .withName(PUBLIC_COURT_APPLICATION_SUMMONS_REJECTED)
                .withUserId(randomUUID().toString())
                .build(), payload));
    }

    private void sendPublicEventGroupProsecutionCasesCreated(final UUID groupId) {
        final JsonObject payload = createObjectBuilder()
                .add("groupId", groupId.toString())
                .build();

        sendPublicEvent(PUBLIC_GROUP_PROSECUTION_CASES_CREATED, envelopeFrom(metadataBuilder()
                .withId(randomUUID())
                .withName(PUBLIC_GROUP_PROSECUTION_CASES_CREATED)
                .withUserId(randomUUID().toString())
                .build(), payload));
    }

    @Test
    public void shouldRaiseGroupSubmissionSucceededWhenGroupCasesCreationConfirmedForCivilGroupSummonsApplication() {
        final String staticPayLoad = readFile("command-json/prosecutioncasefile.command.initiate-group-prosecution.json");
        final String payload = replaceValues(staticPayLoad, "S"); //"S" = SUMMONS
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesParkedForApprovalEventShouldBeRaised();
        initiateGroupProsecutionHelper.thenPrivateGroupIdRecorderdForSummonsApplicationEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForApplicationCommand();
        initiateGroupProsecutionHelper.verifyCreateDocumentCalled(asList("dateReceived"));
        initiateGroupProsecutionHelper.verifyUploadMaterialCommandCalled();
        initiateGroupProsecutionHelper.verifyAddCourtDocumentCalled(caseId1.toString());
        initiateGroupProsecutionHelper.thenPublicGroupParkedForSummonsApplicationApprovalEventShouldBeRaised();

        final UUID applicationId = randomUUID();
        stubForQueryApplication(applicationId);
        sendPublicEventCourtApplicationSummonsApproved(caseId1, applicationId);
        initiateGroupProsecutionHelper.thenPrivateGroupCasesReceivedEventShouldBeRaised();
        initiateGroupProsecutionHelper.verifyInitiateCourtProceedingsForGroupCasesCommand(caseId1.toString());

        sendPublicEventGroupProsecutionCasesCreated(groupId);

        final JsonEnvelope groupSubmissionSucceededEvent = initiateGroupProsecutionHelper.thenPublicGroupSubmissionSucceededEventShouldBeRaised();
        assertThat(groupSubmissionSucceededEvent.payloadAsJsonObject().getString("groupId"), is(groupId.toString()));
    }

    @Test
    void shouldRaiseGroupProsecutionRejectedWhenCivilGroupCaseHasPastHearingDate() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-past-hearing-date.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().get("groupCaseErrors").toString(), containsString("DATE_OF_HEARING_IN_THE_PAST"));
    }

    /**
     * caseErrors on group-prosecution-rejected is now "one case-problem.json per case that failed
     * case-level validation", each tagged with THAT case's own prosecutorCaseReference, rather than
     * one flat merged list of problem.json objects for the whole submission.
     *
     * The fixture puts a distinct INVALID initiationCode on case 2 ("Z") and case 3 ("Y") while the
     * master case 1 keeps a valid one, so the assertion can prove three things at once:
     * only the failing cases appear, each is tagged with its own reference, and each carries only
     * its own problem values (no cross-case merging).
     */
    @Test
    void shouldTagEachCasesProblemsWithThatCasesOwnProsecutorCaseReferenceOnGroupProsecutionRejected() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-with-case-level-errors-on-multiple-cases.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();

        final JsonArray caseErrors = rejectedEvent.payloadAsJsonObject().getJsonArray("caseErrors");
        assertThat("expected one case-problem per failing case, got " + caseErrors, caseErrors.size(), is(2));

        final Map<String, JsonArray> problemsByCaseReference = new HashMap<>();
        for (final JsonValue caseError : caseErrors) {
            final JsonObject caseProblem = (JsonObject) caseError;
            problemsByCaseReference.put(caseProblem.getString("prosecutorCaseReference"), caseProblem.getJsonArray("problems"));
        }

        assertThat(problemsByCaseReference.keySet(), containsInAnyOrder(caseUrn2, caseUrn3));
        assertThat("the valid master case must not appear in caseErrors", problemsByCaseReference.containsKey(caseUrn1), is(false));

        assertCaseHasOnlyItsOwnInitiationCodeProblem(problemsByCaseReference.get(caseUrn2), "Z");
        assertCaseHasOnlyItsOwnInitiationCodeProblem(problemsByCaseReference.get(caseUrn3), "Y");
    }

    private void assertCaseHasOnlyItsOwnInitiationCodeProblem(final JsonArray problems, final String expectedInitiationCode) {
        assertThat("expected exactly one problem, got " + problems, problems.size(), is(1));
        final JsonObject problem = problems.getJsonObject(0);
        assertThat(problem.getString("code"), is("CASE_INITIATION_CODE_INVALID"));
        assertThat(problem.getJsonArray("values").getJsonObject(0).getString("value"), is(expectedInitiationCode));
    }

    /**
     * Covers the PENDING -> FAILED status transition for a civil group submission rejected for
     * OFFENCE_CODE_NOT_SUPPORTED (an offence code reference data doesn't recognise) — CPCI's
     * business-validation-failure scenario. Deliberately a single defendant/single case so the
     * unrelated more-than-one-defendant group rule does not fire. The defendant also carries an
     * unknown self-defined and observed ethnicity and a malformed email, which civil bulk now
     * validates like a single civil case (CAD-2042 Part E), so those defendant problems are reported too.
     */
    @Test
    void shouldRaiseGroupProsecutionRejectedWhenOffenceCodeIsNotSupportedOrDefendantDetailsAreInvalid() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-invalid-offence-code.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().getString("channel"), is("CIVIL"));
        // OFFENCE_CODE_NOT_SUPPORTED is a defendant/offence-level problem, so it is carried on
        // defendantErrors rather than caseErrors (which is reserved for case-level validation rules).
        assertDefendantErrorsForInvalidOffenceCodeAndDefendantDetails(rejectedEvent);
    }

    /**
     * Same business-validation-failure scenario as shouldRaiseGroupProsecutionRejectedWhenOffenceCodeIsNotSupportedOrDefendantDetailsAreInvalid
     * but for a civil SUMMONS submission (initiationCode "S") rather than a plain civil group case ("O") —
     * offence-code validation runs before the S/O initiation-code branch, so it should reject identically.
     */
    @Test
    void shouldRaiseGroupProsecutionRejectedWhenOffenceCodeIsNotSupportedOrDefendantDetailsAreInvalidForSummonsApplication() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-invalid-offence-code.json"), "S");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().getString("channel"), is("CIVIL"));
        assertDefendantErrorsForInvalidOffenceCodeAndDefendantDetails(rejectedEvent);
    }

    private static void assertDefendantErrorsForInvalidOffenceCodeAndDefendantDetails(final JsonEnvelope rejectedEvent) {
        final String defendantErrors = rejectedEvent.payloadAsJsonObject().get("defendantErrors").toString();
        assertThat(defendantErrors, containsString("OFFENCE_CODE_NOT_SUPPORTED"));
        assertThat(defendantErrors, containsString("DEFENDANT_SELF_DEFINED_ETHNICITY_INVALID"));
        assertThat(defendantErrors, containsString("DEFENDANT_OBSERVED_ETHNICITY_INVALID"));
        assertThat(defendantErrors, containsString("DEFENDANT_PRIMARY_EMAIL_ADDRESS_INVALID"));
    }

    @Test
    void shouldRaiseGroupProsecutionRejectedWhenCivilGroupCaseHasDuplicateUrn() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-duplicate-urn.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();
        assertThat(rejectedEvent.payloadAsJsonObject().get("groupCaseErrors").toString(), containsString("DUPLICATED_PROSECUTION"));
    }

    /**
     * groupCaseErrors on group-prosecution-rejected is now a list of case-problem.json entries (the same
     * wrapper shape as caseErrors) rather than a flat list of problem.json entries.
     *
     * Group-level problems belong to the submission as a whole, not to one case, so all of them are wrapped
     * in a single case-problem whose prosecutorCaseReference is null. The framework's ObjectMapper serialises
     * with NON_ABSENT inclusion, so a null prosecutorCaseReference means the key is omitted from the published
     * JSON altogether — hence the assertion that the key is simply not there.
     *
     * The duplicate-URN fixture puts the same prosecutorCaseReference on both cases in the group, which trips
     * the group-level DuplicateProsecutionReferenceValidationRule while both cases pass case-level validation.
     */
    @Test
    void shouldWrapGroupLevelProblemsInOneCaseProblemWithNoProsecutorCaseReferenceOnGroupProsecutionRejected() {
        final String payload = replaceValues(readFile("command-json/prosecutioncasefile.command.initiate-civil-group-prosecution-duplicate-urn.json"), "O");
        final InitiateGroupProsecutionHelper initiateGroupProsecutionHelper = new InitiateGroupProsecutionHelper();
        initiateGroupProsecutionHelper.initiateGroupProsecution(payload);
        final JsonEnvelope rejectedEvent = initiateGroupProsecutionHelper.thenPublicGroupProsecutionRejectedEventShouldBeRaised();

        final JsonArray groupCaseErrors = rejectedEvent.payloadAsJsonObject().getJsonArray("groupCaseErrors");
        assertThat("all group-level problems must be wrapped in exactly one case-problem, got " + groupCaseErrors,
                groupCaseErrors.size(), is(1));

        final JsonObject groupCaseError = groupCaseErrors.getJsonObject(0);
        assertThat("a group-level problem is not attributable to a single case, so prosecutorCaseReference must not be published: " + groupCaseError,
                groupCaseError.containsKey("prosecutorCaseReference"), is(false));
        assertThat("case-problem wrapper must carry only problems for group-level errors: " + groupCaseError,
                groupCaseError.keySet(), contains("problems"));

        final JsonArray problems = groupCaseError.getJsonArray("problems");
        assertThat("expected exactly one group-level problem, got " + problems, problems.size(), is(1));

        final JsonObject duplicateUrnProblem = problems.getJsonObject(0);
        assertThat(duplicateUrnProblem.getString("code"), is("DUPLICATED_PROSECUTION"));

        final JsonArray values = duplicateUrnProblem.getJsonArray("values");
        assertThat("expected the duplicated urn to be reported once, got " + values, values.size(), is(1));
        assertThat(values.getJsonObject(0).getString("key"), is(caseUrn1));
        assertThat(values.getJsonObject(0).getString("value"), is("2"));
    }

    // initiationCode "O" = OTHER (civil group case path), "S" = SUMMONS (summons application path)
    private static String withPaymentReference(final String payload, final String paymentReference) {
        final JSONObject initiateGroupProsecution = new JSONObject(payload);
        final JSONArray groupProsecutions = initiateGroupProsecution.getJSONArray("groupProsecutions");
        for (int i = 0; i < groupProsecutions.length(); i++) {
            groupProsecutions.getJSONObject(i).put("paymentReference", paymentReference);
        }
        return initiateGroupProsecution.toString();
    }

    private static String asCriminal(final String payload) {
        final JSONObject initiateGroupProsecution = new JSONObject(payload);
        final JSONArray groupProsecutions = initiateGroupProsecution.getJSONArray("groupProsecutions");
        for (int i = 0; i < groupProsecutions.length(); i++) {
            groupProsecutions.getJSONObject(i).put("isCivil", false);
        }
        return initiateGroupProsecution.toString();
    }

    private String replaceValues(final String payload, final String initiationCode) {
        return payload
                .replace("CASE_ID_1", this.caseId1.toString())
                .replace("CASE_ID_2", this.caseId2.toString())
                .replace("CASE_ID_3", this.caseId3.toString())
                .replace("CASE_URN_1", caseUrn1)
                .replace("CASE_URN_2", caseUrn2)
                .replace("CASE_URN_3", caseUrn3)
                .replace("DEFENDANT_ID_1", this.defendantId1)
                .replace("DEFENDANT_ID_2", this.defendantId2)
                .replace("DEFENDANT_ID_3", this.defendantId3)
                .replace("DEFENDANT_REFERENCE_1", this.defendantId1)
                .replace("DEFENDANT_REFERENCE_2", this.defendantId2)
                .replace("DEFENDANT_REFERENCE_3", this.defendantId3)
                .replace("OFFENCE_ID_1", this.offenceId1)
                .replace("OFFENCE_ID_2", this.offenceId2)
                .replace("OFFENCE_ID_3", this.offenceId3)
                .replaceAll("GROUP_ID", groupId.toString())
                .replaceAll("INITIATION_CODE", initiationCode)
                .replaceAll("DATE_RECEIVED", LocalDates.to(LocalDate.now()))
                .replaceAll("EXTERNAL_ID", this.externalId.toString());
    }
}
