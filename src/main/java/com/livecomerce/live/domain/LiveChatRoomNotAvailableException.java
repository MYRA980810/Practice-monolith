package com.livecomerce.live.domain;

import java.util.UUID;

/** The live has no IVS Chat room (a legacy live started before IVS Chat became the only chat). */
public class LiveChatRoomNotAvailableException extends RuntimeException {

    public static final String CODE = "LIVE_CHAT_ROOM_NOT_AVAILABLE";

    public LiveChatRoomNotAvailableException(UUID liveId) {
        super("Chat room is not available for this live: " + liveId);
    }
}
