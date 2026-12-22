# Agent Guide — ddm-starter-validation

## Overview

This is a Spring Boot auto-configuration starter library (not a runnable application). It provides a `FormValidationService` bean that downstream services inject to validate form data against a form validation service via OpenFeign client.

## Requirements

- Java 25
- Spring Boot 4.1.x
- Maven

## Build commands

```bash
mvn clean test                 # compile + run all tests (3 unit tests)
mvn clean package              # build and run tests
mvn clean package -DskipTests  # package without tests
mvn clean compile              # compile only
mvn verify                      # run unit and integration tests
```

Tests use JUnit 5 + Mockito only — no Spring context needed.

## Project structure

```
src/main/java/.../starter/validation/
  config/
    ValidationAutoConfiguration.java       # auto-config entry, active when form-submission-validation.url is set
  service/
    FormValidationService.java             # interface for form validation
    impl/
      FormValidationServiceImpl.java        # implementation, delegates to FormValidationClient (OpenFeign)
  dto/
    FormValidationResponseDto.java         # response DTO with validation result and errors
    enums/
      FileType.java                        # enum for file types
  exception/
    CopyFormDataException.java             # custom exception
src/main/resources/
  META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
src/it/
  integration tests (added via build-helper-maven-plugin)
```

## Key dependencies

- `ddm-form-validation-client` — provides `FormValidationClient` (OpenFeign) and `FormDataValidationDto`; `1.0.0-SNAPSHOT` from internal Nexus
- `ddm-starter-error-handler` — provides `ValidationErrorDto` and related error DTOs
- `ddm-form-data-storage` — form data storage abstraction
- `spring-cloud-starter-openfeign` — OpenFeign for declarative HTTP clients (Spring Cloud 2025.1.x)
- `mapstruct` — for DTO mapping (1.6.3.Final)

## What to know before making changes

- **No Spring context in unit tests** — `FormValidationServiceImplTest` uses `@ExtendWith(MockitoExtension.class)` only. Keep tests pure unit tests.
- **Conditional activation** — the starter activates only when `form-submission-validation.url` property is set (`@ConditionalOnProperty`). This allows selective activation in consuming services.
- **Lombok + MapStruct annotation processors** — Both Lombok 1.18.46 and MapStruct 1.6.3.Final require annotation processors declared in `maven-compiler-plugin` `annotationProcessorPaths`. Do not remove this configuration.
- **Auto-configuration registration** — `ValidationAutoConfiguration` is registered in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`. Any new auto-configuration class must be added there.
- **OpenFeign client** — `FormValidationClient` is enabled via `@EnableFeignClients` in the auto-configuration.
- **MDC tracing** — the service captures `X-B3-TraceId` from MDC and includes it in error responses for distributed tracing.
- **Error handling** — catches `SubmissionValidationException` from the client and converts it to `FormValidationResponseDto` with error details.

## Spring Boot version

Spring Boot 4.1.x (Spring Framework 7, Java 25). The `spring-boot.version` property is **not** defined locally — it is inherited from `spring-boot-starter-parent`.

## Configuration properties

- `form-submission-validation.url` — required URL for the form validation service (triggers auto-configuration)
