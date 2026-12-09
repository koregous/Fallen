plugins {
    java
}

group = "koregous.fallen"
version = "1.7.6"

repositories {
    // FallenCovenant API: run `mvn install` in the FallenCovenant project first
    mavenLocal()
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:${property("paperApi")}")
    compileOnly("com.fallenserver:fallencovenant-api:1.9.0")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.release.set(25)
    }
    processResources {
        filesMatching("plugin.yml") {
            expand("version" to project.version)
        }
    }
}
