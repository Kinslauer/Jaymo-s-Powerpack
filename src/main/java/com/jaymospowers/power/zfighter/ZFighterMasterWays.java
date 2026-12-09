package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a fighter comes to a master and why one turns him away (Z Fighter beat sheet M1, M4), and what has been beating
 * him lately (M2's lessons answer it).
 * <ul>
 * <li><b>Found</b> (M1): a good master shows no motes and teaches nothing until you've found him. At first light he
 * trains alone, slow forms where he stands ({@link #FORM_TICKS}); watch one to its end from nearby
 * ({@link #WATCH_NEAR}) without moving and he notices you, and from then on he's yours to ask. A dark master isn't found:
 * after your third defeat ({@link ZFighterMasters#DARK_DEFEATS}) he finds you, sitting on a rock where you come to, and
 * asks if you want to stop losing. Say no and he comes again after another defeat.</li>
 * <li><b>Turned away</b> (M4): a master who won't teach says why, and what would change it. A good master who taught
 * you, after you've bled for a dark one inside {@link #TURNED_DAYS} days, refuses with sorrow, and his pupils won't
 * spar you.</li>
 * <li><b>What beats you</b>: whatever downs or kills you is sized up (fliers, brutes, or a crowd round you), and the next
 * lesson answers it.</li>
 * </ul>
 */
final class ZFighterMasterWays {
	/** A dawn form: how long, the rest between, how near a watcher, how still (blocks), and how much of it they must watch. */
	static final int FORM_TICKS = 20 * 30, FORM_GAP = 20 * 10;
	static final double WATCH_NEAR = 16.0, STILL = 0.6;
	static final float WATCH_SHARE = 0.8F;
	/** First light, by the clock of the day (ticks). */
	static final long DAWN_FROM = 22800L, DAWN_TO = 2600L;
	/** The dark master: how long after you're up he's there, how far off he sits, how long he stays (ticks). */
	static final int FINDS_AFTER = 60, SITS_MIN = 4, SITS_MAX = 6, STAYS = 24000, WALKS_OFF = 20 * 15;
	/** A good master won't teach you this many days after a dark lesson, once he's taught you himself. */
	static final long TURNED_DAYS = 7L;
	/** What beat you counts this many days; a crowd is this many foes this near; a brute this much health or this wide. */
	static final long LACK_DAYS = 3L;
	static final int CROWD = 4;
	static final double CROWD_NEAR = 10.0;
	static final float BRUTE_HEALTH = 40.0F, BRUTE_WIDTH = 1.3F;
	static final String FORM_TAG = "jaymospowers_master_form", WANDER_TAG = "jaymospowers_dark_wanderer";

	/** What each fighter has had to do with masters: who they've found, dark lessons, what's beating them, styles and fusions. */
	public static final AttachmentType<CompoundTag> WAYS = AttachmentRegistry.create(JaymosPowers.id("zfighter_master_ways"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

	private static final class Form {
		final long start;
		float yaw;
		final Map<UUID, Vec3> where = new HashMap<>();
		final Map<UUID, Long> since = new HashMap<>();

		Form(long start, float yaw) {
			this.start = start;
			this.yaw = yaw;
		}
	}

	/** A dark master out finding someone: for whom, since when, the rock laid for him (if any), and when he leaves. */
	private static final class Wanderer {
		final UUID player;
		final long came;
		final @Nullable BlockPos rock;
		long leaves = -1L;

		Wanderer(UUID player, long came, @Nullable BlockPos rock) {
			this.player = player;
			this.came = came;
			this.rock = rock;
		}
	}

	private static final Map<UUID, Form> FORMS = new HashMap<>();
	private static final Map<UUID, Long> NEXT_FORM = new HashMap<>();
	private static final Map<UUID, Wanderer> WANDERERS = new HashMap<>();
	/** Fighters who went down (or died) and are waiting to be up a while. */
	private static final Set<UUID> WAS_DOWN = new HashSet<>();
	private static final Map<UUID, Long> UP_SINCE = new HashMap<>();

	private ZFighterMasterWays() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterMasterWays::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && Powers.has(player, ZFighterPower.INSTANCE)) {
				LivingEntity by = source.getEntity() instanceof LivingEntity l && l != player ? l : player.getKillCredit();
				lack(player, by);
				WAS_DOWN.add(player.getUUID());
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
			if (WAS_DOWN.contains(old.getUUID())) {
				UP_SINCE.remove(now.getUUID());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerLevel level : server.getAllLevels()) {
				for (UUID id : FORMS.keySet()) {
					if (level.getEntity(id) instanceof Mob master) {
						endForm(master);
					}
				}
				for (UUID id : WANDERERS.keySet()) {
					if (level.getEntity(id) instanceof Entity e) {
						leave(level, e, WANDERERS.get(id));
					}
				}
			}
			FORMS.clear();
			NEXT_FORM.clear();
			WANDERERS.clear();
			WAS_DOWN.clear();
			UP_SINCE.clear();
		});
	}

	// ---------------------------------------------------------------- what's kept

	static CompoundTag ways(ServerPlayer player) {
		CompoundTag tag = player.getAttached(WAYS);
		return tag == null ? new CompoundTag() : tag.copy();
	}

	static void keep(ServerPlayer player, CompoundTag tag) {
		player.setAttached(WAYS, tag);
	}

	static long day(ServerPlayer player) {
		return player.level().getGameTime() / ZFighterMasters.DAY;
	}

	// ---------------------------------------------------------------- M1: found

	/** Whether {@code player} has found {@code master} (a good one by watching his form, a dark one by being found). */
	static boolean found(ServerPlayer player, LivingEntity master) {
		if (player.isCreative()) {
			return true;
		}
		CompoundTag tag = player.getAttached(WAYS);
		if (master.entityTags().contains(ZFighterMasters.DARK_TAG)) {
			return tag != null && tag.getBooleanOr("darkFound", false);
		}
		// (one who's taught you already knows you)
		return tag != null && tag.getBooleanOr("found." + master.getUUID(), false)
			|| ZFighterMemory.count(player, "lessonsBy." + master.getUUID()) > 0;
	}

	/** {@code player} is known to {@code master} without watching his form (a rebuilt hamlet's elder knows who saved them). */
	static void know(ServerPlayer player, LivingEntity master) {
		find(player, master);
	}

	private static void find(ServerPlayer player, LivingEntity master) {
		CompoundTag tag = ways(player);
		tag.putBoolean("found." + master.getUUID(), true);
		keep(player, tag);
	}

	static boolean dawn(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t >= DAWN_FROM || t < DAWN_TO;
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 2 != 0) {
			return;
		}
		// the forms under way
		for (Iterator<Map.Entry<UUID, Form>> it = FORMS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Form> entry = it.next();
			Mob master = null;
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(entry.getKey()) instanceof Mob m) {
					master = m;
					break;
				}
			}
			if (master == null || !master.isAlive() || Downed.isDowned(master)) {
				it.remove();
				if (master != null) {
					endForm(master);
				}
				continue;
			}
			if (form(master, entry.getValue(), now)) {
				it.remove();
				NEXT_FORM.put(master.getUUID(), now + FORM_GAP);
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Powers.has(player, ZFighterPower.INSTANCE)) {
				continue;
			}
			ServerLevel level = player.level();
			if (now % 20 == 0) {
				startForms(level, player, now);
			}
			woke(player, now);
		}
		if (now % 20 == 0) {
			wanderers(server, now);
		}
	}

	/** At first light, a good master near a fighter who hasn't found him begins a form. */
	private static void startForms(ServerLevel level, ServerPlayer player, long now) {
		AABB near = player.getBoundingBox().inflate(WATCH_NEAR + 8.0);
		for (Mob master : level.getEntitiesOfClass(Mob.class, near, e -> e.entityTags().contains(ZFighterMasters.TAG))) {
			if (master.entityTags().contains(FORM_TAG) && !FORMS.containsKey(master.getUUID())) {
				// (left mid-form when the server stopped short)
				endForm(master);
			}
			if (!dawn(level) || FORMS.containsKey(master.getUUID()) || found(player, master) || !master.isAlive() || master.isSleeping()
				|| Downed.isDowned(master) || ZFighterMasterFusion.held(master.getUUID()) || master.distanceTo(player) > WATCH_NEAR
				|| now < NEXT_FORM.getOrDefault(master.getUUID(), 0L)) {
				continue;
			}
			master.getNavigation().stop();
			master.setNoAi(true);
			master.addTag(FORM_TAG);
			FORMS.put(master.getUUID(), new Form(now, master.getYRot()));
		}
	}

	/** One step of {@code master}'s form; true when it's over (and whoever watched it all is noticed). */
	private static boolean form(Mob master, Form f, long now) {
		ServerLevel level = (ServerLevel)master.level();
		long t = now - f.start;
		// slow: a quarter turn and back, the arms out in turn, low every third breath
		f.yaw += (float)Math.sin(t / 60.0) * 2.0F;
		master.setYRot(f.yaw);
		master.setYBodyRot(f.yaw);
		master.setYHeadRot(f.yaw);
		if (t % 40 == 0) {
			master.swing(t % 80 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
			Vec3 hand = master.getEyePosition().add(master.getLookAngle().scale(0.6)).subtract(0.0, 0.5, 0.0);
			level.sendParticles(MagicFx.LIGHT, hand.x, hand.y, hand.z, 2, 0.05, 0.05, 0.05, 0.005);
		}
		master.setShiftKeyDown(t % 120 >= 80);
		// who's watching, and who moved
		for (ServerPlayer player : level.players()) {
			if (!Powers.has(player, ZFighterPower.INSTANCE) || found(player, master)) {
				continue;
			}
			UUID id = player.getUUID();
			if (player.distanceTo(master) > WATCH_NEAR) {
				f.where.remove(id);
				f.since.remove(id);
				continue;
			}
			Vec3 at = player.position();
			Vec3 was = f.where.get(id);
			if (was == null || at.subtract(was).horizontalDistance() > STILL) {
				f.where.put(id, at);
				f.since.put(id, now);
			}
		}
		if (t < FORM_TICKS) {
			return false;
		}
		endForm(master);
		for (Map.Entry<UUID, Long> w : f.since.entrySet()) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(w.getKey());
			if (player == null || player.level() != level || now - w.getValue() < FORM_TICKS * WATCH_SHARE || player.distanceTo(master) > WATCH_NEAR) {
				continue;
			}
			find(player, master);
			master.getLookControl().setLookAt(player, 30.0F, 30.0F);
			ZFighterScenes.glance(player, master);
			ZFighterTales.tell(player, master, Component.translatable("ways.jaymospowers.form.noticed"));
		}
		return true;
	}

	private static void endForm(Mob master) {
		master.removeTag(FORM_TAG);
		master.setShiftKeyDown(false);
		if (!ZFighterMasterFusion.held(master.getUUID())) {
			master.setNoAi(false);
		}
	}

	// ---------------------------------------------------------------- M1: the dark master finds you

	/** Up again after going down: once up a while, a dark master may be sitting on a rock nearby. */
	private static void woke(ServerPlayer player, long now) {
		UUID id = player.getUUID();
		if (Downed.isDowned(player)) {
			if (WAS_DOWN.add(id)) {
				lack(player, player.getLastHurtByMob());
			}
			UP_SINCE.remove(id);
			return;
		}
		if (!WAS_DOWN.contains(id) || !player.isAlive()) {
			return;
		}
		long up = UP_SINCE.computeIfAbsent(id, k -> now);
		if (now - up < FINDS_AFTER) {
			return;
		}
		WAS_DOWN.remove(id);
		UP_SINCE.remove(id);
		CompoundTag tag = ways(player);
		int beaten = ZFighterPower.zenkai(player);
		if (tag.getBooleanOr("darkFound", false) || beaten < ZFighterMasters.DARK_DEFEATS && !ZFighterKingdoms.rogue(player)
			|| tag.getIntOr("darkRefused", -1) >= beaten || WANDERERS.values().stream().anyMatch(w -> w.player.equals(id))) {
			return;
		}
		darkFinds(player, now);
	}

	private static void darkFinds(ServerPlayer player, long now) {
		ServerLevel level = player.level();
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		look = look.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : look.normalize();
		double turn = (level.getRandom().nextDouble() - 0.5) * Math.PI / 1.5;
		Vec3 dir = new Vec3(look.x * Math.cos(turn) - look.z * Math.sin(turn), 0.0, look.x * Math.sin(turn) + look.z * Math.cos(turn));
		double far = SITS_MIN + level.getRandom().nextDouble() * (SITS_MAX - SITS_MIN);
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(player.position().add(dir.scale(far))));
		BlockPos rock = null;
		if (!level.getBlockState(ground.below()).is(BlockTags.BASE_STONE_OVERWORLD) && level.getBlockState(ground).isAir()
			&& level.getBlockState(ground.above()).isAir() && level.getBlockState(ground.above(2)).isAir()) {
			// (no stone where he sits: a mossy rock to sit on, gone when he goes)
			level.setBlockAndUpdate(ground, Blocks.MOSSY_COBBLESTONE.defaultBlockState());
			rock = ground;
			ground = ground.above();
		}
		Vec3 at = Vec3.atBottomCenterOf(ground);
		float yaw = (float)Math.toDegrees(Math.atan2(-(player.getX() - at.x), player.getZ() - at.z));
		LivingEntity him = ZFighterNpcs.villager(level, at, yaw, ZFighterMasters.DARK_TAG, "entity.jaymospowers.master.dark_stranger", false);
		if (him == null) {
			if (rock != null) {
				level.removeBlock(rock, false);
			}
			// (no one to play him: you've found your way to the camps' dark masters all the same)
			CompoundTag tag = ways(player);
			tag.putBoolean("darkFound", true);
			keep(player, tag);
			return;
		}
		him.addTag(WANDER_TAG);
		him.setShiftKeyDown(true);
		if (him instanceof Mob mob) {
			mob.setPersistenceRequired();
			mob.setNoAi(true);
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y + 1.0, at.z, 6, 0.2, 0.4, 0.2, 0.01);
		WANDERERS.put(him.getUUID(), new Wanderer(player.getUUID(), now, rock));
		ZFighterScenes.glance(player, him);
		ZFighterNpcs.ask(player, him, Component.translatable("ways.jaymospowers.dark.finds"), List.of(
			ZFighterNpcs.Option.of("ways.jaymospowers.dark.yes", true, () -> {
				CompoundTag tag = ways(player);
				tag.putBoolean("darkFound", true);
				keep(player, tag);
				ZFighterTales.tell(player, him, Component.translatable("ways.jaymospowers.dark.yes.reply"));
			}),
			ZFighterNpcs.Option.of("ways.jaymospowers.dark.no", true, () -> {
				CompoundTag tag = ways(player);
				tag.putInt("darkRefused", ZFighterPower.zenkai(player));
				keep(player, tag);
				ZFighterTales.tell(player, him, Component.translatable("ways.jaymospowers.dark.no.reply"));
				Wanderer w = WANDERERS.get(him.getUUID());
				if (w != null && w.leaves < 0L) {
					w.leaves = player.level().getGameTime();
				}
			})));
	}

	/** The dark masters out finding people: sat waiting a day, then off and gone. */
	private static void wanderers(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Wanderer>> it = WANDERERS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Wanderer> entry = it.next();
			Wanderer w = entry.getValue();
			Entity him = null;
			ServerLevel in = null;
			for (ServerLevel level : server.getAllLevels()) {
				Entity e = level.getEntity(entry.getKey());
				if (e != null) {
					him = e;
					in = level;
					break;
				}
			}
			if (him == null || !him.isAlive()) {
				it.remove();
				continue;
			}
			if (w.leaves < 0L && now - w.came >= STAYS) {
				w.leaves = now;
			}
			if (w.leaves < 0L) {
				ServerPlayer player = server.getPlayerList().getPlayer(w.player);
				if (him instanceof Mob mob && player != null && player.level() == in && player.distanceTo(him) < 12.0) {
					mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				}
				continue;
			}
			if (him instanceof Mob mob && mob.isNoAi()) {
				// up off the rock, and away
				mob.setNoAi(false);
				him.setShiftKeyDown(false);
				if (mob instanceof PathfinderMob walker) {
					Vec3 away = walker.position().add(walker.getLookAngle().multiply(-1.0, 0.0, -1.0).normalize().scale(32.0));
					walker.getNavigation().moveTo(away.x, away.y, away.z, 0.6);
				}
			}
			if (now - w.leaves >= WALKS_OFF) {
				leave(in, him, w);
				it.remove();
			}
		}
	}

	private static void leave(ServerLevel level, Entity him, Wanderer w) {
		if (w.rock != null && level.getBlockState(w.rock).is(Blocks.MOSSY_COBBLESTONE)) {
			level.removeBlock(w.rock, false);
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, him.getX(), him.getY() + 1.0, him.getZ(), 10, 0.3, 0.6, 0.3, 0.01);
		him.discard();
	}

	// ---------------------------------------------------------------- M4: turned away

	/**
	 * Why {@code master} won't teach {@code player} (a lang key's last part), or null if he will: the Rogue's path, harm
	 * done in his town, not yet known there, a turn to the dark (a good master who taught you), or, for a dark master, not
	 * hungry enough yet.
	 */
	static @Nullable String refusal(ServerPlayer player, LivingEntity master, boolean dark, int reputation) {
		if (dark) {
			return ZFighterKingdoms.rogue(player) || ZFighterPower.zenkai(player) >= ZFighterMasters.DARK_DEFEATS ? null : "dark";
		}
		if (ZFighterKingdoms.rogue(player)) {
			return "rogue";
		}
		if (turned(player, master)) {
			return "turned";
		}
		if (reputation < 0) {
			return "harm";
		}
		return reputation < ZFighterMasters.GOOD_REPUTATION ? "unknown" : null;
	}

	/** Whether a good master who taught {@code player} is turned from them: a dark lesson inside {@link #TURNED_DAYS}. */
	static boolean turned(ServerPlayer player, LivingEntity master) {
		if (master.entityTags().contains(ZFighterMasters.DARK_TAG) || ZFighterMemory.count(player, "lessonsBy." + master.getUUID()) <= 0) {
			return false;
		}
		CompoundTag tag = player.getAttached(WAYS);
		return tag != null && tag.contains("darkDay") && day(player) - tag.getLongOr("darkDay", 0L) < TURNED_DAYS;
	}

	/** A dark lesson was taken today. */
	static void darkTaken(ServerPlayer player) {
		CompoundTag tag = ways(player);
		tag.putLong("darkDay", day(player));
		keep(player, tag);
	}

	// ---------------------------------------------------------------- what beats you (M2)

	/** {@code foe} downed or killed {@code player}: sized up for the next lesson. */
	static void lack(ServerPlayer player, @Nullable LivingEntity foe) {
		ServerLevel level = player.level();
		int round = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(CROWD_NEAR), e -> e.isAlive() && e instanceof Enemy).size();
		String what;
		if (round >= CROWD) {
			what = "crowd";
		} else if (foe == null) {
			return;
		} else if (foe.getType() == net.minecraft.world.entity.EntityTypes.PHANTOM || foe.getType() == net.minecraft.world.entity.EntityTypes.GHAST || foe.isNoGravity()
			|| foe instanceof Mob mob && mob.getNavigation() instanceof FlyingPathNavigation) {
			what = "flier";
		} else if (foe.getMaxHealth() >= BRUTE_HEALTH || foe.getBbWidth() >= BRUTE_WIDTH) {
			what = "brute";
		} else {
			return;
		}
		CompoundTag tag = ways(player);
		tag.putString("lack", what);
		tag.putLong("lackDay", day(player));
		keep(player, tag);
	}

	/** The technique that answers what's been beating {@code player} lately (a training id), or -1. */
	static int answer(ServerPlayer player) {
		CompoundTag tag = player.getAttached(WAYS);
		if (tag == null || day(player) - tag.getLongOr("lackDay", Long.MIN_VALUE / 2) > LACK_DAYS) {
			return -1;
		}
		return switch (tag.getStringOr("lack", "")) {
			case "flier" -> ZFighterTraining.HOMING_VOLLEY;
			case "brute" -> ZFighterTraining.KI_BARRIER;
			case "crowd" -> ZFighterTraining.KI_BOMB;
			default -> -1;
		};
	}

	/** The answer was taught: it's not news any more. */
	static void answered(ServerPlayer player) {
		CompoundTag tag = ways(player);
		tag.remove("lack");
		keep(player, tag);
	}
}
