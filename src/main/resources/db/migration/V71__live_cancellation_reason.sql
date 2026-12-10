-- Module: live
-- Why a live was cancelled: SELLER (explicit cancel endpoint) or NO_SHOW (the no-show
-- expiration job cancelled a SCHEDULED live whose start time passed the grace window).
-- NULL for lives that were never cancelled.
ALTER TABLE lives ADD COLUMN cancellation_reason VARCHAR(20) NULL;
ALTER TABLE lives ADD CONSTRAINT lives_cancellation_reason_check
    CHECK (cancellation_reason IN ('SELLER', 'NO_SHOW'));

-- Until now the only way to cancel a live was the seller's cancel endpoint.
UPDATE lives SET cancellation_reason = 'SELLER' WHERE status = 'CANCELLED';

-- The no-show job scans SCHEDULED lives with scheduled_at before the cutoff, oldest first.
CREATE INDEX idx_lives_status_scheduled_at ON lives (status, scheduled_at);
