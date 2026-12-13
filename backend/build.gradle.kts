plugins {
	java
	id("org.springframework.boot") version "4.2.0"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.opsassistant"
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
		mavenBom("io.zonky.test.postgres:embedded-postgres-binaries-bom:17.12.0")
	}
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-data-jpa")
	implementation("org.springframework.boot:spring-boot-starter-flyway")
	implementation("org.springframework.boot:spring-boot-starter-validation")
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.flywaydb:flyway-database-postgresql")
	implementation("org.apache.commons:commons-csv:1.14.1")
	implementation("com.anthropic:anthropic-java:3.19.0")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
	testImplementation("org.springframework.boot:spring-boot-starter-flyway-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("io.zonky.test:embedded-postgres:2.2.3")
	testRuntimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-darwin-arm64v8")
	testRuntimeOnly("io.zonky.test.postgres:embedded-postgres-binaries-linux-amd64")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
	// Mockito(byte-buddy) 동적 에이전트 로딩과 CDS 경고 억제
	jvmArgs("-XX:+EnableDynamicAgentLoading", "-Xshare:off")
}

tasks.test {
	// 기본 테스트는 저장된 재생을 사용한다. 실시간 테스트는 가짜 포트로 명시적으로 켠다.
	systemProperty("ops.live-play.enabled", "false")
	useJUnitPlatform {
		excludeTags("live")
	}
}

tasks.register<Test>("liveTest") {
	description = "Runs tests tagged 'live' (real external APIs; need keys)."
	group = "verification"
	testClassesDirs = sourceSets["test"].output.classesDirs
	classpath = sourceSets["test"].runtimeClasspath
	useJUnitPlatform {
		includeTags("live")
	}
}
