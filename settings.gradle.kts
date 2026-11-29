pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "TuottoOdotus"
include(":core")
// -PcoreOnly=true: rakennetaan/testataan vain laskentaydin ilman Android SDK:ta
if (providers.gradleProperty("coreOnly").orNull != "true") {
    include(":app")
}
