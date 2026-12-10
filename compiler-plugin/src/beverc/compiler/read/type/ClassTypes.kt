package beverc.compiler.read.type

import org.jetbrains.kotlin.ir.symbols.IrClassSymbol

/** A reader of class types. */
internal abstract class ClassTypes : TypeReader<IrClassSymbol>(IrClassSymbol::class.java)
