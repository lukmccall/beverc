package beverc.model

/** Helpers for classes referenced by fully qualified name. */
public object ClassNames {
  /**
   * Try each possible package boundary in [fqName], starting with the longest package.
   * For `a.b.Outer.Inner`, the first two candidates are `a/b/Outer/Inner` and `a/b/Outer.Inner`.
   * Names already in class ID format (containing `/`) pass through unchanged.
   */
  public fun classIdCandidates(fqName: String): List<String> {
    if ('/' in fqName) {
      return listOf(fqName)
    }

    val segments = fqName.split('.')
    return (segments.size - 1 downTo 0)
      .map { packageSize ->
        segments
          .take(packageSize)
          .joinToString("/") + "/" + segments.drop(packageSize)
          .joinToString(".")
      }
      .map { it.removePrefix("/") }
  }

  /** The first of the [classIdCandidates] of [fqName] that [lookup] resolves. */
  public inline fun <T : Any> firstResolved(fqName: String, lookup: (classId: String) -> T?): T? {
    return classIdCandidates(fqName).firstNotNullOfOrNull(lookup)
  }
}
