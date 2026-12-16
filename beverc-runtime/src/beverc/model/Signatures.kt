package beverc.model

import beverc.model.expr.TExpr

public enum class TVisibility {
  PUBLIC,
  INTERNAL,
  PROTECTED,
  PRIVATE
}

public enum class TVariance { INVARIANT, IN, OUT }

public class TTypeParameter(
  public val name: String,
  public val variance: TVariance,
  public val isReified: Boolean,
  public val bounds: List<TType>,
) : ModelNode {
  override fun write(writer: ModelWriter) {
    writer.write(name)
    writer.write(variance)
    writer.write(isReified)
    writer.writeList(bounds)
  }

  public companion object CREATOR : ModelCreator<TTypeParameter> {
    override fun read(reader: ModelReader): TTypeParameter = TTypeParameter(
      name = reader.read(),
      variance = reader.read(),
      isReified = reader.read(),
      bounds = reader.readList(),
    )
  }
}

/** A value parameter shared by function templates and class shapes. */
public class TParameter(
  /** What the template body refers to the parameter by (see [TExpr.GetValue]). */
  public val symbol: TValueSymbol,
  public val type: TType,
  public val isSplice: Boolean,
  public val varargElementType: TType?,
  public val isCrossinline: Boolean,
  public val isNoinline: Boolean,
  public val defaultValue: TExpr?,
) : ModelNode {
  override fun write(writer: ModelWriter) {
    writer.write(symbol)
    writer.write(type)
    writer.write(isSplice)
    writer.write(varargElementType)
    writer.write(isCrossinline)
    writer.write(isNoinline)
    writer.write(defaultValue)
  }

  public companion object CREATOR : ModelCreator<TParameter> {
    override fun read(reader: ModelReader): TParameter = TParameter(
      symbol = reader.read(),
      type = reader.read(),
      isSplice = reader.read(),
      varargElementType = reader.read(),
      isCrossinline = reader.read(),
      isNoinline = reader.read(),
      defaultValue = reader.read(),
    )
  }

  public val name: String get() = symbol.name
}
