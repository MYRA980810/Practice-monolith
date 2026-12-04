package com.livecomerce.auth.infrastructure.persistence;

import com.livecomerce.auth.application.port.out.LoadUserPort;
import com.livecomerce.auth.domain.Role;
import com.livecomerce.auth.domain.User;
import com.livecomerce.live.application.LiveFeedCardAssembler;
import com.livecomerce.live.application.LiveFeedListingCard;
import com.livecomerce.live.application.LiveUpcomingCard;
import com.livecomerce.live.application.port.out.ViewerCountPort;
import com.livecomerce.live.domain.Live;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Wires the feed card assembler to the real {@code auth} adapters behind its seller ports, to
 * prove a page of the active or upcoming feed loads its sellers' users exactly once for both the
 * name and the avatar.
 */
@ExtendWith(MockitoExtension.class)
class LiveFeedListingUserLoadTest {

    @Mock LoadUserPort loadUserPort;
    @Mock ViewerCountPort viewerCountPort;

    private LiveFeedCardAssembler assembler;
    private User jane;
    private User john;

    @BeforeEach
    void setUp() {
        assembler = new LiveFeedCardAssembler(
                viewerCountPort, new SellerNamesAdapter(loadUserPort), new SellerCardsAdapter(loadUserPort));
        jane = User.create("jane@test.com", "hash", "Jane", "Doe", null, Role.SELLER);
        jane.updateAvatar("https://cdn/jane.png");
        john = User.create("john@test.com", "hash", "John", "Roe", null, Role.SELLER);
        when(loadUserPort.loadByIds(anyCollection())).thenReturn(List.of(jane, john));
        lenient().when(viewerCountPort.get(any())).thenReturn(0L);
    }

    @Test
    void activeFeedPage_loadsTheSellersOnce_forNameAndAvatar() {
        var page = new PageImpl<>(List.of(onAir(jane), onAir(john), onAir(jane)), PageRequest.of(0, 20), 3);

        var cards = assembler.assembleFeedCards(page);

        assertThat(cards.getContent()).extracting(listed -> listed.card().sellerName())
                .containsExactly("Jane Doe", "John Roe", "Jane Doe");
        assertThat(cards.getContent()).extracting(LiveFeedListingCard::sellerAvatarUrl)
                .containsExactly("https://cdn/jane.png", null, "https://cdn/jane.png");
        verify(loadUserPort, times(1)).loadByIds(any());
    }

    @Test
    void upcomingFeedPage_loadsTheSellersOnce_forNameAndAvatar() {
        var soon = Instant.now().plusSeconds(3600);
        var page = new PageImpl<>(List.of(
                Live.create(jane.getId(), "A", null, soon, 60),
                Live.create(john.getId(), "B", null, soon, 60)), PageRequest.of(0, 20), 2);

        var cards = assembler.assembleUpcomingCards(page);

        assertThat(cards.getContent()).extracting(LiveUpcomingCard::sellerName)
                .containsExactly("Jane Doe", "John Roe");
        assertThat(cards.getContent()).extracting(LiveUpcomingCard::sellerAvatarUrl)
                .containsExactly("https://cdn/jane.png", null);
        verify(loadUserPort, times(1)).loadByIds(any());
    }

    private static Live onAir(User seller) {
        var live = Live.create(seller.getId(), "Live", null, null, 60);
        live.start();
        return live;
    }
}
