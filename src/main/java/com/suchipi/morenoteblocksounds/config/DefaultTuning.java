package com.suchipi.morenoteblocksounds.config;

/**
 * Default semitone tuning offsets for the shipped sounds, so that note=12 lands on F#4
 * (the reference pitch vanilla note-block instruments use). These are determined
 * empirically with {@code tools/analyze-sound.sh}: run it against a sound id, and it
 * prints the offset to drop in here.
 *
 * <p>Each sound is pinned to a single variant (so its pitch is consistent), and the semitone
 * offset is the per-variant offset to F#4 measured with tools/analyze-sound.sh against the
 * MC 26.1.1 assets. These are percussive/noisy sounds, so the offsets are close starting
 * points rather than exact - fine-tune by ear against a harp note block at note=12.
 */
public final class DefaultTuning {
    private DefaultTuning() {}

    // amethyst step4 (index 3): ~369 Hz, essentially F#4 already.
    public static final float AMETHYST_BLOCK_STEP = 0;
    public static final int AMETHYST_BLOCK_STEP_VARIANT = 3;

    // bone_block break2 (index 1): ~475 Hz.
    public static final float BONE_BLOCK_BREAK = -4;
    public static final int BONE_BLOCK_BREAK_VARIANT = 1;

    // bamboo (place1, index 0): ~400 Hz.
    public static final float BAMBOO_BREAK = -1;
    public static final int BAMBOO_BREAK_VARIANT = 0;
}
