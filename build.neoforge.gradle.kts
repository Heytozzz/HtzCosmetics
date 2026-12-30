// build.neoforge.gradle.kts — how to build the NEOFORGE jar.

plugins {
    id("net.neoforged.moddev") version "2.0.152"
}

// DO NOT set group = ... (Stonecutter manages it)
version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-neoforge"

extra["modVersion"] = version.toString()
extra["loader"] = "neoforge"
extra["javaVersion"] = 21
extra["junit"] = sc.properties["deps.junit"]
extra["placeholders"] = mapOf(
    "id" to sc.properties["mod.id"], "name" to sc.properties["mod.name"], "version" to sc.properties["mod.version"],
    "minecraft" to sc.properties["mod.mc_compat"], "neoforge" to "[${sc.properties["deps.loader"]},)", "loader_range" to "[1,)")
apply(from = rootProject.file("gradle/legacy.gradle.kts"))

neoForge {
    version = sc.properties["deps.loader"]
    runs {
        register("client") {
            client()
            gameDirectory = rootProject.file("run/neoforge")
            // Development only: load cosmetics from the locally built (and signed) site/ folder.
            systemProperty("htzcosmetics.devSite", providers.gradleProperty("htzTestSite").map { rootProject.file(it).absolutePath }
                .getOrElse(rootProject.file("site").absolutePath))
        }
    }
    mods { register(sc.properties["mod.id"]) { sourceSet(sourceSets.main.get()) } }
}

tasks.register<Copy>("buildAndCollect") {
    group = "build"
    description = "Builds the mod jar and copies it to build/libs/{mod version}/"
    from(tasks.named<AbstractArchiveTask>("jar").flatMap { it.archiveFile })
    into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
