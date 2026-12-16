package beverc.plugin.dsl.context

import beverc.plugin.selection.ClassInfo
import beverc.plugin.selection.findClassInfo
import beverc.plugin.selection.toClassInfo
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.resolve.defaultType
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.constructStarProjectedType
import org.jetbrains.kotlin.name.ClassId

/** Information about the class a member is being generated into (FIR phase). */
public class MemberContext internal constructor(
  public val session: FirSession,
  public val owner: FirClassSymbol<*>
) {
  public val classId: ClassId
    get() = owner.classId

  public val className: String
    get() = classId.shortClassName.asString()

  /**
   * The owner with its own type parameters (`Box<T>`). Use this in the owner's supertypes and members.
   * Use [ownerStarProjectedType] in nested, companion and top-level classes.
   */
  public val ownerType: ConeKotlinType
    get() = owner.defaultType()

  /** The owner with star projections (`Box<*>`). For non-generic classes this equals [ownerType]. */
  public val ownerStarProjectedType: ConeKotlinType
    get() = owner.constructStarProjectedType()

  /** The name and declared members of the owner class. */
  public val classInfo: ClassInfo by lazy { owner.toClassInfo() }

  /** Looks up any class of the compilation (sources or libraries) by fully qualified name. */
  public fun findClass(fqName: String): ClassInfo? {
    return session.findClassInfo(fqName)
  }
}
