pluginManagement {
    includeBuild("gradle/build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("mihonx") {
            from(files("gradle/mihon.versions.toml"))
        }
        create("neiro") {
            from(files("gradle/neiro.versions.toml"))
        }
    }

    @Suppress("UnstableApiUsage")
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    @Suppress("UnstableApiUsage")
    repositories {
        google()
        mavenCentral()
        maven(url = "https://www.jitpack.io") {
            content {
                includeGroup("com.github.mihon")
                includeGroup("com.github.gpanther")
                includeGroup("com.github.zhanghai.quickjs-java")
            }
        }
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "neiro-kit-project"

include(":neiro-kit")
if (file("sample-app").exists()) {
    include(":sample-app")
}
include(":source-api")
include(":core:common")
include(":core:metro")
include(":icons:material-symbols")
include(":icons:custom-material-symbols")
include(":icons:simple-icons")
include(":i18n")

