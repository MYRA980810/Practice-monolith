package com.livecomerce.review.infrastructure.seller;

import com.livecomerce.review.ReviewSubmittedEvent;
import com.livecomerce.seller.SellerDirectoryApi;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class SellerDirectoryRatingListenerTest {

    @Mock SellerDirectoryApi sellerDirectoryApi;
    @InjectMocks SellerDirectoryRatingListener listener;

    @Test
    void reviewSubmitted_syncsTheReviewedSeller() {
        var sellerId = UUID.randomUUID();

        listener.on(new ReviewSubmittedEvent(UUID.randomUUID(), sellerId, null, UUID.randomUUID()));

        verify(sellerDirectoryApi).syncRating(sellerId);
    }
}
