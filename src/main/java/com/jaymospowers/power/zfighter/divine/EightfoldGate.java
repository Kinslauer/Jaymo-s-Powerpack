package com.jaymospowers.power.zfighter.divine;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.divine.DivineSense;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import com.jaymospowers.power.gravity.GravityPower;
import io.netty.buffer.ByteBuf;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The <b>Eightfold Gate</b>, a Divine-born Z Fighter's god-tier ultimate (Andy's pick, 2026-12-27, after God Wand's Silent Gate; "their
 * eight signs, written across the sky"): for one ascended, at the last rank ({@link GodTier}). Their eight signs open overhead, each with
 * its own ring of circles ({@link #CIRCLES} in all), and for eight seconds a beam comes down out of one or another of them onto whatever is
 * hostile below. Then all eight pour into one golden beam where they look; C brings it down early.
 * <ul>
 * <li>Only what is hostile is struck: a monster, whatever is after a player, another player who can be hurt. A cow below is safe.</li>
 * <li>A foe alone takes {@link #BEAM_DAMAGE} from every volley; in a crowd the beams are shared round. With the last one, 120 in all to
 * one who stands through everything: twice the Meteor.</li>
 * <li>With nothing under the look, the last beam finds the strongest foe itself.</li>
 * </ul>
 *
 * <p>Cost: one record a caster, synced as it opens and as the last beam goes; foes looked for, and at most {@link #VOLLEY} beams sent,
 * every {@link #EVERY} ticks. The signs are drawn by each client alone ({@code EightfoldGateRenderer}). The code is our own.
 */
public final class EightfoldGate {
	// ---- tuning ----
	/** The eight signs, the small circles round each, and all of them. */
	public static final int SIGNS = 8, ROUND = 9, CIRCLES = SIGNS * (1 + ROUND);
	public static final double HEIGHT = 34.0, SPREAD = 27.0, ROUND_SPREAD = 8.0;
	/** How far from the caster's place a foe is still under it. */
	static final double REACH = 48.0;
	/** Ticks: the signs are written, the beams are done, and the last one goes by itself. */
	public static final int WRITTEN = 40, DONE = WRITTEN + 160, WAIT = DONE + 60;
	static final int EVERY = 8, VOLLEY = 8;
	static final float BEAM_DAMAGE = 3.0F, LAST_DAMAGE = 60.0F;
	/** The last beam: gathering, standing, and all gone; how wide it is, and how far out it still hurts. */
	public static final int GATHER = 16, STANDS = GATHER + 30, OVER = STANDS + 14;
	public static final double LAST_WIDE = 7.0, LAST_REACH = 14.0;
	static final double CRATER = 9.0;
	private static final double LEASH = 40.0;
	private static final int FILM_TICKS = 60;
	public static final int GOLD = 0xF2D26B, PALE = 0xFFF6DC;

	/** One open: since when, where, the seed, and the last beam (the tick since the start, or -1) and its place. */
	public record Gate(long start, Vec3 at, int seed, int last, Vec3 to) {
		static final StreamCodec<ByteBuf, Gate> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Gate::start,
			Vec3.STREAM_CODEC, Gate::at,
			ByteBufCodecs.INT, Gate::seed,
			ByteBufCodecs.INT, Gate::last,
			Vec3.STREAM_CODEC, Gate::to,
			Gate::new);

		/** Where circle {@code k} hangs: every tenth is one of the eight signs, the rest go round it. */
		public Vec3 circle(int k) {
			int sign = k / (ROUND + 1), round = k % (ROUND + 1);
			double turn = sign * Math.PI * 2.0 / SIGNS, x = Math.cos(turn) * SPREAD, z = Math.sin(turn) * SPREAD, y = HEIGHT;
			if (round > 0) {
				double a = turn + round * Math.PI * 2.0 / ROUND;
				x += Math.cos(a) * ROUND_SPREAD;
				z += Math.sin(a) * ROUND_SPREAD;
				y += 1.5 * Math.sin(a * 2.0 + sign);
			}
			return this.at.add(x, y, z);
		}
	}

	public static final AttachmentType<Gate> GATE = AttachmentRegistry.create(JaymosPowers.id("eightfold_gate"),
		builder -> builder.syncWith(Gate.STREAM_CODEC, AttachmentSyncPredicate.all()));

	public static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("eightfold_gate", "power.jaymospowers.zfighter.eightfold_gate.name",
		player -> DivineSense.is(player) && Fate.isAscended(player) && Mastery.rank(player) >= Training.RANKS,
		EightfoldGate::busy, GOLD, 0.0, 8.0, EightfoldGate::open));

	private static final Map<UUID, Map<UUID, Float>> TAKEN = new HashMap<>();

	private EightfoldGate() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> TAKEN.clear());
	}

	public static boolean busy(Player player) {
		return player.hasAttached(GATE);
	}

	/** C while it is open: the last beam, now. */
	public static void press(ServerPlayer player) {
		Gate gate = player.getAttached(GATE);
		if (gate != null && gate.last() < 0 && player.level().getGameTime() - gate.start() >= WRITTEN) {
			last(player, gate);
		}
	}

	private static void open(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		player.setAttached(GATE, new Gate(level.getGameTime(), at, player.getRandom().nextInt(), -1, Vec3.ZERO));
		TAKEN.put(player.getUUID(), new HashMap<>());
		if (first) {
			UltimateFilm.play(player, UltimateFilm.SKYWARD, FILM_TICKS, 64.0);
		}
		MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), 6.0F, GOLD, WRITTEN * 2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 6.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 5.0F, 0.5F);
	}

	/** Every tick for the caster, while it is open. */
	public static void tick(ServerPlayer player) {
		Gate gate = player.getAttached(GATE);
		if (gate == null) {
			return;
		}
		ServerLevel level = player.level();
		Map<UUID, Float> taken = TAKEN.get(player.getUUID());
		int t = (int)(level.getGameTime() - gate.start());
		if (taken == null || t < 0 || !player.isAlive() || gate.last() >= 0 && t - gate.last() >= OVER) {
			lost(player);
			return;
		}
		if (gate.last() >= 0) {
			if (t - gate.last() == GATHER) {
				judge(player, level, gate, taken);
			}
			return;
		}
		if (t < WRITTEN) {
			if (t % 5 == 0) {
				// each sign as it is written sounds its own note
				Vec3 at = gate.at();
				level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 5.0F, 0.5F + 0.125F * (t / 5));
			}
			return;
		}
		if (t >= WAIT || player.position().distanceToSqr(gate.at()) > (REACH + LEASH) * (REACH + LEASH)) {
			last(player, gate);
			return;
		}
		if (t < DONE && (t - WRITTEN) % EVERY == 0) {
			volley(player, level, gate, taken);
		}
	}

	/** Hostile: a monster, whatever is after a player, or a player who can be hurt. */
	static boolean hostile(ServerPlayer player, LivingEntity e) {
		return (e instanceof Enemy || e instanceof Player || e instanceof Mob mob && mob.getTarget() instanceof Player) && !GodTier.spared(player, e);
	}

	private static List<LivingEntity> foes(ServerPlayer player, ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at.x - REACH, at.y - 24.0, at.z - REACH, at.x + REACH, at.y + HEIGHT, at.z + REACH), e -> {
			double dx = e.getX() - at.x, dz = e.getZ() - at.z;
			return dx * dx + dz * dz <= REACH * REACH && hostile(player, e);
		});
	}

	private static void volley(ServerPlayer player, ServerLevel level, Gate gate, Map<UUID, Float> taken) {
		List<LivingEntity> foes = foes(player, level, gate.at());
		if (foes.isEmpty()) {
			return;
		}
		RandomSource random = player.getRandom();
		int from = random.nextInt(foes.size());
		for (int n = 0; n < Math.min(VOLLEY, foes.size()); n++) {
			LivingEntity foe = foes.get((from + n) % foes.size());
			Vec3 middle = foe.getBoundingBox().getCenter(), source = gate.circle(random.nextInt(CIRCLES));
			MagicFx.beam(level, source, middle, 0.35F, GOLD, 7);
			MagicFx.ring(level, foe.position().add(0.0, 0.1, 0.0), 1.8F, PALE);
			GodTier.harm(player, level, foe, BEAM_DAMAGE, GodTier.PLAYER_MOST, taken, null);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.5F, 1.4F + random.nextFloat() * 0.4F);
	}

	private static void last(ServerPlayer player, Gate gate) {
		ServerLevel level = player.level();
		Vec3 to = GravityPower.aimPoint(player, REACH);
		List<LivingEntity> foes = foes(player, level, gate.at());
		boolean aimed = false;
		for (LivingEntity foe : foes) {
			if (foe.position().distanceToSqr(to) <= LAST_WIDE * LAST_WIDE) {
				aimed = true;
				break;
			}
		}
		if (!aimed && !foes.isEmpty()) {
			to = foes.stream().max(Comparator.comparingDouble(LivingEntity::getHealth)).get().position();
		}
		player.setAttached(GATE, new Gate(gate.start(), gate.at(), gate.seed(), (int)(level.getGameTime() - gate.start()), to));
		level.playSound(null, to.x, to.y, to.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 6.0F, 0.5F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 6.0F, 1.4F);
	}

	private static void judge(ServerPlayer player, ServerLevel level, Gate gate, Map<UUID, Float> taken) {
		Vec3 to = gate.to();
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(to.x - LAST_REACH, to.y - 10.0, to.z - LAST_REACH, to.x + LAST_REACH, to.y + HEIGHT, to.z + LAST_REACH),
			e -> hostile(player, e))) {
			double dx = foe.getX() - to.x, dz = foe.getZ() - to.z;
			GodTier.harm(player, level, foe, damage(Math.sqrt(dx * dx + dz * dz)), GodTier.PLAYER_MOST, taken, null);
		}
		GravityMeteorCrater.dig(level, player, to, CRATER, 0, true);
		MagicFx.blast(level, to.add(0.0, 1.0, 0.0), 9.0F, PALE, 14);
		MagicFx.ring(level, to.add(0.0, 0.5, 0.0), null, (float)LAST_REACH * 1.6F, GOLD, 16);
		Shakes.around(level, to, 96.0, 8.0F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 8.0F, 0.6F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 8.0F, 0.5F);
	}

	/** What the last beam does {@code distance} blocks from its middle: all of it inside, falling off past its edge. */
	static float damage(double distance) {
		return LAST_DAMAGE * (float)Math.clamp((LAST_REACH - distance) / (LAST_REACH - LAST_WIDE), 0.0, 1.0);
	}

	/** Over, downed, gone, or the power went away. */
	public static void lost(ServerPlayer player) {
		TAKEN.remove(player.getUUID());
		player.removeAttached(GATE);
	}
}
