package uk.gov.moj.cpp.prosecution.casefile.aggregate;

import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.sameInstance;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionCaseFile.INITIATION_CODE_FOR_SUMMONS;
import static uk.gov.moj.cpp.prosecution.casefile.aggregate.GroupProsecutionReceiver.rejectForMasterUrnInUse;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails.caseDetails;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseProblem.caseProblem;
import static uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution.groupProsecution;
import static uk.gov.moj.cpp.prosecution.casefile.validation.Problems.newProblem;
import static uk.gov.moj.cpp.prosecution.casefile.validation.rules.CaseUrnAlreadyExistsValidationRule.duplicatedProsecution;

import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.event.GroupCasesParkedForApproval;
import uk.gov.moj.cpp.prosecution.casefile.event.GroupCasesReceived;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseProblem;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Channel;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Problem;
import uk.gov.moj.cpp.prosecution.casefile.validation.ProblemCode;
import uk.gov.moj.cps.prosecutioncasefile.domain.event.GroupProsecutionRejected;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GroupProsecutionReceiverTest {

    private static final String MASTER_URN = "TVL8812345";
    private static final String MEMBER_URN = "TVL8812346";
    private static final UUID EXTERNAL_ID = randomUUID();

    private final GroupProsecutionList groupProsecutionList = summonsGroup();

    @Test
    void rejectForMasterUrnInUse_parkedForApproval_should_beReplacedByRejectionAgainstTheMasterUrn() {
        final List<Object> events = rejectForMasterUrnInUse(singletonList(parked()), groupProsecutionList);

        assertThat(events, hasSize(1));
        assertThat(events.get(0), is(instanceOf(GroupProsecutionRejected.class)));
        final GroupProsecutionRejected rejected = (GroupProsecutionRejected) events.get(0);
        assertThat(rejected.getChannel(), is(Channel.CIVIL));
        assertThat(rejected.getExternalId(), is(EXTERNAL_ID));
        assertThat(rejected.getGroupProsecutions(), hasSize(2));
        assertThat(rejected.getGroupCaseErrors(), is(empty()));
        assertThat(rejected.getDefendantErrors(), is(empty()));
        assertThat(rejected.getCaseErrors(), hasSize(1));
        assertThat(rejected.getCaseErrors().get(0).getProsecutorCaseReference(), is(MASTER_URN));
        assertThat(rejected.getCaseErrors().get(0).getProblems(), contains(duplicatedProsecution(MASTER_URN)));
    }

    @Test
    void rejectForMasterUrnInUse_rejectedWithAnotherCaseError_should_appendMasterEntryAndKeepTheOther() {
        final CaseProblem memberError = caseProblem().withProsecutorCaseReference(MEMBER_URN).withProblems(singletonList(duplicatedProsecution(MEMBER_URN))).build();

        final List<Object> events = rejectForMasterUrnInUse(singletonList(rejected(new ArrayList<>(singletonList(memberError)))), groupProsecutionList);

        final GroupProsecutionRejected rejected = (GroupProsecutionRejected) events.get(0);
        assertThat(rejected.getCaseErrors(), hasSize(2));
        assertThat(rejected.getCaseErrors().get(0), is(memberError));
        assertThat(rejected.getCaseErrors().get(1).getProsecutorCaseReference(), is(MASTER_URN));
        assertThat(rejected.getCaseErrors().get(1).getProblems(), contains(duplicatedProsecution(MASTER_URN)));
    }

    @Test
    void rejectForMasterUrnInUse_rejectedWithOtherProblemForMaster_should_addToTheSameEntry() {
        final Problem summonsCodeInvalid = newProblem(ProblemCode.SUMMONS_CODE_INVALID, "summonsCode", "S02");
        final CaseProblem masterError = caseProblem().withProsecutorCaseReference(MASTER_URN).withProblems(singletonList(summonsCodeInvalid)).build();

        final List<Object> events = rejectForMasterUrnInUse(singletonList(rejected(new ArrayList<>(singletonList(masterError)))), groupProsecutionList);

        final GroupProsecutionRejected rejected = (GroupProsecutionRejected) events.get(0);
        assertThat(rejected.getCaseErrors(), hasSize(1));
        assertThat(rejected.getCaseErrors().get(0).getProsecutorCaseReference(), is(MASTER_URN));
        assertThat(rejected.getCaseErrors().get(0).getProblems(), contains(summonsCodeInvalid, duplicatedProsecution(MASTER_URN)));
    }

    @Test
    void rejectForMasterUrnInUse_masterAlreadyHasDuplicatedProsecution_should_notDoubleIt() {
        final CaseProblem masterError = caseProblem().withProsecutorCaseReference(MASTER_URN).withProblems(singletonList(duplicatedProsecution(MASTER_URN))).build();
        final GroupProsecutionRejected alreadyRejected = rejected(new ArrayList<>(singletonList(masterError)));

        final List<Object> events = rejectForMasterUrnInUse(singletonList(alreadyRejected), groupProsecutionList);

        final GroupProsecutionRejected rejected = (GroupProsecutionRejected) events.get(0);
        assertThat(rejected.getCaseErrors(), hasSize(1));
        assertThat(rejected.getCaseErrors().get(0).getProblems(), hasSize(1));
    }

    @Test
    void rejectForMasterUrnInUse_groupCasesReceived_should_beUnchanged() {
        final GroupCasesReceived received = GroupCasesReceived.groupCasesReceived().withGroupProsecutionList(groupProsecutionList).withDefendantWarnings(emptyList()).build();
        final List<Object> evaluated = singletonList(received);

        final List<Object> events = rejectForMasterUrnInUse(evaluated, groupProsecutionList);

        assertThat(events, hasSize(1));
        assertThat(events.get(0), is(sameInstance(received)));
    }

    @Test
    void rejectForMasterUrnInUse_noEvents_should_returnNoEvents() {
        assertThat(rejectForMasterUrnInUse(emptyList(), groupProsecutionList), is(empty()));
    }

    @Test
    void rejectForMasterUrnInUse_otherEvents_should_keepTheirPosition() {
        final Object before = new Object();
        final Object after = new Object();

        final List<Object> events = rejectForMasterUrnInUse(asList(before, parked(), after), groupProsecutionList);

        assertThat(events, hasSize(3));
        assertThat(events.get(0), is(sameInstance(before)));
        assertThat(events.get(1), is(instanceOf(GroupProsecutionRejected.class)));
        assertThat(events.get(2), is(sameInstance(after)));
    }

    private GroupCasesParkedForApproval parked() {
        return GroupCasesParkedForApproval.groupCasesParkedForApproval().withApplicationId(randomUUID()).withGroupProsecutionList(groupProsecutionList).build();
    }

    private GroupProsecutionRejected rejected(final List<CaseProblem> caseErrors) {
        return GroupProsecutionRejected.groupProsecutionRejected()
                .withGroupProsecutions(groupProsecutionList.getGroupProsecutionWithReferenceDataList().stream().map(GroupProsecutionWithReferenceData::getGroupProsecution).toList())
                .withChannel(Channel.CIVIL)
                .withGroupCaseErrors(new ArrayList<>())
                .withCaseErrors(caseErrors)
                .withDefendantErrors(new ArrayList<>())
                .withExternalId(EXTERNAL_ID)
                .build();
    }

    private static GroupProsecutionList summonsGroup() {
        final UUID groupId = randomUUID();
        return new GroupProsecutionList(new ArrayList<>(asList(
                new GroupProsecutionWithReferenceData(groupCase(groupId, MASTER_URN, true)),
                new GroupProsecutionWithReferenceData(groupCase(groupId, MEMBER_URN, false)))), EXTERNAL_ID, Channel.CIVIL);
    }

    private static GroupProsecution groupCase(final UUID groupId, final String urn, final boolean master) {
        return groupProsecution()
                .withGroupId(groupId)
                .withIsGroupMaster(master)
                .withIsGroupMember(!master)
                .withIsCivil(true)
                .withCaseDetails(caseDetails().withCaseId(randomUUID()).withInitiationCode(INITIATION_CODE_FOR_SUMMONS).withProsecutorCaseReference(urn).build())
                .build();
    }
}
