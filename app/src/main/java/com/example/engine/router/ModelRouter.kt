package com.example.engine.router

import com.example.core.database.AIModelEntity
import com.example.core.database.ProviderEntity
import com.example.core.database.RoutingPolicyEntity
import com.example.core.domain.PrivacyMode
import com.example.core.domain.RuntimeKind

sealed interface RoutingDecision {
    data class Selected(
        val model: AIModelEntity,
        val provider: ProviderEntity,
        val runtimeKind: RuntimeKind,
    ) : RoutingDecision

    data class Blocked(
        val reason: String,
        val category: String,
        val requiresUserConsent: Boolean = false,
    ) : RoutingDecision
}

/**
 * Enforces NEURON's non-negotiable privacy and capability routing rules:
 * - Never silently route LOCAL_ONLY conversations to a cloud provider.
 * - Never silently fall back from local inference to cloud inference.
 * - Explain clearly why a model/attachment combination is unavailable.
 */
object ModelRouter {
    fun resolve(
        requestedModelId: String?,
        conversationPrivacy: PrivacyMode,
        policy: RoutingPolicyEntity,
        models: List<AIModelEntity>,
        providers: List<ProviderEntity>,
        hasImageAttachment: Boolean = false,
        hasAudioAttachment: Boolean = false,
    ): RoutingDecision {
        val providerMap = providers.associateBy { it.id }
        val effectivePrivacy = if (policy.privacyMode == "LOCAL_ONLY") PrivacyMode.LOCAL_ONLY else conversationPrivacy

        val targetModel = models.firstOrNull { it.id == requestedModelId }
            ?: models.firstOrNull { it.id == policy.defaultChatModelId }
            ?: models.firstOrNull { it.isDefaultChat }
            ?: if (effectivePrivacy == PrivacyMode.LOCAL_ONLY) {
                models.firstOrNull { it.runtimeKind == "LOCAL_GGUF" }
            } else {
                models.firstOrNull { providerMap[it.providerId]?.isEnabled == true }
            }

        if (targetModel == null) {
            return RoutingDecision.Blocked(
                reason = if (effectivePrivacy == PrivacyMode.LOCAL_ONLY) {
                    "Local-Only mode is active and no local GGUF model is registered. NEURON will not route to cloud providers."
                } else {
                    "No model configured yet. Add a cloud API provider or import a local GGUF model in Manage."
                },
                category = "NO_MODEL",
            )
        }

        val provider = providerMap[targetModel.providerId]
            ?: return RoutingDecision.Blocked("Selected model's provider configuration was removed.", "PROVIDER_MISSING")

        if (!provider.isEnabled) {
            return RoutingDecision.Blocked("Provider '${provider.name}' is currently disabled.", "PROVIDER_DISABLED")
        }

        val runtimeKind = if (targetModel.runtimeKind == "LOCAL_GGUF") RuntimeKind.LOCAL_GGUF else RuntimeKind.CLOUD_API

        if (effectivePrivacy == PrivacyMode.LOCAL_ONLY && runtimeKind == RuntimeKind.CLOUD_API) {
            return RoutingDecision.Blocked(
                reason = "Blocked by Local-Only privacy policy: '${targetModel.displayName}' is a cloud model on ${provider.name}. Switch to a local model or explicitly change privacy mode.",
                category = "PRIVACY_BLOCKED",
                requiresUserConsent = true,
            )
        }

        if (hasImageAttachment && targetModel.supportsVision == "UNSUPPORTED") {
            return RoutingDecision.Blocked(
                reason = "Model '${targetModel.displayName}' explicitly does not support image/vision input.",
                category = "CAPABILITY_UNSUPPORTED",
            )
        }

        if (hasAudioAttachment && targetModel.supportsAudioInput == "UNSUPPORTED") {
            return RoutingDecision.Blocked(
                reason = "Model '${targetModel.displayName}' explicitly does not support audio input.",
                category = "CAPABILITY_UNSUPPORTED",
            )
        }

        return RoutingDecision.Selected(targetModel, provider, runtimeKind)
    }
}
