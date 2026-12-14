package beverc.compiler.read.type

import beverc.compiler.BevercNames
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.classId

/** A splice handle: bound to IR the plugin hands over; never materialized as a type. */
internal data object HandleTypeReader : ClassTypes() {
  override fun accepts(classifier: IrClassSymbol): Boolean {
    return classifier.owner.classId in BevercNames.HANDLE_CLASS_IDS
  }

  override fun read(type: IrSimpleType, classifier: IrClassSymbol, at: IrElement, context: TypeContext): TType {
    return TType.Class(
      classId = classifier.owner.classId!!.asString(),
      arguments = emptyList(),
      isNullable = type.isMarkedNullable()
    )
  }
}
