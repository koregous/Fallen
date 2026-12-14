plugins {
    java
}

group = "koregous.fallen"
version = "1.8.0"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

// The main code is compiled against the OLDEST supported Paper API (paperApi), so it cannot use anything newer by
// accident. A jar built this way runs on that version and on newer ones (1.21.x and 26.x).
// The Dialog UI needs a newer API, so it lives in its own source set (src/dialog) compiled against dialogPaperApi.
// It is loaded by reflection (ui/ChoiceUi) and the plugin falls back to chat buttons when it cannot load.
val dialog: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:${property("paperApi")}")
    "dialogCompileOnly"("io.papermc.paper:paper-api:${property("dialogPaperApi")}")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
    }
    jar {
        from(dialog.output)
        archiveBaseName.set("Fallen")
        archiveVersion.set(project.version.toString())
    }
    processResources {
        filesMatching("plugin.yml") {
            expand("version" to project.version)
        }
    }
}
