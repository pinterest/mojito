package com.box.l10n.mojito.slack;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.box.l10n.mojito.slack.request.Message;
import com.box.l10n.mojito.slack.response.ChatPostMessageResponse;
import org.junit.Test;
import org.springframework.web.client.RestTemplate;

public class SlackClientSendInstantMessageTest {

  @Test
  public void sendInstantMessageFailureIncludesChannel() {
    ChatPostMessageResponse response = new ChatPostMessageResponse();
    response.setOk(false);
    response.setError("channel_not_found");

    SlackClient slackClient = new SlackClient("token");
    slackClient.restTemplate =
        new RestTemplate() {
          @Override
          @SuppressWarnings("unchecked")
          public <T> T postForObject(
              String url, Object request, Class<T> responseType, Object... uriVariables) {
            return (T) response;
          }
        };

    Message message = new Message();
    message.setChannel("@unknown.user");

    assertThatThrownBy(() -> slackClient.sendInstantMessage(message))
        .isInstanceOf(SlackClientException.class)
        .hasMessage("Cannot post message in chat: channel_not_found (channel: @unknown.user)");
  }
}
