package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Restoration;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.stealth.TrailReading;
import com.jaymoskingdoms.fight.tactics.FoeStudy;
import com.jaymoskingdoms.monsters.GreatLairs;
import com.jaymoskingdoms.world.hunters.MonsterKinds;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.biome.Biome;

/**
 * The Ranger: the old Archer's and Survivalist's perks together ({@link ClassPerks}: bows, Headshot with its pins and pincushion, the
 * drawn jump, a lean stomach, the soft landing, Second Wind) and, besides:
 *
 * <ul>
 * <li><b>Favoured foes:</b> never picked (Andy, 2026-12-02: "no more paths"). A Hunter's are monsters, the dead and greenskins
 * ({@link #hunterQuarry}); a Ranger's are all the others, raiders, beasts and spiders ({@link #rangerQuarry}). {@link #FOE_DAMAGE}
 * more harm to them, from bow or blade ({@link #dealt}), and {@link #FOE_LAND_DAMAGE} more again on favoured land.</li>
 * <li><b>Favoured land:</b> a kind of country (forest, taiga, jungle, mountain, desert, swamp, plains, snow, underground, water).
 * A Ranger begins with the land they start in; with sneak held, the class key claims the land they stand in instead, once a day.
 * There they move quietly ({@link #quiet}).</li>
 * <li><b>Tracking:</b> the class key reads the ground ({@link TrailReading}) at once, farther on favoured land; the favoured
 * foe's prints are read at the farthest and oldest and stand out larger.</li>
 * <li><b>Quiet:</b> a Ranger's noise carries less ({@link Awareness#noise}) and mobs notice them from less far ({@link Senses#factor}).</li>
 * </ul>
 * <p>The Hunter (Andy, 2026-12-02: "one of the two ranger classes should specialize only in monsters and fight like the
 * witchers", then "yes based of witchers") is a class of its own now ({@link PlayerClass#HUNTER}, its tree
 * {@code trees/HunterTree}). It shares only this much with the Ranger: favoured foes (its own, {@link #hunterQuarry}, with no
 * favoured land) and the class key's tracking ({@link #hunterKey}); held, that key is the Hunter's senses.
 */
public final class Rangers {
	/** The extra harm to a favoured foe, and again on favoured land (shares). */
	static final double FOE_DAMAGE = 0.25, FOE_LAND_DAMAGE = 0.15;
	/** How much of a Ranger's noise and sight-range is left, anywhere and on favoured land (shares). */
	static final double QUIET = 0.8, QUIET_LAND = 0.6;
	/** The wait between trackings and between claims of land (ticks). */
	static final int TRACK_COOLDOWN = 100, CLAIM_COOLDOWN = 24000;
	/** What the saved favour names as the foe (the foes themselves are fixed by class, {@link #favoured}). */
	static final String RANGED = "ranger";
	public static final String[] LANDS = {"underground", "water", "snow", "desert", "swamp", "jungle", "taiga", "mountain", "forest", "plains"};

	/** The favoured foe (only a name now, {@link #RANGED}) and favoured land. Saved, kept through death. */
	record Favour(String foe, String land) {
		static final Codec<Favour> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("foe", "monsters").forGetter(Favour::foe),
			Codec.STRING.optionalFieldOf("land", "forest").forGetter(Favour::land)
		).apply(i, Favour::new));
	}

	static final AttachmentType<Favour> FAVOUR = AttachmentRegistry.create(JaymosKingdoms.id("ranger_favour"), b -> b.persistent(Favour.CODEC).copyOnDeath());
	/** When the land was last claimed (game time). */
	static final AttachmentType<Long> CLAIMED = AttachmentRegistry.create(JaymosKingdoms.id("ranger_claimed"), b -> b.persistent(Codec.LONG).copyOnDeath());

	private static final Map<UUID, Long> TRACKED = new HashMap<>();

	private Rangers() {
	}

	/**
	 * Tracking with the class key marks the favoured foes whose prints were read, if still within this far (blocks): they
	 * show through walls to the Ranger alone for this long (ticks).
	 */
	static final double MARK_REACH = 64.0;
	static final int MARK_TICKS = 600;
	/** On favoured land the favoured foe's trail shows by itself this often (ticks): the trail is never lost there. */
	static final int TRAIL_EVERY = 60;
	/** A menu shows at most this many lands at once. */
	private static final int LANDS_A_PAGE = 5;
	/** Those still to be asked what they hunt and where, and how long after joining they are (ticks). */
	private static final java.util.Set<UUID> TO_ASK = new java.util.HashSet<>();
	private static final int ASK_AFTER = 20 * 10;

	static void register() {
		// an old Archer or Survivalist, a Ranger now, hasn't said where they are at home: they are asked
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			if (Classes.is(player, PlayerClass.RANGER) && player.getAttached(FAVOUR) == null) {
				player.setAttached(FAVOUR, new Favour(RANGED, land(player.level(), player.blockPosition())));
				// (asked once they are in and looking about, not into the loading screen)
				TO_ASK.add(player.getUUID());
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.tickCount > ASK_AFTER && player.isAlive() && TO_ASK.remove(player.getUUID())) {
					askLand(player, 0);
				}
				if ((player.tickCount + player.getId()) % TRAIL_EVERY != 0 || !player.isAlive() || player.isSpectator()
					|| !Classes.is(player, PlayerClass.RANGER) || !(player.level() instanceof ServerLevel level)
					|| !home(level, player)) {
					continue;
				}
				TrailReading.read(level, player, 1, e -> e instanceof LivingEntity living && favoured(player, living, PlayerClass.RANGER), true);
			}
		});
	}

	/** Asks {@code player} which country they know: a page of lands, and a way to the rest. Left unanswered, it is where they stand. */
	private static void askLand(ServerPlayer player, int page) {
		java.util.List<Menus.Choice> choices = new java.util.ArrayList<>();
		int from = page * LANDS_A_PAGE;
		for (int i = from; i < Math.min(LANDS.length, from + LANDS_A_PAGE); i++) {
			String land = LANDS[i];
			choices.add(Menus.Choice.of(Component.translatable("option.jaymoskingdoms.land." + land), p -> {
				p.setAttached(FAVOUR, new Favour(RANGED, land));
				p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranger.land", Component.translatable("option.jaymoskingdoms.land." + land)));
			}));
		}
		int next = from + LANDS_A_PAGE < LANDS.length ? page + 1 : 0;
		choices.add(Menus.Choice.of(Component.translatable("message.jaymoskingdoms.ranger.other_lands"), p -> askLand(p, next)));
		Menus.ask(player, player, Component.translatable("message.jaymoskingdoms.ranger.ask_land"), choices);
	}

	static void clear() {
		TO_ASK.clear();
		TRACKED.clear();
	}

	/** A new Ranger's favoured foes are fixed; their favoured land they are asked for. */
	static void begin(ServerPlayer player) {
		player.setAttached(FAVOUR, new Favour(RANGED, land(player.level(), player.blockPosition())));
		// the land is theirs to name (unanswered, it is where they stand)
		askLand(player, 0);
	}

	/** Whether {@code player} is a Hunter, as their first class or their second (both sides): the Hunter's kit asks this. */
	public static boolean hunter(Player player) {
		return Classes.is(player, PlayerClass.HUNTER);
	}

	/**
	 * Whether {@code player} may throw Jaymo's Powers' bombs (asked by its {@code KingdomsCompat.throwsBombs}): a Hunter, a
	 * Tinkerer or a Marksman, first class or second (Andy, 2026-12-02: "they can multiclass and gain access to sigils and
	 * bombs, where rangers dont", then "Hunter tinker, marksman"), or creative.
	 */
	public static boolean throwsBombs(Player player) {
		return hunter(player) || Classes.is(player, PlayerClass.TINKERER) || Classes.is(player, PlayerClass.MARKSMAN)
			|| player.isCreative();
	}

	/** Whether {@code e} is {@code player}'s favoured foe: a Hunter's ({@link #hunterQuarry}) or a Ranger's ({@link #rangerQuarry}), as they hold. */
	public static boolean favoured(Player player, LivingEntity e) {
		return favoured(player, e, PlayerClass.HUNTER) || favoured(player, e, PlayerClass.RANGER);
	}

	/** Whether {@code e} is a favoured foe of {@code cls} (the Hunter or the Ranger), and {@code player} holds it. */
	static boolean favoured(Player player, LivingEntity e, PlayerClass cls) {
		return Classes.is(player, cls) && (cls == PlayerClass.HUNTER ? hunterQuarry(e) : cls == PlayerClass.RANGER && rangerQuarry(e));
	}

	/**
	 * A Hunter's favoured foes (Andy, 2026-12-02: "only hunters get the monster, dead and greenskin, ranger gets all the
	 * others"): the dead, greenskins (goblins, orcs, ogres, trolls, the piglin kin), and monsters: every hostile creature
	 * ({@link Enemy}) and kind of monster ({@link MonsterKinds}), the cursed (a vampire or a werewolf in its beast, Hunter's
	 * Road 9's cursed people), burrow-imps and lair beasts (the great creatures of the beasts' kind that are no animal, and
	 * whatever keeps a great lair). Never people, nor the Ranger's raiders, beasts and spiders ({@link #rangerKind}): the
	 * dead, the cursed and greenskins are asked first, so a risen raider or a cursed villager still counts.
	 */
	public static boolean hunterQuarry(LivingEntity e) {
		if (MonsterKinds.is(e, MonsterKinds.CURSED)) {
			return true;
		}
		if (e instanceof Player) {
			return false;
		}
		if (MonsterKinds.is(e, MonsterKinds.DEAD) || Restoration.undead(e) || isFoe("greenskins", e)) {
			return true;
		}
		if (MonsterKinds.is(e, MonsterKinds.PEOPLE) || e instanceof net.minecraft.world.entity.npc.Npc || e instanceof Folk) {
			return false;
		}
		// the keepers of the great lairs are monsters, whatever beast they are
		if (e.level() instanceof ServerLevel level && GreatLairs.of(level.getServer(), e.getUUID()) != null) {
			return true;
		}
		if (rangerKind(e)) {
			return false;
		}
		if (MonsterKinds.is(e, MonsterKinds.CORPSE_EATERS) || MonsterKinds.is(e, MonsterKinds.BRUTES) || MonsterKinds.is(e, MonsterKinds.SPIRITS)
			|| e instanceof com.jaymoskingdoms.monsters.burrow.BurrowImp || e instanceof com.jaymoskingdoms.creatures.Troll) {
			return true;
		}
		// every other hostile creature of the wilds is a monster too (creepers, endermen, slimes, the Nether's and the End's)
		if (e instanceof Enemy) {
			return true;
		}
		// lair beasts: the great creatures of the beasts' kind (never an animal)
		return MonsterKinds.is(e, MonsterKinds.BEASTS) && !(e instanceof Animal);
	}

	/** A Ranger's favoured foes: raiders, beasts and spiders, unless a Hunter's claim them first ({@link #hunterQuarry}). */
	public static boolean rangerQuarry(LivingEntity e) {
		return !(e instanceof Player) && rangerKind(e) && !hunterQuarry(e);
	}

	/** Raiders, beasts or spiders: the Ranger's kinds. */
	private static boolean rangerKind(LivingEntity e) {
		return isFoe("raiders", e) || isFoe("beasts", e) || isFoe("spiders", e);
	}

	/**
	 * Whether {@code player} stands in a favoured land: the one they claimed, or (Field Guide) a second one whose beasts they
	 * know ({@link com.jaymoskingdoms.fieldguide.FieldGuideTies#secondLand}).
	 */
	static boolean home(ServerLevel level, ServerPlayer player) {
		String here = land(level, player.blockPosition());
		return here.equals(land(player)) || here.equals(com.jaymoskingdoms.fieldguide.FieldGuideTies.secondLand(player));
	}

	/** The Ranger's favoured land. */
	public static String land(Player player) {
		Favour f = player.getAttached(FAVOUR);
		return f == null ? "forest" : f.land();
	}

	/** What kind of country {@code pos} is. */
	static String land(ServerLevel level, BlockPos pos) {
		if (!level.canSeeSky(pos) && pos.getY() < level.getSeaLevel() - 4) {
			return "underground";
		}
		return land(level.getBiome(pos));
	}

	/** (Field Guide) The country at {@code pos}, as a Ranger reads it ({@link #land(ServerLevel, BlockPos)}). */
	public static String landAt(ServerLevel level, BlockPos pos) {
		return land(level, pos);
	}

	/** The country a biome belongs to, as {@link #land(ServerLevel, BlockPos)} reads it above ground (Field Guide's chapters use it too). */
	public static String land(Holder<Biome> b) {
		if (b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_RIVER) || b.is(BiomeTags.IS_BEACH)) {
			return "water";
		}
		if (b.getRegisteredName().contains("snow") || b.getRegisteredName().contains("frozen") || b.getRegisteredName().contains("ice") || b.getRegisteredName().contains("grove")) {
			return "snow";
		}
		if (b.getRegisteredName().contains("desert") || b.is(BiomeTags.IS_BADLANDS)) {
			return "desert";
		}
		if (b.getRegisteredName().contains("swamp") || b.getRegisteredName().contains("mangrove")) {
			return "swamp";
		}
		if (b.is(BiomeTags.IS_JUNGLE)) {
			return "jungle";
		}
		if (b.is(BiomeTags.IS_TAIGA)) {
			return "taiga";
		}
		if (b.is(BiomeTags.IS_MOUNTAIN) || b.is(BiomeTags.IS_HILL)) {
			return "mountain";
		}
		if (b.is(BiomeTags.IS_FOREST)) {
			return "forest";
		}
		return "plains";
	}

	/** Whether {@code foe} is of the kind {@code kind} (the old picked kinds, which {@link #hunterQuarry} and {@link #rangerQuarry} share out). */
	static boolean isFoe(String kind, LivingEntity foe) {
		String id = FoeStudy.kind(foe);
		return switch (kind) {
			case "undead" -> Restoration.undead(foe);
			case "raiders" -> foe instanceof AbstractIllager || id.equals("ravager") || id.equals("witch") || id.equals("vex") || id.equals("evoker");
			case "beasts" -> foe instanceof Animal && (foe instanceof NeutralMob || id.equals("hoglin") || id.equals("polar_bear") || id.contains("bear")) || id.contains("wolf");
			case "spiders" -> foe instanceof Spider || id.contains("spider") || id.equals("silverfish") || id.equals("endermite");
			case "greenskins" -> id.contains("goblin") || id.contains("orc") || id.contains("ogre") || id.contains("troll") || id.contains("piglin_brute") || id.equals("zombified_piglin");
			default -> foe instanceof Enemy;
		};
	}

	/** A Ranger's or a Hunter's ({@code cls}) blow on {@code target}: the favoured foe takes more. Called from the class perks. */
	static float dealt(ServerPlayer player, LivingEntity target, float amount, PlayerClass cls) {
		if (!favoured(player, target, cls)) {
			return amount;
		}
		// (only a Ranger has favoured land)
		double more = FOE_DAMAGE + (cls == PlayerClass.RANGER && home(player.level(), player) ? FOE_LAND_DAMAGE : 0.0);
		return amount * (float) (1.0 + more);
	}

	/** How much of {@code player}'s noise and notice-range a Ranger keeps (1 for anyone else). */
	public static double quiet(LivingEntity player) {
		if (!(player instanceof ServerPlayer sp) || !Classes.is(sp, PlayerClass.RANGER)) {
			return 1.0;
		}
		return home(sp.level(), sp) ? QUIET_LAND : QUIET;
	}

	/** A Hunter's class key, tapped: read the ground, their favoured foes' prints at the farthest (held, it is the senses, {@link HunterSenses}). */
	static void hunterKey(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = TRACKED.get(player.getUUID());
		if (last != null && now - last < TRACK_COOLDOWN && now >= last) {
			return;
		}
		TRACKED.put(player.getUUID(), now);
		TrailReading.read(level, player, 1, e -> e instanceof LivingEntity living && favoured(player, living, PlayerClass.HUNTER));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranger.tracking"));
	}

	/** The class key: read the ground; with sneak held, claim the land you stand in. */
	static void key(ServerPlayer player, boolean sneak) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		if (sneak) {
			// (class trees) a Beast Master looking at a beast they tamed bonds with it instead
			if (ClassForks.bond(player)) {
				return;
			}
			Long at = player.getAttached(CLAIMED);
			if (at != null && now - at < CLAIM_COOLDOWN && now >= at) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranger.claimed_lately"));
				return;
			}
			String here = land(level, player.blockPosition());
			player.setAttached(FAVOUR, new Favour(RANGED, here));
			player.setAttached(CLAIMED, now);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranger.land", Component.translatable("option.jaymoskingdoms.land." + here)));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 0.8F);
			return;
		}
		Long last = TRACKED.get(player.getUUID());
		if (last != null && now - last < TRACK_COOLDOWN && now >= last) {
			return;
		}
		TRACKED.put(player.getUUID(), now);
		boolean home = home(level, player);
		// their favoured foe's trail is read as far and as old as any tracker reads, and stands out; and the foes whose fresh
		// prints they read are marked: they show through walls to the Ranger alone for a while (with Powers, its tracker outline)
		for (int id : TrailReading.read(level, player, home ? 1 : 0, e -> e instanceof LivingEntity living && favoured(player, living, PlayerClass.RANGER), false)) {
			if (level.getEntity(id) instanceof LivingEntity foe && foe.isAlive() && foe.distanceToSqr(player) <= MARK_REACH * MARK_REACH) {
				PowersCompat.quarry(foe, player, MARK_TICKS);
			}
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.ranger.tracking"));
	}
}
