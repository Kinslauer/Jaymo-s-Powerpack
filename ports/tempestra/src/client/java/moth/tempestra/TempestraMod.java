package moth.tempestra;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TempestraMod {
    public static final String MOD_ID = "tempestra";
    public static final Logger LOGGER = LoggerFactory.getLogger("Tempestra");

    private TempestraMod() {
    }

    public static void initializeClient() {
        LOGGER.info("[Tempestra] Initializing Tempestra!");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
