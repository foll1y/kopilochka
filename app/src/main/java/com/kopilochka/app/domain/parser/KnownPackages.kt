package com.kopilochka.app.domain.parser

import com.kopilochka.app.data.local.DefaultIds

data class KnownAppGroup(
    val accountId: String,
    val canonicalPackage: String,
    val aliases: Set<String>,
    val keywordHints: List<String>
)

object KnownPackages {
    val groups: List<KnownAppGroup> = listOf(
        KnownAppGroup(
            accountId = DefaultIds.ACC_VIETINBANK,
            canonicalPackage = DefaultIds.PKG_VIETINBANK,
            aliases = setOf(
                DefaultIds.PKG_VIETINBANK,
                "com.vietinbank.ipay.pro",
                "vn.com.vietinbank"
            ),
            keywordHints = listOf("vietinbank")
        ),
        KnownAppGroup(
            accountId = DefaultIds.ACC_BINANCE,
            canonicalPackage = DefaultIds.PKG_BINANCE,
            aliases = setOf(
                DefaultIds.PKG_BINANCE,
                "com.binance.us",
                "com.binance.tr"
            ),
            keywordHints = listOf("binance")
        ),
        KnownAppGroup(
            accountId = DefaultIds.ACC_BYBIT,
            canonicalPackage = DefaultIds.PKG_BYBIT,
            aliases = setOf(
                DefaultIds.PKG_BYBIT,
                "com.bybit.global",
                "com.bybit.eu",
                "com.bybit.tr",
                "com.bybit.kz"
            ),
            keywordHints = listOf("bybit")
        ),
        KnownAppGroup(
            accountId = DefaultIds.ACC_LBANK,
            canonicalPackage = DefaultIds.PKG_LBANK,
            aliases = setOf(
                DefaultIds.PKG_LBANK,
                "com.lbank.exchange",
                "com.superchains.lbank",
                "com.lbank.global"
            ),
            keywordHints = listOf("lbank")
        )
    )

    private val byAccountId: Map<String, KnownAppGroup> = groups.associateBy { it.accountId }

    fun groupForPackage(packageName: String): KnownAppGroup? {
        val lower = packageName.lowercase()
        groups.firstOrNull { lower in it.aliases }?.let { return it }
        return groups.firstOrNull { group -> group.keywordHints.any { hint -> lower.contains(hint) } }
    }

    fun groupIdForPackage(packageName: String): String? = groupForPackage(packageName)?.accountId

    fun matchesRulePackage(rulePkg: String, incomingPkg: String): Boolean {
        if (rulePkg.isBlank()) return true
        if (rulePkg.equals(incomingPkg, ignoreCase = true)) return true
        val ruleGroup = groupIdForPackage(rulePkg) ?: return false
        val incomingGroup = groupIdForPackage(incomingPkg) ?: return false
        return ruleGroup == incomingGroup
    }

    fun allKnownAliasesFor(accountId: String): Set<String> {
        return byAccountId[accountId]?.aliases.orEmpty()
    }

    fun findInstalledAliasFor(accountId: String, installedPackages: Set<String>): String? {
        val group = byAccountId[accountId] ?: return null
        val exactMatch = installedPackages.firstOrNull { it.lowercase() in group.aliases }
        if (exactMatch != null) return exactMatch
        return installedPackages.firstOrNull { pkg ->
            val lower = pkg.lowercase()
            group.keywordHints.any { hint -> lower.contains(hint) }
        }
    }
}
