package com.livecomerce.live.infrastructure.scheduler;

import com.livecomerce.live.application.EndLiveService;
import com.livecomerce.live.application.ExpireNoShowLiveService;
import com.livecomerce.live.application.LiveFeedSyncService;
import com.livecomerce.live.application.ScheduledLiveNoShowPolicy;
import com.livecomerce.live.application.port.out.LiveFeedPort;
import com.livecomerce.live.application.port.out.LoadLivePort;
import com.livecomerce.shared.infrastructure.config.SchedulingConfig;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The live jobs only run if some configuration enables {@code @Scheduled}. That used to be the
 * billing module's config, so deleting billing would have stopped them without any error. This
 * test boots just the shared {@link SchedulingConfig} with the live jobs and checks that their
 * methods are actually registered as scheduled tasks.
 */
class LiveJobsSchedulingTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("live.stale-check-ms=3600000", "live.feed.reconcile-ms=3600000",
                    "live.scheduled.no-show-check-ms=3600000")
            .withBean(LoadLivePort.class, () -> mock(LoadLivePort.class))
            .withBean(EndLiveService.class, () -> mock(EndLiveService.class))
            .withBean(LiveFeedSyncService.class, () -> mock(LiveFeedSyncService.class))
            .withBean(LiveFeedPort.class, () -> mock(LiveFeedPort.class))
            .withBean(StaleLiveReconciliationJob.class)
            .withBean(ScheduledLiveNoShowPolicy.class, () -> mock(ScheduledLiveNoShowPolicy.class))
            .withBean(ExpireNoShowLiveService.class, () -> mock(ExpireNoShowLiveService.class))
            .withBean(LiveFeedReconciliationJob.class)
            .withBean(NoShowLiveExpirationJob.class);

    @Test
    void sharedSchedulingConfig_registersTheLiveReconciliationJobs() {
        runner.withUserConfiguration(SchedulingConfig.class).run(context -> {
            assertThat(context).hasNotFailed();

            assertThat(scheduledMethods(context.getBean(ScheduledTaskHolder.class).getScheduledTasks()))
                    .contains(
                            "StaleLiveReconciliationJob.closeStaleLives",
                            "StaleLiveReconciliationJob.closeStaleReconnectingLives",
                            "LiveFeedReconciliationJob.reconcileSnapshot",
                            "NoShowLiveExpirationJob.expireNoShows");
        });
    }

    @Test
    void withoutSchedulingConfig_nothingIsScheduled() {
        runner.run(context -> assertThat(context).doesNotHaveBean(ScheduledTaskHolder.class));
    }

    private static Set<String> scheduledMethods(Set<ScheduledTask> tasks) {
        return tasks.stream()
                // Spring wraps the ScheduledMethodRunnable; its toString is "<fqcn>.<method>".
                .map(task -> task.getTask().toString())
                .map(name -> name.substring(name.lastIndexOf('.', name.lastIndexOf('.') - 1) + 1))
                .collect(Collectors.toSet());
    }
}
