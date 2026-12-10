package beverc.ir.materialize

import beverc.model.TConstKind
import beverc.model.TDynamicOp
import beverc.model.TExpr
import beverc.model.TType
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.types.classifierOrFail
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.name.Name

private const val O = SYNTHETIC_OFFSET

/**
 * A local: `val` / `var`, a compiler temporary, a catch parameter; declared in the current scope. Not an expression,
 * see [MaterializeContext.statement].
 */
internal data object VariableMaterializer {
  fun materialize(t: TExpr.Variable, context: MaterializeContext): IrVariable {
    val initializer = t.initializer?.let(context::expr)
    // `val p = newInstance("a.Point")`: a `Dynamic` val takes the precise type of its initializer, so later
    // dynamic accesses (`p.getMember<Int>("x")`) can be resolved against the actual class.
    val variableType =
      if (t.type is TType.Dynamic && !t.isVar && initializer != null) initializer.type else context.type(t.type)
    // `val x = temporary(...)`: named like the temporaries of the IR builder (`tmp_0`, `tmp_1`, ...).
    val name = if (t.origin == TExpr.Variable.TEMPORARY_ORIGIN) context.site.nextTemporaryName() else t.name
    val variable = buildVariable(
      context.parent, O, O, context.site.declarationOrigin(t.origin), Name.guessByFirstCharacter(name), variableType,
      isVar = t.isVar,
    )
    variable.initializer = initializer
    context.declare(t.symbol, variable)
    return variable
  }
}

internal data object ConstMaterializer : ExprMaterializer<TExpr.Const>(TExpr.Const::class.java) {
  override fun materialize(node: TExpr.Const, context: MaterializeContext): IrExpression {
    val type = context.type(node.type)
    val v = node.value
    return when (node.kind) {
      TConstKind.NULL -> IrConstImpl.constNull(O, O, type)
      TConstKind.BOOLEAN -> IrConstImpl.boolean(O, O, type, v!!.toBooleanStrict())
      TConstKind.CHAR -> IrConstImpl.char(O, O, type, v!!.toInt().toChar())
      TConstKind.BYTE -> IrConstImpl.byte(O, O, type, v!!.toByte())
      TConstKind.SHORT -> IrConstImpl.short(O, O, type, v!!.toShort())
      TConstKind.INT -> IrConstImpl.int(O, O, type, v!!.toInt())
      TConstKind.LONG -> IrConstImpl.long(O, O, type, v!!.toLong())
      TConstKind.FLOAT -> IrConstImpl.float(O, O, type, Float.fromBits(v!!.toInt()))
      TConstKind.DOUBLE -> IrConstImpl.double(O, O, type, Double.fromBits(v!!.toLong()))
      TConstKind.STRING -> IrConstImpl.string(O, O, type, v!!)
    }
  }
}

internal data object GetValueMaterializer : ExprMaterializer<TExpr.GetValue>(TExpr.GetValue::class.java) {
  override fun materialize(node: TExpr.GetValue, context: MaterializeContext) = context.getValue(node.ref)
}

internal data object SetValueMaterializer : ExprMaterializer<TExpr.SetValue>(TExpr.SetValue::class.java) {
  override fun materialize(node: TExpr.SetValue, context: MaterializeContext): IrExpression = IrSetValueImpl(
    O, O, context.builtIns.unitType, context.value(node.ref).symbol, context.expr(node.value),
    context.origin(node.origin),
  )
}

internal data object GetObjectMaterializer : ExprMaterializer<TExpr.GetObject>(TExpr.GetObject::class.java) {
  override fun materialize(node: TExpr.GetObject, context: MaterializeContext): IrExpression =
    IrGetObjectValueImpl(O, O, context.type(node.type), context.site.classSymbol(node.classId))
}

internal data object GetEnumEntryMaterializer : ExprMaterializer<TExpr.GetEnumEntry>(TExpr.GetEnumEntry::class.java) {
  override fun materialize(node: TExpr.GetEnumEntry, context: MaterializeContext): IrExpression {
    val entry = context.site.classSymbol(node.classId).owner.declarations.filterIsInstance<IrEnumEntry>()
      .firstOrNull { it.name.asString() == node.entryName }
      ?: context.fail("enum entry ${node.classId}.${node.entryName} not found")
    return IrGetEnumValueImpl(O, O, context.type(node.type), entry.symbol)
  }
}

/** A field by name; a property's name stands for its backing field. */
internal data object GetFieldMaterializer : ExprMaterializer<TExpr.GetField>(TExpr.GetField::class.java) {
  override fun materialize(node: TExpr.GetField, context: MaterializeContext): IrExpression {
    val declarations = context.site.classSymbol(node.classId).owner.declarations
    val field = declarations.filterIsInstance<IrField>().firstOrNull { it.name.asString() == node.fieldName }
      ?: declarations.filterIsInstance<IrProperty>().firstOrNull { it.name.asString() == node.fieldName }?.backingField
      ?: context.fail("field ${node.classId}.${node.fieldName} not found")
    return IrGetFieldImpl(O, O, field.symbol, context.type(node.type), node.receiver?.let(context::expr))
  }
}

internal data object ClassReferenceMaterializer :
  ExprMaterializer<TExpr.ClassReference>(TExpr.ClassReference::class.java) {
  override fun materialize(node: TExpr.ClassReference, context: MaterializeContext): IrExpression {
    val classType = context.type(node.classType)
    return IrClassReferenceImpl(O, O, context.type(node.type), classType.classifierOrFail, classType)
  }
}

internal data object GetClassMaterializer : ExprMaterializer<TExpr.GetClass>(TExpr.GetClass::class.java) {
  override fun materialize(node: TExpr.GetClass, context: MaterializeContext): IrExpression =
    IrGetClassImpl(O, O, context.type(node.type), context.expr(node.argument))
}

internal data object StringConcatMaterializer : ExprMaterializer<TExpr.StringConcat>(TExpr.StringConcat::class.java) {
  override fun materialize(node: TExpr.StringConcat, context: MaterializeContext): IrExpression =
    IrStringConcatenationImpl(O, O, context.type(node.type), node.arguments.map(context::expr))
}

/**
 * `x as T`, `x is T`, ... Templates written against `Any?` / `Dynamic` need casts that are upcasts once the real
 * types are known (`p.value as NativeObject?` for a `Peer?`): those are dropped.
 */
internal data object TypeOperatorMaterializer : ExprMaterializer<TExpr.TypeOperator>(TExpr.TypeOperator::class.java) {
  private val UPCASTABLE_OPERATORS = setOf(IrTypeOperator.CAST, IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.SAFE_CAST)

  override fun materialize(node: TExpr.TypeOperator, context: MaterializeContext): IrExpression {
    val operator = IrTypeOperator.valueOf(node.operator)
    val operand = context.type(node.typeOperand)
    val argument = context.expr(node.argument)
    return if (operator in UPCASTABLE_OPERATORS && context.site.isStaticUpcast(argument.type, operand)) argument
    else IrTypeOperatorCallImpl(O, O, context.type(node.type), operator, operand, argument)
  }
}

/** The arguments of a vararg parameter; `*list.spread()` inserts the spliced expressions as elements. */
internal data object VarargMaterializer : ExprMaterializer<TExpr.Vararg>(TExpr.Vararg::class.java) {
  override fun materialize(node: TExpr.Vararg, context: MaterializeContext): IrExpression = IrVarargImpl(
    O, O, context.type(node.type), context.type(node.elementType),
    node.elements.flatMap {
      when {
        it is TExpr.Spread && (it.expression as? TExpr.Dynamic)?.op == TDynamicOp.LIST_SPREAD ->
          expandArguments(listOf(it), context)
        it is TExpr.Spread -> listOf(IrSpreadElementImpl(O, O, context.expr(it.expression)))
        else -> listOf(context.expr(it))
      }
    },
  )
}
