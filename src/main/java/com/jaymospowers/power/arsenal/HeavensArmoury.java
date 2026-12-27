package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.LastAnswer;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.Vaporize;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.divine.DivineSense;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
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
import org.jspecify.annotations.Nullable;

/**
 * <b>Heaven's Armoury</b>, the ultimate of a Divine-born who holds the Pocket Arsenal (Andy, 2026-12-27: port some of God
 * Wand's abilities "to give some abilities some extremely powerful ultimates. Like a divine born arsenal user"). For a
 * Divine-born, ascended, at the last rank of training, once it has first answered them ({@link LastAnswer}). Sneak and hold C to charge it while a ring shows where it falls; let go
 * and:
 * <ol>
 * <li>a wall of golden gates opens behind and over them ({@link #GATES_END});</li>
 * <li>swords pour out of it onto the ground aimed at for six seconds ({@link #RAIN_END});</li>
 * <li>every sword rises again and gathers into one blade of light, <b>Skysunder</b>, in their hand ({@link #BLADE});</li>
 * <li>they aim it freely and press C (or it goes by itself, {@link #AIM_MOST}): a cone of light {@link #LENGTH} blocks long
 * ({@link SunderCone}) that hurts all it reaches and tears the ground out.</li>
 * </ol>
 * Nothing hurts the caster while it lasts. It deals about twice the Gravity Meteor's worst to anything caught in the middle of all
 * of it, bosses the same as anyone (Andy's picks, 2026-12-27). Another player loses at most {@link #PLAYER_MOST}, and the caster's
 * friends, beasts and peaceful folk are spared ({@link #spared}).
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
	/** Its name to {@link LastAnswer}. */
	static final String ID = "heavens_armoury";
	/** Once a Minecraft day (Andy's pick), and how long C is held first. */
	public static final int COOLDOWN = 24_000;
	static final int CHARGE_TICKS = 40;
	/** Held this much longer than a full charge, it fades. */
	static final int WAIT_TICKS = 20 * 20;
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
	/** The most health the rain may take from another player, and the two together. */
	static final float PLAYER_RAIN = 4.0F, PLAYER_MOST = 14.0F;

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
	private static final ParticleOptions MARKER = MagicFx.wisp(GOLD, 1.6F);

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

	/** When it is ready again (game time). Kept through death. */
	public static final AttachmentType<Long> READY = AttachmentRegistry.create(JaymosPowers.id("arsenal_armoury_ready"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** The server's side of one: what each foe has lost to it, and the digging. */
	private static final class Live {
		final Map<UUID, Float> taken = new HashMap<>();
		final Map<Long, Boolean> settled = new HashMap<>();
		SunderCone cone;
		SunderCone.Plan plan;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	/** Who is holding C to charge it, and since when. */
	private static final Map<UUID, Long> CHARGING = new HashMap<>();

	private HeavensArmoury() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && (busy(player) || answering(player))) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.clear();
			CHARGING.clear();
		});
	}

	/** A Divine-born, ascended, at the last rank (or anyone in creative). */
	public static boolean unlocked(Player player) {
		return player.isCreative() || DivineSense.is(player) && Fate.isAscended(player) && Mastery.rank(player) >= Training.RANKS;
	}

	/** The first time, nothing hurts them while they answer it either: they are nearly dead. */
	private static boolean answering(ServerPlayer player) {
		Long since = CHARGING.get(player.getUUID());
		return since != null && player.level().getGameTime() - since < CHARGE_TICKS + 20 && !LastAnswer.answered(player, ID);
	}

	/** Whether {@code player}'s armoury is open (both sides). */
	public static boolean busy(Player player) {
		return player.hasAttached(ARMOURY);
	}

	/** C pressed or let go. True when it was the armoury's: a plain C goes on to the Hundred Blades as ever. */
	static boolean key(ServerPlayer player, boolean down) {
		UUID id = player.getUUID();
		if (busy(player)) {
			if (down) {
				loose(player);
			}
			return true;
		}
		if (down) {
			if (!player.isShiftKeyDown() || !player.isAlive() || !unlocked(player) || !LastAnswer.open(player, ID) || ArsenalSeal.busy(player)) {
				return false;
			}
			long left = player.getAttachedOrElse(READY, 0L) - player.level().getGameTime();
			if (left > 0 && !player.isCreative()) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.armoury_wait",
					String.format("%d:%02d", left / 1200, left / 20 % 60)).withStyle(ChatFormatting.GRAY));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.3F, 1.6F);
				return true;
			}
			CHARGING.put(id, player.level().getGameTime());
			return true;
		}
		Long since = CHARGING.remove(id);
		if (since == null) {
			return false;
		}
		bar(player, 0.0F, null);
		if (player.level().getGameTime() - since >= CHARGE_TICKS) {
			open(player);
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.ultimate_hold.slipped").withStyle(ChatFormatting.GRAY));
		}
		return true;
	}

	private static void bar(ServerPlayer player, float fill, @Nullable Component caption) {
		HudBar.hold(player, "heavens_armoury", fill, HudBar.GOLD, caption, false);
	}

	/** C held: the bar fills, a ball of light swells at the chest, and the ring shows where the swords will fall. */
	private static void charging(ServerPlayer player, long held) {
		ServerLevel level = player.level();
		if (held >= CHARGE_TICKS + WAIT_TICKS) {
			CHARGING.remove(player.getUUID());
			bar(player, 0.0F, null);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.ultimate_hold.faded").withStyle(ChatFormatting.GRAY));
			return;
		}
		float charge = Math.min(1.0F, held / (float)CHARGE_TICKS);
		if (held == CHARGE_TICKS) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 1.4F);
		}
		if (held % 4 != 0) {
			return;
		}
		bar(player, charge, Component.translatable(charge >= 1.0F ? "hud.jaymospowers.ultimate_hold.full" : "hud.jaymospowers.ultimate_hold"));
		MagicFx.orb(level, player.position().add(0.0, player.getBbHeight() * 0.65, 0.0), 0.3F + 0.7F * charge, GOLD, 6);
		BlockPos ground = ArsenalDamocles.aimedGround(player);
		if (ground == null) {
			return;
		}
		Vec3 to = GravityPower.aimPoint(player, ArsenalDamocles.RANGE);
		int points = 36;
		for (int i = 0; i < points; i++) {
			double a = i * Math.PI * 2.0 / points + held * 0.01;
			level.sendParticles(player, MARKER, true, false, to.x + Math.cos(a) * RAIN_RADIUS, ground.getY() + 1.3, to.z + Math.sin(a) * RAIN_RADIUS,
				1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** Let go, fully charged: the gates open. */
	private static void open(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos ground = ArsenalDamocles.aimedGround(player);
		if (ground == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.ultimate_nowhere").withStyle(ChatFormatting.GRAY));
			return;
		}
		long now = level.getGameTime();
		player.setAttached(READY, now + COOLDOWN);
		Vec3 at = GravityPower.aimPoint(player, ArsenalDamocles.RANGE);
		Vec3 eye = player.getEyePosition();
		BlockHitResult roof = level.clip(new ClipContext(eye, eye.add(0.0, 24.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		float room = roof.getType() == HitResult.Type.MISS ? 1.0F : (float)Mth.clamp((roof.getLocation().y - eye.y) / 24.0, 0.15, 1.0);
		Vec3 target = new Vec3(at.x, ground.getY() + 1.0, at.z);
		player.setAttached(ARMOURY, new Armoury(now, target, player.position(), player.getYRot() * Mth.DEG_TO_RAD, room, player.getRandom().nextInt(),
			-1, Vec3.ZERO, Vec3.ZERO));
		LIVE.put(player.getUUID(), new Live());
		if (LastAnswer.first(player, ID)) {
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
		Long since = CHARGING.get(player.getUUID());
		ServerLevel level = player.level();
		if (since != null) {
			if (!player.isAlive() || player.isSpectator()) {
				CHARGING.remove(player.getUUID());
				bar(player, 0.0F, null);
			} else {
				charging(player, level.getGameTime() - since);
			}
		}
		Armoury armoury = player.getAttached(ARMOURY);
		if (armoury == null) {
			if (since == null && unlocked(player)) {
				LastAnswer.watch(player, ID, Component.translatable("power.jaymospowers.arsenal.armoury.name"));
			}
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
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> !spared(player, e))) {
			double dx = foe.getX() - target.x, dz = foe.getZ() - target.z;
			double out = Math.sqrt(dx * dx + dz * dz) / RAIN_RADIUS;
			if (out <= 1.0) {
				harm(player, level, foe, RAIN_DAMAGE * (float)(1.0 - 0.5 * out), true, live.taken, null);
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
			for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> !spared(player, e))) {
				if (cone.intersects(foe.getBoundingBox(), reach)) {
					Vec3 to = foe.getBoundingBox().getCenter().subtract(cone.origin());
					double along = Mth.clamp(to.dot(cone.direction()), 0.0, LENGTH);
					double out = Math.min(1.0, to.subtract(cone.direction().scale(along)).length() / cone.radius(along));
					harm(player, level, foe, (burst ? BURST_DAMAGE : BEAM_DAMAGE) * (float)(1.0 - 0.5 * out), false, live.taken, zone);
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

	/** Friends and the harmless: nothing here touches them. */
	static boolean spared(ServerPlayer player, LivingEntity e) {
		if (e == player || !e.isAlive() || e.isSpectator() || e.isInvulnerable() || e instanceof ArmorStand || player.isAlliedTo(e)
			|| player.getRootVehicle() == e.getRootVehicle()) {
			return true;
		}
		if (e instanceof Player other) {
			return other.isCreative() || !player.canHarmPlayer(other) || Downed.isDowned(other);
		}
		if (e instanceof OwnableEntity pet && pet.getOwner() instanceof LivingEntity owner) {
			return owner == player || owner instanceof Player other && !player.canHarmPlayer(other) || player.isAlliedTo(owner);
		}
		// villagers and Kingdoms' folk, unless they are outlaws or have turned on a player
		return (e instanceof AbstractVillager || e.entityTags().contains(Downed.DOWNABLE_TAG)) && Karma.guilt(e) <= 0.0F
			&& !(e instanceof Mob mob && mob.getTarget() instanceof Player);
	}

	/** The most health this may take from {@code foe}; no limit (infinity) for anything but a player. */
	static float most(LivingEntity foe, boolean rain) {
		return foe instanceof Player ? rain ? PLAYER_RAIN : PLAYER_MOST : Float.POSITIVE_INFINITY;
	}

	/** One blow on {@code foe}, never past what it may lose in all ({@link #most}), counted by the health that really went. */
	static void harm(ServerPlayer player, ServerLevel level, LivingEntity foe, float damage, boolean rain, Map<UUID, Float> taken, Vaporize.@Nullable Zone zone) {
		float already = taken.getOrDefault(foe.getUUID(), 0.0F);
		float amount = Math.min(damage, most(foe, rain) - already);
		if (amount <= 0.0F) {
			return;
		}
		float was = foe.getHealth() + foe.getAbsorptionAmount();
		foe.damageCooldownTime = 0;
		if (zone == null) {
			foe.hurtServer(level, level.damageSources().playerAttack(player), amount);
		} else {
			Vaporize.strike(player, zone, () -> foe.hurtServer(level, level.damageSources().playerAttack(player), amount));
		}
		taken.put(foe.getUUID(), already + Math.max(0.0F, was - foe.getHealth() - foe.getAbsorptionAmount()));
	}

	/** It is over. */
	private static void close(ServerPlayer player) {
		player.removeAttached(ARMOURY);
		LIVE.remove(player.getUUID());
	}

	/** Downed, or the power went away. */
	static void onLost(ServerPlayer player) {
		if (CHARGING.remove(player.getUUID()) != null) {
			bar(player, 0.0F, null);
		}
		if (busy(player)) {
			close(player);
		}
	}
}
