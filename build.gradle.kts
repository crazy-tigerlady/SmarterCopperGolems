import net.minecrell.pluginyml.bukkit.BukkitPluginDescription

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.erethon.de/snapshots/")
    maven("https://jitpack.io")
    mavenCentral()
}
plugins {
    `java-library`
    id("io.papermc.paperweight.userdev") version "2.0.0-beta.21"
    id("xyz.jpenilla.run-paper") version "3.0.2"
    id("net.minecrell.plugin-yml.bukkit") version "0.5.1"
}

group = "de.erethon.smartercoppergolems"
version = "1.0"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

dependencies {
    paperweight.paperDevBundle("26.1.2.build.+")
}

paperweight {
    javaLauncher = javaToolchains.launcherFor {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.release.set(25)
    }

    runServer {
        minecraftVersion("26.1.2")
    }
    bukkit {
        load = BukkitPluginDescription.PluginLoadOrder.STARTUP
        main = "de.erethon.smartercoppergolems.SmarterCopperGolems"
        apiVersion = "26.1"
        authors = listOf("Malfrador")
        name = "SmarterCopperGolems"
        version = project.version.toString()
    }
}
