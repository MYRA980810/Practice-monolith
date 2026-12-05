package com.livecomerce;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

/**
 * Spring Modulith's observability ({@code spring-modulith-observability}) wraps the beans a module
 * exposes in CGLIB proxies at startup, and CGLIB cannot subclass a final class or a record: such a
 * bean crashes the application on boot. Our beans must therefore never be of a final type.
 */
class ProxyableBeansTests {

    private static final String BASE_PACKAGE = "com.livecomerce";

    private final JavaClasses classes = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(BASE_PACKAGE);

    @Test
    void beanMethodsDoNotReturnFinalApplicationTypes() {
        methods().that().areAnnotatedWith(Bean.class)
                .should(notReturnAFinalApplicationType())
                .allowEmptyShould(true)
                .check(classes);
    }

    @Test
    void componentsAreNotFinal() {
        classes().that().areMetaAnnotatedWith(Component.class)
                .should().notHaveModifier(JavaModifier.FINAL)
                .check(classes);
    }

    private static ArchCondition<JavaMethod> notReturnAFinalApplicationType() {
        return new ArchCondition<>("not return a final application type (records are final too)") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                var returned = method.getRawReturnType();
                boolean violates = returned.getPackageName().startsWith(BASE_PACKAGE)
                        && returned.getModifiers().contains(JavaModifier.FINAL);
                var message = method.getFullName() + " returns " + returned.getName()
                        + (violates ? ", which is final and cannot be proxied" : "");
                events.add(new SimpleConditionEvent(method, !violates, message));
            }
        };
    }
}
