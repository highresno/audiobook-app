package no.highres.audiobook.player

import android.media.audiofx.DynamicsProcessing
import android.util.Log

/** Even volume and EQ on the player's audio session. Rebuilt whenever the choices or the session change. */
class SoundEffects {
    private var effect: DynamicsProcessing? = null

    fun apply(audioSessionId: Int, choices: SoundChoices) {
        release()
        if (audioSessionId <= 0 || !SoundProfile.needsProcessing(choices)) return
        effect = runCatching { build(audioSessionId, choices) }
            .onFailure { Log.w(TAG, "Sound effects are not available on this phone", it) }
            .getOrNull()
    }

    fun release() {
        effect?.release()
        effect = null
    }

    private fun build(session: Int, choices: SoundChoices): DynamicsProcessing {
        val bands = SoundProfile.eqBands(choices.eq)
        val leveller = SoundProfile.leveller(choices.evenVolume)
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            CHANNELS,
            bands.isNotEmpty(),
            bands.size.coerceAtLeast(1),
            leveller != null,
            1,
            false,
            1,
            leveller != null
        ).build()
        if (bands.isNotEmpty()) {
            val eq = DynamicsProcessing.Eq(true, true, bands.size)
            bands.forEachIndexed { i, b -> eq.setBand(i, DynamicsProcessing.EqBand(true, b.cutoffHz, b.gainDb)) }
            config.setPreEqAllChannelsTo(eq)
        }
        if (leveller != null) {
            val mbc = DynamicsProcessing.Mbc(true, true, 1)
            mbc.setBand(
                0,
                DynamicsProcessing.MbcBand(
                    true,
                    FULL_RANGE_HZ,
                    leveller.attackMs,
                    leveller.releaseMs,
                    leveller.ratio,
                    leveller.thresholdDb,
                    leveller.kneeDb,
                    NOISE_GATE_DB,
                    1f,
                    0f,
                    leveller.makeUpGainDb
                )
            )
            config.setMbcAllChannelsTo(mbc)
            config.setLimiterAllChannelsTo(
                DynamicsProcessing.Limiter(
                    true,
                    true,
                    0,
                    LIMITER_ATTACK_MS,
                    LIMITER_RELEASE_MS,
                    LIMITER_RATIO,
                    leveller.limiterThresholdDb,
                    0f
                )
            )
        }
        return DynamicsProcessing(0, session, config).apply { enabled = true }
    }

    private companion object {
        const val TAG = "SoundEffects"
        const val CHANNELS = 2
        const val FULL_RANGE_HZ = 20_000f
        const val NOISE_GATE_DB = -90f
        const val LIMITER_ATTACK_MS = 1f
        const val LIMITER_RELEASE_MS = 60f
        const val LIMITER_RATIO = 10f
    }
}
