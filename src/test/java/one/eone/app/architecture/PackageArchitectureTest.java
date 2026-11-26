package one.eone.app.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import one.eone.app.BasecampApplication;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(
        packagesOf = BasecampApplication.class,
        importOptions = ImportOption.DoNotIncludeTests.class
)
class PackageArchitectureTest {

    private static final String BASE_PACKAGE = BasecampApplication.class.getPackageName();

    @ArchTest
    static final ArchRule global_must_not_depend_on_domain =
            noClasses()
                    .that().resideInAPackage(BASE_PACKAGE + ".global..")
                    .should().dependOnClassesThat().resideInAPackage(BASE_PACKAGE + ".domain..")
                    .allowEmptyShould(true)
                    .because("global infrastructure must remain strictly independent of business domains");

    @ArchTest
    static final ArchRule other_domains_must_not_depend_on_menu_module =
            noClasses()
                    .that().resideInAPackage(BASE_PACKAGE + ".domain..")
                    .and().resideOutsideOfPackage(BASE_PACKAGE + ".domain.menu..")
                    .should().dependOnClassesThat().resideInAPackage(BASE_PACKAGE + ".domain.menu..")
                    .allowEmptyShould(true)
                    .because("domain.menu is an optional detachable module");
}
