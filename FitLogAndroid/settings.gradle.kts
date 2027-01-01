pluginManagement {
    repositories {
        maven { url = uri("http://127.0.0.1:8765/google"); isAllowInsecureProtocol = true }
        maven { url = uri("http://127.0.0.1:8765/maven"); isAllowInsecureProtocol = true }
        google()
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven { url = uri("http://127.0.0.1:8765/google"); isAllowInsecureProtocol = true }
        maven { url = uri("http://127.0.0.1:8765/maven"); isAllowInsecureProtocol = true }
        google()
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        mavenCentral()
    }
}
rootProject.name = "FitLog"
include(":app")
