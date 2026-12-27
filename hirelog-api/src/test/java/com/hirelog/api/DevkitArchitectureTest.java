package com.hirelog.api;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

// devkit arch-check export --format archunit 생성물 — 원본 rules/architecture.json 루트
// «hirelog-api/src/main/kotlin/com/hirelog/api»(clean).
// 손으로 고치지 말고 선언을 고친 뒤 다시 생성 · freeze = 기존 위반은 동결 기준선(archunit_store), 새 위반만 실패.
@AnalyzeClasses(packages = "com.hirelog.api", importOptions = ImportOption.DoNotIncludeTests.class)
public final class DevkitArchitectureTest {

  private DevkitArchitectureTest() {}

  @ArchTest
  static final ArchRule layers =
      freeze(
          layeredArchitecture()
              .consideringOnlyDependenciesInLayers()
              .layer("domain")
              .definedBy("com.hirelog.api..domain..")
              .layer("application")
              .definedBy("com.hirelog.api..application..")
              .layer("data")
              .definedBy("com.hirelog.api..infra..", "com.hirelog.api..infrastructure..")
              .layer("entry")
              .definedBy("com.hirelog.api..presentation..")
              .optionalLayer("shared")
              .definedBy(
                  "com.hirelog.api.common.async..",
                  "com.hirelog.api.common.config..",
                  "com.hirelog.api.common.exception..",
                  "com.hirelog.api.common.logging..",
                  "com.hirelog.api.common.utils..")
              .whereLayer("domain")
              .mayOnlyBeAccessedByLayers("application", "data", "entry")
              .whereLayer("application")
              .mayOnlyBeAccessedByLayers("data", "entry")
              .whereLayer("data")
              .mayOnlyBeAccessedByLayers("entry")
              .whereLayer("entry")
              .mayNotBeAccessedByAnyLayer()
              .whereLayer("shared")
              .mayNotAccessAnyLayer());

  @ArchTest
  static final ArchRule noPackageCycles =
      freeze(slices().matching("com.hirelog.api.(**)").should().beFreeOfCycles());

  @ArchTest
  static final ArchRule noEntryPointBackReference =
      freeze(
          noClasses()
              .that()
              .areNotAnnotatedWith("org.springframework.boot.autoconfigure.SpringBootApplication")
              .should()
              .dependOnClassesThat()
              .areAnnotatedWith("org.springframework.boot.autoconfigure.SpringBootApplication")
              .allowEmptyShould(true));
}
