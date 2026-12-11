pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "Nexo File"

include(":app")
include(":core")
include(":orchestrator")
include(":fileaccess")
include(":index")
include(":native")
include(":designsystem")
include(":feature-home")
include(":feature-browse")
include(":feature-search")
include(":feature-tasks")
include(":feature-settings")
include(":benchmark")
include(":baselineprofile")
