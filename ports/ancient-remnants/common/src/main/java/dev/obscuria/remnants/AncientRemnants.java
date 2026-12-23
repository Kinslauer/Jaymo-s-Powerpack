package dev.obscuria.remnants;

import dev.obscuria.remnants.config.CommonConfig;
import dev.obscuria.remnants.network.ClientboundBlessingAcquiredPayload;
import dev.obscuria.remnants.registry.AncientRemnantsRegistries;
import dev.obscuria.remnants.server.BlessingCommand;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class AncientRemnants {

    public static final String MOD_ID = "ancient_remnants";
    public static final String DISPLAY_NAME = "Ancient Remnants";
    public static final Logger LOG = LoggerFactory.getLogger(DISPLAY_NAME);

    public static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath(MOD_ID, name);
    }

    public static void init() {
        CommonConfig.init();
        AncientRemnantsRegistries.init();
        CommandRegistrationCallback.EVENT.register(BlessingCommand::register);
        registerPayloads();
    }

    private static void registerPayloads() {
        // the client side's receiver is registered in AncientRemnantsClient
        PayloadTypeRegistry.clientboundPlay().register(
                ClientboundBlessingAcquiredPayload.TYPE,
                ClientboundBlessingAcquiredPayload.STREAM_CODEC);
    }
}
