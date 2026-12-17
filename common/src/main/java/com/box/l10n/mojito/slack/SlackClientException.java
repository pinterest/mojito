package com.box.l10n.mojito.slack;

public class SlackClientException extends Exception {

  /** Error code returned by the Slack API (e.g. "channel_not_found"), null if not available. */
  private final String error;

  public SlackClientException(String message) {
    this(message, (String) null);
  }

  public SlackClientException(String message, String error) {
    super(message);
    this.error = error;
  }

  public SlackClientException(Throwable cause) {
    super(cause);
    this.error = null;
  }

  public String getError() {
    return error;
  }
}
