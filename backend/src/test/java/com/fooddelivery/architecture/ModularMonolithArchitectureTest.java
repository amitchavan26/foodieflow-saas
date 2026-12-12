package com.fooddelivery.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

/**
 * Enforces modular-monolith boundaries on production classes.
 *
 * <p>Cross-module domain events live in {@code com.fooddelivery.common.event} so feature modules
 * (such as {@code delivery} and {@code notification}) can subscribe without importing another
 * module's {@code .domain} package.
 *
 * <p>Known pre-existing findings in {@code common} (documented without refactoring):
 * {@code common.config.DevDataSeeder} imports {@code user} and {@code restaurant}, and
 * {@code common.security.CurrentUserService} / {@code CustomUserDetailsService} import
 * {@code user}.
 */
class ModularMonolithArchitectureTest {

    private static final List<String> FEATURE_MODULES = List.of(
            "user", "restaurant", "order", "payment", "delivery", "notification"
    );

    private final JavaClasses mainClasses = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.fooddelivery");

    @Test
    void featureModulesDoNotAccessOtherModulesInfrastructure() {
        for (String target : FEATURE_MODULES) {
            String[] otherModules = FEATURE_MODULES.stream()
                    .filter(m -> !m.equals(target))
                    .map(m -> "com.fooddelivery." + m + "..")
                    .toArray(String[]::new);

            noClasses()
                    .that().resideInAnyPackage(otherModules)
                    .should().dependOnClassesThat()
                    .resideInAPackage("com.fooddelivery." + target + ".infrastructure..")
                    .allowEmptyShould(true)
                    .check(mainClasses);
        }
    }

    @Test
    void featureModulesDoNotAccessOtherModulesDomain() {
        for (String target : FEATURE_MODULES) {
            String[] otherModules = FEATURE_MODULES.stream()
                    .filter(m -> !m.equals(target))
                    .map(m -> "com.fooddelivery." + m + "..")
                    .toArray(String[]::new);

            noClasses()
                    .that().resideInAnyPackage(otherModules)
                    .should().dependOnClassesThat()
                    .resideInAPackage("com.fooddelivery." + target + ".domain..")
                    .allowEmptyShould(true)
                    .check(mainClasses);
        }
    }

    @Test
    void commonCorePackagesDoNotDependOnFeatureModules() {
        noClasses()
                .that().resideInAnyPackage(
                        "com.fooddelivery.common.persistence..",
                        "com.fooddelivery.common.exception..",
                        "com.fooddelivery.common.async..",
                        "com.fooddelivery.common.event.."
                )
                .or().haveFullyQualifiedName("com.fooddelivery.common.config.DataSeeder")
                .or().haveFullyQualifiedName("com.fooddelivery.common.security.SecurityConfig")
                .or().haveFullyQualifiedName("com.fooddelivery.common.security.JwtService")
                .or().haveFullyQualifiedName("com.fooddelivery.common.security.JwtAuthenticationFilter")
                .or().haveFullyQualifiedName("com.fooddelivery.common.security.RateLimitFilter")
                .should().dependOnClassesThat()
                .resideInAnyPackage(
                        "com.fooddelivery.user..",
                        "com.fooddelivery.restaurant..",
                        "com.fooddelivery.order..",
                        "com.fooddelivery.payment..",
                        "com.fooddelivery.delivery..",
                        "com.fooddelivery.notification.."
                )
                .check(mainClasses);
    }

    @Test
    void domainLayersDoNotDependOnApiOrInfrastructure() {
        noClasses()
                .that().resideInAPackage("..domain..")
                .should().dependOnClassesThat()
                .resideInAnyPackage("..api..", "..infrastructure..")
                .check(mainClasses);
    }
}
