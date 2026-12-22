package ai.hemton.companion

/** Target look for each assistant state. The renderer eases between them. */
enum class OrbState(
    val energy: Float,
    val ripple: Float,
    val think: Float,
    val waveSpeed: Float,
    val swirlSpeed: Float
) {
    IDLE(0.12f, 0f, 0f, 1.0f, 0.15f),
    LISTENING(0.45f, 1f, 0f, 2.2f, 0.25f),
    THINKING(0.35f, 0f, 1f, 1.4f, 1.6f),
    SPEAKING(0.60f, 0f, 0f, 2.6f, 0.35f)
}
