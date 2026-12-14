package beverc.compiler.read.type

import beverc.compiler.BevercNames
import beverc.compiler.mirrorTarget
import beverc.model.TType
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.classId

/** `beverc.This`, or a mirror without a name: the class the template is generated into. */
internal data object ThisTypeReader : ClassTypes() {
  override fun accepts(classifier: IrClassSymbol): Boolean {
    return classifier.owner.classId == BevercNames.THIS_CLASS_ID || classifier.owner.mirrorTarget() == ""
  }

  override fun read(type: IrSimpleType, classifier: IrClassSymbol, at: IrElement, context: TypeContext): TType {
    return TType.This(type.isMarkedNullable())
  }
}
