ALTER TABLE outbox_event
    ADD UNIQUE KEY uk_aggregate_event (aggregate_id, event_type),
    ADD KEY idx_status_updated (status, updated_at);