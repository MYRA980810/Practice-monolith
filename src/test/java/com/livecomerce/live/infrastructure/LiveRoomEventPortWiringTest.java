package com.livecomerce.live.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.livecomerce.live.application.port.out.LiveRoomEventPort;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import software.amazon.awssdk.services.ivschat.IvschatClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * IVS Chat is the only chat: the IVS adapter is the single {@link LiveRoomEventPort},
 * with no configuration needed to select it.
 */
class LiveRoomEventPortWiringTest {

    @Configuration
    @ComponentScan(
            basePackages = "com.livecomerce.live.infrastructure",
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = LiveRoomEventPort.class))
    static class RoomEventAdapters {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(RoomEventAdapters.class)
            .withBean(IvschatClient.class, () -> mock(IvschatClient.class))
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(MeterRegistry.class, SimpleMeterRegistry::new);

    @Test
    void defaultConfig_wiresOnlyTheIvsRoomEventAdapter() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(LiveRoomEventPort.class);
            assertThat(context.getBean(LiveRoomEventPort.class).getClass().getSimpleName())
                    .isEqualTo("IvsRoomEventAdapter");
        });
    }

    @Test
    void legacyChatProviderProperty_isIgnored() {
        runner.withPropertyValues("live.chat-provider=agora").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(LiveRoomEventPort.class).getClass().getSimpleName())
                    .isEqualTo("IvsRoomEventAdapter");
        });
    }
}
