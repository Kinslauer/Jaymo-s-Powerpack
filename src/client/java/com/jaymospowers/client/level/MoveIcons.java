package com.jaymospowers.client.level;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The icon a move shows on the hub map ({@link PowerPage}): a game item picked by the words in the move's name ("Ice
 * Javelin" a packed ice, "Undertow" a heart of the sea), so a new move or a new Xenoform shape has one without a list to
 * keep. The first entry of {@link #WORDS} that the name has a word starting with wins, so the telling words come before the
 * common ones. A name with none of them gets a plain icon picked by its letters (always the same for that name).
 */
final class MoveIcons {
	private static final Map<String, Item> WORDS = new LinkedHashMap<>();
	private static final Item[] PLAIN = {Items.NETHER_STAR, Items.FIREWORK_STAR, Items.AMETHYST_SHARD, Items.GLOWSTONE_DUST, Items.ENDER_EYE, Items.PRISMARINE_CRYSTALS};
	private static final Map<String, ItemStack> KNOWN = new HashMap<>();

	private MoveIcons() {
	}

	static ItemStack of(String name) {
		return KNOWN.computeIfAbsent(name, MoveIcons::find);
	}

	private static ItemStack find(String name) {
		String low = " " + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ") + " ";
		for (Map.Entry<String, Item> word : WORDS.entrySet()) {
			if (low.contains(" " + word.getKey())) {
				return new ItemStack(word.getValue());
			}
		}
		return new ItemStack(PLAIN[Math.floorMod(low.hashCode(), PLAIN.length)]);
	}

	private static void words(Item item, String... words) {
		for (String word : words) {
			WORDS.putIfAbsent(word, item);
		}
	}

	static {
		// (the ones that would share an icon with the move beside them)
		words(Items.IRON_CHAIN, "rift chains", "choke then");
		words(Items.IRON_PICKAXE, "tunnel");
		words(Items.SADDLE, "ride");
		words(Items.ARMOR_STAND, "attendant");
		words(Items.COMPASS, "blade orders", "back to the middle");
		words(Items.IRON_HOE, "shadow harvest");
		words(Items.PRISMARINE_CRYSTALS, "needle ring", "ice shard");
		words(Items.HEAVY_CORE, "gravity wave", "crush gravity");
		words(Items.NETHERITE_INGOT, "heavier");
		words(Items.LEATHER_BOOTS, "tempest kick");
		words(Items.FEATHER, "spiral dive");
		words(Items.CAMPFIRE, "cook it");
		words(Items.SOUL_SAND, "quiet");
		words(Items.COMPARATOR, "quick change");
		// cold
		words(Items.POWDER_SNOW_BUCKET, "avalanche", "blizzard", "snow mode");
		words(Items.CARVED_PUMPKIN, "snowman");
		words(Items.SNOWBALL, "snowball", "giant ball");
		words(Items.SNOW_BLOCK, "flash freeze", "snow");
		words(Items.BLUE_ICE, "glacier", "ice wall", "rampart");
		words(Items.PACKED_ICE, "ice javelin");
		words(Items.IRON_BOOTS, "skate", "slide kick");
		words(Items.GHAST_TEAR, "frost breath");
		words(Items.ICE, "ice", "frost", "rime");
		// webs
		words(Items.COMPASS, "v wheel", "loaded");
		words(Items.TRIPWIRE_HOOK, "tripwire", "pin held", "hitch");
		words(Items.ELYTRA, "web wings", "elder wings", "wings", "flight", "take off", "sky drop");
		words(Items.COBWEB, "webbed fist", "blossom", "web tie", "web strike");
		words(Items.FISHING_ROD, "reel", "yank", "drag it", "web zip", "tongue", "lash", "great pull");
		words(Items.STRING, "web", "swing");
		words(Items.SPIDER_EYE, "egg sac", "symbiote menu", "feed consume");
		words(Items.PLAYER_HEAD, "swap form");
		words(Items.INK_SAC, "ink", "black mass", "murk", "tendril", "tentacle", "smother a blast");
		// time
		words(Items.RECOVERY_COMPASS, "rewind", "sweep the day back");
		words(Items.DAYLIGHT_DETECTOR, "sweep the day");
		words(Items.TOTEM_OF_UNDYING, "back on your feet", "mend", "heal", "regrow");
		words(Items.SUGAR, "overclock", "fast forward", "speed yourself", "velocity", "overdrive", "streak", "cruise");
		words(Items.COMPARATOR, "gear", "dial", "tune");
		words(Items.CLOCK, "time", "stasis");
		words(Items.ENDER_PEARL, "phase", "blink", "flash step", "flicker", "nightstep", "switch", "swap", "vanish", "zip", "behind");
		words(Items.IRON_PICKAXE, "tunnel", "drill", "burrow", "tear out");
		words(Items.LIGHTNING_ROD.asList().getFirst(), "static", "lightning", "thunder", "storm split", "bolt rally", "arc", "shutdown", "overcharge", "tempest mode", "stormbound");
		// weight and rock
		words(Items.CHORUS_FRUIT, "rift", "void gate", "step through", "endless fall", "recursive", "void pocket", "surface", "event horizon", "singularity");
		words(Items.FIRE_CHARGE, "meteor", "comet", "skyfall", "blast pod", "ki blast", "fire bolt", "fire shot", "fire charge");
		words(Items.END_STONE, "planet", "orbit");
		words(Items.COBBLESTONE, "rock", "boulder", "chunk", "steal", "rubble");
		words(Items.SMOOTH_STONE_SLAB, "slab", "earthboard", "overturn");
		words(Items.FEATHER, "weightless", "lighter", "drift", "float", "hops", "feather");
		words(Items.ANVIL, "crush", "heavier", "heavy hand", "gravity", "immense field", "ground", "stomp", "slam", "drop");
		words(Items.SHULKER_SHELL, "lift", "inversion", "fall sideways", "fall forward", "graviton", "throw high");
		words(Items.LODESTONE, "pull", "repel", "polestar", "field", "magnet");
		// sound
		words(Items.SCULK_SHRIEKER, "sonic", "shriek", "wail", "howl", "screech");
		words(Items.LEATHER, "hush", "quiet");
		words(Items.NOTE_BLOCK, "sound", "voice", "chord", "stun pulse", "bass", "lure");
		words(Items.GOAT_HORN, "roar", "croak", "taunt", "whistle", "rally");
		words(Items.SCULK_SENSOR, "sculk", "echo", "sonar", "tremor", "deep sense", "pulse");
		words(Items.AMETHYST_CLUSTER, "crystal", "spike f", "shard storm", "shard", "prism");
		words(Items.GLASS, "shatter", "bubble", "mirror", "airless");
		words(Items.SPYGLASS, "scan", "sight", "far sight", "watch", "look through", "scent", "mark of", "stare", "wary", "next mark", "visions");
		// smoke, fire and storm
		words(Items.WATER_BUCKET, "raincloud", "soot rain", "downpour", "water dome", "water spray", "geyser", "surf", "whirlpool");
		words(Items.CAMPFIRE, "smokescreen", "smog", "smoke jet", "soot jet", "ash");
		words(Items.GUNPOWDER, "bomb", "cook it", "smoke", "black lung", "vapour", "smother", "fog", "pour");
		words(Items.MAGMA_CREAM, "pyroclasm", "lava", "molten", "fire nova", "blaze nova", "heat", "smelt");
		words(Items.BLAZE_POWDER, "sunheart", "corona", "eye beam", "fire", "flame", "flare", "sunray", "sun jet", "charge ki", "ki ", "backdraft");
		words(Items.BREEZE_ROD, "cyclone", "tornado", "tempest", "whirlwind", "vortex", "spiral", "shell spin", "storm", "harness", "maelstrom");
		words(Items.WIND_CHARGE, "wind", "tailwind", "gust", "gale", "zephyr", "air artillery", "wall shot", "recoil", "blast dash", "dash");
		// sea and shadow
		words(Items.PRISMARINE_SHARD, "needle", "tide blade");
		words(Items.TRIDENT, "crescent", "lance", "fang");
		words(Items.HEART_OF_THE_SEA, "tide", "undertow", "water", "drown", "shoal", "sea", "jet");
		words(Items.NAUTILUS_SHELL, "shell", "slip", "dart");
		words(Items.SOUL_LANTERN, "soul", "harvest", "pick the shape");
		words(Items.WITHER_SKELETON_SKULL, "necromancy", "skull", "erase", "snap", "dread", "terror");
		words(Items.ENDER_EYE, "shadow", "void", "phantom", "shroud", "veil", "unseen", "fade", "deep fade", "nightwing", "nightfall", "endshade", "wraithwalk", "ghost ray", "overshadow", "thin out");
		words(Items.SCULK_CATALYST, "pit", "dark");
		// blades, fists and shields
		words(Items.NETHERITE_SWORD, "damocles", "hundred blades", "closing ring", "stillwater");
		words(Items.SHIELD, "guard", "barrier", "counter", "parry", "brace", "bastion", "bone shield", "hide", "skin", "plate", "reflect", "roll up", "defuse", "colossus", "titan", "monolith", "giant size");
		words(Items.IRON_CHAIN, "chain", "bind", "clamp", "grip", "pin");
		words(Items.DISPENSER, "cannon", "volley", "missile");
		words(Items.IRON_SWORD, "blade", "barrage", "weapon", "strike", "technique", "rake", "saw", "knives");
		words(Items.BUNDLE, "pocket", "rummage", "gulp", "engulf");
		words(Items.FILLED_MAP, "travel");
		words(Items.LEAD, "lead", "fetch", "command");
		words(Items.LEATHER_BOOTS, "kick", "leap", "bound", "spring", "pounce", "lunge", "scuttle", "boing", "climb", "dive", "stoop", "takedown");
		words(Items.MACE, "punch", "fist", "attack", "blow", "combo", "clap", "swat", "hammer", "mallet", "hurl", "suplex", "gut blast", "beat");
		words(Items.GOAT_HORN, "charge", "gore", "horn", "rampage");
		words(Items.BONE, "bone", "rib", "bite", "lockjaw", "megalodon", "ossuary", "play dead", "frenzy", "death roll", "fall apart", "spine");
		words(Items.STICKY_PISTON, "push", "shove", "throw", "piston", "rebound", "let go", "send");
		words(Items.HOPPER, "nearer", "reach", "grab", "stretch", "tear their", "meld", "overmeld", "possess");
		words(Items.SLIME_BALL, "split", "spit", "squeeze", "merge", "roll", "wrap");
		words(Items.WITHER_ROSE, "rot", "blight", "poison", "drain", "sting", "leech");
		words(Items.HONEYCOMB, "honey", "scatter", "swarm", "formation", "queen of the hive", "broodmother");
		words(Items.VINE, "root", "thorn", "hedge", "bloom", "elder grove");
		words(Items.DRAGON_BREATH, "breath", "dragon", "elder wyrm");
		words(Items.TNT, "fuse", "destruct", "burst", "detonate", "sabotage", "haywire", "hurt go");
		words(Items.GLOWSTONE_DUST, "light", "radiance", "beacon", "limit break");
		words(Items.PLAYER_HEAD, "double", "images", "face", "attendant", "arm", "form", "transform", "turn", "down corrupted");
		words(Items.SAND, "sand");
		words(Items.RABBIT_FOOT, "tail", "land", "stalk", "bounce");
		words(Items.GLASS_PANE, "wall");
		words(Items.POTION, "potion", "temper");
		words(Items.REDSTONE, "hack", "mind", "overmind", "blind");
	}
}
