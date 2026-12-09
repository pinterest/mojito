package com.box.l10n.mojito.service.branch;

import com.box.l10n.mojito.entity.Branch;
import com.box.l10n.mojito.entity.BranchGitInfo;
import com.box.l10n.mojito.service.assetTextUnit.AssetTextUnitRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes {@link BranchGitInfo} rows, each call in its own transaction.
 *
 * <p>Each public method is {@code REQUIRES_NEW}: it suspends the caller's transaction, so a failure
 * here rolls back only this write and leaves the caller's transaction usable. {@link
 * BranchGitInfoService} calls these methods from another bean, so the transactions apply with
 * either proxy-based or AspectJ transaction management.
 *
 * <p>Methods throw on failure. {@link BranchGitInfoService} catches and logs the errors.
 */
@Component
public class BranchGitInfoWriter {

  static Logger logger = LoggerFactory.getLogger(BranchGitInfoWriter.class);

  private final BranchGitInfoRepository branchGitInfoRepository;

  private final AssetTextUnitRepository assetTextUnitRepository;

  public BranchGitInfoWriter(
      BranchGitInfoRepository branchGitInfoRepository,
      AssetTextUnitRepository assetTextUnitRepository) {
    this.branchGitInfoRepository = branchGitInfoRepository;
    this.assetTextUnitRepository = assetTextUnitRepository;
  }

  /**
   * Creates or updates the row of the branch with the given commit, skipping the write if the
   * stored commit is the same.
   *
   * @param gitCommit a normalized full SHA
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void saveGitCommit(Branch branch, String gitCommit) {
    BranchGitInfo branchGitInfo =
        branchGitInfoRepository
            .findByBranch(branch)
            .orElseGet(
                () -> {
                  BranchGitInfo newBranchGitInfo = new BranchGitInfo();
                  newBranchGitInfo.setBranch(branch);
                  return newBranchGitInfo;
                });

    if (gitCommit.equals(branchGitInfo.getGitCommit())) {
      logger.debug("Git commit of branch '{}' is unchanged", branch.getName());
      return;
    }

    logger.debug("Save git commit '{}' for branch '{}'", gitCommit, branch.getName());
    branchGitInfo.setGitCommit(gitCommit);
    branchGitInfoRepository.saveAndFlush(branchGitInfo);
  }

  /**
   * Deletes the row of the branch if the branch no longer provides the usages of any text unit in
   * the repository, i.e. it has no asset text unit in the merged extraction of a non-deleted asset.
   *
   * <p>The check and the delete run in the same transaction but are not atomic with a concurrent
   * push of the same branch: if that push saves a new commit before its merge commits, the check
   * can miss its text units and delete the new commit. The branch then has no commit until its next
   * push, which only degrades its location links.
   */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void deleteGitCommitIfBranchHasNoTextUnits(Long branchId) {
    boolean branchHasTextUnits =
        !assetTextUnitRepository
            .findIdsInLastSuccessfulAssetExtractionsByBranchId(branchId, PageRequest.of(0, 1))
            .isEmpty();

    if (branchHasTextUnits) {
      logger.debug("Branch id: {} still provides text units, keep its git commit", branchId);
      return;
    }

    logger.debug("Branch id: {} provides no text units, delete its git commit", branchId);
    branchGitInfoRepository.deleteByBranchId(branchId);
  }

  /** Deletes the row of the branch, if any. */
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void deleteGitCommit(Long branchId) {
    int deleted = branchGitInfoRepository.deleteByBranchId(branchId);
    logger.debug("Deleted {} git commit row(s) for branch id: {}", deleted, branchId);
  }
}
