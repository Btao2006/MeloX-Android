package com.lladlam.melox.core.music.provider

/** Legacy ID and pagination requirements are supplied by the compatibility adapter, not discovered
 * from a provider enum or a particular global Binding instance in the shared dispatcher. */
internal data class GuestCatalogContract(
    val songWidth: Int? = null,
    val searchWidth: Int? = null,
    val detailWidth: Int? = null,
    val acceptsRankingKey: ((String) -> Boolean)? = null,
    val requireRequestedHomeSections: Boolean = false,
    val strictOperations: Set<String> = emptySet(),
    val propagateRateLimit: (String) -> Boolean = { false },
) {
    fun mayUseCompatibility(operation: String, failureCode: String?): Boolean =
        operation !in strictOperations && !(failureCode == "RATE_LIMITED" && propagateRateLimit(operation))

    init { require(listOfNotNull(songWidth, searchWidth, detailWidth).all { it in 1..100 }) }
}
