package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The planet missions told as scenes (Z Fighter beat sheet P1 to P6, with Andy's answers of 2026-12-09), over
 * {@link ZFighterSpaceMissions}: the free-or-conquer rules, counts and prizes stay there.
 * <ul>
 * <li><b>The camp</b> (needs Jaymo's Kingdoms and MCA): the first time someone lands on Rustfall, Glacia or Cinder with its
 * mission open, a small camp of its natives is raised near them by code: huts round a fire, and three posts round it, each
 * the planet's own work (a mine mouth, a frozen harbour, a furnace line) with two natives working at it. Its people are MCA
 * villagers and stay for good. Without Kingdoms there is no camp, and the mission runs as before.</li>
 * <li><b>P1, who asks</b>: one native steps up as you land (the miner with a chain mark, the ice hunter, the forge girl) and
 * asks in a private word; saying yes begins the mission. On the Rogue's path a coward comes instead and offers to show you
 * the champions for a place at your side. The star map's Begin still works.</li>
 * <li><b>P2, the captains</b>: freeing, each of the three captains stands at his post over the workers. The one who asked
 * leads you there; a look shows you the captain from cover, and he only comes at you once you step out (within
 * {@link #STEP_OUT}) or strike him. Beaten (down or dead), his workers stop and watch you, then follow you to the next post:
 * miners and forge hands throw rocks at the next captain, an ice hunter lays a trap once.</li>
 * <li><b>P3, the boss</b>: his arrival is the planet's own (the Iron-Master carried in on a platform by four overseers, who
 * set him down and stand back; the Frost Warlord walking a sea he freezes as he comes, the ice melting back after a day; the
 * Forge-Lord stepping out of a lava fall that stays), then two lines on what he thinks the world is for.</li>
 * <li><b>P4, the champions</b> come one at a time from the camp, bow, and fight with honour: they back off while you are
 * down. Beaten when they go down; strike one who is down and the watching natives go silent, it counts as hurting someone,
 * and the world remembers. The last is old, and their child watches.</li>
 * <li><b>P5, the flag</b>: planting it is a held use ({@link #FLAG_TICKS}) that a blow breaks off; the cloth unrolls in a
 * shot. On later visits, one in {@link #VISIT_EVENT}: the flag lies cut down and your people put it back, or a few natives
 * rise and must be put down.</li>
 * <li><b>P6, after</b>: freed, a feast where you landed, and the one who asked becomes the world's speaker, who greets every
 * later visit with pod fuel and food; conquered, the coward is left as overseer and hands you a stack of the world's ore each
 * visit, the camp's children hide from you, and if the old champion was spared, their child brings you water once.</li>
 * </ul>
 */
public final class ZFighterPlanetBeats {
	// ---- tuning ----
	/** How far from the landing the camp is raised (blocks), and how far its posts stand from its fire. */
	static final double CAMP_MIN = 26.0, CAMP_MAX = 38.0, POST_OUT = 22.0;
	/** A post's captain stands while you are this near it; the look from cover comes this near; he comes at you this near. */
	static final double POST_NEAR = 64.0, POST_SEEN = 40.0, STEP_OUT = 14.0;
	/** The one who asked keeps this far behind you on the way (blocks), and is called up within this. */
	static final double FOLLOW = 5.0, ASKER_NEAR = 12.0;
	/** Freed workers throw a rock this often (ticks), for this much, staggering this long; an ice trap roots this long. */
	static final int ROCK_EVERY = 60, STAGGER_TICKS = 10, TRAP_TICKS = 40;
	static final float ROCK_DAMAGE = 1.0F;
	/** The flag's held use (ticks), and the wait between each width of cloth unrolling. */
	static final int FLAG_TICKS = 100, UNROLL_GAP = 12;
	/** Striking a champion who is down weighs this on your life (the Keeper's blessing hears it as harm done). */
	static final float CRUEL_KARMA = -2.0F;
	/** The crowd stands about this far off, and cheers this often (ticks). */
	static final double CROWD = 13.0;
	static final int CHEER_EVERY = 80;
	/** A champion bows this long before he fights; a beaten foe walks off after this long. */
	static final int BOW_TICKS = 30, WALK_OFF = 400;
	/** One later visit in this many to a conquered world brings the cut flag or the rising. */
	static final int VISIT_EVENT = 3;
	/** The Frost Warlord's ice melts back after this long (ticks). */
	static final long MELT_AFTER = 24000L;
	/** The ore a conquered world's overseer hands over each visit. */
	static final int ORE_STACK = 64;
	/** The fuel and food a freed world's speaker hands over each visit. */
	static final int FUEL = ZFighterPatrol.FUEL_GIFT, BREAD = 4, MEAT = 2;
	/** The boss's arrival: how long the carry, the walk and the lava fall take (ticks), and his words after. */
	static final int CARRY_TICKS = 110, WALK_TICKS = 160, FALL_TICKS = 50, WORDS_GAP = 45;
	/** The children of a conquered camp keep this far from you. */
	static final double HIDE = 16.0;

	public static final String NATIVE_TAG = "jaymospowers_planet_native";
	static final String CHILD_TAG = "jaymospowers_planet_child";
	static final String OVERSEER_TAG = "jaymospowers_planet_overseer";
	static final String POST_TAG = "jaymospowers_planet_post_";
	static final String COUNTED_TAG = "jaymospowers_planet_counted";
	static final String CHAMPION_TAG = "jaymospowers_planet_champion";
	static final String BOWED_TAG = "jaymospowers_planet_bowed";
	static final String OLD_TAG = "jaymospowers_planet_old";
	static final String REBEL_TAG = "jaymospowers_planet_rebel";
	static final String STAGED_TAG = "jaymospowers_planet_staged";

	/** Every planet's camp, by the planet's key (kept on the overworld). */
	public static final AttachmentType<CompoundTag> CAMPS = AttachmentRegistry.create(JaymosPowers.id("zfighter_planet_camps"),
		builder -> builder.persistent(CompoundTag.CODEC));
	/** What each fighter has been through on each planet, by the planet's key. */
	public static final AttachmentType<CompoundTag> NOTES = AttachmentRegistry.create(JaymosPowers.id("zfighter_planet_notes"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

	/** A boss being brought in: who, for whom, how, and when it started. */
	private record Staging(ZFighterRogue boss, ServerPlayer player, int planet, long start, List<Entity> parts, Vec3 from, Vec3 to) {
	}

	private static final List<Staging> STAGINGS = new ArrayList<>();
	/** When each held flag's use began (the ground it's planted on). */
	private static final Map<UUID, BlockPos> PLANTING = new HashMap<>();
	/** Beaten foes walking off, and when they go. */
	private static final Map<Entity, Long> WALKING_OFF = new HashMap<>();
	/** When a fighter's crowd last cheered, and a post's freed hands last threw. */
	private static final Map<UUID, Long> CHEERED = new HashMap<>();
	private static final Map<UUID, Long> THROWN = new HashMap<>();
	/**
	 * Players whose landing found the camp's land not made yet (the landing holds only the chunks round it): the planet,
	 * and the game time to stop trying by. The camp is tried again each second till then.
	 */
	private static final Map<UUID, long[]> CAMP_DUE = new HashMap<>();

	private ZFighterPlanetBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterPlanetBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STAGINGS.clear();
			PLANTING.clear();
			WALKING_OFF.clear();
			CHEERED.clear();
			THROWN.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> hurt(entity, source, damageTaken));
	}

	// ---------------------------------------------------------------- records

	private static String key(int planet) {
		return ZFighterSpaceMissions.key(planet);
	}

	private static CompoundTag camps(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(CAMPS, new CompoundTag());
	}

	private static @Nullable CompoundTag camp(MinecraftServer server, int planet) {
		return camps(server).getCompound(key(planet)).orElse(null);
	}

	private static void saveCamp(MinecraftServer server, int planet, CompoundTag camp) {
		CompoundTag all = camps(server).copy();
		all.put(key(planet), camp);
		server.overworld().setAttached(CAMPS, all);
	}

	private static CompoundTag notes(ServerPlayer player, int planet) {
		CompoundTag all = player.getAttachedOrElse(NOTES, new CompoundTag());
		return all.getCompound(key(planet)).map(CompoundTag::copy).orElseGet(CompoundTag::new);
	}

	private static void saveNotes(ServerPlayer player, int planet, CompoundTag notes) {
		CompoundTag all = player.getAttachedOrElse(NOTES, new CompoundTag()).copy();
		all.put(key(planet), notes);
		player.setAttached(NOTES, all);
	}

	private static @Nullable UUID uuid(String s) {
		try {
			return s.isEmpty() ? null : UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static @Nullable LivingEntity living(ServerLevel level, @Nullable UUID id) {
		return id != null && level.getEntity(id) instanceof LivingEntity e && e.isAlive() ? e : null;
	}

	private static @Nullable LivingEntity person(ServerLevel level, CompoundTag camp, String role) {
		return living(level, uuid(camp.getStringOr(role, "")));
	}

	private static List<LivingEntity> people(ServerLevel level, CompoundTag camp, String list) {
		List<LivingEntity> out = new ArrayList<>();
		for (Tag t : camp.getListOrEmpty(list)) {
			t.asString().ifPresent(s -> {
				LivingEntity e = living(level, uuid(s));
				if (e != null) {
					out.add(e);
				}
			});
		}
		return out;
	}

	private static BlockPos post(CompoundTag camp, int i) {
		return BlockPos.of(camp.getLongOr("post" + i, camp.getLongOr("c", 0L)));
	}

	/** (GP3) Whether planet {@code planet} has its natives' camp (someone there to ask). */
	static boolean hasCamp(MinecraftServer server, int planet) {
		return camp(server, planet) != null;
	}

	/** (Y3) Post {@code i} of planet {@code planet}'s camp, or null if it has none built. */
	static @Nullable BlockPos postOf(MinecraftServer server, int planet, int i) {
		CompoundTag camp = camp(server, planet);
		return camp == null || !camp.getBooleanOr("built", false) ? null : post(camp, i);
	}

	/** (Y3) The middle of planet {@code planet}'s camp (its fire), or null if it has none built. */
	static @Nullable BlockPos centreOf(MinecraftServer server, int planet) {
		CompoundTag camp = camp(server, planet);
		return camp == null || !camp.getBooleanOr("built", false) ? null : BlockPos.of(camp.getLongOr("c", 0L));
	}

	/** (Y3) {@code who} works at post {@code i} of planet {@code planet}'s camp from now on (one of its hands, and its folk). */
	static void hand(MinecraftServer server, int planet, int i, LivingEntity who) {
		CompoundTag camp = camp(server, planet);
		if (camp == null) {
			return;
		}
		ListTag hands = camp.getListOrEmpty("hands" + i).copy();
		hands.add(StringTag.valueOf(who.getUUID().toString()));
		camp.put("hands" + i, hands);
		addTo(camp, "folk", who);
		saveCamp(server, planet, camp);
	}

	/** Whether {@code player} is on a planet whose camp stands (the scenes are told there). */
	static boolean camped(ServerPlayer player, int planet) {
		CompoundTag camp = camp(player.level().getServer(), planet);
		return camp != null && camp.getBooleanOr("built", false);
	}

	// ---------------------------------------------------------------- P1: landing, and who asks

	/** (From {@link ZFighterSpaceMissions#arrived}) {@code player} has just landed on planet {@code planet}. */
	static void arrived(ServerPlayer player, int planet) {
		ServerLevel level = player.level();
		CompoundTag notes = notes(player, planet);
		notes.putLong("landing", player.blockPosition().asLong());
		saveNotes(player, planet, notes);
		ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
		if (data.settled(planet)) {
			if (camped(player, planet)) {
				visit(player, planet, data.freedPlanet(planet));
			}
			return;
		}
		if (!campAndMeet(player, planet)) {
			CAMP_DUE.put(player.getUUID(), new long[] {planet, level.getServer().overworld().getGameTime() + CAMP_DUE_TICKS});
		}
	}

	/** How long after a landing the camp is still tried, while its land is being made. */
	private static final long CAMP_DUE_TICKS = 1200L;

	/**
	 * The camp on {@code planet} (built now if it isn't yet) and its asker meeting {@code player}. False only when the camp
	 * couldn't be built because its land isn't made yet; true when it met, or when there's nothing to do (a mission under
	 * way, natives turned off, the planet settled).
	 */
	private static boolean campAndMeet(ServerPlayer player, int planet) {
		ServerLevel level = player.level();
		ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
		if (data.settled(planet) || ZFighterSpaceMissions.mode(data.of(planet)) != 0 || !ZFighterNpcs.villagers()) {
			return true;
		}
		CompoundTag camp = camp(level.getServer(), planet);
		if (camp == null || !camp.getBooleanOr("built", false)) {
			camp = build(level, planet, player);
			if (camp == null) {
				return false;
			}
		}
		meet(player, planet, camp);
		return true;
	}

	/** The native who asks (or, on the Rogue's path, the coward) steps up and puts it to {@code player}. */
	private static void meet(ServerPlayer player, int planet, CompoundTag camp) {
		ServerLevel level = player.level();
		boolean conquer = ZFighterKingdoms.rogue(player);
		String role = conquer ? "coward" : "asker";
		LivingEntity who = person(level, camp, role);
		if (who == null) {
			Vec3 at = ground(level, player.position().add(player.getLookAngle().horizontal().normalize().scale(6.0)));
			// (the forge girl is a girl; the miner, the ice hunter and the coward may be anyone)
			boolean female = !conquer && "cinder".equals(key(planet)) || player.getRandom().nextBoolean();
			who = spawnNative(level, at, player.getYRot() + 180.0F, female, false, false, BlockPos.of(camp.getLongOr("c", 0L)));
			if (who == null) {
				return;
			}
			camp.putString(role, who.getUUID().toString());
			addTo(camp, "folk", who);
			saveCamp(level.getServer(), planet, camp);
		}
		LivingEntity native_ = who;
		walkTo(native_, player.position(), 0.7);
		String base = "planet.jaymospowers." + key(planet) + (conquer ? ".coward" : ".asker");
		for (int i = 0; i < 3; i++) {
			int line = i;
			ZFighterSagaBeats.later(30 + i * 50, () -> {
				if (!player.isRemoved() && native_.isAlive()) {
					face(native_, player.position());
					ZFighterTales.tell(player, native_, Component.translatable(base + "." + line));
				}
			});
		}
		ZFighterSagaBeats.later(30 + 3 * 50, () -> {
			if (player.isRemoved() || !native_.isAlive() || ZFighterSpaceMissions.mode(ZFighterSpaceMissions.of(player).of(planet)) != 0) {
				return;
			}
			ZFighterNpcs.ask(player, native_, Component.translatable(base + ".ask"), List.of(
				ZFighterNpcs.Option.of(base + ".yes", true, () -> ZFighterSpaceMissions.begin(player)),
				ZFighterNpcs.Option.of(base + ".no", true, () -> ZFighterTales.tell(player, native_, Component.translatable(base + ".later")))));
		});
	}

	/** (From {@link ZFighterSpaceMissions#begin}) the mission on {@code planet} has begun for {@code player}. */
	static void begun(ServerPlayer player, int planet, int mode) {
		CompoundTag notes = notes(player, planet);
		notes.putInt("posts", 0);
		notes.putInt("seen", 0);
		notes.putInt("trap", 0);
		notes.remove("old");
		saveNotes(player, planet, notes);
		CompoundTag camp = camp(player.level().getServer(), planet);
		if (camp == null) {
			return;
		}
		LivingEntity who = person(player.level(), camp, mode == ZFighterSpaceMissions.FREE ? "asker" : "coward");
		if (who != null) {
			ZFighterTales.tell(player, who, Component.translatable("planet.jaymospowers." + key(planet) + (mode == ZFighterSpaceMissions.FREE
				? ".asker.lead" : ".coward.lead")));
		}
	}

	// ---------------------------------------------------------------- the camp

	/** The camp raised for planet {@code planet} near {@code player}, its people put in it; null if there's no ground for it. */
	private static @Nullable CompoundTag build(ServerLevel level, int planet, ServerPlayer player) {
		RandomSource random = level.getRandom();
		BlockPos centre = null;
		for (int tries = 0; tries < 10 && centre == null; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0, distance = CAMP_MIN + random.nextDouble() * (CAMP_MAX - CAMP_MIN);
			int x = Mth.floor(player.getX() + Math.cos(angle) * distance), z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
			// the whole camp's land must be made: the posts stand POST_OUT out and their work and hands reach 3 past that
			if (!Loaded.made(level, x - 27, z - 27, x + 27, z + 27)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
			if (level.getBlockState(top.below()).getFluidState().isEmpty() && !level.dimensionType().hasCeiling()) {
				centre = top;
			}
		}
		if (centre == null) {
			return null;
		}
		String k = key(planet);
		CompoundTag camp = new CompoundTag();
		camp.putLong("c", centre.asLong());
		// the fire, and two huts either side of it
		level.setBlock(centre, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
		hut(level, centre.offset(-7, 0, -2), k);
		hut(level, centre.offset(3, 0, -2), k);
		double turn = random.nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < ZFighterSpaceMissions.CAPTAINS; i++) {
			double angle = turn + Math.PI * 2.0 * i / ZFighterSpaceMissions.CAPTAINS;
			int x = Mth.floor(centre.getX() + Math.cos(angle) * POST_OUT), z = Mth.floor(centre.getZ() + Math.sin(angle) * POST_OUT);
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
			work(level, at, k);
			camp.putLong("post" + i, at.asLong());
			ListTag hands = new ListTag();
			for (int w = 0; w < 2; w++) {
				LivingEntity hand = spawnNative(level, Vec3.atBottomCenterOf(at.offset(w * 2 - 1, 0, 2)), random.nextFloat() * 360.0F,
					"cinder".equals(k) ? w == 0 : random.nextBoolean(), false, false, at);
				if (hand != null) {
					hands.add(StringTag.valueOf(hand.getUUID().toString()));
					addTo(camp, "folk", hand);
				}
			}
			camp.put("hands" + i, hands);
		}
		for (int i = 0; i < 2; i++) {
			LivingEntity folk = spawnNative(level, Vec3.atBottomCenterOf(centre.offset(i * 3 - 2, 0, 3)), random.nextFloat() * 360.0F, i == 0, false, i == 1, centre);
			if (folk != null) {
				addTo(camp, "folk", folk);
			}
		}
		LivingEntity child = spawnNative(level, Vec3.atBottomCenterOf(centre.offset(1, 0, 4)), random.nextFloat() * 360.0F, random.nextBoolean(), true, false, centre);
		if (child != null) {
			child.addTag(CHILD_TAG);
			camp.putString("child", child.getUUID().toString());
		}
		camp.putBoolean("built", true);
		saveCamp(level.getServer(), planet, camp);
		return camp;
	}

	private static void addTo(CompoundTag camp, String list, LivingEntity who) {
		ListTag l = camp.getListOrEmpty(list).copy();
		l.add(StringTag.valueOf(who.getUUID().toString()));
		camp.put(list, l);
	}

	/** A native: an MCA villager of the planet (Kingdoms' shrine-keeper maker), tagged {@link #NATIVE_TAG}; null without Kingdoms. */
	private static @Nullable LivingEntity spawnNative(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child, boolean old, BlockPos home) {
		LivingEntity made = KingdomsCompat.call("OrbHunt", "keeper", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class,
			boolean.class, boolean.class, BlockPos.class, String.class}, null, level, at, yaw, female, child, old, home, NATIVE_TAG) instanceof LivingEntity e ? e : null;
		return made;
	}

	/** A hut of the planet's stone or wood: five by five, a door on the fire's side, a lamp inside. */
	private static void hut(ServerLevel level, BlockPos corner, String planet) {
		BlockState wall = switch (planet) {
			case "glacia" -> Blocks.SPRUCE_PLANKS.defaultBlockState();
			case "cinder" -> Blocks.BLACKSTONE.defaultBlockState();
			default -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		};
		BlockState roof = switch (planet) {
			case "glacia" -> Blocks.SPRUCE_SLAB.defaultBlockState();
			case "cinder" -> Blocks.BLACKSTONE_SLAB.defaultBlockState();
			default -> Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState();
		};
		BlockPos base = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, corner);
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				boolean edge = x == 0 || x == 4 || z == 0 || z == 4;
				level.setBlock(base.offset(x, -1, z), wall, Block.UPDATE_ALL);
				for (int y = 0; y < 3; y++) {
					boolean door = z == 4 && x == 2 && y < 2;
					level.setBlock(base.offset(x, y, z), edge && !door ? wall : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
				level.setBlock(base.offset(x, 3, z), roof, Block.UPDATE_ALL);
			}
		}
		level.setBlock(base.offset(2, 2, 2), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true), Block.UPDATE_ALL);
	}

	/** A post's work, the planet's own: a mine mouth (Rustfall), a frozen harbour (Glacia), a furnace line (Cinder). */
	private static void work(ServerLevel level, BlockPos at, String planet) {
		switch (planet) {
			case "glacia" -> {
				for (int x = -2; x <= 2; x++) {
					for (int z = -2; z <= 3; z++) {
						level.setBlock(at.offset(x, -1, z), (z < 0 ? Blocks.SPRUCE_PLANKS : Blocks.PACKED_ICE).defaultBlockState(), Block.UPDATE_ALL);
					}
				}
				for (int z = -2; z < 0; z++) {
					level.setBlock(at.offset(-2, 0, z), Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_ALL);
					level.setBlock(at.offset(2, 0, z), Blocks.SPRUCE_FENCE.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			case "cinder" -> {
				for (int x = -2; x <= 2; x++) {
					level.setBlock(at.offset(x, 0, -2), Blocks.BLAST_FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true), Block.UPDATE_ALL);
					level.setBlock(at.offset(x, -1, -1), Blocks.MAGMA_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			default -> {
				for (int y = 0; y < 3; y++) {
					level.setBlock(at.offset(-2, y, -2), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
					level.setBlock(at.offset(2, y, -2), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				}
				for (int x = -2; x <= 2; x++) {
					level.setBlock(at.offset(x, 3, -2), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
				}
				for (int z = -2; z <= 2; z++) {
					level.setBlock(at.offset(0, 0, z), Blocks.RAIL.defaultBlockState(), Block.UPDATE_ALL);
				}
				level.setBlock(at.offset(-1, 0, 1), Blocks.RAW_IRON_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	// ---------------------------------------------------------------- watching

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		tickStagings(now);
		tickWalkingOff(now);
		if (now % 5 != 0) {
			return;
		}
		if (now % 100 == 0) {
			melt(server, now);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			int planet = ZFighterSpaceMissions.planetOf(player.level());
			long[] due = CAMP_DUE.get(player.getUUID());
			if (due != null && now % 20 == 0) {
				// the camp's land wasn't made at the landing: tried again till it is, while the player stays on that planet
				if (planet != due[0] || now > due[1] || !player.isAlive() || campAndMeet(player, planet)) {
					CAMP_DUE.remove(player.getUUID());
				}
			}
			if (planet < 0 || !player.isAlive() || !camped(player, planet)) {
				continue;
			}
			CompoundTag camp = camp(server, planet);
			ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
			int value = data.of(planet);
			int mode = ZFighterSpaceMissions.mode(value);
			if (mode == ZFighterSpaceMissions.FREE && ZFighterSpaceMissions.phase(value) == 0) {
				posts(player, planet, camp, now);
			} else if (mode == ZFighterSpaceMissions.CONQUER) {
				crowd(player, planet, camp, now);
				champions(player, planet, now);
			}
			if (mode != 0) {
				follow(player, camp, mode);
				beatenDown(player, planet);
				orphans(player);
			}
			if (data.conqueredPlanet(planet)) {
				hide(player, camp);
			}
		}
	}

	/** The one who asked (or the coward) walks with {@code player} while the mission is on. */
	private static void follow(ServerPlayer player, CompoundTag camp, int mode) {
		LivingEntity who = person(player.level(), camp, mode == ZFighterSpaceMissions.FREE ? "asker" : "coward");
		if (who != null && who.distanceToSqr(player) > FOLLOW * FOLLOW * 4 && who.distanceToSqr(player) < 64 * 64) {
			walkTo(who, player.position(), 0.8);
		}
	}

	/** A boss left half brought in (the server restarted mid-arrival) is let go. */
	private static void orphans(ServerPlayer player) {
		for (ZFighterRogue boss : player.level().getEntitiesOfClass(ZFighterRogue.class, player.getBoundingBox().inflate(ZFighterSpaceMissions.FOE_NEAR),
			e -> e.entityTags().contains(STAGED_TAG))) {
			boolean staged = false;
			for (Staging s : STAGINGS) {
				staged |= s.boss() == boss;
			}
			if (!staged && boss.isNoAi()) {
				release(boss);
				boss.setTarget(player);
			}
		}
	}

	/** A captain or champion that has gone down is beaten: counted once, then left to walk off. */
	private static void beatenDown(ServerPlayer player, int planet) {
		for (ZFighterRogue foe : player.level().getEntitiesOfClass(ZFighterRogue.class, player.getBoundingBox().inflate(ZFighterSpaceMissions.FOE_NEAR),
			e -> e.entityTags().contains(ZFighterSpaceMissions.FOE_TAG) && !e.entityTags().contains(ZFighterSpaceMissions.BOSS_TAG)
				&& !e.entityTags().contains(COUNTED_TAG) && Downed.isDowned(e))) {
			ZFighterSpaceMissions.beaten(player.level(), foe, null);
		}
	}

	/** (From {@link ZFighterSpaceMissions}) a captain or champion was beaten and counted. */
	static void counted(ServerLevel level, ZFighterRogue foe, ServerPlayer killer, int planet) {
		foe.addTag(COUNTED_TAG);
		foe.addTag(ZFighterCrown.CALM_TAG);
		foe.setTarget(null);
		WALKING_OFF.put(foe, level.getGameTime() + WALK_OFF);
		CompoundTag camp = camp(level.getServer(), planet);
		if (camp == null) {
			return;
		}
		for (int i = 0; i < ZFighterSpaceMissions.CAPTAINS; i++) {
			if (!foe.entityTags().contains(POST_TAG + i)) {
				continue;
			}
			CompoundTag notes = notes(killer, planet);
			notes.putInt("posts", notes.getIntOr("posts", 0) | 1 << i);
			saveNotes(killer, planet, notes);
			// (P2) his hands stop, turn and watch, and say so
			List<LivingEntity> hands = people(level, camp, "hands" + i);
			for (LivingEntity hand : hands) {
				face(hand, killer.position());
				addTo(camp, "joined", hand);
			}
			saveCamp(level.getServer(), planet, camp);
			if (!hands.isEmpty()) {
				LivingEntity first = hands.get(0);
				ZFighterSagaBeats.later(30, () -> ZFighterTales.tell(killer, first, Component.translatable("planet.jaymospowers." + key(planet) + ".freed")));
			}
			// (Y3) the miner who got an escapee out, chained at this post, knows them
			ZFighterRustfallStart.freed(level, killer, planet, i);
		}
	}

	private static void tickWalkingOff(long now) {
		Iterator<Map.Entry<Entity, Long>> it = WALKING_OFF.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Entity, Long> e = it.next();
			Entity foe = e.getKey();
			if (foe.isRemoved()) {
				it.remove();
			} else if (now >= e.getValue() && !Downed.isDowned(foe)) {
				foe.discard();
				it.remove();
			} else if (!Downed.isDowned(foe) && foe instanceof Mob mob && mob.getNavigation().isDone()) {
				Vec3 away = foe.position().add(foe.getLookAngle().horizontal().normalize().scale(-30.0));
				mob.getNavigation().moveTo(away.x, away.y, away.z, 0.8);
			}
		}
	}

	// ---------------------------------------------------------------- P2: the captains at their posts

	private static void posts(ServerPlayer player, int planet, CompoundTag camp, long now) {
		ServerLevel level = player.level();
		CompoundTag notes = notes(player, planet);
		int freed = notes.getIntOr("posts", 0), seen = notes.getIntOr("seen", 0);
		for (int i = 0; i < ZFighterSpaceMissions.CAPTAINS; i++) {
			BlockPos at = post(camp, i);
			boolean done = (freed & 1 << i) != 0;
			// the hands work while their captain stands
			if (!done && now % 40 == 0) {
				for (LivingEntity hand : people(level, camp, "hands" + i)) {
					hand.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				}
			}
			if (done || player.blockPosition().distSqr(at) > POST_NEAR * POST_NEAR) {
				continue;
			}
			ZFighterRogue captain = captainAt(level, player, i);
			if (captain == null) {
				captain = ZFighterSpaceMissions.make(player, planet, ZFighterSpaceMissions.FREE, false, at.offset(0, 0, 1));
				if (captain == null) {
					continue;
				}
				captain.addTag(POST_TAG + i);
				captain.setTarget(null);
			}
			// the look from cover, once a post
			if ((seen & 1 << i) == 0 && player.distanceToSqr(captain) < POST_SEEN * POST_SEEN) {
				seen |= 1 << i;
				notes.putInt("seen", seen);
				saveNotes(player, planet, notes);
				ZFighterScenes.look(player, captain.getEyePosition(), 60);
				LivingEntity asker = person(level, camp, "asker");
				if (asker != null && asker.distanceToSqr(player) < ASKER_NEAR * ASKER_NEAR) {
					ZFighterTales.tell(player, asker, Component.translatable("planet.jaymospowers." + key(planet) + ".there." + i));
				}
			}
			// he comes at you once you step out, or strike him
			if (captain.getTarget() == null && (player.distanceToSqr(captain) < STEP_OUT * STEP_OUT || captain.getLastHurtByMob() == player)) {
				captain.addTag(BOWED_TAG);
				captain.setTarget(player);
			}
			if (captain.getTarget() == player) {
				joinIn(player, planet, camp, captain, now);
			}
		}
	}

	private static @Nullable ZFighterRogue captainAt(ServerLevel level, ServerPlayer player, int post) {
		String owner = ZFighterSpaceMissions.FOE_TAG + "_" + player.getUUID();
		for (ZFighterRogue e : level.getEntitiesOfClass(ZFighterRogue.class, player.getBoundingBox().inflate(POST_NEAR * 1.5),
			r -> r.isAlive() && r.entityTags().contains(POST_TAG + post) && r.entityTags().contains(owner) && !r.entityTags().contains(COUNTED_TAG))) {
			return e;
		}
		return null;
	}

	/** (P2's twist) the hands already freed follow you and help: rocks from miners and forge hands, one ice trap from the hunters. */
	private static void joinIn(ServerPlayer player, int planet, CompoundTag camp, ZFighterRogue captain, long now) {
		ServerLevel level = player.level();
		List<LivingEntity> joined = people(level, camp, "joined");
		if (joined.isEmpty()) {
			return;
		}
		for (LivingEntity hand : joined) {
			if (hand.distanceToSqr(captain) > 10.0 * 10.0) {
				walkTo(hand, captain.position().add(hand.position().subtract(captain.position()).normalize().scale(8.0)), 0.7);
			}
		}
		String k = key(planet);
		if ("glacia".equals(k)) {
			CompoundTag notes = notes(player, planet);
			int trapped = notes.getIntOr("trap", 0);
			int post = postOf(captain);
			if (post >= 0 && (trapped & 1 << post) == 0 && joined.get(0).distanceToSqr(captain) < 12.0 * 12.0) {
				notes.putInt("trap", trapped | 1 << post);
				saveNotes(player, planet, notes);
				captain.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, TRAP_TICKS, 10, false, false));
				for (int i = 0; i < 16; i++) {
					double a = Math.PI * 2.0 * i / 16.0;
					level.sendParticles(ParticleTypes.SNOWFLAKE, captain.getX() + Math.cos(a) * 0.8, captain.getY() + 0.1, captain.getZ() + Math.sin(a) * 0.8, 2, 0.0, 0.1, 0.0, 0.01);
				}
				level.setBlock(captain.blockPosition(), Blocks.SNOW.defaultBlockState(), Block.UPDATE_ALL);
				level.playSound(null, captain.getX(), captain.getY(), captain.getZ(), SoundEvents.GLASS_BREAK, SoundSource.NEUTRAL, 1.0F, 0.6F);
				ZFighterTales.tell(player, joined.get(0), Component.translatable("planet.jaymospowers.glacia.trap"));
			}
			return;
		}
		Long last = THROWN.get(captain.getUUID());
		if (last != null && now - last < ROCK_EVERY) {
			return;
		}
		THROWN.put(captain.getUUID(), now);
		BlockParticleOption rock = new BlockParticleOption(ParticleTypes.BLOCK, ("cinder".equals(k) ? Blocks.BLACKSTONE : Blocks.COBBLED_DEEPSLATE).defaultBlockState());
		for (LivingEntity hand : joined) {
			if (hand.distanceToSqr(captain) > 14.0 * 14.0 || hand instanceof Mob mob && !mob.hasLineOfSight(captain)) {
				continue;
			}
			hand.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Vec3 from = hand.getEyePosition(), to = captain.getEyePosition();
			for (int s = 0; s <= 10; s++) {
				double t = s / 10.0;
				Vec3 p = from.lerp(to, t).add(0.0, Math.sin(t * Math.PI) * 1.2, 0.0);
				level.sendParticles(rock, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
			captain.hurtServer(level, level.damageSources().mobAttack(hand), ROCK_DAMAGE);
			captain.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STAGGER_TICKS, 3, false, false));
		}
	}

	private static int postOf(Entity foe) {
		for (int i = 0; i < ZFighterSpaceMissions.CAPTAINS; i++) {
			if (foe.entityTags().contains(POST_TAG + i)) {
				return i;
			}
		}
		return -1;
	}

	// ---------------------------------------------------------------- holding off (ZFighterRogue#setTarget)

	/**
	 * Whether {@code foe} holds off {@code target} now: a captain at his post before you step out, a champion before his
	 * bow or while you are down (P4), a beaten one, or a boss still being brought in.
	 */
	public static boolean holds(ZFighterRogue foe, @Nullable LivingEntity target) {
		if (target == null || !foe.entityTags().contains(ZFighterSpaceMissions.FOE_TAG) && !foe.entityTags().contains(REBEL_TAG)) {
			return false;
		}
		if (foe.entityTags().contains(COUNTED_TAG) || foe.entityTags().contains(STAGED_TAG)) {
			return true;
		}
		if (postOf(foe) >= 0 && !foe.entityTags().contains(BOWED_TAG)) {
			return true;
		}
		return foe.entityTags().contains(CHAMPION_TAG) && (!foe.entityTags().contains(BOWED_TAG) || Downed.isDowned(target));
	}

	// ---------------------------------------------------------------- P4: the champions and the crowd

	/** (From {@link ZFighterSpaceMissions}) a champion of planet {@code planet} has come for {@code player}: honour, the old one, from the camp. */
	static void champion(ServerPlayer player, int planet, ZFighterRogue champion) {
		CompoundTag camp = camp(player.level().getServer(), planet);
		if (camp == null) {
			return;
		}
		champion.addTag(CHAMPION_TAG);
		champion.setTarget(null);
		BlockPos centre = BlockPos.of(camp.getLongOr("c", 0L));
		if (centre.distSqr(player.blockPosition()) < ZFighterSpaceMissions.FOE_NEAR * ZFighterSpaceMissions.FOE_NEAR) {
			Vec3 from = ground(player.level(), Vec3.atBottomCenterOf(centre).add(2.0, 0.0, 2.0));
			champion.teleportTo(from.x, from.y, from.z);
		}
		int value = ZFighterSpaceMissions.of(player).of(planet);
		if (ZFighterSpaceMissions.count(value) >= ZFighterSpaceMissions.CAPTAINS - 1) {
			// the last is old, and their child watches
			champion.addTag(OLD_TAG);
			champion.setCustomName(Component.translatable("entity.jaymospowers.space_foe." + key(planet) + ".old_champion"));
			CompoundTag notes = notes(player, planet);
			notes.putString("old", champion.getUUID().toString());
			saveNotes(player, planet, notes);
			LivingEntity child = person(player.level(), camp, "child");
			if (child != null) {
				walkTo(child, player.position().add(player.position().subtract(champion.position()).normalize().scale(-CROWD + 3.0)), 0.6);
			}
		}
		walkTo(champion, player.position(), 0.9);
	}

	private static void champions(ServerPlayer player, int planet, long now) {
		for (ZFighterRogue champion : player.level().getEntitiesOfClass(ZFighterRogue.class, player.getBoundingBox().inflate(ZFighterSpaceMissions.FOE_NEAR),
			e -> e.isAlive() && e.entityTags().contains(CHAMPION_TAG) && !e.entityTags().contains(COUNTED_TAG) && !Downed.isDowned(e))) {
			if (!champion.entityTags().contains(BOWED_TAG)) {
				// he walks up, faces you and bows, then fights
				double d = champion.distanceToSqr(player);
				if (d > 7.0 * 7.0) {
					walkTo(champion, player.position(), 0.9);
				} else if (!champion.isShiftKeyDown()) {
					champion.getNavigation().stop();
					face(champion, player.position());
					champion.setShiftKeyDown(true);
					ZFighterRogue bowing = champion;
					ZFighterSagaBeats.later(BOW_TICKS, () -> {
						bowing.setShiftKeyDown(false);
						bowing.addTag(BOWED_TAG);
						bowing.setTarget(player);
					});
				}
				continue;
			}
			if (Downed.isDowned(player)) {
				// (P4) he won't strike you while you're down: he steps back and waits
				if (champion.getTarget() != null) {
					champion.setTarget(null);
				}
				if (champion.distanceToSqr(player) < 5.0 * 5.0) {
					Vec3 back = champion.position().add(champion.position().subtract(player.position()).normalize().scale(5.0));
					walkTo(champion, back, 0.7);
				}
				face(champion, player.position());
			} else if (champion.getTarget() == null) {
				champion.setTarget(player);
			}
		}
	}

	/** The camp's grown folk stand round a conquering fighter's fights and watch; they cheer, unless he struck one who was down. */
	private static void crowd(ServerPlayer player, int planet, CompoundTag camp, long now) {
		ServerLevel level = player.level();
		if (now % 20 != 0) {
			return;
		}
		boolean cruel = notes(player, planet).getBooleanOr("cruel", false);
		List<LivingEntity> folk = people(level, camp, "folk");
		String coward = camp.getStringOr("coward", "");
		int i = 0;
		for (LivingEntity f : folk) {
			if (f.getUUID().toString().equals(coward) || f.entityTags().contains(CHILD_TAG)) {
				continue;
			}
			double a = Math.PI * 2.0 * i++ / Math.max(1, folk.size());
			Vec3 spot = player.position().add(Math.cos(a) * CROWD, 0.0, Math.sin(a) * CROWD);
			if (f.distanceToSqr(spot) > 4.0 * 4.0) {
				walkTo(f, spot, 0.6);
			}
			face(f, player.position());
		}
		Long last = CHEERED.get(player.getUUID());
		if (!cruel && (last == null || now - last >= CHEER_EVERY) && !folk.isEmpty()) {
			CHEERED.put(player.getUUID(), now);
			LivingEntity cheering = folk.get(level.getRandom().nextInt(folk.size()));
			level.playSound(null, cheering.getX(), cheering.getY(), cheering.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.0F);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, cheering.getX(), cheering.getEyeY() + 0.4, cheering.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
		}
	}

	/** Every blow that lands: a held flag dropped by a hit, a champion struck while down, a downed old champion finished. */
	private static void hurt(LivingEntity entity, DamageSource source, float taken) {
		if (taken <= 0.0F || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		if (entity instanceof ServerPlayer player && player.isUsingItem() && player.getUseItem().is(ZFighterSpaceMissions.FLAG)) {
			// (P5) a blow breaks the planting off: start again
			player.stopUsingItem();
			PLANTING.remove(player.getUUID());
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
			return;
		}
		if (entity instanceof ZFighterRogue champion && champion.entityTags().contains(CHAMPION_TAG) && Downed.isDowned(champion)
			&& source.getEntity() instanceof ServerPlayer player) {
			int planet = ZFighterSpaceMissions.planetOf(level);
			if (planet < 0) {
				return;
			}
			CompoundTag notes = notes(player, planet);
			if (champion.entityTags().contains(OLD_TAG)) {
				notes.putBoolean("struck_old", true);
			}
			if (!notes.getBooleanOr("cruel", false)) {
				// (P4) the crowd goes silent, it weighs on you, and the world remembers it
				notes.putBoolean("cruel", true);
				Karma.add(player, CRUEL_KARMA);
				CompoundTag camp = camp(level.getServer(), planet);
				if (camp != null) {
					List<LivingEntity> folk = people(level, camp, "folk");
					for (LivingEntity f : folk) {
						if (f instanceof Mob mob) {
							mob.getNavigation().stop();
						}
						face(f, champion.position());
					}
					if (!folk.isEmpty()) {
						ZFighterTales.tell(player, folk.get(0), Component.translatable("planet.jaymospowers.silent"));
					}
				}
			}
			saveNotes(player, planet, notes);
		}
	}

	// ---------------------------------------------------------------- P3: the boss's arrival

	/**
	 * (From {@link ZFighterSpaceMissions}) the boss of planet {@code planet} is about to come for {@code player}: brought in as
	 * the planet's own. False if there's no camp (he comes down in lightning, as before).
	 */
	static boolean stage(ServerPlayer player, int planet, ZFighterRogue boss) {
		if (!camped(player, planet)) {
			return false;
		}
		ServerLevel level = player.level();
		boss.addTag(STAGED_TAG);
		boss.setTarget(null);
		boss.setNoAi(true);
		Vec3 to = player.position().add(player.getLookAngle().horizontal().normalize().scale(10.0));
		to = ground(level, to);
		List<Entity> parts = new ArrayList<>();
		Vec3 from;
		switch (key(planet)) {
			case "glacia" -> {
				// across the water if there is any, freezing it as he comes
				from = water(level, player.position());
				if (from == null) {
					from = ground(level, player.position().add(player.getLookAngle().horizontal().normalize().scale(30.0)));
				}
				boss.teleportTo(from.x, from.y, from.z);
			}
			case "cinder" -> {
				// a lava fall: a basalt pillar with lava pouring down it, and he steps out of its foot
				from = to;
				BlockPos foot = BlockPos.containing(to).offset(0, 0, 3);
				for (int y = 0; y < 8; y++) {
					level.setBlock(foot.above(y), Blocks.BASALT.defaultBlockState(), Block.UPDATE_ALL);
				}
				level.setBlock(foot.above(8), Blocks.LAVA.defaultBlockState(), Block.UPDATE_ALL);
				boss.teleportTo(to.x, to.y, to.z);
				boss.setInvisible(true);
				boss.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 20 * 60 * 30, 0, false, false));
			}
			default -> {
				// carried in on a platform by four overseers
				from = ground(level, player.position().add(player.getLookAngle().horizontal().normalize().scale(32.0)));
				for (int x = -1; x <= 1; x++) {
					for (int z = -1; z <= 1; z++) {
						BlockPos spot = BlockPos.containing(from.add(x, 2.2, z));
						if (!level.getBlockState(spot).isAir()) {
							continue;
						}
						FallingBlockEntity plate = FallingBlockEntity.fall(level, spot, Blocks.IRON_BLOCK.defaultBlockState());
						plate.setNoGravity(true);
						plate.disableDrop();
						plate.dropItem = false;
						parts.add(plate);
					}
				}
				for (int i = 0; i < 4; i++) {
					ZFighterRogue overseer = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
					if (overseer == null) {
						continue;
					}
					overseer.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.space_foe.rustfall.overseer"));
					overseer.addTag(ZFighterCrown.CALM_TAG);
					overseer.addTag(OVERSEER_TAG);
					overseer.setNoAi(true);
					overseer.snapTo(from.x + (i % 2 == 0 ? -1.2 : 1.2), from.y, from.z + (i < 2 ? -1.2 : 1.2), 0.0F, 0.0F);
					level.addFreshEntity(overseer);
					parts.add(overseer);
				}
				boss.teleportTo(from.x, from.y + 3.2, from.z);
			}
		}
		STAGINGS.add(new Staging(boss, player, planet, level.getGameTime(), parts, from, to));
		ZFighterScenes.arrive(player, boss, boss.getDisplayName(), ZFighterScenes.Entrance.STANDING);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 2.5F, 1.3F);
		return true;
	}

	private static void tickStagings(long now) {
		Iterator<Staging> it = STAGINGS.iterator();
		while (it.hasNext()) {
			Staging s = it.next();
			ZFighterRogue boss = s.boss();
			ServerLevel level = (ServerLevel)boss.level();
			long age = level.getGameTime() - s.start();
			if (!boss.isAlive() || s.player().isRemoved()) {
				for (Entity part : s.parts()) {
					part.discard();
				}
				release(boss);
				it.remove();
				continue;
			}
			boolean done = switch (key(s.planet())) {
				case "glacia" -> walkFreezing(level, s, age);
				case "cinder" -> fallOut(level, s, age);
				default -> carry(level, s, age);
			};
			if (done) {
				it.remove();
				speak(s.player(), s.planet(), boss);
			}
		}
	}

	/** The Iron-Master's platform carried up to {@code to}; then set down, and his overseers step back to watch. */
	private static boolean carry(ServerLevel level, Staging s, long age) {
		double t = Math.min(1.0, age / (double)CARRY_TICKS);
		Vec3 at = s.from().lerp(s.to(), t);
		double ground = ground(level, at).y;
		List<Entity> parts = s.parts();
		int plate = 0;
		for (Entity part : parts) {
			if (part instanceof FallingBlockEntity block) {
				int x = plate % 3 - 1, z = plate / 3 - 1;
				plate++;
				Vec3 want = new Vec3(at.x + x, ground + 2.2, at.z + z);
				block.time = 1;
				block.setDeltaMovement(want.subtract(block.position()));
			}
		}
		int corner = 0;
		for (Entity part : parts) {
			if (part instanceof ZFighterRogue overseer) {
				double ox = corner % 2 == 0 ? -1.2 : 1.2, oz = corner < 2 ? -1.2 : 1.2;
				corner++;
				float yaw = (float)(Mth.atan2(s.to().z - s.from().z, s.to().x - s.from().x) * Mth.RAD_TO_DEG) - 90.0F;
				overseer.snapTo(at.x + ox, ground, at.z + oz, yaw, 0.0F);
				overseer.setYHeadRot(yaw);
			}
		}
		s.boss().teleportTo(at.x, ground + 3.2, at.z);
		face(s.boss(), s.player().position());
		if (t < 1.0) {
			return false;
		}
		// set down: the platform taken away, he steps off, they stand back
		for (Entity part : parts) {
			if (part instanceof FallingBlockEntity block) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()), block.getX(), block.getY(), block.getZ(), 6, 0.3, 0.2, 0.3, 0.05);
				block.discard();
			} else if (part instanceof ZFighterRogue overseer) {
				overseer.setNoAi(false);
				Vec3 back = overseer.position().add(overseer.position().subtract(s.boss().position()).horizontal().normalize().scale(10.0));
				walkTo(overseer, back, 0.7);
				WALKING_OFF.put(overseer, level.getGameTime() + 20 * 60 * 5);
			}
		}
		s.boss().teleportTo(at.x, ground, at.z);
		level.playSound(null, at.x, ground, at.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 0.6F);
		return true;
	}

	/** The Frost Warlord walks to {@code to}, freezing the water under and ahead of him. */
	private static boolean walkFreezing(ServerLevel level, Staging s, long age) {
		double t = Math.min(1.0, age / (double)WALK_TICKS);
		Vec3 at = s.from().lerp(s.to(), t);
		BlockPos under = BlockPos.containing(at.x, Math.floor(s.from().y) - 1, at.z);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				BlockPos p = under.offset(x, 0, z);
				if (level.getBlockState(p).is(Blocks.WATER) && level.getBlockState(p).getFluidState().isSource()) {
					level.setBlock(p, Blocks.ICE.defaultBlockState(), Block.UPDATE_ALL);
					frozen(level.getServer(), p, level.getGameTime());
				}
			}
		}
		double y = level.getBlockState(under).is(Blocks.ICE) ? under.getY() + 1.0 : ground(level, at).y;
		Vec3 next = s.from().lerp(s.to(), Math.min(1.0, t + 0.02));
		float yaw = (float)(Mth.atan2(next.z - at.z, next.x - at.x) * Mth.RAD_TO_DEG) - 90.0F;
		s.boss().snapTo(at.x, y, at.z, yaw, 0.0F);
		s.boss().setYHeadRot(yaw);
		if (age % 4 == 0) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, y + 0.2, at.z, 8, 1.2, 0.1, 1.2, 0.02);
			level.playSound(null, at.x, y, at.z, SoundEvents.GLASS_PLACE, SoundSource.HOSTILE, 0.6F, 0.5F);
		}
		return t >= 1.0;
	}

	/** The Forge-Lord steps out of the foot of the lava fall once it has poured for a while. */
	private static boolean fallOut(ServerLevel level, Staging s, long age) {
		if (age % 5 == 0) {
			level.sendParticles(ParticleTypes.LAVA, s.to().x, s.to().y + 1.0, s.to().z + 3.0, 4, 0.4, 1.5, 0.4, 0.0);
		}
		if (age < FALL_TICKS) {
			return false;
		}
		s.boss().setInvisible(false);
		level.sendParticles(ParticleTypes.FLAME, s.to().x, s.to().y + 1.0, s.to().z, 30, 0.5, 1.0, 0.5, 0.05);
		level.playSound(null, s.to().x, s.to().y, s.to().z, SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 1.5F, 0.6F);
		return true;
	}

	/** A boss whose bringing-in was cut short (his fighter gone, the server restarted): free to fight again. */
	private static void release(ZFighterRogue boss) {
		boss.setNoAi(false);
		boss.setInvisible(false);
		boss.removeTag(STAGED_TAG);
	}

	/** (P3's twist) two lines on what he thinks the world is for; then he fights. */
	private static void speak(ServerPlayer player, int planet, ZFighterRogue boss) {
		boss.setNoAi(false);
		String base = "planet.jaymospowers." + key(planet) + ".boss.";
		ZFighterTales.tell(player, boss, Component.translatable(base + "0"));
		ZFighterSagaBeats.later(WORDS_GAP, () -> {
			if (boss.isAlive() && !player.isRemoved()) {
				ZFighterTales.tell(player, boss, Component.translatable(base + "1"));
			}
		});
		ZFighterSagaBeats.later(WORDS_GAP * 2, () -> {
			boss.removeTag(STAGED_TAG);
			if (boss.isAlive() && !player.isRemoved()) {
				boss.setTarget(player);
			}
		});
	}

	/** The nearest open water within 40 blocks, on the far side of it from {@code from}: where the Frost Warlord starts. */
	private static @Nullable Vec3 water(ServerLevel level, Vec3 from) {
		Vec3 best = null;
		double far = 0.0;
		for (int i = 0; i < 24; i++) {
			double a = Math.PI * 2.0 * i / 24.0;
			for (double d = 12.0; d <= 40.0; d += 4.0) {
				int x = Mth.floor(from.x + Math.cos(a) * d), z = Mth.floor(from.z + Math.sin(a) * d);
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, new BlockPos(x, 0, z)).below();
				if (level.getBlockState(top).is(Blocks.WATER) && d > far) {
					far = d;
					best = new Vec3(x + 0.5, top.getY() + 1.0, z + 0.5);
				}
			}
		}
		return best;
	}

	private static void frozen(MinecraftServer server, BlockPos p, long now) {
		CompoundTag all = camps(server).copy();
		ListTag ice = all.getListOrEmpty("ice").copy();
		CompoundTag t = new CompoundTag();
		t.putLong("p", p.asLong());
		t.putLong("at", now);
		ice.add(t);
		all.put("ice", ice);
		server.overworld().setAttached(CAMPS, all);
	}

	/** The Frost Warlord's ice turns back to water a day after he walked it. */
	private static void melt(MinecraftServer server, long now) {
		CompoundTag all = camps(server);
		ListTag ice = all.getListOrEmpty("ice");
		if (ice.isEmpty()) {
			return;
		}
		ServerLevel glacia = null;
		for (int i = 0; i < ZFighterSpaceMissions.PLANETS.length; i++) {
			if ("glacia".equals(key(i))) {
				glacia = server.getLevel(ZFighterSpace.DESTS[ZFighterSpaceMissions.destOf(i)].level());
			}
		}
		if (glacia == null) {
			return;
		}
		ListTag kept = new ListTag();
		for (Tag t : ice) {
			if (!(t instanceof CompoundTag c)) {
				continue;
			}
			BlockPos p = BlockPos.of(c.getLongOr("p", 0L));
			if (now - c.getLongOr("at", now) < MELT_AFTER || !Loaded.made(glacia, p.getX(), p.getZ())) {
				kept.add(c);
			} else if (glacia.getBlockState(p).is(Blocks.ICE)) {
				glacia.setBlock(p, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		CompoundTag next = all.copy();
		next.put("ice", kept);
		server.overworld().setAttached(CAMPS, next);
	}

	// ---------------------------------------------------------------- P5: the flag

	/** (From the flag's use on the ground) the held use begins: {@code base} is where it will stand. */
	static void startPlanting(ServerPlayer player, BlockPos base) {
		PLANTING.put(player.getUUID(), base);
		int planet = ZFighterSpaceMissions.planetOf(player.level());
		CompoundTag camp = planet < 0 ? null : camp(player.level().getServer(), planet);
		if (camp != null) {
			for (LivingEntity f : people(player.level(), camp, "folk")) {
				face(f, Vec3.atCenterOf(base));
			}
		}
	}

	/** Where {@code player}'s held flag will be planted, if he is planting. */
	static @Nullable BlockPos planting(ServerPlayer player) {
		return PLANTING.remove(player.getUUID());
	}

	/** The cloth unrolls a width at a time, in a shot, for everyone who planted it. */
	static void unroll(ServerPlayer player, BlockPos base, int pole, BlockState cloth, List<ServerPlayer> watchers) {
		ServerLevel level = player.level();
		Vec3 top = Vec3.atCenterOf(base.above(pole - 1));
		for (ServerPlayer w : watchers) {
			ZFighterScenes.look(w, top, UNROLL_GAP * 3 + 30);
		}
		for (int across = 1; across <= 3; across++) {
			int a = across;
			ZFighterSagaBeats.later(UNROLL_GAP * across, () -> {
				level.setBlock(base.above(pole - 1).east(a), cloth, Block.UPDATE_ALL);
				level.setBlock(base.above(pole - 2).east(a), cloth, Block.UPDATE_ALL);
				level.playSound(null, base.above(pole - 1).east(a), SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
			});
		}
		int planet = ZFighterSpaceMissions.planetOf(level);
		if (planet >= 0) {
			for (ServerPlayer w : watchers) {
				CompoundTag notes = notes(w, planet);
				notes.putLong("flag", base.asLong());
				saveNotes(w, planet, notes);
			}
		}
	}

	// ---------------------------------------------------------------- P6: settled, and later visits

	/** (From {@link ZFighterSpaceMissions}'s prize) {@code player} has settled {@code planet} by {@code mode}. */
	static void settled(ServerPlayer player, int planet, int mode) {
		ServerLevel level = player.level();
		CompoundTag camp = camp(level.getServer(), planet);
		if (camp == null || !camp.getBooleanOr("built", false)) {
			return;
		}
		if (mode == ZFighterSpaceMissions.FREE) {
			feast(player, planet, camp);
			return;
		}
		LivingEntity coward = person(level, camp, "coward");
		if (coward != null) {
			coward.addTag(OVERSEER_TAG);
			ZFighterTales.tell(player, coward, Component.translatable("planet.jaymospowers.overseer.made"));
		}
		CompoundTag notes = notes(player, planet);
		UUID oldId = uuid(notes.getStringOr("old", ""));
		boolean spared = oldId != null && !notes.getBooleanOr("struck_old", false);
		LivingEntity child = person(level, camp, "child");
		if (spared && child != null && !notes.getBooleanOr("water", false)) {
			// the old champion was spared: the child brings you water, once
			notes.putBoolean("water", true);
			saveNotes(player, planet, notes);
			walkTo(child, player.position(), 0.6);
			ZFighterSagaBeats.later(80, () -> {
				if (!player.isRemoved() && child.isAlive()) {
					face(child, player.position());
					ItemStack water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
					ZFighterSagas.give(player, water);
					ZFighterTales.tell(player, child, Component.translatable("planet.jaymospowers.child.water"));
				}
			});
		}
	}

	/** A feast where {@code player} landed: a table of food anyone may eat, the camp gathered round, the speaker named. */
	private static void feast(ServerPlayer player, int planet, CompoundTag camp) {
		ServerLevel level = player.level();
		CompoundTag notes = notes(player, planet);
		if (notes.getBooleanOr("feast", false)) {
			return;
		}
		notes.putBoolean("feast", true);
		saveNotes(player, planet, notes);
		BlockPos landing = notes.contains("landing") ? BlockPos.of(notes.getLongOr("landing", 0L)) : BlockPos.of(camp.getLongOr("c", 0L));
		BlockPos table = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, landing.offset(3, 0, 3));
		for (int x = 0; x < 5; x++) {
			level.setBlock(table.offset(x, 0, 0), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(table.offset(x, 1, 0), Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
		}
		level.setBlock(table.offset(2, 0, 3), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
		ItemStack[] food = {new ItemStack(Items.BREAD, 3), new ItemStack(Items.COOKED_MUTTON, 2), new ItemStack(Items.BAKED_POTATO, 3),
			new ItemStack(Items.COOKED_COD, 2), new ItemStack(Items.PUMPKIN_PIE, 1)};
		for (int i = 0; i < food.length; i++) {
			ItemEntity dish = new ItemEntity(level, table.getX() + i + 0.5, table.getY() + 1.6, table.getZ() + 0.5, food[i], 0.0, 0.0, 0.0);
			dish.setUnlimitedLifetime();
			level.addFreshEntity(dish);
		}
		int i = 0;
		List<LivingEntity> folk = people(level, camp, "folk");
		for (LivingEntity f : folk) {
			double a = Math.PI * 2.0 * i++ / Math.max(1, folk.size());
			walkTo(f, Vec3.atBottomCenterOf(table.offset(2, 0, 0)).add(Math.cos(a) * 3.5, 0.0, Math.sin(a) * 3.5), 0.6);
		}
		LivingEntity speaker = person(level, camp, "asker");
		if (speaker != null) {
			camp.putString("speaker", speaker.getUUID().toString());
			saveCamp(level.getServer(), planet, camp);
			ZFighterSagaBeats.later(60, () -> {
				if (!player.isRemoved() && speaker.isAlive()) {
					ZFighterTales.tell(player, speaker, Component.translatable("planet.jaymospowers." + key(planet) + ".feast"));
				}
			});
		}
		level.playSound(null, table, SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.5F, 1.0F);
		// (Y3) and the miner who got them out gives back the shackle
		ZFighterRustfallStart.feast(player, planet, Vec3.atBottomCenterOf(table));
	}

	/** A later visit to a settled world: its people greet and give, and on a conquered one, now and then, trouble. */
	private static void visit(ServerPlayer player, int planet, boolean freed) {
		ServerLevel level = player.level();
		CompoundTag camp = camp(level.getServer(), planet);
		if (camp == null) {
			return;
		}
		boolean cruel = notes(player, planet).getBooleanOr("cruel", false);
		if (freed) {
			LivingEntity speaker = person(level, camp, "speaker");
			if (speaker == null) {
				return;
			}
			walkTo(speaker, player.position(), 0.7);
			ZFighterSagaBeats.later(60, () -> {
				if (player.isRemoved() || !speaker.isAlive()) {
					return;
				}
				face(speaker, player.position());
				ZFighterTales.tell(player, speaker, Component.translatable("planet.jaymospowers." + key(planet) + ".greet" + (cruel ? ".cold" : "")));
				ZFighterSagas.give(player, new ItemStack(Items.BLAZE_POWDER, FUEL));
				ZFighterSagas.give(player, new ItemStack(Items.BREAD, BREAD));
				ZFighterSagas.give(player, new ItemStack(Items.COOKED_MUTTON, MEAT));
			});
			// (Y3) the miner who got them out greets them too
			ZFighterRustfallStart.visit(player, planet);
			return;
		}
		LivingEntity overseer = person(level, camp, "coward");
		if (overseer != null) {
			walkTo(overseer, player.position(), 0.7);
			ZFighterSagaBeats.later(60, () -> {
				if (player.isRemoved() || !overseer.isAlive()) {
					return;
				}
				face(overseer, player.position());
				ZFighterTales.tell(player, overseer, Component.translatable("planet.jaymospowers.overseer.greet"));
				ZFighterSagas.give(player, new ItemStack(ore(planet), ORE_STACK));
			});
		}
		if (level.getRandom().nextInt(VISIT_EVENT) != 0) {
			return;
		}
		CompoundTag notes = notes(player, planet);
		if (level.getRandom().nextBoolean() && notes.contains("flag")) {
			cutFlag(player, planet, BlockPos.of(notes.getLongOr("flag", 0L)), camp);
		} else {
			rise(player, planet, camp);
		}
	}

	/** A conquered world's overseer hands over a stack of its own ore. */
	private static net.minecraft.world.item.Item ore(int planet) {
		return switch (key(planet)) {
			case "glacia" -> Items.LAPIS_LAZULI;
			case "cinder" -> Items.RAW_GOLD;
			default -> Items.RAW_IRON;
		};
	}

	/** The flag lies cut down; your people walk out and put it back, in a shot. */
	private static void cutFlag(ServerPlayer player, int planet, BlockPos base, CompoundTag camp) {
		ServerLevel level = player.level();
		int pole = ZFighterSpaceMissions.POLE;
		List<BlockState> was = new ArrayList<>();
		List<BlockPos> spots = new ArrayList<>();
		for (int up = 2; up < pole; up++) {
			spots.add(base.above(up));
		}
		for (int across = 1; across <= 3; across++) {
			spots.add(base.above(pole - 1).east(across));
			spots.add(base.above(pole - 2).east(across));
		}
		for (BlockPos p : spots) {
			was.add(level.getBlockState(p));
			level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		List<LivingEntity> hands = new ArrayList<>();
		LivingEntity overseer = person(level, camp, "coward");
		if (overseer != null) {
			hands.add(overseer);
		}
		for (LivingEntity f : people(level, camp, "folk")) {
			if (hands.size() < 3 && !hands.contains(f) && !f.entityTags().contains(CHILD_TAG)) {
				hands.add(f);
			}
		}
		for (LivingEntity h : hands) {
			walkTo(h, Vec3.atBottomCenterOf(base).add(1.5, 0.0, 1.5), 0.7);
		}
		if (overseer != null) {
			ZFighterSagaBeats.later(80, () -> ZFighterTales.tell(player, overseer, Component.translatable("planet.jaymospowers.flag.cut")));
		}
		ZFighterSagaBeats.later(200, () -> {
			for (int i = 0; i < spots.size(); i++) {
				if (level.getBlockState(spots.get(i)).isAir()) {
					level.setBlock(spots.get(i), was.get(i), Block.UPDATE_ALL);
				}
			}
			if (!player.isRemoved() && player.level() == level && player.distanceToSqr(Vec3.atCenterOf(base)) < 64.0 * 64.0) {
				ZFighterScenes.look(player, Vec3.atCenterOf(base.above(pole - 1)), 50);
			}
			level.playSound(null, base, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0F, 1.0F);
		});
	}

	/** A few of the conquered rise with what they can find: put them down. */
	private static void rise(ServerPlayer player, int planet, CompoundTag camp) {
		ServerLevel level = player.level();
		BlockPos centre = BlockPos.of(camp.getLongOr("c", 0L));
		int count = 3 + level.getRandom().nextInt(2);
		for (int i = 0; i < count; i++) {
			ZFighterRogue rebel = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
			if (rebel == null) {
				continue;
			}
			rebel.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.space_foe." + key(planet) + ".rebel"));
			rebel.getAttribute(Attributes.MAX_HEALTH).setBaseValue(ZFighterRogue.CHAMPION_HEALTH * 0.4);
			rebel.setHealth(rebel.getMaxHealth());
			rebel.addTag(REBEL_TAG);
			Vec3 at = ground(level, Vec3.atBottomCenterOf(centre).add(i * 2 - 3, 0.0, 4.0));
			rebel.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			level.addFreshEntity(rebel);
			rebel.setTarget(player);
			WALKING_OFF.put(rebel, level.getGameTime() + 20 * 60 * 10);
		}
		LivingEntity overseer = person(level, camp, "coward");
		if (overseer != null) {
			ZFighterTales.tell(player, overseer, Component.translatable("planet.jaymospowers.rising"));
		}
	}

	/** The children of a conquered camp keep away from {@code player}. */
	private static void hide(ServerPlayer player, CompoundTag camp) {
		LivingEntity child = person(player.level(), camp, "child");
		if (child != null && child.distanceToSqr(player) < HIDE * HIDE) {
			Vec3 away = child.position().add(child.position().subtract(player.position()).horizontal().normalize().scale(HIDE));
			walkTo(child, away, 0.9);
		}
	}

	// ---------------------------------------------------------------- small helpers

	private static void walkTo(LivingEntity who, Vec3 to, double speed) {
		if (who instanceof Mob mob) {
			mob.getNavigation().moveTo(to.x, to.y, to.z, speed);
		}
	}

	private static void face(LivingEntity who, Vec3 at) {
		float yaw = (float)(Mth.atan2(at.z - who.getZ(), at.x - who.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		who.setYRot(yaw);
		who.setYHeadRot(yaw);
		who.setYBodyRot(yaw);
	}

	private static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
		return new Vec3(at.x, top.getY(), at.z);
	}

	/** Whether {@code e} is one of the planets' natives (so Kingdoms' villager life can leave them where they are). */
	public static boolean isNative(Entity e) {
		return e.entityTags().contains(NATIVE_TAG);
	}
}
