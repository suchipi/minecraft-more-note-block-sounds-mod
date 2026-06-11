package com.suchipi.morenoteblocksounds;

import com.suchipi.morenoteblocksounds.config.Config;
import com.suchipi.morenoteblocksounds.config.SoundMappings;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Client entrypoint. Loads the config and resolves it into {@link SoundMappings}, which
 * {@code SoundPacketMixin} consults when a note-block sound packet arrives. This is a
 * client-only mod: the substitution happens on the client receiving the sound, so it only
 * affects clients that have the mod installed.
 */
public class MoreNoteBlockSoundsClient implements ClientModInitializer {

    public static final String MOD_ID = "morenoteblocksounds";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static volatile SoundMappings mappings = SoundMappings.empty();

    /** The resolved mappings the mixin queries. Never null. */
    public static SoundMappings mappings() {
        return mappings;
    }

    @Override
    public void onInitializeClient() {
        Path configFile = FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json");
        Config config = Config.loadOrCreate(configFile);
        mappings = SoundMappings.resolve(config);
        LOGGER.info("Loaded {} note-block sound mapping(s).", config.mappings.size());
    }
}
