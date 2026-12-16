package beverc.ir.materialize.call

import beverc.ir.IrSignatures
import beverc.ir.materialize.MaterializeContext
import beverc.ir.materialize.findNamedClass
import beverc.model.ClassNames
import beverc.model.TAccessor
import beverc.model.TCallee
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

internal fun MaterializeContext.callable(callee: TCallee): IrSimpleFunctionSymbol {
  return symbols.getOrPutCallable(callee) { findBySignature(callee) }
}

/** Resolve a call the compiler already selected when it read the template. */
private fun MaterializeContext.findBySignature(callee: TCallee): IrSimpleFunctionSymbol =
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

private fun MaterializeContext.builtinFunctions(): List<IrSimpleFunctionSymbol> = buildList {
  with(builtIns) {
    add(eqeqSymbol)
    add(eqeqeqSymbol)
    add(checkNotNullSymbol)
    add(andandSymbol)
    add(ororSymbol)
    add(noWhenBranchMatchedExceptionSymbol)
    add(illegalArgumentExceptionSymbol)
    add(throwCceSymbol)
    add(throwIseSymbol)
    add(dataClassArrayMemberHashCodeSymbol)
    add(dataClassArrayMemberToStringSymbol)
    addAll(lessFunByOperandType.values)
    addAll(lessOrEqualFunByOperandType.values)
    addAll(greaterFunByOperandType.values)
    addAll(greaterOrEqualFunByOperandType.values)
    addAll(ieee754equalsFunByOperandType.values)
  }
}

/** The class of [receiver], whose members a by-name access looks up. */
internal fun MaterializeContext.receiverClass(receiver: IrExpression, name: String): IrClass {
  val symbol = receiver.type.classOrNull ?: fail(
    "cannot access member '$name' on a value of type ${receiver.type.render()}: its class is unknown; " +
        "give it a mirror or `This` type, or use castTo(\"...\")"
  )
  return symbol.owner
}

internal fun MaterializeContext.isAccessible(member: IrDeclarationWithVisibility, owner: IrClass): Boolean =
  member.visibility != DescriptorVisibilities.PRIVATE || owner == ownerClass

internal fun MaterializeContext.checkAccessible(member: IrDeclarationWithVisibility, owner: IrClass, what: String) {
  if (!isAccessible(member, owner)) {
    fail("$what is private in ${owner.name} and not accessible from '${requireFunction().name}'")
  }
}

internal fun MaterializeContext.functionsNamed(name: String): List<IrSimpleFunction> {
  val functions = staticCallableIds(name).flatMap { finder.findFunctions(it) }.map { it.owner }
  return (functions + irOnlyStatics(name)).distinct()
}

internal fun MaterializeContext.gettersNamed(name: String): List<IrSimpleFunction> =
  staticCallableIds(name).flatMap { finder.findProperties(it) }.mapNotNull { it.owner.getter }

/** The frontend finder cannot see static helpers added by an IR extension. */
private fun MaterializeContext.irOnlyStatics(fqName: String): List<IrSimpleFunction> {
  val container = fqName.substringBeforeLast('.', missingDelimiterValue = "").ifEmpty { return emptyList() }
  val callable = fqName.substringAfterLast('.')
  val irClass = findNamedClass(container)?.owner ?: return emptyList()
  return irClass.declarations.filterIsInstance<IrSimpleFunction>()
    .filter { it.name.asString() == callable && it.dispatchReceiverParameter == null }
}

/** `a.b.C.f` may be a top-level function in package `a.b.C` or a static member of class `a.b.C`. */
private fun staticCallableIds(fqName: String): List<CallableId> = buildList {
  val container = fqName.substringBeforeLast('.', missingDelimiterValue = "")
  val callable = Name.identifier(fqName.substringAfterLast('.'))
  add(CallableId(FqName(container), callable))
  if (container.isNotEmpty()) {
    ClassNames.classIdCandidates(container).mapTo(this) { CallableId(ClassId.fromString(it), callable) }
  }
}
