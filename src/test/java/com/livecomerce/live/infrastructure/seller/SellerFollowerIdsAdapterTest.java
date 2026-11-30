package com.livecomerce.live.infrastructure.seller;

import com.livecomerce.seller.SellerFollowApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SellerFollowerIdsAdapterTest {

    @Mock SellerFollowApi sellerFollowApi;

    @InjectMocks SellerFollowerIdsAdapter adapter;

    @Test
    void loadFollowerIds_readsTheSellersFollowersFromTheSellerModule() {
        var sellerId = UUID.randomUUID();
        var follower = UUID.randomUUID();
        when(sellerFollowApi.loadFollowerIds(sellerId)).thenReturn(List.of(follower));

        assertThat(adapter.loadFollowerIds(sellerId)).containsExactly(follower);
    }
}
