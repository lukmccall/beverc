package beverc.compiler.read.element

import beverc.compiler.read.element.call.CallReader
import beverc.compiler.read.element.call.ConstructorCallReader
import beverc.compiler.read.element.controlflow.BlockReader
import beverc.compiler.read.element.controlflow.BreakReader
import beverc.compiler.read.element.controlflow.CompositeReader
import beverc.compiler.read.element.controlflow.ContinueReader
import beverc.compiler.read.element.controlflow.FunctionExpressionReader
import beverc.compiler.read.element.controlflow.LoopReader
import beverc.compiler.read.element.controlflow.ReturnReader
import beverc.compiler.read.element.controlflow.ThrowReader
import beverc.compiler.read.element.controlflow.TryReader
import beverc.compiler.read.element.controlflow.WhenReader
import beverc.compiler.read.element.value.ClassReferenceReader
import beverc.compiler.read.element.value.ConstReader
import beverc.compiler.read.element.value.GetClassReader
import beverc.compiler.read.element.value.GetEnumValueReader
import beverc.compiler.read.element.value.GetFieldReader
import beverc.compiler.read.element.value.GetObjectValueReader
import beverc.compiler.read.element.value.GetValueReader
import beverc.compiler.read.element.value.SetValueReader
import beverc.compiler.read.element.value.StringConcatenationReader
import beverc.compiler.read.element.value.TypeOperatorCallReader
import beverc.compiler.read.element.value.VarargReader
import beverc.compiler.read.element.value.VariableReader
import beverc.compiler.read.fail
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference

/**
 * Reads one kind of IR element [E] of a template body into its model node. The [ReadContext] holds what is in scope
 * where the element is; the reader reads the nested elements with it, or with a nested context when [E] opens a scope.
 */
internal abstract class ElementReader<E : IrElement>(val irClass: Class<E>) {
  abstract fun read(element: E, context: ReadContext): TExpr

  /** Reads [element], which must be an [E]. */
  fun readAny(element: IrElement, context: ReadContext): TExpr = read(irClass.cast(element), context)

  protected fun E.failIfTrue(message: String, lambda: E.() -> Boolean) {
    lambda().failIfTrue(this, message)
  }

  protected fun E.failIfFalse(message: String, lambda: E.() -> Boolean) {
    lambda().failIfFalse(this, message)
  }

  protected fun Boolean.failIfTrue(element: IrElement, message: String) {
    if (this) {
      fail(element, message)
    }
  }

  protected fun Boolean.failIfFalse(element: IrElement, message: String) = (!this).failIfTrue(element, message)

  companion object {
    /**
     * Every IR element a template body can hold, and the model node it becomes. The first reader whose [irClass]
     * matches reads the element.
     */
    val ALL: List<ElementReader<*>> = listOf(
      VariableReader,             // IrVariable            → Variable
      ConstReader,                // IrConst               → Const
      GetValueReader,             // IrGetValue            → GetValue
      SetValueReader,             // IrSetValue            → SetValue
      CallReader,                 // IrCall                → Call, Dynamic, ...
      ConstructorCallReader,      // IrConstructorCall     → ConstructorCall
      GetObjectValueReader,       // IrGetObjectValue      → GetObject
      GetEnumValueReader,         // IrGetEnumValue        → GetEnumEntry
      GetFieldReader,             // IrGetField            → GetField
      ClassReferenceReader,       // IrClassReference      → ClassReference
      GetClassReader,             // IrGetClass            → GetClass
      ReturnReader,               // IrReturn              → Return
      CompositeReader,            // IrComposite           → Block
      BlockReader,                // IrBlock               → Block
      WhenReader,                 // IrWhen                → When
      StringConcatenationReader,  // IrStringConcatenation → StringConcat
      TypeOperatorCallReader,     // IrTypeOperatorCall    → TypeOperator
      LoopReader,                 // IrLoop                → Loop
      BreakReader,                // IrBreak               → Break
      ContinueReader,             // IrContinue            → Continue
      ThrowReader,                // IrThrow               → Throw
      TryReader,                  // IrTry                 → Try
      VarargReader,               // IrVararg              → Vararg
      FunctionExpressionReader,   // IrFunctionExpression  → Lambda
      Rejected(IrReturnableBlock::class.java, "inlined blocks"),
      Rejected(IrFunctionReference::class.java, "callable references (use a lambda instead)"),
      Rejected(IrRichFunctionReference::class.java, "callable references (use a lambda instead)"),
      Rejected(IrPropertyReference::class.java, "property references"),
      Rejected(IrRichPropertyReference::class.java, "property references"),
      Rejected(IrClass::class.java, "local classes and objects"),
      Rejected(IrFunction::class.java, "local functions"),
    )

    /** The model of [element]: a statement or an expression of a template body. */
    fun readElement(element: IrElement, context: ReadContext): TExpr {
      val reader = ALL.firstOrNull { it.irClass.isInstance(element) }
        ?: fail(element, "${if (element is IrExpression) "expression" else "statement"} ${element::class.simpleName}")
      return reader.readAny(element, context)
    }
  }
}

/** An IR element a model cannot express. */
private class Rejected<E : IrElement>(irClass: Class<E>, private val what: String) : ElementReader<E>(irClass) {
  override fun read(element: E, context: ReadContext): TExpr = fail(element, what)
}
