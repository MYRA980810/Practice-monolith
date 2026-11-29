/**
 * Read-only public view of a seller (the platform's main entity; a seller has 0..1 store).
 * Depends on no other business module: every piece of data comes through an outbound port
 * declared here and implemented by the module that owns that data (auth, store, live, review).
 */
@org.springframework.modulith.ApplicationModule(displayName = "Seller")
package com.livecomerce.seller;
