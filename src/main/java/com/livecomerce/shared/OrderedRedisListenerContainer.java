package com.livecomerce.shared;

import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * A Redis Pub/Sub listener container that hands messages to its listeners in arrival order.
 *
 * <p>Without an explicit task executor, {@link RedisMessageListenerContainer} dispatches every
 * message as a task on a {@code SimpleAsyncTaskExecutor}, one new thread per message, so two
 * messages on one channel can reach the listener out of order. Keeping the order requires a
 * single dispatch thread fed by a FIFO queue: this container creates one as its default task
 * executor, which the container itself shuts down on {@link #destroy()}. The trade-off: a slow
 * listener delays every later message on the same container.
 *
 * <p>The subscription gets an executor of its own: with a blocking driver (Jedis) the
 * subscription loop holds a thread for its whole life and would starve the dispatch thread.
 * Lettuce subscribes asynchronously and never uses it.
 */
public class OrderedRedisListenerContainer extends RedisMessageListenerContainer {

    private final String name;

    public OrderedRedisListenerContainer(String name) {
        this.name = name;
        setSubscriptionExecutor(new SimpleAsyncTaskExecutor(name + "-subscription-"));
    }

    @Override
    protected TaskExecutor createDefaultTaskExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1); // one thread, unbounded FIFO queue: dispatch order = arrival order
        executor.setThreadNamePrefix(name + "-dispatch-");
        executor.initialize();
        return executor;
    }
}
