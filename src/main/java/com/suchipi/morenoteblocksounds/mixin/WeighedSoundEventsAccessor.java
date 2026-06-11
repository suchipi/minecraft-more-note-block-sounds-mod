package com.suchipi.morenoteblocksounds.mixin;

import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.Weighted;
import net.minecraft.client.sounds.WeighedSoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * Exposes {@link WeighedSoundEvents}'s private variant list so we can pick a specific variant
 * by index (the config's {@code variant} field) instead of vanilla's weighted-random choice.
 */
@Mixin(WeighedSoundEvents.class)
public interface WeighedSoundEventsAccessor {
    @Accessor("list")
    List<Weighted<Sound>> morenoteblocksounds$getList();
}
