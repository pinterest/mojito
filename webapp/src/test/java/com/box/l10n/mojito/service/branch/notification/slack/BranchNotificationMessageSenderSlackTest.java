package com.box.l10n.mojito.service.branch.notification.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.box.l10n.mojito.service.branch.notification.BranchNotificationMessageSenderException;
import com.box.l10n.mojito.service.branch.notification.BranchNotificationRecipientUnreachableException;
import com.box.l10n.mojito.slack.SlackClient;
import com.box.l10n.mojito.slack.SlackClientException;
import com.box.l10n.mojito.slack.request.Message;
import com.box.l10n.mojito.thirdpartynotification.slack.SlackChannels;
import java.util.List;
import org.junit.Before;
import org.junit.Test;

public class BranchNotificationMessageSenderSlackTest {

  SlackClient slackClient = mock(SlackClient.class);
  SlackChannels slackChannels = mock(SlackChannels.class);
  BranchNotificationMessageBuilderSlack messageBuilder =
      mock(BranchNotificationMessageBuilderSlack.class);

  BranchNotificationMessageSenderSlack sender;

  @Before
  public void setUp() throws SlackClientException {
    when(slackChannels.getSlackChannelForDirectOrBotMessage(anyBoolean(), anyString(), anyString()))
        .thenReturn("@someuser");
    when(messageBuilder.getNewMessage(anyString(), anyString(), any())).thenReturn(new Message());
    sender =
        new BranchNotificationMessageSenderSlack(
            "slack-test",
            slackClient,
            slackChannels,
            messageBuilder,
            "{0}@test.com",
            false,
            false,
            List.of());
  }

  @Test
  public void channelNotFoundIsRecipientUnreachable() throws SlackClientException {
    when(slackClient.sendInstantMessage(any()))
        .thenThrow(
            new SlackClientException(
                "Cannot post message in chat: channel_not_found", "channel_not_found"));

    assertThatThrownBy(() -> sender.sendNewMessage("branch", "repo", "someuser", List.of("s")))
        .isInstanceOf(BranchNotificationRecipientUnreachableException.class)
        .satisfies(
            t ->
                assertThat(((BranchNotificationRecipientUnreachableException) t).getReason())
                    .isEqualTo("channel_not_found"));
  }

  @Test
  public void usersNotFoundOnLookupIsRecipientUnreachable() throws SlackClientException {
    when(slackChannels.getSlackChannelForDirectOrBotMessage(anyBoolean(), anyString(), anyString()))
        .thenThrow(
            new SlackClientException(
                "Cannot lookup user by email: someuser@test.com (users_not_found)",
                "users_not_found"));

    assertThatThrownBy(() -> sender.sendNewMessage("branch", "repo", "someuser", List.of("s")))
        .isInstanceOf(BranchNotificationRecipientUnreachableException.class)
        .satisfies(
            t ->
                assertThat(((BranchNotificationRecipientUnreachableException) t).getReason())
                    .isEqualTo("users_not_found"));
  }

  @Test
  public void archivedChannelAndDisabledMessagesTabAreRecipientUnreachable()
      throws SlackClientException {
    for (String error : List.of("is_archived", "messages_tab_disabled")) {
      doThrow(new SlackClientException("Cannot post message in chat: " + error, error))
          .when(slackClient)
          .sendInstantMessage(any());

      assertThatThrownBy(() -> sender.sendNewMessage("branch", "repo", "someuser", List.of("s")))
          .isInstanceOf(BranchNotificationRecipientUnreachableException.class)
          .satisfies(
              t ->
                  assertThat(((BranchNotificationRecipientUnreachableException) t).getReason())
                      .isEqualTo(error));
    }
  }

  @Test
  public void configurationErrorIsSenderException() throws SlackClientException {
    when(slackClient.sendInstantMessage(any()))
        .thenThrow(
            new SlackClientException(
                "Cannot post message in chat: missing_scope", "missing_scope"));

    assertThatThrownBy(() -> sender.sendNewMessage("branch", "repo", "someuser", List.of("s")))
        .isInstanceOf(BranchNotificationMessageSenderException.class);
  }

  @Test
  public void errorWithoutCodeIsSenderException() throws SlackClientException {
    when(slackClient.sendInstantMessage(any())).thenThrow(new SlackClientException("boom"));

    assertThatThrownBy(() -> sender.sendNewMessage("branch", "repo", "someuser", List.of("s")))
        .isInstanceOf(BranchNotificationMessageSenderException.class);
  }
}
