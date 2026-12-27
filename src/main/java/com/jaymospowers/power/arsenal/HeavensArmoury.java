package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.Vaporize;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.divine.DivineSense;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Heaven's Armoury</b>, the ultimate of a Divine-born who holds the Pocket Arsenal (Andy, 2026-12-27: port some of God
 * Wand's abilities "to give some abilities some extremely powerful ultimates. Like a divine born arsenal user"). For a
 * Divine-born, ascended, at the last rank of training, once it has first answered them ({@link GodTier}). Sneak and hold C to
 * charge it while a ring shows where it falls; let go
 * and:
 * <ol>
 * <li>a wall of golden gates opens behind and over them ({@link #GATES_END});</li>
 * <li>swords pour out of it onto the ground aimed at for six seconds ({@link #RAIN_END});</li>
 * <li>every sword rises again and gathers into one blade of light, <b>Skysunder</b>, in their hand ({@link #BLADE});</li>
 * <li>they aim it freely and press C (or it goes by itself, {@link #AIM_MOST}): a cone of light {@link #LENGTH} blocks long
 * ({@link SunderCone}) that hurts all it reaches and tears the ground out.</li>
 * </ol>
 * Nothing hurts the caster while it lasts. It deals about twice the Gravity Meteor's worst to anything caught in the middle of all
 * of it, bosses the same as anyone (Andy's picks, 2026-12-27). Another player loses at most {@link GodTier#PLAYER_MOST}, and the caster's
 * friends, beasts and peaceful folk are spared ({@link GodTier#spared}).
 *
 * <p>The ground: only where mobs may grief and never on a settlement's land; no ores, nothing that holds something, no liquid.
 * What it takes is gone for good, like the Meteor's crater (his pick), and drops nothing.
 *
 * <p>Cost: no sword is an entity. The server keeps one record a caster ({@link #ARMOURY}, sent once when it opens and once when the
 * blade is loosed), looks for foes twice a second, and digs at most {@link #WRITES} blocks a tick within {@link #DIG_NANOS}. Each
 * client draws gates, swords and light from that record alone ({@code ArsenalArmouryRenderer}).
 *
 * <p>The cone and the digging are ported from God Wand (HyIsNoob, MIT; see {@link SunderCone}), and the shape of the attack
 * follows two of its skills. The names, the look and the sounds are our own; none of its art is used.
 */
public final class HeavensArmoury {
	// ---- tuning ----
	/** The first time only: the film as the gates open (ticks), with bars for everyone this near. */
	static final int FILM_TICKS = 50;
	static final double FILM_WITNESSES = 48.0;

	// the timeline (ticks since it was let go)
	public static final int GATES_END = 50, RAIN_END = 170, BLADE = 205;
	/** The blade is held this long before C looses it, and goes by itself after this long. */
	static final int AIM_LEAST = 10, AIM_MOST = 100;
	/** Ticks after it is loosed: the last great blow, and the end. */
	public static final int BURST = 60, END = 90;

	/**
	 * The rain: how far from the middle it falls, how often it hurts, and how much at the middle (half that at the edge). Caught in
	 * all of it, the rain (11 blows), the light (6) and the last blow come to 120: twice the Meteor's 60, as much as a full Spirit Bomb.
	 */
	public static final double RAIN_RADIUS = 18.0;
	static final double RAIN_BELOW = 5.0, RAIN_ABOVE = 14.0;
	static final int HURT_EVERY = 10;
	static final float RAIN_DAMAGE = 4.0F;
	/** Skysunder's cone (blocks), and what it does each time and at the last, on its axis (half at its skin). */
	public static final double LENGTH = 96.0, WIDTH = 22.0;
	static final float BEAM_DAMAGE = 6.0F, BURST_DAMAGE = 40.0F;
	/** The most health the rain alone may take from another player ({@link GodTier#PLAYER_MOST} with the light). */
	static final float PLAYER_RAIN = 4.0F;

	/** Digging, each tick: blocks looked at, blocks taken, and the time it may use. */
	static final int CHECKS = 40_000, WRITES = 400;
	static final long DIG_NANOS = 3_000_000L;
	static final float HARDEST = 10.0F;
	/** The ground under the caster's feet that is left standing (blocks out). */
	static final double FOOTING = 2.5;
	/** The caster gone this far from where they opened it: it closes. */
	static final double LEASH = 96.0;

	/** The gold of it, and its white heart. */
	public static final int GOLD = 0xFFC94A, HEART = 0xFFF3C8;

	/**
	 * An armoury open: when, the ground it rains on, where the caster stood and faced (radians), the room over their head (0-1 of
	 * all the gates want), the seed every client lays the swords out by, and once the blade is loosed, the tick (since the start;
	 * negative before), where from and which way.
	 */
	public record Armoury(long start, Vec3 target, Vec3 anchor, float facing, float room, int seed, int loosed, Vec3 from, Vec3 way) {
		public static final StreamCodec<ByteBuf, Armoury> STREAM_CODEC = StreamCodec.of((buf, a) -> {
			ByteBufCodecs.VAR_LONG.encode(buf, a.start);
			Vec3.STREAM_CODEC.encode(buf, a.target);
			Vec3.STREAM_CODEC.encode(buf, a.anchor);
			buf.writeFloat(a.facing);
			buf.writeFloat(a.room);
			buf.writeInt(a.seed);
			buf.writeInt(a.loosed);
			Vec3.STREAM_CODEC.encode(buf, a.from);
			Vec3.STREAM_CODEC.encode(buf, a.way);
		}, buf -> new Armoury(ByteBufCodecs.VAR_LONG.decode(buf), Vec3.STREAM_CODEC.decode(buf), Vec3.STREAM_CODEC.decode(buf),
			buf.readFloat(), buf.readFloat(), buf.readInt(), buf.readInt(), Vec3.STREAM_CODEC.decode(buf), Vec3.STREAM_CODEC.decode(buf)));

		Armoury loose(int at, Vec3 from, Vec3 way) {
			return new Armoury(start, target, anchor, facing, room, seed, at, from, way);
		}
	}

	public static final AttachmentType<Armoury> ARMOURY = AttachmentRegistry.create(JaymosPowers.id("arsenal_armoury"),
		builder -> builder.syncWith(Armoury.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** The server's side of one: what each foe has lost to it, and the digging. */
	private static final class Live {
		final Map<UUID, Float> taken = new HashMap<>();
		final Map<Long, Boolean> settled = new HashMap<>();
		SunderCone cone;
		SunderCone.Plan plan;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	/** Aimed as far as the Sword of Damocles is. */
	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("heavens_armoury", "power.jaymospowers.arsenal.armoury.name",
		HeavensArmoury::born, HeavensArmoury::busy, GOLD, ArsenalDamocles.RANGE, RAIN_RADIUS, HeavensArmoury::open));

	private HeavensArmoury() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
	}

	/** A Divine-born, ascended, at the last rank. */
	private static boolean born(Player player) {
		return DivineSense.is(player) && Fate.isAscended(player) && Mastery.rank(player) >= Training.RANKS;
	}

	/** Whether {@code player}'s armoury is open (both sides). */
	public static boolean busy(Player player) {
		return player.hasAttached(ARMOURY);
	}

	/** C pressed or let go. True when it was the armoury's: a plain C goes on to the Hundred Blades as ever. */
	static boolean key(ServerPlayer player, boolean down) {
		if (busy(player)) {
			if (down) {
				loose(player);
			}
			return true;
		}
		return !(down && ArsenalSeal.busy(player)) && GodTier.key(player, down, MOVE, null);
	}

	/** Let go, fully charged: the gates open. */
	private static void open(ServerPlayer player, Vec3 target, boolean first) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 eye = player.getEyePosition();
		BlockHitResult roof = level.clip(new ClipContext(eye, eye.add(0.0, 24.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		float room = roof.getType() == HitResult.Type.MISS ? 1.0F : (float)Mth.clamp((roof.getLocation().y - eye.y) / 24.0, 0.15, 1.0);
		player.setAttached(ARMOURY, new Armoury(now, target, player.position(), player.getYRot() * Mth.DEG_TO_RAD, room, player.getRandom().nextInt(),
			-1, Vec3.ZERO, Vec3.ZERO));
		LIVE.put(player.getUUID(), new Live());
		if (first) {
			UltimateFilm.play(player, UltimateFilm.SKYWARD, FILM_TICKS, player.position(), null, FILM_WITNESSES);
		}
		MagicFx.sigil(level, player.position().add(0.0, 0.05, 0.0), 5.0F, GOLD, RAIN_END);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 2.0F, 1.3F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 3.0F, 0.5F);
	}

	/** C while the blade is in hand: it is loosed where they look. */
	private static void loose(ServerPlayer player) {
		Armoury armoury = player.getAttached(ARMOURY);
		Live live = LIVE.get(player.getUUID());
		ServerLevel level = player.level();
		int t = (int)(level.getGameTime() - armoury.start());
		if (live == null || armoury.loosed() >= 0 || t < BLADE + AIM_LEAST) {
			return;
		}
		Vec3 way = player.getViewVector(1.0F).normalize();
		Vec3 from = player.getEyePosition().subtract(0.0, 0.3, 0.0).add(way.scale(3.0));
		player.setAttached(ARMOURY, armoury.loose(t, from, way));
		live.cone = new SunderCone(from, way, LENGTH, WIDTH, armoury.seed());
		live.plan = new SunderCone.Plan(live.cone);
		MagicFx.blast(level, from, 5.0F, HEART);
		Shakes.around(level, from, 128.0, 7.0F, Shakes.MAX_TICKS, null);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 6.0F, 0.5F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 6.0F, 0.6F);
	}

	/** Every tick for the caster. */
	static void tick(ServerPlayer player) {
		GodTier.tick(player, MOVE);
		ServerLevel level = player.level();
		Armoury armoury = player.getAttached(ARMOURY);
		if (armoury == null) {
			return;
		}
		Live live = LIVE.get(player.getUUID());
		int t = (int)(level.getGameTime() - armoury.start());
		if (live == null || t < 0 || !player.isAlive() || player.position().distanceToSqr(armoury.anchor()) > LEASH * LEASH
			|| armoury.loosed() >= 0 && t - armoury.loosed() >= END) {
			close(player);
			return;
		}
		if (armoury.loosed() >= 0) {
			sunder(player, level, live, t - armoury.loosed());
		} else {
			armoury(player, level, armoury, live, t);
		}
	}

	/** The gates, the rain, and the swords gathering into one. */
	private static void armoury(ServerPlayer player, ServerLevel level, Armoury armoury, Live live, int t) {
		Vec3 target = armoury.target();
		if (t < GATES_END) {
			if (t > 0 && t % 8 == 0) {
				level.playSound(null, player.getX(), player.getY() + 6.0, player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.0F, 0.6F + t * 0.016F);
			}
			return;
		}
		if (t < RAIN_END) {
			if (t == GATES_END) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 3.0F, 0.6F);
			}
			if (t >= GATES_END + 12 && (t - GATES_END) % HURT_EVERY == 2) {
				rain(player, level, target, live);
			}
			if (level.getRandom().nextInt(3) == 0) {
				double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = Math.sqrt(level.getRandom().nextDouble()) * RAIN_RADIUS;
				level.playSound(null, target.x + Math.cos(a) * r, target.y, target.z + Math.sin(a) * r, SoundEvents.TRIDENT_HIT_GROUND, SoundSource.PLAYERS,
					2.0F, 0.6F + level.getRandom().nextFloat() * 0.5F);
			}
			if ((t - GATES_END) % 20 == 12) {
				Shakes.around(level, target, 48.0, 1.2F);
			}
			return;
		}
		Vec3 over = player.getEyePosition().add(0.0, 3.0, 0.0);
		if (t == RAIN_END) {
			level.playSound(null, over.x, over.y, over.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 4.0F, 0.7F);
		}
		if (t < BLADE) {
			if (t % 4 == 0) {
				MagicFx.orb(level, over, 0.5F + 2.0F * (t - RAIN_END) / (BLADE - RAIN_END), HEART, 6);
			}
			return;
		}
		if (t == BLADE) {
			MagicFx.ring(level, over, 7.0F, GOLD);
			MagicFx.blast(level, over, 3.0F, HEART);
			level.playSound(null, over.x, over.y, over.z, SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 3.0F, 0.5F);
			level.playSound(null, over.x, over.y, over.z, SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 3.0F, 0.7F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.armoury_blade",
				Component.keybind("key.jaymospowers.ultimate")).withStyle(ChatFormatting.GOLD));
		}
		if (t >= BLADE + AIM_MOST) {
			loose(player);
		}
	}

	private static void rain(ServerPlayer player, ServerLevel level, Vec3 target, Live live) {
		AABB box = new AABB(target.x - RAIN_RADIUS, target.y - RAIN_BELOW, target.z - RAIN_RADIUS,
			target.x + RAIN_RADIUS, target.y + RAIN_ABOVE, target.z + RAIN_RADIUS);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> !GodTier.spared(player, e))) {
			double dx = foe.getX() - target.x, dz = foe.getZ() - target.z;
			double out = Math.sqrt(dx * dx + dz * dz) / RAIN_RADIUS;
			if (out <= 1.0) {
				GodTier.harm(player, level, foe, RAIN_DAMAGE * (float)(1.0 - 0.5 * out), PLAYER_RAIN, live.taken, null);
			}
		}
	}

	/** Skysunder, {@code age} ticks after it was loosed. */
	private static void sunder(ServerPlayer player, ServerLevel level, Live live, int age) {
		SunderCone cone = live.cone;
		live.plan.tick(age, level.getGameRules().get(GameRules.MOB_GRIEFING), CHECKS, WRITES, System.nanoTime() + DIG_NANOS,
			(x, y, z) -> tear(player, level, live, new BlockPos(x, y, z)));
		boolean burst = age == BURST;
		if (age >= 4 && age < BURST && age % HURT_EVERY == 4 || burst) {
			double reach = cone.front(age);
			Vec3 end = cone.point(reach);
			AABB box = new AABB(cone.origin(), end).inflate(cone.radius(reach) + 1.0);
			Vaporize.Zone zone = new Vaporize.Zone(cone.origin(), end, cone.radius(0.0));
			for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> !GodTier.spared(player, e))) {
				if (cone.intersects(foe.getBoundingBox(), reach)) {
					Vec3 to = foe.getBoundingBox().getCenter().subtract(cone.origin());
					double along = Mth.clamp(to.dot(cone.direction()), 0.0, LENGTH);
					double out = Math.min(1.0, to.subtract(cone.direction().scale(along)).length() / cone.radius(along));
					GodTier.harm(player, level, foe, (burst ? BURST_DAMAGE : BEAM_DAMAGE) * (float)(1.0 - 0.5 * out), GodTier.PLAYER_MOST, live.taken, zone);
				}
			}
		}
		if (age > 0 && age < BURST && age % 12 == 0) {
			Vec3 mid = cone.point(cone.front(age) * 0.5);
			level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 4.0F, 0.5F + age * 0.004F);
			Shakes.around(level, mid, 96.0, 3.0F);
		}
		if (burst) {
			for (double s = 0.2; s <= 1.0; s += 0.2) {
				MagicFx.blast(level, cone.point(LENGTH * s), (float)cone.radius(LENGTH * s) * 1.3F, s > 0.9 ? HEART : GOLD);
			}
			Vec3 mid = cone.point(LENGTH * 0.5);
			level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 8.0F, 0.5F);
			Shakes.around(level, mid, 128.0, 8.0F, Shakes.MAX_TICKS, null);
		}
	}

	/** One block in Skysunder's way. True when it was taken. */
	private static boolean tear(ServerPlayer player, ServerLevel level, Live live, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return false;
		}
		// what they stand on is left
		double dx = pos.getX() + 0.5 - player.getX(), dz = pos.getZ() + 0.5 - player.getZ();
		if (pos.getY() < player.getY() && pos.getY() > player.getY() - 4.0 && dx * dx + dz * dz < FOOTING * FOOTING) {
			return false;
		}
		long area = BlockPos.asLong(pos.getX() >> 4, 0, pos.getZ() >> 4);
		if (live.settled.computeIfAbsent(area, a -> ZFighterKingdoms.protectedLand(level, new BlockPos(pos.getX() & ~15 | 8, pos.getY(), pos.getZ() & ~15 | 8), 16.0))) {
			return false;
		}
		return diggable(level, pos, state) && ArsenalDamocles.mayBreak(player, level, pos, state)
			&& level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
	}

	/** Whether the light can take this block at all: not an ore, nothing that holds something, no liquid, nothing as hard as obsidian. */
	static boolean diggable(ServerLevel level, BlockPos pos, BlockState state) {
		float hardness = state.getDestroySpeed(level, pos);
		return hardness >= 0.0F && hardness <= HARDEST && !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity()
			&& !state.is(BlockTags.ORES);
	}

	/** It is over. */
	private static void close(ServerPlayer player) {
		player.removeAttached(ARMOURY);
		LIVE.remove(player.getUUID());
	}

	/** Downed, or the power went away. */
	static void onLost(ServerPlayer player) {
		GodTier.forget(player);
		if (busy(player)) {
			close(player);
		}
	}
}
