package com.example.syndicateloan;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** 層の約束。集約(domain)は純粋な Java で、画面の入口(web)は DB に触れない。 */
@AnalyzeClasses(packages = "com.example.syndicateloan", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** 集約は Spring にも JDBC にも依存せず、Java の標準と他の domain だけを使う。 */
    @ArchTest
    static final ArchRule domain_is_pure_java = classes()
            .that()
            .resideInAPackage("..domain..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("java..", "com.example.syndicateloan..domain..");

    @ArchTest
    static final ArchRule controllers_do_not_touch_the_database = noClasses()
            .that()
            .resideInAPackage("..web..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.jdbc..", "java.sql..", "javax.sql..", "..persistence..");

    @ArchTest
    static final ArchRule persistence_is_reached_only_through_application_services = noClasses()
            .that()
            .resideOutsideOfPackages("..persistence..", "..application..")
            .should()
            .dependOnClassesThat()
            .resideInAPackage("..persistence..");
}
