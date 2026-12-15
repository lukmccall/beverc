package beverc.ir.materialize

import beverc.internal.toVariance
import beverc.ir.BevercTemplateException
import beverc.ir.IrSignatures
import beverc.ir.SymbolCache
import beverc.ir.materialize.ExprMaterializer.Companion.materializerOf
import beverc.model.*
import beverc.plugin.findClassByName
import org.jetbrains.kotlin.backend.common.extensions.DeclarationFinder
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrReturnTargetSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.types.impl.IrStarProjectionImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.constructedClass
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * Materializes one template in a *scope*: the body of a function, of a constructor, or an expression / statements
 * placed anywhere inside a declaration (a function, a constructor, a field initializer...).
 *
 * [scopeFunction] is the function whose parameters, type parameters and receiver the template sees (null in a
 * field initializer); [scopeParent] is the parent of locals and lambdas the template creates.
 *
 * The materializer binds the template to the declaration it is applied to ([MaterializeEnvironment]). The body is
 * materialized in a root [MaterializeContext] that the materializer seeds with all it binds: the receiver, the
 * parameters, the splices and the return target. Each node of the body becomes IR through an [ExprMaterializer]
 * ([ExprMaterializer.materializerOf] maps them all).
 */
internal class IrTemplateMaterializer(
  context: IrPluginContext,
  private val scopeFunction: IrFunction?,
  private val instance: TemplateInstance,
  scopeParent: IrDeclarationParent = scopeFunction ?: error("a template needs a function or a declaration parent as scope"),
) {
  private val template = instance.template
  private val environment = MaterializeEnvironment(
    context, scopeFunction, scopeParent,
    "${if (template.isLambda) "template lambda" else "template '${template.name}'"} to '${instance.name}'",
  )
  private val builtIns = environment.builtIns
  private val factory = environment.factory
  private val function get() = environment.function
  private val ownerClass = environment.ownerClass
  private val regularParameters = environment.regularParameters
  private fun fail(message: String): Nothing = environment.fail(message)
  private fun type(t: TType): IrType = environment.type(t)
  private fun tidy(statements: List<IrStatement>): List<IrStatement> = environment.tidy(statements)

  private val isMember: Boolean = scopeFunction?.dispatchReceiverParameter != null

  /** `this` of the class in a constructor (constructors have no dispatch receiver parameter). */
  private val constructorThis: IrValueParameter? = (scopeFunction as? IrConstructor)?.constructedClass?.thisReceiver

  /** The value the template's receiver is bound to. */
  private val receiverParameter: IrValueParameter? = when {
    template.receiverType == null || template.isLambda -> null
    isMember -> scopeFunction?.dispatchReceiverParameter
    else -> scopeFunction?.parameters?.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
  }

  /** Template parameter index -> generated parameter (null for splices). */
  private val parameterMapping: List<IrValueParameter?> = if (template.isLambda) {
    // A leading `self: This` binds the dispatch receiver (in a constructor: the class's `this`); the other lambda
    // parameters bind to the remaining parameters (extension receiver included), aligned from the end, so they
    // work for any arity.
    val all = scopeFunction?.parameters.orEmpty()
    val dispatch = scopeFunction?.dispatchReceiverParameter ?: constructorThis
    val bound = template.parameters.withIndex().filter { !it.value.isSplice }
    val leadingThis = dispatch != null && bound.firstOrNull()?.value?.type == TType.This(isNullable = false)
    val aligned = if (leadingThis) bound.drop(1) else bound
    val targets = if (leadingThis) all.filter { it.kind != IrParameterKind.DispatchReceiver } else all
    val mapping = arrayOfNulls<IrValueParameter>(template.parameters.size)
    if (leadingThis) mapping[bound.first().index] = dispatch
    aligned.forEachIndexed { i, (templateIndex, _) -> mapping[templateIndex] = targets.getOrNull(targets.size - aligned.size + i) }
    mapping.toList()
  } else {
    var next = 0
    template.parameters.map { if (it.isSplice) null else regularParameters.getOrNull(next++) }
  }

  /**
   * The context of the body: a scope that binds the template's receiver and parameters to the ones of the scope
   * function, and its splice parameters to their bound values.
   */
  private val root = MaterializeContext.root(environment, scopeParent).also { root ->
    receiverParameter?.let { root.declare(TValueRef.Receiver, it) }
    template.parameters.forEachIndexed { index, parameter ->
      if (parameter.isSplice) {
        root.declareSplice(parameter.symbol, parameter.type, instance.splices[parameter.name])
      } else {
        parameterMapping[index]?.let { root.declare(parameter.symbol, it) }
      }
    }
  }

  // ------------------------------------------------------------------------------------------------ entry points

  /** The body as an expression: its statements followed by the value it returns (no other `return`). */
  fun materializeExpression(): IrExpression {
    if (template.isLambda) validateLambdaParameters()
    var (statements, value) = bodyAndValue()
    // A `Unit` lambda ends with its last statement (`{ -> x.set(y) }`): that statement is the value.
    if (value == null && statements.lastOrNull() is IrExpression) {
      value = statements.last() as IrExpression
      statements = statements.dropLast(1)
    }
    val result = value ?: fail("an expression template must end with a value")
    return if (statements.isEmpty()) result else IrBlockImpl(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, result.type, null, statements + result)
  }

  /** The body as statements (a trailing `Unit` value is dropped). */
  fun materializeStatements(): List<IrStatement> {
    if (template.isLambda) validateLambdaParameters()
    val (statements, value) = bodyAndValue()
    return tidy(statements + listOfNotNull(value))
  }

  /** `super()` to the superclass's no-argument constructor, the instance initializers, then the template's statements. */
  fun materializeConstructorBody(constructor: IrConstructor) {
    val constructedClass = constructor.constructedClass
    val superClass = constructedClass.superTypes.mapNotNull { it.classOrNull?.owner }.firstOrNull { it.kind == ClassKind.CLASS }
      ?: builtIns.anyClass.owner
    val superConstructor = superClass.declarations.filterIsInstance<IrConstructor>()
      .firstOrNull { c -> c.parameters.none { it.kind == IrParameterKind.Regular && it.defaultValue == null } }
      ?: fail("${superClass.name} has no constructor without arguments to delegate to")
    val prelude = listOf(
      IrDelegatingConstructorCallImpl(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, builtIns.unitType, superConstructor.symbol, 0),
      IrInstanceInitializerCallImpl(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, constructedClass.symbol, builtIns.unitType),
    )
    val statements = if (template.body == null) emptyList() else materializeStatements()
    constructor.body = factory.createBlockBody(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, prelude + statements)
  }

  /** Statements of the body, and the trailing returned value (an expression template's result), if any. */
  private fun bodyAndValue(): Pair<List<IrStatement>, IrExpression?> {
    val body = template.body ?: fail("template has no body")
    val statements = body.statements
    val last = statements.lastOrNull()
    val trailing = (last as? TExpr.Return)?.takeIf { it.target == TReturnTarget.Template }
    val materialized = tidy((if (trailing != null) statements.dropLast(1) else statements).map(root::statement))
    val value = trailing?.let { root.expr(it.value) }?.takeUnless { it is IrGetObjectValue && it.type.isUnit() }
    return materialized to value
  }

  private fun validateLambdaParameters() {
    template.parameters.forEachIndexed { index, parameter ->
      if (!parameter.isSplice && parameterMapping[index] == null) {
        fail("lambda parameter '${parameter.name}' has no matching parameter in the scope it is applied in")
      }
    }
  }

  fun materialize() {
    val function = function as? IrSimpleFunction ?: fail("only a function can get a body this way")
    validateShape()
    root.declareReturnTarget(TReturnTarget.Template, function.symbol)
    val body = template.body ?: fail("template has no body")
    function.body = factory.createBlockBody(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, tidy(body.statements.map(root::statement)))
    template.parameters.forEachIndexed { index, parameter ->
      val defaultValue = parameter.defaultValue ?: return@forEachIndexed
      val target = parameterMapping[index] ?: return@forEachIndexed
      target.defaultValue = factory.createExpressionBody(SYNTHETIC_OFFSET, SYNTHETIC_OFFSET, root.expr(defaultValue))
    }
  }

  private fun validateShape() {
    if (template.isLambda) return validateLambdaShape()
    if (regularParameters.size != template.regularParameters.size) {
      fail("expected ${template.regularParameters.size} parameters, but the generated function has ${regularParameters.size}")
    }
    if (function.typeParameters.size != template.typeParameters.size) {
      fail("expected ${template.typeParameters.size} type parameters, but the generated function has ${function.typeParameters.size}")
    }
    if (template.receiverType != null && receiverParameter == null) {
      fail("the template has a receiver, but the generated function has neither a dispatch nor an extension receiver")
    }
    val receiverType = template.receiverType
    if (ownerClass != null && isMember && receiverType is TType.Class) {
      val required = environment.classSymbol(receiverType.classId)
      if (!ownerClass.defaultType.isSubtypeOfClass(required)) {
        fail("is generated into ${ownerClass.name}, which is not a subtype of the template receiver ${receiverType.classId}")
      }
    }
  }

  private fun validateLambdaShape() {
    val bound = template.regularParameters
    if (bound.size > function.parameters.size) {
      fail("the lambda has ${bound.size} parameters, but '${function.name}' has only ${function.parameters.size} (receivers included)")
    }
    template.parameters.forEachIndexed { index, parameter ->
      if (parameter.isSplice) return@forEachIndexed
      val target = parameterMapping[index] ?: fail("lambda parameter '${parameter.name}' has no matching parameter in '${function.name}'")
      if (parameter.type is TType.This) {
        if (ownerClass == null || target.type.classOrNull != ownerClass.symbol) {
          fail("lambda parameter '${parameter.name}: This' is bound to '${target.name}: ${target.type.render()}'; `This` must bind to the dispatch receiver")
        }
      } else if (!environment.isAssignable(target.type, type(parameter.type))) {
        fail("lambda parameter '${parameter.name}: ${type(parameter.type).render()}' cannot be bound to '${target.name}: ${target.type.render()}'")
      }
    }
    val returnType = type(template.returnType)
    // A `Dynamic` result (e.g. of a by-name call) is checked where its precise type is known.
    if (template.returnType !is TType.Dynamic && !environment.isAssignable(returnType, function.returnType)) {
      fail("the lambda returns ${returnType.render()}, but '${function.name}' returns ${function.returnType.render()}")
    }
  }
}
