package com.livecomerce.live.domain;

/** Why a live ended up CANCELLED. */
public enum CancellationReason {
    /** The seller cancelled it through the cancel endpoint. */
    SELLER,
    /** The seller never started a SCHEDULED live within the no-show grace window. */
    NO_SHOW
}
