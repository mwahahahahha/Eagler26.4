subprojects {
	apply(plugin = "java")

	repositories {
		maven("https://libraries.minecraft.net")
		mavenCentral()
	}

	extensions.configure<JavaPluginExtension> {
		toolchain {
			// System apt openjdk-25 is picked up first; foojay resolver
			// (settings.gradle.kts) auto-downloads Temurin 25 elsewhere.
			languageVersion = JavaLanguageVersion.of(25)
		}
	}

	// Forked javac keeps the compiler heap out of the Gradle daemon: the memory is
	// returned to the OS after every module, and a module that needs a larger heap
	// can be raised alone with -PeaglerJavacHeap. The default is safe on a 4 GiB
	// build host; tools/build/gradlew-adaptive.sh raises it on larger machines.
	tasks.withType<JavaCompile>().configureEach {
		options.isFork = true
		options.isIncremental = true
		options.forkOptions.memoryMaximumSize =
			providers.gradleProperty("eaglerJavacHeap").orElse("1536m").get()
		// javac's shared constant table duplicates a large amount of state on a
		// 7,000-file tree. The unshared table is javac's low-memory mode.
		options.compilerArgs.add("-XDuseUnsharedTable=true")
		options.encoding = "UTF-8"
		// The Eagler TeaVM 0.12 WasmGC compiler supports classfiles through Java
		// 24, while this snapshot is built with JDK 25. Emit the oldest bytecode
		// level the source accepts so web linking does not depend on classfile 69.
		// Compiler plugins can be rebuilt for a Java 17 host without changing the
		// game bytecode by passing -PeaglerJavaRelease=17 to their isolated task.
		options.release.set(providers.gradleProperty("eaglerJavaRelease").map(String::toInt).orElse(24))
		options.compilerArgs.add("-nowarn")
		options.compilerArgs.addAll(listOf("-Xmaxerrs", "10000"))
		// Decompiled sources: no annotation processing wanted
		options.compilerArgs.add("-proc:none")
	}
}
