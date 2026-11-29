package com.livecomerce.seller.api;

import com.livecomerce.seller.application.SellerNotFoundException;
import com.livecomerce.seller.application.port.in.GetSellerProfileUseCase;
import com.livecomerce.seller.application.query.SellerProfileView;
import com.livecomerce.shared.api.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.oauth2.client.OAuth2ClientAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.client.servlet.OAuth2ClientWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SuppressWarnings("null")
@WebMvcTest(
        controllers = SellerProfileController.class,
        excludeAutoConfiguration = {SecurityAutoConfiguration.class, SecurityFilterAutoConfiguration.class,
                OAuth2ClientAutoConfiguration.class, OAuth2ClientWebSecurityAutoConfiguration.class}
)
@Import(GlobalExceptionHandler.class)
class SellerProfileControllerTest {

    private static final UUID SELLER_ID = UUID.randomUUID();

    @Autowired MockMvc mvc;

    @MockitoBean GetSellerProfileUseCase getSellerProfileUseCase;

    @Test
    void getProfile_returnsTheFullContract() throws Exception {
        when(getSellerProfileUseCase.getProfile(SELLER_ID)).thenReturn(new SellerProfileView(
                SELLER_ID, "jane-doe", "https://cdn/avatar.png", "Guadalajara", 12L, 4.6, 37L,
                new SellerProfileView.StoreRef("jane-shop", "Jane Shop")));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sellerId").value(SELLER_ID.toString()))
                .andExpect(jsonPath("$.displayName").value("jane-doe"))
                .andExpect(jsonPath("$.avatarUrl").value("https://cdn/avatar.png"))
                .andExpect(jsonPath("$.city").value("Guadalajara"))
                .andExpect(jsonPath("$.livesCount").value(12))
                .andExpect(jsonPath("$.averageRating").value(4.6))
                .andExpect(jsonPath("$.reviewCount").value(37))
                .andExpect(jsonPath("$.store.slug").value("jane-shop"))
                .andExpect(jsonPath("$.store.name").value("Jane Shop"))
                .andExpect(jsonPath("$.length()").value(8));
    }

    @Test
    void getProfile_unknownFields_areExplicitNulls() throws Exception {
        when(getSellerProfileUseCase.getProfile(SELLER_ID)).thenReturn(new SellerProfileView(
                SELLER_ID, "jane-doe", null, null, null, null, 0L, null));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.store").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.city").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.livesCount").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.averageRating").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.reviewCount").value(0))
                .andExpect(jsonPath("$.length()").value(8));
    }

    @Test
    void getProfile_unknownSeller_is404ProblemDetail() throws Exception {
        when(getSellerProfileUseCase.getProfile(SELLER_ID)).thenThrow(new SellerNotFoundException(SELLER_ID));

        mvc.perform(get("/api/sellers/{sellerId}/profile", SELLER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("https://livecomerce.com/errors/seller-not-found"))
                .andExpect(jsonPath("$.status").value(404));
    }
}
