package com.livecomerce.review.infrastructure.persistence;

import java.util.UUID;

/**
 * One row of a rating aggregate query, built by a JPQL constructor expression: the grouped id
 * (seller or product), the average and the number of ratings. JPA types {@code AVG} as
 * {@code Double} and {@code COUNT} as {@code Long}; a grouped row always has at least one rating,
 * so neither is null.
 */
public record RatingAggregate(UUID id, Double average, Long count) {}
