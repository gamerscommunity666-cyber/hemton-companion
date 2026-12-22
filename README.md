# HEMTON Companion

Stage 1 of 8: the real-time liquid-glass orb.

## File paths
- settings.gradle.kts
- app/build.gradle.kts
- app/src/main/AndroidManifest.xml
- app/src/main/res/raw/orb.frag
- app/src/main/java/ai/hemton/companion/MainActivity.kt
- app/src/main/java/ai/hemton/companion/OrbRenderer.kt
- app/src/main/java/ai/hemton/companion/OrbState.kt
- app/src/main/java/ai/hemton/companion/OrbView.kt
- .github/workflows/build.yml

## Build from your phone
1. Create a GitHub repository.
2. For each file: Add file > Create new file, type the full path above, paste, commit.
3. Open the Actions tab > Build APK > latest run.
4. Download hemton-companion-apk, unzip it, install app-debug.apk
   (allow "install unknown apps" for your browser or file manager).

## Stage 1 test
- Orb is glass with moving liquid, background visible through the empty part.
- idle / listening / thinking / speaking look different and change smoothly.
- Tap the orb: it grows in again.
- low / medium / high: check smoothness and heat on your phone.
- Leave and reopen the app: no black box or crash.

## Architecture
- UI: MainActivity now; settings and glass panel later.
- OverlayService: owns the small floating orb window (Stage 2).
- VoiceService: microphone foreground service, wake word, clap (Stages 5-7).
- HemtonClient: the only code that talks to hemton.ai (Stage 4).
- A shared state (idle, listening, thinking, speaking) drives the orb.

## Orb rendering
OpenGL ES 2.0 fragment shader on one quad. It ray-marches a wavy liquid surface
inside a glass shell, with reflections and highlights from a procedural studio
light. No images. Quality changes the render resolution.
An overlay cannot read the pixels of the app behind it without screen capture,
so the glass is see-through but does not bend other apps' content.

## Android restrictions
- Overlay needs "Display over other apps", granted by you in system settings.
  Some screens and apps can hide overlays. The orb's small square takes touches.
- Microphone listening needs a foreground service of type microphone with a
  visible notification. It cannot be started from the background or at boot:
  you start it from the app or a notification tap.
- Android 13+ asks for notification permission. Android 12+ shows a green mic dot.
- Phone makers' battery savers may stop the service.
- Calls and other recording apps can take the microphone from us.
- Clap detection shares the same microphone service and can false-trigger.
- Wake word candidate: sherpa-onnx keyword spotting (offline, custom phrase).
  To be tested for accuracy and battery in Stage 6.

## Needed before Stage 4 (never send secret keys)
- Chat endpoint URL and method, with an example request and response
- How users sign in (cookie, token, none)
- Whether replies stream
- How conversation history is kept
