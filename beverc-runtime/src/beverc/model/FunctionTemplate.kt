// Keep the JVM owner of the file-private splice check stable.
@file:JvmName("ModelKt")

package beverc.model

import beverc.model.expr.TExpr

/**
 * A captured `@Template` function or template lambda. The compiler plugin reads its signature and body
 * from Kotlin IR and embeds the model in the plugin's bytecode. Symbolic references let another
 * compilation reconstruct the signature in FIR and the body in IR.
 */
public class FunctionTemplate(
  public val name: String,
  public val visibility: TVisibility,
  public val isOperator: Boolean,
  public val isInfix: Boolean,
  public val typeParameters: List<TTypeParameter>,
  /** Extension receiver of the template, if any. When generated as a member it becomes the dispatch receiver. */
  public val receiverType: TType?,
  public val parameters: List<TParameter>,
  public val returnType: TType,
  public val body: TExpr.Block?,
  /**
   * Captured from a lambda (`template { a: Int -> ... }`). Lambda templates have no receiver; their parameters
   * bind to the target function's parameters aligned from the end (see [beverc.template]).
   */
  public val isLambda: Boolean = false,
) : ModelNode {
  override fun write(writer: ModelWriter) {
    writer.write(name)
    writer.write(visibility)
    writer.write(isOperator)
    writer.write(isInfix)
    writer.writeList(typeParameters)
    writer.write(receiverType)
    writer.writeList(parameters)
    writer.write(returnType)
    writer.write(body)
    writer.write(isLambda)
  }

  public companion object CREATOR : ModelCreator<FunctionTemplate> {
    override fun read(reader: ModelReader): FunctionTemplate = FunctionTemplate(
      name = reader.read(),
      visibility = reader.read(),
      isOperator = reader.read(),
      isInfix = reader.read(),
      typeParameters = reader.readList(),
      receiverType = reader.read(),
      parameters = reader.readList(),
      returnType = reader.read(),
      body = reader.read(),
      isLambda = reader.read(),
    )
  }

  /**
   * Splice values bound when the template was created: the values a template lambda captured. Bound at run time, so
   * not a part of the model ([write]).
   */
  public var boundSplices: Map<String, Any?> = emptyMap()
    private set

  /** Parameters that become parameters of the generated function. */
  public val regularParameters: List<TParameter> = parameters.filter { !it.isSplice }

  /** Compile-time parameters which must be provided on instantiation. */
  public val spliceParameters: List<TParameter> = parameters.filter { it.isSplice }

  /** Whether the template must be generated as a member (it has a [TType.This] receiver). */
  public val requiresOwnerClass: Boolean
    get() = receiverType is TType.This || (isLambda && regularParameters.firstOrNull()?.type is TType.This)

  /**
   * Parameters that become value parameters of a *generated* function. For a lambda generated as a member,
   * a leading `This` parameter is the dispatch receiver instead.
   */
  public fun signatureParameters(asMember: Boolean): List<TParameter> {
    val regular = regularParameters
    return if (isLambda && asMember && regular.firstOrNull()?.type == TType.This(isNullable = false)) {
      regular.drop(1)
    } else {
      regular
    }
  }

  /** Returns a copy with [values] bound to splice parameters (merged with already bound ones). */
  public fun bindSplices(values: Map<String, Any?>): FunctionTemplate = FunctionTemplate(
    name, visibility, isOperator, isInfix, typeParameters, receiverType, parameters, returnType, body, isLambda,
  ).also { it.boundSplices = boundSplices + values }

  /**
   * Binds values for the [spliceParameters] and (optionally) renames the generated function.
   * Validates splice values eagerly so mistakes surface in the plugin, not in generated code.
   */
  public fun instantiate(name: String = this.name, splices: Map<String, Any?> = emptyMap()): TemplateInstance {
    val all = boundSplices + splices
    val expected = spliceParameters.associateBy { it.name }
    val unknown = all.keys - expected.keys
    require(unknown.isEmpty()) { "Template '${this.name}' has no splice parameters named $unknown" }
    val missing = expected.keys - all.keys
    require(missing.isEmpty()) { "Template '${this.name}': no values provided for splice parameters $missing" }
    for ((spliceName, value) in all) {
      checkSpliceValue(expected.getValue(spliceName), value)
    }
    return TemplateInstance(this, name, all)
  }

  override fun toString(): String = "FunctionTemplate($name)"
}

/** A template together with the values of its splice parameters: everything needed to generate a declaration. */
public class TemplateInstance internal constructor(
  public val template: FunctionTemplate,
  public val name: String,
  public val splices: Map<String, Any?>,
) {
  override fun toString(): String = "TemplateInstance($name from ${template.name}, splices=$splices)"
}

private fun checkSpliceValue(parameter: TParameter, value: Any?) {
  val type = parameter.type
  if (value == null) {
    require(type.isNullable) { "Splice '${parameter.name}' is not nullable, but null was provided" }
    return
  }
  val classId = (type as? TType.Class)?.classId
  val ok = when (classId) {
    "beverc/FunctionRef" -> value is beverc.FunctionRef
    "beverc/ExprRef" -> value is beverc.ExprRef
    "beverc/ExprListRef" -> value is beverc.ExprListRef
    "beverc/TypeRef" -> value is beverc.TypeRef
    "beverc/FieldRef" -> value is beverc.FieldRef
    "kotlin/String" -> value is String
    "kotlin/Int" -> value is Int
    "kotlin/Long" -> value is Long
    "kotlin/Short" -> value is Short
    "kotlin/Byte" -> value is Byte
    "kotlin/Char" -> value is Char
    "kotlin/Boolean" -> value is Boolean
    "kotlin/Float" -> value is Float
    "kotlin/Double" -> value is Double
    else -> false
  }
  require(ok) {
    "Splice '${parameter.name}' of type $classId cannot be bound to ${value::class.qualifiedName} value '$value'"
  }
}
