package com.livecomerce.auth.infrastructure.seller;

import com.livecomerce.auth.domain.SellerIdentityChangedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.Mockito.verify;

/** The event only names the seller: the directory re-reads the identity itself. */
@ExtendWith(MockitoExtension.class)
class SellerDirectoryIdentityListenerTest {

    @Mock SellerDirectoryApi sellerDirectoryApi;
    @InjectMocks SellerDirectoryIdentityListener listener;

    @Test
    void identityChanged_syncsTheSeller() {
        var sellerId = UUID.randomUUID();

        listener.on(new SellerIdentityChangedEvent(sellerId));

        verify(sellerDirectoryApi).syncIdentity(sellerId);
    }
}
