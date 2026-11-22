package com.openfield.app.feature.voice

enum class VoiceGender {
    FEMALE,
    MALE,
    NEUTRAL
}

data class VoicePersona(
    val id: String,
    val displayName: String,
    val gender: VoiceGender,
    val description: String,
    val defaultPitch: Float,
    val defaultRate: Float,
    val samplePhrase: String
) {
    companion object {
        val BREEZE = VoicePersona(
            id = "breeze",
            displayName = "Breeze",
            gender = VoiceGender.FEMALE,
            description = "Warm, empathetic, and conversational",
            defaultPitch = 1.08f,
            defaultRate = 1.04f,
            samplePhrase = "Hi there, I'm Breeze. I'm ready to talk with you."
        )

        val COVE = VoicePersona(
            id = "cove",
            displayName = "Cove",
            gender = VoiceGender.MALE,
            description = "Deep, calm, and thoughtful",
            defaultPitch = 0.88f,
            defaultRate = 0.98f,
            samplePhrase = "Hello, I'm Cove. What shall we explore today?"
        )

        val JUNIPER = VoicePersona(
            id = "juniper",
            displayName = "Juniper",
            gender = VoiceGender.FEMALE,
            description = "Crisp, energetic, and clear",
            defaultPitch = 1.15f,
            defaultRate = 1.12f,
            samplePhrase = "Hi! I'm Juniper. Let's get right into it."
        )

        val EMBER = VoicePersona(
            id = "ember",
            displayName = "Ember",
            gender = VoiceGender.MALE,
            description = "Confident, articulate, and bold",
            defaultPitch = 0.94f,
            defaultRate = 1.06f,
            samplePhrase = "Hey, I'm Ember. Let's work through this together."
        )

        val SYSTEM = VoicePersona(
            id = "system",
            displayName = "System Default",
            gender = VoiceGender.NEUTRAL,
            description = "Default device voice and settings",
            defaultPitch = 1.0f,
            defaultRate = 1.0f,
            samplePhrase = "This is the default device voice."
        )

        val ALL_PERSONAS: List<VoicePersona> = listOf(BREEZE, COVE, JUNIPER, EMBER, SYSTEM)

        fun fromId(id: String): VoicePersona {
            return ALL_PERSONAS.find { it.id.equals(id, ignoreCase = true) } ?: BREEZE
        }
    }
}
