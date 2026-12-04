// SPDX-License-Identifier: GPL-2.0-only
package ru.orangesoftware.financisto.transaction.ui.components

import ru.orangesoftware.financisto.transaction.model.CategoryOption

private const val MatchExactTitle = 0
private const val MatchPrefixTitle = 1
private const val MatchSubstringTitle = 2
private const val MatchSubstringPath = 3

internal fun filterAndRankCategories(
    categories: List<CategoryOption>,
    query: String,
    preferredIncomeMode: Boolean?,
    limit: Int? = null,
): List<CategoryOption> {
    val needle = query.trim()
    val result = if (needle.isEmpty()) {
        if (preferredIncomeMode != null) {
            categories.filter { it.isIncome == preferredIncomeMode }.ifEmpty { categories }
        } else {
            categories
        }
    } else {
        categories
            .mapNotNull { cat -> categoryMatchTier(cat, needle)?.let { tier -> cat to tier } }
            .sortedWith(
                compareBy(
                    { (cat, _) ->
                        if (preferredIncomeMode == null || cat.isIncome == preferredIncomeMode) 0 else 1
                    },
                    { (_, tier) -> tier },
                ),
            )
            .map { (cat, _) -> cat }
    }
    return if (limit != null) result.take(limit) else result
}

private fun categoryMatchTier(category: CategoryOption, needle: String): Int? = when {
    category.title.equals(needle, ignoreCase = true) -> MatchExactTitle
    category.title.startsWith(needle, ignoreCase = true) -> MatchPrefixTitle
    category.title.contains(needle, ignoreCase = true) -> MatchSubstringTitle
    category.fullPath.contains(needle, ignoreCase = true) -> MatchSubstringPath
    else -> null
}

internal fun resolveQuickSelectCategoryId(
    query: String,
    matches: List<CategoryOption>,
): Long? {
    val needle = query.trim()
    return when {
        needle.isEmpty() -> null
        matches.size == 1 -> matches.first().id
        else -> matches.firstOrNull { it.title.equals(needle, ignoreCase = true) }?.id
    }
}
