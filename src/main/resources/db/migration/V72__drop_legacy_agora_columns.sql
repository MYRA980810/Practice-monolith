-- Module: live
-- IVS is the only video and chat provider: drop the leftovers of the Agora integration.

-- Chat message ids come from IVS Chat (older rows hold Agora RTM ids); the column and its
-- unique constraint (target of the ON CONFLICT dedupe insert) get provider-neutral names.
ALTER TABLE live_chat_messages RENAME COLUMN agora_msg_id TO provider_msg_id;
ALTER TABLE live_chat_messages RENAME CONSTRAINT uq_live_chat_agora_msg TO uq_live_chat_provider_msg;

-- Agora RTC channel name and token: no reader since the IVS migration.
ALTER TABLE lives DROP COLUMN agora_channel_id;
ALTER TABLE lives DROP COLUMN stream_token;
