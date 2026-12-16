package com.livecomerce.realtime;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * A committed notification on its way to the live connections of its owner. Carries everything the
 * {@code notification} stream envelope needs (contract WU4, 3.4); {@code userId} routes it and is
 * never written to the client.
 *
 * @param userId    owner: only this user's connections receive it
 * @param id        UUID of the notification: the client's deduplication key
 * @param seq       the notification's {@code seq}, already assigned by the database
 * @param type      notification type, equal to {@code payload.type}
 * @param liveId    related live, or {@code null}
 * @param createdAt creation time
 * @param read      whether it is already read
 * @param payload   per-type payload, unchanged
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PersonalNotice(UUID userId, UUID id, long seq, String type, UUID liveId,
                             @JsonFormat(shape = JsonFormat.Shape.STRING) OffsetDateTime createdAt,
                             boolean read, Map<String, Object> payload) {
}
