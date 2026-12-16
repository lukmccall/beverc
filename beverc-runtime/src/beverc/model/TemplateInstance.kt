package beverc.model

/** A template together with the values of its splice parameters: everything needed to generate a declaration. */
public class TemplateInstance internal constructor(
  public val template: FunctionTemplate,
  public val name: String,
  public val splices: Map<String, Any?>,
) {
  override fun toString(): String = "TemplateInstance($name from ${template.name}, splices=$splices)"
}
