package com.jaymoskitchen.pw.client.fishing;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * How each fish's body moves as it swims. From Reel n Creel by EsclovrRivulet, CC BY-SA 4.0
 * (https://github.com/EsclovrRivulet/Reel-n-Creel, commit aac06682); this file is under that licence too. Changed: cut down to the rigs, and our own ids mapped to their models.
 * The licence is in src/main/resources/licenses/reel-n-creel.
 */
final class CreelRigs {
    /** How a body beats (its speed and the sway of the whole fish, degrees) and how each part of it swings. */
    record Rig(float beat, float bodyYaw, List<Limb> limbs) {
    }

    /** A part (its path from the root), the axis it turns (xyz) or shifts (XYZ) on, how far and fast, and whether it works harder out of water. */
    record Limb(String part, char axis, float amp, float freq, float phase, boolean effort) {
    }

    private CreelRigs() {
    }

    static final Rig PERCOID = new Rig(0.6F, 4.3F, List.of(
            new Limb("body_back", 'y', -0.25F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.45F, 1.0F, -0.9F, true),
            new Limb("pectoral_right", 'z', -0.22F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.22F, 2.0F, 0.0F, false)));

    static final Rig SALMONID = new Rig(0.6F, 4.3F, List.of(
            new Limb("body_back", 'y', -0.3F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.5F, 1.0F, -1.2F, true),
            new Limb("pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig SUNFISH = new Rig(0.6F, 4.3F, List.of(
            new Limb("body_back", 'y', -0.25F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.45F, 1.0F, -0.9F, true),
            new Limb("pectoral_right", 'z', -0.22F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.22F, 2.0F, 0.0F, false)));

    static final Rig PIKE = new Rig(0.6F, 4.0F, List.of(
            new Limb("body_back", 'y', -0.32F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.5F, 1.0F, -1.3F, true),
            new Limb("pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig CATFISH = new Rig(0.6F, 4.3F, List.of(
            new Limb("body_back", 'y', -0.28F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.45F, 1.0F, -1.0F, true),
            new Limb("pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig SUCKER = new Rig(0.6F, 4.3F, List.of(
            new Limb("body_back", 'y', -0.25F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.45F, 1.0F, -0.9F, true),
            new Limb("pectoral_right", 'z', -0.22F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.22F, 2.0F, 0.0F, false)));

    static final Rig HERRING = new Rig(0.6F, 4.3F, List.of(
            new Limb("body_back", 'y', -0.25F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_fin", 'y', -0.5F, 1.0F, -0.9F, true),
            new Limb("pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig STURGEON = new Rig(0.45F, 3.0F, List.of(
            new Limb("body_back", 'y', -0.15F, 1.0F, 0.0F, true),
            new Limb("body_back/tail_stalk", 'y', -0.25F, 1.0F, -0.8F, true),
            new Limb("body_back/tail_stalk/tail_fin", 'y', -0.35F, 1.0F, -1.6F, true),
            new Limb("pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig MAHI = new Rig(0.55F, 3.5F, List.of(
            new Limb("body_front/body_mid", 'y', -0.06F, 1.0F, 0.0F, true),
            new Limb("body_front/body_mid/body_back", 'y', -0.1F, 1.0F, -0.6F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk", 'y', -0.14F, 1.0F, -1.2F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk/tail_fin", 'y', -0.3F, 1.0F, -1.8F, true),
            new Limb("body_front/pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("body_front/pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig TUNA = new Rig(0.8F, 1.5F, List.of(
            new Limb("body_front/body_mid", 'y', -0.02F, 1.0F, 0.0F, true),
            new Limb("body_front/body_mid/body_back", 'y', -0.05F, 1.0F, -0.4F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk", 'y', -0.18F, 1.0F, -0.8F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk/tail_fin", 'y', -0.3F, 1.0F, -1.4F, true),
            new Limb("body_front/pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("body_front/pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig BILLFISH = new Rig(0.42F, 3.0F, List.of(
            new Limb("body_front/body_mid", 'y', -0.05F, 1.0F, 0.0F, true),
            new Limb("body_front/body_mid/body_back", 'y', -0.1F, 1.0F, -0.7F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk", 'y', -0.14F, 1.0F, -1.4F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk/tail_fin", 'y', -0.3F, 1.0F, -2.1F, true),
            new Limb("body_front/pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("body_front/pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig TARPON = new Rig(0.5F, 3.0F, List.of(
            new Limb("body_front/body_mid", 'y', -0.05F, 1.0F, 0.0F, true),
            new Limb("body_front/body_mid/body_back", 'y', -0.09F, 1.0F, -0.6F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk", 'y', -0.13F, 1.0F, -1.2F, true),
            new Limb("body_front/body_mid/body_back/tail_stalk/tail_fin", 'y', -0.28F, 1.0F, -1.8F, true),
            new Limb("body_front/pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("body_front/pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    static final Rig GAR = new Rig(0.5F, 3.0F, List.of(
            new Limb("body_mid", 'y', -0.08F, 1.0F, 0.0F, true),
            new Limb("body_back", 'X', -0.8F, 1.0F, 0.0F, true),
            new Limb("body_back", 'y', -0.25F, 1.0F, -0.7F, true),
            new Limb("body_back/tail_fin", 'y', -0.45F, 1.0F, -1.5F, true),
            new Limb("pectoral_right", 'z', -0.2F, 2.0F, 0.0F, false),
            new Limb("pectoral_left", 'z', 0.2F, 2.0F, 0.0F, false)));

    private static final Map<String, Rig> RIGS = Map.ofEntries(
        Map.entry("perch", PERCOID),
        Map.entry("yellow_perch", PERCOID),
        Map.entry("walleye", PERCOID),
        Map.entry("smallmouth_bass", PERCOID),
        Map.entry("largemouth_bass", PERCOID),
        Map.entry("white_bass", PERCOID),
        Map.entry("striped_bass", PERCOID),
        Map.entry("yelloweye_rockfish", PERCOID),
        Map.entry("lingcod", PERCOID),
        Map.entry("rainbow_trout", SALMONID),
        Map.entry("steelhead", SALMONID),
        Map.entry("cutthroat_trout", SALMONID),
        Map.entry("brown_trout", SALMONID),
        Map.entry("brook_trout", SALMONID),
        Map.entry("tiger_trout", SALMONID),
        Map.entry("lake_trout", SALMONID),
        Map.entry("arctic_char", SALMONID),
        Map.entry("atlantic_salmon", SALMONID),
        Map.entry("king_salmon", SALMONID),
        Map.entry("coho_salmon", SALMONID),
        Map.entry("chum_salmon", SALMONID),
        Map.entry("pink_salmon", SALMONID),
        Map.entry("masu_salmon", SALMONID),
        Map.entry("arctic_grayling", SALMONID),
        Map.entry("lake_whitefish", SALMONID),
        Map.entry("mountain_whitefish", SALMONID),
        Map.entry("bluegill_sunfish", SUNFISH),
        Map.entry("rock_bass", SUNFISH),
        Map.entry("crappie", SUNFISH),
        Map.entry("northern_pike", PIKE),
        Map.entry("muskie", PIKE),
        Map.entry("channel_catfish", CATFISH),
        Map.entry("bullhead_catfish", CATFISH),
        Map.entry("burbot", CATFISH),
        Map.entry("white_sucker", SUCKER),
        Map.entry("shorthead_redhorse", SUCKER),
        Map.entry("northern_pikeminnow", SUCKER),
        Map.entry("creek_chub", SUCKER),
        Map.entry("longnose_dace", SUCKER),
        Map.entry("common_carp", SUCKER),
        Map.entry("pacific_herring", HERRING),
        Map.entry("american_shad", HERRING),
        Map.entry("threadfin_shad", HERRING),
        Map.entry("goldeye", HERRING),
        Map.entry("capelin", HERRING),
        Map.entry("white_sturgeon", STURGEON),
        Map.entry("mahi_mahi", MAHI),
        Map.entry("bluefin_tuna", TUNA),
        Map.entry("yellowfin_tuna", TUNA),
        Map.entry("sailfish", BILLFISH),
        Map.entry("tarpon", TARPON),
        Map.entry("barracuda", PIKE),
        Map.entry("alligator_gar", GAR));

    /** Our fish with ids of their own: the model each is drawn with (catfish, chub and zander: the nearest cousin's). */
    private static final Map<String, String> MODELS = Map.ofEntries(
        Map.entry("carp", "common_carp"), Map.entry("pike", "northern_pike"), Map.entry("trout", "brown_trout"),
        Map.entry("char", "arctic_char"), Map.entry("grayling", "arctic_grayling"), Map.entry("whitefish", "lake_whitefish"),
        Map.entry("herring", "pacific_herring"), Map.entry("catfish", "channel_catfish"), Map.entry("chub", "creek_chub"),
        Map.entry("zander", "walleye"));

    /** The model our species {@code id} is drawn with, or null if it has one of our own. */
    static @Nullable String model(String id) {
        String model = MODELS.getOrDefault(id, id);
        return RIGS.containsKey(model) ? model : null;
    }

    static Rig rig(String model) {
        return RIGS.get(model);
    }
}
