plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test-junit"))
}

// Regenerates the bundled puzzle bank and the lesson positions.
// Usage: ./gradlew :engine:buildBank -PperLevel=300
tasks.register<JavaExec>("buildBank") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("no.storm.sudoku.engine.BankBuilderKt")
    args(
        layout.projectDirectory.dir("src/main/resources").asFile.path,
        providers.gradleProperty("perLevel").getOrElse("300"),
    )
}
