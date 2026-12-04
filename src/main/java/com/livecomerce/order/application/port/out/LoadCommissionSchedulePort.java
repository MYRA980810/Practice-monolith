package com.livecomerce.order.application.port.out;

import com.livecomerce.order.domain.CommissionSchedule;

/**
 * The configured {@link CommissionSchedule}. The schedule is a final domain value: it is reached
 * through this port instead of being a Spring bean itself, because Spring Modulith's observability
 * proxies the beans of exposed module types and cannot subclass a final type.
 */
public interface LoadCommissionSchedulePort {

    /** The schedule built from configuration at startup — never {@code null}. */
    CommissionSchedule loadCommissionSchedule();
}
