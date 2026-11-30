package uk.gov.moj.cpp.prosecution.casefile.domain;

import uk.gov.moj.cpp.prosecution.casefile.json.schemas.GroupProsecution;

import java.io.Serializable;

public class GroupProsecutionWithReferenceData implements Serializable {

    private static final long serialVersionUID = 1L;

    private final GroupProsecution groupProsecution;

    private ReferenceDataVO referenceDataVO = new ReferenceDataVO();

    private Boolean caseUrnExistsInCp;


    public GroupProsecutionWithReferenceData(final GroupProsecution groupProsecution) {
        this.groupProsecution = groupProsecution;
    }

    public GroupProsecution getGroupProsecution() {
        return groupProsecution;
    }

    public ReferenceDataVO getReferenceDataVO() {
        return referenceDataVO;
    }

    public void setReferenceDataVO(ReferenceDataVO referenceDataVO) {
        this.referenceDataVO = referenceDataVO;
    }

    /**
     * TRUE when progression reports this case's prosecutorCaseReference as already used in Common Platform
     * (existing case or court application); otherwise null. Never set to FALSE, so accepted cases keep the
     * persisted group-cases-* event payloads unchanged.
     */
    public Boolean getCaseUrnExistsInCp() {
        return caseUrnExistsInCp;
    }

    public void setCaseUrnExistsInCp(final Boolean caseUrnExistsInCp) {
        this.caseUrnExistsInCp = caseUrnExistsInCp;
    }
}
