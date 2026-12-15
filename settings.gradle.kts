pluginManagement {
  repositories {
    val preferOfficial = System.getenv("CI")?.equals("true", ignoreCase = true) == true ||
      providers.gradleProperty("preferOfficialRepos").orNull?.equals("true", ignoreCase = true) == true

    if (!preferOfficial) {
      maven { url = java.net.URI("https://maven.aliyun.com/repository/public") }
      maven { url = java.net.URI("https://maven.aliyun.com/repository/google") }
      maven { url = java.net.URI("https://maven.aliyun.com/repository/gradle-plugin") }
    }
    google {
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
    if (preferOfficial) {
      maven { url = java.net.URI("https://maven.aliyun.com/repository/public") }
      maven { url = java.net.URI("https://maven.aliyun.com/repository/google") }
      maven { url = java.net.URI("https://maven.aliyun.com/repository/gradle-plugin") }
    }
  }
}

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    val preferOfficial = System.getenv("CI")?.equals("true", ignoreCase = true) == true ||
      providers.gradleProperty("preferOfficialRepos").orNull?.equals("true", ignoreCase = true) == true

    if (!preferOfficial) {
      maven { url = java.net.URI("https://maven.aliyun.com/repository/public") }
      maven { url = java.net.URI("https://maven.aliyun.com/repository/google") }
    }
    google {
      content {
        includeGroupByRegex("androidx.*")
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
      }
    }
    mavenCentral()
    if (preferOfficial) {
      maven { url = java.net.URI("https://maven.aliyun.com/repository/public") }
      maven { url = java.net.URI("https://maven.aliyun.com/repository/google") }
    }
  }
}

plugins {
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "KaraNavi"

include(":app")
