package beverc.compiler.read.element.call

import beverc.compiler.BevercNames
import beverc.compiler.isFileFacade
import beverc.compiler.read.checkAvailableInTarget
import beverc.compiler.read.element.ElementReader
import beverc.compiler.read.element.ReadContext
import beverc.compiler.read.fail
import beverc.ir.IrSignatures
import beverc.model.TAccessor
import beverc.model.TCallee
import beverc.model.expr.TExpr
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.resolveFakeOverrideMaybeAbstract

/**
 * A call of a function, getter or setter. Calls of beverc intrinsics and mirror members are read by the
 * [SpecialCallReader]s; any other call becomes a [TExpr.Call] of the same function in the target compilation.
 */
internal data object CallReader : ElementReader<IrCall>(IrCall::class.java) {
  override fun read(element: IrCall, context: ReadContext): TExpr {
    element.failIfTrue("super call") { superQualifierSymbol != null }

    val declared = element.symbol.owner
    // Fake overrides only exist in the class hierarchy seen by this compilation; refer to the real declaration.
    val target = declared.resolveFakeOverrideMaybeAbstract() ?: declared

    val specialExp = SpecialCallReader.readSpecial(
      call = element,
      target = target,
      context = context
    )
    if (specialExp != null) {
      return specialExp
    }

    element.failIfTrue("calls to other templates") {
      target.hasAnnotation(BevercNames.TEMPLATE_ANNOTATION)
    }

    // Arguments first: problems with captured receivers are more precise than with the callee.
    val arguments = element.arguments.map { it?.let(context::expr) }
    val callee = callee(target, element)
    val typeArguments = element.typeArguments.map {
      context.type(it ?: fail(element, "call without inferred type arguments"), element)
    }

    return TExpr.Call(
      callee = callee,
      typeArguments = typeArguments,
      arguments = arguments,
      type = context.type(element.type, element),
      origin = element.origin?.debugName,
    )
  }

  /** A builtin operator (`EQEQ`, `LT0`, ...), or a callable by package, class, name and signature. */
  private fun callee(function: IrSimpleFunction, at: IrElement): TCallee {
    val parent = function.parent
    if (parent is IrPackageFragment && parent.packageFqName == IrBuiltIns.KOTLIN_INTERNAL_IR_FQN) {
      return TCallee.Builtin(
        name = function.name.asString(),
        signature = IrSignatures.of(function)
      )
    }

    val property = function.correspondingPropertySymbol?.owner
    checkAvailableInTarget(property ?: function, at)

    val accessor = when {
      property == null -> TAccessor.FUNCTION
      property.getter == function -> TAccessor.GETTER
      else -> TAccessor.SETTER
    }
    val (packageFqName, className) = container(parent, at)

    return TCallee.Callable(
      packageFqName = packageFqName,
      className = className,
      name = (property?.name ?: function.name).asString(),
      accessor = accessor,
      signature = IrSignatures.of(function),
    )
  }

  /** (package, relative class name) of a callable container; file facades are transparent. */
  private fun container(parent: IrDeclarationParent, at: IrElement): Pair<String, String?> {
    return when (parent) {
      is IrClass if parent.isFileFacade -> container(parent.parent, at)
      is IrClass -> {
        val classId = parent.classId
          ?: fail(at, "local class ${parent.name}")
        classId.packageFqName.asString() to classId.relativeClassName.asString()
      }

      is IrPackageFragment -> parent.packageFqName.asString() to null
      else -> fail(at, "call of a local declaration")
    }
  }
}
