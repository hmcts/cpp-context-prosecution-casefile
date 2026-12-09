package uk.gov.moj.cpp.prosecution.casefile.aggregate;

import static java.util.UUID.randomUUID;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import uk.gov.justice.services.common.converter.jackson.ObjectMapperProducer;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.domain.ProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.event.DefendantsParkedForSummonsApplicationApproval;
import uk.gov.moj.cpp.prosecution.casefile.event.GroupCasesParkedForApproval;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Channel;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Prosecution;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * Guards research R7: caseUrnExistsInCp must not change the persisted group-cases-* event payloads for accepted
 * cases (flag is null there), and must survive the command API -> command handler JSON hop when TRUE.
 * The single-case tests guard the same for Part D (D5): DefendantsParkedForSummonsApplicationApproval and the
 * initiate-cc-prosecution-with-reference-data command.
 */
class CaseUrnExistsInCpPayloadShapeTest {

    private static final String FLAG = "caseUrnExistsInCp";

    private final ObjectMapper objectMapper = new ObjectMapperProducer().objectMapper();

    @Test
    void parkedForApprovalPayloadOmitsFlagWhenNull() {
        final GroupCasesParkedForApproval event = GroupCasesParkedForApproval.groupCasesParkedForApproval()
                .withApplicationId(randomUUID())
                .withGroupProsecutionList(groupProsecutionList(null))
                .build();

        final JsonNode item = objectMapper.valueToTree(event).at("/groupProsecutionList/groupProsecutionWithReferenceDataList/0");

        assertThat(item.has("groupProsecution"), is(true));
        assertThat(item.has(FLAG), is(false));
    }

    @Test
    void commandPayloadCarriesFlagWhenTrueAndRoundTrips() throws Exception {
        final String json = objectMapper.writeValueAsString(groupProsecutionList(Boolean.TRUE));

        final JsonNode item = objectMapper.readTree(json).at("/groupProsecutionWithReferenceDataList/0");
        assertThat(item.get(FLAG).asBoolean(), is(true));

        final GroupProsecutionList roundTripped = objectMapper.readValue(json, GroupProsecutionList.class);
        assertThat(roundTripped.getGroupProsecutionWithReferenceDataList().get(0).getCaseUrnExistsInCp(), is(Boolean.TRUE));
    }

    @Test
    void singleCaseParkedForApprovalPayloadOmitsFlagWhenNull() {
        final DefendantsParkedForSummonsApplicationApproval event =
                new DefendantsParkedForSummonsApplicationApproval(randomUUID(), singleCivilCase(null), new ArrayList<>());

        final JsonNode item = objectMapper.valueToTree(event).at("/prosecutionWithReferenceData");

        assertThat(item.has("prosecution"), is(true));
        assertThat(item.has(FLAG), is(false));
    }

    @Test
    void singleCaseCommandPayloadCarriesFlagWhenTrueAndRoundTrips() throws Exception {
        final String json = objectMapper.writeValueAsString(singleCivilCase(Boolean.TRUE));

        assertThat(objectMapper.readTree(json).get(FLAG).asBoolean(), is(true));
        assertThat(objectMapper.readValue(json, ProsecutionWithReferenceData.class).getCaseUrnExistsInCp(), is(Boolean.TRUE));
    }

    private static ProsecutionWithReferenceData singleCivilCase(final Boolean caseUrnExistsInCp) {
        final ProsecutionWithReferenceData prosecutionWithReferenceData = new ProsecutionWithReferenceData(Prosecution.prosecution()
                .withChannel(Channel.CIVIL)
                .withIsCivil(true)
                .withCaseDetails(CaseDetails.caseDetails()
                        .withCaseId(randomUUID())
                        .withInitiationCode("S")
                        .withProsecutorCaseReference("PAR-200")
                        .build())
                .withDefendants(new ArrayList<>())
                .build());
        prosecutionWithReferenceData.setCaseUrnExistsInCp(caseUrnExistsInCp);
        return prosecutionWithReferenceData;
    }

    private static GroupProsecutionList groupProsecutionList(final Boolean caseUrnExistsInCp) {
        final GroupProsecutionWithReferenceData item = new GroupProsecutionWithReferenceData(GroupProsecution.groupProsecution()
                .withGroupId(randomUUID())
                .withIsGroupMaster(true)
                .withIsCivil(true)
                .withCaseDetails(CaseDetails.caseDetails()
                        .withCaseId(randomUUID())
                        .withInitiationCode("S")
                        .withProsecutorCaseReference("PAR-100")
                        .build())
                .build());
        item.setCaseUrnExistsInCp(caseUrnExistsInCp);
        final List<GroupProsecutionWithReferenceData> items = new ArrayList<>();
        items.add(item);
        return new GroupProsecutionList(items, randomUUID(), Channel.CIVIL);
    }
}
