package dpp.repository;

import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Locks in the layering this service already has. Every rule here was at zero violations when it
 * was added, so a failure means new code crossed a boundary, not that the rule is behind.
 *
 * <p>Package names are spelled out in full on purpose: {@code "..api.."} would also match
 * third-party packages that happen to contain a segment called {@code api}.
 */
@AnalyzeClasses(packages = "dpp.repository", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule no_package_cycles = slices().matching("dpp.repository.(*)..")
            .should().beFreeOfCycles();

    @ArchTest
    static final ArchRule backends_are_wired_only_by_config = classes()
            .that().resideInAPackage("dpp.repository.repository.impl..")
            .should().onlyHaveDependentClassesThat()
            .resideInAnyPackage("dpp.repository.repository.impl..", "dpp.repository.config..")
            .because("a backend is chosen in dpp.repository.config; depend on the DppRepoBackend "
                    + "interface in dpp.repository.repository instead of a memory or postgres class");

    @ArchTest
    static final ArchRule the_web_layer_is_not_depended_on_inwards = noClasses()
            .that().resideInAnyPackage("dpp.repository.service..", "dpp.repository.repository..")
            .should().dependOnClassesThat().resideInAPackage("dpp.repository.api..")
            .because("requests flow api -> service -> repository; return a value or throw a "
                    + "dpp.repository.error exception and let dpp.repository.api.error map it");

    @ArchTest
    static final ArchRule the_web_layer_does_not_reach_the_data_store = noClasses()
            .that().resideInAPackage("dpp.repository.api..")
            .should().dependOnClassesThat().resideInAPackage("dpp.repository.repository..")
            .because("a controller calls DppRepoService, never the backend; shared data carriers "
                    + "come from the SDK, such as dppsdk.core.lifecycle.DppLifecycleEventRecord");

    @ArchTest
    static final ArchRule services_take_the_clock = noClasses()
            .that().resideInAPackage("dpp.repository.service..")
            .should().callMethod(java.time.Instant.class, "now")
            .orShould().callMethod(java.time.LocalDateTime.class, "now")
            .orShould().callMethod(java.time.LocalDate.class, "now")
            .orShould().callMethod(java.time.ZonedDateTime.class, "now")
            .because("inject the Clock bean and call Instant.now(clock), so time can be "
                    + "fixed in a test as DppRepoService already allows");

    @ArchTest
    static final ArchRule no_field_injection = noFields()
            .should().beAnnotatedWith("org.springframework.beans.factory.annotation.Autowired")
            .because("use constructor injection, as every bean in this service already does");

    @ArchTest
    static final ArchRule no_standard_streams = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS
            .because("log through slf4j; System.out is invisible in a deployed container");

    // No @Transactional rule: neither spring-tx nor jakarta.transaction is on this module's
    // classpath, so the annotation cannot be written at all and the rule would pass vacuously.
    // Add it together with the first transaction manager.
}
