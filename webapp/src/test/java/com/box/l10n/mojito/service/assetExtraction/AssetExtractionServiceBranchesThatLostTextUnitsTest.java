package com.box.l10n.mojito.service.assetExtraction;

import static com.box.l10n.mojito.service.assetExtraction.LocalBranchToEntityBranchConverter.NULL_BRANCH_TEXT_PLACEHOLDER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.box.l10n.mojito.localtm.merger.BranchData;
import com.box.l10n.mojito.localtm.merger.BranchStateTextUnit;
import com.box.l10n.mojito.localtm.merger.MultiBranchState;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests of how {@link AssetExtractionService} finds the branches that lost text units to
 * another branch when a state is merged into the asset's merged extraction.
 */
public class AssetExtractionServiceBranchesThatLostTextUnitsTest {

  static final String PR_1 = "owner/repository/pull/1";

  static final String PR_2 = "owner/repository/pull/2";

  static final String MASTER = AssetExtractionService.PRIMARY_BRANCH;

  AssetExtractionService assetExtractionService;

  @BeforeEach
  public void setUp() {
    assetExtractionService = new AssetExtractionService();
    assetExtractionService.localBranchToEntityBranchConverter =
        new LocalBranchToEntityBranchConverter();
  }

  /**
   * @param ownerThenOtherBranches branch names in priority order, the first is the owner
   */
  static BranchStateTextUnit textUnit(String md5, String... ownerThenOtherBranches) {
    ImmutableMap.Builder<String, BranchData> branchDatas = ImmutableMap.builder();
    for (String branchName : ownerThenOtherBranches) {
      branchDatas.put(branchName, BranchData.of().withUsages(ImmutableSet.of(md5 + ".js:1")));
    }
    return BranchStateTextUnit.builder()
        .md5(md5)
        .name(md5)
        .source(md5)
        .branchNameToBranchDatas(branchDatas.build())
        .build();
  }

  static MultiBranchState state(BranchStateTextUnit... textUnits) {
    return MultiBranchState.builder().branchStateTextUnits(ImmutableList.copyOf(textUnits)).build();
  }

  @Test
  public void returnsPreviousOwnerWhenAnotherBranchTakesOverTextUnit() {
    MultiBranchState base = state(textUnit("a", PR_1));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(
            base, ImmutableSet.of(textUnit("a", MASTER, PR_1)));

    assertEquals(ImmutableSet.of(PR_1), lost);
  }

  @Test
  public void ignoresTextUnitWhoseOwnerIsUnchanged() {
    MultiBranchState base = state(textUnit("a", PR_1));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(
            base, ImmutableSet.of(textUnit("a", PR_1, PR_2)));

    assertTrue(lost.isEmpty());
  }

  @Test
  public void ignoresTextUnitWhoseOnlyUsagesChanged() {
    MultiBranchState base = state(textUnit("a", PR_1));
    BranchStateTextUnit updated =
        textUnit("a", PR_1)
            .withBranchNameToBranchDatas(
                ImmutableMap.of(PR_1, BranchData.of().withUsages(ImmutableSet.of("a.js:42"))));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(base, ImmutableSet.of(updated));

    assertTrue(lost.isEmpty());
  }

  @Test
  public void ignoresTextUnitsNotInUpdated() {
    // "a" was removed and "b" is new: neither is in the updated set
    MultiBranchState base = state(textUnit("a", PR_1));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(base, ImmutableSet.of());

    assertTrue(lost.isEmpty());
  }

  @Test
  public void ignoresBaseTextUnitWithoutBranch() {
    MultiBranchState base = state(textUnit("a"));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(
            base, ImmutableSet.of(textUnit("a", MASTER)));

    assertTrue(lost.isEmpty());
  }

  @Test
  public void returnsEachPreviousOwnerOnce() {
    MultiBranchState base =
        state(textUnit("a", PR_1), textUnit("b", PR_1), textUnit("c", PR_2), textUnit("d", PR_2));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(
            base,
            ImmutableSet.of(
                textUnit("a", MASTER, PR_1),
                textUnit("b", MASTER, PR_1),
                textUnit("c", MASTER, PR_2),
                textUnit("d", PR_2)));

    assertEquals(ImmutableSet.of(PR_1, PR_2), lost);
  }

  @Test
  public void returnsLocalNameOfBranchWithoutName() {
    MultiBranchState base = state(textUnit("a", NULL_BRANCH_TEXT_PLACEHOLDER));

    ImmutableSet<String> lost =
        assetExtractionService.getLocalBranchNamesThatLostTextUnits(
            base, ImmutableSet.of(textUnit("a", MASTER, NULL_BRANCH_TEXT_PLACEHOLDER)));

    assertEquals(ImmutableSet.of(NULL_BRANCH_TEXT_PLACEHOLDER), lost);
  }

  @Test
  public void toEntityBranchNamesLeavesOutBranchWithoutName() {
    ImmutableSet<String> entityBranchNames =
        assetExtractionService.toEntityBranchNames(
            ImmutableSet.of(PR_1, NULL_BRANCH_TEXT_PLACEHOLDER));

    assertEquals(ImmutableSet.of(PR_1), entityBranchNames);
  }
}
