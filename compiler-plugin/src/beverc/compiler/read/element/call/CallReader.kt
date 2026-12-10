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
import beverc.model.TExpr
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.resolveFakeOverrideMaybeAbstract

/**
 * A call of a function, getter or setter. Calls of beverc intrinsics and mirror members are read by the
 * [SpecialCallReader]s; any other call becomes a [TExpr.Call] of the same function in the target compilation.
 */
internal data object CallReader : ElementReader<IrCall>(IrCall::class.java) {
  override fun read(element: IrCall, context: ReadContext): TExpr {
    if (element.superQualifierSymbol != null) fail(element, "super calls")
    val declared = element.symbol.owner
    // Fake overrides only exist in the class hierarchy seen by this compilation; refer to the real declaration.
    val target = declared.resolveFakeOverrideMaybeAbstract() ?: declared
    if (target.kotlinFqName == BevercNames.TEMPORARY_INTRINSIC) {
      fail(element, "temporary() is only allowed as the initializer of a local `val`")
    }
    for (reader in SpecialCallReader.ALL) {
      reader.read(element, target, context)?.let { return it }
    }
    if (target.hasAnnotation(BevercNames.TEMPLATE_ANNOTATION)) fail(element, "calls to other templates")
    // Arguments first: problems with captured receivers are more precise than with the callee.
    val arguments = element.arguments.map { it?.let(context::expr) }
    return TExpr.Call(
      callee = callee(target, element, context),
      typeArguments = element.typeArguments.map {
        context.type(it ?: fail(element, "call without inferred type arguments"), element)
      },
      arguments = arguments,
      type = context.type(element.type, element),
      origin = element.origin?.debugName,
    )
  }

  /** A builtin operator (`EQEQ`, `LT0`, ...), or a callable by package, class, name and signature. */
  private fun callee(function: IrSimpleFunction, at: IrElement, context: ReadContext): TCallee {
    val parent = function.parent
    if (parent is IrPackageFragment && parent.packageFqName == IrBuiltIns.KOTLIN_INTERNAL_IR_FQN) {
      return TCallee.Builtin(function.name.asString(), IrSignatures.of(function))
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
  private fun container(parent: IrDeclarationParent, at: IrElement): Pair<String, String?> = when {
    parent is IrClass && parent.isFileFacade -> container(parent.parent, at)
    parent is IrClass -> {
      val classId = parent.classId ?: fail(at, "local class ${parent.name}")
      classId.packageFqName.asString() to classId.relativeClassName.asString()
    }
    parent is IrPackageFragment -> parent.packageFqName.asString() to null
    else -> fail(at, "call of a local declaration")
  }
}
