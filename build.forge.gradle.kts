// build.forge.gradle.kts — how to build the FORGE jar for Minecraft 1.21.1.

plugins {
    java
    id("net.minecraftforge.gradle") version "7.0.42"
}

// DO NOT set group = ... (Stonecutter manages it)
version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-forge"

extra["modVersion"] = version.toString()
extra["loader"] = "forge"
extra["javaVersion"] = 21
extra["junit"] = sc.properties["deps.junit"]
extra["placeholders"] = mapOf(
    "id" to sc.properties["mod.id"], "name" to sc.properties["mod.name"], "version" to sc.properties["mod.version"],
    "minecraft" to sc.properties["mod.mc_compat"], "forge" to "[${sc.properties["deps.loader"]},)", "loader_range" to "[52,)")
apply(from = rootProject.file("gradle/legacy.gradle.kts"))

minecraft {
    mappings("official", sc.current.version)
    runs {
        register("client") {
            workingDir = rootProject.file("run/forge-1.21.1")
            args("--mixin.config", "htzcosmetics.legacy.mixins.json")
            systemProperty("htzcosmetics.devSite", providers.gradleProperty("htzTestSite").map { rootProject.file(it).absolutePath }
                .getOrElse(rootProject.file("site").absolutePath))
        }
    }
}

repositories {
    minecraft.mavenizer(this)
    maven(fg.forgeMaven)
    maven(fg.minecraftLibsMaven)
    mavenCentral()
}

dependencies { implementation(minecraft.dependency("net.minecraftforge:forge:${sc.current.version}-${sc.properties["deps.loader"]}")) }

tasks.register<Copy>("buildAndCollect") {
    group = "build"
    description = "Builds the mod jar and copies it to build/libs/{mod version}/"
    from(tasks.named<AbstractArchiveTask>("jar").flatMap { it.archiveFile })
    into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
