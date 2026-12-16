@file:JvmName("BevercIntrinsics")

package beverc.internal

import beverc.BevercInternalApi
import beverc.model.FunctionTemplate

/*
 * Targets of the beverc intrinsics after lowering by the beverc compiler plugin. `template(...)` and `shape(...)` become
 * calls of functions the plugin generates into the same file, which decode the captured model ([decodeModel]); a
 * template lambda also binds the values it captured ([bindLambdaTemplate]).
 */

/**
 * `beverc.template { ... }` (a template lambda): binds [captured], the values of the variables captured by the lambda,
 * to the splice parameters of [template], in order.
 */
@BevercInternalApi
public fun bindLambdaTemplate(captured: Array<Any?>, template: FunctionTemplate): FunctionTemplate {
  val splices = template.spliceParameters
  require(splices.size == captured.size) { "beverc: expected ${splices.size} captured values, got ${captured.size}" }

  val splicesMap = splices
    .map { it.name }
    .zip(captured)
    .toMap()

  return template.bindSplices(splicesMap)
}
