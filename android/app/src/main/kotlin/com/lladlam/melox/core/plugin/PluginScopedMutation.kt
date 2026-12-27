package com.lladlam.melox.core.plugin

import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/** Inactive V2 seam. Never reconstructed from a package message, identifier, saved intent, or retry.
 * One owner-approved gesture owns exactly one Ticket object, shared even if a worker reopens.
 * Process death discards that approval; the native host must not recreate/replay it automatically. */
internal class PluginScopedMutation private constructor(
    private val ticket: Ticket, private val port: Port, private val currentInvocation: () -> Boolean,
) {
    internal data class Binding(val scope: CatalogScope, val accountRevision: String,
        val installationRevision: String, val invocation: String) {
        init { require(listOf(accountRevision, installationRevision, invocation).all { it.length in 1..256 }) }
    }
    /** Host adapter must bind frozen native call arguments, not guest data, to the actual send.
     * Never retry, redirect, switch account or send more than once. True means a matching
     * provider receipt was proved; all other outcomes are indeterminate after dispatch. */
    internal interface Port {
        val binding: Binding
        val arguments: Map<String, Any>
        fun isCurrent(): Boolean
        fun dispatchOnce(): Boolean
    }
    /** Effectful transport ports cannot be entered by calling dispatchOnce() outside the gesture gate. */
    internal interface GatedPort:Port {
        override fun dispatchOnce():Boolean = error("PERMISSION_DENIED")
        fun dispatchApproved(proof:Proof):Boolean
    }
    internal sealed interface Proof
    private class GateProof(val owner:GatedPort,val live:()->Boolean):Proof {
        val used=AtomicBoolean()
    }
    internal class Ticket private constructor(val binding: Binding, arguments: Map<String, Any>) {
        val arguments: Map<String,Any> = java.util.Collections.unmodifiableMap(arguments.toMap())
        private val opened=AtomicBoolean(false)
        internal fun bindWorker()=opened.compareAndSet(false,true)
        private val spent = AtomicBoolean(false)
        internal fun claim() = spent.compareAndSet(false,true)
        companion object {
            /** For a future native explicit per-operation consent handler ONLY. No production caller.
             * No permanent grant, consent cache, wire constructor or write operation is installed. */
            fun fromExplicitConsent(binding: Binding, arguments: Map<String,Any>): Ticket {
                require(arguments.size in 1..16 && arguments.keys.all { it.matches(Regex("[a-zA-Z][a-zA-Z0-9]{0,63}")) && it!="committed" })
                require(arguments.values.all { it is Boolean || it is Int || it is String && it.length in 1..256 })
                return Ticket(binding,arguments)
            }
        }
    }
    private val revoked=AtomicBoolean(false)
    private fun current(): Boolean {
        if(revoked.get()) return false
        if(!runCatching { currentInvocation() && port.isCurrent() }.getOrDefault(false)) revoked.set(true)
        return !revoked.get()
    }
    private enum class Phase { Ready, Sending, Confirmed, Denied, Unknown, Delivered }
    private var phase=Phase.Ready
    private var evidence:String?=null

    /** Mutation-only worker close gate. Host discards guest JSON and returns its own receipt only
     * when a confirmed side effect AND a successful IPC completion exist. No production route. */
    @Synchronized fun finish(workerCompleted:Boolean):JSONObject {
        if(phase==Phase.Ready || phase==Phase.Denied){ phase=Phase.Denied;error("PERMISSION_DENIED") }
        if(!workerCompleted || phase!=Phase.Confirmed || !current()){phase=Phase.Unknown;error("WRITE_OUTCOME_UNKNOWN")}
        phase=Phase.Delivered
        return JSONObject(checkNotNull(evidence))
    }
    fun mutate(message: JSONObject): JSONObject {
        require(message.length()==3 && message.opt("operation")=="catalogMutate" &&
            message.opt("id")==ticket.binding.scope.operation) { "PERMISSION_DENIED" }
        val args=message.optJSONObject("args") ?: error("INVALID_ARGUMENT")
        require(args.length()==ticket.arguments.size && ticket.arguments.all { (k,v)->args.opt(k)==v }) { "INVALID_ARGUMENT" }
        check(current()) { "PERMISSION_DENIED" }
        // Claim before any possible side effect; no exception or lost reply returns the ticket.
        // Replaying a spent ticket must never imply that the previous request was rejected.
        check(ticket.claim()) { "WRITE_OUTCOME_UNKNOWN" }
        synchronized(this) {
            check(phase==Phase.Ready && current()) { "PERMISSION_DENIED" }
            phase=Phase.Sending
        }
        try {
            val confirmed=if(port is GatedPort) {
                val proof=GateProof(port) { synchronized(this) {phase==Phase.Sending} && current() }
                port.dispatchApproved(proof)
            } else port.dispatchOnce()
            if(!confirmed || !current()) error("WRITE_OUTCOME_UNKNOWN")
            val data=JSONObject()
            ticket.arguments.forEach { (key,value)->data.put(key,value) }
            val receipt=JSONObject().put("status",200).put("data",data.put("committed",true))
            synchronized(this) {
                if(phase!=Phase.Sending || !current()) error("WRITE_OUTCOME_UNKNOWN")
                evidence=receipt.toString();phase=Phase.Confirmed
            }
            return receipt
        } catch (_: Exception) { synchronized(this) {phase=Phase.Unknown};error("WRITE_OUTCOME_UNKNOWN") }
    }
    companion object {
        fun acceptProof(port:GatedPort,proof:Proof):()->Boolean {
            require(proof is GateProof && proof.owner===port && proof.used.compareAndSet(false,true) && proof.live()){"PERMISSION_DENIED"}
            return proof.live
        }
        fun open(version: Int, expected: Binding, ticket: Ticket, port: Port, currentInvocation: ()->Boolean): PluginScopedMutation {
            require(version==2 && ticket.binding==expected && port.binding==expected && port.arguments==ticket.arguments) { "PERMISSION_DENIED" }
            return PluginScopedMutation(ticket,port,currentInvocation).also {
                check(it.current()) { "PERMISSION_DENIED" }
                check(ticket.bindWorker()) { "WRITE_OUTCOME_UNKNOWN" }
            }
        }
    }
}
