package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A master's pupils (Z Fighter beat sheet, J3): two or three of the villagers who live round a master are his pupils,
 * kept, and a sparring job is won against them, not the Sparring Dummy (the Dummy stays for the Keeper, and for a
 * master with nobody round him to teach).
 * <p>
 * Each pupil has one habit you learn to read ({@link #HABITS}):
 * <ul>
 * <li><b>Kick</b>: opens every bout (and every fourth exchange) with a kick. It crouches a moment first, with a whoosh;
 * step back out of reach or cover up (sneak) and it's turned, else it lands hard.</li>
 * <li><b>Rush</b>: after any blow, theirs or yours, it backs off a few steps for a breath, then rushes back in with a
 * heavier blow.</li>
 * <li><b>High guard</b>: it guards high: blows thrown standing are mostly turned, blows thrown crouched (sneaking) mostly
 * land.</li>
 * <li><b>Feint</b>: the same crouch and whoosh as a kick, but nothing comes; the real blow comes a moment later, when
 * you've dropped your cover.</li>
 * </ul>
 * <b>The bout</b>: with a sparring job open, talk to the master and he calls a pupil, who walks over and squares up in
 * front of you. Bare hands only: a weapon in hand is a foul and the bout is theirs. Your punches wear their wind
 * (nobody is hurt for real: no blow of yours hurts a pupil in a bout), theirs hurt you for real but never past
 * {@link #YIELD_HEALTH}, where you're done. Wander more than {@link #RING} blocks from where it started and you've thrown
 * it. Win and the master nods, and that pupil comes back next week ({@link #REST_DAYS}) a little better
 * ({@link Pupil#level}); lose and he laughs, and the pupil is proud of it for days ({@link #PROUD_DAYS}), telling you so
 * when you pass.
 */
final class ZFighterPupils {
	static final String[] HABITS = {"kick", "rush", "high", "feint"};
	static final int KICK = 0, RUSH = 1, HIGH = 2, FEINT = 3;
	/** How many pupils a master keeps, and how far round him they're picked from. */
	static final int MOST = 3;
	static final double ROUND = 32.0;
	/** The bout: where you're done, how far you may wander, its longest. */
	static final float YIELD_HEALTH = 6.0F;
	static final double RING = 8.0;
	static final int LONGEST = 20 * 90;
	static final int GRACE = 30;
	static final int EXCHANGE = 16;
	static final double REACH = 2.4;
	static final float SWING_CHANCE = 0.65F;
	static final int COVER_TURNS = 60;
	static final int TELL = 12;
	static final int FEINT_LATE = 10;
	static final int BACK_OFF = 40;
	/** A pupil's wind and guard, and what a level adds; the highest level. */
	static final int WIND = 12, WIND_PER_LEVEL = 3, GUARD = 20, GUARD_PER_LEVEL = 5, POWER = 1, TOP_LEVEL = 5;
	static final int HIGH_GUARD_STANDING = 35, HIGH_GUARD_LOW = -15;
	static final long REST_DAYS = 7L, PROUD_DAYS = 3L, DAY = 24000L;
	/** A walk-over this long and they're set down by you. */
	static final int WALK_OVER = 20 * 10;
	static final int PROUD_EVERY = 20 * 120;

	/** A pupil: whose, their habit, how good, the day they were last beaten, and the time they're proud until (of beating {@code rival}). */
	record Pupil(UUID master, int habit, int level, long beaten, long proud, String rival) {
		static final Codec<Pupil> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("master").forGetter(Pupil::master),
			Codec.INT.fieldOf("habit").forGetter(Pupil::habit),
			Codec.INT.optionalFieldOf("level", 0).forGetter(Pupil::level),
			Codec.LONG.optionalFieldOf("beaten", -100L).forGetter(Pupil::beaten),
			Codec.LONG.optionalFieldOf("proud", 0L).forGetter(Pupil::proud),
			Codec.STRING.optionalFieldOf("rival", "").forGetter(Pupil::rival)).apply(i, Pupil::new));
	}

	public static final AttachmentType<Pupil> PUPIL = AttachmentRegistry.create(JaymosPowers.id("zfighter_pupil"),
		builder -> builder.persistent(Pupil.CODEC));

	private static final Identifier FIRST = JaymosPowers.id("zfighter_pupil_bout");

	private enum Phase { WALK, GRACE, FIGHT }

	private static final class Bout {
		final UUID player, pupil, master;
		final Vec3 centre;
		Phase phase = Phase.WALK;
		long at;
		int wind, exchanges;
		long tell = -1L, late = -1L, back = -1L;
		boolean telling, feinting;
		long lastBlow = -100L;

		Bout(UUID player, UUID pupil, UUID master, Vec3 centre, int wind, long at) {
			this.player = player;
			this.pupil = pupil;
			this.master = master;
			this.centre = centre;
			this.wind = wind;
			this.at = at;
		}
	}

	private static final Map<UUID, Bout> BOUTS = new HashMap<>();
	private static final Map<UUID, Long> PROUD_SAID = new HashMap<>();

	private ZFighterPupils() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterPupils::tick);
		AttackEntityCallback.EVENT.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		AttackEntityCallback.EVENT.register(FIRST, (player, world, hand, entity, hit) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			Bout bout = BOUTS.get(sp.getUUID());
			if (bout == null || !entity.getUUID().equals(bout.pupil)) {
				return InteractionResult.PASS;
			}
			punch(sp, bout, sp.getAttackStrengthScale(0.5F));
			sp.resetAttackStrengthTicker();
			return InteractionResult.FAIL;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof Villager)) {
				return true;
			}
			for (Bout bout : BOUTS.values()) {
				if (entity.getUUID().equals(bout.pupil)) {
					// nobody hurts a pupil in a bout; a punch of their man's (however it was thrown) wears their wind
					if (source.getEntity() instanceof ServerPlayer sp && sp.getUUID().equals(bout.player) && source.getDirectEntity() == sp
						&& source.is(DamageTypes.PLAYER_ATTACK)) {
						punch(sp, bout, 1.0F);
					}
					return false;
				}
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BOUTS.clear();
			PROUD_SAID.clear();
		});
	}

	static @Nullable Pupil of(Villager v) {
		return v.getAttached(PUPIL);
	}

	/** {@code master}'s pupils round him now (picked if he has fewer than two and there are folk about). */
	static List<Villager> pupils(ServerLevel level, LivingEntity master) {
		List<Villager> mine = new ArrayList<>();
		List<Villager> free = new ArrayList<>();
		for (Villager v : level.getEntitiesOfClass(Villager.class, master.getBoundingBox().inflate(ROUND), v -> v != master && v.isAlive() && !v.isBaby())) {
			Pupil p = of(v);
			if (p != null && p.master().equals(master.getUUID())) {
				mine.add(v);
			} else if (p == null && !v.entityTags().contains(ZFighterMasters.TAG) && !v.entityTags().contains(ZFighterMasters.DARK_TAG)
				&& ZFighterNpcs.tag(v) == null) {
				free.add(v);
			}
		}
		if (mine.size() >= 2 || free.isEmpty()) {
			return mine;
		}
		RandomSource random = level.getRandom();
		int want = 2 + random.nextInt(MOST - 1);
		List<Integer> habits = new ArrayList<>(List.of(KICK, RUSH, HIGH, FEINT));
		for (Villager v : mine) {
			habits.remove(Integer.valueOf(of(v).habit()));
		}
		while (mine.size() < want && !free.isEmpty()) {
			Villager v = free.remove(random.nextInt(free.size()));
			int habit = habits.isEmpty() ? random.nextInt(HABITS.length) : habits.remove(random.nextInt(habits.size()));
			v.setAttached(PUPIL, new Pupil(master.getUUID(), habit, 0, -100L, 0L, ""));
			v.setPersistenceRequired();
			mine.add(v);
		}
		return mine;
	}

	static boolean busy(ServerPlayer player) {
		return BOUTS.containsKey(player.getUUID());
	}

	/**
	 * {@code player} has a sparring job and talks to {@code master}: he calls a pupil who isn't resting. True if one came
	 * (or one is on the way, or they're all resting and he says so).
	 */
	static boolean call(ServerPlayer player, LivingEntity master) {
		if (busy(player)) {
			return true;
		}
		if (ZFighterMasterWays.turned(player, master)) {
			// (M4) you turned from their master: they won't spar you
			ZFighterTales.tell(player, master, Component.translatable("jobs.jaymospowers.pupil.turned"));
			return true;
		}
		ServerLevel level = player.level();
		if (player.getHealth() <= YIELD_HEALTH + 4.0F) {
			ZFighterTales.tell(player, master, Component.translatable("jobs.jaymospowers.pupil.hurt"));
			return true;
		}
		long day = level.getGameTime() / DAY;
		Villager pick = null;
		List<Villager> all = pupils(level, master);
		if (all.isEmpty()) {
			return false;
		}
		for (Villager v : all) {
			Pupil p = of(v);
			if (day - p.beaten() >= REST_DAYS && !v.isSleeping() && (pick == null || p.level() < of(pick).level())) {
				pick = v;
			}
		}
		if (pick == null) {
			ZFighterTales.tell(player, master, Component.translatable("jobs.jaymospowers.pupil.resting"));
			return true;
		}
		Pupil p = of(pick);
		Vec3 centre = player.position().add(master.position()).scale(0.5);
		BOUTS.put(player.getUUID(), new Bout(player.getUUID(), pick.getUUID(), master.getUUID(), centre, WIND + WIND_PER_LEVEL * p.level(), level.getGameTime()));
		ZFighterTales.tell(player, master, Component.translatable("jobs.jaymospowers.pupil.call", pick.getDisplayName()));
		pick.getNavigation().moveTo(player, 0.7);
		return true;
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		for (Iterator<Bout> it = BOUTS.values().iterator(); it.hasNext(); ) {
			Bout bout = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(bout.player);
			ServerLevel level = player == null ? null : player.level();
			Villager pupil = level != null && level.getEntity(bout.pupil) instanceof Villager v && v.isAlive() ? v : null;
			if (player == null || pupil == null || !player.isAlive()) {
				it.remove();
				continue;
			}
			String over = run(level, player, pupil, bout, now);
			if (over != null) {
				it.remove();
				finish(level, player, pupil, bout, over);
			}
		}
		if (now % 40 == 0) {
			proud(server, now);
		}
	}

	/** One tick of a bout; how it ended ("won", "lost") or null while it goes on. */
	private static @Nullable String run(ServerLevel level, ServerPlayer player, Villager pupil, Bout bout, long now) {
		Pupil p = of(pupil);
		if (p == null) {
			return "off";
		}
		switch (bout.phase) {
			case WALK -> {
				if (pupil.distanceTo(player) <= 3.0 || now - bout.at >= WALK_OVER) {
					if (pupil.distanceTo(player) > 6.0) {
						// slow getting there: set down a few steps behind you, out of sight, and they come round to face you
						Vec3 in = player.position().subtract(player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize().scale(3.0));
						pupil.snapTo(in.x, player.getY(), in.z, pupil.getYRot(), 0.0F);
					}
					bout.phase = Phase.GRACE;
					bout.at = now;
					ZFighterTales.tell(player, pupil, Component.translatable("jobs.jaymospowers.pupil.ready." + HABITS[p.habit()]));
				} else if (now % 20 == 0) {
					pupil.getNavigation().moveTo(player, 0.7);
				}
				return null;
			}
			case GRACE -> {
				still(pupil, player);
				if (now - bout.at >= GRACE) {
					bout.phase = Phase.FIGHT;
					bout.at = now;
					level.playSound(null, pupil.getX(), pupil.getY(), pupil.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.6F, 1.4F);
					if (p.habit() == KICK || p.habit() == FEINT) {
						startTell(level, pupil, bout, now);
					}
				}
				return null;
			}
			case FIGHT -> {
			}
		}
		if (!player.getMainHandItem().isEmpty()) {
			return "foul";
		}
		if (player.position().distanceTo(bout.centre) > RING) {
			return "out";
		}
		if (player.getHealth() <= YIELD_HEALTH) {
			return "lost";
		}
		if (bout.wind <= 0) {
			return "won";
		}
		if (now - bout.at >= LONGEST) {
			return player.getHealth() / player.getMaxHealth() * WIND >= bout.wind ? "won" : "lost";
		}
		player.sendOverlayMessage(Component.translatable("jobs.jaymospowers.pupil.wind", Math.max(0, bout.wind)));
		move(pupil, player, bout, now);
		// the tell (kick or feint) comes to its end
		if (bout.telling && now - bout.tell >= TELL) {
			bout.telling = false;
			pupil.setShiftKeyDown(false);
			if (bout.feinting) {
				bout.late = now;
			} else {
				boolean turned = player.isShiftKeyDown() || pupil.distanceTo(player) > REACH;
				blow(level, player, pupil, bout, POWER + 2 + p.level() / 2, turned, 0.9);
			}
		}
		if (bout.late >= 0 && now - bout.late >= FEINT_LATE) {
			bout.late = -1L;
			blow(level, player, pupil, bout, POWER + 1 + p.level() / 2, player.isShiftKeyDown() && level.getRandom().nextInt(100) < COVER_TURNS, 0.5);
		}
		if (!bout.telling && bout.late < 0 && (now - bout.at) % EXCHANGE == 0) {
			bout.exchanges++;
			if ((p.habit() == KICK && bout.exchanges % 4 == 0) || (p.habit() == FEINT && bout.exchanges % 3 == 0)) {
				startTell(level, pupil, bout, now);
			} else if (pupil.distanceTo(player) <= REACH && level.getRandom().nextFloat() < SWING_CHANCE && !(p.habit() == RUSH && bout.back >= 0)) {
				boolean turned = player.isShiftKeyDown() && level.getRandom().nextInt(100) < COVER_TURNS;
				int extra = p.habit() == RUSH && bout.exchanges > 1 && level.getRandom().nextBoolean() ? 1 : 0;
				blow(level, player, pupil, bout, POWER + extra + level.getRandom().nextInt(2), turned, 0.3);
			}
		}
		return null;
	}

	private static void startTell(ServerLevel level, Villager pupil, Bout bout, long now) {
		Pupil p = of(pupil);
		bout.telling = true;
		bout.feinting = p != null && p.habit() == FEINT;
		bout.tell = now;
		pupil.setShiftKeyDown(true);
		level.playSound(null, pupil.getX(), pupil.getY(), pupil.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.NEUTRAL, 0.8F, 0.6F);
	}

	/** They close on you (a Rush pupil backing off first after a blow), and never wander off on their own business. */
	private static void move(Villager pupil, ServerPlayer player, Bout bout, long now) {
		still(pupil, player);
		Pupil p = of(pupil);
		Vec3 to = player.position().subtract(pupil.position());
		double d = to.horizontalDistance();
		if (d < 1.0E-3) {
			return;
		}
		Vec3 dir = new Vec3(to.x / d, 0.0, to.z / d);
		if (p != null && p.habit() == RUSH && bout.back >= 0) {
			if (now - bout.back < BACK_OFF) {
				if (d < 4.0) {
					pupil.setDeltaMovement(-dir.x * 0.14, pupil.getDeltaMovement().y, -dir.z * 0.14);
				}
				return;
			}
			// the rush
			bout.back = -1L;
			pupil.setDeltaMovement(dir.x * 0.5, 0.15, dir.z * 0.5);
			pupil.needsSync = true;
			pupil.level().playSound(null, pupil.getX(), pupil.getY(), pupil.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.7F, 0.8F);
			return;
		}
		if (d > REACH * 0.8) {
			pupil.setDeltaMovement(dir.x * 0.12, pupil.getDeltaMovement().y, dir.z * 0.12);
		}
	}

	private static void still(Villager pupil, ServerPlayer player) {
		pupil.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		pupil.getNavigation().stop();
		pupil.getLookControl().setLookAt(player, 30.0F, 30.0F);
	}

	/** A pupil's blow of {@code power} on you, turned or landing, never taking you past where you're done. */
	private static void blow(ServerLevel level, ServerPlayer player, Villager pupil, Bout bout, int power, boolean turned, double push) {
		pupil.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Pupil p = of(pupil);
		if (p != null && p.habit() == RUSH) {
			bout.back = level.getGameTime();
		}
		if (turned) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.7F, 1.2F);
			return;
		}
		float hurt = Math.min(power, player.getHealth() - YIELD_HEALTH);
		if (hurt > 0.0F) {
			player.hurtServer(level, level.damageSources().mobAttack(pupil), hurt);
			if (player.isAlive() && player.getHealth() < YIELD_HEALTH) {
				player.setHealth(YIELD_HEALTH);
			}
		}
		Vec3 shove = player.position().subtract(pupil.position()).normalize().scale(push);
		player.push(shove.x, 0.1, shove.z);
		player.syncVelocity = true;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), power >= 3 ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_KNOCKBACK,
			SoundSource.NEUTRAL, 0.9F, 1.0F);
	}

	/** {@code player} throws a punch at their pupil ({@code charge} how wound up it was). */
	private static void punch(ServerPlayer player, Bout bout, float charge) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (bout.phase != Phase.FIGHT || now - bout.lastBlow < 6 || charge < 0.3F
			|| !(level.getEntity(bout.pupil) instanceof Villager pupil) || player.distanceTo(pupil) > REACH + 1.2) {
			return;
		}
		bout.lastBlow = now;
		Pupil p = of(pupil);
		int guard = GUARD + GUARD_PER_LEVEL * (p == null ? 0 : p.level());
		if (p != null && p.habit() == HIGH) {
			guard += player.isShiftKeyDown() ? HIGH_GUARD_LOW : HIGH_GUARD_STANDING;
		}
		if (bout.telling && !bout.feinting) {
			// caught winding up a kick: it lands, and spoils it
			guard = 0;
			bout.telling = false;
			pupil.setShiftKeyDown(false);
		}
		if (level.getRandom().nextInt(100) < guard) {
			pupil.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, pupil.getX(), pupil.getY(), pupil.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.7F, 1.2F);
			return;
		}
		int blow = charge >= 0.9F ? 3 : 2;
		bout.wind -= blow;
		if (p != null && p.habit() == RUSH) {
			bout.back = now;
		}
		Vec3 shove = pupil.position().subtract(player.position()).normalize().scale(0.25 + 0.1 * blow);
		pupil.push(shove.x, 0.1, shove.z);
		pupil.needsSync = true;
		level.playSound(null, pupil.getX(), pupil.getY(), pupil.getZ(), blow >= 3 ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_KNOCKBACK,
			SoundSource.NEUTRAL, 0.9F, 1.0F);
		level.sendParticles(ParticleTypes.CRIT, pupil.getX(), pupil.getY() + 1.4, pupil.getZ(), 4 + blow * 2, 0.2, 0.2, 0.2, 0.1);
	}

	private static void finish(ServerLevel level, ServerPlayer player, Villager pupil, Bout bout, String how) {
		pupil.setShiftKeyDown(false);
		Pupil p = of(pupil);
		LivingEntity master = level.getEntity(bout.master) instanceof LivingEntity m && m.isAlive() ? m : null;
		if (p == null || "off".equals(how)) {
			return;
		}
		long day = level.getGameTime() / DAY;
		if ("won".equals(how)) {
			pupil.setAttached(PUPIL, new Pupil(p.master(), p.habit(), Math.min(TOP_LEVEL, p.level() + 1), day, 0L, ""));
			ZFighterTales.tell(player, pupil, Component.translatable("jobs.jaymospowers.pupil.beaten." + HABITS[p.habit()]));
			if (master != null) {
				ZFighterTales.tell(player, master, Component.translatable("jobs.jaymospowers.pupil.nod"));
			}
			ZFighterSideQuests.pupilBeaten(player);
		} else {
			pupil.setAttached(PUPIL, new Pupil(p.master(), p.habit(), p.level(), p.beaten(), level.getGameTime() + PROUD_DAYS * DAY, player.getStringUUID()));
			ZFighterTales.tell(player, pupil, Component.translatable("jobs.jaymospowers.pupil.won." + how));
			if (master != null) {
				ZFighterTales.tell(player, master, Component.translatable("jobs.jaymospowers.pupil.laugh"));
				level.playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 0.8F);
			}
		}
	}

	/** A pupil who beat you lately says so when you pass (now and then). */
	private static void proud(MinecraftServer server, long now) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long said = PROUD_SAID.get(player.getUUID());
			if (said != null && now - said < PROUD_EVERY || busy(player)) {
				continue;
			}
			for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(8.0), v -> v.isAlive())) {
				Pupil p = of(v);
				if (p != null && p.proud() > now && p.rival().equals(player.getStringUUID())) {
					PROUD_SAID.put(player.getUUID(), now);
					ZFighterTales.tell(player, v, Component.translatable("jobs.jaymospowers.pupil.proud." + player.level().getRandom().nextInt(3)));
					break;
				}
			}
		}
	}
}
