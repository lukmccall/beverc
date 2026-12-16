package beverc.compiler.runners

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.runners.codegen.AbstractJvmBlackBoxCodegenTestBase

/**
 * The test framework's JVM box test on the light-tree FIR frontend, for the box runners of every module.
 *
 * Kotlin 2.4.20 dropped `AbstractFirBlackBoxCodegenTestBase`: the JVM base takes the parser directly.
 */
abstract class JvmBoxTestBase : AbstractJvmBlackBoxCodegenTestBase(FirParser.LightTree)
