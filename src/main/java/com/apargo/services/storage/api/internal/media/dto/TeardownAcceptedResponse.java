package com.apargo.services.storage.api.internal.media.dto;

/**
 * {@code data} of a teardown {@code 202 Accepted}.
 *
 * @param jobId     the teardown handle; also on the {@code STORAGE_TEARDOWN_*} audit events
 * @param statusUrl the internal quota resource of the target; usage falls to zero as the teardown
 *                  progresses (there is no job resource)
 * @param scope     {@code PROJECT} or {@code ORG}
 * @param permanent whether the grace period is skipped
 */
public record TeardownAcceptedResponse(String jobId, String statusUrl, String scope, boolean permanent) {
}
