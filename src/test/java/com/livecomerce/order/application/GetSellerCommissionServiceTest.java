package com.livecomerce.order.application;

import com.livecomerce.order.application.port.out.LoadCommissionSchedulePort;
import com.livecomerce.order.application.port.out.LoadSellerGmvPort;
import com.livecomerce.order.domain.CommissionScheduleFixtures;
import com.livecomerce.order.domain.SalesChannel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetSellerCommissionServiceTest {

    @Mock LoadSellerGmvPort loadSellerGmvPort;
    @Mock LoadCommissionSchedulePort loadCommissionSchedulePort;

    @InjectMocks GetSellerCommissionService service;

    @BeforeEach
    void approvedSchedule() {
        when(loadCommissionSchedulePort.loadCommissionSchedule()).thenReturn(CommissionScheduleFixtures.approved());
    }

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Test
    void reportsEachChannelsTier_fromItsOwnNinetyDayGmv() {
        when(loadSellerGmvPort.sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.LIVE), any(), isNull()))
                .thenReturn(new BigDecimal("45000.00"));
        when(loadSellerGmvPort.sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.STORE), any(), isNull()))
                .thenReturn(new BigDecimal("300.00"));

        var summary = service.getCommission(SELLER_ID);

        assertThat(summary.currency()).isEqualTo("MXN");
        assertThat(summary.windowDays()).isEqualTo(90);

        var live = summary.live();
        assertThat(live.rate()).isEqualByComparingTo("0.05");
        assertThat(live.gmv90d()).isEqualByComparingTo("45000.00");
        assertThat(live.monthlyAverageGmv()).isEqualByComparingTo("15000.00");
        assertThat(live.nextTierThreshold()).isEqualByComparingTo("50000");
        assertThat(live.nextTierRate()).isEqualByComparingTo("0.03");

        var store = summary.store();
        assertThat(store.rate()).isEqualByComparingTo("0.075");
        assertThat(store.gmv90d()).isEqualByComparingTo("300.00");
        assertThat(store.monthlyAverageGmv()).isEqualByComparingTo("100.00");
        assertThat(store.nextTierThreshold()).isEqualByComparingTo("15000");
        assertThat(store.nextTierRate()).isEqualByComparingTo("0.065");
    }

    @Test
    void topTier_hasNoNextThreshold() {
        when(loadSellerGmvPort.sumPaidGmv(any(), eq(SalesChannel.LIVE), any(), isNull()))
                .thenReturn(new BigDecimal("450000"));
        when(loadSellerGmvPort.sumPaidGmv(any(), eq(SalesChannel.STORE), any(), isNull()))
                .thenReturn(new BigDecimal("150000"));

        var summary = service.getCommission(SELLER_ID);

        assertThat(summary.live().rate()).isEqualByComparingTo("0.015");
        assertThat(summary.live().nextTierThreshold()).isNull();
        assertThat(summary.live().nextTierRate()).isNull();
        assertThat(summary.store().rate()).isEqualByComparingTo("0.055");
        assertThat(summary.store().nextTierThreshold()).isNull();
    }

    @Test
    void queriesTheLastNinetyDays_forTheGivenSellerOnly() {
        when(loadSellerGmvPort.sumPaidGmv(any(), any(), any(), isNull())).thenReturn(BigDecimal.ZERO);

        var before = OffsetDateTime.now();
        service.getCommission(SELLER_ID);

        var since = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(loadSellerGmvPort).sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.LIVE), since.capture(), isNull());
        assertThat(since.getValue()).isBetween(before.minusDays(90).minusSeconds(5), OffsetDateTime.now().minusDays(90));
        verify(loadSellerGmvPort).sumPaidGmv(eq(SELLER_ID), eq(SalesChannel.STORE), any(), isNull());
    }
}
