package com.box.l10n.mojito.service.branch.notification;

/**
 * Thrown by a {@link BranchNotificationMessageSender} when the recipient of a notification can't be
 * reached (e.g. unknown or deactivated user). {@link BranchNotificationService} records the reason
 * on the {@link com.box.l10n.mojito.entity.BranchNotification} and stops sending messages for that
 * branch and notifier, without failing the notification job.
 */
public class BranchNotificationRecipientUnreachableException extends RuntimeException {

  private final String reason;

  public BranchNotificationRecipientUnreachableException(String reason, Throwable cause) {
    super(cause.getMessage(), cause);
    this.reason = reason;
  }

  /** Short machine readable reason (e.g. "channel_not_found"), persisted and used as metric tag. */
  public String getReason() {
    return reason;
  }
}
