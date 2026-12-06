package beverc.compiler.handlers

import beverc.model.ClassShape
import beverc.model.FunctionTemplate
import beverc.model.MemberShape
import beverc.model.TAccessor
import beverc.model.TCallee
import beverc.model.TClassKind
import beverc.model.TConstKind
import beverc.model.TExpr
import beverc.model.TModality
import beverc.model.TParameter
import beverc.model.TParameterInfo
import beverc.model.TTargetInfo
import beverc.model.TType
import beverc.model.TTypeArgument
import beverc.model.TTypeParameter
import beverc.model.TValueRef
import beverc.model.TVariance
import beverc.model.TVisibility

/**
 * Renders captured models as Kotlin-like source, in the style of the IR `dumpKotlinLike` dumps: a template as the
 * function (or `template { }` lambda) it was captured from, a shape as the class it describes.
 *
 * It is a reading aid, not a round trip: callable signatures are left out, implicit casts and coercions are hidden,
 * and the lowered forms of `for`, `?:`, `?.`, `&&`, `||`, `!=` and `x++` are folded back into source syntax.
 * Late-bound access (`beverc.Dynamic`, mirrors, splice handles) is shown as calls named after the operation, e.g.
 * `self.callMember("describe", arg("suffix", "?"))`; a splice parameter is marked `@Splice`.
 */
object KotlinLikeModelRenderer {
  /** The `beverc.internal` functions the plugin lowers `template(...)` and `shape(...)` to. */
  val INTRINSICS: Set<String> = setOf("decodeFunctionTemplate", "decodeLambdaTemplate", "decodeClassShape")

  /**
   * The model a `beverc.internal.<intrinsic>(parts)` call carries (the lowered `template(...)` or `shape(...)`),
   * decoded from its joined [encoded] parts and rendered.
   */
  fun renderIntrinsic(intrinsic: String, encoded: String): String = when (intrinsic) {
    "decodeFunctionTemplate", "decodeLambdaTemplate" -> render(FunctionTemplate.decode(encoded))
    "decodeClassShape" -> render(ClassShape.decode(encoded))
    else -> error("Unknown beverc intrinsic: $intrinsic")
  }

  fun render(template: FunctionTemplate): String = TemplateRenderer(template).render()

  fun render(shape: ClassShape): String = buildString {
    val types = TypeRenderer(shape.typeParameters)
    append(visibility(shape.visibility))
    append(
      when (shape.kind) {
        TClassKind.CLASS -> if (shape.isOpen) "open class " else "class "
        TClassKind.INTERFACE -> "interface "
        TClassKind.OBJECT -> "object "
      },
    )
    append(shape.name)
    append(types.typeParameters(shape.typeParameters))
    if (shape.supertypes.isNotEmpty()) append(shape.supertypes.joinToString(", ", prefix = " : ") { types.type(it) })
    if (shape.constructors.isEmpty() && shape.members.isEmpty()) {
      append(" {}")
      return@buildString
    }
    appendLine(" {")
    for (constructor in shape.constructors) {
      val parameters = constructor.parameters.joinToString(", ") { types.parameter(it, defaultValue = null) }
      val primary = if (constructor.isPrimary) " /* primary */" else ""
      appendLine("  ${visibility(constructor.visibility)}constructor($parameters)$primary")
    }
    for (member in shape.members) {
      val modality = if (shape.kind == TClassKind.INTERFACE && member.modality == TModality.ABSTRACT) "" else
        modality(member.modality)
      append("  ${visibility(member.visibility)}$modality")
      if (member.isOverride) append("override ")
      when (member) {
        is MemberShape.Property -> {
          append(if (member.isVar) "var " else "val ").append(member.name).append(": ").append(types.type(member.type))
        }
        is MemberShape.Function -> {
          if (member.isOperator) append("operator ")
          if (member.isInfix) append("infix ")
          if (member.isExternal) append("external ")
          append("fun ")
          member.receiverType?.let { append(types.type(it)).append('.') }
          append(member.name)
          append(member.parameters.joinToString(", ", "(", ")") { types.parameter(it, defaultValue = null) })
          append(types.returnType(member.returnType))
        }
      }
      appendLine()
    }
    append("}")
  }

  internal fun visibility(visibility: TVisibility): String =
    if (visibility == TVisibility.PUBLIC) "" else visibility.name.lowercase() + " "

  private fun modality(modality: TModality): String =
    if (modality == TModality.FINAL) "" else modality.name.lowercase() + " "
}

private class TypeRenderer(private val typeParameters: List<TTypeParameter>) {
  fun type(type: TType): String {
    val nullable = if (type.isNullable) "?" else ""
    return when (type) {
      is TType.Class -> {
        val functionArity = FUNCTION_TYPE.matchEntire(type.classId)?.groupValues?.get(1)?.toInt()
        if (functionArity != null && type.arguments.size == functionArity + 1) {
          val arguments = type.arguments.map(::argument)
          val function = arguments.dropLast(1).joinToString(", ", "(", ")") + " -> " + arguments.last()
          if (type.isNullable) "($function)?" else function
        } else {
          shortName(type.classId) + arguments(type.arguments) + nullable
        }
      }
      // Resolved by name in the target compilation: shown fully qualified.
      is TType.Named -> type.fqName + arguments(type.arguments) + nullable
      is TType.TypeParameter -> (typeParameters.getOrNull(type.index)?.name ?: "T${type.index}") + nullable
      is TType.This -> "This$nullable"
      is TType.Dynamic -> "Dynamic$nullable"
    }
  }

  fun returnType(type: TType): String = if (type == UNIT) "" else ": ${type(type)}"

  fun typeParameters(parameters: List<TTypeParameter>): String {
    if (parameters.isEmpty()) return ""
    return parameters.joinToString(", ", "<", ">") { parameter ->
      val variance = if (parameter.variance == TVariance.INVARIANT) "" else parameter.variance.name.lowercase() + " "
      val reified = if (parameter.isReified) "reified " else ""
      val bounds = parameter.bounds.filter { it != ANY_NULLABLE }
      val bound = if (bounds.isEmpty()) "" else bounds.joinToString(" & ", prefix = " : ") { type(it) }
      "$variance$reified${parameter.name}$bound"
    }
  }

  fun parameter(parameter: TParameter, defaultValue: String?): String = buildString {
    if (parameter.isSplice) append("@Splice ")
    if (parameter.isCrossinline) append("crossinline ")
    if (parameter.isNoinline) append("noinline ")
    if (parameter.varargElementType != null) append("vararg ")
    append(parameter.name).append(": ").append(type(parameter.varargElementType ?: parameter.type))
    if (defaultValue != null) append(" = ").append(defaultValue)
  }

  private fun arguments(arguments: List<TTypeArgument>): String =
    if (arguments.isEmpty()) "" else arguments.joinToString(", ", "<", ">", transform = ::argument)

  private fun argument(argument: TTypeArgument): String = when (argument) {
    is TTypeArgument.Star -> "*"
    is TTypeArgument.Projection -> when (argument.variance) {
      TVariance.INVARIANT -> type(argument.type)
      else -> argument.variance.name.lowercase() + " " + type(argument.type)
    }
  }

  private companion object {
    val FUNCTION_TYPE = Regex("""kotlin/Function(\d+)""")
    val UNIT = TType.Class("kotlin/Unit", emptyList(), false)
    val ANY_NULLABLE = TType.Class("kotlin/Any", emptyList(), true)

    /** `kotlin/collections/List` -> `List`, `a/b/Outer.Inner` -> `Outer.Inner`. */
    fun shortName(classId: String): String = classId.substringAfterLast('/')
  }
}

private class TemplateRenderer(private val template: FunctionTemplate) {
  private val types = TypeRenderer(template.typeParameters)
  private val locals = HashMap<Int, String>()
  private val loopLabels = HashMap<Int, String>()

  /** Ids of the lambdas with a receiver, by the id of their receiver local: it renders as `this@name`. */
  private val receiverLocals = HashMap<Int, String>()

  /** How many lambdas with a receiver are around the expression being rendered. */
  private var receiverLambdaDepth = 0

  fun render(): String {
    val parameters = template.parameters.map { types.parameter(it, it.defaultValue?.let(::expr)) }
    val statements = template.body?.statements.orEmpty()
    if (template.isLambda) {
      val header = if (parameters.isEmpty()) "template {" else "template { ${parameters.joinToString(", ")} ->"
      return "$header\n${indent(lambdaBody(statements, TEMPLATE_ID))}\n}"
    }
    return buildString {
      append(KotlinLikeModelRenderer.visibility(template.visibility))
      if (template.isOperator) append("operator ")
      if (template.isInfix) append("infix ")
      append("fun ")
      types.typeParameters(template.typeParameters).takeIf { it.isNotEmpty() }?.let { append(it).append(' ') }
      template.receiverType?.let { append(types.type(it)).append('.') }
      append(template.name)
      append(parameters.joinToString(", ", "(", ")"))
      append(types.returnType(template.returnType))
      if (template.body == null) return@buildString
      append(" {\n").append(indent(statements(statements))).append("\n}")
    }
  }

  // ---------------------------------------------------------------------------------------------------- statements

  private fun statements(statements: List<TExpr>): String =
    statements.flatMap(::flatten).joinToString("\n") { statement(it) }

  /** Composite blocks and plain `{ }` blocks in statement position are just their statements. */
  private fun flatten(statement: TExpr): List<TExpr> =
    if (statement is TExpr.Block && (statement.isComposite || statement.origin == null)) {
      statement.statements.flatMap(::flatten)
    } else {
      listOf(statement)
    }

  private fun statement(statement: TExpr): String = when (statement) {
    is TExpr.Variable -> variable(statement)
    else -> expr(statement)
  }

  private fun variable(variable: TExpr.Variable): String {
    locals[variable.id] = variable.name
    val keyword = if (variable.isVar) "var" else "val"
    val initializer = variable.initializer?.let { " = " + expr(it) } ?: ""
    val temporary = if (variable.origin == TExpr.Variable.TEMPORARY_ORIGIN) " // temporary()" else ""
    return "$keyword ${variable.name}: ${types.type(variable.type)}$initializer$temporary"
  }

  /** A lambda's statements; its trailing `return@lambda value` is the plain `value`. */
  private fun lambdaBody(statements: List<TExpr>, lambdaId: Int): String {
    val last = statements.lastOrNull()
    if (last !is TExpr.Return || last.targetId != lambdaId) return statements(statements)
    val result = if (last.value.isUnit()) emptyList() else listOf(last.value)
    return statements(statements.dropLast(1) + result)
  }

  /** The body of a `{ }` that is not a lambda (a branch, a loop): a block is unwrapped. */
  private fun braced(body: TExpr?): String {
    val statements = when (body) {
      null -> emptyList()
      is TExpr.Block -> if (body.origin == null) body.statements else listOf(body)
      else -> listOf(body)
    }
    return if (statements.isEmpty()) "{}" else "{\n${indent(statements(statements))}\n}"
  }

  // --------------------------------------------------------------------------------------------------- expressions

  /** Rendered source and its Kotlin operator precedence, to parenthesize it only where needed. */
  private class Rendered(val text: String, val precedence: Int)

  private fun expr(e: TExpr): String = render(e).text

  /** [e] as an operand that must bind at least as tightly as [precedence] (a receiver by default). */
  private fun operand(e: TExpr, precedence: Int = POSTFIX): String {
    val rendered = render(e)
    return if (rendered.precedence >= precedence) rendered.text else "(${rendered.text})"
  }

  /** Left-associative: the right operand of `a - (b - c)` keeps its parentheses. */
  private fun binary(left: TExpr, operator: String, right: TExpr, precedence: Int): Rendered =
    Rendered("${operand(left, precedence)} $operator ${operand(right, precedence + 1)}", precedence)

  private fun render(e: TExpr): Rendered = when (e) {
    is TExpr.Const -> const(e).let { Rendered(it, if (it.startsWith("-")) PREFIX else POSTFIX) }
    is TExpr.SetValue -> {
      // `x += y` is `x = x.plus(y)` with the origin of `+=`.
      val compound = COMPOUND_ASSIGNMENTS[e.origin]
      val operation = (e.value as? TExpr.Call)?.takeIf { it.origin == e.origin }?.let(::parts)
      if (compound != null && operation != null && operation.receiver.isValue(e.ref) && operation.regular.size == 1) {
        Rendered("${value(e.ref)} $compound ${expr(operation.regular.single() ?: return assignment(e))}", LOWEST)
      } else {
        assignment(e)
      }
    }
    is TExpr.Variable -> Rendered(variable(e), LOWEST)
    is TExpr.Call -> call(e)
    is TExpr.Block -> block(e)
    is TExpr.When -> `when`(e)
    is TExpr.TypeOperator -> typeOperator(e)
    is TExpr.Spread -> Rendered("*${operand(e.expression)}", PREFIX)
    is TExpr.Return, is TExpr.Throw, is TExpr.Loop, is TExpr.Try, is TExpr.Lambda, is TExpr.Vararg,
    is TExpr.ForEachProperty, is TExpr.ForEachParameter, is TExpr.MapParameters -> Rendered(statementLike(e), LOWEST)
    // Listed rather than `else`, so that a new kind of expression is a compile error here.
    is TExpr.GetValue, is TExpr.ConstructorCall, is TExpr.GetObject, is TExpr.GetEnumEntry, is TExpr.GetField,
    is TExpr.ClassReference, is TExpr.GetClass, is TExpr.StringConcat, is TExpr.Break, is TExpr.Continue,
    is TExpr.Dynamic, is TExpr.TypeArguments, is TExpr.NamedArgument, is TExpr.TargetInfo, is TExpr.ParameterInfo,
    -> Rendered(term(e), POSTFIX)
  }

  private fun assignment(e: TExpr.SetValue): Rendered = Rendered("${value(e.ref)} = ${expr(e.value)}", LOWEST)

  /** Expressions that are a single term: values, calls by name, references. */
  private fun term(e: TExpr): String = when (e) {
    is TExpr.GetValue -> value(e.ref)
    is TExpr.ConstructorCall -> {
      val classTypeArguments = e.typeArguments.dropLast(e.constructorTypeArgumentsCount)
      shortName(e.classId) + typeArguments(classTypeArguments) + arguments(e.arguments)
    }
    is TExpr.GetObject -> shortName(e.classId)
    is TExpr.GetEnumEntry -> "${shortName(e.classId)}.${e.entryName}"
    is TExpr.GetField -> "${e.receiver?.let { operand(it) } ?: shortName(e.classId)}.${e.fieldName}"
    is TExpr.ClassReference -> "${types.type(e.classType)}::class"
    is TExpr.GetClass -> "${operand(e.argument)}::class"
    is TExpr.StringConcat -> stringTemplate(e.arguments)
    is TExpr.Break -> "break" + (loopLabels[e.loopId]?.let { "@$it" } ?: "")
    is TExpr.Continue -> "continue" + (loopLabels[e.loopId]?.let { "@$it" } ?: "")
    is TExpr.Dynamic -> dynamic(e)
    is TExpr.TypeArguments -> "typeArgs(${e.types.joinToString(", ") { expr(it) }})"
    is TExpr.NamedArgument -> "arg(${expr(e.name)}, ${expr(e.value)})"
    is TExpr.TargetInfo -> "targetFunction." + when (e.op) {
      TTargetInfo.NAME -> "name"
      TTargetInfo.PARAMETER_COUNT -> "parameterCount"
      TTargetInfo.HAS_ANNOTATION -> "hasAnnotation(${e.argument?.let(::expr).orEmpty()})"
    }
    is TExpr.ParameterInfo -> "${locals[e.parameterLocal] ?: "p"}." + when (e.op) {
      TParameterInfo.NAME -> "name"
      TParameterInfo.INDEX -> "index"
      TParameterInfo.VALUE -> "value"
      TParameterInfo.HAS_ANNOTATION -> "hasAnnotation(${e.argument?.let(::expr).orEmpty()})"
      TParameterInfo.IS_SUBTYPE_OF -> "isSubtypeOf(${e.argument?.let(::expr).orEmpty()})"
    }
    else -> error("Not a term: $e")
  }

  /** Expressions that read as statements or blocks: never an operand without parentheses. */
  private fun statementLike(e: TExpr): String = when (e) {
    is TExpr.Return -> {
      val label = when {
        e.targetId != TEMPLATE_ID -> "@" + lambdaLabel(e.targetId)
        template.isLambda -> "@template"
        else -> ""
      }
      "return$label" + if (e.value.isUnit()) "" else " " + expr(e.value)
    }
    is TExpr.Throw -> "throw ${expr(e.value)}"
    is TExpr.Loop -> loop(e)
    is TExpr.Try -> buildString {
      append("try ").append(braced(e.tryResult))
      for (catch in e.catches) {
        locals[catch.parameter.id] = catch.parameter.name
        append(" catch (${catch.parameter.name}: ${types.type(catch.parameter.type)}) ").append(braced(catch.result))
      }
      e.finallyExpression?.let { append(" finally ").append(braced(it)) }
    }
    is TExpr.Lambda -> lambda(e)
    is TExpr.Vararg -> e.elements.joinToString(", ") { expr(it) }
    is TExpr.ForEachProperty -> {
      locals[e.nameLocal] = e.nameVariable
      locals[e.valueLocal] = e.valueVariable
      "${operand(e.receiver)}.forEachProperty { ${e.nameVariable}, ${e.valueVariable} ->\n" +
        "${indent(statements(e.body.withoutTrailingUnit()))}\n}"
    }
    is TExpr.ForEachParameter -> {
      locals[e.parameterLocal] = "p"
      "forEachParameter { p ->\n${indent(statements(e.body.withoutTrailingUnit()))}\n}"
    }
    is TExpr.MapParameters -> {
      locals[e.parameterLocal] = "p"
      "mapParameters { p ->\n${indent(statements(e.statements + e.result))}\n}"
    }
    else -> error("Not statement-like: $e")
  }

  private fun const(e: TExpr.Const): String = when (e.kind) {
    TConstKind.NULL -> "null"
    TConstKind.STRING -> "\"${escape(e.value.orEmpty())}\""
    // Chars are stored as their code, floating-point numbers as their bits.
    TConstKind.CHAR -> "'${escapeChar(e.value!!.toInt().toChar())}'"
    TConstKind.LONG -> "${e.value}L"
    TConstKind.FLOAT -> "${Float.fromBits(e.value!!.toInt())}F"
    TConstKind.DOUBLE -> Double.fromBits(e.value!!.toLong()).toString()
    else -> e.value.orEmpty()
  }

  private fun value(ref: TValueRef): String = when (ref) {
    // Inside a lambda with a receiver, a bare `this` is the lambda's.
    TValueRef.Receiver -> if (receiverLambdaDepth > 0) "this@${if (template.isLambda) "template" else template.name}"
    else "this"
    is TValueRef.Parameter -> template.parameters[ref.index].name
    is TValueRef.Local -> receiverLocals[ref.id]?.let { "this@$it" } ?: locals[ref.id] ?: "local${ref.id}"
  }

  private fun call(e: TExpr.Call): Rendered {
    val arguments = e.arguments
    when (val callee = e.callee) {
      is TCallee.Builtin -> {
        val operands = arguments.filterNotNull()
        val operator = BUILTIN_OPERATORS[callee.name]
        if (operator != null && operands.size == 2) {
          return binary(operands[0], operator.first, operands[1], operator.second)
        }
        if (callee.name == "CHECK_NOT_NULL") return Rendered("${operand(operands.single())}!!", POSTFIX)
        return Rendered(callee.name + typeArguments(e.typeArguments) + arguments(operands), POSTFIX)
      }
      is TCallee.Callable -> {
        val (receiver, context, regular) = parts(e)
        val name = callee.name
        // Compound assignments are lowered to calls that all carry the origin of `+=`: `a[i] += x` is
        // `a.set(i, a.get(i).plus(x))`, `o.p += x` is `o.p = o.p.plus(x)`. Only `plusAssign` and co. are `+=`.
        val compound = COMPOUND_ASSIGNMENTS[e.origin]
        val argument = regular.singleOrNull()

        if (receiver != null && regular.isEmpty()) {
          // `a != b` is `!(a == b)` with the origin of `!=`.
          val negation = if (name == "not") NEGATIONS[e.origin] else null
          val equality = (receiver as? TExpr.Call)?.arguments?.filterNotNull()
          if (negation != null && equality?.size == 2) return binary(equality[0], negation, equality[1], EQUALITY)
          val not = name == "not" && (callee.className == "Boolean" || e.origin == "EXCL")
          val unary = UNARY_OPERATORS[name] ?: if (not) "!" else null
          if (unary != null) return prefix(unary, receiver)
        }
        if (receiver != null && argument != null) {
          val operator = BINARY_OPERATORS[e.origin] ?: compound?.let { ARITHMETIC_OPERATORS[name] }
          if (operator != null) return binary(receiver, operator.first, argument, operator.second)
          if (compound != null && ASSIGNMENT_OPERATORS[name] == compound) {
            return Rendered("${operand(receiver)} $compound ${expr(argument)}", LOWEST)
          }
        }
        if (receiver != null && name == "get" && (e.origin == "GET_ARRAY_ELEMENT" || compound != null) &&
          regular.isNotEmpty() && null !in regular
        ) {
          return Rendered("${operand(receiver)}[${regular.joinToString(", ") { expr(it!!) }}]", POSTFIX)
        }
        if (receiver != null && name == "set" && (e.origin == "EQ" || compound != null) && regular.size >= 2 &&
          null !in regular
        ) {
          val indices = regular.dropLast(1).joinToString(", ") { expr(it!!) }
          return Rendered("${operand(receiver)}[$indices] = ${expr(regular.last()!!)}", LOWEST)
        }
        // A call without a receiver is of a top-level function, or of a static member (`Thread.currentThread()`).
        val qualifier = receiver?.let { operand(it) + "." } ?: callee.className?.let { "$it." } ?: ""
        val contextArguments = if (context.isEmpty()) "" else "/* context${arguments(context)} */ "
        return when {
          callee.accessor == TAccessor.GETTER -> Rendered(qualifier + name, POSTFIX)
          callee.accessor == TAccessor.SETTER && argument != null ->
            Rendered("$qualifier$name = ${expr(argument)}", LOWEST)
          else -> Rendered(
            contextArguments + qualifier + name + typeArguments(e.typeArguments) + arguments(regular),
            POSTFIX,
          )
        }
      }
    }
  }

  /** The arguments of a callable's call by role: its receiver (extension, or else dispatch), context and value. */
  private data class CallParts(val receiver: TExpr?, val context: List<TExpr?>, val regular: List<TExpr?>)

  /** Arguments follow the full parameter list: dispatch receiver (if any), then the signature's parameters. */
  private fun parts(e: TExpr.Call): CallParts {
    val signature = (e.callee as? TCallee.Callable)?.signature ?: return CallParts(null, emptyList(), e.arguments)
    val kinds = parameterKinds(signature)
    val arguments = e.arguments
    val dispatch = if (arguments.size == kinds.size + 1) arguments.first() else null
    val rest = if (arguments.size == kinds.size + 1) arguments.drop(1) else arguments
    fun ofKind(kind: Char) = rest.filterIndexed { index, _ -> kinds.getOrElse(index) { 'r' } == kind }
    return CallParts(ofKind('e').firstOrNull() ?: dispatch, ofKind('c'), ofKind('r'))
  }

  /** `!x`; an operand that starts with a prefix operator itself is parenthesized: `!(!x)` is not `!!x`. */
  private fun prefix(operator: String, operand: TExpr): Rendered {
    val text = operand(operand, PREFIX)
    return Rendered(operator + if (text.first() in "!-+") "($text)" else text, PREFIX)
  }

  /**
   * Arguments in parentheses (a trailing lambda outside). Omitted arguments (defaults) are `null`: trailing ones are
   * left out, others are shown as a placeholder, so the arguments after them keep their positions.
   */
  private fun arguments(arguments: List<TExpr?>, named: List<String> = emptyList()): String {
    val supplied = arguments.dropLastWhile { it == null }
    if (null in supplied) {
      return (supplied.map { it?.let(::expr) ?: "/* default */" } + named).joinToString(", ", "(", ")")
    }
    val rendered = supplied.map { expr(it!!) }.filter { it.isNotEmpty() }
    // A trailing lambda goes outside the parentheses, as in source.
    val last = supplied.lastOrNull()
    if (last is TExpr.Lambda) {
      val leading = rendered.dropLast(1) + named
      return (if (leading.isEmpty()) "" else leading.joinToString(", ", "(", ")")) + " " + rendered.last()
    }
    return (rendered + named).joinToString(", ", "(", ")")
  }

  private fun typeArguments(arguments: List<TType>): String =
    if (arguments.isEmpty()) "" else arguments.joinToString(", ", "<", ">") { types.type(it) }

  private fun block(e: TExpr.Block): Rendered {
    val statements = e.statements
    when (e.origin) {
      "POSTFIX_INCR", "POSTFIX_DECR" -> postfixIncrement(statements)?.let {
        return Rendered(value(it) + if (e.origin == "POSTFIX_INCR") "++" else "--", POSTFIX)
      }
      "PREFIX_INCR", "PREFIX_DECR" -> prefixIncrement(statements)?.let {
        return Rendered((if (e.origin == "PREFIX_INCR") "++" else "--") + value(it), PREFIX)
      }
      "FOR_LOOP" -> forLoop(statements)?.let { return Rendered(it, LOWEST) }
      "ELVIS" -> elvis(statements)?.let { return it }
      "SAFE_CALL" -> safeCall(statements)?.let { return Rendered(it, POSTFIX) }
      "WHEN" -> whenWithSubject(statements)?.let { return Rendered(it, LOWEST) }
    }
    // Not the shape the fold expects: shown as lowered.
    val origin = e.origin?.let { " // $it" } ?: ""
    return Rendered("run {$origin\n${indent(statements(statements))}\n}", POSTFIX)
  }

  /** `val tmp = x; x = tmp.inc(); tmp` -> `x++`: the variable incremented. */
  private fun postfixIncrement(statements: List<TExpr>): TValueRef? {
    if (statements.size != 3) return null
    val temporary = statements[0] as? TExpr.Variable ?: return null
    val update = statements[1] as? TExpr.SetValue ?: return null
    val old = TValueRef.Local(temporary.id)
    if (!temporary.initializer.isValue(update.ref) || !update.value.isIncrementOf(old) || !statements[2].isValue(old)) {
      return null
    }
    return update.ref
  }

  /** `x = x.inc(); x` -> `++x`: the variable incremented. */
  private fun prefixIncrement(statements: List<TExpr>): TValueRef? {
    if (statements.size != 2) return null
    val update = statements[0] as? TExpr.SetValue ?: return null
    return update.ref.takeIf { update.value.isIncrementOf(it) && statements[1].isValue(it) }
  }

  private fun TExpr.isIncrementOf(ref: TValueRef): Boolean =
    isCallOf("inc", ref) || isCallOf("dec", ref)

  /** A call of [name] on [receiver] (a read of it) without arguments. */
  private fun TExpr.isCallOf(name: String, receiver: TValueRef): Boolean {
    val call = this as? TExpr.Call ?: return false
    if ((call.callee as? TCallee.Callable)?.name != name) return false
    val parts = parts(call)
    return parts.receiver.isValue(receiver) && parts.regular.isEmpty()
  }

  /** `val it = x.iterator(); while (it.hasNext()) { val v = it.next(); body }` -> `for (v in x) { body }`. */
  private fun forLoop(statements: List<TExpr>): String? {
    if (statements.size != 2) return null
    val iterator = statements[0] as? TExpr.Variable ?: return null
    val loop = statements[1] as? TExpr.Loop ?: return null
    val iteratorCall = iterator.initializer as? TExpr.Call ?: return null
    if ((iteratorCall.callee as? TCallee.Callable)?.name != "iterator") return null
    val iterable = parts(iteratorCall).receiver ?: return null
    val body = (loop.body as? TExpr.Block)?.statements ?: return null
    val variable = body.firstOrNull() as? TExpr.Variable ?: return null
    val iteratorRef = TValueRef.Local(iterator.id)
    if (loop.isDoWhile || !loop.condition.isCallOf("hasNext", iteratorRef)) return null
    if (variable.origin != "FOR_LOOP_VARIABLE") return null
    if (variable.initializer?.isCallOf("next", iteratorRef) != true) return null
    locals[variable.id] = variable.name
    loop.label?.let { loopLabels[loop.id] = it }
    val label = loop.label?.let { "$it@ " } ?: ""
    val rest = body.drop(1).flatMap(::flatten)
    val braces = if (rest.isEmpty()) "{}" else "{\n${indent(statements(rest))}\n}"
    return "${label}for (${variable.name} in ${expr(iterable)}) $braces"
  }

  /** `val tmp = a; when { tmp == null -> b; else -> tmp }` -> `a ?: b`. */
  private fun elvis(statements: List<TExpr>): Rendered? {
    val (temporary, ifNull, otherwise) = nullCheck(statements) ?: return null
    if (!otherwise.isValue(TValueRef.Local(temporary.id))) return null
    val initializer = temporary.initializer ?: return null
    // Left-associative: `a ?: b ?: c` is `(a ?: b) ?: c`. A jump (`?: return`, `?: throw e`) needs no parentheses.
    val jump = ifNull is TExpr.Return || ifNull is TExpr.Throw || ifNull is TExpr.Break || ifNull is TExpr.Continue
    val fallback = if (jump) expr(ifNull) else operand(ifNull, ELVIS + 1)
    return Rendered("${operand(initializer, ELVIS)} ?: $fallback", ELVIS)
  }

  /** `val tmp = a; when { tmp == null -> null; else -> tmp.f() }` -> `a?.f()`. */
  private fun safeCall(statements: List<TExpr>): String? {
    val (temporary, ifNull, call) = nullCheck(statements) ?: return null
    if (!ifNull.isNull()) return null
    val initializer = temporary.initializer ?: return null
    // The temporary is the receiver of the call: rendered as `a?`, followed by `.f()`.
    locals[temporary.id] = operand(initializer) + "?"
    return expr(call)
  }

  /** `val tmp = a; when { tmp == null -> ifNull; else -> otherwise }`: `tmp`, `ifNull` and `otherwise`. */
  private fun nullCheck(statements: List<TExpr>): Triple<TExpr.Variable, TExpr, TExpr>? {
    if (statements.size != 2) return null
    val temporary = statements[0] as? TExpr.Variable ?: return null
    val choice = statements[1] as? TExpr.When ?: return null
    if (choice.branches.size != 2 || choice.branches[0].isElse || !choice.branches[1].isElse) return null
    val check = choice.branches[0].condition as? TExpr.Call ?: return null
    if ((check.callee as? TCallee.Builtin)?.name != "EQEQ" || check.arguments.size != 2) return null
    if (!check.arguments[0].isValue(TValueRef.Local(temporary.id)) || check.arguments[1]?.isNull() != true) return null
    return Triple(temporary, choice.branches[0].result, choice.branches[1].result)
  }

  /**
   * `val tmp = subject; when { tmp == a -> ...; tmp is T -> ... }` -> `when (subject) { a -> ...; is T -> ... }`.
   * When a branch uses the subject otherwise, it stays named: `when (val tmp = subject)`. When a condition is not one
   * a subject `when` can have, there is no fold: the subject is compared with every condition.
   */
  private fun whenWithSubject(statements: List<TExpr>): String? {
    if (statements.size != 2) return null
    val subject = statements[0] as? TExpr.Variable ?: return null
    val choice = statements[1] as? TExpr.When ?: return null
    val initializer = subject.initializer ?: return null
    val subjectRef = TValueRef.Local(subject.id)

    fun condition(c: TExpr): String? {
      if (c is TExpr.When && c.branches.size == 2 && c.branches[0].result.isBoolean(true) && c.branches[1].isElse) {
        // `a, b ->`, lowered to `a || b`.
        return "${condition(c.branches[0].condition) ?: return null}, ${condition(c.branches[1].result) ?: return null}"
      }
      if (c is TExpr.TypeOperator && c.argument.isValue(subjectRef)) {
        return when (c.operator) {
          "INSTANCEOF" -> "is ${types.type(c.typeOperand)}"
          "NOT_INSTANCEOF" -> "!is ${types.type(c.typeOperand)}"
          else -> null
        }
      }
      val call = c as? TExpr.Call ?: return null
      if ((call.callee as? TCallee.Builtin)?.name == "EQEQ" && call.arguments.size == 2) {
        return call.arguments[1]?.takeIf { call.arguments[0].isValue(subjectRef) }?.let(::expr)
      }
      val (receiver, _, regular) = parts(call)
      return when ((call.callee as? TCallee.Callable)?.name) {
        "contains" -> receiver?.takeIf { regular.size == 1 && regular[0].isValue(subjectRef) }?.let { "in ${expr(it)}" }
        "not" -> (receiver as? TExpr.Call)?.let(::condition)?.takeIf { it.startsWith("in ") }?.let { "!$it" }
        else -> null
      }
    }

    if (choice.branches.any { !it.isElse && condition(it.condition) == null }) return null
    val marker = "\u0000subject\u0000"
    locals[subject.id] = marker
    val rendered = branches(choice, ::condition)
    locals[subject.id] = subject.name
    if (marker !in rendered) return "when (${expr(initializer)}) $rendered"
    return "when (val ${subject.name} = ${expr(initializer)}) ${rendered.replace(marker, subject.name)}"
  }

  private fun `when`(e: TExpr.When): Rendered {
    val branches = e.branches
    if (branches.size == 2 && branches[1].isElse) {
      val (first, second) = branches
      if (e.origin == "ANDAND" && second.result.isBoolean(false)) {
        return binary(first.condition, "&&", first.result, CONJUNCTION)
      }
      if (e.origin == "OROR" && first.result.isBoolean(true)) {
        return binary(first.condition, "||", second.result, DISJUNCTION)
      }
    }
    if (e.origin == "IF" && branches.size <= 2 && branches.first().let { !it.isElse }) {
      val (first) = branches
      val otherwise = branches.getOrNull(1)?.takeIf { it.isElse }
      if (branches.size == 1 || otherwise != null) {
        val elsePart = otherwise?.let { " else ${braced(it.result)}" } ?: ""
        return Rendered("if (${expr(first.condition)}) ${braced(first.result)}$elsePart", LOWEST)
      }
    }
    return Rendered("when ${branches(e)}", LOWEST)
  }

  /** The `{ condition -> result }` lines; [condition] may render a condition differently (`null`: as is). */
  private fun branches(e: TExpr.When, condition: (TExpr) -> String? = { null }): String =
    e.branches.joinToString("\n", "{\n", "\n}") { branch ->
      val test = if (branch.isElse) "else" else condition(branch.condition) ?: expr(branch.condition)
      val result = branch.result
      val rendered = if (result is TExpr.Block && result.origin == null) braced(result) else expr(result)
      indent("$test -> $rendered")
    }

  /** A string template; nested concatenations (the compiler splits long templates) are inlined. */
  private fun stringTemplate(arguments: List<TExpr>): String {
    fun pieces(arguments: List<TExpr>): List<TExpr> =
      arguments.flatMap { if (it is TExpr.StringConcat) pieces(it.arguments) else listOf(it) }
    return pieces(arguments).joinToString("", "\"", "\"") { argument ->
      if (argument is TExpr.Const && argument.kind == TConstKind.STRING) escape(argument.value.orEmpty())
      else "\${${expr(argument)}}"
    }
  }

  private fun typeOperator(e: TExpr.TypeOperator): Rendered {
    val type = types.type(e.typeOperand)
    return when (e.operator) {
      "CAST" -> Rendered("${operand(e.argument, AS + 1)} as $type", AS)
      "SAFE_CAST" -> Rendered("${operand(e.argument, AS + 1)} as? $type", AS)
      "INSTANCEOF" -> Rendered("${operand(e.argument, NAMED_CHECK + 1)} is $type", NAMED_CHECK)
      "NOT_INSTANCEOF" -> Rendered("${operand(e.argument, NAMED_CHECK + 1)} !is $type", NAMED_CHECK)
      // Implicit casts and coercions have no source syntax.
      else -> if (e.operator.startsWith("IMPLICIT_")) {
        render(e.argument)
      } else {
        Rendered("${operand(e.argument)} /* ${e.operator} $type */", POSTFIX)
      }
    }
  }

  private fun loop(e: TExpr.Loop): String {
    e.label?.let { loopLabels[e.id] = it }
    val label = e.label?.let { "$it@ " } ?: ""
    return if (e.isDoWhile) {
      "${label}do ${braced(e.body)} while (${expr(e.condition)})"
    } else {
      "${label}while (${expr(e.condition)}) ${braced(e.body)}"
    }
  }

  private fun lambda(e: TExpr.Lambda): String {
    val parameters = e.parameters.mapNotNull { parameter ->
      if (parameter.kind == TExpr.LambdaParameterKind.EXTENSION_RECEIVER) {
        receiverLocals[parameter.id] = parameter.name.removePrefix("\$this\$").ifEmpty { "lambda" }
        null
      } else {
        locals[parameter.id] = parameter.name
        "${parameter.name}: ${types.type(parameter.type)}"
      }
    }
    val hasReceiver = e.parameters.any { it.kind == TExpr.LambdaParameterKind.EXTENSION_RECEIVER }
    if (hasReceiver) receiverLambdaDepth++
    val body = try {
      lambdaBody(e.body, e.id)
    } finally {
      if (hasReceiver) receiverLambdaDepth--
    }
    // A lambda that a `return@lambdaN` in its body leaves is labeled.
    val label = lambdaLabel(e.id).takeIf { Regex("return@$it\\b").containsMatchIn(body) }?.let { "$it@ " } ?: ""
    val header = label + if (parameters.isEmpty()) "{" else "{ ${parameters.joinToString(", ")} ->"
    val suspend = if (e.isSuspend) "suspend " else ""
    if (body.isEmpty()) return "$suspend$header }"
    if ('\n' !in body && body.length <= 60) return "$suspend$header $body }"
    return "$suspend$header\n${indent(body)}\n}"
  }

  private fun dynamic(e: TExpr.Dynamic): String {
    val receiver = e.receiver?.let { operand(it) + "." } ?: ""
    val name = e.op.name.lowercase().split('_').mapIndexed { i, part -> if (i == 0) part else part.capitalize() }
      .joinToString("")
    // The extension receiver of a member extension (`with(self) { "x".tag() }`), named to tell it from an argument.
    val extensionReceiver = listOfNotNull(e.extensionReceiver?.let { "extensionReceiver = ${expr(it)}" })
    return receiver + name + typeArguments(e.typeArguments) + arguments(listOf(e.name) + e.arguments, extensionReceiver)
  }

  /** `forEachParameter { }` bodies end with the `Unit` their lambda returned; it has no source. */
  private fun List<TExpr>.withoutTrailingUnit(): List<TExpr> =
    if (lastOrNull()?.isUnit() == true) dropLast(1) else this

  private fun TExpr.isUnit(): Boolean = this is TExpr.GetObject && classId == "kotlin/Unit"

  /** A read of [ref], possibly behind an implicit cast (a smart cast). */
  private fun TExpr?.isValue(ref: TValueRef): Boolean = when (this) {
    is TExpr.GetValue -> this.ref == ref
    is TExpr.TypeOperator -> operator.startsWith("IMPLICIT_") && argument.isValue(ref)
    else -> false
  }

  private fun TExpr.isNull(): Boolean = this is TExpr.Const && kind == TConstKind.NULL

  private fun TExpr.isBoolean(value: Boolean): Boolean =
    this is TExpr.Const && kind == TConstKind.BOOLEAN && this.value == value.toString()

  private companion object {
    /** The `Return.targetId` of a return from the template itself (a function or a `template { }` lambda). */
    const val TEMPLATE_ID = 0

    // Kotlin's operator precedence, highest first.
    const val POSTFIX = 100
    const val PREFIX = 90
    const val AS = 80
    const val MULTIPLICATIVE = 70
    const val ADDITIVE = 60
    const val RANGE = 50
    const val ELVIS = 40
    const val NAMED_CHECK = 35
    const val COMPARISON = 30
    const val EQUALITY = 20
    const val CONJUNCTION = 10
    const val DISJUNCTION = 5
    const val LOWEST = 0

    val BUILTIN_OPERATORS = mapOf(
      "EQEQ" to ("==" to EQUALITY), "EQEQEQ" to ("===" to EQUALITY), "ieee754equals" to ("==" to EQUALITY),
      "less" to ("<" to COMPARISON), "lessOrEqual" to ("<=" to COMPARISON),
      "greater" to (">" to COMPARISON), "greaterOrEqual" to (">=" to COMPARISON),
    )
    val BINARY_OPERATORS = mapOf(
      "PLUS" to ("+" to ADDITIVE), "MINUS" to ("-" to ADDITIVE),
      "MUL" to ("*" to MULTIPLICATIVE), "DIV" to ("/" to MULTIPLICATIVE), "PERC" to ("%" to MULTIPLICATIVE),
      "RANGE" to (".." to RANGE), "RANGE_UNTIL" to ("..<" to RANGE),
    )
    /** By callee name: the captured calls of `-x` and `+x` carry no origin. */
    val UNARY_OPERATORS = mapOf("unaryMinus" to "-", "unaryPlus" to "+")
    val COMPOUND_ASSIGNMENTS = mapOf(
      "PLUSEQ" to "+=", "MINUSEQ" to "-=", "MULTEQ" to "*=", "DIVEQ" to "/=", "PERCEQ" to "%=",
    )

    /** By callee name, for the calls of a compound assignment: the operation of `a[i] += x` is `a[i] + x`. */
    val ARITHMETIC_OPERATORS = mapOf(
      "plus" to ("+" to ADDITIVE), "minus" to ("-" to ADDITIVE),
      "times" to ("*" to MULTIPLICATIVE), "div" to ("/" to MULTIPLICATIVE), "rem" to ("%" to MULTIPLICATIVE),
    )
    val ASSIGNMENT_OPERATORS = mapOf(
      "plusAssign" to "+=", "minusAssign" to "-=", "timesAssign" to "*=", "divAssign" to "/=", "remAssign" to "%=",
    )
    val NEGATIONS = mapOf("EXCLEQ" to "!=", "EXCLEQEQ" to "!==")

    fun shortName(classId: String): String = classId.substringAfterLast('/')

    fun lambdaLabel(id: Int): String = "lambda$id"

    /**
     * The kinds (`c`ontext, `e`xtension receiver, `r`egular) of the parameters in a callable signature
     * (`<n>|<kind><type>,...`). Type arguments have commas too: `rkotlin/collections/Map<kotlin/String,kotlin/Int>`.
     */
    fun parameterKinds(signature: String): List<Char> {
      val parameters = signature.substringAfter('|')
      if (parameters.isEmpty()) return emptyList()
      val kinds = mutableListOf(parameters.first())
      var depth = 0
      parameters.forEachIndexed { i, c ->
        when (c) {
          '<' -> depth++
          '>' -> depth--
          ',' -> if (depth == 0) kinds += parameters[i + 1]
        }
      }
      return kinds
    }

    /** [text] as the content of a string literal. */
    fun escape(text: String): String = buildString {
      for (c in text) {
        when (c) {
          '"' -> append("\\\"")
          '$' -> append("\\$")
          '\'' -> append(c)
          else -> append(escapeChar(c))
        }
      }
    }

    /** [c] as the content of a character literal. */
    fun escapeChar(c: Char): String = when (c) {
      '\\' -> "\\\\"
      '\'' -> "\\'"
      '\n' -> "\\n"
      '\t' -> "\\t"
      '\r' -> "\\r"
      '\b' -> "\\b"
      else -> if (c.isISOControl() || c.isSurrogate()) "\\u%04x".format(c.code) else c.toString()
    }

    fun indent(text: String): String = text.lines().joinToString("\n") { if (it.isEmpty()) it else "  $it" }

    fun String.capitalize(): String = replaceFirstChar { it.uppercase() }
  }
}
