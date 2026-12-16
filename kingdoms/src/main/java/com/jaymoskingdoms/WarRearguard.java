package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick t3 (2026-12-16): a town sacked in a war ({@link TownTroubles#WAR}) now has fighting asks. The realm that
 * sacked it left a rearguard behind: a handful of its soldiers on a rise outside town, on the side toward home, and the
 * officer who leads them, keeping that ground.
 * <ul>
 * <li><b>The soldiers</b>: a slay quest (target {@code *rearguard:<town id>}), any of the rearguard counting.</li>
 * <li><b>The officer</b>: a chief quest (target {@code rearguard:<town id>}), done for whoever is near when he falls, as a
 * camp's chief is.</li>
 * </ul>
 * Both quests keep the enemy realm's id in their objective's {@code otherName}, and the post in its {@code pos}. The
 * rearguard is there when someone holding one comes near (soldiers of the realm, as its garrisons are; with MCA its own
 * guards), as many as are still wanted; it goes for whoever came for it, and it goes home when nobody wants it gone and
 * the war has moved on from the town.
 */
public final class WarRearguard {
	/** Marks: one of the rearguard of a town ({@code jk_rearguard:<town id>}); its officer besides. */
	static final String TAG = "jk_rearguard:", OFFICER_TAG = "jk_rearguard_officer";
	/** The post: this far out from the town's seat (blocks); the rearguard keeps within this of it. */
	static final int POST_FROM = 56, ROAM = 10;
	/** Set out when one who holds a quest is this near the post; counted within this of it; goes for them this near. */
	static final double SET_OUT = 80.0, AROUND = 48.0, GOES_FOR = 24.0;
	/** How many soldiers the slay quest wants; at most this many out at once. */
	static final int SOLDIERS_MIN = 4, SOLDIERS_MORE = 3, MOST_OUT = 6;
	/** What each pays (emeralds), on top of the trouble's own pay. */
	static final int SOLDIERS_EMERALDS = 8, OFFICER_EMERALDS = 15;
	static final int WATCH_TICKS = 40;

	private WarRearguard() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % WATCH_TICKS == 0) {
				watch(server);
			}
		});
		// (a rearguard nobody wants any more, after the war's left the town, goes home)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			int town = townOf(entity);
			if (town >= 0 && !TownTroubles.has(level.getServer(), town, TownTroubles.WAR) && !wanted(level.getServer(), town)) {
				entity.discard();
			}
		});
	}

	// ---- the asks ---------------------------------------------------------------------------------------------------------

	private static @Nullable Faction enemy(ServerLevel level, String data) {
		try {
			Faction f = Factions.get(level.getServer(), Integer.parseInt(data));
			return f == null || f.fallen() ? null : f;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** Kill so many of the rearguard. Null if the realm that sacked {@code town} ({@code data}) is gone. */
	static TownTroubles.@Nullable Ask soldiers(ServerLevel level, Faction town, String data, RandomSource random) {
		Faction enemy = enemy(level, data);
		if (enemy == null) {
			return null;
		}
		int count = SOLDIERS_MIN + random.nextInt(SOLDIERS_MORE + 1);
		int emeralds = SOLDIERS_EMERALDS + random.nextInt(TownTroubles.TROUBLE_SPREAD + 1);
		BlockPos post = post(town, enemy);
		String template = "trouble." + TownTroubles.WAR + ".soldiers";
		return new TownTroubles.Ask("guard", who -> new Quest(UUID.randomUUID().toString(), Quest.SLAY, template, who,
			new Quest.Objective("*rearguard:" + town.id(), count, 0, Optional.of(post), Optional.empty(), Integer.toString(enemy.id()), enemy.name(), false),
			TownTroubles.pay(emeralds), 0L), template, true);
	}

	/** Kill the officer who leads the rearguard. Null if the realm that sacked {@code town} is gone. */
	static TownTroubles.@Nullable Ask officer(ServerLevel level, Faction town, String data, RandomSource random) {
		Faction enemy = enemy(level, data);
		if (enemy == null) {
			return null;
		}
		int emeralds = OFFICER_EMERALDS + random.nextInt(TownTroubles.TROUBLE_SPREAD + 1);
		BlockPos post = post(town, enemy);
		String template = "trouble." + TownTroubles.WAR + ".officer";
		return new TownTroubles.Ask("guard", who -> new Quest(UUID.randomUUID().toString(), Quest.CHIEF, template, who,
			new Quest.Objective("rearguard:" + town.id(), 1, 0, Optional.of(post), Optional.empty(), Integer.toString(enemy.id()), enemy.name(), false),
			TownTroubles.pay(emeralds), 0L), template, true);
	}

	/** Where the rearguard keeps: out from the town's seat toward the enemy's (the y is found when it's set out). */
	static BlockPos post(Faction town, Faction enemy) {
		double dx = enemy.seat().getX() - town.seat().getX(), dz = enemy.seat().getZ() - town.seat().getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0) {
			double a = (town.id() * 2654435761L % 360) * Math.PI / 180.0;
			dx = Math.cos(a);
			dz = Math.sin(a);
			len = 1.0;
		}
		return town.seat().offset((int)Math.round(dx / len * POST_FROM), 0, (int)Math.round(dz / len * POST_FROM));
	}

	// ---- who's who --------------------------------------------------------------------------------------------------------

	/** The town {@code e} is one of the rearguard of, or -1. */
	static int townOf(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(TAG)) {
				try {
					return Integer.parseInt(tag.substring(TAG.length()));
				} catch (NumberFormatException ignored) {
					return -1;
				}
			}
		}
		return -1;
	}

	/** For {@link Quests#matches}: {@code e} is one of the rearguard {@code town} (its id, as text). */
	static boolean of(Entity e, String town) {
		return e.entityTags().contains(TAG + town);
	}

	private static int townOf(Quest q) {
		String target = q.objective().target();
		String rest = target.startsWith("*rearguard:") ? target.substring(11) : target.startsWith("rearguard:") ? target.substring(10) : null;
		if (rest == null || q.counted() || q.kind() != Quest.SLAY && q.kind() != Quest.CHIEF) {
			return -1;
		}
		try {
			return Integer.parseInt(rest);
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** Someone online still has a rearguard quest for {@code town} open. */
	private static boolean wanted(MinecraftServer server, int town) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			for (Quest q : Quests.log(p)) {
				if (townOf(q) == town) {
					return true;
				}
			}
		}
		return false;
	}

	// ---- the officer falls ------------------------------------------------------------------------------------------------

	/** (From {@link Quests}' deaths) The officer is down for good: his quest is done for whoever is after him and near. */
	static void died(ServerLevel level, LivingEntity entity, DamageSource source) {
		int town = townOf(entity);
		if (town < 0 || !entity.entityTags().contains(OFFICER_TAG)) {
			return;
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : Quests.log(p)) {
				if (q.kind() == Quest.CHIEF && !q.counted() && q.objective().target().equals("rearguard:" + town)
					&& (source.getEntity() == p || p.level() == level && p.distanceToSqr(entity) < Quests.CHIEF_CREDIT_RANGE * Quests.CHIEF_CREDIT_RANGE)) {
					Quests.put(p, q.withProgress(1));
					p.sendSystemMessage(Component.translatable("quest.jaymoskingdoms.champion_slain", entity.getDisplayName(), q.giver().name())
						.withStyle(ChatFormatting.GOLD));
					Quests.sync(p, true);
				}
			}
		}
	}

	// ---- the watch --------------------------------------------------------------------------------------------------------

	/** What's wanted of one town's rearguard just now. */
	private static final class Want {
		final int town;
		final int enemy;
		final BlockPos post;
		int soldiers;
		boolean officer;
		final List<ServerPlayer> holders = new ArrayList<>();

		Want(int town, int enemy, BlockPos post) {
			this.town = town;
			this.enemy = enemy;
			this.post = post;
		}
	}

	private static void watch(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		Map<Integer, Want> wants = new HashMap<>();
		for (ServerPlayer p : level.players()) {
			for (Quest q : Quests.log(p)) {
				int town = townOf(q);
				if (town < 0 || q.objective().pos().isEmpty()) {
					continue;
				}
				int enemy;
				try {
					enemy = Integer.parseInt(q.objective().otherName());
				} catch (NumberFormatException e) {
					continue;
				}
				Want w = wants.computeIfAbsent(town, t -> new Want(t, enemy, q.objective().pos().get()));
				if (q.kind() == Quest.SLAY) {
					w.soldiers = Math.max(w.soldiers, q.objective().count() - q.objective().progress());
				} else {
					w.officer = true;
				}
				if (!w.holders.contains(p)) {
					w.holders.add(p);
				}
			}
		}
		for (Want w : wants.values()) {
			keep(level, w);
		}
	}

	private static void keep(ServerLevel level, Want w) {
		ServerPlayer near = null;
		double best = SET_OUT * SET_OUT;
		for (ServerPlayer p : w.holders) {
			double d = flat(p, w.post);
			if (d < best && !p.isSpectator() && p.isAlive()) {
				near = p;
				best = d;
			}
		}
		if (near == null || !level.isLoaded(w.post) || !level.isPositionEntityTicking(w.post)) {
			return;
		}
		Faction enemy = Factions.get(level.getServer(), w.enemy);
		BlockPos ground = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w.post), 3);
		List<LivingEntity> out = level.getEntitiesOfClass(LivingEntity.class, new AABB(ground).inflate(AROUND), e -> e.isAlive() && of(e, Integer.toString(w.town)));
		boolean officerOut = out.stream().anyMatch(e -> e.entityTags().contains(OFFICER_TAG));
		int soldiersOut = (int)out.stream().filter(e -> !e.entityTags().contains(OFFICER_TAG)).count();
		if (enemy != null && !enemy.fallen()) {
			if (out.isEmpty() && level.getBlockState(ground).canBeReplaced()) {
				// (their fire on the rise: they've been here a while)
				level.setBlockAndUpdate(ground, Blocks.CAMPFIRE.defaultBlockState());
			}
			if (w.officer && !officerOut) {
				LivingEntity officer = soldier(level, enemy, w.town, ground, true);
				if (officer != null) {
					out.add(officer);
				}
			}
			for (int i = soldiersOut; i < Math.min(w.soldiers, MOST_OUT); i++) {
				LivingEntity man = soldier(level, enemy, w.town, ground, false);
				if (man != null) {
					out.add(man);
				}
			}
		}
		// (they go for whoever came for them)
		for (LivingEntity e : out) {
			if (!(e instanceof Mob mob) || mob.getTarget() != null) {
				continue;
			}
			for (ServerPlayer p : w.holders) {
				if (p.level() == level && !p.isCreative() && !p.isSpectator() && !Downed.isDowned(p) && mob.distanceToSqr(p) < GOES_FOR * GOES_FOR) {
					mob.setTarget(p);
					break;
				}
			}
		}
	}

	private static double flat(Entity e, BlockPos at) {
		double dx = at.getX() + 0.5 - e.getX(), dz = at.getZ() + 0.5 - e.getZ();
		return dx * dx + dz * dz;
	}

	/** One of the rearguard, a soldier of {@code enemy} at {@code post}: its officer leads, in plate. */
	private static @Nullable LivingEntity soldier(ServerLevel level, Faction enemy, int town, BlockPos post, boolean officer) {
		Folk folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		RandomSource random = level.getRandom();
		BlockPos at = Construction.standable(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			post.offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4)), 3);
		folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		folk.setup(officer || random.nextInt(3) != 0 ? Folk.GUARD : Folk.ARCHER, enemy, post, ROAM);
		folk.addTag(TAG + town);
		if (officer) {
			folk.addTag(OFFICER_TAG);
		}
		folk.setPersistenceRequired();
		level.addFreshEntity(folk);
		// (with MCA, one of the realm's own guards, the marks carried over)
		PathfinderMob mob = McaCompat.handOver(level, folk);
		if (mob == null) {
			return null;
		}
		mob.setPersistenceRequired();
		if (officer) {
			Ranks.lead(mob);
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
		}
		return mob;
	}
}
