package com.livecomerce.live.application;

import com.livecomerce.live.LiveStartedEvent;
import com.livecomerce.live.ProfileCompletionPort;
import com.livecomerce.live.application.port.in.StartLiveUseCase;
import com.livecomerce.live.application.port.out.AgoraTokenPort;
import com.livecomerce.live.application.port.out.ChatRoomPort;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.live.application.port.out.LoadSellerFollowerIdsPort;
import com.livecomerce.live.application.port.out.LoadLiveSubscriptionPort;
import com.livecomerce.live.application.port.out.SaveLivePort;
import com.livecomerce.live.application.port.out.SaveLiveSubscriptionPort;
import com.livecomerce.live.application.port.out.SellerIvsChannelPort;
import com.livecomerce.live.application.port.out.VideoBroadcastPort;
import com.livecomerce.live.domain.Live;
import com.livecomerce.live.domain.LiveNotFoundException;
import com.livecomerce.live.domain.LiveNotOwnedBySellerException;
import com.livecomerce.live.domain.ProfileIncompleteException;
import com.livecomerce.live.domain.SellerIvsChannel;
import com.livecomerce.live.domain.VideoProviderUnavailableException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class StartLiveService implements StartLiveUseCase {

    private static final Logger log = LoggerFactory.getLogger(StartLiveService.class);

    private static final int TOKEN_TTL_SECONDS = 3600;

    private final LoadLivePort              loadLivePort;
    private final SaveLivePort              saveLivePort;
    private final AgoraTokenPort            agoraTokenPort;
    private final VideoBroadcastPort        videoBroadcastPort;
    private final LoadLiveSubscriptionPort  loadLiveSubscriptionPort;
    private final SaveLiveSubscriptionPort  saveLiveSubscriptionPort;
    private final ApplicationEventPublisher eventPublisher;
    private final ProfileCompletionPort     profileCompletionPort;
    private final SellerIvsChannelPort      sellerIvsChannelPort;
    private final ChatRoomPort              chatRoomPort;
    private final LoadSellerFollowerIdsPort loadSellerFollowerIdsPort;

    @Value("${live.video-provider:agora}")
    private String videoProvider;

    @Value("${" + ChatProvider.PROPERTY + ":" + ChatProvider.DEFAULT + "}")
    private String chatProvider;

    @Override
    public Live startLive(StartLiveCommand command) {
        var live = loadLivePort.loadById(command.liveId())
                .orElseThrow(() -> new LiveNotFoundException(command.liveId()));

        verifySeller(live, command.sellerId());

        if (!profileCompletionPort.isProfileComplete(command.sellerId())) {
            throw new ProfileIncompleteException(command.sellerId());
        }

        live.start();

        if ("ivs".equals(videoProvider)) {
            try {
                var channel = sellerIvsChannelPort.loadBySellerId(live.getSellerId())
                        .orElseGet(() -> resolveOrCreateChannel(live.getSellerId()));
                live.setIvsChannel(channel.getChannelArn(), channel.getIngestEndpoint(),
                        channel.getStreamKeyArn(), channel.getStreamKeyValue(), channel.getPlaybackUrl());
            } catch (Exception e) {
                log.error("IVS channel resolution failed for live {}: {}", live.getId(), e.getMessage(), e);
                throw new VideoProviderUnavailableException("Unable to start video broadcast for live " + live.getId());
            }
        } else {
            var token = agoraTokenPort.generateRtcToken(
                    live.getAgoraChannelId(), command.rtcUid(), TOKEN_TTL_SECONDS);
            live.setStreamToken(token);
        }

        // Last external call before saving: every earlier failure leaves no room behind,
        // and a later one (save, commit) rolls back and deletes it (see deleteRoomOnRollback).
        if (ChatProvider.isIvs(chatProvider)) {
            var roomArn = chatRoomPort.createRoom(live.getId(), live.getSellerId());
            deleteRoomOnRollback(live.getId(), roomArn);
            live.setChatRoom(roomArn);
        }

        var saved = saveLivePort.save(live);

        eventPublisher.publishEvent(new LiveStartedEvent(live.getId(), live.getSellerId(), live.getTitle(),
                recipientsOf(live), live.getStartedAt()));
        saveLiveSubscriptionPort.deleteAllByLiveId(live.getId());

        return saved;
    }

    /**
     * Who gets the live-started notice: the live's subscribers plus the seller's followers, each
     * once, never the seller. Subscribers come first, in their own order.
     */
    private List<UUID> recipientsOf(Live live) {
        Set<UUID> recipients = new LinkedHashSet<>(loadLiveSubscriptionPort.loadSubscriberIdsByLiveId(live.getId()));
        recipients.addAll(loadSellerFollowerIdsPort.loadFollowerIds(live.getSellerId()));
        recipients.remove(live.getSellerId());
        return List.copyOf(recipients);
    }

    private void verifySeller(Live live, java.util.UUID sellerId) {
        if (!live.getSellerId().equals(sellerId)) {
            throw new LiveNotOwnedBySellerException(live.getId(), sellerId);
        }
    }

    /**
     * The room lives outside the transaction: if the start rolls back, delete it so
     * it does not stay orphaned in AWS. Best-effort; an unknown outcome keeps the room.
     */
    private void deleteRoomOnRollback(java.util.UUID liveId, String roomArn) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) {
                    return;
                }
                try {
                    chatRoomPort.deleteRoom(roomArn);
                } catch (Exception e) {
                    log.warn("IVS Chat room cleanup after failed start failed: liveId={}, roomArn={}, error={}",
                            liveId, roomArn, e.getMessage());
                }
            }
        });
    }

    private SellerIvsChannel resolveOrCreateChannel(java.util.UUID sellerId) {
        var handle = videoBroadcastPort.createChannel("seller-" + sellerId);
        var channel = SellerIvsChannel.create(sellerId, handle);
        if (sellerIvsChannelPort.trySave(channel)) {
            return channel;
        }
        // Perdimos la carrera: otro startLive() concurrente del mismo seller ya
        // creó y confirmó su canal primero. Reusamos el ganador; el canal que
        // acabamos de crear en AWS queda huérfano (ver riesgos, punto sin mitigar
        // en este cambio: falta un lock previo a la llamada a AWS para evitarlo).
        return sellerIvsChannelPort.loadBySellerId(sellerId)
                .orElseThrow(() -> new VideoProviderUnavailableException(
                        "Unable to resolve IVS channel for seller " + sellerId));
    }
}
