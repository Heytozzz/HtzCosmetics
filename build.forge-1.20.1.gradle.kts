// build.forge-1.20.1.gradle.kts — how to build the FORGE jar for Minecraft 1.20.1, whose game uses other names inside
// (the jar is translated to them at the end: reobfJar). It also runs on NeoForge for 1.20.1.

plugins {
    id("net.neoforged.moddev.legacyforge") version "2.0.152"
}

// DO NOT set group = ... (Stonecutter manages it)
version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "${sc.properties["mod.id"]}-forge"

extra["modVersion"] = version.toString()
extra["loader"] = "forge"
extra["javaVersion"] = 17
extra["junit"] = sc.properties["deps.junit"]
extra["placeholders"] = mapOf(
    "id" to sc.properties["mod.id"], "name" to sc.properties["mod.name"], "version" to sc.properties["mod.version"],
    "minecraft" to sc.properties["mod.mc_compat"], "forge" to "[${sc.properties["deps.loader"]},)", "loader_range" to "[47,)")
apply(from = rootProject.file("gradle/legacy.gradle.kts"))

legacyForge {
    version = "${sc.current.version}-${sc.properties["deps.loader"]}"
    runs {
        register("client") {
            client()
            gameDirectory = rootProject.file("run/forge-1.20.1")
            systemProperty("htzcosmetics.devSite", providers.gradleProperty("htzTestSite").map { rootProject.file(it).absolutePath }
                .getOrElse(rootProject.file("site").absolutePath))
        }
    }
    mods { register(sc.properties["mod.id"]) { sourceSet(sourceSets.main.get()) } }
}

mixin {
    add(sourceSets.main.get(), "htzcosmetics.refmap.json")
    config("htzcosmetics.legacy.mixins.json")
}

dependencies { annotationProcessor("org.spongepowered:mixin:0.8.5:processor") }

tasks.register<Copy>("buildAndCollect") {
    group = "build"
    description = "Builds the mod jar and copies it to build/libs/{mod version}/"
    from(tasks.named<AbstractArchiveTask>("reobfJar").flatMap { it.archiveFile })
    into(rootProject.layout.buildDirectory.dir("libs/${sc.properties["mod.version"]}"))
}
