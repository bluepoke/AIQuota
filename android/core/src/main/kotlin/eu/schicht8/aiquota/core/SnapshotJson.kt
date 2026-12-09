package eu.schicht8.aiquota.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.math.BigDecimal
import java.time.Instant

/**
 * A [UsageSnapshot] as JSON, everything included (additional limits, limit resets) - kept per
 * account in [JsonFileMonitorStateStore], so a fresh process (a widget redrawn after a reboot,
 * #20) shows the last values as they were, not only what the usage history records.
 */
internal object SnapshotJson {
    fun write(snapshot: UsageSnapshot): JsonObject = buildJsonObject {
        put("session", snapshot.sessionPercent)
        put("week", snapshot.weeklyPercent)
        snapshot.sessionResetsAt?.let { put("sessionResetsAt", it.toString()) }
        snapshot.weeklyResetsAt?.let { put("weekResetsAt", it.toString()) }
        put("fetchedAt", snapshot.fetchedAt.toString())
        snapshot.creditUsed?.let { put("creditUsed", it.toPlainString()) }
        snapshot.creditLimit?.let { put("creditLimit", it.toPlainString()) }
        snapshot.creditCurrency?.let { put("creditCurrency", it) }
        snapshot.sessionUtilization?.let { put("sessionUtilization", it) }
        snapshot.weeklyUtilization?.let { put("weekUtilization", it) }
        putJsonArray("limits") {
            snapshot.additionalLimits.forEach { limit ->
                add(
                    buildJsonObject {
                        put("key", limit.key)
                        put("group", limit.group)
                        limit.name?.let { put("name", it) }
                        put("percent", limit.percent)
                        limit.resetsAt?.let { put("resetsAt", it.toString()) }
                        limit.allowanceShareOfWeekly?.let { put("allowanceShare", it) }
                    },
                )
            }
        }
        snapshot.limitResets?.let { status ->
            put(
                "limitResets",
                buildJsonObject {
                    put("eligible", status.eligible)
                    putJsonArray("grants") {
                        status.grants.forEach { grant ->
                            add(
                                buildJsonObject {
                                    put("id", grant.id)
                                    put("kind", grant.kind.name)
                                    put("left", grant.resetsLeft)
                                    put("total", grant.resetsTotal)
                                    grant.startsAt?.let { put("startsAt", it.toString()) }
                                    grant.endsAt?.let { put("endsAt", it.toString()) }
                                    put("paused", grant.paused)
                                    put("requiresLimit", grant.useRequiresLimit)
                                },
                            )
                        }
                    }
                },
            )
        }
    }

    /** Null when the essentials are missing - the snapshot is then taken from the history. */
    fun read(json: JsonObject): UsageSnapshot? {
        val session = json.long("session")?.toInt() ?: return null
        val week = json.long("week")?.toInt() ?: return null
        val fetchedAt = json.instant("fetchedAt") ?: return null
        return UsageSnapshot(
            sessionPercent = session,
            weeklyPercent = week,
            sessionResetsAt = json.instant("sessionResetsAt"),
            weeklyResetsAt = json.instant("weekResetsAt"),
            fetchedAt = fetchedAt,
            creditUsed = json.decimal("creditUsed"),
            creditLimit = json.decimal("creditLimit"),
            creditCurrency = json.string("creditCurrency"),
            sessionUtilization = json.number("sessionUtilization"),
            weeklyUtilization = json.number("weekUtilization"),
            additionalLimits = json.array("limits").orEmpty().mapNotNull { element ->
                val limit = element as? JsonObject ?: return@mapNotNull null
                UsageLimitInfo(
                    key = limit.string("key") ?: return@mapNotNull null,
                    group = limit.string("group") ?: return@mapNotNull null,
                    name = limit.string("name"),
                    percent = limit.number("percent") ?: return@mapNotNull null,
                    resetsAt = limit.instant("resetsAt"),
                    allowanceShareOfWeekly = limit.number("allowanceShare"),
                )
            },
            limitResets = json.obj("limitResets")?.let { status ->
                LimitResetStatus(
                    eligible = status.bool("eligible") ?: false,
                    grants = status.array("grants").orEmpty().mapNotNull { element ->
                        val grant = element as? JsonObject ?: return@mapNotNull null
                        LimitResetGrant(
                            id = grant.string("id") ?: return@mapNotNull null,
                            kind = grant.string("kind")?.let { kind -> LimitResetKind.entries.firstOrNull { it.name == kind } }
                                ?: return@mapNotNull null,
                            resetsLeft = grant.long("left")?.toInt() ?: 0,
                            resetsTotal = grant.long("total")?.toInt() ?: 0,
                            startsAt = grant.instant("startsAt"),
                            endsAt = grant.instant("endsAt"),
                            paused = grant.bool("paused") ?: false,
                            useRequiresLimit = grant.bool("requiresLimit") ?: false,
                        )
                    },
                )
            },
        )
    }

    private fun JsonObject.decimal(name: String): BigDecimal? = string(name)?.toBigDecimalOrNull()
}

/** The snapshot as it reads at [now]: a window that has reset since is empty and has no reset
 * time - as [UsageHistoryRecord.toSnapshot] does for a snapshot from the history. */
fun UsageSnapshot.asOf(now: Instant): UsageSnapshot {
    val sessionOver = sessionResetsAt != null && sessionResetsAt <= now
    val weekOver = weeklyResetsAt != null && weeklyResetsAt <= now
    if (!sessionOver && !weekOver && additionalLimits.none { it.resetsAt != null && it.resetsAt <= now }) return this
    return copy(
        sessionPercent = if (sessionOver) 0 else sessionPercent,
        sessionResetsAt = if (sessionOver) null else sessionResetsAt,
        sessionUtilization = if (sessionOver) 0.0 else sessionUtilization,
        weeklyPercent = if (weekOver) 0 else weeklyPercent,
        weeklyResetsAt = if (weekOver) null else weeklyResetsAt,
        weeklyUtilization = if (weekOver) 0.0 else weeklyUtilization,
        additionalLimits = additionalLimits.map { if (it.resetsAt != null && it.resetsAt <= now) it.copy(percent = 0.0, resetsAt = null) else it },
    )
}
