package uk.gov.moj.cpp.prosecution.casefile.domain;

import uk.gov.moj.cpp.prosecution.casefile.json.schemas.CaseDetails;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Defendant;


@SuppressWarnings("squid:S2384")
public class DefendantWithReferenceData {

    private final Defendant defendant;
    private final ReferenceDataVO referenceDataVO;
    private final CaseDetails caseDetails;

    private  final boolean isMCCWithListNewHearing;
    private final boolean isMCC ;
    private final boolean isInactiveMigratedCase;
    private boolean isCivil;
    private final boolean isSpi;



    public DefendantWithReferenceData(final Defendant defendant, ReferenceDataVO referenceDataVO, CaseDetails caseDetails) {
        this.defendant = defendant;
        this.referenceDataVO = referenceDataVO;
        this.caseDetails = caseDetails;
        this.isMCCWithListNewHearing = false;
        this.isMCC = false;
        this.isInactiveMigratedCase = false;
        this.isSpi = false;
    }

    public DefendantWithReferenceData(final Defendant defendant, ReferenceDataVO referenceDataVO, CaseDetails caseDetails, boolean  isMCCWithListNewHearing, boolean isMCC, final boolean isInactiveMigratedCase, final boolean isCivil) {
        this(defendant, referenceDataVO, caseDetails, isMCCWithListNewHearing, isMCC, isInactiveMigratedCase, isCivil, false);
    }

    @SuppressWarnings("squid:S00107")
    public DefendantWithReferenceData(final Defendant defendant, ReferenceDataVO referenceDataVO, CaseDetails caseDetails, boolean  isMCCWithListNewHearing, boolean isMCC, final boolean isInactiveMigratedCase, final boolean isCivil, final boolean isSpi) {
        this.defendant = defendant;
        this.referenceDataVO = referenceDataVO;
        this.caseDetails = caseDetails;
        this.isMCCWithListNewHearing = isMCCWithListNewHearing;
        this.isMCC = isMCC;
        this.isInactiveMigratedCase = isInactiveMigratedCase;
        this.isCivil = isCivil;
        this.isSpi = isSpi;
    }

    public Defendant getDefendant() {
        return defendant;
    }

    public ReferenceDataVO getReferenceDataVO() {
        return referenceDataVO;
    }

    public CaseDetails getCaseDetails() {
        return caseDetails;
    }

    public boolean isMCCWithListNewHearing() {
        return isMCCWithListNewHearing;
    }

    public boolean isInactiveMigratedCase() {
        return isInactiveMigratedCase;
    }

    public boolean isMCC() {
        return isMCC;
    }

    public boolean isCivil() {
        return isCivil;
    }

    public boolean isSpi() {
        return isSpi;
    }
}
