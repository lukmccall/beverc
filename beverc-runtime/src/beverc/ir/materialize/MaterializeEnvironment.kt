package beverc.ir.materialize

import beverc.internal.toVariance
import beverc.ir.BevercTemplateException
import beverc.ir.IrSignatures
import beverc.ir.SymbolCache
import beverc.model.TAccessor
import beverc.model.TCallee
import beverc.model.TType
import beverc.model.TTypeArgument
import beverc.plugin.findClassByName
import org.jetbrains.kotlin.backend.common.extensions.DeclarationFinder
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrReturn
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStatementOriginImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.types.impl.IrStarProjectionImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isNullableNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.types.typeWithArguments
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.isSubtypeOf
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * Where a template is materialized: the declaration that gets it ([scopeFunction], the function whose parameters,
 * type parameters and receiver the template sees, null in a field initializer; [scopeParent], the parent of the
 * declarations it creates) and the symbols of the compilation. It gives the helpers that depend on neither the
 * template nor a scope of its body: types, symbols, overload resolution, accessibility, failures.
 *
 * [description] says what is materialized where, for the failure messages.
 */
internal class MaterializeEnvironment(
  val context: IrPluginContext,
  private val scopeFunction: IrFunction?,
  scopeParent: IrDeclarationParent,
  private val description: String,
) {
  val finder: DeclarationFinder = context.finderForBuiltins()
  val builtIns = context.irBuiltIns
  val factory = context.irFactory

  /** The function the template is applied to; templates using its parameters / name need one. */
  val function: IrFunction
    get() = scopeFunction ?: fail("this template uses the parameters or the name of a function, but is applied outside of one")

  /** The class declaring the function / field: `This`. Also set for static members (no dispatch receiver). */
  val ownerClass: IrClass? = scopeParent as? IrClass ?: (scopeParent as? IrDeclaration)?.parentClassOrNull

  /** The regular parameters of the function the template is applied to. */
  val regularParameters: List<IrValueParameter> =
    scopeFunction?.parameters.orEmpty().filter { it.kind == IrParameterKind.Regular }

  private val symbols = SymbolCache.of(scopeParent)

  fun fail(message: String): Nothing = throw BevercTemplateException("beverc: cannot apply $description: $message")

  // ------------------------------------------------------------------------------------------------ helpers

  /**
   * Removes what the unrolling and pruning leave behind: pure `Unit` statements and empty statement blocks, and
   * flattens statement blocks that declare no variables (their scope is irrelevant).
   */
  fun tidy(statements: List<IrStatement>): List<IrStatement> {
    val flat = statements.flatMap { statement ->
      when (statement) {
        is IrGetObjectValue if statement.type.isUnit() -> emptyList()
        is IrBlock if statement !is IrReturnableBlock && statement.origin == null && statement.type.isUnit() &&
          statement.statements.none { it is IrVariable } -> tidy(statement.statements)

        else -> listOf(statement)
      }
    }
    // `val x = e; return x` -> `return e` (typical after a loop or an `if` was pruned away): nothing can
    // refer to `x` before its declaration, and nothing after the `return` runs.
    val result = mutableListOf<IrStatement>()
    var i = 0
    while (i < flat.size) {
      val variable = flat[i] as? IrVariable
      val next = flat.getOrNull(i + 1) as? IrReturn
      val initializer = variable?.initializer
      if (variable != null && !variable.isVar && initializer != null && next != null &&
        (next.value as? IrGetValue)?.symbol == variable.symbol
      ) {
        result += IrReturnImpl(next.startOffset, next.endOffset, next.type, next.returnTargetSymbol, initializer)
        i += 2
      } else {
        result += flat[i]
        i++
      }
    }
    return result
  }

  // ------------------------------------------------------------------------------------------------ types

  fun type(t: TType): IrType {
    val base: IrType = when (t) {
      is TType.Class -> classSymbol(t.classId).typeWithArguments(t.arguments.map(::typeArgument))
      is TType.TypeParameter -> scopeFunction?.typeParameters?.getOrNull(t.index)?.defaultType
        ?: fail("unknown type parameter #${t.index}")
      is TType.This -> ownerClass?.defaultType ?: fail("`This` can only be used in functions declared in a class")
      is TType.Named -> namedClass(t.fqName).typeWithArguments(t.arguments.map(::typeArgument))
      // A value of a target-only class whose precise type is not known statically.
      is TType.Dynamic -> builtIns.anyNType
    }
    return if (t.isNullable) base.makeNullable() else base
  }

  private fun typeArgument(a: TTypeArgument): IrTypeArgument = when (a) {
    TTypeArgument.Star -> IrStarProjectionImpl
    is TTypeArgument.Projection -> makeTypeProjection(type(a.type), a.variance.toVariance())
  }

  /** Conservative class-level check (type arguments and type parameters are not checked). */
  fun isAssignable(from: IrType, to: IrType): Boolean {
    val toClass = to.classOrNull ?: return true
    if (from.isNothing()) return true
    // `null` fits only where null is allowed.
    if (from.isNullableNothing()) return to.isMarkedNullable()
    if (from.isMarkedNullable() && !to.isMarkedNullable()) return false
    val fromClass = from.classOrNull ?: return true
    return fromClass == toClass || from.isSubtypeOfClass(toClass)
  }

  /** A cast that cannot fail: the argument's type is already a subtype of the target type. */
  fun isStaticUpcast(from: IrType, to: IrType): Boolean {
    if (to.classOrNull == null || from.classOrNull == null) return false
    // The compiler's own subtyping, type arguments included (`Class<Player>` <: `Class<out SharedObject>`).
    return from.isSubtypeOf(to, typeSystem)
  }

  private val typeSystem by lazy { IrTypeSystemContextImpl(builtIns) }

  // ------------------------------------------------------------------------------------------------ symbols

  fun classSymbol(classId: String): IrClassSymbol = symbols.classes.getOrPut(classId) {
    finder.findClass(ClassId.fromString(classId))
      ?: fail("class $classId is not available in this compilation (is the library declaring it on the classpath?)")
  }

  fun namedClass(fqName: String): IrClassSymbol =
    findNamedClass(fqName) ?: fail("class '$fqName' is not available in this compilation")

  fun findNamedClass(fqName: String): IrClassSymbol? {
    // Not `getOrPut`: it would look up a name that has no class again on every call.
    val namedClasses = symbols.namedClasses
    if (fqName in namedClasses) return namedClasses[fqName]
    return finder.findClassByName(fqName).also { namedClasses[fqName] = it }
  }

  fun callable(callee: TCallee): IrSimpleFunctionSymbol = symbols.callables.getOrPut(callee) {
    when (callee) {
      is TCallee.Builtin -> builtinFunctions()
        .firstOrNull { it.owner.name.asString() == callee.name && IrSignatures.of(it.owner) == callee.signature }
        ?: fail("IR builtin ${callee.name}(${callee.signature}) is not available")
      is TCallee.Callable -> {
        val id = CallableId(
          FqName(callee.packageFqName),
          callee.className?.let(::FqName),
          Name.guessByFirstCharacter(callee.name),
        )
        val candidates: List<IrSimpleFunctionSymbol> = when (callee.accessor) {
          TAccessor.FUNCTION -> finder.findFunctions(id).toList()
          TAccessor.GETTER -> finder.findProperties(id).mapNotNull { it.owner.getter?.symbol }
          TAccessor.SETTER -> finder.findProperties(id).mapNotNull { it.owner.setter?.symbol }
        }
        candidates.firstOrNull { IrSignatures.of(it.owner) == callee.signature }
          ?: fail(
            "cannot resolve ${callee.accessor.name.lowercase()} $id with signature ${callee.signature}; " +
                "candidates: ${candidates.map { IrSignatures.of(it.owner) }}"
          )
      }
    }
  }

  private fun builtinFunctions(): List<IrSimpleFunctionSymbol> = with(builtIns) {
    buildList {
      addAll(
        listOf(
          this@with.eqeqSymbol,
          this@with.eqeqeqSymbol,
          this@with.checkNotNullSymbol,
          this@with.andandSymbol,
          this@with.ororSymbol,
          this@with.noWhenBranchMatchedExceptionSymbol,
          this@with.illegalArgumentExceptionSymbol,
          this@with.throwCceSymbol,
          this@with.throwIseSymbol,
          this@with.dataClassArrayMemberHashCodeSymbol,
          this@with.dataClassArrayMemberToStringSymbol,
        )
      )
      addAll(this@with.lessFunByOperandType.values)
      addAll(this@with.lessOrEqualFunByOperandType.values)
      addAll(this@with.greaterFunByOperandType.values)
      addAll(this@with.greaterOrEqualFunByOperandType.values)
      addAll(this@with.ieee754equalsFunByOperandType.values)
    }
  }

  fun origin(name: String?): IrStatementOrigin? = name?.let(::IrStatementOriginImpl)

  fun declarationOrigin(name: String?): IrDeclarationOrigin = when (name) {
    "IR_TEMPORARY_VARIABLE" -> IrDeclarationOrigin.IR_TEMPORARY_VARIABLE
    "FOR_LOOP_ITERATOR" -> IrDeclarationOrigin.FOR_LOOP_ITERATOR
    "FOR_LOOP_VARIABLE" -> IrDeclarationOrigin.FOR_LOOP_VARIABLE
    "FOR_LOOP_IMPLICIT_VARIABLE" -> IrDeclarationOrigin.FOR_LOOP_IMPLICIT_VARIABLE
    "CATCH_PARAMETER" -> IrDeclarationOrigin.CATCH_PARAMETER
    else -> IrDeclarationOrigin.DEFINED
  }

  // ------------------------------------------------------------------------------------------------ access

  /** The class of [receiver], whose members a by-name access looks up. */
  fun receiverClass(receiver: IrExpression, name: String): IrClass {
    val symbol = receiver.type.classOrNull ?: fail(
      "cannot access member '$name' on a value of type ${receiver.type.render()}: its class is unknown; " +
          "give it a mirror or `This` type, or use castTo(\"...\")"
    )
    return symbol.owner
  }

  fun isAccessible(member: IrDeclarationWithVisibility, owner: IrClass): Boolean =
    member.visibility != DescriptorVisibilities.PRIVATE || owner == ownerClass

  fun checkAccessible(member: IrDeclarationWithVisibility, owner: IrClass, what: String) {
    if (!isAccessible(member, owner)) fail("$what is private in ${owner.name} and not accessible from '${function.name}'")
  }
}
