package com.suchipi.morenoteblocksounds.sound;

import com.suchipi.morenoteblocksounds.MoreNoteBlockSoundsClient;
import com.suchipi.morenoteblocksounds.mixin.WeighedSoundEventsAccessor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.Weighted;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;

import java.util.List;

/**
 * A positional note-block sound that always plays one specific variant at an exact pitch.
 *
 * <p>Two things are fixed relative to a normal {@link SimpleSoundInstance}:
 * <ul>
 *   <li><b>Variant</b>: vanilla picks a weighted-random variant in
 *       {@code WeighedSoundEvents#getSound}. We instead resolve to the variant at the
 *       configured index, so the same block always produces the same sound file.</li>
 *   <li><b>Pitch</b>: vanilla multiplies the instance pitch by the sound's sounds.json random
 *       pitch range ({@code AbstractSoundInstance#getPitch}). We rebuild the chosen variant
 *       with a constant pitch provider and override {@code getPitch()} to return only the note
 *       pitch, so the note value is the sole pitch input.</li>
 * </ul>
 *
 * <p>Everything else (3D position, attenuation, distance falloff, volume) is inherited from
 * {@link SimpleSoundInstance}, so playback behaves like any other block sound.
 */
public class FixedPitchNoteSound extends SimpleSoundInstance {

    /** Matches vanilla note-block loudness (NoteBlock.NOTE_VOLUME == 3). */
    private static final float NOTE_VOLUME = 3.0f;

    private final int variant;

    public FixedPitchNoteSound(SoundEvent sound, float pitch, int variant, BlockPos pos, RandomSource random) {
        super(
            sound,
            SoundSource.RECORDS,
            NOTE_VOLUME,
            pitch,
            random,
            pos.getX() + 0.5,
            pos.getY() + 0.5,
            pos.getZ() + 0.5
        );
        this.variant = variant;
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager soundManager) {
        WeighedSoundEvents events = super.resolve(soundManager);
        if (events != null && this.sound != null) {
            Sound chosen = pickVariant(events, this.sound);
            // Rebuild with a constant pitch so the engine adds no random pitch of its own;
            // keep the original location/type/streaming/attenuation so playback is unchanged.
            this.sound = new Sound(
                chosen.getLocation(),
                chosen.getVolume(),
                ConstantFloat.of(1.0f),
                1,
                chosen.getType(),
                chosen.shouldStream(),
                chosen.shouldPreload(),
                chosen.getAttenuationDistance()
            );
        }
        return events;
    }

    @Override
    public float getPitch() {
        // Exactly the tuned note pitch; no sounds.json variance.
        return this.pitch;
    }

    /**
     * Returns the variant {@link Sound} at the configured index, or {@code fallback} (vanilla's
     * already-chosen variant) if the index is out of range or the list can't be read.
     */
    private Sound pickVariant(WeighedSoundEvents events, Sound fallback) {
        List<Weighted<Sound>> list = ((WeighedSoundEventsAccessor) events).morenoteblocksounds$getList();
        if (list.isEmpty()) {
            return fallback;
        }
        if (this.variant < 0 || this.variant >= list.size()) {
            MoreNoteBlockSoundsClient.LOGGER.warn(
                "Variant {} out of range for sound {} ({} variant(s)); using default.",
                this.variant, this.getIdentifier(), list.size());
            return fallback;
        }
        // For a plain "file" entry getSound() returns itself, so the RandomSource is unused. For
        // a "type":"event" entry it picks (weighted-randomly) among the referenced event's
        // sounds; a fixed seed makes that pick stable so a pinned variant stays consistent.
        return list.get(this.variant).getSound(RandomSource.create(0L));
    }
}
