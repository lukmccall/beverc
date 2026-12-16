package beverc.plugin.fir

import beverc.plugin.dsl.context.MemberContext
import beverc.plugin.dsl.spec.SupertypeSpec
import beverc.plugin.selection.findClassByName
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.constructType
import org.jetbrains.kotlin.fir.types.renderReadable
import org.jetbrains.kotlin.name.StandardClassIds

internal class SupertypeCollector(
  private val context: MemberContext,
  resolvedSupertypes: List<FirResolvedTypeRef>,
) {
  private val resolved = resolvedSupertypes.map { it.coneType }
  val types = mutableListOf<ConeKotlinType>()
  val problems = mutableListOf<String>()

  fun addNamed(spec: SupertypeSpec.Named) {
    val name = spec.fqName
    val symbol = context
      .session
      .findClassByName<FirRegularClassSymbol>(name)
    if (symbol == null) {
      problems += "supertypes(\"$name\"): class $name is not available in this compilation"
      return
    }

    val arguments = spec.typeArguments(context)
    val expected = symbol.typeParameterSymbols.size
    if (arguments.size != expected) {
      problems += "supertypes(\"$name\"): $name has $expected type parameter(s), got ${arguments.size} type argument(s)"
      return
    }

    val type = symbol.constructType(arguments.toTypedArray(), isMarkedNullable = false)
    add(type, symbol)
  }

  fun add(
    type: ConeKotlinType,
    symbol: FirRegularClassSymbol? = type.classId?.toSymbol(context.session) as? FirRegularClassSymbol,
  ) {
    val id = type.classId
    if (id == StandardClassIds.Any) return

    val existing = resolved.firstOrNull { it.classId == id } ?: types.firstOrNull { it.classId == id }
    if (existing != null) {
      if (!existing.typeArguments.contentEquals(type.typeArguments)) {
        problems += "cannot add supertype ${type.renderReadable()}: the class already has ${existing.renderReadable()}"
      }
      return
    }

    // A superclass would require a constructor call that the selected class doesn't make.
    if (symbol?.classKind != ClassKind.INTERFACE) {
      problems += "cannot add supertype ${type.renderReadable()}: only interfaces can be added"
      return
    }

    types += type
  }
}
