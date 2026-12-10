package com.animevoice.ai

/**
 * Original voice presets. Each one maps to a speaker id of the Kokoro "kokoro-multi-lang-v1_0" model
 * (ids/names from the official sherpa-onnx Kokoro docs) plus a tuned speed/pitch. They are archetypes
 * inspired by genres of anime characters - NOT recordings or clones of any real character or actor.
 *
 * Speaker ids used (American English voices, ids 0-19 in the official table):
 *   5 = af_kore, 7 = af_nova, 13 = am_eric, 14 = am_fenrir, 17 = am_onyx, 18 = am_puck
 */
data class VoicePreset(
    val id: String,
    val name: String,
    val archetype: String,
    val description: String,
    val emoji: String,
    val speakerId: Int,
    val speakerName: String,
    val defaultSpeed: Float,
    val defaultPitch: Float,
    val sampleLine: String,
    val accentTop: Long,
    val accentBottom: Long,
) {
    companion object {
        val presets = listOf(
            VoicePreset(
                id = "sea_captain",
                name = "Sea Captain",
                archetype = "Energetic pirate hero",
                description = "Loud, cheerful, fearless",
                emoji = "\uD83C\uDFF4\u200D\u2620\uFE0F",
                speakerId = 18, speakerName = "am_puck",
                defaultSpeed = 1.10f, defaultPitch = 1.06f,
                sampleLine = "Hoist the sails! The grand line is waiting, and I'm not letting anyone stop this crew!",
                accentTop = 0xFFFF9F43, accentBottom = 0xFFFF5E62,
            ),
            VoicePreset(
                id = "deck_navigator",
                name = "Deck Navigator",
                archetype = "Bright pirate crewmate",
                description = "Quick, sharp, playful",
                emoji = "\uD83E\uDDED",
                speakerId = 7, speakerName = "af_nova",
                defaultSpeed = 1.12f, defaultPitch = 1.03f,
                sampleLine = "Storm ahead, captain! Trust my map and we'll sail straight through it.",
                accentTop = 0xFF5AC8FA, accentBottom = 0xFF3478F6,
            ),
            VoicePreset(
                id = "arcane_sorcerer",
                name = "Arcane Sorcerer",
                archetype = "Cool, powerful sorcerer",
                description = "Low, calm, confident",
                emoji = "\uD83D\uDD2E",
                speakerId = 17, speakerName = "am_onyx",
                defaultSpeed = 0.92f, defaultPitch = 0.92f,
                sampleLine = "Stand back. This level of power isn't something you can ask for. It's something you endure.",
                accentTop = 0xFF9B7BFF, accentBottom = 0xFF5B3FD6,
            ),
            VoicePreset(
                id = "shadow_ninja",
                name = "Shadow Ninja",
                archetype = "Determined ninja",
                description = "Punchy, focused, never quits",
                emoji = "\uD83E\uDD77",
                speakerId = 13, speakerName = "am_eric",
                defaultSpeed = 1.05f, defaultPitch = 0.98f,
                sampleLine = "I don't give up, and I never go back on my word. That's my way of the ninja!",
                accentTop = 0xFF30D158, accentBottom = 0xFF0A8F3C,
            ),
            VoicePreset(
                id = "leaf_kunoichi",
                name = "Leaf Kunoichi",
                archetype = "Determined ninja",
                description = "Steady, fierce, warm",
                emoji = "\uD83C\uDF43",
                speakerId = 5, speakerName = "af_kore",
                defaultSpeed = 1.04f, defaultPitch = 1.00f,
                sampleLine = "I trained every day for this moment. Now watch me protect everyone I care about.",
                accentTop = 0xFFFF6FA5, accentBottom = 0xFFC2185B,
            ),
            VoicePreset(
                id = "soul_reaper",
                name = "Soul Reaper",
                archetype = "Intense soul reaper",
                description = "Deep, intense, relentless",
                emoji = "\u2694\uFE0F",
                speakerId = 14, speakerName = "am_fenrir",
                defaultSpeed = 0.95f, defaultPitch = 0.88f,
                sampleLine = "My blade answers to a single purpose. Release the lost, and never look away.",
                accentTop = 0xFFFF453A, accentBottom = 0xFF7A0F1A,
            ),
        )
    }
}
