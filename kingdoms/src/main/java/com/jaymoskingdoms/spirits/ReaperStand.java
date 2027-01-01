package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.fight.tactics.NpcStamina;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.night.undead.Thralls;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Reaper fights as the five do (Andy, 2026-12-08: "The reaper, thellasy and ambrose should fight like the stands do in this
 * mod", spirit-stands picks r1 to r8, and its share of the shared rows). From its Reach ({@link Reaper#FIGURE_STAGE}) it is
 * always at its keeper's side ({@link #out}): there is no calling it and no sending it off.
 * <ul>
 * <li><b>Its fight kit</b> (r1, r2): the one key still reads what you look at ({@link Reaper#key}); the strong strike is the
 * empty-hand left click in the command stance, a heavy slow scythe cut ({@link #STRIKE}, {@link #STRIKE_GAP}, {@link #REACH}),
 * and holding the click is the barrage, a whirling scythe ({@link SpiritPunch#rush}). Its cut meets another's strong strike in
 * a barrage clash, and its Grave Hand meets another's grab in the grab clash, against the five and other Reapers alike.</li>
 * <li><b>Stepping out, and who sees it</b> (b1, r3): in a fight the hooded figure steps a pace ahead and swings; anyone near
 * death sees it, and so does anything it strikes, for {@link #SEEN_TICKS} (a clash: as long as it lasts), through
 * {@link #SEEN}.</li>
 * <li><b>Grave Hand</b> (r4): the haul ends in a blow of the scythe's butt ({@link #HAUL_BLOW}) and the living are left
 * winded ({@link #WINDED_TICKS}: no sprint, slow swings).</li>
 * <li><b>Death's ground</b> (r6): a ring of grave-mist where you look ({@link #GROUND_RADIUS}, {@link #GROUND_TICKS}), off the
 * ] wheel; the living who cross its edge are chilled and slowed; standing in it its blows land {@link #GROUND_TIMES} as hard
 * and each corpse in it counts twice for the dead near by; it widens while you stand in it.</li>
 * <li><b>Stances</b> (b2, r7): command, guard and ready, as the five's. In the guard stance it goes after hostiles near you
 * and may finish a downed monster, but never a downed person by itself.</li>
 * <li><b>Its guard</b> (b6, r8): F held, its wing-arms close in front of you from the Wing-arms on, the scythe's shaft before
 * that ({@link SpiritStance#defend}); the free wing guard ({@link Reaper#dealt}) stays on top.</li>
 * </ul>
 * It is never drained for being out (it was never called): its strikes and arts cost mana as the five's do.
 */
public final class ReaperStand {
	/** The scythe's strong strike: its hurt, its rest (ticks), its reach (blocks), its throw. Varro's weight. */
	static final float STRIKE = 9.0F;
	static final int STRIKE_GAP = 26;
	public static final double REACH = 6.0;
	static final double KNOCK = 1.6;
	/** A stage of the Reaper counts as this many levels of a spirit (its blows' weight, the clash). */
	static final int LEVEL_PER_STAGE = 3;
	/** How long a living thing it struck sees it (ticks); and one locked with it in a clash. */
	public static final int SEEN_TICKS = 40;
	static final int CLASH_SEEN = 80;
	/** Grave Hand: the butt's blow, how long after the pull it lands (ticks), how near it must be by then; the winding (ticks). */
	static final float HAUL_BLOW = 7.0F;
	static final int HAUL_LANDS = 6, WINDED_TICKS = 40;
	static final double HAUL_NEAR = 4.0;
	/** The wound-up reap (r5): held this long it winds, this long it's full; its reach and hurt, wound a little and fully. */
	public static final int WIND_FROM = 10, WIND_FULL = 40;
	public static final double WIND_NEAR = 2.5, WIND_FAR = 5.0;
	public static final float WIND_LOW = 4.0F, WIND_HIGH = 9.0F;
	/** Death's ground: how far it's laid, its first radius and the most, how fast it widens (blocks a second), how long it lasts, its rest, its mana. */
	static final double GROUND_REACH = 12.0;
	static final float GROUND_RADIUS = 2.25F, GROUND_MOST = 4.5F, GROUND_GROW = 0.1F;
	static final int GROUND_TICKS = 240, GROUND_REST = 20 * 40;
	static final float GROUND_COST = 15.0F;
	/** Inside it: its blows' weight. Crossing it: the slow and the chill (ticks of frost, never enough to hurt). */
	public static final float GROUND_TIMES = 1.15F;
	static final int GROUND_SLOW = 60, GROUND_FROST = 120;
	/** How near a downed monster the guard stance finishes it (blocks). */
	static final double FINISH_RANGE = 5.0;

	/** Who a Reaper's figure shows to: the keeper whose Reaper it is, and until when. Synced only to the one who sees it. */
	public record Seen(int keeper, long until) {
		public static final StreamCodec<ByteBuf, Seen> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Seen::keeper,
			ByteBufCodecs.VAR_LONG, Seen::until, Seen::new);
	}

	/** On a living thing the Reaper struck, or locked with it: it sees that Reaper for a moment (r3). Not saved. */
	public static final AttachmentType<Seen> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("reaper_seen"),
		builder -> builder.syncWith(Seen.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** A Grave Hand's haul on its way: who, at what, when the butt lands. */
	private record Haul(UUID keeper, LivingEntity target, long lands) {
	}

	/** A Death's ground laid: where, how wide now, until when, and who stood inside it at the last look. */
	private static final class Ground {
		final ServerLevel level;
		final Vec3 at;
		float radius = GROUND_RADIUS;
		final long until;
		final Set<Integer> inside = new HashSet<>();

		Ground(ServerLevel level, Vec3 at, long until) {
			this.level = level;
			this.at = at;
			this.until = until;
		}

		boolean holds(Vec3 p) {
			double dx = p.x - this.at.x, dz = p.z - this.at.z;
			return dx * dx + dz * dz <= this.radius * this.radius && Math.abs(p.y - this.at.y) <= 2.5;
		}
	}

	private static final List<Haul> HAULS = new ArrayList<>();
	private static final Map<UUID, Ground> GROUNDS = new HashMap<>();
	/** When each keeper's cut, barrage and ground are ready (game time). */
	private static final Map<UUID, long[]> READY = new HashMap<>();

	private ReaperStand() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("reaper seen attachment: {}", SEEN);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HAULS.clear();
			GROUNDS.clear();
			READY.clear();
		});
	}

	static void forget(UUID id) {
		GROUNDS.remove(id);
		READY.remove(id);
		HAULS.removeIf(h -> h.keeper().equals(id));
	}

	// ---- reading it (both sides) ------------------------------------------------------------------------------------

	/** Whether {@code e} carries a Reaper grown to its Reach: it fights at their side as a stand. */
	public static boolean out(@Nullable Entity e) {
		return Reaper.stageOf(e) >= Reaper.FIGURE_STAGE;
	}

	/** {@code e}'s Reaper as a spirit's level (its blows' weight, its side in a clash). */
	public static int level(Entity e) {
		return Reaper.stageOf(e) * LEVEL_PER_STAGE;
	}

	/** How hard its blows land for its stage, as a spirit's do for its level ({@link Spirits#damageScale}). */
	public static float scale(Entity e) {
		return 1.0F + Spirits.LEVEL_DAMAGE * (Math.clamp(level(e), 1, Spirits.MAX_LEVEL) - 1);
	}

	/** Its strong strike's hurt for {@code player}. */
	static float damage(ServerPlayer player) {
		return STRIKE * scale(player);
	}

	/** Whether {@code viewer} sees {@code keeper}'s Reaper at {@code now} because it struck them. */
	public static boolean sees(Entity viewer, Entity keeper, long now) {
		Seen seen = viewer.getAttached(SEEN);
		return seen != null && seen.keeper() == keeper.getId() && now < seen.until();
	}

	/** Whether {@code player} can raise the ] wheel's Death's ground now (a Reaper from its Reach). */
	public static boolean groundOffered(Player player) {
		return out(player);
	}

	// ---- the key ----------------------------------------------------------------------------------------------------

	/** The spirit key and the stand keys, for a keeper of the Reaper ({@link Spirits}' dispatcher). */
	static void key(ServerPlayer player, int action, int held, boolean sneak) {
		switch (action) {
			case Spirits.SUMMON -> {
				if (SpiritClash.inClash(player)) {
					// (r1) locked in a grab clash, the key is its side's tap
					SpiritClash.tap(player);
				} else if (!sneak && out(player) && SpiritStance.effective(player) == SpiritStance.WORK) {
					// (r9) in the work stance the key carries and lays the dead
					SpiritWork.tap(player, null);
				} else {
					Reaper.key(player, sneak, held);
				}
			}
			case Spirits.STANCE -> {
				if (out(player)) {
					SpiritStance.cycle(player, null);
				}
			}
			case Spirits.SET_STANCE -> {
				if (out(player)) {
					SpiritStance.pick(player, held);
				}
			}
			case Spirits.JAB -> strike(player, held);
			case Spirits.GROUND -> ground(player);
			default -> {
			}
		}
	}

	private static long[] ready(ServerPlayer player) {
		return READY.computeIfAbsent(player.getUUID(), id -> new long[3]);
	}

	// ---- the strong strike and the barrage (r1, r2) -----------------------------------------------------------------

	/** The empty-hand left click, {@code held} ticks: a tap is the scythe's cut, a hold its barrage. Only in the command stance. */
	static void strike(ServerPlayer player, int held) {
		if (!out(player) || !(player.level() instanceof ServerLevel level) || !player.getMainHandItem().isEmpty()
			|| SpiritStance.effective(player) != SpiritStance.COMMAND || SpiritBarrage.busy(player) || SpiritClash.inClash(player)) {
			return;
		}
		long now = level.getGameTime();
		long[] ready = ready(player);
		if (held >= SpiritPunch.RUSH_HOLD) {
			if (now >= ready[1] && SpiritPunch.rush(player)) {
				ready[1] = now + SpiritPunch.RUSH_REST;
				ready[0] = now + STRIKE_GAP;
				Reaper.acted(player);
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.6F, 0.7F);
			}
			return;
		}
		if (now < ready[0] || !Mana.canPay(player, SpiritPunch.COST) || !Mana.pay(player, SpiritPunch.COST, Mana.HARM)) {
			return;
		}
		ready[0] = now + STRIKE_GAP;
		SpiritGrowth.spent(player, SpiritPunch.COST);
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle(), end = eye.add(look.scale(REACH));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		AABB box = player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0);
		EntityHitResult found = ProjectileUtil.getEntityHitResult(level, player, eye, end, box,
			e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !SpiritFoes.ally(player, l) && !Thralls.isThrall(l), 0.4F);
		LivingEntity target = found != null && found.getEntity() instanceof LivingEntity l ? l : SpiritPunch.figureIn(level, player, eye, end);
		Reaper.acted(player);
		Vec3 front = eye.add(look.scale(Math.min(2.0, REACH)));
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, front.x, front.y - 0.3, front.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.55F);
		if (target == null) {
			return;
		}
		float hurt = damage(player);
		if (!SpiritPunch.meets(level, player, target, hurt, KNOCK, look)) {
			SpiritPunch.land(level, player, target, hurt, KNOCK, look);
		}
	}

	/** A cut thrown by the Reaper itself at {@code target} (the guard stance's own, its blow back): {@code share} of the strike. */
	static void cut(ServerPlayer player, LivingEntity target, float share) {
		if (!(player.level() instanceof ServerLevel level) || !target.isAlive()) {
			return;
		}
		Vec3 look = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
		Reaper.acted(player);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 0.55F);
		landed(level, player, target, damage(player) * share, KNOCK * share, look.lengthSqr() < 1.0E-4 ? player.getLookAngle() : look.normalize());
	}

	/** Its cut lands on {@code target} ({@link SpiritPunch#land} hands the Reaper's here): the hurt, the throw, the smoke, the shake. */
	static void landed(ServerLevel level, ServerPlayer player, LivingEntity target, float damage, double knock, Vec3 look) {
		if (SpiritFoes.strike(level, player, target, damage)) {
			target.knockback(knock, -look.x, -look.z, SpiritFoes.source(level, player), 0.0F);
			target.syncVelocity = true;
		}
		seen(player, target, SEEN_TICKS);
		Vec3 hit = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, hit.x, hit.y, hit.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.5F), hit.x, hit.y, hit.z, 14, 0.3, 0.4, 0.3, 0.02);
		Fx.ring(level, target.position().add(0.0, 0.1, 0.0), SpiritPunch.RING_RADIUS, Reaper.RED);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PHANTOM_BITE, SoundSource.PLAYERS, 0.6F, 0.5F);
		PowersCompat.shake(player, SpiritPunch.SHAKE);
		if (target instanceof ServerPlayer struck) {
			PowersCompat.shake(struck, SpiritPunch.SHAKE * 2.0F);
		}
	}

	/** One beat of its barrage ({@link SpiritPunch}'s rushes): the scythe whirls in front of its keeper. */
	static void whirl(ServerLevel level, ServerPlayer player, double reach) {
		Reaper.acted(player);
		Vec3 front = player.getEyePosition().add(player.getLookAngle().scale(Math.min(2.0, reach)));
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, front.x, front.y - 0.3, front.z, 1, 0.3, 0.3, 0.3, 0.0);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.2F), front.x, front.y - 0.3, front.z, 3, 0.4, 0.3, 0.4, 0.01);
	}

	/** Locked in a clash with {@code with}: the scythe is out, and they see it as long as it lasts. */
	static void clashing(ServerPlayer player, @Nullable LivingEntity with) {
		Reaper.acted(player);
		if (with != null) {
			seen(player, with, CLASH_SEEN);
		}
	}

	/** {@code target} was struck by {@code keeper}'s Reaper: they see it for {@code ticks}. */
	public static void seen(ServerPlayer keeper, LivingEntity target, int ticks) {
		if (target == keeper || !(target instanceof Player)) {
			return;
		}
		long until = keeper.level().getGameTime() + ticks;
		Seen was = target.getAttached(SEEN);
		if (was == null || was.keeper() != keeper.getId() || was.until() < until - 10L) {
			target.setAttached(SEEN, new Seen(keeper.getId(), until));
		}
	}

	/** Whether a sweep all round its keeper passes {@code e} by (their pets, their people, their sworn). */
	public static boolean spares(ServerPlayer keeper, LivingEntity e) {
		return SpiritFoes.ally(keeper, e);
	}

	// ---- the guard, the dash (b6, b9, r8) ---------------------------------------------------------------------------

	/** Its guard took a blow, or its ready stance turned one: the wing-arms close (from the Wing-arms on), or the shaft blocks. */
	static void guarded(ServerLevel level, ServerPlayer player) {
		Reaper.acted(player);
		Vec3 at = SpiritStance.figureAt(player).add(0.0, 1.1, 0.0);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.4F), at.x, at.y, at.z, 10, 0.35, 0.5, 0.35, 0.01);
		boolean wings = Reaper.stageOf(player) >= Reaper.WINGS_STAGE;
		level.playSound(null, player.getX(), player.getY(), player.getZ(), wings ? SoundEvents.PHANTOM_FLAP : SoundEvents.WOOD_HIT, SoundSource.PLAYERS,
			0.9F, wings ? 0.6F : 0.8F);
	}

	/** It pulled its keeper through a dash, or threw them into a leap (b9): smoke where they went from. */
	static void carried(ServerLevel level, ServerPlayer player, boolean leap) {
		Reaper.acted(player);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.5F), player.getX(), player.getY() + 0.6, player.getZ(), 12, 0.4, 0.3, 0.4, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, leap ? 0.7F : 0.45F, 0.7F);
	}

	// ---- every tick -------------------------------------------------------------------------------------------------

	/** Every tick for each keeper of a Reaper ({@link Reaper}'s tick): the fight, the guard key, the guard stance. */
	public static void tick(ServerPlayer player, long now) {
		if (!out(player)) {
			lost(player);
			return;
		}
		SpiritStance.Keep keep = SpiritStance.stand(player, now);
		int stance = SpiritStance.stance(player);
		if (keep.guardWas && stance == SpiritStance.READY && now % 20L == 0L) {
			SpiritStance.refill(player, SpiritStance.READY_REFILL);
		}
		if (stance == SpiritStance.GUARD && (now + player.getId()) % Spirits.THINK_EVERY == 0L) {
			think(player, now);
		}
	}

	/** It no longer stands at their side (none, or not yet at its Reach): nothing of its stance shows. */
	public static void lost(ServerPlayer player) {
		Integer bits = player.getAttached(SpiritStance.STANCE);
		if (bits != null && (bits & ~SpiritStance.KIND_MASK) != 0) {
			SpiritStance.putAway(player);
		}
	}

	/** The guard stance (r7): its own cut at the nearest hostile; a downed monster near, it finishes; a downed person, never. */
	private static void think(ServerPlayer player, long now) {
		if (!(player.level() instanceof ServerLevel level) || SpiritBarrage.busy(player) || SpiritClash.inClash(player)) {
			return;
		}
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FINISH_RANGE),
			m -> m.isAlive() && m instanceof Enemy && Downed.isDowned(m) && !Reaper.person(m) && !Thralls.isThrall(m))) {
			if (Reaper.reapDowned(player, mob)) {
				return;
			}
		}
		float cost = SpiritPunch.COST * SpiritStance.GUARD_COST;
		if (!Mana.canPay(player, cost + Spirits.ACT_FLOOR)) {
			return;
		}
		LivingEntity foe = SpiritStance.guardFoe(player, now, Math.round(STRIKE_GAP * SpiritStance.GUARD_SLOW));
		if (foe != null && Downed.isDowned(foe)) {
			// (a downed foe is left to the reaping above, or to its keeper's own hand)
			return;
		}
		if (foe != null && Mana.pay(player, cost, Mana.HARM)) {
			cut(player, foe, 1.0F);
		}
	}

	// ---- Grave Hand's haul (r4) -------------------------------------------------------------------------------------

	/**
	 * The Grave Hand has {@code target} on its way in: the scythe's butt meets it {@link #HAUL_LANDS} ticks on. A keeper hauled
	 * may answer with a grab of their own: the two lock in the grab clash.
	 */
	public static void haul(ServerPlayer player, LivingEntity target) {
		HAULS.add(new Haul(player.getUUID(), target, player.level().getGameTime() + HAUL_LANDS));
		seen(player, target, SEEN_TICKS);
		if (target instanceof ServerPlayer other && SpiritStance.fights(other)) {
			SpiritClash.noteGrab(player, other);
		}
	}

	/** Every tick ({@link Reaper}'s): hauls that have arrived take the butt; Death's grounds hold, chill and widen. */
	public static void serverTick(MinecraftServer server) {
		if (!HAULS.isEmpty()) {
			for (Iterator<Haul> it = HAULS.iterator(); it.hasNext();) {
				Haul h = it.next();
				if (!(h.target().level() instanceof ServerLevel level) || level.getGameTime() < h.lands()) {
					if (h.target().isRemoved()) {
						it.remove();
					}
					continue;
				}
				it.remove();
				ServerPlayer keeper = server.getPlayerList().getPlayer(h.keeper());
				if (keeper != null && keeper.level() == level && !SpiritClash.inClash(keeper)) {
					butt(level, keeper, h.target());
				}
			}
		}
		if (!GROUNDS.isEmpty()) {
			GROUNDS.entrySet().removeIf(e -> groundTick(server, e.getKey(), e.getValue()));
		}
	}

	/** The scythe's butt: a real blow on what the hand hauled in, and the living left winded. */
	private static void butt(ServerLevel level, ServerPlayer keeper, LivingEntity target) {
		if (!target.isAlive() || target.distanceTo(keeper) > HAUL_NEAR + target.getBbWidth()) {
			return;
		}
		Reaper.acted(keeper);
		Vec3 look = target.position().subtract(keeper.position());
		if (SpiritFoes.strike(level, keeper, target, HAUL_BLOW) && target.isAlive()) {
			winded(target);
		}
		seen(keeper, target, SEEN_TICKS);
		Vec3 hit = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 8, 0.2, 0.3, 0.2, 0.2);
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.2F), hit.x, hit.y, hit.z, 8, 0.3, 0.3, 0.3, 0.01);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		if (look.lengthSqr() > 1.0E-4) {
			target.knockback(0.3, -look.x, -look.z, SpiritFoes.source(level, keeper), 0.0F);
			target.syncVelocity = true;
		}
	}

	/** Winded (r4): no sprint and slow swings for {@link #WINDED_TICKS}. A player's stamina row is emptied; a runner's wind is spent. */
	private static void winded(LivingEntity target) {
		target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, WINDED_TICKS, 1, false, true, true));
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WINDED_TICKS, 0, false, true, true));
		if (target instanceof ServerPlayer player) {
			player.setSprinting(false);
			PowersCompat.wind(player, 20.0F);
		} else if (target instanceof Mob mob) {
			NpcStamina.spend(mob, NpcStamina.MAX);
		}
	}

	// ---- Death's ground (r6) ----------------------------------------------------------------------------------------

	/** The ] wheel's Death's ground: a ring of grave-mist laid where {@code player} looks. */
	static void ground(ServerPlayer player) {
		if (!out(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		long[] ready = ready(player);
		if (now < ready[2]) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.restoration.cooldown",
				Component.translatable("message.jaymoskingdoms.reaper.move.ground"), (ready[2] - now + 19L) / 20L));
			return;
		}
		if (!Mana.pay(player, GROUND_COST, Mana.HARM)) {
			return;
		}
		SpiritGrowth.spent(player, GROUND_COST);
		SpiritGrowth.deed(player, SpiritGrowth.ARTS, SpiritGrowth.CAST);
		ready[2] = now + GROUND_REST;
		Vec3 eye = player.getEyePosition();
		HitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(GROUND_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.MISS ? player.position() : hit.getLocation();
		Ground ground = new Ground(level, new Vec3(at.x, Math.floor(at.y + 0.01), at.z), now + GROUND_TICKS);
		GROUNDS.put(player.getUUID(), ground);
		Reaper.acted(player);
		Fx.sigil(level, ground.at.add(0.0, 0.05, 0.0), ground.radius * 2.0F, Reaper.RED, 24);
		level.playSound(null, ground.at.x, ground.at.y, ground.at.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2F, 0.5F);
		level.playSound(null, ground.at.x, ground.at.y, ground.at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.5F);
	}

	/** One tick of a Death's ground; true when it's gone. */
	private static boolean groundTick(MinecraftServer server, UUID id, Ground g) {
		ServerPlayer keeper = server.getPlayerList().getPlayer(id);
		long now = g.level.getGameTime();
		if (keeper == null || keeper.level() != g.level || now >= g.until || !out(keeper)) {
			return true;
		}
		if (now % 5L != 0L) {
			return false;
		}
		// the mist round its edge, and the marks under it
		for (int i = 0; i < 10; i++) {
			double a = g.level.getRandom().nextDouble() * Math.PI * 2.0;
			g.level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.6F), g.at.x + Math.cos(a) * g.radius, g.at.y + 0.3, g.at.z + Math.sin(a) * g.radius, 1, 0.1, 0.2,
				0.1, 0.005);
		}
		if (now % 20L == 0L) {
			Fx.sigil(g.level, g.at.add(0.0, 0.05, 0.0), g.radius * 2.0F, Reaper.RED, 24);
			if (g.holds(keeper.position()) && g.radius < GROUND_MOST) {
				// it widens while its keeper stands in it
				g.radius = Math.min(GROUND_MOST, g.radius + GROUND_GROW);
			}
		}
		// the living who cross its edge, in or out, are chilled and slowed
		Set<Integer> inNow = new HashSet<>();
		double r = g.radius + 2.0;
		for (LivingEntity e : g.level.getEntitiesOfClass(LivingEntity.class, new AABB(g.at.x - r, g.at.y - 3.0, g.at.z - r, g.at.x + r, g.at.y + 3.0, g.at.z + r),
			e -> e.isAlive() && e != keeper && !e.isSpectator() && !SpiritFoes.ally(keeper, e) && !Thralls.isThrall(e))) {
			boolean in = g.holds(e.position());
			if (in) {
				inNow.add(e.getId());
			}
			if (in != g.inside.contains(e.getId())) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, GROUND_SLOW, 1, false, true, true), keeper);
				e.setTicksFrozen(Math.max(e.getTicksFrozen(), Math.min(GROUND_FROST, e.getTicksRequiredToFreeze() - 1)));
				g.level.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY() + 1.0, e.getZ(), 6, 0.3, 0.5, 0.3, 0.02);
			}
		}
		g.inside.clear();
		g.inside.addAll(inNow);
		return false;
	}

	/** Whether {@code player} stands in their own Death's ground (its blows land harder). */
	public static boolean inGround(LivingEntity player) {
		Ground g = GROUNDS.get(player.getUUID());
		return g != null && g.level == player.level() && g.holds(player.position());
	}

	/** Whether {@code at} is inside {@code player}'s Death's ground (a corpse there counts twice). */
	public static boolean inGround(ServerPlayer player, Vec3 at) {
		Ground g = GROUNDS.get(player.getUUID());
		return g != null && g.level == player.level() && g.holds(at);
	}

	// ---- growth ------------------------------------------------------------------------------------------------------

	/** {@code player}'s Reaper had a kill (g3: it grows by blows and kills). */
	public static void killed(ServerPlayer player, LivingEntity victim) {
		if (out(player) && !(victim instanceof Player) && (victim instanceof Enemy || victim instanceof Mob mob && mob.getTarget() == player)) {
			SpiritGrowth.deed(player, SpiritGrowth.STRIKE, SpiritGrowth.KILL);
		}
	}

	/** One of its arts was used (Grave Hand, Reap, Harvest): its arts grow. */
	public static void art(ServerPlayer player) {
		if (out(player)) {
			SpiritGrowth.deed(player, SpiritGrowth.ARTS, SpiritGrowth.CAST);
		}
	}
}
