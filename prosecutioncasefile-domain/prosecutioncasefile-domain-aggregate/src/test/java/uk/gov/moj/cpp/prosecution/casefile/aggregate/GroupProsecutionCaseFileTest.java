package uk.gov.moj.cpp.prosecution.casefile.aggregate;

import static java.util.Arrays.asList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.CoreMatchers.instanceOf;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile.INITIATION_CODE_CIVIL_CASE;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile.INITIATION_CODE_FOR_SUMMONS;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionReceiver.evaluate;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.justice.core.courts.CourtApplicationPayment;
import uk.gov.justice.core.courts.FeeStatus;
import uk.gov.justice.core.courts.SummonsApprovedOutcome;
import uk.gov.justice.cps.prosecutioncasefile.InitialHearing;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.domain.ReferenceDataVO;
import uk.gov.moj.cpp.prosecution.casefile.event.GroupCasesParkedForApproval;
import uk.gov.moj.cpp.prosecution.casefile.event.GroupCasesReceived;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.SelfdefinedEthnicityReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.PersonalInformation;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.ObservedEthnicityReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.DefendantProblem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.ContactDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Address;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseProblem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Channel;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Individual;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Offence;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.OrganisationUnitWithCourtroomReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.ParentGuardianInformation;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Problem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.SelfDefinedInformation;
import uk.gov.moj.cpp.prosecution.casefile.refdata.defendant.DefendantRefDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.refdata.proscase.GroupCasesReferenceDataEnricher;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;
import uk.gov.moj.cpp.prosecution.casefile.validation.ProblemCode;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.GroupProsecutionRejected;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.GroupSummonsApplicationRejected;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.SummonsCodeReferenceData;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

@ExtendWith(MockitoExtension.class)
public class GroupProsecutionCaseFileTest {

    private static final String OFFENCE_CODE = "998A";
    private static final String URN_1 = "URN1";
    private static final String URN_2 = "URN2";

    @Mock
    private ReferenceDataQueryService referenceDataQueryService;

    @Mock
    private GroupCasesReferenceDataEnricher groupCasesReferenceDataEnricher;

    @Mock
    private DefendantRefDataEnricher defendantRefDataEnricher;

    @InjectMocks
    private GroupProsecutionCaseFile groupProsecutionCaseFile;

    private UUID groupId = randomUUID();

    @Test
    public void shouldRaiseGroupCasesParkedForApproval() {

        final Optional<OrganisationUnitWithCourtroomReferenceData> optionalOrganisationUnitWithCourtroomReferenceData =
                Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build());

        when(referenceDataQueryService.retrieveOrganisationUnitWithCourtroom("C55BN00")).thenReturn(optionalOrganisationUnitWithCourtroomReferenceData);
        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(Arrays.asList("S"));
        // "A" is the only valid civil summons code (SummonsCodeValidationRule) — both cases are
        // civil (withIsCivil(true)), so both must use it for this scenario to actually park.
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData1 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, "URN1", LocalDate.now().minusDays(2), "A");
        groupProsecutionWithReferenceData1.setReferenceDataVO(referenceDataVO);
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData2 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), false, "URN2", LocalDate.now().minusDays(2), "A");
        groupProsecutionWithReferenceData2.setReferenceDataVO(referenceDataVO);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData1);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData2);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));
        assertThat(eventStream.findFirst().get(), is(instanceOf(GroupCasesParkedForApproval.class)));

    }

    @Test
    public void shouldRaiseGroupCasesParkedForRejected() {

        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(Arrays.asList("S"));
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData1 = buildGroupProsecutionWithReferenceDataWithouSummonCode(INITIATION_CODE_FOR_SUMMONS, true, "URN1");
        groupProsecutionWithReferenceData1.setReferenceDataVO(referenceDataVO);
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData2 = buildGroupProsecutionWithReferenceDataWithouSummonCode(INITIATION_CODE_FOR_SUMMONS, false, "URN2");
        groupProsecutionWithReferenceData2.setReferenceDataVO(referenceDataVO);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData1);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData2);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));
        assertThat(eventStream.findFirst().get(), is(instanceOf(GroupProsecutionRejected.class)));

    }

    @Test
    public void shouldRaiseGroupCasesReceived() {

        final Optional<OrganisationUnitWithCourtroomReferenceData> optionalOrganisationUnitWithCourtroomReferenceData =
                Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build());

        when(referenceDataQueryService.retrieveOrganisationUnitWithCourtroom("C55BN00")).thenReturn(optionalOrganisationUnitWithCourtroomReferenceData);
        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(Arrays.asList("O"));
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData1 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), true, "URN1");
        groupProsecutionWithReferenceData1.setReferenceDataVO(referenceDataVO);
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData2 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), false, "URN2");
        groupProsecutionWithReferenceData2.setReferenceDataVO(referenceDataVO);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData1);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData2);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);
        groupProsecutionList.setChannel(Channel.CIVIL);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));
        Object object = eventStream.findFirst().get();
        assertThat(object, is(instanceOf(GroupCasesReceived.class)));
        GroupCasesReceived groupCasesReceived = (GroupCasesReceived) object;
        assertThat(groupCasesReceived.getGroupProsecutionList().getGroupProsecutionWithReferenceDataList(), Matchers.hasSize(2));
        assertThat(groupCasesReceived.getGroupProsecutionList().getGroupProsecutionWithReferenceDataList().get(0).getGroupProsecution().getCaseDetails().getInitiationCode(), is(INITIATION_CODE_CIVIL_CASE));
    }

    @Test
    public void shouldRaiseGroupProsecutionRejected() {

        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(Arrays.asList("O"));
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), true, "URN1");
        groupProsecutionWithReferenceData.setReferenceDataVO(referenceDataVO);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));
        assertThat(eventStream.findFirst().get(), is(instanceOf(GroupProsecutionRejected.class)));

    }

    @Test
    public void shouldRaiseGroupProsecutionRejectedWithCaseErrorsGroupedPerCaseReference() {

        // master case is initiated as "O" but only "S" is a known initiation type for it -> one case-level problem
        final ReferenceDataVO masterReferenceDataVO = new ReferenceDataVO();
        masterReferenceDataVO.setInitiationTypes(Arrays.asList(INITIATION_CODE_FOR_SUMMONS));
        final GroupProsecutionWithReferenceData masterCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), true, URN_1);
        masterCase.setReferenceDataVO(masterReferenceDataVO);

        // second case is initiated as "S" but only "O" is a known initiation type for it, and its summons code is not
        // a recognised one -> two case-level problems, distinct from the master case's
        final ReferenceDataVO secondReferenceDataVO = new ReferenceDataVO();
        secondReferenceDataVO.setInitiationTypes(Arrays.asList(INITIATION_CODE_CIVIL_CASE));
        final GroupProsecutionWithReferenceData secondCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), false, URN_2);
        secondCase.setReferenceDataVO(secondReferenceDataVO);

        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();
        groupProsecutionWithReferenceDataList.add(masterCase);
        groupProsecutionWithReferenceDataList.add(secondCase);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);
        groupProsecutionList.setChannel(Channel.CIVIL);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));

        final Object event = eventStream.findFirst().get();
        assertThat(event, is(instanceOf(GroupProsecutionRejected.class)));
        final GroupProsecutionRejected groupProsecutionRejected = (GroupProsecutionRejected) event;

        final List<CaseProblem> caseErrors = groupProsecutionRejected.getCaseErrors();
        assertThat(caseErrors, Matchers.hasSize(2));

        final CaseProblem masterCaseProblem = caseProblemFor(caseErrors, URN_1);
        assertThat(masterCaseProblem.getProblems(), Matchers.hasSize(1));
        assertThat(masterCaseProblem.getProblems().get(0).getCode(), is(ProblemCode.CASE_INITIATION_CODE_INVALID.name()));
        assertThat(masterCaseProblem.getProblems().get(0).getValues().get(0).getValue(), is(INITIATION_CODE_CIVIL_CASE));

        final CaseProblem secondCaseProblem = caseProblemFor(caseErrors, URN_2);
        assertThat(secondCaseProblem.getProblems(), Matchers.hasSize(2));
        assertThat(secondCaseProblem.getProblems().get(0).getCode(), is(ProblemCode.CASE_INITIATION_CODE_INVALID.name()));
        assertThat(secondCaseProblem.getProblems().get(0).getValues().get(0).getValue(), is(INITIATION_CODE_FOR_SUMMONS));
        assertThat(secondCaseProblem.getProblems().get(1).getCode(), is(ProblemCode.SUMMONS_CODE_INVALID.name()));

        // case-level problems must not leak into the group-level errors
        assertThat(groupProsecutionRejected.getGroupCaseErrors(), Matchers.empty());
    }

    @Test
    void shouldRejectSummonsGroupWithOneDuplicatedProsecutionCaseErrorPerUrnAlreadyUsedInCp() {
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(asList(INITIATION_CODE_FOR_SUMMONS));
        final GroupProsecutionWithReferenceData masterCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, URN_1, "A");
        masterCase.setReferenceDataVO(referenceDataVO);
        masterCase.setCaseUrnExistsInCp(Boolean.TRUE);
        final GroupProsecutionWithReferenceData secondCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), false, URN_2, "A");
        secondCase.setReferenceDataVO(referenceDataVO);
        secondCase.setCaseUrnExistsInCp(Boolean.TRUE);
        final GroupProsecutionWithReferenceData newCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), false, "URN3", "A");
        newCase.setReferenceDataVO(referenceDataVO);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(new ArrayList<>(asList(masterCase, secondCase, newCase)));
        groupProsecutionList.setChannel(Channel.CIVIL);

        final List<Object> events = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService)).toList();

        assertThat(events.stream().noneMatch(GroupCasesParkedForApproval.class::isInstance), is(true));
        final GroupProsecutionRejected rejected = (GroupProsecutionRejected) events.stream().filter(GroupProsecutionRejected.class::isInstance).findFirst()
                .orElseThrow(() -> new AssertionError("GroupProsecutionRejected not raised"));
        assertThat(rejected.getCaseErrors(), Matchers.hasSize(2));
        for (final String urn : asList(URN_1, URN_2)) {
            final CaseProblem caseProblem = caseProblemFor(rejected.getCaseErrors(), urn);
            assertThat(caseProblem.getProblems(), Matchers.hasSize(1));
            assertThat(caseProblem.getProblems().get(0).getCode(), is(ProblemCode.DUPLICATED_PROSECUTION.name()));
            assertThat(caseProblem.getProblems().get(0).getValues().get(0).getValue(), is(urn));
        }
    }

    @Test
    void shouldReportDuplicatedProsecutionAlongsideOtherCaseProblemsUnderTheSameCaseError() {
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(asList(INITIATION_CODE_FOR_SUMMONS));
        // "S02" is not a valid civil summons code -> SUMMONS_CODE_INVALID as well
        final GroupProsecutionWithReferenceData masterCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, URN_1, "S02");
        masterCase.setReferenceDataVO(referenceDataVO);
        masterCase.setCaseUrnExistsInCp(Boolean.TRUE);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(new ArrayList<>(asList(masterCase)));
        groupProsecutionList.setChannel(Channel.CIVIL);

        final Object event = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService)).findFirst().get();

        assertThat(event, is(instanceOf(GroupProsecutionRejected.class)));
        final CaseProblem caseProblem = caseProblemFor(((GroupProsecutionRejected) event).getCaseErrors(), URN_1);
        assertThat(caseProblem.getProblems().stream().map(Problem::getCode).toList(),
                Matchers.containsInAnyOrder(ProblemCode.SUMMONS_CODE_INVALID.name(), ProblemCode.DUPLICATED_PROSECUTION.name()));
    }

    @ParameterizedTest
    @ValueSource(strings = {INITIATION_CODE_FOR_SUMMONS, INITIATION_CODE_CIVIL_CASE})
    void shouldRejectCivilGroupWithDefendantProblemsThatSingleCivilCasesAlsoReport(final String initiationCode) {
        when(referenceDataQueryService.retrieveOrganisationUnitWithCourtroom("C55BN00"))
                .thenReturn(Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build()));
        when(referenceDataQueryService.retrieveSelfDefinedEthnicity())
                .thenReturn(asList(SelfdefinedEthnicityReferenceData.selfdefinedEthnicityReferenceData().withId(randomUUID()).withCode("W1").build()));
        when(referenceDataQueryService.retrieveObservedEthnicity())
                .thenReturn(asList(ObservedEthnicityReferenceData.observedEthnicityReferenceData().withId(randomUUID()).withEthnicityCode("1").build()));

        final GroupProsecutionWithReferenceData invalidCase = withDefendantDetails(
                buildGroupProsecutionWithReferenceData(initiationCode, randomUUID(), true, URN_1, "A"),
                "INVALID-DEF", "ZZ", 99, "not-an-email", "XXXX", String.valueOf(LocalDate.now().getYear() + 1));
        final GroupProsecutionWithReferenceData validCase = withDefendantDetails(
                buildGroupProsecutionWithReferenceData(initiationCode, randomUUID(), false, URN_2, "A"),
                "VALID-DEF", "W1", 1, "someone@example.com", "SW1A 1AA", "1990");
        for (final GroupProsecutionWithReferenceData groupCase : asList(invalidCase, validCase)) {
            final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
            referenceDataVO.setInitiationTypes(asList(initiationCode));
            groupCase.setReferenceDataVO(referenceDataVO);
        }
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(new ArrayList<>(asList(invalidCase, validCase)));
        groupProsecutionList.setChannel(Channel.CIVIL);

        final Object event = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService)).findFirst().get();

        assertThat(event, is(instanceOf(GroupProsecutionRejected.class)));
        final List<DefendantProblem> defendantErrors = ((GroupProsecutionRejected) event).getDefendantErrors();
        assertThat(defendantErrors, Matchers.hasSize(1));
        assertThat(defendantErrors.get(0).getProsecutorDefendantReference(), is("INVALID-DEF"));
        assertThat(defendantErrors.get(0).getProblems().stream().map(Problem::getCode).toList(), Matchers.containsInAnyOrder(
                ProblemCode.DEFENDANT_SELF_DEFINED_ETHNICITY_INVALID.name(),
                ProblemCode.DEFENDANT_PARENT_GUARDIAN_SELF_DEFINED_ETHNICITY_INVALID.name(),
                ProblemCode.DEFENDANT_OBSERVED_ETHNICITY_INVALID.name(),
                ProblemCode.DEFENDANT_PARENT_GUARDIAN_OBSERVED_ETHNICITY_INVALID.name(),
                // individual (contact details) and corporate (emailAddress1/2) email rules both fire
                ProblemCode.DEFENDANT_PRIMARY_EMAIL_ADDRESS_INVALID.name(),
                ProblemCode.DEFENDANT_PRIMARY_EMAIL_ADDRESS_INVALID.name(),
                ProblemCode.DEFENDANT_SECONDARY_EMAIL_ADDRESS_INVALID.name(),
                ProblemCode.DEFENDANT_SECONDARY_EMAIL_ADDRESS_INVALID.name(),
                ProblemCode.DEFENDANT_PARENT_GUARDIAN_PRIMARY_EMAIL_ADDRESS_INVALID.name(),
                ProblemCode.DEFENDANT_PARENT_GUARDIAN_SECONDARY_EMAIL_ADDRESS_INVALID.name(),
                ProblemCode.DEFENDANT_PERCEIVED_BIRTH_YEAR_IN_FUTURE.name(),
                ProblemCode.INVALID_DEFENDANT_POST_CODE.name(),
                ProblemCode.INVALID_DEFENDANT_INDIVIDUAL_POST_CODE.name(),
                ProblemCode.INVALID_GUARDIAN_POST_CODE.name()));
    }

    private static GroupProsecutionWithReferenceData withDefendantDetails(final GroupProsecutionWithReferenceData groupCase, final String defendantReference,
                                                                         final String selfDefinedEthnicity, final Integer observedEthnicity, final String email,
                                                                         final String postcode, final String perceivedBirthYear) {
        final GroupProsecution groupProsecution = groupCase.getGroupProsecution();
        final Defendant defendant = groupProsecution.getDefendants().get(0);
        final Individual individual = defendant.getIndividual();
        final Address address = Address.address().withAddress1("1 Street").withPostcode(postcode).build();
        final ContactDetails contactDetails = ContactDetails.contactDetails().withPrimaryEmail(email).withSecondaryEmail(email).build();
        final Defendant updatedDefendant = Defendant.defendant().withValuesFrom(defendant)
                .withProsecutorDefendantReference(defendantReference)
                .withAddress(address)
                .withEmailAddress1(email)
                .withEmailAddress2(email)
                .withIndividual(Individual.individual().withValuesFrom(individual)
                        .withPerceivedBirthYear(perceivedBirthYear)
                        .withSelfDefinedInformation(SelfDefinedInformation.selfDefinedInformation().withValuesFrom(individual.getSelfDefinedInformation())
                                .withEthnicity(selfDefinedEthnicity)
                                .build())
                        .withPersonalInformation(PersonalInformation.personalInformation()
                                .withLastName("Smith")
                                .withObservedEthnicity(observedEthnicity)
                                .withAddress(address)
                                .withContactDetails(contactDetails)
                                .build())
                        .withParentGuardianInformation(ParentGuardianInformation.parentGuardianInformation().withValuesFrom(individual.getParentGuardianInformation())
                                .withSelfDefinedEthnicity(selfDefinedEthnicity)
                                .withObservedEthnicity(String.valueOf(observedEthnicity))
                                .withPersonalInformation(PersonalInformation.personalInformation()
                                        .withLastName("Smith")
                                        .withAddress(address)
                                        .withContactDetails(contactDetails)
                                        .build())
                                .build())
                        .build())
                .build();
        return new GroupProsecutionWithReferenceData(GroupProsecution.groupProsecution().withValuesFrom(groupProsecution)
                .withDefendants(asList(updatedDefendant))
                .build());
    }

    @Test
    void shouldWrapProblemsIntoSingleCaseProblemWithNullReferenceOnRejectGroupProsecution() {
        seedAggregateWithMasterCase();

        final Problem problem1 = Problem.problem().withCode("DUPLICATED_PROSECUTION").build();
        final Problem problem2 = Problem.problem().withCode("ANOTHER_PROBLEM").build();

        final Stream<Object> eventStream = groupProsecutionCaseFile.rejectGroupProsecution(asList(problem1, problem2));
        final Object event = eventStream.findFirst().get();
        assertThat(event, is(instanceOf(GroupProsecutionRejected.class)));

        final GroupProsecutionRejected rejected = (GroupProsecutionRejected) event;
        assertThat(rejected.getGroupCaseErrors(), Matchers.hasSize(1));

        final CaseProblem wrapper = rejected.getGroupCaseErrors().get(0);
        assertThat(wrapper.getProsecutorCaseReference(), is(nullValue()));
        assertThat(wrapper.getProblems(), Matchers.contains(problem1, problem2));
    }

    @Test
    void shouldRaiseOnlyGroupSummonsApplicationRejectedWhenRejectGroupProsecutionCalledWithNoArgs() {
        final UUID externalId = randomUUID();
        final GroupProsecutionWithReferenceData masterCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, URN_1);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(asList(masterCase), externalId, Channel.CIVIL);
        groupProsecutionCaseFile.apply(GroupCasesReceived.groupCasesReceived()
                .withGroupProsecutionList(groupProsecutionList)
                .build());

        final List<Object> events = groupProsecutionCaseFile.rejectGroupProsecution().collect(java.util.stream.Collectors.toList());

        // The no-arg path (SA/SR box rejection) now raises ONLY GroupSummonsApplicationRejected —
        // GroupProsecutionRejected is reserved for the List<Problem> path (e.g. duplicate-URN rejection).
        assertThat(events, Matchers.hasSize(1));
        assertThat(events.get(0), is(instanceOf(GroupSummonsApplicationRejected.class)));

        final GroupSummonsApplicationRejected groupSummonsApplicationRejected = (GroupSummonsApplicationRejected) events.get(0);
        assertThat(groupSummonsApplicationRejected.getGroupId(), is(groupId));
        assertThat(groupSummonsApplicationRejected.getChannel(), is(Channel.CIVIL));
        assertThat(groupSummonsApplicationRejected.getExternalId(), is(externalId));
    }

    @Test
    void shouldNotRaiseGroupSummonsApplicationRejectedWhenRejectGroupProsecutionCalledWithProblems() {
        seedAggregateWithMasterCase();

        final Problem problem = Problem.problem().withCode("DUPLICATED_PROSECUTION").build();
        final List<Object> events = groupProsecutionCaseFile.rejectGroupProsecution(asList(problem)).collect(java.util.stream.Collectors.toList());

        assertThat(events, Matchers.hasSize(1));
        assertThat(events.get(0), is(instanceOf(GroupProsecutionRejected.class)));
    }

    @Test
    void shouldApproveParkedGroupFromItsStoredReferenceDataWithoutEnrichingAgain() {
        final UUID externalId = randomUUID();
        groupProsecutionCaseFile.apply(parkedForApproval(externalId));

        final List<Object> events = groupProsecutionCaseFile.approveGroupProsecution(asList(groupCasesReferenceDataEnricher), asList(defendantRefDataEnricher), null).toList();

        verifyNoInteractions(groupCasesReferenceDataEnricher, defendantRefDataEnricher);
        assertReceivedFromParkedReferenceData(events, externalId);
    }

    @Test
    void shouldApproveParkedGroupFromItsStoredReferenceDataAfterTheAggregateIsSnapshotted() throws Exception {
        final UUID externalId = randomUUID();
        groupProsecutionCaseFile.apply(parkedForApproval(externalId));

        final GroupProsecutionCaseFile restored = serializeAndDeserialize(groupProsecutionCaseFile);
        final List<Object> events = restored.approveGroupProsecution(asList(groupCasesReferenceDataEnricher), asList(defendantRefDataEnricher), null).toList();

        verifyNoInteractions(groupCasesReferenceDataEnricher, defendantRefDataEnricher);
        assertReceivedFromParkedReferenceData(events, externalId);
    }

    @Test
    void shouldEnrichOnApprovalWhenNoParkedReferenceDataIsHeld() {
        groupProsecutionCaseFile.apply(GroupProsecutionRejected.groupProsecutionRejected()
                .withGroupProsecutions(asList(buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, URN_1, "A").getGroupProsecution()))
                .withExternalId(randomUUID())
                .withChannel(Channel.CIVIL)
                .build());

        final List<Object> events = groupProsecutionCaseFile.approveGroupProsecution(asList(groupCasesReferenceDataEnricher), asList(defendantRefDataEnricher), null).toList();

        verify(groupCasesReferenceDataEnricher).enrich(anyList());
        verify(defendantRefDataEnricher).enrich(anyList());
        assertThat(events, Matchers.hasSize(1));
        assertThat(events.get(0), is(instanceOf(GroupCasesReceived.class)));
    }

    @Test
    void shouldCarrySummonsApprovedOutcomeOnGroupCasesReceivedWhenApprovingGroup() {
        groupProsecutionCaseFile.apply(parkedForApproval(randomUUID()));
        final SummonsApprovedOutcome summonsApprovedOutcome = SummonsApprovedOutcome.summonsApprovedOutcome()
                .withProsecutorEmailAddress("prosecutor@example.com")
                .build();

        final List<Object> events = groupProsecutionCaseFile.approveGroupProsecution(asList(groupCasesReferenceDataEnricher), asList(defendantRefDataEnricher), summonsApprovedOutcome).toList();

        assertThat(events, Matchers.hasSize(1));
        assertThat(((GroupCasesReceived) events.get(0)).getSummonsApprovedOutcome(), is(summonsApprovedOutcome));
    }

    @Test
    void shouldNotCarrySummonsApprovedOutcomeOnGroupCasesReceivedWhenNoneProvided() {
        groupProsecutionCaseFile.apply(parkedForApproval(randomUUID()));

        final List<Object> events = groupProsecutionCaseFile.approveGroupProsecution(asList(groupCasesReferenceDataEnricher), asList(defendantRefDataEnricher), null).toList();

        assertThat(events, Matchers.hasSize(1));
        assertThat(((GroupCasesReceived) events.get(0)).getSummonsApprovedOutcome(), is(nullValue()));
        assertThat(((GroupCasesReceived) events.get(0)).getCourtApplicationPayment(), is(nullValue()));
    }

    @Test
    void shouldCarryApprovedApplicationFeeDetailsOnGroupCasesReceivedWhenApprovingGroup() {
        groupProsecutionCaseFile.apply(parkedForApproval(randomUUID()));
        final CourtApplicationPayment courtApplicationPayment = CourtApplicationPayment.courtApplicationPayment()
                .withFeeStatus(FeeStatus.PAYMENT_UNDERTAKING_MADE)
                .withPaymentReference("Paid123")
                .build();

        final List<Object> events = groupProsecutionCaseFile.approveGroupProsecution(asList(groupCasesReferenceDataEnricher), asList(defendantRefDataEnricher),
                null, courtApplicationPayment).toList();

        assertThat(events, Matchers.hasSize(1));
        assertThat(((GroupCasesReceived) events.get(0)).getCourtApplicationPayment(), is(courtApplicationPayment));
    }

    @Test
    void shouldCopyCaseUrnExistsInCpFlagWhenConvertingToProsecutionWithReferenceData() {
        final GroupProsecutionWithReferenceData flagged = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, URN_1, "A");
        flagged.setCaseUrnExistsInCp(Boolean.TRUE);
        final GroupProsecutionWithReferenceData notFlagged = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), false, URN_2, "A");

        assertThat(GroupProsecutionCaseFile.convertToProsecutionWithReferenceData(flagged, Channel.CIVIL, randomUUID()).getCaseUrnExistsInCp(), is(Boolean.TRUE));
        assertThat(GroupProsecutionCaseFile.convertToProsecutionWithReferenceData(notFlagged, Channel.CIVIL, randomUUID()).getCaseUrnExistsInCp(), is(nullValue()));
    }

    private GroupCasesParkedForApproval parkedForApproval(final UUID externalId) {
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(asList(INITIATION_CODE_FOR_SUMMONS));
        referenceDataVO.setOrganisationUnitWithCourtroomReferenceData(Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build()));
        final GroupProsecutionWithReferenceData master = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), true, URN_1, "A");
        master.setReferenceDataVO(referenceDataVO);
        final GroupProsecutionWithReferenceData member = buildGroupProsecutionWithReferenceData(INITIATION_CODE_FOR_SUMMONS, randomUUID(), false, URN_2, "A");
        member.setReferenceDataVO(referenceDataVO);
        return GroupCasesParkedForApproval.groupCasesParkedForApproval()
                .withApplicationId(randomUUID())
                .withGroupProsecutionList(new GroupProsecutionList(new ArrayList<>(asList(master, member)), externalId, Channel.CIVIL))
                .build();
    }

    private void assertReceivedFromParkedReferenceData(final List<Object> events, final UUID externalId) {
        assertThat(events, Matchers.hasSize(1));
        assertThat(events.get(0), is(instanceOf(GroupCasesReceived.class)));
        final GroupProsecutionList received = ((GroupCasesReceived) events.get(0)).getGroupProsecutionList();
        assertThat(received.getExternalId(), is(externalId));
        assertThat(received.getChannel(), is(Channel.CIVIL));
        assertThat(received.getGroupProsecutionWithReferenceDataList(), Matchers.hasSize(2));
        received.getGroupProsecutionWithReferenceDataList().forEach(caseWithReferenceData -> {
            assertThat(caseWithReferenceData.getReferenceDataVO().getInitiationTypes(), is(asList(INITIATION_CODE_FOR_SUMMONS)));
            assertThat(caseWithReferenceData.getReferenceDataVO().getOrganisationUnitWithCourtroomReferenceData().isPresent(), is(true));
        });
    }

    private static GroupProsecutionCaseFile serializeAndDeserialize(final GroupProsecutionCaseFile aggregate) throws IOException, ClassNotFoundException {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(aggregate);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return (GroupProsecutionCaseFile) in.readObject();
        }
    }

    private void seedAggregateWithMasterCase() {
        final GroupProsecutionWithReferenceData masterCase = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), true, URN_1);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(asList(masterCase));
        groupProsecutionCaseFile.apply(GroupCasesReceived.groupCasesReceived()
                .withGroupProsecutionList(groupProsecutionList)
                .build());
    }

    private CaseProblem caseProblemFor(final List<CaseProblem> caseErrors, final String prosecutorCaseReference) {
        return caseErrors.stream()
                .filter(caseProblem -> prosecutorCaseReference.equals(caseProblem.getProsecutorCaseReference()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No CaseProblem found for prosecutorCaseReference " + prosecutorCaseReference));
    }

    private GroupProsecutionWithReferenceData buildGroupProsecutionWithReferenceDataWithouSummonCode(final String initiationCode, final Boolean isGroupMaster, final String prosecutorCaseReference){
        return new GroupProsecutionWithReferenceData(GroupProsecution.groupProsecution()
                .withGroupId(groupId)
                .withIsGroupMaster(isGroupMaster)
                .withCaseDetails(CaseDetails.caseDetails()
                        .withCaseId(randomUUID())
                        .withInitiationCode(initiationCode)
                        .withProsecutorCaseReference(prosecutorCaseReference)
                        .build())
                .withDefendants(asList(Defendant.defendant()
                        .withId(randomUUID().toString())
                        .withIndividual(Individual.individual()
                                .withSelfDefinedInformation(SelfDefinedInformation.selfDefinedInformation()
                                        .withDateOfBirth(LocalDate.now().minusYears(10))
                                        .build())
                                .withParentGuardianInformation(ParentGuardianInformation.parentGuardianInformation()
                                        .withDateOfBirth(LocalDate.now().minusYears(50))
                                        .build())
                                .build())
                        .withOffences(asList(Offence.offence()
                                .withOffenceId(randomUUID())
                                .withOffenceCode(OFFENCE_CODE)
                                .withArrestDate(LocalDate.now().minusDays(2))
                                .withChargeDate(LocalDate.now().minusDays(2))
                                .withOffenceLocation("London")
                                .withOffenceCommittedDate(LocalDate.now().minusDays(2))
                                .withStatementOfFacts("statements")
                                .build()))
                        .withInitialHearing(InitialHearing.initialHearing()
                                .withCourtHearingLocation("C55BN00")
                                .withDateOfHearing(LocalDate.now().plusDays(2).toString())
                                .withTimeOfHearing("09:05:01.001")
                                .build())
                        .build()))
                .build());
    }

    @Test
    public void shouldNotThrowRuntimeExceptionForDuplicateProsecutionCaseIds() {

        final UUID prosecutionCaseId = randomUUID();

        final Optional<OrganisationUnitWithCourtroomReferenceData> optionalOrganisationUnitWithCourtroomReferenceData =
                Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build());

        when(referenceDataQueryService.retrieveOrganisationUnitWithCourtroom("C55BN00")).thenReturn(optionalOrganisationUnitWithCourtroomReferenceData);

        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();

        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(Arrays.asList("O"));

        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData1 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, prosecutionCaseId, true, "URN1");
        groupProsecutionWithReferenceData1.setReferenceDataVO(referenceDataVO);

        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData2 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, prosecutionCaseId, false, "URN2");
        groupProsecutionWithReferenceData2.setReferenceDataVO(referenceDataVO);

        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData1);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData2);

        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);
        groupProsecutionList.setChannel(Channel.CIVIL);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));
        assertThat(eventStream.findFirst().get(), is(instanceOf(GroupCasesReceived.class)));
    }

    private GroupProsecutionWithReferenceData buildGroupProsecutionWithReferenceData(final String initiationCode, final UUID prosecutionCaseId, final Boolean isGroupMaster, final String prosecutorCaseReference){
        return buildGroupProsecutionWithReferenceData(initiationCode, prosecutionCaseId, isGroupMaster, prosecutorCaseReference, LocalDate.now().minusDays(2), "S02");
    }

    private GroupProsecutionWithReferenceData buildGroupProsecutionWithReferenceData(final String initiationCode, final UUID prosecutionCaseId, final Boolean isGroupMaster, final String prosecutorCaseReference, final String summonsCode){
        return buildGroupProsecutionWithReferenceData(initiationCode, prosecutionCaseId, isGroupMaster, prosecutorCaseReference, LocalDate.now().minusDays(2), summonsCode);
    }

    private GroupProsecutionWithReferenceData buildGroupProsecutionWithReferenceData(final String initiationCode, final UUID prosecutionCaseId, final Boolean isGroupMaster, final String prosecutorCaseReference, final LocalDate chargeDate, final String summonsCode){
        return new GroupProsecutionWithReferenceData(GroupProsecution.groupProsecution()
                .withGroupId(groupId)
                .withIsCivil(true)
                .withIsGroupMaster(isGroupMaster)
                .withCaseDetails(CaseDetails.caseDetails()
                        .withCaseId(prosecutionCaseId)
                        .withInitiationCode(initiationCode)
                        .withSummonsCode(summonsCode)
                        .withProsecutorCaseReference(prosecutorCaseReference)
                        .build())
                .withDefendants(asList(Defendant.defendant()
                        .withId(randomUUID().toString())
                        .withIndividual(Individual.individual()
                                .withSelfDefinedInformation(SelfDefinedInformation.selfDefinedInformation()
                                        .withDateOfBirth(LocalDate.now().minusYears(10))
                                        .build())
                                .withParentGuardianInformation(ParentGuardianInformation.parentGuardianInformation()
                                        .withDateOfBirth(LocalDate.now().minusYears(50))
                                        .build())
                                .build())
                        .withOffences(asList(Offence.offence()
                                .withOffenceId(randomUUID())
                                .withOffenceCode(OFFENCE_CODE)
                                .withArrestDate(LocalDate.now().minusDays(2))
                                .withChargeDate(chargeDate)
                                .withOffenceLocation("London")
                                .withOffenceCommittedDate(LocalDate.now().minusDays(2))
                                .withStatementOfFacts("statements")
                                .build()))
                        .withInitialHearing(InitialHearing.initialHearing()
                                .withCourtHearingLocation("C55BN00")
                                .withDateOfHearing(LocalDate.now().plusDays(2).toString())
                                .withTimeOfHearing("09:05:01.001")
                                .build())
                        .build()))
                .build());
    }

    @Test
    public void shouldNotRejectGroupCivilCaseForFutureChargeDate() {

        final Optional<OrganisationUnitWithCourtroomReferenceData> optionalOrganisationUnitWithCourtroomReferenceData =
                Optional.of(OrganisationUnitWithCourtroomReferenceData.organisationUnitWithCourtroomReferenceData().build());

        when(referenceDataQueryService.retrieveOrganisationUnitWithCourtroom("C55BN00")).thenReturn(optionalOrganisationUnitWithCourtroomReferenceData);
        final List<GroupProsecutionWithReferenceData> groupProsecutionWithReferenceDataList = new ArrayList<>();
        final ReferenceDataVO referenceDataVO = new ReferenceDataVO();
        referenceDataVO.setInitiationTypes(Arrays.asList("O"));
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData1 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), true, "URN1", LocalDate.now().plusDays(5), "A");
        groupProsecutionWithReferenceData1.setReferenceDataVO(referenceDataVO);
        final GroupProsecutionWithReferenceData groupProsecutionWithReferenceData2 = buildGroupProsecutionWithReferenceData(INITIATION_CODE_CIVIL_CASE, randomUUID(), false, "URN2", LocalDate.now().plusDays(5), "A");
        groupProsecutionWithReferenceData2.setReferenceDataVO(referenceDataVO);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData1);
        groupProsecutionWithReferenceDataList.add(groupProsecutionWithReferenceData2);
        final GroupProsecutionList groupProsecutionList = new GroupProsecutionList(groupProsecutionWithReferenceDataList);
        groupProsecutionList.setChannel(Channel.CIVIL);

        final Stream<Object> eventStream = groupProsecutionCaseFile.receiveGroupProsecution(evaluate(groupProsecutionList, new ArrayList<>(), new ArrayList<>(), referenceDataQueryService));
        final Object object = eventStream.findFirst().get();
        assertThat(object, is(instanceOf(GroupCasesReceived.class)));
    }
}
