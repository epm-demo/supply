import org.openapitools.generator.gradle.plugin.tasks.GenerateTask

plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("org.openapi.generator") version "7.28.0"
    id("com.google.cloud.tools.jib") version "3.5.5"
}

group = "com.platform"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencyManagement {
    imports {
        mavenBom("io.awspring.cloud:spring-cloud-aws-dependencies:4.3.0-M1")
        mavenBom("software.amazon.awssdk:bom:2.60.0")
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-security-oauth2-resource-server")
    implementation("org.springframework.boot:spring-boot-starter-liquibase")
    implementation("io.awspring.cloud:spring-cloud-aws-starter-sqs")
    implementation("io.awspring.cloud:spring-cloud-aws-starter-sns")
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val openApiOutputDir = layout.buildDirectory.dir("generated/openapi")

tasks.named<GenerateTask>("openApiGenerate") {
    generatorName = "spring"
    inputSpec = layout.projectDirectory.file("src/main/resources/openapi.yaml")
    outputDir = openApiOutputDir
    apiPackage = "com.platform.supply.api"
    modelPackage = "com.platform.supply.dto"
    modelNameSuffix = "Dto"
    typeMappings = mapOf("DateTime" to "Instant")
    importMappings = mapOf("Instant" to "java.time.Instant")
    configOptions = mapOf(
        "interfaceOnly" to "true",
        "skipDefaultInterface" to "true",
        "useSpringBoot4" to "true",
        "useSpringBoot3" to "false",
        "useJackson3" to "true",
        "useTags" to "true",
        "useBeanValidation" to "true",
        "openApiNullable" to "false",
        "documentationProvider" to "none",
        "annotationLibrary" to "none",
        "hideGenerationTimestamp" to "true",
        "configPackage" to "com.platform.supply.api.configuration",
        "sourceFolder" to "src/main/java",
    )
}

sourceSets {
    main {
        java {
            srcDir(openApiOutputDir.map { it.dir("src/main/java") })
        }
    }
}

tasks.compileJava {
    dependsOn(tasks.named("openApiGenerate"))
}

jib {
    from {
        image = "eclipse-temurin:21-jre"
    }
    to {
        image = "supply"
    }
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            useJUnitJupiter()
        }

        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter()
            dependencies {
                implementation(project())
                implementation("org.springframework.boot:spring-boot-starter-test")
                implementation("org.springframework.boot:spring-boot-starter-webmvc-test")
                implementation("org.testcontainers:testcontainers-postgresql")
                implementation("org.awaitility:awaitility")
            }
            targets {
                all {
                    testTask.configure {
                        shouldRunAfter(tasks.test)
                    }
                }
            }
        }
    }
}

configurations {
    named("integrationTestImplementation") {
        extendsFrom(configurations.implementation.get())
    }
    named("integrationTestRuntimeOnly") {
        extendsFrom(configurations.runtimeOnly.get())
    }
}

tasks.named("check") {
    dependsOn(testing.suites.named("integrationTest"))
}
