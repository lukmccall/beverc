package beverc.ir.materialize

import beverc.model.TExpr
import beverc.model.TParameterInfo
import beverc.model.TTargetInfo
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

private const val O = SYNTHETIC_OFFSET

/**
 * Unrolls `receiver.forEachProperty { name, value -> body }` once per (accessible) property. Each copy of the body is
 * a scope that declares `name` and `value`.
 */
internal data object ForEachPropertyMaterializer :
  ExprMaterializer<TExpr.ForEachProperty>(TExpr.ForEachProperty::class.java) {
  override fun materialize(node: TExpr.ForEachProperty, context: MaterializeContext): IrExpression {
    val environment = context.environment
    val builtIns = context.builtIns
    val receiver = context.expr(node.receiver)
    val receiverVariable = buildVariable(
      context.parent, O, O, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, Name.identifier("tmp_forEachProperty"),
      receiver.type,
    ).apply { initializer = receiver }
    val owner = environment.receiverClass(receiver, "forEachProperty")
    val properties = owner.declarations.filterIsInstance<IrProperty>().filter { property ->
      val getter = property.getter
      getter != null && getter.parameters.none { it.kind == IrParameterKind.ExtensionReceiver } &&
        environment.isAccessible(property, owner)
    }
    val statements = mutableListOf<IrStatement>(receiverVariable)
    for (property in properties) {
      val getter = property.getter!!
      val read = build(
        environment.resolve(
          "${owner.name}.${property.name}", listOf(getter),
          CallArguments(IrGetValueImpl(O, O, receiverVariable.symbol), null, emptyList(), emptyList(), emptyList(), null),
        )
      )
      val nameVariable = buildVariable(
        context.parent, O, O, IrDeclarationOrigin.DEFINED, Name.identifier(node.name.name), builtIns.stringType,
      ).apply { initializer = IrConstImpl.string(O, O, builtIns.stringType, property.name.asString()) }
      val valueVariable = buildVariable(
        context.parent, O, O, IrDeclarationOrigin.DEFINED, Name.identifier(node.value.name), read.type,
      ).apply { initializer = read }
      val scope = context.nested()
      scope.declare(node.name, nameVariable)
      scope.declare(node.value, valueVariable)
      statements += IrBlockImpl(
        O, O, builtIns.unitType, null, listOf(nameVariable, valueVariable) + node.body.map(scope::statement),
      )
    }
    return IrBlockImpl(O, O, builtIns.unitType, null, statements)
  }
}

/** Unrolls `forEachParameter { p -> body }` once per regular parameter of the target function. */
internal data object ForEachParameterMaterializer :
  ExprMaterializer<TExpr.ForEachParameter>(TExpr.ForEachParameter::class.java) {
  override fun materialize(node: TExpr.ForEachParameter, context: MaterializeContext): IrExpression {
    val unit = context.builtIns.unitType
    val blocks = context.forEachTargetParameter(node.parameter) { scope ->
      IrBlockImpl(O, O, unit, null, node.body.map(scope::statement))
    }
    return IrBlockImpl(O, O, unit, null, blocks)
  }
}

/** `mapParameters { p -> value }`: one argument per regular parameter of the target function. */
internal fun mapParameters(node: TExpr.MapParameters, context: MaterializeContext): List<IrExpression> =
  context.forEachTargetParameter(node.parameter) { scope ->
    val statements = node.statements.map(scope::statement)
    val result = scope.expr(node.result)
    if (statements.isEmpty()) result else IrBlockImpl(O, O, result.type, null, statements + result)
  }

/** `p.name`, `p.value`, ... of the parameter `p` stands for in the current unrolled block. */
internal data object ParameterInfoMaterializer :
  ExprMaterializer<TExpr.ParameterInfo>(TExpr.ParameterInfo::class.java) {
  override fun materialize(node: TExpr.ParameterInfo, context: MaterializeContext): IrExpression {
    val builtIns = context.builtIns
    val (index, parameter) = context.targetParameter(node.parameter)
    return when (node.op) {
      TParameterInfo.NAME -> IrConstImpl.string(O, O, builtIns.stringType, parameter.name.asString())
      TParameterInfo.INDEX -> IrConstImpl.int(O, O, builtIns.intType, index)
      TParameterInfo.VALUE -> IrGetValueImpl(O, O, parameter.type, parameter.symbol)
      TParameterInfo.HAS_ANNOTATION -> IrConstImpl.boolean(
        O, O, builtIns.booleanType, parameter.hasAnnotation(FqName(context.constantString(node.argument!!))),
      )
      TParameterInfo.IS_SUBTYPE_OF -> {
        val expected = context.environment.namedClass(context.constantString(node.argument!!))
        val actual = parameter.type.classOrNull
        IrConstImpl.boolean(O, O, builtIns.booleanType, actual == expected || parameter.type.isSubtypeOfClass(expected))
      }
    }
  }
}

/** `targetFunction.name`, ...: facts about the function the template is applied to. */
internal data object TargetInfoMaterializer : ExprMaterializer<TExpr.TargetInfo>(TExpr.TargetInfo::class.java) {
  override fun materialize(node: TExpr.TargetInfo, context: MaterializeContext): IrExpression {
    val builtIns = context.builtIns
    val function = context.environment.function
    return when (node.op) {
      TTargetInfo.NAME -> IrConstImpl.string(O, O, builtIns.stringType, function.name.asString())
      TTargetInfo.PARAMETER_COUNT -> IrConstImpl.int(O, O, builtIns.intType, context.environment.regularParameters.size)
      TTargetInfo.HAS_ANNOTATION -> IrConstImpl.boolean(
        O, O, builtIns.booleanType, function.hasAnnotation(FqName(context.constantString(node.argument!!))),
      )
    }
  }
}
