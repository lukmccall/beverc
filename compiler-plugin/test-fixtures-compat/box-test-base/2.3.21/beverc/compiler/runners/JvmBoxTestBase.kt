package beverc.compiler.runners

import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.runners.codegen.AbstractFirBlackBoxCodegenTestBase

/** The test framework's JVM box test on the light-tree FIR frontend, for the box runners of every module. */
abstract class JvmBoxTestBase : AbstractFirBlackBoxCodegenTestBase(FirParser.LightTree)
