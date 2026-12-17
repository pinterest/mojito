package com.box.l10n.mojito.service.branch.notification.slack;

import static org.slf4j.LoggerFactory.getLogger;

import com.box.l10n.mojito.service.branch.notification.BranchNotificationMessageSender;
import com.box.l10n.mojito.service.branch.notification.BranchNotificationMessageSenderException;
import com.box.l10n.mojito.service.branch.notification.BranchNotificationRecipientUnreachableException;
import com.box.l10n.mojito.slack.SlackClient;
import com.box.l10n.mojito.slack.SlackClientException;
import com.box.l10n.mojito.slack.request.Message;
import com.box.l10n.mojito.slack.response.ChatPostMessageResponse;
import com.box.l10n.mojito.thirdpartynotification.slack.SlackChannels;
import com.google.common.base.Preconditions;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;

public class BranchNotificationMessageSenderSlack implements BranchNotificationMessageSender {

  /** logger */
  static Logger logger = getLogger(BranchNotificationMessageSenderSlack.class);

  /**
   * Slack API error codes meaning the message recipient doesn't exist or can't be messaged. Codes
   * are taken from the "Errors" section of each method called by {@link SlackClient}:
   *
   * <ul>
   *   <li>chat.postMessage: https://docs.slack.dev/reference/methods/chat.postMessage
   *   <li>users.lookupByEmail: https://docs.slack.dev/reference/methods/users.lookupByEmail
   *   <li>conversations.open: https://docs.slack.dev/reference/methods/conversations.open
   * </ul>
   *
   * <p>Errors pointing at the bot or workspace setup (e.g. "not_in_channel", "no_permission",
   * "restricted_action") are deliberately excluded so they keep failing the job.
   */
  static final Set<String> RECIPIENT_UNREACHABLE_ERRORS =
      Set.of(
          // chat.postMessage
          "channel_not_found",
          "is_archived",
          "messages_tab_disabled",
          // users.lookupByEmail (also returned for deactivated users)
          "users_not_found",
          // conversations.open
          "user_not_found",
          "user_disabled",
          "user_not_visible");

  String id;

  SlackClient slackClient;

  SlackChannels slackChannels;
  BranchNotificationMessageBuilderSlack branchNotificationMessageBuilderSlack;

  String userEmailPattern;
  boolean useDirectMessage;
  boolean githubPR;

  List<Pattern> blockedUserPatterns;

  public BranchNotificationMessageSenderSlack(
      String id,
      SlackClient slackClient,
      SlackChannels slackChannels,
      BranchNotificationMessageBuilderSlack branchNotificationMessageBuilderSlack,
      String userEmailPattern,
      boolean useDirectMessage,
      boolean isGithubPR,
      List<Pattern> blockedUserPatterns) {
    this.id = id;
    this.slackClient = Preconditions.checkNotNull(slackClient);
    this.slackChannels = Preconditions.checkNotNull(slackChannels);
    this.branchNotificationMessageBuilderSlack =
        Preconditions.checkNotNull(branchNotificationMessageBuilderSlack);
    this.userEmailPattern = Preconditions.checkNotNull(userEmailPattern);
    this.useDirectMessage = useDirectMessage;
    this.githubPR = isGithubPR;
    this.blockedUserPatterns = blockedUserPatterns;
  }

  @Override
  public String sendNewMessage(
      String branchName, String repoName, String username, List<String> sourceStrings)
      throws BranchNotificationMessageSenderException {
    logger.debug("sendNewMessage to: {}", username);

    try {
      Message message =
          branchNotificationMessageBuilderSlack.getNewMessage(
              slackChannels.getSlackChannelForDirectOrBotMessage(
                  useDirectMessage, username, userEmailPattern),
              branchName,
              sourceStrings);

      ChatPostMessageResponse chatPostMessageResponse = slackClient.sendInstantMessage(message);
      return chatPostMessageResponse.getTs();
    } catch (SlackClientException sce) {
      throw toSenderException(sce);
    }
  }

  @Override
  public String sendUpdatedMessage(
      String branchName,
      String repoName,
      String username,
      String messageId,
      List<String> sourceStrings)
      throws BranchNotificationMessageSenderException {
    logger.debug("sendUpdatedMessage to: {}", username);

    try {
      Message message =
          branchNotificationMessageBuilderSlack.getUpdatedMessage(
              slackChannels.getSlackChannelForDirectOrBotMessage(
                  useDirectMessage, username, userEmailPattern),
              messageId,
              branchName,
              sourceStrings);

      ChatPostMessageResponse chatPostMessageResponse = slackClient.sendInstantMessage(message);
      return chatPostMessageResponse.getTs();
    } catch (SlackClientException sce) {
      throw toSenderException(sce);
    }
  }

  @Override
  public void sendTranslatedMessage(
      String branchName, String username, String messageId, String safeI18NCommit)
      throws BranchNotificationMessageSenderException {
    logger.debug("sendTranslatedMessage to: {}", username);

    try {
      Message message =
          branchNotificationMessageBuilderSlack.getTranslatedMessage(
              slackChannels.getSlackChannelForDirectOrBotMessage(
                  useDirectMessage, username, userEmailPattern),
              messageId,
              branchName,
              safeI18NCommit);

      ChatPostMessageResponse chatPostMessageResponse = slackClient.sendInstantMessage(message);
    } catch (SlackClientException sce) {
      throw toSenderException(sce);
    }
  }

  @Override
  public void sendScreenshotMissingMessage(String branchName, String messageId, String username)
      throws BranchNotificationMessageSenderException {
    logger.debug("sendScreenshotMissingMessage to: {}", username);

    try {
      Message message =
          branchNotificationMessageBuilderSlack.getScreenshotMissingMessage(
              slackChannels.getSlackChannelForDirectOrBotMessage(
                  useDirectMessage, username, userEmailPattern),
              messageId);

      ChatPostMessageResponse chatPostMessageResponse = slackClient.sendInstantMessage(message);
    } catch (SlackClientException sce) {
      throw toSenderException(sce);
    }
  }

  /**
   * Maps a {@link SlackClientException} to the exception reported to the notification service.
   *
   * <p>Slack errors meaning the recipient can't be reached (unknown or deactivated user, handle
   * that doesn't resolve) are thrown as {@link BranchNotificationRecipientUnreachableException}.
   * Any other error, including configuration problems such as "missing_scope" or "invalid_auth", is
   * returned as a {@link BranchNotificationMessageSenderException} so it fails the job.
   */
  BranchNotificationMessageSenderException toSenderException(SlackClientException sce) {
    if (sce.getError() != null && RECIPIENT_UNREACHABLE_ERRORS.contains(sce.getError())) {
      throw new BranchNotificationRecipientUnreachableException(sce.getError(), sce);
    }
    return new BranchNotificationMessageSenderException(sce);
  }

  @Override
  public String getId() {
    return id;
  }

  @Override
  public boolean isUserAllowed(String username) {
    for (Pattern blockedUserPattern : blockedUserPatterns) {
      if (blockedUserPattern.matcher(username).matches()) {
        return false;
      }
    }
    return true;
  }
}
