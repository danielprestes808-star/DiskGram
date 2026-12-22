package com.drdisagree.diskgram.data.repository

import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.Serializable

sealed interface LinkAction {
    data object Invite : LinkAction
    data object Cancel : LinkAction
    data class Join(val code: String) : LinkAction
    data class Forget(val id: String) : LinkAction
    data class Request(val id: String, val catalog: Boolean = false) : LinkAction
    data class Withdraw(val id: String) : LinkAction
    data class Answer(val id: String, val timestamp: Long, val accepted: Boolean) : LinkAction
}

@Serializable
internal data class LinkRecord(
    val offer: String = "", val expires: Long = 0,
    val proofs: Map<String, String> = emptyMap(),
    val requests: Map<String, Long> = emptyMap(),
    val answers: Map<String, Long> = emptyMap(),
    val catalogs: Map<String, Long> = emptyMap()
)

internal data class Offer(val scope: String, val code: String, val expires: Long)

internal class DevicePairing {
    private var active: Offer? = null
    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    fun clear() { active = null }
    fun offer(scope: String, now: Long) = active?.takeIf { it.scope == scope && now < it.expires }
    fun advance(scope: String, device: String, local: LinkRecord, others: Map<String, LinkRecord>,
        action: LinkAction?, now: Long): LinkRecord {
        val proofs = local.proofs.toMutableMap()
        val catalogs = local.catalogs.filterValues { now - it in 0L..86_400_000L }.toMutableMap()
        val requests = local.requests.filterValues { now - it in 0L..86_400_000L }.toMutableMap()
        val answers = local.answers.filterValues { now - kotlin.math.abs(it) in 0L..86_400_000L }.toMutableMap()
        fun paired(id: String) = proofs[id] != null && proofs[id] == others[id]?.proofs?.get(device)
        when (action) {
            LinkAction.Invite -> {
                val random = SecureRandom()
                val code = (1..12).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[random.nextInt(32)] }.joinToString("")
                active = Offer(scope, code, now + 300_000)
            }
            LinkAction.Cancel -> clear()
            is LinkAction.Join -> {
                val code = action.code.trim().uppercase().removePrefix("DG1:").replace("-", "")
                val id = others.entries.singleOrNull { (id, record) ->
                    code.length == 12 && record.expires - now in 1L..300_000L &&
                        record.offer == hash("$scope/$id/$code")
                }?.key ?: throw InvalidInvite()
                proofs[id] = hash("$scope/$id/$code/$device")
                catalogs.remove(id)
                requests.remove(id)
                answers.remove(id)
                clear()
            }
            is LinkAction.Forget -> {
                proofs.remove(action.id)
                catalogs.remove(action.id)
                requests.remove(action.id)
                answers.remove(action.id)
                clear()
            }
            is LinkAction.Request -> {
                require(paired(action.id))
                catalogs.remove(action.id)
                requests.remove(action.id)
                if (action.catalog) catalogs[action.id] = now else requests[action.id] = now
            }
            is LinkAction.Withdraw -> {
                requests.remove(action.id)
                catalogs.remove(action.id)
            }
            is LinkAction.Answer -> {
                require(paired(action.id) && (others[action.id]?.requests?.get(device) ?: others[action.id]?.catalogs?.get(device)) == action.timestamp &&
                    now - action.timestamp in 0L..86_400_000L)
                answers[action.id] = if (action.accepted) action.timestamp else -action.timestamp
            }
            null -> Unit
        }
        offer(scope, now)?.let { invite ->
            val match = others.entries.firstOrNull { (id, remote) ->
                remote.proofs[device] == hash("$scope/$device/${invite.code}/$id")
            }
            if (match != null) {
                proofs[match.key] = match.value.proofs.getValue(device)
                catalogs.remove(match.key)
                requests.remove(match.key)
                answers.remove(match.key)
                clear()
            }
        }
        val invite = offer(scope, now)
        return LinkRecord(invite?.let { hash("$scope/$device/${it.code}") }.orEmpty(),
            invite?.expires ?: 0L, proofs, requests, answers, catalogs)
    }
}

internal class InvalidInvite : Exception()
