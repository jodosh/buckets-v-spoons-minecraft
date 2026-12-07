plugins {
    java
}

group = "io.github.jodosh"
// Release builds pass -PreleaseVersion=<x.y.z> (CI takes it from the git tag).
version = providers.gradleProperty("releaseVersion").getOrElse("0.1.0-dev")

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.opencollab.dev/main/") // Floodgate API (Bedrock forms)
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.273-stable")
    compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT")
}

// Paper 26.x runs on Java 25. Any JDK 25 or newer can build this; the output targets Java 25.
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    filesMatching("plugin.yml") {
        expand("version" to project.version)
    }
}
