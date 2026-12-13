// Build logic only: the pure version rule (ModVersion) and the docs-site include rule (DocIncludes), whose tests live
// in the root project's src/test (compiled there from src/main/kotlin, see build.gradle.kts), so `./gradlew test` and
// CI cover them. src/site/kotlin holds what needs libraries (DocsSite renders Markdown with commonmark).
plugins {
    kotlin("jvm") version "2.4.0"
}

repositories {
    mavenCentral()
}

sourceSets.main {
    kotlin.srcDir("src/site/kotlin")
}

dependencies {
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.33.0")
    implementation("org.commonmark:commonmark-ext-heading-anchor:0.33.0")
}

kotlin {
    jvmToolchain(25)
}
