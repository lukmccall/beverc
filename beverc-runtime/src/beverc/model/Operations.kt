package beverc.model

import beverc.model.expr.TExpr
import kotlinx.serialization.Serializable

@Serializable
public enum class TConstKind { NULL, BOOLEAN, CHAR, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, STRING }

/** Operations represented by [TExpr.Dynamic]. */
@Serializable
public enum class TDynamicOp {
  /** `receiver.name` */
  GET_MEMBER,

  /** `receiver.name = arguments[0]` */
  SET_MEMBER,

  /** `receiver.name(arguments)` */
  CALL_MEMBER,

  /** top-level / static function `name(arguments)` */
  CALL_FUNCTION,

  /** top-level property `name` */
  GET_PROPERTY,

  /** constructor of class `name` */
  NEW_INSTANCE,

  /** the object `name` */
  GET_OBJECT,

  /** `receiver is name` */
  IS_INSTANCE,

  /** `receiver as name` */
  CAST,

  /** A call of the [beverc.FunctionRef] spliced as `name` (with `receiver` for members and extensions). */
  CALL_REF,

  /** The [beverc.ExprRef] spliced as `name`, inserted (copied) here. */
  REF_GET,

  /** Assignment of `arguments[0]` to the value the [beverc.ExprRef] `name` refers to. */
  REF_SET,

  /** The [beverc.ExprListRef] `name` expanded into arguments (only inside varargs and by-name calls). */
  LIST_SPREAD,

  /** The [beverc.ExprListRef] `name` as statements. */
  LIST_RUN,

  /** `T::class.java` of the [beverc.TypeRef] `name`. */
  TYPE_JAVA_CLASS,

  /** `receiver` cast to the [beverc.TypeRef] `name`, unless it already has exactly that type. */
  COERCE,

  /** The [beverc.FieldRef] `name`, read (from `receiver`, unless static). */
  FIELD_GET,

  /** The [beverc.FieldRef] `name` assigned `arguments[0]`. */
  FIELD_SET,
}

/** Facts about the target function available through [TExpr.TargetInfo]. */
@Serializable
public enum class TTargetInfo { NAME, PARAMETER_COUNT, HAS_ANNOTATION }

/** Facts about a parameter available through [TExpr.ParameterInfo] in an unrolled block. */
@Serializable
public enum class TParameterInfo { NAME, INDEX, VALUE, HAS_ANNOTATION, IS_SUBTYPE_OF }
