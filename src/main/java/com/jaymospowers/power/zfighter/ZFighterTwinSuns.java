package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Lens;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.gravity.GravityPower;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Twin Suns</b>, a Z Fighter's god-tier ultimate from Super 3 up, whatever their blood (Andy's pick, 2026-12-27, after God Wand's
 * Purple: "thrown as two ki balls, one from each hand"; "Make them all the same color, as the fighter's Ki").
 * <ol>
 * <li>The left hand's goes out to where they look and hangs there, drawing in every foe within {@link #PULL} blocks.</li>
 * <li>The right hand's follows ({@link #SECOND}, or C sooner), burning toward it.</li>
 * <li>Where they meet they are one, and it goes on the way they were looking, {@link #RUN} blocks, unmaking whatever is in its path:
 * foes ({@link #SUN_DAMAGE}) and ground both. Ores, chests, water and settlements are left.</li>
 * </ol>
 *
 * <p>Cost: one record a caster, synced as it is thrown and as the second goes; foes looked for every other tick; the ground of each tick's
 * step looked over once (about 700 blocks). The look is drawn by each client alone ({@code ZFighterTwinSunsRenderer}). The code is our own.
 */
public final class ZFighterTwinSuns {
	// ---- tuning ----
	static final double RANGE = 36.0, NEAREST = 8.0;
	/** How fast the hands' balls fly (blocks a tick), and how fast the one they make does. */
	public static final double THROWN = 2.4, SPEED = 1.7, RUN = 84.0;
	static final double PULL = 16.0;
	/** Ticks after the first is thrown that the second goes by itself, the soonest C can send it, and the breath as they join. */
	static final int SECOND = 70, SOONEST = 20;
	public static final int JOIN = 14, FADE = 12;
	static final float GRIND = 2.0F, SUN_DAMAGE = 104.0F;
	static final int GRIND_EVERY = 8;
	/** The one sun's half-width as it is seen, as it burns foes, and as it takes ground. */
	public static final double SIZE = 4.5;
	static final double BURNS = 5.5, TAKES = 4.2;
	private static final int FILM_TICKS = 50;
	private static final float LENS = 6.0F;

	/** One throw: since when, the hands' place, where they meet, the way it goes on (one long), the fighter's ki colour, and when the second went (the tick since the start, or -1) and from where. */
	public record Suns(long start, Vec3 from, Vec3 meet, Vec3 way, int color, int second, Vec3 again) {
		static final StreamCodec<ByteBuf, Suns> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Suns::start,
			Vec3.STREAM_CODEC, Suns::from,
			Vec3.STREAM_CODEC, Suns::meet,
			Vec3.STREAM_CODEC, Suns::way,
			ByteBufCodecs.INT, Suns::color,
			ByteBufCodecs.INT, Suns::second,
			Vec3.STREAM_CODEC, Suns::again,
			Suns::new);

		/** The tick the first is in its place; the tick the second reaches it (with it thrown); the tick the one sun sets off, and is spent. */
		public int hangs() {
			return Math.max(2, (int)Math.ceil(this.from.distanceTo(this.meet) / THROWN));
		}

		public int joined() {
			return this.second + Math.max(2, (int)Math.ceil(this.again.distanceTo(this.meet) / THROWN));
		}

		public int off() {
			return this.joined() + JOIN;
		}

		public int spent() {
			return this.off() + (int)Math.ceil(RUN / SPEED);
		}

		/** Where the one sun is {@code t} ticks on. */
		public Vec3 where(float t) {
			return this.meet.add(this.way.scale(Math.clamp((t - this.off()) * SPEED, 0.0, RUN)));
		}
	}

	public static final AttachmentType<Suns> SUNS = AttachmentRegistry.create(JaymosPowers.id("zfighter_twin_suns"),
		builder -> builder.syncWith(Suns.STREAM_CODEC, AttachmentSyncPredicate.all()));

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("twin_suns", "power.jaymospowers.zfighter.twin_suns.name",
		player -> player instanceof ServerPlayer fighter && ZFighterForms.tier(ZFighterPower.live(fighter).form) >= 3 && Mastery.rank(player) >= Training.RANKS,
		ZFighterTwinSuns::busy, 0xFFE8B0, 0.0, 4.0, ZFighterTwinSuns::loose));

	private static final class Live {
		final Map<UUID, Float> taken = new HashMap<>();
		final Set<UUID> burned = new HashSet<>();
		final Map<Long, Boolean> settled = new HashMap<>();
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private ZFighterTwinSuns() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
	}

	public static boolean busy(Player player) {
		return player.hasAttached(SUNS);
	}

	private static Vec3 hand(ServerPlayer player, boolean left) {
		Vec3 look = player.getViewVector(1.0F), side = new Vec3(-look.z, 0.0, look.x);
		side = side.lengthSqr() < 1.0E-4 ? Vec3.ZERO : side.normalize().scale(left ? -0.6 : 0.6);
		return player.getEyePosition().add(0.0, -0.45, 0.0).add(look.scale(0.7)).add(side);
	}

	private static void loose(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		Vec3 look = player.getViewVector(1.0F), eye = player.getEyePosition(), aimed = GravityPower.aimPoint(player, RANGE);
		// a little short of a wall, never in their own face
		double far = Math.max(NEAREST, eye.distanceTo(aimed) - 2.0);
		int color = ZFighterKi.formColor(ZFighterPower.live(player));
		player.setAttached(SUNS, new Suns(level.getGameTime(), hand(player, true), eye.add(look.scale(far)), look, color, -1, Vec3.ZERO));
		LIVE.put(player.getUUID(), new Live());
		if (first) {
			UltimateFilm.play(player, UltimateFilm.PROFILE, FILM_TICKS, eye.add(look.scale(far)), null, 48.0);
		}
		thrown(player, level);
	}

	private static void thrown(ServerPlayer player, ServerLevel level) {
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 2.0F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 2.0F, 1.5F);
	}

	/** C once the first hangs: the second, now, and the way they look is the way the one sun will go. */
	static void press(ServerPlayer player) {
		Suns suns = player.getAttached(SUNS);
		if (suns != null && suns.second() < 0 && player.level().getGameTime() - suns.start() >= Math.max(SOONEST, suns.hangs())) {
			second(player, suns);
		}
	}

	private static void second(ServerPlayer player, Suns suns) {
		Vec3 hand = hand(player, false), way = suns.meet().subtract(player.getEyePosition());
		way = way.lengthSqr() < 1.0 ? suns.way() : way.normalize();
		player.setAttached(SUNS, new Suns(suns.start(), suns.from(), suns.meet(), way, suns.color(), (int)(player.level().getGameTime() - suns.start()), hand));
		thrown(player, player.level());
	}

	/** Every tick for the fighter, while they are out. */
	static void tick(ServerPlayer player) {
		Suns suns = player.getAttached(SUNS);
		if (suns == null) {
			return;
		}
		ServerLevel level = player.level();
		Live live = LIVE.get(player.getUUID());
		int t = (int)(level.getGameTime() - suns.start());
		if (live == null || t < 0 || !player.isAlive() || suns.second() >= 0 && t >= suns.spent() + FADE || player.position().distanceToSqr(suns.meet()) > 200.0 * 200.0) {
			lost(player);
			return;
		}
		Vec3 meet = suns.meet();
		if (t == suns.hangs()) {
			Lens.open(level, meet, LENS, SECOND + 60);
			level.playSound(null, meet.x, meet.y, meet.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 4.0F, 0.6F);
		}
		if (suns.second() < 0) {
			if (t >= suns.hangs() + SECOND) {
				second(player, suns);
			} else if (t >= suns.hangs() && t % 2 == 0) {
				pull(player, level, meet, live, t);
			}
			return;
		}
		if (t < suns.off()) {
			if (t % 2 == 0) {
				pull(player, level, meet, live, t);
			}
			if (t == suns.joined()) {
				MagicFx.blast(level, meet, 6.0F, suns.color(), 14);
				MagicFx.ring(level, meet, suns.way(), 10.0F, suns.color(), 14);
				Shakes.around(level, meet, 64.0, 4.0F);
				level.playSound(null, meet.x, meet.y, meet.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 5.0F, 0.6F);
			}
			return;
		}
		if (t == suns.off()) {
			Lens.close(level, meet);
			level.playSound(null, meet.x, meet.y, meet.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 6.0F, 0.5F);
		}
		if (t <= suns.spent()) {
			run(player, level, suns, live, t);
		}
	}

	private static void pull(ServerPlayer player, ServerLevel level, Vec3 at, Live live, int t) {
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(PULL), e -> !GodTier.spared(player, e))) {
			Vec3 toward = at.subtract(foe.getBoundingBox().getCenter());
			double distance = toward.length(), give = 1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
			if (distance > PULL) {
				continue;
			}
			if (give > 0.0) {
				Vec3 wanted = distance < 0.5 ? Vec3.ZERO : toward.scale(Math.min(distance * 0.25, 1.1) / distance);
				foe.setDeltaMovement(foe.getDeltaMovement().lerp(wanted, 0.45 * give));
				foe.resetFallDistance();
				foe.syncVelocity = true;
			}
			if (distance <= 4.0 && t % GRIND_EVERY == 0) {
				GodTier.harm(player, level, foe, GRIND, GodTier.PLAYER_MOST, live.taken, null);
			}
		}
	}

	private static void run(ServerPlayer player, ServerLevel level, Suns suns, Live live, int t) {
		Vec3 a = suns.where(t - 1), b = suns.where(t);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(BURNS), e -> !live.burned.contains(e.getUUID()) && !GodTier.spared(player, e))) {
			if (near(foe.getBoundingBox().getCenter(), a, b) <= BURNS + foe.getBbWidth() * 0.5) {
				live.burned.add(foe.getUUID());
				GodTier.harm(player, level, foe, SUN_DAMAGE, GodTier.PLAYER_MOST, live.taken, new com.jaymospowers.core.Vaporize.Zone(a, b, BURNS));
			}
		}
		if (level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			int reach = (int)Math.ceil(TAKES);
			BlockPos middle = BlockPos.containing(b);
			for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-reach, -reach, -reach), middle.offset(reach, reach, reach))) {
				if (Vec3.atCenterOf(pos).distanceToSqr(b) <= TAKES * TAKES && GodTier.mayTear(player, level, live.settled, pos)) {
					level.setBlock(pos.immutable(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		if (t % 5 == 0) {
			level.playSound(null, b.x, b.y, b.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 3.0F, 0.5F);
			Shakes.around(level, b, 32.0, 2.0F);
		}
	}

	/** How far {@code p} is from the line {@code a} to {@code b}. */
	static double near(Vec3 p, Vec3 a, Vec3 b) {
		Vec3 along = b.subtract(a);
		double length = along.lengthSqr(), share = length < 1.0E-8 ? 0.0 : Math.clamp(p.subtract(a).dot(along) / length, 0.0, 1.0);
		return p.distanceTo(a.add(along.scale(share)));
	}

	/** Over, downed, gone, or the power went away. */
	static void lost(ServerPlayer player) {
		LIVE.remove(player.getUUID());
		Suns suns = player.getAttached(SUNS);
		if (suns != null) {
			Lens.close(player.level(), suns.meet());
			player.removeAttached(SUNS);
		}
	}
}
