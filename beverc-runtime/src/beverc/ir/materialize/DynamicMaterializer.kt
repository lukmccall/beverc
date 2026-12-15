package beverc.ir.materialize

import beverc.model.ClassNames
import beverc.ir.IrExprListRef
import beverc.ir.IrExprRef
import beverc.ir.IrFieldRef
import beverc.ir.IrFunctionRef
import beverc.ir.IrTypeRef
import beverc.model.TDynamicOp
import beverc.model.TExpr
import beverc.model.TType
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.impl.*
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.SYNTHETIC_OFFSET
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

private const val O = SYNTHETIC_OFFSET

/**
 * A by-name access (`getMember`, `callFunction`, `newInstance`, mirror members, ...): the member, function or class
 * is looked up by name in the target compilation and the call is resolved like Kotlin does ([resolve]). The handle
 * operations (`ref.get()`, `field.get()`, `fn.call(...)`, ...) use the spliced declaration directly.
 */
internal data object DynamicMaterializer : ExprMaterializer<TExpr.Dynamic>(TExpr.Dynamic::class.java) {
  private val JVM_FIELD = FqName("kotlin.jvm.JvmField")

  override fun materialize(node: TExpr.Dynamic, context: MaterializeContext): IrExpression = with(context) {
    if (node.op == TDynamicOp.CALL_REF) return callRef(node)
    spliceOperation(node)?.let { return it }
    val name = constantString(node.name)
    val receiver = node.receiver?.let(::expr)
    val extensionReceiver = node.extensionReceiver?.let(::expr)
    val positional = positionalArguments(node)
    val named = namedArguments(node)
    val expected = expectedResultType(node)

    fun args(dispatch: IrExpression?, extension: IrExpression?) = CallArguments(
      dispatch, extension, positional, named, node.typeArguments.map(::type) + explicitTypeArguments(node.arguments),
      expected,
    )

    val result: IrExpression = when (node.op) {
      TDynamicOp.GET_MEMBER, TDynamicOp.SET_MEMBER -> {
        val owner = environment.receiverClass(receiver!!, name)
        val properties = owner.declarations.filterIsInstance<IrProperty>().filter { it.name.asString() == name }
        if (properties.isEmpty()) {
          fail("class ${owner.kotlinFqNameOrUnknown()} has no property '$name' (properties: ${owner.declarations.filterIsInstance<IrProperty>().map { it.name }})")
        }
        val isSet = node.op == TDynamicOp.SET_MEMBER
        val accessors = properties.mapNotNull { if (isSet) it.setter else it.getter }
        // A `@JvmField` has no accessors on the JVM: access the field, as Kotlin does.
        val jvmField = properties.singleOrNull()?.let { (it.resolveFakeOverride() ?: it).backingField }
          ?.takeIf { it.hasAnnotation(JVM_FIELD) && extensionReceiver == null }
        if (jvmField != null) {
          val property = properties.single()
          environment.checkAccessible(property, owner, "property '$name'")
          if (isSet) {
            // What the setter's parameter would check: a writable property, and a value of its type.
            if (!property.isVar) fail("property '$name' of ${owner.kotlinFqNameOrUnknown()} is not a `var`")
            val value = positional.single()
            if (!environment.isAssignable(value.type, jvmField.type)) {
              fail("property '$name' of ${owner.kotlinFqNameOrUnknown()} has type ${jvmField.type.render()}, but the template assigns ${value.type.render()}")
            }
            IrSetFieldImpl(O, O, jvmField.symbol, receiver, value, builtIns.unitType)
          } else {
            IrGetFieldImpl(O, O, jvmField.symbol, jvmField.type, receiver)
          }
        } else if (accessors.isEmpty()) {
          val property = properties.first()
          val field = property.backingField
          if (isSet || field == null) fail("property '$name' of ${owner.kotlinFqNameOrUnknown()} is not ${if (isSet) "a `var`" else "readable"}")
          environment.checkAccessible(property, owner, "property '$name'")
          IrGetFieldImpl(O, O, field.symbol, field.type, receiver)
        } else {
          // A setter's value is its (single) regular argument.
          build(environment.resolve("${owner.name}.$name", accessors, args(receiver, extensionReceiver)))
        }
      }
      TDynamicOp.CALL_MEMBER -> {
        val owner = environment.receiverClass(receiver!!, name)
        val candidates = owner.declarations.filterIsInstance<IrSimpleFunction>().filter { it.name.asString() == name }
        build(environment.resolve("${owner.name}.$name", candidates, args(receiver, extensionReceiver)))
      }
      TDynamicOp.CALL_FUNCTION -> {
        val candidates = (staticCallableIds(name).flatMap { environment.finder.findFunctions(it) }.map { it.owner } +
            irOnlyStatics(name)).distinct()
        // For top-level extensions, the template receiver is the extension receiver.
        build(environment.resolve(name, candidates, args(null, receiver)))
      }
      TDynamicOp.GET_PROPERTY -> {
        val getters = staticCallableIds(name)
          .flatMap { environment.finder.findProperties(it) }
          .mapNotNull { it.owner.getter }
        build(environment.resolve(name, getters, args(null, receiver)))
      }
      TDynamicOp.NEW_INSTANCE -> {
        val irClass = environment.namedClass(name).owner
        build(environment.resolve(name, irClass.declarations.filterIsInstance<IrConstructor>(), args(null, null)))
      }
      TDynamicOp.GET_OBJECT -> {
        val irClass = environment.namedClass(name).owner
        if (irClass.kind != ClassKind.OBJECT) fail("'$name' is not an object")
        IrGetObjectValueImpl(O, O, irClass.defaultType, irClass.symbol)
      }
      TDynamicOp.IS_INSTANCE -> IrTypeOperatorCallImpl(
        O, O, builtIns.booleanType, IrTypeOperator.INSTANCEOF,
        environment.namedClass(name).starProjectedType, receiver!!,
      )
      TDynamicOp.CAST -> {
        val classType = environment.namedClass(name).starProjectedType
        IrTypeOperatorCallImpl(O, O, classType, IrTypeOperator.CAST, classType, receiver!!)
      }
      TDynamicOp.CALL_REF, TDynamicOp.REF_GET, TDynamicOp.REF_SET, TDynamicOp.LIST_SPREAD, TDynamicOp.LIST_RUN,
      TDynamicOp.TYPE_JAVA_CLASS, TDynamicOp.COERCE, TDynamicOp.FIELD_GET, TDynamicOp.FIELD_SET,
        -> error("handled before resolution")
    }
    // The template was type-checked against the type it expects (`getMember<Int>`): enforce it.
    if (node.type !is TType.Dynamic && node.op != TDynamicOp.SET_MEMBER && !environment.isAssignable(result.type, type(node.type))) {
      fail("'$name' has type ${result.type.render()}, but the template expects ${type(node.type).render()}")
    }
    return result
  }

  /** `ref.call(args)` / `receiver.callMember(ref, args)`: the function is the spliced FunctionRef. */
  private fun MaterializeContext.callRef(node: TExpr.Dynamic): IrExpression {
    val target = spliceOf<IrFunctionRef>(node.name, "FunctionRef").function
    val receiver = node.receiver?.let(::expr)
    val positional = positionalArguments(node)
    val named = namedArguments(node)
    val expected = expectedResultType(node)
    val hasDispatch = target.dispatchReceiverParameter != null
    val arguments = CallArguments(
      dispatch = if (hasDispatch) receiver else null,
      extension = if (hasDispatch) node.extensionReceiver?.let(::expr) else receiver,
      positional = positional, named = named, explicitTypeArguments = explicitTypeArguments(node.arguments),
      expectedType = expected,
    )
    val result = build(environment.resolve(target.name.asString(), listOf(target), arguments))
    if (node.type !is TType.Dynamic && !environment.isAssignable(result.type, type(node.type))) {
      fail("'${target.name}' returns ${result.type.render()}, but the template expects ${type(node.type).render()}")
    }
    return result
  }

  /** Splice operations that need no name resolution. */
  private fun MaterializeContext.spliceOperation(node: TExpr.Dynamic): IrExpression? = when (node.op) {
    TDynamicOp.REF_GET -> refValue(spliceOf(node.name, "ExprRef"))
    TDynamicOp.REF_SET -> {
      val ref = spliceOf<IrExprRef>(node.name, "ExprRef")
      val value = ref.value ?: fail("only an ExprRef to a variable or a parameter can be assigned")
      IrSetValueImpl(O, O, builtIns.unitType, value.symbol, expr(node.arguments.single()), null)
    }
    TDynamicOp.LIST_RUN -> IrBlockImpl(
      O, O, builtIns.unitType, null,
      spliceOf<IrExprListRef>(node.name, "ExprListRef").expressions.map { inserted(it, emptyMap()) },
    )
    TDynamicOp.LIST_SPREAD -> fail("ExprListRef.spread() can only be used as `*list.spread()` in arguments")
    TDynamicOp.TYPE_JAVA_CLASS -> javaClassOf(spliceOf<IrTypeRef>(node.name, "TypeRef").type)
    TDynamicOp.COERCE -> {
      val target = spliceOf<IrTypeRef>(node.name, "TypeRef").type
      val value = expr(node.receiver!!)
      if (value.type.classOrNull == target.classOrNull && value.type.isMarkedNullable() == target.isMarkedNullable()) value
      else IrTypeOperatorCallImpl(O, O, target, IrTypeOperator.CAST, target, value)
    }
    TDynamicOp.FIELD_GET -> {
      val field = spliceOf<IrFieldRef>(node.name, "FieldRef").field
      IrGetFieldImpl(O, O, field.symbol, field.type, node.receiver?.let(::expr))
    }
    TDynamicOp.FIELD_SET -> {
      val field = spliceOf<IrFieldRef>(node.name, "FieldRef").field
      IrSetFieldImpl(O, O, field.symbol, node.receiver?.let(::expr), expr(node.arguments.single()), builtIns.unitType)
    }
    else -> null
  }

  private fun MaterializeContext.refValue(ref: IrExprRef): IrExpression =
    ref.value?.let { IrGetValueImpl(O, O, it.type, it.symbol) } ?: inserted(ref.expression!!, ref.remap)

  /**
   * `T::class.java`. A type mentioning type parameters is star-projected (a class literal cannot name them); a
   * concrete one keeps its arguments, which decide the JVM class (`Array<String>` is `[Ljava/lang/String;`).
   */
  private fun MaterializeContext.javaClassOf(type: IrType): IrExpression {
    val symbol = type.classOrNull ?: fail("cannot take a class literal of ${type.render()}")
    val literalType = if (type.mentionsTypeParameter()) symbol.starProjectedType else type
    val reference = IrClassReferenceImpl(O, O, builtIns.kClassClass.typeWith(literalType), symbol, literalType)
    val getter = environment.finder.findProperties(CallableId(FqName("kotlin.jvm"), Name.identifier("java")))
      .mapNotNull { it.owner.getter }
      .firstOrNull { getter -> getter.parameters.any { it.kind == IrParameterKind.ExtensionReceiver && it.type.classOrNull == builtIns.kClassClass } }
      ?: fail("kotlin.jvm.java is not available")
    return IrCallImpl(O, O, getter.returnType.substitute(mapOf(getter.typeParameters.single().symbol to literalType)), getter.symbol, 1).apply {
      typeArguments[0] = literalType
      arguments[0] = reference
    }
  }

  private fun IrType.mentionsTypeParameter(): Boolean {
    if (classifierOrNull is IrTypeParameterSymbol) return true
    return (this as? IrSimpleType)?.arguments?.any { (it as? IrTypeProjection)?.type?.mentionsTypeParameter() == true } == true
  }

  private fun MaterializeContext.positionalArguments(node: TExpr.Dynamic): List<IrExpression> =
    expandArguments(node.arguments.filter { it !is TExpr.NamedArgument && it !is TExpr.TypeArguments }, this)

  private fun MaterializeContext.namedArguments(node: TExpr.Dynamic): List<Pair<String, IrExpression>> =
    node.arguments.filterIsInstance<TExpr.NamedArgument>().map { constantString(it.name) to expr(it.value) }

  private fun MaterializeContext.explicitTypeArguments(arguments: List<TExpr>): List<IrType> =
    arguments.filterIsInstance<TExpr.TypeArguments>().flatMap { it.types }.map { spliceOf<IrTypeRef>(it, "TypeRef").type }

  /** The result type the template expects; it helps inferring type arguments, unless it carries no information. */
  private fun MaterializeContext.expectedResultType(node: TExpr.Dynamic): IrType? =
    if (node.type is TType.Dynamic) null else type(node.type).takeUnless { it.isAny() || it.isNullableAny() }

  /**
   * Static functions of a class of this compilation that exist only in IR (added by an IR extension, e.g. the
   * plugin's own helpers): the frontend-based finder can't see them, but the class's IR declarations can.
   */
  private fun MaterializeContext.irOnlyStatics(fqName: String): List<IrSimpleFunction> {
    val container = fqName.substringBeforeLast('.', missingDelimiterValue = "").ifEmpty { return emptyList() }
    val callable = fqName.substringAfterLast('.')
    val irClass = environment.findNamedClass(container)?.owner ?: return emptyList()
    return irClass.declarations.filterIsInstance<IrSimpleFunction>()
      .filter { it.name.asString() == callable && it.dispatchReceiverParameter == null }
  }

  /** `a.b.C.f` may be a top-level function `f` in package `a.b.C` or a static member of class `a.b.C`. */
  private fun staticCallableIds(fqName: String): List<CallableId> {
    val container = fqName.substringBeforeLast('.', missingDelimiterValue = "")
    val callable = Name.identifier(fqName.substringAfterLast('.'))
    return listOf(CallableId(FqName(container), callable)) +
        if (container.isEmpty()) emptyList()
        else ClassNames.classIdCandidates(container).map { CallableId(ClassId.fromString(it), callable) }
  }

  private fun IrDeclarationParent.kotlinFqNameOrUnknown(): String =
    runCatching { kotlinFqName.asString() }.getOrDefault("<unknown>")
}

/** Expands spliced lists (`*list.spread()`) and `mapParameters { }` in an argument list. */
internal fun expandArguments(arguments: List<TExpr>, context: MaterializeContext): List<IrExpression> =
  arguments.flatMap {
    when {
      it is TExpr.MapParameters -> mapParameters(it, context)
      it is TExpr.Dynamic && it.op == TDynamicOp.LIST_SPREAD ->
        context.spliceOf<IrExprListRef>(it.name, "ExprListRef").expressions.map { e -> context.inserted(e, emptyMap()) }
      it is TExpr.Spread && (it.expression as? TExpr.Dynamic)?.op == TDynamicOp.LIST_SPREAD ->
        expandArguments(listOf(it.expression), context)
      else -> listOf(context.expr(it))
    }
  }
