package beverc.compiler.read.type

import beverc.compiler.BevercNames
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.classId

internal data object DynamicTypeReader : ClassTypes() {
  override fun accepts(classifier: IrClassSymbol): Boolean {
    return classifier.owner.classId == BevercNames.DYNAMIC_CLASS_ID
  }

  override fun read(type: IrSimpleType, classifier: IrClassSymbol, at: IrElement, context: TypeContext): TType {
    return TType.Dynamic(type.isMarkedNullable())
  }
}
