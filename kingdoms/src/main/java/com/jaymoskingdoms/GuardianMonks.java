package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Ambushes;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.seas.Mohknee;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The monks who guard Mohknee's holy places with a glaive (Andy's Chimera's Knights pick k4; theblackchimera's monk): at the
 * shrine by every Blossom settlement's bell, at a walled town's pagoda and its other shrines ({@link #MOST_TOWN}), and
 * three of them at each lone pagoda out in the wild. They are MCA villagers in his habit with the naginata, on a
 * side of their own ({@link #SIDE}), and keep within {@link #KEEP} blocks of their post day and night.
 * <ul>
 * <li><b>Who they fight</b>: whoever strikes one of them, any outlaw who comes within {@link #WATCH} blocks of the post
 * ({@link Outlaws}, {@link Highwaymen}), and the monsters every guard fights. They leave the clans' quarrels alone.</li>
 * <li><b>Robbing a lone pagoda</b>: broken into or its chests opened where a monk can see, it earns a warning; again within
 * {@link #WARNED} ticks, and they come for you. (In a settlement the law sees to that.)</li>
 * <li><b>Fallen</b>: another takes an empty post after {@link #EMPTY_DAYS} days, out of sight.</li>
 * </ul>
 * Cost: once every {@link #LOOK_EVERY} ticks, the monks who are loaded, and the settlements about: each one's shrines are looked for in
 * its loaded chunks once a day (a section without a shrine in it is passed over by its palette).
 */
final class GuardianMonks {
	/** The lone pagoda's structure (ck-5); its ground floor's height above its foot, and how far in from its edge its terrace is (blocks). */
	static final String PAGODA = "mohknee_lone_pagoda";
	static final int FLOOR = 14, TERRACE = 11;
	/** Shrines and pagodas guarded in a village and in a town, nearest the bell first; looked for within this many chunks of it, and this far up or down (blocks). */
	static final int MOST_VILLAGE = 1, MOST_TOWN = 4, CHUNKS = 6, UP = 40;
	/** They keep this near their post, and watch this far round it (blocks). */
	static final double KEEP = 7.0, WATCH = 16.0;
	/** How often they're seen to (ticks); an empty post is filled after this many days, with no player within this (blocks). */
	static final int LOOK_EVERY = 40;
	static final long EMPTY_DAYS = 2L;
	static final double UNSEEN = 24.0;
	/** One warned who does it again within this long (ticks) is a robber; a monk sees it this far off (blocks). */
	static final long WARNED = 1200L;
	static final double SEES = 24.0;
	/** One monk in this many wears a road hat. */
	static final int HAT_ONE_IN = 3;
	static final int LINES = 3;
	static final String[] HABITS = {"guardian_habit_brown", "guardian_habit_grey", "guardian_habit_blue"};
	static final String ARM = "iron_naginata", SIDE = "monks", TAG = "jaymoskingdoms_guardian_monk", ROLE = "guardian_monk";

	/** On a monk: the post they keep. Saved. */
	static final AttachmentType<BlockPos> POST = AttachmentRegistry.create(JaymosKingdoms.id("guardian_post"), b -> b.persistent(BlockPos.CODEC));
	/** On the Overworld: each guarded post (packed) and the day someone last stood at it. Saved. */
	static final AttachmentType<Map<String, Long>> POSTS = AttachmentRegistry.create(JaymosKingdoms.id("guardian_posts"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private static final Set<Villager> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Settlement → its shrines, and the day they were looked for. */
	private static final Map<Integer, List<BlockPos>> SHRINES = new HashMap<>();
	private static final Map<Integer, Long> LOOKED = new HashMap<>();
	/** Player → till when they're warned (game time). */
	private static final Map<UUID, Long> WARNINGS = new HashMap<>();

	private GuardianMonks() {
	}

	static void register() {
		FarSites.keep(PAGODA, new FarSites.Keeper() {
			@Override
			public FarSites.Site settle(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
				for (BlockPos post : posts(level, site)) {
					fill(level, post);
				}
				return site;
			}

			@Override
			public void live(ServerLevel level, String key, FarSites.Site site, List<ServerPlayer> here, long now) {
				for (BlockPos post : posts(level, site)) {
					mind(level, post);
				}
			}
		});
		FarFolk.role(ROLE, (level, p, who, role) -> FarFolk.say(level, who, p, "guardian_monk", LINES * 2));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (is(entity)) {
				LOADED.add((Villager)entity);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				LOADED.remove(v);
			}
		});
		// one struck is all of them struck
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (is(entity) && source.getEntity() instanceof LivingEntity from && !is(from)) {
				rouse(entity, from);
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			// (a tuft of grass or a flower is nobody's loss)
			if (level instanceof ServerLevel s && player instanceof ServerPlayer p && state.getDestroySpeed(s, pos) > 0.0F) {
				robbed(s, p, pos);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel s && player instanceof ServerPlayer p && !p.isSecondaryUseActive() && s.getBlockEntity(hit.getBlockPos()) instanceof Container) {
				robbed(s, p, hit.getBlockPos());
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(GuardianMonks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			SHRINES.clear();
			LOOKED.clear();
			WARNINGS.clear();
		});
		// (a test hook for gamemasters: a monk with his post where you stand)
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("monk").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
				ServerPlayer p = c.getSource().getPlayerOrException();
				return make(p.level(), p.blockPosition()) == null ? 0 : 1;
			}))));
	}

	/** {@code e} is one of the guardian monks. */
	static boolean is(Entity e) {
		return e instanceof Villager && e.entityTags().contains(TAG);
	}

	/** A monk whose post is {@code post}, standing at it. Null if one couldn't be made. */
	static @Nullable Villager make(ServerLevel level, BlockPos post) {
		if (!McaCompat.LOADED) {
			return null;
		}
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(post), null, null, "", true);
		if (v == null) {
			return null;
		}
		v.addTag(TAG);
		v.setAttached(POST, post.immutable());
		v.setAttached(FarFolk.ROLE, ROLE);
		MohkneeGang.kosode(level, v);
		FrontierCast.ready(v, SIDE, FrontierCast.STAYS, true);
		RandomSource random = level.getRandom();
		FrontierCast.arm(v, EquipmentSlot.MAINHAND, EasternArms.stack(ARM));
		Highwaymen.wear(v, EquipmentSlot.CHEST, BlossomArmour.piece(HABITS[random.nextInt(HABITS.length)]));
		if (random.nextInt(HAT_ONE_IN) == 0) {
			Highwaymen.wear(v, EquipmentSlot.HEAD, BlossomArmour.piece("sandogasa"));
		}
		v.setHomeTo(post, (int)KEEP);
		LOADED.add(v);
		return v;
	}

	// ---- their posts -------------------------------------------------------------------------------------------------------

	/** Where the monks of a lone pagoda stand: one on its ground floor, where its first chests are, and one out on the terrace on either side. */
	private static List<BlockPos> posts(ServerLevel level, FarSites.Site site) {
		int x = (site.box().get(0) + site.box().get(3)) / 2, z = (site.box().get(2) + site.box().get(5)) / 2;
		List<BlockPos> out = new ArrayList<>();
		BlockPos within = new BlockPos(x, site.ground() + FLOOR, z);
		if (Loaded.made(level, within)) {
			out.add(within);
		}
		for (int side : new int[] {site.box().get(2) + TERRACE, site.box().get(5) - TERRACE}) {
			BlockPos column = new BlockPos(x, site.ground(), side);
			if (Loaded.made(level, column)) {
				out.add(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
			}
		}
		return out;
	}

	/** A post is known by where it is, not how high: something may be built on it. */
	private static String key(BlockPos post) {
		return post.getX() + "," + post.getZ();
	}

	/** {@code post} is kept: seen to have its monk, or, empty for {@link #EMPTY_DAYS} days with nobody near to see, given another. */
	private static void mind(ServerLevel level, BlockPos post) {
		long day = Production.day(level.getServer());
		for (Villager v : LOADED) {
			BlockPos own = v.getAttached(POST);
			if (v.isAlive() && own != null && own.getX() == post.getX() && own.getZ() == post.getZ()) {
				stood(level, post, day);
				return;
			}
		}
		if (!level.isPositionEntityTicking(post) || Raids.playerNear(level, post, UNSEEN)) {
			return;
		}
		Long last = level.getAttachedOrElse(POSTS, Map.of()).get(key(post));
		if (last == null || day - last >= EMPTY_DAYS) {
			fill(level, post);
		}
	}

	private static void fill(ServerLevel level, BlockPos post) {
		if (make(level, Construction.standable(level, post, 3)) instanceof Villager v) {
			// (known by the post he was given, wherever beside it there was room to stand)
			v.setAttached(POST, post.immutable());
			stood(level, post, Production.day(level.getServer()));
		}
	}

	private static void stood(ServerLevel level, BlockPos post, long day) {
		Map<String, Long> all = level.getAttachedOrElse(POSTS, Map.of());
		if (all.getOrDefault(key(post), Long.MIN_VALUE) != day) {
			Map<String, Long> next = new HashMap<>(all);
			next.put(key(post), day);
			level.setAttached(POSTS, Map.copyOf(next));
		}
	}

	/** The shrines and pagodas of settlement {@code f} that have a monk, nearest its bell first: looked for once a day, once its land is loaded. */
	private static List<BlockPos> shrines(ServerLevel level, Faction f, long day) {
		if (LOOKED.getOrDefault(f.id(), -1L) == day) {
			return SHRINES.getOrDefault(f.id(), List.of());
		}
		BlockPos seat = f.seat();
		List<BlockPos> found = new ArrayList<>();
		for (int cx = (seat.getX() >> 4) - CHUNKS; cx <= (seat.getX() >> 4) + CHUNKS; cx++) {
			for (int cz = (seat.getZ() >> 4) - CHUNKS; cz <= (seat.getZ() >> 4) + CHUNKS; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					if (Math.abs(cx - (seat.getX() >> 4)) <= 2 && Math.abs(cz - (seat.getZ() >> 4)) <= 2) {
						// (its middle isn't all here yet: another look)
						return SHRINES.getOrDefault(f.id(), List.of());
					}
					continue;
				}
				LevelChunkSection[] sections = chunk.getSections();
				for (int i = 0; i < sections.length; i++) {
					int y0 = chunk.getSectionYFromSectionIndex(i) << 4;
					if (sections[i].hasOnlyAir() || y0 + 15 < seat.getY() - UP || y0 > seat.getY() + UP || !sections[i].maybeHas(s -> s.is(Healing.SHRINE))) {
						continue;
					}
					for (int n = 0; n < 4096; n++) {
						if (sections[i].getBlockState(n & 15, n >> 8, n >> 4 & 15).is(Healing.SHRINE)) {
							found.add(new BlockPos((cx << 4) + (n & 15), y0 + (n >> 8), (cz << 4) + (n >> 4 & 15)));
						}
					}
				}
			}
		}
		found.sort(Comparator.comparingDouble(p -> p.distSqr(seat)));
		int most = f.type() == FactionType.VILLAGE ? MOST_VILLAGE : MOST_TOWN;
		List<BlockPos> kept = List.copyOf(found.subList(0, Math.min(most, found.size())));
		SHRINES.put(f.id(), kept);
		LOOKED.put(f.id(), day);
		return kept;
	}

	// ---- every couple of seconds ---------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 17) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime(), day = Production.day(server);
		WARNINGS.values().removeIf(until -> now >= until);
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !level.isPositionEntityTicking(f.seat()) || !Mohknee.on(level, f.seat())
				|| !BlossomVillages.blossom(level, f)) {
				continue;
			}
			for (BlockPos shrine : shrines(level, f, day)) {
				mind(level, shrine);
			}
		}
		for (Villager v : List.copyOf(LOADED)) {
			if (!v.isAlive() || v.isRemoved()) {
				LOADED.remove(v);
			} else if (v.level() instanceof ServerLevel here && !Downed.isDowned(v) && !Captives.bound(v)) {
				keep(here, v);
			}
		}
	}

	/** {@code v} at his post: after an outlaw who has come too near it, or back to it. */
	private static void keep(ServerLevel level, Villager v) {
		BlockPos post = v.getAttached(POST);
		if (post == null || McaCompat.following(v) != null || Comrades.target(v) != null) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(post);
		Mob outlaw = null;
		for (Mob m : level.getEntitiesOfClass(Mob.class, AABB.ofSize(at, WATCH * 2.0, WATCH, WATCH * 2.0),
			m -> m.isAlive() && Outlaws.is(m) && !Ambushes.hiding(m) && !Downed.isDowned(m) && !Captives.bound(m))) {
			if (v.hasLineOfSight(m) && v.canAttack(m) && (outlaw == null || v.distanceToSqr(m) < v.distanceToSqr(outlaw))) {
				outlaw = m;
			}
		}
		if (outlaw != null) {
			FrontierCast.engage(v, outlaw);
			return;
		}
		if (v.position().distanceTo(at) > KEEP) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, post, Bands.WALK, 2);
		}
	}

	/** Every monk within sight of {@code struck} (one of them) goes for {@code from}. */
	private static void rouse(LivingEntity struck, LivingEntity from) {
		if (from instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		for (Villager v : LOADED) {
			if (v.level() == struck.level() && v.distanceToSqr(struck) < SEES * SEES && !Downed.isDowned(v) && Comrades.target(v) == null) {
				FrontierCast.engage(v, from);
			}
		}
	}

	/** {@code p} broke something at {@code at}, or opened what was kept there: in a lone pagoda, where one of its monks sees, a warning, then their glaives. */
	private static void robbed(ServerLevel level, ServerPlayer p, BlockPos at) {
		if (LOADED.isEmpty() || p.isCreative() || p.isSpectator()) {
			return;
		}
		Villager saw = null;
		for (Villager v : LOADED) {
			if (v.isAlive() && v.level() == level && !Downed.isDowned(v) && !v.isSleeping() && v.distanceToSqr(p) < SEES * SEES
				&& (saw == null || v.distanceToSqr(p) < saw.distanceToSqr(p)) && v.hasLineOfSight(p)) {
				saw = v;
			}
		}
		if (saw == null || !holy(level, at)) {
			return;
		}
		long now = level.getGameTime();
		boolean again = WARNINGS.getOrDefault(p.getUUID(), 0L) > now;
		Speech.sayTo(level, saw, p, Component.translatable("speech.jaymoskingdoms.guardian_monk." + (again ? "robber" : "warn") + "."
			+ level.getRandom().nextInt(LINES)), again ? Speech.RED : Speech.YELLOW);
		if (again) {
			rouse(saw, p);
		} else {
			WARNINGS.put(p.getUUID(), now + WARNED);
		}
	}

	/** {@code at} is part of a lone pagoda. */
	private static boolean holy(ServerLevel level, BlockPos at) {
		for (FarSites.Site s : FarSites.all(level.getServer()).values()) {
			if (s.name().equals(PAGODA) && s.around().contains(Vec3.atCenterOf(at))) {
				return true;
			}
		}
		return false;
	}
}
