package beverc.plugin.dsl

import beverc.plugin.firSymbol
import beverc.plugin.isGeneratedWith
import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.findClassInfo
import beverc.plugin.selection.toClassInfo
import beverc.plugin.siblingOrigin
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.scopes.impl.toConeType
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeStarProjection
import org.jetbrains.kotlin.fir.types.constructType
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.companionObject
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.name.ClassId

/** Information about the class a member is being generated into (FIR phase). */
public class MemberContext internal constructor(public val session: FirSession, public val owner: FirClassSymbol<*>) {
  public val classId: ClassId get() = owner.classId
  public val className: String get() = owner.classId.shortClassName.asString()

  /**
   * The type of the owner class with its own type parameters as arguments (`Box<T>`). Only valid where those are in
   * scope: in its supertypes and members. Use [ownerStarProjectedType] in nested, companion and top-level classes.
   */
  public val ownerType: ConeKotlinType
    get() = owner.constructType(owner.typeParameterSymbols.map { it.toConeType() }.toTypedArray(), isMarkedNullable = false)

  /** The type of the owner class with star projections (`Box<*>`); the same as [ownerType] for a non-generic class. */
  public val ownerStarProjectedType: ConeKotlinType
    get() = owner.constructType(owner.typeParameterSymbols.map { ConeStarProjection }.toTypedArray(), isMarkedNullable = false)

  /** The owner class: its name and declared members. */
  public val classInfo: ClassInfo by lazy { owner.toClassInfo() }

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? = session.findClassInfo(fqName)
}

/** The function a sibling is generated for, in the FIR phase. */
public class SiblingContext internal constructor(
  public val session: FirSession,
  public val owner: FirClassSymbol<*>,
  /** The selected function. */
  public val original: FirNamedFunctionSymbol,
)

/**
 * The class a rule selected, in the IR phase: the context of the bodies of declarations generated for it, and of
 * `ir { }` blocks.
 */
public class IrClassContext internal constructor(
  /** The selected class, e.g. the `@Described` class (not the nested class generated into it). */
  public val owner: IrClass,
  public val pluginContext: IrPluginContext,
) {
  public val className: String get() = owner.name.asString()
  public val classInfo: ClassInfo by lazy { owner.toClassInfo() }

  /** A nested class of [owner], generated or written by the user. */
  public fun nestedClass(name: String): IrClass? =
    owner.declarations.asSequence().filterIsInstance<IrClass>().firstOrNull { it.name.asString() == name }

  /** The companion of [owner], generated or written by the user. */
  public val companion: IrClass? get() = owner.companionObject()

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? = pluginContext.findClassInfo(fqName)
}

/** Information about a function whose body is being replaced (IR phase). */
public class BodyContext internal constructor(public val function: IrSimpleFunction, public val pluginContext: IrPluginContext) {
  public val functionName: String get() = function.name.asString()
  public val className: String? get() = (function.parent as? IrClass)?.name?.asString()
  public val fqName: String get() = function.kotlinFqName.asString()

  /** The class declaring the function, if it is a member. */
  public val classInfo: ClassInfo? by lazy { (function.parent as? IrClass)?.toClassInfo() }

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? = pluginContext.findClassInfo(fqName)

  /**
   * The member a `sibling(...)` rule generated for [function] (with [key], if given), or `null`. Pass it to a
   * template as `functionRef(...)` to call exactly that function.
   */
  public fun generatedSibling(key: GeneratedDeclarationKey? = null): IrSimpleFunction? {
    val owner = function.parent as? IrClass ?: return null
    val original = function.firSymbol ?: return null
    return owner.functions.firstOrNull { sibling ->
      sibling.origin is IrDeclarationOrigin.GeneratedByPlugin &&
        (key == null || sibling.isGeneratedWith(key)) && sibling.siblingOrigin?.original == original
    }
  }

  /** When [function] is a generated sibling: the function it was generated for. */
  public val generatedFrom: IrSimpleFunction? by lazy {
    val original = function.siblingOrigin?.original ?: return@lazy null
    (function.parent as? IrClass)?.functions?.firstOrNull { it.firSymbol == original }
  }
}
