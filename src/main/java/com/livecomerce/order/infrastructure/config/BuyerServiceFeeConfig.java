package com.livecomerce.order.infrastructure.config;

import com.livecomerce.order.domain.BuyerServiceFeePolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Builds the {@link BuyerServiceFeePolicy} from configuration; an invalid fee fails startup. */
@Configuration
@EnableConfigurationProperties(BuyerServiceFeeProperties.class)
class BuyerServiceFeeConfig {

    @Bean
    BuyerServiceFeePolicy buyerServiceFeePolicy(BuyerServiceFeeProperties properties) {
        return new BuyerServiceFeePolicy(properties.store());
    }
}
