Run gradle assembleDebug
Starting a Gradle Daemon (subsequent builds will be faster)
> Task :app:preBuild UP-TO-DATE
> Task :app:preDebugBuild UP-TO-DATE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :app:checkDebugAarMetadata
> Task :app:generateDebugResValues FROM-CACHE
> Task :app:mapDebugSourceSetPaths
> Task :app:generateDebugResources FROM-CACHE
> Task :app:mergeDebugResources FROM-CACHE
> Task :app:packageDebugResources FROM-CACHE
> Task :app:parseDebugLocalResources FROM-CACHE
> Task :app:createDebugCompatibleScreenManifests
> Task :app:extractDeepLinksDebug FROM-CACHE
> Task :app:processDebugMainManifest
> Task :app:processDebugManifest
> Task :app:javaPreCompileDebug FROM-CACHE
> Task :app:processDebugManifestForPackage
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:compressDebugAssets FROM-CACHE
> Task :app:desugarDebugFileDependencies FROM-CACHE
> Task :app:mergeDebugJniLibFolders
> Task :app:checkDebugDuplicateClasses
> Task :app:mergeDebugNativeLibs
> Task :app:processDebugResources
> Task :app:mergeExtDexDebug FROM-CACHE
> Task :app:mergeLibDexDebug FROM-CACHE
> Task :app:validateSigningDebug
> Task :app:writeDebugAppMetadata
> Task :app:writeDebugSigningConfigVersions

> Task :app:stripDebugDebugSymbols
Unable to strip the following libraries, packaging them as they are: libandroidx.graphics.path.so.

e: file:///home/runner/work/TibetSoundLab/TibetSoundLab/app/src/main/java/com/***/lab/MainViewModel.kt:294:103 Unexpected tokens (use ';' to separate expressions on the same line)
e: file:///home/runner/work/TibetSoundLab/TibetSoundLab/app/src/main/java/com/***/lab/MainViewModel.kt:374:164 Unexpected tokens (use ';' to separate expressions on the same line)
> Task :app:kspDebugKotlin FAILED

gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_2-1797179404019.json
FAILURE: Build failed with an exception.


* What went wrong:
[Incubating] Problems report is available at: file:///home/runner/work/TibetSoundLab/TibetSoundLab/build/reports/problems/problems-report.html
Execution failed for task ':app:kspDebugKotlin' (registered by plugin 'org.jetbrains.kotlin.android').

> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
Deprecated Gradle features were used in this build, making it incompatible with Gradle 10.
   > Compilation error. See log for more details


You can use '--warning-mode all' to show the individual deprecation warnings and determine if they come from your own scripts or plugins.

* Try:
For more on this, please refer to https://docs.gradle.org/9.9.3/userguide/command_line_interface.html#sec:command_line_warnings in the Gradle documentation.
> Run with --stacktrace option to get the stack trace.
28 actionable tasks: 17 executed, 11 from cache
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights from a Build Scan (powered by Develocity).
> Get more help at https://help.gradle.org.

BUILD FAILED in 22s
Error: Process completed with exit code 1.
