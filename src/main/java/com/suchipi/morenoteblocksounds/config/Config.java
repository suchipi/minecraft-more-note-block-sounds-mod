package com.suchipi.morenoteblocksounds.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.suchipi.morenoteblocksounds.MoreNoteBlockSoundsClient;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The on-disk JSON config, as parsed by Gson. This is the raw "wire" shape; it gets
 * resolved into runtime {@link SoundMappings} (with real SoundEvent holders / blocks)
 * by {@link SoundMappings#resolve(Config)}.
 *
 * <p>JSON has no comments, so a leading {@code _comment} field carries human guidance;
 * the README documents the full schema.
 */
public class Config {

    /** Bumped if the schema ever changes in an incompatible way. */
    public int schemaVersion = 1;

    public String _comment =
        "Map the block BELOW a note block to a sound. Keys are block ids (e.g. minecraft:amethyst_block); "
            + "each maps to a list of rules tried in order. A rule's optional 'when' matches blockstate properties "
            + "(string compare, e.g. {\"powered\": \"true\"}); the first matching rule wins, and a rule with no "
            + "'when' is the default. 'sound' is a sound event id. 'semitones' transposes so note=12 lands on the "
            + "desired pitch (vanilla instruments are tuned to F#4). 'variant' (0-based) pins one of the sound's "
            + ".ogg variants so the pitch stays consistent. Unknown keys are ignored for forward-compat.";

    /** block id -> ordered list of rules. */
    public Map<String, List<Rule>> mappings = new LinkedHashMap<>();

    /** A single rule in the on-disk config. */
    public static class Rule {
        /**
         * Optional blockstate-property predicate. Every entry must equal the corresponding
         * property's value (compared by its string name) on the block below for this rule to
         * match. Null/absent means "match any state of this block" (the default rule).
         */
        public Map<String, String> when;

        /** Sound event id to play, e.g. {@code minecraft:block.amethyst_block.step}. */
        public String sound;

        /** Semitone transpose applied on top of the note value. Fractional values are allowed for fine tuning. */
        public float semitones = 0;

        /**
         * Which variant of the sound event to always play (0-based index into the event's
         * sound list). Many block sounds ship as several differently-pitched .ogg variants;
         * pinning one keeps the note-block pitch consistent. Out-of-range falls back to the
         * normal (random) variant.
         */
        public int variant = 0;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /**
     * Loads the config from {@code config/morenoteblocksounds.json}, writing the default
     * config first if the file is missing. On a parse error, logs and falls back to defaults
     * (without overwriting the user's broken file).
     */
    public static Config loadOrCreate(Path configFile) {
        if (!Files.exists(configFile)) {
            Config defaults = createDefault();
            write(configFile, defaults);
            return defaults;
        }

        try (Reader reader = Files.newBufferedReader(configFile)) {
            Config config = GSON.fromJson(reader, Config.class);
            if (config == null) {
                MoreNoteBlockSoundsClient.LOGGER.warn("Config at {} was empty; using defaults.", configFile);
                return createDefault();
            }
            if (config.mappings == null) {
                config.mappings = new LinkedHashMap<>();
            }
            return config;
        } catch (IOException | JsonSyntaxException e) {
            MoreNoteBlockSoundsClient.LOGGER.error(
                "Failed to read config at {}; using defaults (your file was left untouched).", configFile, e);
            return createDefault();
        }
    }

    private static void write(Path configFile, Config config) {
        try {
            Files.createDirectories(configFile.getParent());
            try (Writer writer = Files.newBufferedWriter(configFile)) {
                GSON.toJson(config, writer);
            }
            MoreNoteBlockSoundsClient.LOGGER.info("Wrote default config to {}", configFile);
        } catch (IOException e) {
            MoreNoteBlockSoundsClient.LOGGER.error("Failed to write default config to {}", configFile, e);
        }
    }

    /**
     * The shipped defaults: the three blocks the mod was originally built for. Semitone
     * offsets default to the calibrated values (see tools/analyze-sound.sh and the README).
     */
    public static Config createDefault() {
        Config config = new Config();

        config.mappings.put("minecraft:amethyst_block",
            List.of(rule("minecraft:block.amethyst_block.step", DefaultTuning.AMETHYST_BLOCK_STEP, DefaultTuning.AMETHYST_BLOCK_STEP_VARIANT)));
        config.mappings.put("minecraft:bone_block",
            List.of(rule("minecraft:block.bone_block.break", DefaultTuning.BONE_BLOCK_BREAK, DefaultTuning.BONE_BLOCK_BREAK_VARIANT)));
        config.mappings.put("minecraft:bamboo_block",
            List.of(rule("minecraft:block.bamboo.break", DefaultTuning.BAMBOO_BREAK, DefaultTuning.BAMBOO_BREAK_VARIANT)));

        return config;
    }

    private static Rule rule(String sound, float semitones, int variant) {
        Rule rule = new Rule();
        rule.sound = sound;
        rule.semitones = semitones;
        rule.variant = variant;
        return rule;
    }
}
