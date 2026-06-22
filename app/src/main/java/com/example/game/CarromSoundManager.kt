package com.example.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class CarromSoundManager(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Default)
    private val sampleRate = 22050

    /**
     * Synthesizes and plays PCM 16-bit audio data dynamically using AudioTrack.
     */
    private fun playSoundAsync(durationSec: Float, generator: (Float) -> Float) {
        scope.launch {
            try {
                val numSamples = (sampleRate * durationSec).toInt()
                val samples = ShortArray(numSamples)

                for (i in 0 until numSamples) {
                    val t = i.toFloat() / sampleRate
                    val sampleVal = generator(t)
                    // Clamp to short bounds and write PCM
                    val shortSample = (sampleVal * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    samples[i] = shortSample.toShort()
                }

                val minBufferSize = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )

                val trackBuilder = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(minBufferSize, numSamples * 2))
                    .setTransferMode(AudioTrack.MODE_STATIC)

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                    trackBuilder.setContext(context)
                }

                val audioTrack = trackBuilder.build()

                // Write and build track static memory play
                audioTrack.write(samples, 0, numSamples)
                audioTrack.play()

                // Wait for playback to finish then release
                val waitTimeMs = (durationSec * 1000).toLong() + 100
                kotlinx.coroutines.delay(waitTimeMs)
                try {
                    audioTrack.stop()
                    audioTrack.release()
                } catch (e: Exception) {
                    // Already released or stopped
                }
            } catch (e: Exception) {
                Log.e("CarromSoundManager", "Error playing audio dynamically", e)
            }
        }
    }

    /**
     * 1. Striker Release / Flick Sound (Mechanical finger snap and initial sliding friction)
     */
    fun playStrikerFlick(powerRatio: Float) {
        val volume = (0.22f + 0.38f * powerRatio).coerceIn(0.1f, 0.6f)
        playSoundAsync(0.09f) { t ->
            val decay = exp(-t * 85f)
            // Frequency rises rapidly representing finger release tension (140Hz up to 320Hz)
            val freq = 140f + (180f * (t / 0.09f))
            val sinVal = sin(2f * PI * freq * t).toFloat()
            sinVal * decay * volume
        }
    }

    /**
     * 2. Coin-to-Coin (Puck-to-Puck) Collision (Excites a sharp, high-pitched acrylic/plastic click)
     */
    fun playCoinCollision(relativeVelocity: Float) {
        val speedFactor = (relativeVelocity / 15f).coerceIn(0.12f, 1.0f)
        val volume = (0.45f * speedFactor).coerceIn(0.1f, 0.65f)
        
        playSoundAsync(0.04f) { t ->
            // Extremely aggressive decay to mimic hard acrylic contacts (zero resonance)
            val decay = exp(-t * 320f)
            // High frequency crisp transient at 2300Hz and intermediate 1100Hz clatter
            val transient1 = sin(2f * PI * 2300f * t).toFloat()
            val transient2 = sin(2f * PI * 1100f * t).toFloat()
            
            (transient1 * 0.6f + transient2 * 0.4f) * decay * volume
        }
    }

    /**
     * 3. Wooden Frame Wall Cushion Collision (Low-pitch, muffled, resonant thud of thick wooden board borders)
     */
    fun playWallCollision(relativeVelocity: Float) {
        val speedFactor = (relativeVelocity / 15f).coerceIn(0.12f, 1.0f)
        val volume = (0.5f * speedFactor).coerceIn(0.1f, 0.7f)
        
        playSoundAsync(0.07f) { t ->
            // Slower decay showing soft cushion/wood structure
            val decay = exp(-t * 110f)
            // Low frequencies: main resonant thud at 115Hz and wooden block echo at 210Hz
            val thud = sin(2f * PI * 115f * t).toFloat()
            val woodResonator = sin(2f * PI * 210f * t).toFloat()
            
            (thud * 0.7f + woodResonator * 0.3f) * decay * volume
        }
    }

    /**
     * 4. Striker-to-Coin Heavy Impact (Combo sound: heavy striker weight + sharp acrylic strike)
     */
    fun playStrikerCoinCollision(relativeVelocity: Float) {
        val speedFactor = (relativeVelocity / 16f).coerceIn(0.1f, 1.0f)
        val volume = (0.55f * speedFactor).coerceIn(0.15f, 0.75f)
        
        playSoundAsync(0.055f) { t ->
            val decay1 = exp(-t * 220f)
            val decay2 = exp(-t * 130f)
            
            // Sharp impact transient (1650Hz) + bulky central thud (330Hz)
            val sharpClack = sin(2f * PI * 1650f * t).toFloat() * decay1
            val bodyImpact = sin(2f * PI * 330f * t).toFloat() * decay2
            
            (sharpClack * 0.45f + bodyImpact * 0.55f) * volume
        }
    }

    /**
     * 5. Pocket Drop Sound (Satisfying hollow "plonk/clop" as the coin falls and rolls down the net)
     */
    fun playPocketDrop() {
        playSoundAsync(0.24f) { t ->
            val decay = exp(-t * 14f)
            // Frequency drops down from 480Hz down to 150Hz inside the enclosure
            val freq = 480f - (330f * (t / 0.24f))
            val tone = sin(2f * PI * freq * t).toFloat()
            tone * decay * 0.48f
        }
    }

    /**
     * 6. Red Queen Covered / Queen Sunk successfully Chime (Glittering major major-9th chord celebration)
     */
    fun playQueenCoveredSuccess() {
        playSoundAsync(0.65f) { t ->
            val envelope = if (t < 0.08f) {
                t / 0.08f
            } else {
                exp(-(t - 0.08f) * 4.2f)
            }
            // Harmonically gorgeous chime (C5, E5, G5, B5, D6)
            val f1 = sin(2f * PI * 523.25f * t).toFloat()
            val f2 = sin(2f * PI * 659.25f * t).toFloat()
            val f3 = sin(2f * PI * 783.99f * t).toFloat()
            val f4 = sin(2f * PI * 987.77f * t).toFloat()
            val f5 = sin(2f * PI * 1174.66f * t).toFloat()

            val mixed = (f1 * 0.25f + f2 * 0.2f + f3 * 0.2f + f4 * 0.18f + f5 * 0.17f)
            mixed * envelope * 0.5f
        }
    }

    /**
     * 7. Foul Sound (Unhurried, warning, muted downward sweep)
     */
    fun playFoul() {
        playSoundAsync(0.38f) { t ->
            val envelope = exp(-t * 7.0f)
            // Unpleasant dual notes sliding down to denote error (290Hz and 190Hz down)
            val f1 = sin(2f * PI * (290f - 120f * (t / 0.38f)) * t).toFloat()
            val f2 = sin(2f * PI * (190f - 70f * (t / 0.38f)) * t).toFloat()
            val combined = (f1 * 0.55f + f2 * 0.45f)
            combined * envelope * 0.45f
        }
    }

    /**
     * 8. Game Start / Match setup Sound (Beautiful rising welcome arpeggio)
     */
    fun playGameStart() {
        playSoundAsync(0.45f) { t ->
            val envelope = if (t < 0.08f) t / 0.08f else exp(-(t - 0.08f) * 7.5f)
            val f1 = sin(2f * PI * 261.63f * t).toFloat() // C4
            val f2 = sin(2f * PI * 329.63f * t).toFloat() // E4
            val f3 = sin(2f * PI * 392.00f * t).toFloat() // G4
            val f4 = sin(2f * PI * 523.25f * t).toFloat() // C5
            val mixed = (f1 * 0.3f + f2 * 0.25f + f3 * 0.25f + f4 * 0.2f)
            mixed * envelope * 0.48f
        }
    }

    /**
     * 9. Victory Chime (Happy, arpeggiated, shimmering melody)
     */
    fun playVictory() {
        playSoundAsync(1.3f) { t ->
            val envelope = if (t < 0.12f) {
                t / 0.12f
            } else {
                exp(-(t - 0.12f) * 2.0f)
            }
            val f1 = sin(2f * PI * 523.25f * t).toFloat() // C5
            val f2 = sin(2f * PI * 659.25f * t).toFloat() // E5
            val f3 = sin(2f * PI * 783.99f * t).toFloat() // G5
            val f4 = sin(2f * PI * 1046.50f * t).toFloat() // C6

            val ripple = 1f + 0.1f * sin(2f * PI * 8.5f * t).toFloat()
            val mixed = (f1 * 0.25f + f2 * 0.25f + f3 * 0.25f + f4 * 0.25f)
            mixed * envelope * ripple * 0.52f
        }
    }
}
