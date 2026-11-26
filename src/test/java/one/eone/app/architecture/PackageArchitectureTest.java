package one.eone.app.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packagesOf = one.eone.app.BasecampApplication.class,
        importOptions = ImportOption.DoNotIncludeTests.class
)
class PackageArchitectureTest {

    @ArchTest
    static final ArchRule global_must_not_depend_on_domain =
            noClasses()
                    .that().resideInAPackage("..global..")
                    .should().dependOnClassesThat().resideInAPackage("..domain..")
                    .allowEmptyShould(true)
                    .because("global infrastructure must remain strictly independent of business domains");

    @ArchTest
    static final ArchRule other_domains_must_not_depend_on_menu_module =
            noClasses()
                    .that().resideInAPackage("..domain..")
                    .and().resideOutsideOfPackage("..domain.menu..")
                    .should().dependOnClassesThat().resideInAPackage("..domain.menu..")
                    .allowEmptyShould(true)
                    .because("domain.menu is an optional detachable module");
}
