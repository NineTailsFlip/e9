pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "e9"

// The Nine suite's core and the setup's look, from the nine-core submodule
// (git clone --recursive, or git submodule update --init).
include(":core")
project(":core").projectDir = file("nine-core/core")
include(":update")
project(":update").projectDir = file("nine-core/update")

// Thunderbird for Android's mail server autodiscovery (Apache-2.0, see autodiscovery/NOTICE).
include(":autodiscovery")

include(":app")
