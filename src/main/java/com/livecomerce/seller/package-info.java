/**
 * Public view of a seller (the platform's main entity; a seller has 0..1 store) and the buyers
 * who follow the seller account ({@code seller_follows}, exposed to other modules through
 * {@link com.livecomerce.seller.SellerFollowApi}).
 * Depends on no other business module: every piece of data it does not own comes through an
 * outbound port declared here and implemented by the module that owns that data (auth, store,
 * live, review).
 */
@org.springframework.modulith.ApplicationModule(displayName = "Seller")
package com.livecomerce.seller;
