package beverc.compiler.read.type

import beverc.compiler.mirrorTarget
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable

/** A mirror of a class known in the target compilation only: by its name. */
internal data object MirrorTypeReader : ClassTypes() {
  override fun accepts(classifier: IrClassSymbol): Boolean = !classifier.owner.mirrorTarget().isNullOrEmpty()

  override fun read(type: IrSimpleType, classifier: IrClassSymbol, at: IrElement, context: TypeContext): TType =
    TType.Named(
      classifier.owner.mirrorTarget()!!,
      type.arguments.map { context.typeArgument(it, at) },
      type.isMarkedNullable(),
    )
}
