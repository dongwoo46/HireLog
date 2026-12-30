plugins {
    id("org.springframework.boot") version "3.5.10" // 4.0.2 대신 이걸 쓰세요. 훠얼씬 안정적입니다.
    id("io.spring.dependency-management") version "1.1.7"
    kotlin("jvm") version "1.9.24"
    kotlin("plugin.spring") version "1.9.24"
    kotlin("plugin.jpa") version "1.9.24"
    kotlin("kapt") version "1.9.24"
}

group = "com.hirelog"
version = "0.0.1-SNAPSHOT"
description = "HireLog backend API"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
    google()
}

dependencies {
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-xml")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.springframework.boot:spring-boot-starter-data-redis")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.springframework.kafka:spring-kafka")
    implementation("com.querydsl:querydsl-jpa:5.0.0:jakarta")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("net.logstash.logback:logstash-logback-encoder:8.0")
    kapt("com.querydsl:querydsl-apt:5.0.0:jakarta")
    implementation("org.springframework.boot:spring-boot-starter-mail")

    implementation("io.github.resilience4j:resilience4j-spring-boot3:2.1.0")

    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("io.micrometer:micrometer-registry-prometheus")

    // OpenSearch Java Client (버전 명시 필수   )
    implementation("org.opensearch.client:opensearch-java:2.13.0")
    implementation("org.opensearch.client:opensearch-rest-client:2.13.0")
    implementation("com.fasterxml.jackson.core:jackson-databind")
    implementation("com.vladmihalcea:hibernate-types-60:2.21.1")

    implementation("io.hypersistence:hypersistence-utils-hibernate-60:3.7.3")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-client")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("io.jsonwebtoken:jjwt-api:0.12.5")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.5")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.5")

    runtimeOnly("org.postgresql:postgresql")
    testImplementation("com.h2database:h2")
    testImplementation("org.springframework.boot:spring-boot-starter-test") {
        exclude(group = "org.junit.vintage", module = "junit-vintage-engine")
    }
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("io.mockk:mockk:1.13.13")
    testImplementation("com.ninja-squad:springmockk:4.0.2")
    testImplementation("org.springframework.kafka:spring-kafka-test") {
        // Hibernate 가 자동 등록해 JSONB 값이 Scala 컬렉션으로 읽힘. 운영에는 없는 모듈
        exclude(group = "com.fasterxml.jackson.module", module = "jackson-module-scala_2.13")
    }
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:postgresql")
    testImplementation("org.testcontainers:testcontainers")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")
    // 같은 조회 반복 계측(CS34). 바인딩 값까지 봐야 해 StatementInspector 대신 사용
    testImplementation("net.ttddyy:datasource-proxy:1.10")
}

// devkit 이 까는 계측 사본을 복사하지 않고 그대로 컴파일
sourceSets.test {
    java.srcDir("../.devkit/query-reuse/instrument")
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

allOpen {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.MappedSuperclass")
    annotation("jakarta.persistence.Embeddable")
}

tasks.withType<Test> {
    // -PtestTag=postgres: 실제 DB 를 쓰는 시험만
    useJUnitPlatform { findProperty("testTag")?.let { includeTags(it.toString()) } }
    // 선언하지 않으면 계측을 켜도 앞 결과를 재사용해 시험을 건너뜀
    inputs.property("queryReuse", System.getenv("DEVKIT_QUERY_REUSE_RUNTIME").orEmpty())
    // 기본 512MB 는 GC 뒤에도 511MB, ArchUnit 추가 뒤 CI 에서 OOM (2026-12-28)
    maxHeapSize = "2g"
}
