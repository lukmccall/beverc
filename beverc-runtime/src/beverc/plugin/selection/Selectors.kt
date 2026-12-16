package beverc.plugin.selection

import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.extensions.predicate.LookupPredicate
import org.jetbrains.kotlin.fir.extensions.predicateBasedProvider
import org.jetbrains.kotlin.fir.symbols.impl.FirClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.name.FqName

internal sealed class ClassSelector {
  class Annotated(
    val annotation: FqName,
    val where: (ClassInfo) -> Boolean
  ) : ClassSelector() {
    val predicate = LookupPredicate.create { annotated(annotation) }
  }

  class Named(val fqName: String) : ClassSelector()

  class Matching(val predicate: (ClassInfo) -> Boolean) : ClassSelector()

  fun matches(session: FirSession, owner: FirClassSymbol<*>): Boolean {
    return when (this) {
      is Annotated -> session.predicateBasedProvider.matches(predicate, owner) && where(owner.toClassInfo())
      is Named -> owner.classId.asSingleFqName().asString() == fqName || owner.classId.asString() == fqName
      is Matching -> predicate(owner.toClassInfo())
    }
  }

  fun candidates(session: FirSession): List<FirClassSymbol<*>> {
    return when (this) {
      is Annotated ->
        session.predicateBasedProvider.getSymbolsByPredicate(predicate).filterIsInstance<FirClassSymbol<*>>()

      is Named -> listOfNotNull(session.findClassByName<FirClassSymbol<*>>(fqName))
      is Matching -> emptyList() // rejected when the plugin is built
    }
  }

  fun matches(irClass: IrClass): Boolean {
    return when (this) {
      // Local classes have no ClassInfo, so `where` cannot exclude them.
      is Annotated -> irClass.hasAnnotation(annotation) && (irClass.classId == null || where(irClass.toClassInfo()))
      is Named -> irClass.kotlinFqName.asString() == fqName || irClass.classId?.asString() == fqName
      is Matching -> irClass.classId != null && predicate(irClass.toClassInfo())
    }
  }
}

internal sealed class FunctionSelector {
  class Annotated(val annotation: FqName) : FunctionSelector() {
    val predicate = LookupPredicate.create { annotated(annotation) }
  }

  class Named(val fqName: String) : FunctionSelector()

  fun matches(function: IrSimpleFunction): Boolean {
    return when (this) {
      is Annotated -> function.hasAnnotation(annotation)
      is Named -> function.kotlinFqName.asString() == fqName
    }
  }

  fun matches(session: FirSession, function: FirNamedFunctionSymbol): Boolean {
    return when (this) {
      is Annotated -> session.predicateBasedProvider.matches(predicate, function)
      is Named -> function.callableId.asSingleFqName().asString() == fqName
    }
  }
}
