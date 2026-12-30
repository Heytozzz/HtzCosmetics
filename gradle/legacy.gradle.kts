// What the Forge and NeoForge build scripts share. Each one sets the extras read here before applying it.
val modVersion = extra["modVersion"] as String
val loader = extra["loader"] as String // "forge" or "neoforge"
val javaVersion = extra["javaVersion"] as Int
val junit = extra["junit"] as String
@Suppress("UNCHECKED_CAST")
val placeholders = extra["placeholders"] as Map<String, String>

configure<JavaPluginExtension> {
    toolchain {
        languageVersion = JavaLanguageVersion.of(javaVersion)
        vendor = JvmVendorSpec.ADOPTIUM
    }
}

configure<SourceSetContainer> {
    named("main") {
        java.srcDir(rootProject.file("compat/irisapi")) // compiled against, never shipped (see the jar task)
        java.exclude("com/heytozzz/htzcosmetics/fabric/**",
            if (loader == "forge") "com/heytozzz/htzcosmetics/neoforge/**" else "com/heytozzz/htzcosmetics/forge/**",
            // Not supported here yet: Entity Model Features.
            "**/client/EmfCompat.java", "**/client/EmfHooks.java",
            // The versions of these for Minecraft before 1.21.2 are in mixin/legacy.
            "**/htzcosmetics/mixin/GuiEntityRendererMixin.java", "**/htzcosmetics/mixin/HumanoidModelMixin.java",
            "**/htzcosmetics/mixin/RenderStateUuidMixin.java", "**/htzcosmetics/mixin/RendererUuidMixin.java",
            "**/htzcosmetics/mixin/WingsLayerMixin.java")
    }
}

dependencies {
    "testImplementation"(platform("org.junit:junit-bom:$junit"))
    "testImplementation"("org.junit.jupiter:junit-jupiter")
    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

tasks {
    withType<JavaCompile>().configureEach { options.encoding = "UTF-8" }

    named<Jar>("jar") {
        exclude("net/irisshaders/**")
        from(rootProject.file("LICENSE")) { rename { "LICENSE_htzcosmetics" } }
        manifest.attributes("MixinConfigs" to "htzcosmetics.legacy.mixins.json",
            "Implementation-Title" to "HtzCosmetics", "Implementation-Version" to modVersion)
    }

    named<ProcessResources>("processResources") {
        inputs.properties(placeholders)
        val values = placeholders
        val packFormat = if (javaVersion > 17) 34 else 15
        inputs.property("packFormat", packFormat)
        filesMatching("META-INF/*.toml") { expand(values) }
        // Forge shows a warning screen at every start when a mod's jar has no pack.mcmeta.
        filesMatching("pack.mcmeta") { expand("format" to packFormat) }
        if (loader == "neoforge") exclude("pack.mcmeta")
        exclude("fabric.mod.json", "htzcosmetics.mixins.json",
            if (loader == "forge") "META-INF/neoforge.mods.toml" else "META-INF/mods.toml")
        // Only 1.20.1 has different names while playing than while building.
        if (javaVersion > 17) filesMatching("htzcosmetics.legacy.mixins.json") { filter { if ("refmap" in it) "" else it } }
    }

    named<Test>("test") {
        useJUnitPlatform()
        systemProperty("htz.mainSrc", rootProject.file("src/main/java").absolutePath)
    }
}
