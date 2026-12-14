package beverc.compiler.read.type

import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.fail
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.render

/** A class of the target compilation (not of the plugin), by its class id. */
internal data object ClassTypeReader : ClassTypes() {
  override fun read(type: IrSimpleType, classifier: IrClassSymbol, at: IrElement, context: TypeContext): TType {
    val classId = classifier.owner.classId
      ?: fail(at, "local class type ${type.render()}")

    checkAvailableInTarget(classifier.owner, at)

    return TType.Class(
      classId = classId.asString(),
      arguments = type.arguments.map { context.typeArgument(it, at) },
      isNullable = type.isMarkedNullable()
    )
  }
}
