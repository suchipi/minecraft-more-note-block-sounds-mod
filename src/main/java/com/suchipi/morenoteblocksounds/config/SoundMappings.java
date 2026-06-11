package com.suchipi.morenoteblocksounds.config;

import com.suchipi.morenoteblocksounds.MoreNoteBlockSoundsClient;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The resolved, runtime form of the {@link Config}: a map from {@link Block} to an ordered
 * list of rules whose sound ids have been resolved to real {@link SoundEvent} holders. The
 * mixin queries this at note-play time with {@link #lookup(BlockState)}.
 *
 * <p>Immutable after construction; built once at client init.
 */
public final class SoundMappings {

    /** A rule resolved against the registries, ready to play. */
    public record ResolvedRule(Map<String, String> when, Holder<SoundEvent> sound, float semitones, int variant) {
        boolean matches(BlockState below) {
            if (when == null || when.isEmpty()) {
                return true;
            }
            for (Map.Entry<String, String> entry : when.entrySet()) {
                if (!propertyEquals(below, entry.getKey(), entry.getValue())) {
                    return false;
                }
            }
            return true;
        }
    }

    private final Map<Block, List<ResolvedRule>> byBlock;

    private SoundMappings(Map<Block, List<ResolvedRule>> byBlock) {
        this.byBlock = byBlock;
    }

    /** An empty mapping that matches nothing (every note block stays vanilla). */
    public static SoundMappings empty() {
        return new SoundMappings(Map.of());
    }

    /** True if no mappings are configured, so the mixin can skip work entirely. */
    public boolean isEmpty() {
        return byBlock.isEmpty();
    }

    /**
     * Finds the first rule whose {@code when} predicate matches the given block-below state.
     * Returns empty if the block is unmapped or no rule matches (caller should fall back to
     * vanilla).
     */
    public Optional<ResolvedRule> lookup(BlockState below) {
        List<ResolvedRule> rules = byBlock.get(below.getBlock());
        if (rules == null) {
            return Optional.empty();
        }
        for (ResolvedRule rule : rules) {
            if (rule.matches(below)) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    /**
     * Resolves a parsed {@link Config} into runtime mappings, skipping (with a warning) any
     * entries that reference unknown block or sound ids so one bad line can't break the rest.
     */
    public static SoundMappings resolve(Config config) {
        Map<Block, List<ResolvedRule>> byBlock = new HashMap<>();

        config.mappings.forEach((blockId, rules) -> {
            Identifier blockKey = Identifier.tryParse(blockId);
            if (blockKey == null || !BuiltInRegistries.BLOCK.containsKey(blockKey)) {
                MoreNoteBlockSoundsClient.LOGGER.warn("Skipping mapping for unknown block id '{}'", blockId);
                return;
            }
            Block block = BuiltInRegistries.BLOCK.getValue(blockKey);

            if (rules == null || rules.isEmpty()) {
                MoreNoteBlockSoundsClient.LOGGER.warn("Skipping block '{}' with no rules", blockId);
                return;
            }

            List<ResolvedRule> resolved = new ArrayList<>(rules.size());
            for (Config.Rule rule : rules) {
                resolveRule(blockId, rule).ifPresent(resolved::add);
            }
            if (!resolved.isEmpty()) {
                byBlock.put(block, List.copyOf(resolved));
            }
        });

        return new SoundMappings(Map.copyOf(byBlock));
    }

    private static Optional<ResolvedRule> resolveRule(String blockId, Config.Rule rule) {
        if (rule == null || rule.sound == null) {
            MoreNoteBlockSoundsClient.LOGGER.warn("Skipping rule with no sound for block '{}'", blockId);
            return Optional.empty();
        }
        Identifier soundKey = Identifier.tryParse(rule.sound);
        if (soundKey == null) {
            MoreNoteBlockSoundsClient.LOGGER.warn("Skipping rule with invalid sound id '{}' for block '{}'",
                rule.sound, blockId);
            return Optional.empty();
        }

        // Prefer the registered sound event (gets a proper registry holder); fall back to a
        // direct, variable-range event for ids that aren't registered as events.
        Holder<SoundEvent> holder = BuiltInRegistries.SOUND_EVENT.get(soundKey)
            .<Holder<SoundEvent>>map(reference -> reference)
            .orElseGet(() -> Holder.direct(SoundEvent.createVariableRangeEvent(soundKey)));

        Map<String, String> when = (rule.when == null || rule.when.isEmpty()) ? null : Map.copyOf(rule.when);
        return Optional.of(new ResolvedRule(when, holder, rule.semitones, rule.variant));
    }

    /**
     * Compares a blockstate property (by its string name) against an expected string value.
     * Returns false if the block has no such property, so a {@code when} clause naming an
     * irrelevant property simply never matches rather than throwing.
     */
    private static boolean propertyEquals(BlockState state, String propertyName, String expectedValue) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals(propertyName)) {
                return valueName(state, property).equals(expectedValue);
            }
        }
        return false;
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
