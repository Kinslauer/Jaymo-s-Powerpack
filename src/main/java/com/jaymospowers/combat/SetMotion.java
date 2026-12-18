package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How the hammer and axe sets' blows move you, and the slam's weight (Andy's Spirit of Fight picks m1, m2, m3 and m6,
 * 2026-12-18), read from their clips' timelines and played at the blow's own pace ({@code HammerSet#paced}):
 * <ul>
 * <li><b>Steps (m3)</b>: each blow steps you in as it lands, the axe's three cuts on each cut; the slam and the whirlwind
 * carry you forward over their wind-up or their turns. Holding S or Shift keeps you where you stand (Andy's note).</li>
 * <li><b>The slam's hop (m2)</b>: the hammer's slam hops you about a block forward, and from the hop to the blow you can't
 * turn ({@link TurnLock}, your client holds the view's turn). A dash still cuts the wind-up, as any blow's.</li>
 * <li><b>The slam's ring (m1)</b>: where the head comes down, everyone in the fight within {@link #RING} blocks (not the one
 * it landed on, not your own side or a bystander, {@code StrayBlows#fighting}) takes {@link #RING_SHARE} of the blow and
 * stumbles. Hammers only: the axe's blows stay on the one they meet.</li>
 * <li><b>The slam's feel (m6)</b>: a ring of the ground's dust that size, a dust wave running out ahead along the ground,
 * a gust of air at the head, and a bigger shake.</li>
 * </ul>
 */
public final class SetMotion {
	// ===== the knobs ================================================================================================
	/** Their step ({@code moveRelative}, forward) read as a push of this share of it a tick: 0.3 steps about a third of a block. */
	static final double STEP_SCALE = 0.5;
	/** Their carry ({@code startRelativeMove}) read as this share of it in blocks a tick. */
	static final double CARRY_SCALE = 0.3;
	/** The slam's ring: how far round where the head lands (blocks), the share of the blow it lands, how hard they stumble. */
	public static final double RING = 2.5;
	public static final float RING_SHARE = 0.5F, RING_STUMBLE = 0.8F;
	/** Where the hammer's head comes down: this far ahead of you at most (blocks). */
	static final double HEAD_AHEAD = 1.8;
	/** The slam's shake (degrees at its peak) and how far it's felt (blocks). */
	static final float SLAM_SHAKE = 5.0F;
	static final double SHAKE_RANGE = 14.0;
	/** The dust wave: how far it runs out (blocks), how far each tick. */
	static final double WAVE_LENGTH = 4.5, WAVE_STEP = 0.75;
	// ================================================================================================================

	/** A set blow's motion, in their ticks (scaled by the blow's pace): its step as it lands, a carry over a window, a hop. */
	record Motion(float step, float carry, float carryFrom, float carryTo, float hopAt, float hopUp, float hopAlong) {
		static Motion step(float step) {
			return new Motion(step, 0.0F, 0.0F, 0.0F, -1.0F, 0.0F, 0.0F);
		}
	}

	/** From the clips' timelines ({@code sof.moveRelative}, {@code startRelativeMove}), by clip. */
	private static final Map<String, Motion> MOTIONS = Map.ofEntries(
		Map.entry(HammerSet.CHOP.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.RAM.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.SWIPE.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.OVERHEAD.clip(), Motion.step(0.3F)),
		// (0.04 s to 0.5 s carried at 0.15, then the hop: up 0.2, on 0.75)
		Map.entry(HammerSet.SLAM.clip(), new Motion(0.0F, 0.15F, 0.83F, 10.0F, 10.0F, 0.2F, 0.75F)),
		// (carried at 0.5 from 0.875 s to 1.75 s, through its turns)
		Map.entry(HammerSet.WHIRL.clip(), new Motion(0.0F, 0.5F, 17.5F, 35.0F, -1.0F, 0.0F, 0.0F)),
		Map.entry(HammerSet.HAMMER_SPRINT.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.HAMMER_JUMP.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.AXE_CHOP.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.AXE_OVERHEAD.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.AXE_CUTS.clip(), Motion.step(0.3F)),
		Map.entry(HammerSet.AXE_SPRINT.clip(), Motion.step(0.5F)),
		Map.entry(HammerSet.AXE_JUMP.clip(), Motion.step(0.25F)));

	/** A set blow under way: when it started (the fight's clock), its swing, its pace, when it lands (ticks in), and whether it has hopped. */
	private static final class Plan {
		final long start;
		final HammerSet.Swing swing;
		final Motion motion;
		final float pace;
		final int impact;
		boolean hopped;

		Plan(long start, HammerSet.Swing swing, Motion motion, float pace, int impact) {
			this.start = start;
			this.swing = swing;
			this.motion = motion;
			this.pace = pace;
			this.impact = impact;
		}
	}

	private static final Map<UUID, Plan> PLANS = new HashMap<>();

	/** A dust wave running out from the slam: where it starts, which way, and the game tick it started. */
	private record Wave(ServerLevel level, Vec3 from, Vec3 dir, long at) {
	}

	private static final List<Wave> WAVES = new ArrayList<>();

	/** Server to client: hold your view's turn for {@code ticks} (the slam's hop to its blow). */
	public record TurnLock(int ticks) implements CustomPacketPayload {
		public static final Type<TurnLock> TYPE = new Type<>(JaymosPowers.id("turn_lock"));
		public static final StreamCodec<ByteBuf, TurnLock> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, TurnLock::ticks, TurnLock::new);

		@Override
		public Type<TurnLock> type() {
			return TYPE;
		}
	}

	private SetMotion() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(TurnLock.TYPE, TurnLock.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(SetMotion::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PLANS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLANS.clear();
			WAVES.clear();
		});
	}

	/** {@code StringEngine.retime}: {@code swing} of a set starts now on {@code player}, landing {@code impact} ticks in, at {@code pace}. */
	public static void started(ServerPlayer player, HammerSet.Swing swing, int impact, float pace) {
		Motion motion = MOTIONS.get(swing.clip());
		if (motion == null) {
			PLANS.remove(player.getUUID());
			return;
		}
		PLANS.put(player.getUUID(), new Plan(Fighting.blowStart(player), swing, motion, pace, impact));
	}

	/** {@code StringEngine.land}, and each further turn: the blow steps you in (not the sprint's: that run carries you itself). */
	public static void stepped(ServerPlayer player, HammerSet.Swing swing) {
		Motion motion = MOTIONS.get(swing.clip());
		if (motion == null || motion.step() <= 0.0F || stays(player)) {
			return;
		}
		push(player, forward(player).scale(motion.step() * STEP_SCALE), 0.0);
	}

	/** Whether {@code player} keeps their place: S or Shift held (Andy's m3 note). */
	static boolean stays(ServerPlayer player) {
		return player.isShiftKeyDown() || player.getLastClientInput().backward();
	}

	private static void tick(MinecraftServer server) {
		if (!PLANS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Plan>> it = PLANS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Plan> entry = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
				Plan plan = entry.getValue();
				long going = player == null ? Long.MIN_VALUE : Fighting.blowStart(player);
				long t = player == null ? 0L : Fighting.clashNow(player) - plan.start;
				// (a blow is under way till it lands: cut short before then, or another started since, it carries no further)
				if (player == null || !player.isAlive() || going != Long.MIN_VALUE && going != plan.start
					|| going == Long.MIN_VALUE && t < plan.impact) {
					it.remove();
					continue;
				}
				Motion m = plan.motion;
				if (m.carry() > 0.0F && t >= m.carryFrom() * plan.pace && t < m.carryTo() * plan.pace && player.onGround() && !stays(player)) {
					// (carried along: the same ground covered whatever the pace)
					push(player, forward(player).scale(m.carry() * CARRY_SCALE / plan.pace), 0.0);
				}
				if (m.hopAt() >= 0.0F && !plan.hopped && t >= m.hopAt() * plan.pace && t < plan.impact) {
					plan.hopped = true;
					if (!stays(player) && player.onGround()) {
						push(player, forward(player).scale(m.hopAlong() * STEP_SCALE), m.hopUp() * STEP_SCALE * 2.0);
					}
					// (from the hop to the blow, the view can't turn)
					if (ServerPlayNetworking.canSend(player, TurnLock.TYPE)) {
						ServerPlayNetworking.send(player, new TurnLock((int) Math.max(1L, plan.impact - t)));
					}
				}
				if (t > m.carryTo() * plan.pace && t > plan.impact) {
					it.remove();
				}
			}
		}
		if (!WAVES.isEmpty()) {
			long now = server.overworld().getGameTime();
			for (Iterator<Wave> it = WAVES.iterator(); it.hasNext();) {
				Wave wave = it.next();
				double along = (now - wave.at()) * WAVE_STEP;
				if (along > WAVE_LENGTH) {
					it.remove();
					continue;
				}
				Vec3 at = wave.from().add(wave.dir().scale(along));
				BlockState ground = ground(wave.level(), at);
				if (ground != null) {
					wave.level().sendParticles(new BlockParticleOption(ParticleTypes.DUST_PILLAR, ground), at.x, at.y + 0.1, at.z, 6, 0.35, 0.05, 0.35, 0.15);
				}
			}
		}
	}

	/**
	 * The hammer's slam landed ({@code StringEngine.land}) for {@code damage} on whom it met ({@code struck}): its ring (m1)
	 * and its feel (m6). {@code variant}: the blow's place in the string, for its damage.
	 */
	public static void slammed(ServerPlayer player, List<LivingEntity> struck, int variant) {
		ServerLevel level = player.level();
		Vec3 fwd = forward(player);
		double ahead = Math.min(HEAD_AHEAD, Math.max(1.0, player.entityInteractionRange() - 1.0));
		Vec3 head = player.position().add(fwd.scale(ahead));
		// (m1) the ring: everyone in the fight round where the head lands, but the one it landed on
		DamageSource source = player.damageSources().playerAttack(player);
		float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(head, head).inflate(RING, 1.5, RING),
			e -> e != player && e.isAlive() && !struck.contains(e) && !player.isAlliedTo(e) && StrayBlows.fighting(player, e)
				&& e.position().distanceToSqr(head.x, e.getY(), head.z) <= RING * RING && Math.abs(e.getY() - head.y) <= 1.5)) {
			float damage = Fighting.blowDamage(player, e, variant, base) * RING_SHARE;
			e.setInvulnerableTime(0);
			if (e.hurtServer(level, source, damage)) {
				Stagger.stagger(level, e, player, head, RING_STUMBLE, com.jaymospowers.core.HitReactions.side(e, head));
			}
		}
		// (m6) the dust ring that size, the wave running on ahead, a gust at the head, a bigger shake
		BlockState ground = ground(level, head);
		if (ground != null) {
			BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, ground);
			for (int i = 0; i < 28; i++) {
				double a = i * Mth.TWO_PI / 28.0;
				level.sendParticles(dust, head.x + Math.cos(a) * RING, head.y + 0.1, head.z + Math.sin(a) * RING, 2, 0.1, 0.05, 0.1, 0.05);
			}
			level.sendParticles(new BlockParticleOption(ParticleTypes.DUST_PILLAR, ground), head.x, head.y + 0.1, head.z, 18, 0.6, 0.05, 0.6, 0.2);
		}
		WAVES.add(new Wave(level, head, fwd, level.getGameTime()));
		level.sendParticles(ParticleTypes.GUST, head.x, head.y + 0.4, head.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, head.x, head.y + 0.2, head.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, head.x, head.y, head.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 0.8F, 0.9F);
		Shakes.heavy(player, head, SHAKE_RANGE, SLAM_SHAKE);
	}

	/** The block under {@code at} (or a step below it), or null for air. */
	private static @Nullable BlockState ground(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at.x, at.y - 0.2, at.z);
		for (int i = 0; i < 2; i++) {
			BlockState state = level.getBlockState(pos.below(i));
			if (!state.isAir()) {
				return state;
			}
		}
		return null;
	}

	/** Where {@code player} faces, flat on the ground. */
	private static Vec3 forward(ServerPlayer player) {
		return Vec3.directionFromRotation(0.0F, player.getYRot()).normalize();
	}

	private static void push(ServerPlayer player, Vec3 along, double up) {
		Vec3 v = player.getDeltaMovement();
		Vec3 motion = new Vec3(along.x, up > 0.0 ? up : Math.min(0.0, v.y), along.z);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}
}
