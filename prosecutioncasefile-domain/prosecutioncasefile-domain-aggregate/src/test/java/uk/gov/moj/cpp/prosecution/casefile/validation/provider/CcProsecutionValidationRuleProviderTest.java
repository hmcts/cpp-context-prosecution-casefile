package uk.gov.moj.cpp.prosecution.casefile.validation.provider;

import static java.util.Arrays.asList;
import static java.util.Collections.frequency;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import uk.gov.moj.cpp.prosecution.casefile.domain.DefendantWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.domain.GroupProsecutionList;
import uk.gov.moj.cpp.prosecution.casefile.domain.ProsecutionWithReferenceData;
import uk.gov.moj.cpp.prosecution.casefile.json.schemas.Channel;
import uk.gov.moj.cpp.prosecution.casefile.service.ReferenceDataQueryService;
import uk.gov.moj.cpp.prosecution.casefile.validation.CaseType;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.CaseInitiationValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.CaseMarkersValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.CaseUrnAlreadyExistsValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.ProsecutorReferenceDataValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.SummonsCodeValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.ValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.CorporateDefendantPrimaryEmailAddressValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.CorporateDefendantSecondaryEmailAddressValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.CroNumberSpiValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.CroNumberValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.DateOfHearingPastDateValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.DateOfHearingValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.DefendantInitiationCodeValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.DefendantPerceivedBirthYearValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.IndividualDefendantPrimaryEmailAddressValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.IndividualDefendantSecondaryEmailAddressValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.ObservedEthnicityValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.ParentGuardianObservedEthnicityValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.ParentGuardianPrimaryEmailAddressValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.ParentGuardianSecondaryEmailAddressValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.ParentGuardianSelfDefinedEthnicityValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.PncIdSpiValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.PncIdValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.PostCodeValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.SelfDefinedEthnicityValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.ChargeDateValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.OffenceAlcoholLevelValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.OffenceBackDutyValidationRuleAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.OffenceDrugLevelAmountValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.OffenceDrugLevelMethodValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.OffenceGenericValidationAndEnricherRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.StatementOfFactsValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.defendant.offence.StatementOfFactsWelshValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.groupcases.CaseCountValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.groupcases.HearingDateValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.groupcases.OneDefendantPerProsecutionCaseValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.groupcases.OneOffencePerDefendantValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.groupcases.SameOffenceCodeValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.prosecutor.ProsecutorAOCPValidationRule;
import uk.gov.moj.cpp.prosecution.casefile.validation.rules.prosecutor.ProsecutorSJPValidationRule;

import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class CcProsecutionValidationRuleProviderTest {

    private static final String INITIATION_CODE_CHARGE_CASE = "C";
    private static final String INITIATION_CODE_FOR_SUMMONS = "S";
    private static final String INITIATION_CODE_FOR_SJP = "J";
    private static final String INITIATION_CODE_FOR_OTHER = "O";

    private static final List<Class<?>> GROUP_CIVIL_RULES_SHARED_WITH_SINGLE_CIVIL = asList(
            SelfDefinedEthnicityValidationAndEnricherRule.class,
            ParentGuardianSelfDefinedEthnicityValidationAndEnricherRule.class,
            ObservedEthnicityValidationAndEnricherRule.class,
            ParentGuardianObservedEthnicityValidationAndEnricherRule.class,
            IndividualDefendantPrimaryEmailAddressValidationRule.class,
            IndividualDefendantSecondaryEmailAddressValidationRule.class,
            CorporateDefendantPrimaryEmailAddressValidationRule.class,
            CorporateDefendantSecondaryEmailAddressValidationRule.class,
            ParentGuardianPrimaryEmailAddressValidationRule.class,
            ParentGuardianSecondaryEmailAddressValidationRule.class,
            DefendantPerceivedBirthYearValidationRule.class,
            PostCodeValidationRule.class);

    private static final List<Class<?>> RULES_NOT_APPLIED_TO_GROUP_CIVIL = asList(
            OffenceAlcoholLevelValidationAndEnricherRule.class,
            OffenceDrugLevelMethodValidationAndEnricherRule.class,
            OffenceDrugLevelAmountValidationAndEnricherRule.class,
            OffenceBackDutyValidationRuleAndEnricherRule.class,
            OffenceGenericValidationAndEnricherRule.class,
            PncIdSpiValidationRule.class,
            CroNumberSpiValidationRule.class,
            DefendantInitiationCodeValidationRule.class,
            DateOfHearingValidationAndEnricherRule.class);

    @Test
    public void shouldValidateDefendantValidateSpiRules() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_CHARGE_CASE, Channel.SPI,Boolean.FALSE, Boolean.FALSE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CroNumberSpiValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(PncIdSpiValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CroNumberValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(PncIdValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(OffenceGenericValidationAndEnricherRule.class)));
    }


    @Test
    public void shouldValidateSJPCaseCreationValidationRule() {

        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>>  validationRules = CcProsecutionValidationRuleProvider
                .getCaseValidationRules(INITIATION_CODE_FOR_SJP);

        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(ProsecutorAOCPValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CaseInitiationValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(SummonsCodeValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(ProsecutorReferenceDataValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(ProsecutorSJPValidationRule.class)));


    }

    @Test
    public void shouldValidateTheDefendantForStatementOfFactsWhenSummonsIsInitiationFromCPPIChannel() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_SUMMONS, Channel.CPPI,Boolean.FALSE, Boolean.FALSE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(StatementOfFactsValidationRule.class)));
    }

    @Test
    public void shouldValidateTheDefendantForStatementOfFactsWhenSummonsIsInitiationFromSPIChannel() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_SUMMONS, Channel.SPI,Boolean.FALSE, Boolean.FALSE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(StatementOfFactsValidationRule.class)));
    }

    @Test
    public void shouldValidateDefendantValidateCPPIRules() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_CHARGE_CASE, Channel.CPPI,Boolean.FALSE, Boolean.FALSE);

        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CroNumberSpiValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(PncIdSpiValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CroNumberValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(PncIdValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(OffenceGenericValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldValidateDefendantValidateMCCRules() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_CHARGE_CASE, Channel.MCC,Boolean.FALSE, Boolean.FALSE);

        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CroNumberSpiValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(PncIdSpiValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CroNumberValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(PncIdValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(OffenceGenericValidationAndEnricherRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CroNumberSpiValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(PncIdSpiValidationRule.class)));
        assertFalse(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(StatementOfFactsValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CroNumberValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(PncIdValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).noneMatch(s -> s.equals(StatementOfFactsWelshValidationRule.class)));
    }

    @Test
    public void verifyGroupCasesValidationRules() {

        final List<ValidationRule<GroupProsecutionList, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider.getGroupCasesValidationRules();

        assertTrue(validationRules.stream().map((Function<ValidationRule<GroupProsecutionList, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<GroupProsecutionList, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CaseCountValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<GroupProsecutionList, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<GroupProsecutionList, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(OneDefendantPerProsecutionCaseValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<GroupProsecutionList, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<GroupProsecutionList, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(OneOffencePerDefendantValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<GroupProsecutionList, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<GroupProsecutionList, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(SameOffenceCodeValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<GroupProsecutionList, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<GroupProsecutionList, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(HearingDateValidationRule.class)));

    }

    @Test
    public void shouldIncludeDateOfHearingPastDateValidationRuleForOtherInitiationCodeWhenChannelIsCivilAndIsCivilIsTrue() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.TRUE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingPastDateValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldIncludeDateOfHearingPastDateValidationRuleForSummonsInitiationCodeWhenChannelIsCivilAndIsCivilIsTrue() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_SUMMONS, Channel.CIVIL, Boolean.TRUE, Boolean.TRUE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingPastDateValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldIncludeDateOfHearingPastDateValidationRuleForOtherInitiationCodeWhenChannelIsCivilAndIsCivilIsTrueForGroupCase() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.TRUE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingPastDateValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldIncludeDateOfHearingPastDateValidationRuleForSummonsInitiationCodeWhenChannelIsCivilAndIsCivilIsTrueForGroupCase() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_SUMMONS, Channel.CIVIL, Boolean.TRUE, Boolean.TRUE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingPastDateValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldApplySingleCivilDefendantRulesToGroupCivilCasesExceptOffencePncCroAndInitiationCodeRules() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> singleCaseRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.FALSE);

        assertFalse(ruleClassesOf(singleCaseRules).contains(ChargeDateValidationRule.class));
        assertTrue(ruleClassesOf(singleCaseRules).containsAll(asList(ObservedEthnicityValidationAndEnricherRule.class, DefendantInitiationCodeValidationRule.class, PostCodeValidationRule.class)));
        assertFalse(ruleClassesOf(singleCaseRules).contains(DateOfHearingPastDateValidationAndEnricherRule.class));

        for (final String initiationCode : asList(INITIATION_CODE_FOR_SUMMONS, INITIATION_CODE_FOR_OTHER)) {
            final List<Class<?>> groupCaseRuleClasses = ruleClassesOf(CcProsecutionValidationRuleProvider
                    .getDefendantValidationRules(initiationCode, Channel.CIVIL, Boolean.TRUE, Boolean.TRUE));

            GROUP_CIVIL_RULES_SHARED_WITH_SINGLE_CIVIL.forEach(ruleClass ->
                    assertEquals(1, frequency(groupCaseRuleClasses, ruleClass), initiationCode + " group civil rules should contain " + ruleClass.getSimpleName() + " once"));
            RULES_NOT_APPLIED_TO_GROUP_CIVIL.forEach(ruleClass ->
                    assertFalse(groupCaseRuleClasses.contains(ruleClass), initiationCode + " group civil rules should not contain " + ruleClass.getSimpleName()));
            assertFalse(groupCaseRuleClasses.contains(ChargeDateValidationRule.class));
            assertTrue(groupCaseRuleClasses.contains(DateOfHearingPastDateValidationAndEnricherRule.class));
            assertEquals(groupCaseRuleClasses.size(), groupCaseRuleClasses.stream().distinct().count(), initiationCode + " group civil rules should not repeat a rule");
        }

        // MCC civil shares the base group civil rule set; the group-only additions must not reach it a second time
        final List<Class<?>> mccCivilRuleClasses = ruleClassesOf(CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_SUMMONS, Channel.MCC, Boolean.TRUE, Boolean.FALSE));
        GROUP_CIVIL_RULES_SHARED_WITH_SINGLE_CIVIL.forEach(ruleClass ->
                assertTrue(frequency(mccCivilRuleClasses, ruleClass) <= 1, "MCC civil rules should not contain " + ruleClass.getSimpleName() + " twice"));
        assertEquals(1, frequency(mccCivilRuleClasses, SelfDefinedEthnicityValidationAndEnricherRule.class));
        assertFalse(mccCivilRuleClasses.contains(PostCodeValidationRule.class));
    }

    private static List<Class<?>> ruleClassesOf(final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> rules) {
        return rules.stream().<Class<?>>map(Object::getClass).toList();
    }

    @Test
    public void shouldIncludeDateOfHearingMoreThan31DaysInPastRuleOnlyForSingleCivilCase() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> singleCivilCaseRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.FALSE);
        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> groupCivilCaseRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.TRUE);
        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> mccCivilCaseRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.MCC, Boolean.TRUE, Boolean.FALSE);

        assertTrue(singleCivilCaseRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule.class)));
        assertFalse(groupCivilCaseRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule.class)));
        assertFalse(mccCivilCaseRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldNotDuplicateOverlappingRulesForSingleCivilCase() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> singleCivilCaseRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.FALSE);

        final long distinctRuleClassCount = singleCivilCaseRules.stream()
                .map(ValidationRule::getClass)
                .distinct()
                .count();

        assertEquals(singleCivilCaseRules.size(), distinctRuleClassCount,
                "Single civil case defendant validation rules should not contain the same rule class more than once");
    }

    @Test
    public void shouldUseDateOfHearingInThePastRuleForSingleCivilSummonsCase() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> summonsRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_SUMMONS, Channel.CIVIL, Boolean.TRUE, Boolean.FALSE);

        assertTrue(summonsRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingPastDateValidationAndEnricherRule.class)));
        assertFalse(summonsRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldUseDateOfHearingMoreThan31DaysInPastRuleForSingleCivilOtherCase() {

        final List<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>> otherRules = CcProsecutionValidationRuleProvider
                .getDefendantValidationRules(INITIATION_CODE_FOR_OTHER, Channel.CIVIL, Boolean.TRUE, Boolean.FALSE);

        assertTrue(otherRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingMoreThan31DaysInPastValidationAndEnricherRule.class)));
        assertFalse(otherRules.stream().map((Function<ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<DefendantWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(DateOfHearingPastDateValidationAndEnricherRule.class)));
    }

    @Test
    public void verifyCasesValidationRules() {

        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider.getCaseValidationRulesForCivil(null);

        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CaseInitiationValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(ProsecutorReferenceDataValidationRule.class)));

    }

    @Test
    public void verifyGroupCasesValidationRulesWithSummonsCode() {

        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider.getCaseValidationRulesForCivil(CaseType.SUMMONS.getCode());

        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(CaseInitiationValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(ProsecutorReferenceDataValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s-> s.equals(SummonsCodeValidationRule.class)));
    }

    @Test
    public void civilSummonsCaseRules_should_includeCaseUrnAlreadyExistsRule() {
        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider.getCaseValidationRulesForCivil(CaseType.SUMMONS.getCode());

        assertTrue(validationRules.stream().anyMatch(rule -> rule instanceof CaseUrnAlreadyExistsValidationRule));
    }

    @Test
    public void civilNonSummonsCaseRules_should_includeCaseUrnAlreadyExistsRule() {
        // Part D (D7): single civil "O" cases are checked too. A no-op for group "O" cases, whose flag is never set.
        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider.getCaseValidationRulesForCivil("O");

        assertTrue(validationRules.stream().anyMatch(rule -> rule instanceof CaseUrnAlreadyExistsValidationRule));
    }

    @Test
    public void shouldReturnCivilCaseValidationRulesWhenIsCivilTrue() {

        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRules = CcProsecutionValidationRuleProvider
                .getCaseValidationRules(INITIATION_CODE_CHARGE_CASE, Boolean.TRUE);

        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CaseInitiationValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(ProsecutorReferenceDataValidationRule.class)));
        assertTrue(validationRules.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CaseMarkersValidationAndEnricherRule.class)));
    }

    @Test
    public void shouldReturnStandardCaseValidationRulesWhenIsCivilFalseOrNull() {

        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRulesForFalse = CcProsecutionValidationRuleProvider
                .getCaseValidationRules(INITIATION_CODE_CHARGE_CASE, Boolean.FALSE);
        final List<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>> validationRulesForNull = CcProsecutionValidationRuleProvider
                .getCaseValidationRules(INITIATION_CODE_CHARGE_CASE, null);

        assertTrue(validationRulesForFalse.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CaseMarkersValidationAndEnricherRule.class)));
        assertTrue(validationRulesForNull.stream().map((Function<ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>, ? extends Class<? extends ValidationRule>>) ValidationRule<ProsecutionWithReferenceData, ReferenceDataQueryService>::getClass).anyMatch(s -> s.equals(CaseMarkersValidationAndEnricherRule.class)));
        // the progression URN rule is civil-only
        assertFalse(validationRulesForFalse.stream().anyMatch(rule -> rule instanceof CaseUrnAlreadyExistsValidationRule));
        assertFalse(validationRulesForNull.stream().anyMatch(rule -> rule instanceof CaseUrnAlreadyExistsValidationRule));
    }

}
