package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.Casting;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Concentration;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.combat.Saves;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.bosses.BossBars;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The signs' depth (RPG classes, patch 2, rows W1 and W2; the ideas after the Witcher add-on, which is All Rights Reserved: no
 * name, number, sound or line of it is used). Andy (2026-12-02): the Hunter learns "signs if they multiclass mage or warlock",
 * so every perk here is sign work ({@link HunterSigns#SIGN_WORK}) and wants Mage or Warlock held, as the signs themselves do
 * ({@link HunterSigns#open}); the tree shows them locked without it.
 * <p>
 * <b>Strong forms</b> (W1): a sign's key held ({@code HunterSignsClient}, told apart from a tap as the class key's tap and
 * hold are) makes its strong form, each its own tree perk after its sign ({@link #STRONG}):
 * <ul>
 * <li><b>Shove</b>: a ring of force all round the hunter ({@link #RING_RANGE}).</li>
 * <li><b>Flame</b>: a held stream of fire, pulsing while the key is held, for at most {@link #STREAM_MOST}. It is a held
 * working ({@link Concentration}): a hard blow may break it.</li>
 * <li><b>Ward</b>: a living ward that heals the hunter a little ({@link #LIVING_HEAL}) each time it soaks a blow.</li>
 * <li><b>Glyph</b>: a wide circle on the ground ({@link #CIRCLE_RADIUS}) that slows every foe inside it.</li>
 * <li><b>Charm</b>: the foe in the look fights for the hunter for {@link #TURN_TICKS}, as a broken will does
 * ({@link Thralls#sway}); the cursed and bosses can't be turned, and a Wits save may turn it away.</li>
 * </ul>
 * A strong form shares its sign's wait, a longer one ({@code *_WAIT}), and costs more wind.
 * <p>
 * <b>Upgrades</b> (W2), pick-one ranks on the tree (each pair a crossroads), working on the plain sign and its strong form
 * alike: Shove chills ({@link #CHILL_TICKS}, slow and a little frost) or stuns ({@link #STUN_TICKS}, a hold a Grit save may
 * shrug off); Flame softens armour (stacking to {@link #SOFTEN_MOST} for {@link #SOFTEN_TICKS}) or leaps to other burning
 * foes within {@link #LEAP_RANGE}; Ward bursts outward when it breaks or throws back whoever strikes it; the Glyph lasts
 * twice as long; the Charm spreads to one more foe near the first.
 * <p>
 * The glyph stones set in the hunter's sword and armour add to one side of each sign ({@link GlyphStones#share}): a wider
 * shove, more flame crits, a stronger ward, a longer glyph, a longer charm; their getters are here.
 */
public final class HunterStrongSigns {
	/** The strong forms' tree perks, in key order. */
	public static final String RING = "hunter_shove_ring", STREAM = "hunter_flame_stream", LIVING = "hunter_ward_living",
		CIRCLE = "hunter_glyph_circle", TURN = "hunter_charm_turn";
	public static final List<String> STRONG = List.of(RING, STREAM, LIVING, CIRCLE, TURN);
	/** The upgrades' tree perks: two choices for Shove, Flame and Ward, one rank for the Glyph and the Charm. */
	public static final String SHOVE_CHILL = "hunter_shove_chill", SHOVE_STUN = "hunter_shove_stun", FLAME_SOFTEN = "hunter_flame_soften",
		FLAME_LEAP = "hunter_flame_leap", WARD_BURST = "hunter_ward_burst", WARD_THROW = "hunter_ward_throw", GLYPH_LONG = "hunter_glyph_long",
		CHARM_SPREAD = "hunter_charm_spread";
	/** Every perk here (all sign work). */
	public static final List<String> PERKS = List.of(RING, STREAM, LIVING, CIRCLE, TURN, SHOVE_CHILL, SHOVE_STUN, FLAME_SOFTEN, FLAME_LEAP,
		WARD_BURST, WARD_THROW, GLYPH_LONG, CHARM_SPREAD);

	/** The ring: how far round it reaches (blocks), its wait (a share of the Shove's) and its wind (a share of the Shove's). */
	static final double RING_RANGE = 4.5;
	static final float RING_WAIT = 2.0F, RING_WIND = 1.5F;
	/** The stream: a pulse every this many ticks, for at most this long; each pulse's harm (a share of the Flame's) and wind (food exhaustion). */
	static final int STREAM_EVERY = 5, STREAM_MOST = 60;
	static final float STREAM_SHARE = 0.5F, STREAM_WIND = 0.3F;
	/** The stream reaches this much further than the Flame; its wait after it ends is this share of the Flame's. */
	static final double STREAM_REACH = 1.5;
	static final float STREAM_WAIT = 2.5F;
	/** The stream's name as a held working ({@link Concentration}). */
	static final String STREAM_SPELL = "hunter_flame_stream";
	/** The living ward: the health it gives back each time it soaks a blow; its wait and wind (shares of the Ward's). */
	static final float LIVING_HEAL = 1.0F, LIVING_WAIT = 1.25F, LIVING_WIND = 1.5F;
	/** The circle: its radius (blocks), how long it lies (ticks), the slowness it lays on (step, ticks, refreshed every {@link #CIRCLE_EVERY}). */
	static final double CIRCLE_RADIUS = 4.0;
	static final int CIRCLE_TICKS = 160, SLOW_AMP = 2, SLOW_TICKS = 30, CIRCLE_EVERY = 10;
	/** The circle's wait and wind (shares of the Glyph's). */
	static final float CIRCLE_WAIT = 1.5F, CIRCLE_WIND = 1.5F;
	/** The turned charm: how long the foe fights for the hunter (ticks), how far it can be; its wait and wind (shares of the Charm's). */
	static final int TURN_TICKS = 200;
	static final double TURN_REACH = 8.0;
	static final float TURN_WAIT = 1.5F, TURN_WIND = 1.5F;

	/** Chill: slowness (step, ticks) and the frost it lays on (frozen ticks, of the 140 that freeze). */
	static final int CHILL_AMP = 1, CHILL_TICKS = 80, CHILL_FROST = 60;
	/** Stun: how long the hold is (ticks; a Grit save may shrug it off). */
	static final int STUN_TICKS = 30;
	/** Soften: armour off a stack (a share of the foe's whole armour), the most stacks, and how long they last since the last (ticks). */
	static final double SOFTEN_PER = 0.1;
	static final int SOFTEN_MOST = 3, SOFTEN_TICKS = 120;
	/** Leap: how far the fire leaps to another burning foe (blocks), and the share of the harm it carries. */
	static final double LEAP_RANGE = 4.0;
	static final float LEAP_SHARE = 0.75F;
	/** Burst: how far the breaking ward throws foes, and how hard. Throw: how hard a striker is thrown back, and from how near. */
	static final double BURST_RANGE = 4.0, BURST_PUSH = 1.1, THROW_PUSH = 1.0, THROW_REACH = 6.0;
	/** How far up a burst or a throw lifts what it throws. */
	static final double BURST_LIFT = 0.3;
	/** The Glyph upgrade: how many times as long its glyph and circle hold. */
	static final float GLYPH_LONGER = 2.0F;
	/** The Charm upgrade: how far from the first the charm spreads. */
	static final double SPREAD_RANGE = 4.0;
	/** A flame crit (a flame glyph stone's chance): the harm times this. */
	static final float FLAME_CRIT = 1.5F;
	/** A ward glyph stone: the most absorption it adds at a full share (health points). */
	static final float WARD_STONE = 8.0F;

	/** The armour modifier of a softened foe, and the absorption room of a stone-strengthened ward (our own ids). */
	static final Identifier SOFTENED = JaymosKingdoms.id("hunter_softened"), WARD_ROOM = JaymosKingdoms.id("hunter_ward_stone");

	/** A sign's key was held (down) or let go after a hold (up): which sign (0 to 4). */
	public record Strong(int which, boolean down) implements CustomPacketPayload {
		public static final Type<Strong> TYPE = new Type<>(JaymosKingdoms.id("hunter_strong_sign"));
		public static final StreamCodec<ByteBuf, Strong> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Strong::which, ByteBufCodecs.BOOL,
			Strong::down, Strong::new);

		@Override
		public Type<Strong> type() {
			return TYPE;
		}
	}

	/** A flame stream burning: its level, when it began and when it next pulses (game time). */
	private record Stream(ServerLevel level, long began, long next) {
	}

	/** A glyph circle lying: who laid it, where, how wide, until when, and how strong its slowing is. */
	private record Circle(ServerLevel level, UUID owner, Vec3 at, double radius, long until) {
	}

	/** A hunter's ward up: until when, whether it is the living one, and the absorption room a ward stone added. */
	private record Ward(long until, boolean living, float room) {
	}

	/** A softened foe: its stacks and when they fall away (game time). */
	private record Soft(int stacks, long until) {
	}

	private static final Map<UUID, Stream> STREAMS = new HashMap<>();
	private static final List<Circle> CIRCLES = new ArrayList<>();
	private static final Map<UUID, Ward> WARDS = new HashMap<>();
	private static final Map<LivingEntity, Soft> SOFT = new HashMap<>();

	private HunterStrongSigns() {
	}

	/** From {@link HunterWays#register}. */
	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Strong.TYPE, Strong.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Strong.TYPE, (payload, context) -> strong(context.player(), payload.which(), payload.down()));
		ServerTickEvents.END_SERVER_TICK.register(HunterStrongSigns::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && WARDS.containsKey(player.getUUID()) && player.getAbsorptionAmount() <= 0.0F) {
				broken(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			STREAMS.remove(id);
			WARDS.remove(id);
			CIRCLES.removeIf(c -> c.owner().equals(id));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STREAMS.clear();
			CIRCLES.clear();
			WARDS.clear();
			SOFT.clear();
		});
	}

	/** Whether {@code player} has upgrade (or strong form) {@code key}, and may work signs at all (Andy's ruling: Mage or Warlock too). */
	static boolean has(Player player, String key) {
		return HunterSigns.open(player) && ClassTrees.has(player, key) > 0;
	}

	/** Whether {@code player} can make sign {@code which}'s strong form (both sides; creative players have them all). */
	public static boolean knows(Player player, int which) {
		return which >= 0 && which < STRONG.size() && HunterSigns.knows(player, which) && (player.isCreative() || ClassTrees.has(player, STRONG.get(which)) > 0);
	}

	/** Whether {@code player} holds a rank of sign {@code which}'s strong form, whether or not they may make it now (both sides). */
	public static boolean learned(Player player, int which) {
		return which >= 0 && which < STRONG.size() && ClassTrees.has(player, STRONG.get(which)) > 0;
	}

	// ---- the glyph stones' and upgrades' shares --------------------------------------------------------------------------------

	/** How much wider (and further) {@code player}'s shove reaches: 1, more with shove glyph stones. */
	static float wider(ServerPlayer player) {
		return 1.0F + GlyphStones.share(player, 0);
	}

	/** How many times as long {@code player}'s glyph holds: the upgrade doubles it, glyph stones add to it. */
	static float glyphTime(ServerPlayer player) {
		return (has(player, GLYPH_LONG) ? GLYPH_LONGER : 1.0F) * (1.0F + GlyphStones.share(player, 3));
	}

	/** How many times as long {@code player}'s charm holds: 1, more with charm glyph stones. */
	static float charmTime(ServerPlayer player) {
		return 1.0F + GlyphStones.share(player, 4);
	}

	// ---- the server's side of a held key -----------------------------------------------------------------------------------

	private static void strong(ServerPlayer player, int which, boolean down) {
		if (which < 0 || which >= STRONG.size()) {
			return;
		}
		if (!down) {
			if (which == 1) {
				end(player, true);
			}
			return;
		}
		if (!knows(player, which)) {
			if (learned(player, which) && HunterSigns.learned(player, which)) {
				HunterSigns.refuse(player);
			}
			return;
		}
		if (!HunterSigns.able(player, which) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		switch (which) {
			case 0 -> {
				ring(player, level);
				HunterSigns.spent(player, 0, RING_WAIT, RING_WIND);
			}
			case 1 -> stream(player, level);
			case 2 -> {
				living(player, level);
				HunterSigns.spent(player, 2, LIVING_WAIT, LIVING_WIND);
			}
			case 3 -> {
				circle(player, level);
				HunterSigns.spent(player, 3, CIRCLE_WAIT, CIRCLE_WIND);
			}
			default -> {
				if (turn(player, level)) {
					HunterSigns.spent(player, 4, TURN_WAIT, TURN_WIND);
				}
			}
		}
	}

	/** Whether {@code e} is one of {@code player}'s own turned foes (left out of their area signs). */
	private static boolean ours(ServerPlayer player, LivingEntity e) {
		Thralls.Tag tag = Thralls.tag(e);
		return tag != null && tag.master().equals(player.getUUID());
	}

	/** The Shove's ring: every foe round the hunter thrown outward. */
	private static void ring(ServerPlayer player, ServerLevel level) {
		float strength = HunterWays.signStrength(player);
		double range = RING_RANGE * wider(player);
		for (LivingEntity e : CombatArts.foes(level, player, player.getBoundingBox().inflate(range))) {
			if (e.distanceTo(player) > range || ours(player, e)) {
				continue;
			}
			Vec3 out = e.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			HunterSigns.push(e, out, strength);
			shoved(player, level, e);
		}
		Vec3 feet = player.position().add(0.0, 0.2, 0.0);
		Fx.ring(level, feet, (float) range, HunterSigns.COLOUR[0]);
		Fx.blast(level, feet.add(0.0, 0.6, 0.0), (float) range * 0.6F, HunterSigns.COLOUR[0]);
		for (int i = 0; i < 12; i++) {
			double a = Math.PI * 2.0 * i / 12.0;
			level.sendParticles(ParticleTypes.GUST, player.getX() + Math.cos(a) * range * 0.6, player.getY(0.5), player.getZ() + Math.sin(a) * range * 0.6, 1,
				0.1, 0.1, 0.1, 0.0);
		}
		Casting.gesture(player, Casting.Gesture.SWEEP, HunterSigns.COLOUR[0]);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** The Flame's stream begins: it pulses in {@link #tick} until the key is let go, it runs out, or a blow breaks it. */
	private static void stream(ServerPlayer player, ServerLevel level) {
		long now = level.getGameTime();
		STREAMS.put(player.getUUID(), new Stream(level, now, now));
		// (no tap of the Flame while the stream burns; the real wait is set as it ends)
		HunterSigns.waitFor(player, 1, STREAM_MOST + 20L);
		Concentration.hold(player, STREAM_SPELL, STREAM_MOST + 20, () -> end(player, false));
		Casting.gesture(player, Casting.Gesture.PUSH, HunterSigns.COLOUR[1]);
	}

	/** The stream ends ({@code letGo}: the key was let go): the Flame's wait begins, and the held working is put down. */
	private static void end(ServerPlayer player, boolean letGo) {
		if (STREAMS.remove(player.getUUID()) == null) {
			return;
		}
		HunterSigns.spent(player, 1, STREAM_WAIT, 0.0F);
		if (letGo && STREAM_SPELL.equals(Concentration.holding(player))) {
			// (Concentration's drop runs the end again: the stream is gone already, so it only puts the working down)
			Concentration.drop(player);
		}
	}

	/** One pulse of a stream: a cone of fire a little longer than the Flame's, a share of its harm. */
	private static void pulse(ServerPlayer player, ServerLevel level) {
		float strength = HunterWays.signStrength(player);
		float harm = HunterSigns.FLAME_DAMAGE * STREAM_SHARE * strength;
		List<LivingEntity> hit = HunterSigns.cone(player, level, HunterSigns.FLAME_RANGE + STREAM_REACH, HunterSigns.FLAME_COS);
		for (LivingEntity e : hit) {
			burn(player, level, e, harm, HunterSigns.FLAME_BURN * strength);
		}
		leap(player, level, hit, harm);
		Vec3 look = player.getLookAngle();
		Vec3 from = player.getEyePosition().add(look.scale(0.7)).subtract(0.0, 0.3, 0.0);
		Fx.wave(level, from, look, HunterSigns.FLAME_RANGE + STREAM_REACH, 1.2F, HunterSigns.COLOUR[1], STREAM_EVERY + 2);
		for (int i = 1; i <= 5; i++) {
			Vec3 p = player.getEyePosition().add(look.scale(i * 0.9));
			level.sendParticles(Fx.mote(HunterSigns.COLOUR[1], 0.9F), p.x, p.y - 0.2, p.z, 2, 0.1 * i, 0.08 * i, 0.1 * i, 0.01);
		}
		player.causeFoodExhaustion(STREAM_WIND);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.4F, 1.5F);
	}

	/** The Ward's living form: the plain ward, which heals a little each time it soaks a blow. */
	private static void living(ServerPlayer player, ServerLevel level) {
		int ticks = Math.round(HunterSigns.WARD_TICKS * HunterWays.signStrength(player));
		player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ticks, HunterSigns.WARD_AMP));
		warded(player, true, ticks);
		Vec3 feet = player.position();
		Fx.ring(level, feet.add(0.0, 0.1, 0.0), 2.4F, HunterSigns.COLOUR[2]);
		Fx.sigil(level, feet.add(0.0, 0.05, 0.0), 1.8F, HunterSigns.COLOUR[2], 60);
		Fx.orb(level, player.position().add(0.0, 1.0, 0.0), 1.1F, HunterSigns.COLOUR[2], 30);
		Casting.gesture(player, Casting.Gesture.WARD, HunterSigns.COLOUR[2]);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7F, 1.4F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.6F, 1.2F);
	}

	/** The Glyph's circle: laid where the look meets the ground within reach (else at the feet). */
	private static void circle(ServerPlayer player, ServerLevel level) {
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(HunterSigns.GLYPH_REACH)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == net.minecraft.core.Direction.UP ? hit.getLocation() : player.position();
		long until = level.getGameTime() + Math.round(CIRCLE_TICKS * HunterWays.signStrength(player) * glyphTime(player));
		CIRCLES.removeIf(c -> c.owner().equals(player.getUUID()));
		CIRCLES.add(new Circle(level, player.getUUID(), at, CIRCLE_RADIUS, until));
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) CIRCLE_RADIUS, HunterSigns.COLOUR[3], 40);
		Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) CIRCLE_RADIUS, HunterSigns.COLOUR[3]);
		Casting.gesture(player, Casting.Gesture.GROUND, HunterSigns.COLOUR[3]);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.9F, 0.9F);
	}

	/**
	 * Whether {@code e} can be turned to fight for a hunter: a creature with a will, not one of the cursed, a boss, anyone's
	 * already (a thrall, someone's pet or beast), or a worker (as a broken will never takes one, {@code VarroArts}).
	 */
	static boolean turnable(LivingEntity e) {
		return e instanceof Mob && !(e instanceof Player) && !(e instanceof Worker) && !BossBars.boss(e) && !MonsterKinds.is(e, MonsterKinds.CURSED)
			&& Thralls.tag(e) == null && !(e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerReference() != null);
	}

	/** The Charm's turning: the foe in the look fights for the hunter. False when there was nothing to turn. */
	private static boolean turn(ServerPlayer player, ServerLevel level) {
		LivingEntity sighted = Arcana.sighted(player);
		if (!(sighted instanceof Mob mob) || !turnable(mob) || mob.distanceTo(player) > TURN_REACH) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.hunter.no_turn"));
			return false;
		}
		Casting.gesture(player, Casting.Gesture.GIVE, HunterSigns.COLOUR[4]);
		if (Saves.resist(mob, Saves.Kind.CHARM)) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6F, 0.7F);
			return true;
		}
		int ticks = Math.round(TURN_TICKS * charmTime(player));
		turned(player, level, mob, ticks);
		Mob next = spread(player, level, mob, HunterStrongSigns::turnable);
		if (next != null) {
			turned(player, level, next, ticks);
		}
		return true;
	}

	private static void turned(ServerPlayer player, ServerLevel level, Mob mob, int ticks) {
		Thralls.sway(level, mob, player.getUUID(), ticks);
		Fx.sigil(level, mob.position().add(0.0, 0.05, 0.0), 1.2F, HunterSigns.COLOUR[4], 40);
		Fx.orb(level, mob.position().add(0.0, mob.getBbHeight() + 0.3, 0.0), 0.4F, HunterSigns.COLOUR[4], 40);
		level.sendParticles(Fx.mote(HunterSigns.COLOUR[4], 1.0F), mob.getX(), mob.getY(0.8), mob.getZ(), 12, 0.3, 0.4, 0.3, 0.01);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	// ---- the upgrades, for the plain signs and the strong forms alike ------------------------------------------------------

	/** A foe shoved (by the cone or the ring): the hunter's pick, a chill or a stun. */
	static void shoved(ServerPlayer player, ServerLevel level, LivingEntity e) {
		if (has(player, SHOVE_CHILL)) {
			e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CHILL_TICKS, CHILL_AMP), player);
			if (e.canFreeze()) {
				e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze(), e.getTicksFrozen() + CHILL_FROST));
			}
			level.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY(0.6), e.getZ(), 10, 0.3, 0.4, 0.3, 0.02);
		} else if (has(player, SHOVE_STUN) && !HunterSigns.heavy(e) && HeldFast.afflict(e, STUN_TICKS)) {
			Fx.burst(level, e.getX(), e.getY() + e.getBbHeight() + 0.2, e.getZ(), HunterSigns.COLOUR[0], 0.6F, 6, 0.25, 0.1, 0.25);
		}
	}

	/** The Flame's harm on one foe: a crit by flame glyph stones, the burn, and (the upgrade) its armour softened. */
	static void burn(ServerPlayer player, ServerLevel level, LivingEntity e, float harm, float seconds) {
		if (player.getRandom().nextFloat() < GlyphStones.share(player, 1)) {
			harm *= FLAME_CRIT;
			level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY(0.7), e.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
		}
		// (a stack is laid only by fire that landed, not by a pulse the hurt time turned away)
		boolean landed = e.hurtServer(level, level.damageSources().indirectMagic(player, player), harm);
		e.igniteForSeconds(seconds);
		if (landed && has(player, FLAME_SOFTEN) && e.isAlive()) {
			soften(e, level.getGameTime());
		}
	}

	/** (The upgrade) the fire on the foes in {@code hit} leaps to other burning foes within {@link #LEAP_RANGE} of them. */
	static void leap(ServerPlayer player, ServerLevel level, List<LivingEntity> hit, float harm) {
		if (hit.isEmpty() || !has(player, FLAME_LEAP)) {
			return;
		}
		List<LivingEntity> leapt = new ArrayList<>();
		for (LivingEntity from : hit) {
			for (LivingEntity to : CombatArts.foes(level, player, from.getBoundingBox().inflate(LEAP_RANGE))) {
				if (to.isOnFire() && !hit.contains(to) && !leapt.contains(to) && to.distanceTo(from) <= LEAP_RANGE && !ours(player, to)) {
					leapt.add(to);
					Fx.stroke(level, from.position().add(0.0, from.getBbHeight() * 0.6, 0.0), to.position().add(0.0, to.getBbHeight() * 0.6, 0.0), 0.25F,
						HunterSigns.COLOUR[1]);
				}
			}
		}
		for (LivingEntity to : leapt) {
			to.hurtServer(level, level.damageSources().indirectMagic(player, player), harm * LEAP_SHARE);
			to.igniteForSeconds(HunterSigns.FLAME_BURN);
		}
	}

	/** One more stack of softened armour on {@code e}, under our own modifier (never another's). */
	private static void soften(LivingEntity e, long now) {
		Soft was = SOFT.get(e);
		int stacks = Math.min(SOFTEN_MOST, (was == null || was.until() <= now ? 0 : was.stacks()) + 1);
		SOFT.put(e, new Soft(stacks, now + SOFTEN_TICKS));
		AttributeInstance armour = e.getAttribute(Attributes.ARMOR);
		if (armour != null) {
			armour.addOrUpdateTransientModifier(new AttributeModifier(SOFTENED, -SOFTEN_PER * stacks, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	private static void hardened(LivingEntity e) {
		AttributeInstance armour = e.getAttribute(Attributes.ARMOR);
		if (armour != null) {
			armour.removeModifier(SOFTENED);
		}
	}

	/** A hunter's ward is up ({@code living}: the strong form) for {@code ticks}; a ward glyph stone gives it more to soak. */
	static void warded(ServerPlayer player, boolean living, int ticks) {
		float room = WARD_STONE * GlyphStones.share(player, 2);
		AttributeInstance max = player.getAttribute(Attributes.MAX_ABSORPTION);
		if (room > 0.0F && max != null) {
			max.addOrUpdateTransientModifier(new AttributeModifier(WARD_ROOM, room, AttributeModifier.Operation.ADD_VALUE));
			player.setAbsorptionAmount(player.getAbsorptionAmount() + room);
		} else if (max != null) {
			max.removeModifier(WARD_ROOM);
		}
		WARDS.put(player.getUUID(), new Ward(player.level().getGameTime() + ticks, living, room));
	}

	/** The hunter's ward is down (spent or faded): the room a ward stone gave is taken back. */
	private static void unwarded(ServerPlayer player) {
		WARDS.remove(player.getUUID());
		AttributeInstance max = player.getAttribute(Attributes.MAX_ABSORPTION);
		if (max != null) {
			max.removeModifier(WARD_ROOM);
		}
	}

	/** The ward was soaked through: (the upgrade) it bursts, throwing every foe near outward. */
	private static void broken(ServerPlayer player) {
		unwarded(player);
		if (!has(player, WARD_BURST) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		float strength = HunterWays.signStrength(player);
		for (LivingEntity e : CombatArts.foes(level, player, player.getBoundingBox().inflate(BURST_RANGE))) {
			if (e.distanceTo(player) > BURST_RANGE || ours(player, e)) {
				continue;
			}
			Vec3 out = e.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			e.push(out.x * BURST_PUSH * strength, BURST_LIFT, out.z * BURST_PUSH * strength);
			e.syncVelocity = true;
		}
		Fx.blast(level, player.position().add(0.0, 1.0, 0.0), (float) BURST_RANGE, HunterSigns.COLOUR[2]);
		Fx.ring(level, player.position().add(0.0, 0.2, 0.0), (float) BURST_RANGE, HunterSigns.COLOUR[2]);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/**
	 * A blow on {@code target} (from {@link HunterWays#dealt}): a hunter's ward that soaks it heals a little (the living ward)
	 * and (the upgrade) throws the striker back. A blow the hurt time will turn away soaks nothing.
	 */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (!(target instanceof ServerPlayer player) || amount <= 0.0F || target.hurtTime > 0 || player.getAbsorptionAmount() <= 0.0F) {
			return amount;
		}
		Ward ward = WARDS.get(player.getUUID());
		if (ward == null || !(player.level() instanceof ServerLevel level)) {
			return amount;
		}
		if (ward.living()) {
			player.heal(LIVING_HEAL);
			level.sendParticles(Fx.mote(HunterSigns.COLOUR[2], 0.8F), player.getX(), player.getY(0.6), player.getZ(), 5, 0.3, 0.4, 0.3, 0.01);
		}
		if (source.getEntity() instanceof LivingEntity striker && striker != player && striker.distanceTo(player) <= THROW_REACH && has(player, WARD_THROW)) {
			Vec3 out = striker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? player.getLookAngle().multiply(1.0, 0.0, 1.0) : out.normalize();
			float strength = HunterWays.signStrength(player);
			striker.push(out.x * THROW_PUSH * strength, BURST_LIFT, out.z * THROW_PUSH * strength);
			striker.syncVelocity = true;
			Fx.ring(level, player.position().add(0.0, 1.0, 0.0), 1.2F, HunterSigns.COLOUR[2]);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.8F, 1.3F);
		}
		return amount;
	}

	/**
	 * (The Charm's upgrade) the charm spreads from {@code first} to the nearest other creature within {@link #SPREAD_RANGE} that
	 * {@code may} take it, unless its Wits save turns it away. The one it spread to, or null.
	 */
	static @Nullable Mob spread(ServerPlayer player, ServerLevel level, Mob first, Predicate<LivingEntity> may) {
		if (!has(player, CHARM_SPREAD)) {
			return null;
		}
		Mob next = level.getEntitiesOfClass(Mob.class, first.getBoundingBox().inflate(SPREAD_RANGE), m -> m != first && m.isAlive() && may.test(m)
				&& m.distanceTo(first) <= SPREAD_RANGE).stream()
			.min(java.util.Comparator.comparingDouble(first::distanceToSqr)).orElse(null);
		if (next == null) {
			return null;
		}
		Fx.stroke(level, first.position().add(0.0, first.getBbHeight() * 0.7, 0.0), next.position().add(0.0, next.getBbHeight() * 0.7, 0.0), 0.2F,
			HunterSigns.COLOUR[4]);
		return Saves.resist(next, Saves.Kind.CHARM) ? null : next;
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!STREAMS.isEmpty()) {
			for (UUID id : List.copyOf(STREAMS.keySet())) {
				Stream s = STREAMS.get(id);
				if (s == null) {
					// (broken this tick by another's flame: a blow on a held working ends it)
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				long now = s.level().getGameTime();
				if (player == null || !player.isAlive() || player.level() != s.level() || Downed.isDowned(player) || HeldFast.locked(player)
					|| now - s.began() >= STREAM_MOST || !player.isCreative() && player.getFoodData().getFoodLevel() < HunterSigns.MIN_FOOD) {
					if (player != null) {
						end(player, true);
					} else {
						STREAMS.remove(id);
					}
					continue;
				}
				if (now >= s.next()) {
					STREAMS.put(id, new Stream(s.level(), s.began(), now + STREAM_EVERY));
					pulse(player, s.level());
				}
			}
		}
		if (!CIRCLES.isEmpty()) {
			for (Iterator<Circle> it = CIRCLES.iterator(); it.hasNext(); ) {
				Circle c = it.next();
				ServerPlayer owner = server.getPlayerList().getPlayer(c.owner());
				long now = c.level().getGameTime();
				if (owner == null || owner.level() != c.level() || now >= c.until()) {
					it.remove();
					continue;
				}
				if (now % 20 == 0) {
					Fx.sigil(c.level(), c.at().add(0.0, 0.05, 0.0), (float) c.radius(), HunterSigns.COLOUR[3], 22);
				}
				if (now % CIRCLE_EVERY != 0) {
					continue;
				}
				AABB box = new AABB(c.at(), c.at()).inflate(c.radius(), 1.5, c.radius()).move(0.0, 0.5, 0.0);
				for (LivingEntity foe : CombatArts.foes(c.level(), owner, box)) {
					if (!ours(owner, foe) && Math.hypot(foe.getX() - c.at().x, foe.getZ() - c.at().z) <= c.radius()) {
						foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOW_TICKS, SLOW_AMP), owner);
					}
				}
			}
		}
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		if (!SOFT.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, Soft>> it = SOFT.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<LivingEntity, Soft> e = it.next();
				LivingEntity foe = e.getKey();
				if (foe.isRemoved() || !foe.isAlive() || e.getValue().until() <= foe.level().getGameTime()) {
					hardened(foe);
					it.remove();
				}
			}
		}
		if (!WARDS.isEmpty()) {
			for (UUID id : List.copyOf(WARDS.keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null) {
					WARDS.remove(id);
				} else if (!WARDS.containsKey(id)) {
					continue;
				} else if (WARDS.get(id).until() <= player.level().getGameTime() || !player.hasEffect(MobEffects.ABSORPTION)) {
					unwarded(player);
				}
			}
		}
	}
}
