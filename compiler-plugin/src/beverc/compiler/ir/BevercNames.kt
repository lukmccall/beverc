package beverc.compiler.ir

import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName

/** Names of the beverc API the compiler plugin recognizes (`beverc-runtime`, package `beverc`). */
internal object BevercNames {
  val TEMPLATE_ANNOTATION = FqName("beverc.Template")
  val SPLICE_ANNOTATION = FqName("beverc.Splice")
  val THIS_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.This"))
  val DYNAMIC_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.Dynamic"))
  val MIRROR_ANNOTATION = FqName("beverc.Mirror")
  val TEMPLATE_PARAMETER_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.TemplateParameter"))
  val TARGET_FUNCTION_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.TargetFunction"))
  val TARGET_FUNCTION = FqName("beverc.targetFunction")
  val FUNCTION_REF_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.FunctionRef"))
  val EXPR_REF_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.ExprRef"))
  val EXPR_LIST_REF_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.ExprListRef"))
  val TYPE_REF_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.TypeRef"))
  val FIELD_REF_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.FieldRef"))

  /** Splice handles: IR handed over by the plugin, captured as splices and never materialized as types. */
  val HANDLE_CLASS_IDS = setOf(FUNCTION_REF_CLASS_ID, EXPR_REF_CLASS_ID, EXPR_LIST_REF_CLASS_ID, TYPE_REF_CLASS_ID, FIELD_REF_CLASS_ID)

  /** Class ids of the types a splice may have: handles, primitives and `String`. */
  val SPLICEABLE_TYPES: Set<String> = HANDLE_CLASS_IDS.mapTo(HashSet()) { it.asString() } + setOf(
    "kotlin/String", "kotlin/Int", "kotlin/Long", "kotlin/Short", "kotlin/Byte",
    "kotlin/Char", "kotlin/Boolean", "kotlin/Float", "kotlin/Double",
  )
  val BEVERC_PACKAGE = FqName("beverc")
  val TEMPLATE_INTRINSIC = FqName("beverc.template")
  val ARG_INTRINSIC = FqName("beverc.arg")
  val TYPE_ARGS_INTRINSIC = FqName("beverc.typeArgs")
  val DECODE_FUNCTION_PACKAGE = FqName("beverc.internal")
  const val DECODE_FUNCTION_NAME = "decodeFunctionTemplate"
  const val DECODE_LAMBDA_NAME = "decodeLambdaTemplate"
  val SHAPE_ANNOTATION = FqName("beverc.Shape")
  val TEMPORARY_INTRINSIC = FqName("beverc.temporary")
  val PARAMETER_SPLICE_CLASS_ID: ClassId = ClassId.topLevel(FqName("beverc.ParameterSplice"))
  val SHAPE_INTRINSIC = FqName("beverc.shape")

  /** `MembersBuilder.supertypes`, the DSL function whose `KClass` overload is rewritten to the `String` one. */
  val SUPERTYPES_FUNCTION = FqName("beverc.plugin.MembersBuilder.supertypes")
  const val DECODE_SHAPE_NAME = "decodeClassShape"
}
