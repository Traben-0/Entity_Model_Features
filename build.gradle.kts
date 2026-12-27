import gg.essential.gradle.util.*
import traben.modgradle.*

plugins {
    // Everything that this mod's build shares with my other mods: the preprocessor, Loom, access wideners, resources, unit
    // tests and publishing
    id("traben.mod")
}

val mcVersion = platform.mcVersion

repositories {
    mavenCentral()
    modrinth()
    maven("https://maven.terraformersmc.com/")
    maven ("https://repo.redlance.org/public")
}

dependencies {

    //region MOD DEPENDENCIES

    if (properties["use_local_etf"] == "true") {
        // used to run with a local ETF repo that may have changes
        val etf = "entity_texture_features-${properties["etf_version"]}-${project.name}"
        modImplementation(files(File(rootDir.parent, "Entity_Texture_Features/jars/$etf.jar")))
    } else {
        // public modrinth ETF builds
        val etf = "${properties["etf_version"]}-${platform.loaderStr.lowercase()}-${platform.mcVersionStr}"
        modImplementation("maven.modrinth:entitytexturefeatures:$etf")
    }

    setVar("IRIS", modCompile("maven.modrinth:iris:",
                26_02_00 to ver("3uIIps8q", null, "1.11.2+26.2-neoforge"),
                26_01_00 to ver("MwcLS51S", null, "YEGDGnJM"),
                //1_21_11 to ver("TSXvi2yD", null,  "t3ruzodq"), //"k9tHcfnb"), //todo why does this break
                1_21_06 to ver("l77DAK6U", null,  "t3ruzodq"), //"xA5cxBvz"), // same here
                1_21_05 to ver("U6evbjd0", null,  "t3ruzodq"), //"KAopiPos"),
                1_21_00 to ver("zsoi0dso", null,  "t3ruzodq"),
                1_20_06 to ver("1bvcmYOc", null,  null),
                1_20_04 to ver("hq98tuSS", null,  null),
                1_20_02 to ver("Cjwm9s3i", null,  null),
                1_20_00 to ver("s5eFLITc", null,  null),
            ) or modCompile("maven.modrinth:oculus:", // forge iris port
                1_20_02 to null,
                1_20_00 to ver(null, "iQ1SwGc3", null),
            ))

    if (platform.isFabric) {
        modCompile(
            "maven.modrinth:modmenu:",
            26_02_00 to "TLnEHUyx",
            26_01_00 to "XIDyVLo7",
            1_21_05 to "R7uVB42W",
            1_21_02 to "PcJvQYqu",
            1_21_00 to "9FL4cmP7",
            1_20_06 to "mtTzRMV2",
            1_20_04 to "sjtVVlsA",
            1_20_02 to "TwfjidT5",
            1_20_00 to "RTFDnTKf",
        )
    }

    if (!platform.isForge) {
        if (mcVersion >= 12109) {
            compileOnly("com.zigythebird.playeranim:PlayerAnimationLibCommon:1.1.0+alpha.1+mc.1.21.9")
            compileOnly("com.zigythebird.playeranim:PlayerAnimationLibCore:1.1.0+alpha.1+mc.1.21.9")
        } else if (mcVersion >= 12100) {
            compileOnly("com.zigythebird.playeranim:PlayerAnimationLibCommon:1.0.14+mc.1.21.1")
            compileOnly("com.zigythebird.playeranim:PlayerAnimationLibCore:1.0.14+mc.1.21.1")
        }
    }

    //endregion

    mixinExtras()

    implementation("com.demonwav.mcdev:annotations:2.1.0")

    implementation("org.ow2.asm:asm:9.7")
    implementation("org.ow2.asm:asm-commons:9.7")
}

loom.noServerRunConfigs()
