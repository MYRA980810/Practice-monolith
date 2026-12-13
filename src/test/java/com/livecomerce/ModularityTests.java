package com.livecomerce;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;

import static org.assertj.core.api.Assertions.assertThat;

class ModularityTests {

    ApplicationModules modules = ApplicationModules.of(LivecomerceApplication.class);

    @Test
    void verifiesModularStructure() {
        modules.verify();
    }

    /** realtime is the lower layer: business modules depend on it, never the other way round. */
    @Test
    void realtimeDependsOnNoBusinessModule() {
        var realtime = modules.getModuleByName("realtime").orElseThrow();

        assertThat(realtime.getDirectDependencies(modules).uniqueModules().map(m -> m.getName()))
                .isSubsetOf("shared");
    }

    @Test
    void documentsModules() {
        new Documenter(modules).writeDocumentation();
    }
}
