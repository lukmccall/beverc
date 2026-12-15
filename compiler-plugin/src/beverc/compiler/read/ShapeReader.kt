package beverc.compiler.read

import beverc.compiler.BevercNames
import beverc.compiler.read.type.TypeContext
import beverc.model.ClassShape
import beverc.model.ConstructorShape
import beverc.model.MemberShape
import beverc.model.TClassKind
import beverc.model.TModality
import beverc.model.TParameter
import beverc.model.TType
import beverc.model.TValueSymbol
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isAny
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.primaryConstructor

/** Reads a `@Shape` class into a [ClassShape]: declarations and signatures only, bodies are ignored. */
internal class ShapeReader(private val shape: IrClass) {
  private val types = TypeContext(typeParameters = shape.typeParameters, "shape '${shape.name}'")

  fun read(): ClassShape {
    val kind = when (shape.kind) {
      ClassKind.CLASS -> TClassKind.CLASS
      ClassKind.INTERFACE -> TClassKind.INTERFACE
      ClassKind.OBJECT -> TClassKind.OBJECT
      else -> fail(shape, "shapes must be classes, interfaces or objects")
    }

    if (shape.parent !is IrFile) {
      fail(shape, "shapes must be top-level declarations")
    }

    if (shape.isInner || shape.isData || shape.isValue || shape.isFun) {
      fail(shape, "inner, data, value or fun interface shapes")
    }

    val primary = shape.primaryConstructor
    val constructors = shape
      .declarations
      .filterIsInstance<IrConstructor>()
      .map { constructor ->
        ConstructorShape(
          visibility = visibility(constructor.visibility),
          isPrimary = constructor == primary,
          parameters = constructor.parameters
            .filter { it.kind == IrParameterKind.Regular }
            .map(::parameter)
        )
      }

    val members = shape
      .declarations
      .mapNotNull { declaration ->
        return@mapNotNull when (declaration) {
          is IrProperty -> {
            if (declaration.isFakeOverride) {
              null
            } else property(declaration)
          }

          is IrSimpleFunction -> {
            if (declaration.isFakeOverride || declaration.correspondingPropertySymbol != null) null else function(
              declaration
            )
          }

          is IrConstructor -> {
            null
          }

          is IrClass -> {
            fail(declaration, "nested classes in shapes")
          }

          else -> {
            fail(declaration, "this declaration in a shape")
          }
        }
      }

    return ClassShape(
      name = shape.name.asString(),
      kind = kind,
      visibility = visibility(shape.visibility),
      isOpen = kind == TClassKind.CLASS && shape.modality == Modality.OPEN,
      typeParameters = shape.typeParameters.map(types::typeParameter),
      supertypes = shape.superTypes.filterNot { it.isAny() }.map { types.type(it, shape) },
      constructors = constructors,
      members = members,
    )
  }

  private fun property(property: IrProperty): MemberShape.Property {
    val getter = property.getter
      ?: fail(property, "shape property '${property.name}' without a getter")

    if (getter.parameters.any { it.kind == IrParameterKind.ExtensionReceiver || it.kind == IrParameterKind.Context }) {
      fail(property, "extension or context properties in shapes")
    }

    if (getter.typeParameters.isNotEmpty()) {
      fail(property, "generic properties in shapes")
    }

    return MemberShape.Property(
      name = property.name.asString(),
      visibility = visibility(property.visibility),
      modality = modality(property.modality),
      isOverride = getter.overriddenSymbols.isNotEmpty(),
      type = types.type(getter.returnType, property),
      isVar = property.isVar,
    )
  }

  private fun function(function: IrSimpleFunction): MemberShape.Function {
    if (function.typeParameters.isNotEmpty()) {
      fail(function, "shape functions with their own type parameters")
    }

    if (function.isSuspend) {
      fail(function, "suspend functions in shapes")
    }

    if (function.parameters.any { it.kind == IrParameterKind.Context }) {
      fail(function, "context parameters in shapes")
    }

    return MemberShape.Function(
      name = function.name.asString(),
      visibility = visibility(function.visibility),
      modality = modality(function.modality),
      isOverride = function.overriddenSymbols.isNotEmpty(),
      isOperator = function.isOperator,
      isInfix = function.isInfix,
      isExternal = function.isExternal,
      receiverType = function.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
        ?.let { types.type(it.type, it) },
      parameters = function.parameters.filter { it.kind == IrParameterKind.Regular }.map(::parameter),
      returnType = types.type(function.returnType, function),
    )
  }

  private fun parameter(p: IrValueParameter): TParameter {
    if (p.defaultValue != null) {
      fail(p, "default values in shapes (declare the parameter without one)")
    }

    val isParameterSplice = (p.varargElementType?.classOrNull?.owner?.classId) == BevercNames.PARAMETER_SPLICE_CLASS_ID
    return if (isParameterSplice) {
      // `vararg name: ParameterSplice`: where the plugin's parameters go.
      val marker = TType.Class(
        classId = BevercNames.PARAMETER_SPLICE_CLASS_ID.asString(),
        arguments = emptyList(),
        isNullable = false
      )

      TParameter(
        symbol = TValueSymbol(p.name.asString()),
        type = marker,
        isSplice = true,
        varargElementType = null,
        isCrossinline = false,
        isNoinline = false,
        defaultValue = null
      )
    } else {
      TParameter(
        symbol = TValueSymbol(p.name.asString()),
        type = types.type(p.type, p),
        isSplice = false,
        varargElementType = p.varargElementType?.let { types.type(it, p) },
        isCrossinline = p.isCrossinline,
        isNoinline = p.isNoinline,
        defaultValue = null,
      )
    }
  }

  private fun modality(modality: Modality): TModality = when (modality) {
    Modality.ABSTRACT -> TModality.ABSTRACT
    Modality.OPEN -> TModality.OPEN
    else -> TModality.FINAL
  }
}
