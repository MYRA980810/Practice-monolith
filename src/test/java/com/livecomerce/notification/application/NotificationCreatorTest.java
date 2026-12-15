package com.livecomerce.notification.application;

import com.livecomerce.notification.application.port.out.LoadNotificationPort;
import com.livecomerce.notification.application.port.out.PublishNoticePort;
import com.livecomerce.notification.application.port.out.SaveNotificationPort;
import com.livecomerce.notification.domain.Notification;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationCreatorTest {

    @Mock SaveNotificationPort saveNotificationPort;
    @Mock LoadNotificationPort loadNotificationPort;
    @Mock PublishNoticePort    publishNoticePort;

    private NotificationCreator sut() {
        return new NotificationCreator(saveNotificationPort, loadNotificationPort, publishNoticePort);
    }

    private static Notification notification() {
        return Notification.create(UUID.randomUUID(), "live-started", null, Map.of("type", "live-started"));
    }

    @Test
    @SuppressWarnings("null")
    void create_savesThenRegistersThePublicationOfTheSavedRow() {
        var saved = notification();
        when(saveNotificationPort.save(any())).thenReturn(saved);

        var result = sut().create(saved.getUserId(), "live-started", null, Map.of("type", "live-started"));

        assertThat(result).isSameAs(saved);
        InOrder order = inOrder(saveNotificationPort, publishNoticePort);
        order.verify(saveNotificationPort).save(any());
        order.verify(publishNoticePort).publishAfterCommit(saved);
    }

    @Test
    @SuppressWarnings("null")
    void create_saveFails_publishesNothingAndPropagates() {
        when(saveNotificationPort.save(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> sut().create(UUID.randomUUID(), "live-started", null, Map.of()))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verifyNoInteractions(publishNoticePort);
    }

    @Test
    void createIfAbsent_inserted_registersThePublicationOfTheRowWithItsSeq() {
        var candidate = Notification.createDeduplicated(UUID.randomUUID(), "order-confirmed", null, Map.of(), "k");
        var reloaded = notification();
        when(saveNotificationPort.saveIfAbsent(candidate)).thenReturn(true);
        when(loadNotificationPort.loadById(candidate.getId())).thenReturn(Optional.of(reloaded));

        assertThat(sut().createIfAbsent(candidate)).isTrue();

        verify(publishNoticePort).publishAfterCommit(reloaded);
    }

    @Test
    void createIfAbsent_alreadyThere_publishesNothing() {
        var candidate = Notification.createDeduplicated(UUID.randomUUID(), "order-confirmed", null, Map.of(), "k");
        when(saveNotificationPort.saveIfAbsent(candidate)).thenReturn(false);

        assertThat(sut().createIfAbsent(candidate)).isFalse();

        verifyNoInteractions(publishNoticePort);
        verify(loadNotificationPort, never()).loadById(any());
    }

    @Test
    void createIfAbsent_insertedButCannotBeReloaded_stillSucceeds_withoutPublishing() {
        var candidate = Notification.createDeduplicated(UUID.randomUUID(), "order-confirmed", null, Map.of(), "k");
        when(saveNotificationPort.saveIfAbsent(candidate)).thenReturn(true);
        when(loadNotificationPort.loadById(candidate.getId())).thenReturn(Optional.empty());

        assertThat(sut().createIfAbsent(candidate)).isTrue();

        verifyNoInteractions(publishNoticePort);
    }

    @Test
    void createIfAbsent_reloadFails_stillSucceeds_becauseThePublicationIsBestEffort() {
        var candidate = Notification.createDeduplicated(UUID.randomUUID(), "order-confirmed", null, Map.of(), "k");
        when(saveNotificationPort.saveIfAbsent(candidate)).thenReturn(true);
        when(loadNotificationPort.loadById(candidate.getId())).thenThrow(new DataAccessResourceFailureException("db"));

        assertThat(sut().createIfAbsent(candidate)).isTrue();

        verifyNoInteractions(publishNoticePort);
    }
}
