package com.livecomerce.seller.application.port.in;

import com.livecomerce.seller.application.query.SellerDirectoryCardView;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface SearchSellersUseCase {

    /**
     * Eligible sellers in the fixed directory order (live first, rating desc with unrated last,
     * review count desc, newest first, id); the pageable's sort is ignored.
     *
     * @param query free text matched against alias, first and last name, ignoring case and accents;
     *              null or blank = no filter
     */
    Page<SellerDirectoryCardView> search(String query, Pageable pageable);
}
