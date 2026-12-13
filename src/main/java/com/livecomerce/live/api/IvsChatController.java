package com.livecomerce.live.api;

import com.livecomerce.live.application.port.in.GetChatHistoryUseCase;
import com.livecomerce.live.application.port.in.GetChatHistoryUseCase.GetChatHistoryCommand;
import com.livecomerce.live.application.port.in.GetIvsChatTokenUseCase;
import com.livecomerce.live.application.port.in.GetIvsChatTokenUseCase.GetIvsChatTokenCommand;
import com.livecomerce.shared.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Amazon IVS Chat endpoints of a live: chat token and persisted message history. */
@RestController
@RequestMapping("/api/lives/{liveId}/chat")
@RequiredArgsConstructor
class IvsChatController {

    private final GetIvsChatTokenUseCase getIvsChatTokenUseCase;
    private final GetChatHistoryUseCase  getChatHistoryUseCase;

    @GetMapping("/token")
    ResponseEntity<IvsChatTokenResponse> getChatToken(
            @PathVariable UUID liveId,
            @AuthenticationPrincipal UserPrincipal principal) {

        var result = getIvsChatTokenUseCase.getIvsChatToken(
                new GetIvsChatTokenCommand(liveId, principal.getUserId()));

        return ResponseEntity.ok(new IvsChatTokenResponse(
                result.token(), result.sessionExpirationTime(), result.tokenExpirationTime(), result.region(), result.canSend()));
    }

    /**
     * Persisted chat messages of the live, newest first, older than {@code before} when given.
     * Replaces {@code GET /api/lives/{liveId}/rtm/history}, which stays until clients migrate.
     */
    @GetMapping("/history")
    ResponseEntity<List<ChatMessageResponse>> getChatHistory(
            @PathVariable UUID liveId,
            @RequestParam(required = false) OffsetDateTime before,
            @RequestParam(defaultValue = "50") int limit) {

        var messages = getChatHistoryUseCase.getChatHistory(
                new GetChatHistoryCommand(liveId, before, limit));

        return ResponseEntity.ok(messages.stream().map(ChatMessageResponse::from).toList());
    }
}
