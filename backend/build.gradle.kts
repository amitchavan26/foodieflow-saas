plugins {
    java
    id("org.springframework.boot") version "3.4.5"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "com.fooddelivery"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Core Spring Boot
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    
    // Database & Migrations
    runtimeOnly("org.postgresql:postgresql")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    
    // JWT
    implementation("io.jsonwebtoken:jjwt-api:0.12.5")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.5")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.5")
    
    // Lombok (Generates Getters/Setters automatically)
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    
    // Testing
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.security:spring-security-test")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.4.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    implementation("org.springframework.retry:spring-retry")
    implementation("org.springframework:spring-aspects") // Required for @Retryable
    
    // Webhook JSON parsing
    implementation("com.fasterxml.jackson.core:jackson-databind")

    // Razorpay Java SDK
    implementation("com.razorpay:razorpay-java:1.4.3")
    implementation("org.json:json:20231013") // Required by Razorpay SDK

    // Hibernate spatial dependency
    implementation("org.hibernate.orm:hibernate-spatial:6.6.13.Final")
}

tasks.withType<Test> {
    useJUnitPlatform()
    environment("SPRING_DATASOURCE_URL", "jdbc:postgresql://localhost:5432/fooddelivery_test")
    environment("JWT_SECRET", "test-only-not-a-real-jwt-secret-0123456789abcdef")
    environment("RAZORPAY_WEBHOOK_SECRET", "test-only-not-a-real-webhook-secret")
    environment("RAZORPAY_KEY_ID", "test-only-not-a-real-razorpay-key-id")
    environment("RAZORPAY_KEY_SECRET", "test-only-not-a-real-razorpay-key-secret")
    environment("APP_SCHEDULING_ENABLED", "false")
}

// Force the JVM to use UTC to prevent Postgres "Asia/Calcutta" timezone errors
tasks.withType<JavaExec> {
    jvmArgs = listOf("-Duser.timezone=UTC")
}

tasks.withType<Test> {
    jvmArgs = listOf("-Duser.timezone=UTC")
    // Prevent cached Spring Boot test contexts from exhausting Postgres max_connections (100).
    systemProperty("spring.datasource.hikari.maximum-pool-size", "4")
    systemProperty("spring.datasource.hikari.minimum-idle", "1")
}

