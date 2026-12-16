package com.livecomerce.realtime.infrastructure.redis;

import com.livecomerce.shared.OrderedRedisListenerContainer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Subscribes every instance to the personal notices channel, with a container of its own (one subscription per instance). */
@Configuration
@Profile("!local")
class RealtimeRedisConfig {

    @Bean
    RedisMessageListenerContainer personalNoticeListenerContainer(RedisConnectionFactory connectionFactory,
                                                                  RedisPersonalNoticeSubscriber subscriber) {
        var container = new OrderedRedisListenerContainer("personal-notices"); // listeners rely on arrival order
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, new ChannelTopic(RedisPersonalNoticeAdapter.CHANNEL));
        return container;
    }
}
