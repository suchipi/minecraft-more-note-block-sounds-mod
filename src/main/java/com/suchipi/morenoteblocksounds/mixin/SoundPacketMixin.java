package com.suchipi.morenoteblocksounds.mixin;

import com.suchipi.morenoteblocksounds.MoreNoteBlockSoundsClient;
import com.suchipi.morenoteblocksounds.config.SoundMappings;
import com.suchipi.morenoteblocksounds.sound.FixedPitchNoteSound;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/**
 * Replaces the sound a note block plays, based on the block beneath it, by intercepting the
 * server's sound broadcast on the client.
 *
 * <p>Why here and not in {@code NoteBlock#triggerEvent}: the audible note-block sound is sent
 * to clients as a {@link ClientboundSoundPacket} (the integrated server does this in
 * singleplayer too), and the client plays it from {@code handleSoundEvent} -- not from its own
 * {@code triggerEvent}. Intercepting the packet handler is therefore the one path that catches
 * note-block sounds in both singleplayer and multiplayer, on any server (the server needs no
 * mod), and runs on the client render thread so playing a sound here is safe.
 *
 * <p>Performance: this handler fires for every positioned sound the server sends, so the guard
 * is ordered cheapest-first and the common case bails before any world access -- a field read
 * (no mappings) and an enum compare (not the RECORDS category) reject almost everything. Only
 * RECORDS sounds (note blocks / jukeboxes, rare) do a single O(1) block lookup to confirm a
 * note block is actually there.
 */
@Mixin(ClientPacketListener.class)
public class SoundPacketMixin {

    @Inject(method = "handleSoundEvent", at = @At("HEAD"), cancellable = true)
    private void morenoteblocksounds$replaceNoteBlockSound(ClientboundSoundPacket packet, CallbackInfo ci) {
        SoundMappings mappings = MoreNoteBlockSoundsClient.mappings();
        if (mappings.isEmpty()) {
            return;
        }
        // Note blocks (and jukeboxes) play under the RECORDS category; everything else (the
        // vast majority of sounds) is rejected here with a single enum compare, no allocation.
        if (packet.getSource() != SoundSource.RECORDS) {
            return;
        }

        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }

        // Note block broadcasts at block center (x+0.5, y+0.5, z+0.5); recover the block pos.
        BlockPos pos = new BlockPos(
            Mth.floor(packet.getX()),
            Mth.floor(packet.getY()),
            Mth.floor(packet.getZ())
        );
        // Confirms this RECORDS sound is actually a note block (not a jukebox) before going
        // further. One O(1) block lookup, only on the rare RECORDS path.
        BlockState noteState = level.getBlockState(pos);
        if (!(noteState.getBlock() instanceof NoteBlock)) {
            return;
        }

        BlockState below = level.getBlockState(pos.below());
        Optional<SoundMappings.ResolvedRule> match = mappings.lookup(below);
        if (match.isEmpty()) {
            return;
        }

        SoundMappings.ResolvedRule rule = match.get();
        int note = noteState.getValue(NoteBlock.NOTE);
        float tunedPitch = (float) Math.pow(2.0, (note - 12 + rule.semitones()) / 12.0);

        SoundEvent event = rule.sound().value();
        RandomSource random = RandomSource.create(packet.getSeed());
        Minecraft.getInstance().getSoundManager()
            .play(new FixedPitchNoteSound(event, tunedPitch, rule.variant(), pos, random));

        // Suppress the vanilla note-block sound the server told us to play.
        ci.cancel();
    }
}
