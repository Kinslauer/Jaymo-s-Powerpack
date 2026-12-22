package com.jaymospowers.combat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.67) Attack tells for every mob. Andy: "Can you make every mob use this glint mechanic?" Kingdoms' fighters already
 * wind up their Better Combat swings with a glint; every other melee mob (vanilla's goal-driven ones, the brain-driven
 * piglins and hoglins, and every modded mob that attacks through either) now does too. Its blow no longer lands the
 * instant it's thrown: a glint shows at its weapon or head, and the blow lands {@link #WINDUP} ticks later if its target
 * is still in reach and in sight (step back or dodge and it whiffs, raise a guard and you can parry it). Its attack
 * cooldown runs as before. White: parryable. Red: heavy ({@link #HEAVY_DAMAGE} attack damage or more, or a body
 * {@link #HEAVY_WIDTH} wide), which carries {@link Guard#UNPARRYABLE_TAG} as it lands, so a guard blocks it unless it
 * was raised tight to the blow ({@link Guard#RED_PARRY_TICKS}), which parries it perfectly.
 * <p>
 * The blows are taken in {@code mixin/AttackTellGoalMixin} (MeleeAttackGoal) and {@code mixin/AttackTellBrainMixin}
 * (the MeleeAttack behaviour).
 * <p>
 * (0.20.4) Andy: "the particle effect for attack indicators should be more visible, and a sound should play like for
 * time flow. maybe a star or flash in the respective color". The glint is now our own {@link Glint}: a full-bright
 * four-point star in the tell's colour (the client's {@code TellGlintParticle}) that pops, turns and holds through the
 * wind-up, a small white-hot star at its heart, and a ring of dust in the colour. It's sent to everyone near even on
 * reduced particles. The mob sounds a high bell for a light blow or grunts over a low drum for a heavy one.
 * Kingdoms' fighters and gunners use the same glint ({@link #glint}).
 * <p>
 * Andy: "enemies should telegraph attacks more and get closer before swinging". The wind-up is longer, and the mob
 * holds its arms up through it ({@link #hold}: zombies, skeletons, illagers raise them), steps in
 * {@link #LUNGE_LEAD} ticks before the blow, and only throws its arm when the blow falls (vanilla swung it with the
 * glint, so the arm was down again before the hit). It starts the wind-up only from {@link #START_REACH_SHARE} of its
 * reach ({@link #closeEnough}, checked by the mixins before the attack cooldown is spent), so it walks up to you instead
 * of glinting from the edge of its reach and whiffing; the blow still lands anywhere in its full reach.
 * <p>
 * Andy (2026-11-24): "armed enemies should [not] attack with unblockables EVERY attack anymore, it should be closer to
 * 20%. and the windup should be longer so players can react". A heavy hitter's blow ({@link #HEAVY_DAMAGE}) is red only
 * {@link #RED_CHANCE} of the time ({@link #red}; a body {@link #HEAVY_WIDTH} wide still always is), and a red blow
 * winds up {@link #HEAVY_WINDUP} ticks instead of {@link #WINDUP}, its star held as long.
 * <p>
 * Andy (2026-12-02): "the red glint should appear right before the attack comes out ... not at the beginning. so the
 * timings can get very unpredictable from skilled players", and "npcs should use EVERYTHING we can". A red blow is
 * charged as a player's held heavy is: the mob holds its arms up for a wind-up of no set length
 * ({@link #HEAVY_WINDUP_LEAST} to {@link #HEAVY_WINDUP_MOST} ticks) with no star, and the red star, the drum and the
 * crosshair cue come only {@link #RED_LEAD_LEAST} to {@link #RED_LEAD_MOST} ticks before it lands.
 * <p>
 * Andy (2026-11-26): "i really like the lunge the necrophages do, that should extend to our zombies and husks, and they
 * should be telegraphed with a yellow indicator spark, meaning you should dodge or parry, but you cant block. so now
 * there will be three teirs of attack, white, yellow and red". The third tier is "yellow" ({@link #YELLOW_TELL_COLOR}: a violet
 * star since Andy's accessibility picks, 2026-12-19, as its old gold read the same as the parry window's; and a ping between the white bell and the red drum): a blow that can't be blocked ({@link Guard#UNBLOCKABLE_TAG}),
 * only parried in its window or dodged. Mobs throw yellow blows in their leaps ({@link Pounce}, {@link LungeGoal}); other
 * code calls {@link #yellow} or {@link #tellYellow} for the star and the ping.
 * <p>
 * Cues follow the body (docs/Crowd-Fights-Plan.md, step 4): a star told at a creature ({@link #tell}, {@link #tellYellow},
 * and every mob's own wind-up) rides its hand or head as it moves and turns ({@link Glint#follow}), and goes the moment the
 * blow is called off ({@link #cancel}: a flinch spoils it, a dash ends a player's swing), so no star is left hanging where
 * the blow was meant to be.
 * <p>
 * Andy (2026-12-11): "I need the attack indicators to better signify the type of attack coming. The markers should form
 * into a straight line for middle, up arrow for high, and down arrow for low. the particles should form together solid at
 * the last .8s so you can still react." A blow at a player comes on a line, and beside its star a {@link Shape} of
 * {@link #SHAPE_MOTES} motes shows it: a straight line across for the middle, an up arrow for high, a down arrow for low,
 * about half a block tall. The motes drift in loose and gather, and stand solid for the last {@link #SHAPE_SOLID} ticks
 * before the blow lands (his picks page). So that there's always that long to read it, a blow at a player winds up
 * longer: a plain one {@link #LINED_WINDUP} ticks (a short gather, then solid); a veteran pressing and a punish skip the
 * gather and wind up {@link #SHAPE_SOLID}; a red charge's star and shape come out, already solid, {@link #SHAPE_SOLID}
 * ticks before it lands, its charge still of no set length. A veteran's feint turns the blade only while the motes are
 * still gathering ({@link #FEINT_LEAD}), so a solid shape is always the line the blow lands on.
 * <p>
 * Andy (2026-12-16): "the star attack indicator should be removed everywhere that it appears" ... "just the red star for
 * heavy blows"; the line's motes went with the white and gold stars ("i thought we removed those": the small mark round
 * the crosshair, {@code IncomingBlowsClient.nearMark}, shows the line now). Only a red blow still shows its star; every
 * blow warns with its striker's own sound ({@link #warning}). The wind-up timings above are unchanged.
 */
public final class AttackTells {
	/** Ticks from the glint to the blow; for a red blow, longer, so there's time to see it and roll, step or block. */
	public static final int WINDUP = 14, HEAVY_WINDUP = 20;
	/**
	 * A blow at a player: its {@link Shape} stands solid for the last {@link #SHAPE_SOLID} ticks (0.8 s), and a plain one
	 * winds up {@link #LINED_WINDUP} ticks, the motes gathering before that. A feint turns the blade this many ticks before
	 * the shape goes solid, and only in a gather at least twice that long.
	 */
	public static final int SHAPE_SOLID = 16, LINED_WINDUP = 22, FEINT_LEAD = 3;
	/** Motes in a shape, and its height (blocks; a middle line is as wide). */
	public static final int SHAPE_MOTES = 9;
	public static final float SHAPE_SIZE = 0.5F;
	/**
	 * A red blow is charged: its wind-up runs anywhere from {@link #HEAVY_WINDUP_LEAST} to {@link #HEAVY_WINDUP_MOST}
	 * ticks, and its red star shows only {@link #RED_LEAD_LEAST} to {@link #RED_LEAD_MOST} ticks before it lands
	 * ({@link #windUp}).
	 */
	public static final int HEAVY_WINDUP_LEAST = 14, HEAVY_WINDUP_MOST = 30, RED_LEAD_LEAST = 9, RED_LEAD_MOST = 12;
	/** The share of a heavy hitter's blows that are red (parried only with tight timing); the rest glint white. */
	public static final float RED_CHANCE = 0.2F;
	/**
	 * (2026-12-09) A veteran ({@link GuardStances#veteran}) playing for posture ({@link Poise}): its own bar this full, it
	 * backs off this share of the time at this pace; its foe's this full, it presses: white wind-ups this much shorter, and
	 * this share of its blows red.
	 */
	public static final float BACK_OFF_AT = 0.7F, BACK_OFF_CHANCE = 0.6F, BACK_OFF_PACE = 0.6F;
	public static final float PRESS_AT = 0.6F, PRESS_WINDUP = 0.7F, PRESS_RED = 0.25F;
	/** The wind-up starts only with the target inside this share of the mob's reach (past its own body). */
	static final double START_REACH_SHARE = 0.55;
	/** Vanilla's reach past the body for a mob holding nothing with an attack range (Mob.DEFAULT_ATTACK_REACH). */
	static final double DEFAULT_REACH = Math.sqrt(2.04F) - 0.6F;
	/** The step in: this many ticks before the blow, this fast (blocks a tick) toward the target. */
	static final int LUNGE_LEAD = 3;
	static final double LUNGE_SPEED = 0.25;
	/** A blow this heavy (attack damage), or from a body this wide (blocks), may come red. */
	public static final double HEAVY_DAMAGE = 10.0, HEAVY_WIDTH = 1.35;
	public static final int TELL_COLOR = 0xFFFFFF, HEAVY_TELL_COLOR = 0xE02020, YELLOW_TELL_COLOR = 0xB57BFF;
	public static final float TELL_SIZE = 1.2F;
	/** (0.20.4) The star's size (1 = about a block across), a heavy blow's, and its white heart's share. */
	public static final float GLINT_SIZE = 0.8F, HEAVY_GLINT_SIZE = 1.1F, YELLOW_GLINT_SIZE = 0.95F, CORE_SHARE = 0.45F;
	/**
	 * Andy (2026-12-16): "no more bell, instead always a sound cue from the mob's sound palate" ... "attack sounds pitched
	 * according to hit strength" ... "keep the grunt and drum, emphasise the weight of the attack" ... "vary them all so the
	 * player doesnt hear the same one all the time". A blow's warning is its striker's own attack sound (or, for one with
	 * none, its idle sound; a player's swing sound for a player), pitched by the blow's weight: high for a light blow
	 * ({@link #LIGHT}), middling for one that can't be blocked ({@link #YELLOW}), low for a heavy one ({@link #HEAVY}),
	 * with a heavy blow's grunt and drum under it. Every pitch and volume is rolled a little each time.
	 */
	public static final int LIGHT = 0, YELLOW = 1, HEAVY = 2;
	/** The striker's sound: its pitch by weight (light, yellow, heavy), how far either way it is rolled, and its volume (least, most). */
	public static final float[] VOICE_PITCH = {1.25F, 1.0F, 0.75F};
	public static final float VOICE_PITCH_ROLL = 0.12F, VOICE_VOLUME_LEAST = 0.75F, VOICE_VOLUME_MOST = 1.0F;
	/** A heavy blow's grunt and drum (pitch least/most, volume least/most); a yellow blow's soft drum. */
	public static final float GRUNT_PITCH_LEAST = 0.85F, GRUNT_PITCH_MOST = 1.05F, GRUNT_VOLUME_LEAST = 0.75F, GRUNT_VOLUME_MOST = 0.95F;
	public static final float DRUM_PITCH_LEAST = 0.6F, DRUM_PITCH_MOST = 0.8F, DRUM_VOLUME_LEAST = 0.7F, DRUM_VOLUME_MOST = 0.9F;
	public static final float YELLOW_DRUM_PITCH_LEAST = 0.9F, YELLOW_DRUM_PITCH_MOST = 1.1F, YELLOW_DRUM_VOLUME = 0.4F;
	/**
	 * The heavy and the yellow blow's drums: the note block's bass drum, as our own sounds so the game's subtitles say
	 * "Heavy blow coming" and "Unblockable blow coming", not "Note Block plays" (Andy's accessibility pick b5, 2026-12-19).
	 */
	public static final SoundEvent HEAVY_DRUM = SoundEvent.createVariableRangeEvent(JaymosPowers.id("tell.drum_heavy")),
		YELLOW_DRUM = SoundEvent.createVariableRangeEvent(JaymosPowers.id("tell.drum_unblockable"));
	/** How far (blocks) round a tell with no body given its striker is looked for, by the edge of its box. */
	static final double STRIKER_REACH = 1.5;

	/** One sound of a warning: what, how loud, how high. */
	public record Voice(SoundEvent sound, float volume, float pitch) {
	}

	/** Mobs with an attack sound of their own. */
	private static final Map<net.minecraft.world.entity.EntityType<?>, SoundEvent> ATTACK_SOUNDS = Map.of(
		net.minecraft.world.entity.EntityTypes.RAVAGER, SoundEvents.RAVAGER_ATTACK,
		net.minecraft.world.entity.EntityTypes.HOGLIN, SoundEvents.HOGLIN_ATTACK,
		net.minecraft.world.entity.EntityTypes.ZOGLIN, SoundEvents.ZOGLIN_ATTACK,
		net.minecraft.world.entity.EntityTypes.IRON_GOLEM, SoundEvents.IRON_GOLEM_ATTACK,
		net.minecraft.world.entity.EntityTypes.WARDEN, SoundEvents.WARDEN_ATTACK_IMPACT,
		net.minecraft.world.entity.EntityTypes.POLAR_BEAR, SoundEvents.POLAR_BEAR_WARNING);
	/** A player's swing sounds, one picked each time. */
	private static final SoundEvent[] PLAYER_SWINGS = {SoundEvents.PLAYER_ATTACK_STRONG, SoundEvents.PLAYER_ATTACK_SWEEP, SoundEvents.PLAYER_ATTACK_KNOCKBACK};

	/** The warning for a blow of {@code weight} ({@link #LIGHT}, {@link #YELLOW}, {@link #HEAVY}) from {@code striker} (null: a swing's whoosh). */
	public static java.util.List<Voice> warning(@Nullable LivingEntity striker, int weight, net.minecraft.util.RandomSource random) {
		java.util.List<Voice> voices = new ArrayList<>(3);
		float pitch = VOICE_PITCH[Mth.clamp(weight, LIGHT, HEAVY)] + (random.nextFloat() * 2.0F - 1.0F) * VOICE_PITCH_ROLL;
		voices.add(new Voice(strikerSound(striker, random), Mth.lerp(random.nextFloat(), VOICE_VOLUME_LEAST, VOICE_VOLUME_MOST), pitch));
		if (weight == HEAVY) {
			voices.add(new Voice(Seize.GRUNT, Mth.lerp(random.nextFloat(), GRUNT_VOLUME_LEAST, GRUNT_VOLUME_MOST),
				Mth.lerp(random.nextFloat(), GRUNT_PITCH_LEAST, GRUNT_PITCH_MOST)));
			voices.add(new Voice(HEAVY_DRUM, Mth.lerp(random.nextFloat(), DRUM_VOLUME_LEAST, DRUM_VOLUME_MOST),
				Mth.lerp(random.nextFloat(), DRUM_PITCH_LEAST, DRUM_PITCH_MOST)));
		} else if (weight == YELLOW) {
			voices.add(new Voice(YELLOW_DRUM, YELLOW_DRUM_VOLUME,
				Mth.lerp(random.nextFloat(), YELLOW_DRUM_PITCH_LEAST, YELLOW_DRUM_PITCH_MOST)));
		}
		return voices;
	}

	/** {@code striker}'s attack sound, else its idle sound, a player's swing for a player, a plain whoosh failing all. */
	private static SoundEvent strikerSound(@Nullable LivingEntity striker, net.minecraft.util.RandomSource random) {
		if (striker instanceof net.minecraft.world.entity.player.Player) {
			return PLAYER_SWINGS[random.nextInt(PLAYER_SWINGS.length)];
		}
		if (striker != null) {
			SoundEvent own = ATTACK_SOUNDS.get(striker.getType());
			if (own != null) {
				return own;
			}
			if (striker instanceof Mob mob) {
				SoundEvent idle = ((com.jaymospowers.mixin.MobGoalsAccessor) mob).jaymospowers$ambientSound();
				if (idle != null) {
					return idle;
				}
			}
		}
		return SoundEvents.PLAYER_ATTACK_SWEEP;
	}

	/** The warning played at {@code at} for everyone near; {@code striker} null: whoever's body is there, if anyone's. */
	public static void warn(ServerLevel level, Vec3 at, @Nullable LivingEntity striker, int weight) {
		LivingEntity by = striker != null ? striker : strikerAt(level, at);
		for (Voice voice : warning(by, weight, level.getRandom())) {
			level.playSound(null, at.x, at.y, at.z, voice.sound(), SoundSource.HOSTILE, voice.volume(), voice.pitch());
		}
	}

	/** The body nearest {@code at}, its box within {@link #STRIKER_REACH}; null if none. */
	private static @Nullable LivingEntity strikerAt(ServerLevel level, Vec3 at) {
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(STRIKER_REACH))) {
			double distance = near.getBoundingBox().getCenter().distanceToSqr(at);
			if (near.isAlive() && distance < bestDistance) {
				best = near;
				bestDistance = distance;
			}
		}
		return best;
	}
	/**
	 * Andy (2026-12-03): "reduce the size of the spark by 80%", then of whose: "every star". Every tell's ring of dust is
	 * drawn at this share of its old size and spread; the star and its heart are shrunk in the client's
	 * {@code TellGlintParticle.SIZE}, so a star from any caller (ours, Kingdoms', a player's swing at you) is.
	 */
	public static final float STAR_SHARE = 0.2F;
	/** (0.20.4) Players further than this (blocks) don't get the star (the vanilla particle range). */
	static final double GLINT_RANGE = 48.0;
	/** Reach slack (blocks) for a target that stepped a little since the wind-up began. */
	static final double REACH_SLACK = 0.25;

	/**
	 * (0.20.4) The tell's star: this colour (0xRRGGBB), this size. The star has a dark rim so it reads on pale skin and
	 * bright sky; its white heart ({@code core}, {@link #GLINT_CORE}) has none. It holds through a wind-up of
	 * {@code windup} ticks (0: {@link #WINDUP}). With {@code follow} (an entity id, -1 for none) it rides that body, kept
	 * where it was put on it as the body moves and turns, and goes with the body or when its blow is called off ({@link #cancel}).
	 */
	public record Glint(int color, float scale, boolean core, int windup, int follow) implements ParticleOptions {
		public static final MapCodec<Glint> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.INT.optionalFieldOf("color", TELL_COLOR).forGetter(Glint::color),
			Codec.FLOAT.optionalFieldOf("scale", 1.0F).forGetter(Glint::scale),
			Codec.BOOL.optionalFieldOf("core", false).forGetter(Glint::core),
			Codec.INT.optionalFieldOf("windup", 0).forGetter(Glint::windup),
			Codec.INT.optionalFieldOf("follow", -1).forGetter(Glint::follow)).apply(i, Glint::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Glint> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, Glint::color, ByteBufCodecs.FLOAT, Glint::scale, ByteBufCodecs.BOOL, Glint::core,
			ByteBufCodecs.VAR_INT, Glint::windup, ByteBufCodecs.VAR_INT, Glint::follow, Glint::new);

		public Glint(int color, float scale, boolean core) {
			this(color, scale, core, 0, -1);
		}

		public Glint(int color, float scale, boolean core, int windup) {
			this(color, scale, core, windup, -1);
		}

		@Override
		public ParticleType<?> getType() {
			return core ? GLINT_CORE : GLINT;
		}
	}

	public static final ParticleType<Glint> GLINT = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("tell_glint"),
		FabricParticleTypes.complex(true, Glint.CODEC, Glint.STREAM_CODEC));
	public static final ParticleType<Glint> GLINT_CORE = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("tell_glint_core"),
		FabricParticleTypes.complex(true, Glint.CODEC, Glint.STREAM_CODEC));

	/**
	 * One mote ({@code index} of {@link #SHAPE_MOTES}) of a blow's line shape beside its star: {@code line} ({@link GuardStances})
	 * picks the shape, a straight line across, an up arrow or a down arrow, in this colour. The client's
	 * {@code TellShapeParticle} drifts it in from loose and sets it in place {@code solid} ticks before the end of a wind-up
	 * of {@code windup} ticks; with {@code follow} (an entity id, -1 for none) it rides that body like the star.
	 */
	public record Shape(int color, int line, int index, int windup, int solid, int follow) implements ParticleOptions {
		public static final MapCodec<Shape> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			Codec.INT.optionalFieldOf("color", TELL_COLOR).forGetter(Shape::color),
			Codec.INT.optionalFieldOf("line", GuardStances.MID).forGetter(Shape::line),
			Codec.INT.optionalFieldOf("index", 0).forGetter(Shape::index),
			Codec.INT.optionalFieldOf("windup", 0).forGetter(Shape::windup),
			Codec.INT.optionalFieldOf("solid", SHAPE_SOLID).forGetter(Shape::solid),
			Codec.INT.optionalFieldOf("follow", -1).forGetter(Shape::follow)).apply(i, Shape::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shape> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.INT, Shape::color, ByteBufCodecs.VAR_INT, Shape::line, ByteBufCodecs.VAR_INT, Shape::index,
			ByteBufCodecs.VAR_INT, Shape::windup, ByteBufCodecs.VAR_INT, Shape::solid, ByteBufCodecs.VAR_INT, Shape::follow, Shape::new);

		@Override
		public ParticleType<?> getType() {
			return SHAPE;
		}
	}

	public static final ParticleType<Shape> SHAPE = Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("tell_shape"),
		FabricParticleTypes.complex(true, Shape.CODEC, Shape.STREAM_CODEC));

	/** Server → players near: the blow {@code owner} (entity id) was winding up is off; its stars and its cue go now. */
	public record Called(int owner) implements CustomPacketPayload {
		public static final Type<Called> TYPE = new Type<>(JaymosPowers.id("tell_called_off"));
		public static final StreamCodec<ByteBuf, Called> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Called::owner, Called::new);

		@Override
		public Type<Called> type() {
			return TYPE;
		}
	}

	/**
	 * A blow on its way: on {@code line} ({@link GuardStances}), switched to {@code feintTo} at {@code feintAt} (-1: no feint);
	 * a charged red one's star shows at {@code tellAt} (-1: shown already, or white).
	 */
	private record Pending(LivingEntity target, long hitAt, boolean heavy, int line, long feintAt, int feintTo, long tellAt) {
		Pending(LivingEntity target, long hitAt, boolean heavy) {
			this(target, hitAt, heavy, GuardStances.MID, -1L, GuardStances.MID, -1L);
		}
	}


	private static final Map<Mob, Pending> PENDING = new IdentityHashMap<>();

	private AttackTells() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Called.TYPE, Called.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(AttackTells::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> PENDING.clear());
	}

	/**
	 * A melee blow thrown by {@code mob} at {@code target}: the glint now and the blow after the wind-up. Always false
	 * (nothing landed yet); the callers drop the result, as vanilla does.
	 */
	public static boolean windUp(Mob mob, ServerLevel level, Entity target) {
		return windUp(mob, level, target, 0);
	}

	/**
	 * {@link #windUp(Mob, ServerLevel, Entity)}, but with {@code quick} above 0 a white blow that winds up only that many
	 * ticks: a mob punishing a swing that missed ({@link Tempo#punish}).
	 */
	public static boolean windUp(Mob mob, ServerLevel level, Entity target, int quick) {
		if (!Dismember.canAttack(mob)) {
			return false;
		}
		if (!(target instanceof LivingEntity living)) {
			if (!Dismember.armless(mob)) {
				mob.swingForAttack(InteractionHand.MAIN_HAND);
			}
			return mob.doHurtTarget(level, target);
		}
		if (BeastMoments.holdsOff(mob)) {
			// (Fiery beasts) knocked down, or backing off, rearing or skittering after a parry or stun: no blow just now
			return false;
		}
		if (PENDING.containsKey(mob) || Crowds.waiting(mob)) {
			// ((0.21.20) one waiting its turn holds its blow, Crowds)
			return false;
		}
		// (2026-12-09) a veteran plays for posture (Andy's posture page, n2: "they press harder when your bar is high and back
		// off when theirs is"): its own bar high, it gives ground instead of swinging (and so steadies faster); its foe's high, it
		// presses, quicker white blows and more red ones
		boolean veteran = quick <= 0 && GuardStances.veteran(mob);
		if (veteran && Poise.fill(mob) >= BACK_OFF_AT && mob.getRandom().nextFloat() < BACK_OFF_CHANCE) {
			mob.getMoveControl().strafe(-BACK_OFF_PACE, 0.0F);
			return false;
		}
		// (2026-12-15) Andy: "Experienced mobs stop attacking into your traps and counters". A veteran won't swing into a long or
		// hanging guard held lowered and facing it (GuardForms.HELD: it parries the first blow), nor into the moment after a
		// parry when every blow is turned (Guard.countering): it circles for an opening, or answers the held guard with a red
		// blow, which no held guard turns
		boolean trapRed = false;
		if (veteran && living instanceof net.minecraft.server.level.ServerPlayer defender) {
			boolean trap = GuardForms.facing(defender, mob);
			if (trap) {
				trapRed = mob.getRandom().nextFloat() < GuardForms.TRAP_RED;
			}
			if (Guard.countering(defender) || trap && !trapRed) {
				mob.getMoveControl().strafe(-GuardForms.TRAP_BACK, (mob.getId() & 1) == 0 ? GuardForms.TRAP_CIRCLE : -GuardForms.TRAP_CIRCLE);
				return false;
			}
		}
		boolean press = veteran && Poise.fill(living) >= PRESS_AT;
		boolean heavy = quick <= 0 && (red(mob) || trapRed || press && mob.getRandom().nextFloat() < PRESS_RED);
		long now = level.getGameTime();
		// a red blow is charged: a rolled wind-up, its star (and line) only shown its lead before it lands, in the tick. At a
		// player every blow gives its shape the full SHAPE_SOLID ticks solid: a plain one gathers first, the rest come solid
		boolean atPlayer = living instanceof net.minecraft.world.entity.player.Player;
		int windup = quick > 0 ? (atPlayer ? Math.max(quick, SHAPE_SOLID) : quick)
			: heavy ? Mth.randomBetweenInclusive(mob.getRandom(), atPlayer ? SHAPE_SOLID : HEAVY_WINDUP_LEAST, HEAVY_WINDUP_MOST)
			: press ? (atPlayer ? SHAPE_SOLID : Math.round(WINDUP * PRESS_WINDUP)) : atPlayer ? LINED_WINDUP : WINDUP;
		long hitAt = now + windup;
		long tellAt = heavy ? hitAt - (atPlayer ? SHAPE_SOLID : redLead(mob)) : -1L;
		// (guard stances) the blow comes on a line, shown by the glint and its shape; a veteran may show one and switch while
		// the shape still gathers (a red one doesn't feint: its line shows only as it comes out). Andy (2026-12-15): "everyone
		// fighting period, it should all be one combat system. with directional readable attacks": a blow at anyone comes on
		// its line (a red star at that height; no shape since 2026-12-16, the crosshair mark shows it), and only the feints
		// and the longer wind-ups are for blows at a player
		int line = GuardStances.pick(mob, living);
		boolean feint = atPlayer && quick <= 0 && !heavy && windup - SHAPE_SOLID >= 2 * FEINT_LEAD && GuardStances.veteran(mob) && !GuardStances.held(mob)
			&& mob.getRandom().nextFloat() < GuardStances.FEINT_CHANCE;
		if (!heavy) {
			glint(level, lineAt(mob, line), false, windup, mob);
		}
		PENDING.put(mob, new Pending(living, hitAt, heavy, line, feint ? hitAt - SHAPE_SOLID - FEINT_LEAD : -1L,
			feint ? GuardStances.feintTo(mob, living, line) : line, tellAt));
		if (!heavy) {
			IncomingBlows.aimed(mob, living, windup, false, false, line);
		}
		// (Fiery beasts) a beast's body winds up through the same ticks: a crouch, a coil, a rear (BeastMoments)
		BeastMoments.tell(mob, windup, heavy);
		if (!Dismember.armless(mob)) {
			mob.setAggressive(true);
		}
		return false;
	}

	/**
	 * Whether {@code target} is close enough for {@code mob} to start a wind-up: inside {@link #START_REACH_SHARE} of its
	 * reach. A weapon with a near limit to its reach (a spear) keeps vanilla's check, and so does a rider.
	 */
	public static boolean closeEnough(Mob mob, LivingEntity target) {
		if (!Dismember.canAttack(mob)) {
			return false;
		}
		if (mob.isPassenger()) {
			return true;
		}
		AttackRange range = mob.getActiveItem().get(DataComponents.ATTACK_RANGE);
		if (range != null && range.effectiveMinRange(mob) > 0.0F) {
			return true;
		}
		double reach = (range == null ? DEFAULT_REACH : range.effectiveMaxRange(mob)) * START_REACH_SHARE;
		return mob.getBoundingBox().inflate(reach, 0.0, reach).intersects(target.getBoundingBox());
	}

	/** How long before a charged red blow lands its star shows: {@link #RED_LEAD_LEAST} to {@link #RED_LEAD_MOST} ticks. */
	public static int redLead(LivingEntity mob) {
		return Mth.randomBetweenInclusive(mob.getRandom(), RED_LEAD_LEAST, RED_LEAD_MOST);
	}

	/** Whether {@code mob} is winding up a blow just now. */
	public static boolean windingUp(Mob mob) {
		return PENDING.containsKey(mob);
	}

	/**
	 * Whether {@code mob} is winding up a red (heavy) blow just now. A player's heavy blow landing on it interrupts it, and
	 * that floors it as a ragdoll ({@code HeavyBlows}).
	 */
	public static boolean windingUpHeavy(Mob mob) {
		Pending pending = PENDING.get(mob);
		return pending != null && pending.heavy();
	}

	/** {@code mob}'s blow being wound up is spoiled (it flinched): it never lands, and its star goes. False if it had none. */
	public static boolean spoil(Mob mob) {
		if (PENDING.remove(mob) == null) {
			return false;
		}
		cancel(mob);
		return true;
	}

	/**
	 * The blow {@code owner} was winding up is off (spoiled, dashed out of, answered): every star riding it goes at once, and
	 * so does the cue round the crosshair of anyone it was coming at. Public for a player's swing that ends early and for Kingdoms.
	 */
	public static void cancel(LivingEntity owner) {
		if (!(owner.level() instanceof ServerLevel level)) {
			return;
		}
		BeastMoments.untell(owner);
		Called called = new Called(owner.getId());
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(owner) <= GLINT_RANGE * GLINT_RANGE && ServerPlayNetworking.canSend(player, Called.TYPE)) {
				ServerPlayNetworking.send(player, called);
			}
		}
	}

	/** Whether {@code target} is inside {@code mob}'s full reach and {@code slack} blocks more. */
	public static boolean withinReach(Mob mob, LivingEntity target, double slack) {
		AttackRange range = mob.getActiveItem().get(DataComponents.ATTACK_RANGE);
		double reach = (range == null ? DEFAULT_REACH : range.effectiveMaxRange(mob)) + slack;
		return mob.getBoundingBox().inflate(reach, 0.5, reach).intersects(target.getBoundingBox());
	}

	/** Whether {@code mob}'s blows are heavy enough to come red. */
	public static boolean heavy(Mob mob) {
		return mob.getBbWidth() >= HEAVY_WIDTH || mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
			&& mob.getAttributeValue(Attributes.ATTACK_DAMAGE) >= HEAVY_DAMAGE;
	}

	/**
	 * Whether this blow of {@code mob}'s is red: always from a body {@link #HEAVY_WIDTH} wide, and {@link #RED_CHANCE} of
	 * the time from a heavy hitter ({@link #HEAVY_DAMAGE}); never otherwise.
	 */
	static boolean red(Mob mob) {
		return mob.getBbWidth() >= HEAVY_WIDTH || heavy(mob) && mob.getRandom().nextFloat() < RED_CHANCE;
	}

	/** The glint: at the weapon hand for something with arms, at the head for anything else. */
	public static void tell(ServerLevel level, LivingEntity mob, boolean heavy) {
		tell(level, mob, heavy, 0);
	}

	/** {@link #tell(ServerLevel, LivingEntity, boolean)}, the star held through a {@code windup} of this many ticks (0: {@link #WINDUP}). */
	public static void tell(ServerLevel level, LivingEntity mob, boolean heavy, int windup) {
		glint(level, tellAt(mob), heavy, windup, mob);
	}

	/**
	 * A blow's tell on {@code line} from {@code body} at {@code target}, landing in {@code windup} ticks: the glint where the
	 * line is, its shape, and the cue on {@code target}'s crosshair. For a body that isn't a mob (a Within training dummy),
	 * which has no wind-up of its own, and for Kingdoms' fighters, whose wind-up is their own ({@link #lineFor}); the caller
	 * lands the blow and says its line ({@link GuardStances#aim}).
	 */
	public static void tellLine(ServerLevel level, LivingEntity body, LivingEntity target, int line, boolean heavy, int windup) {
		Vec3 at = lineAt(body, line);
		glint(level, at, heavy, windup, body);
		IncomingBlows.aimed(body, target, windup, heavy, false, line);
	}

	/**
	 * Andy (2026-12-15), sparring a guard: "it was completely unreadable ... i only blocked one attack and it was by luck".
	 * Kingdoms' fighters swing through their own {@code MobCombat}, and their blows glinted with no line: the line was rolled
	 * as each landed ({@link GuardStances#line}), more often than not on the one the stance left open. Now a fighter's swing
	 * at a player picks its line as it starts ({@link GuardStances#pick}) and keeps it till {@code landsAt} (game time), so
	 * the line {@link #tellLine} shows for it is the line it lands on. Public for Kingdoms (its {@code PowersCompat}, by
	 * reflection), which shows it with {@link #tellLine}. Returns the line.
	 */
	public static int lineFor(Mob mob, LivingEntity target, long landsAt) {
		int line = GuardStances.pick(mob, target);
		GuardStances.aim(mob, line, landsAt);
		return line;
	}

	/**
	 * Andy's picks r1 and t1 (2026-12-22, of KenshiCraft: "i like how the npcs clearly indicate their attack directions, but
	 * i dont want the rigid attack directions"): a fighter's blow comes on the line and from the side of the swing it really
	 * throws ({@code animation}, {@code mirrored} for an off hand's blade: {@link SwingPaths}), so the cue and the body agree.
	 * Kingdoms picks the swing first (a trained fighter one that goes at your guard's gap, {@link #wantedLine}). A training
	 * partner held to one line ({@link GuardStances#hold}) keeps it, whatever it swings, so the lesson stays the same. Keeps
	 * the line till {@code landsAt} and returns it. Public for Kingdoms (its {@code PowersCompat}, by reflection).
	 */
	public static int lineForSwing(Mob mob, LivingEntity target, long landsAt, String animation, boolean mirrored) {
		SwingPaths.Path path = SwingPaths.of(animation, mirrored);
		// (Andy's pick c1) the cue at the one it's aimed at draws this swing's path
		SwingPaths.note(mob, path);
		Integer held = GuardStances.heldLine(mob);
		int line = held != null ? held : path.line();
		GuardStances.aimSwing(mob, line, landsAt, path.side());
		return line;
	}

	/**
	 * Kingdoms (by reflection), as it picks a fighter's swing at {@code target}: the line it wants to come on, or
	 * {@link Integer#MIN_VALUE} for any. A fighter who reads a guard ({@link GuardStances#aimsAtGaps}) wants the line your
	 * guard leaves open, most often ({@link GuardStances#pick}); a training partner the line it's held to; anyone else
	 * throws whatever swing comes next.
	 */
	public static int wantedLine(Mob mob, LivingEntity target) {
		if (GuardStances.heldLine(mob) != null || GuardStances.aimsAtGaps(mob)) {
			return GuardStances.pick(mob, target);
		}
		return Integer.MIN_VALUE;
	}

	/** A yellow tell (a blow that can't be blocked) at {@code mob}, the star held through {@code windup} ticks (0: {@link #WINDUP}). */
	public static void tellYellow(ServerLevel level, LivingEntity mob, int windup) {
		yellow(level, tellAt(mob), windup, mob);
	}

	/** The glint for a blow on {@code line}: up by the head for a high blow, down by the knees for a low one, else as ever. */
	private static Vec3 lineAt(LivingEntity mob, int line) {
		Vec3 at = tellAt(mob);
		if (line == GuardStances.HIGH) {
			return at.add(0.0, 0.3, 0.0);
		}
		if (line == GuardStances.LOW) {
			return new Vec3(at.x, mob.getY() + mob.getBbHeight() * 0.3, at.z);
		}
		return at;
	}

	private static Vec3 tellAt(LivingEntity mob) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		Vec3 at;
		if (!mob.getMainHandItem().isEmpty() && !Dismember.armless(mob)) {
			Vec3 side = new Vec3(-facing.z, 0.0, facing.x).scale(mob.getMainArm() == HumanoidArm.RIGHT ? -0.35 : 0.35);
			at = mob.getEyePosition().add(facing.scale(0.4)).add(side).add(0.0, -0.2, 0.0);
		} else if (Dismember.armless(mob) && !Dismember.biter(mob)) {
			at = mob.position().add(0.0, mob.getBbHeight() * 0.45, 0.0).add(facing.scale(mob.getBbWidth() * 0.5 + 0.15));
		} else {
			at = mob.getEyePosition().add(facing.scale(mob.getBbWidth() * 0.5 + 0.15));
		}
		return at;
	}

	/**
	 * (0.20.4) A tell's glint at {@code at}: the star in white (or red for {@code heavy}), its white heart, a ring of dust,
	 * and the warning sound. Public for Kingdoms (its {@code PowersCompat}) and our own monsters' wind-ups.
	 */
	public static void glint(ServerLevel level, Vec3 at, boolean heavy) {
		glint(level, at, heavy, 0);
	}

	/** {@link #glint(ServerLevel, Vec3, boolean)}, the star held through a {@code windup} of this many ticks (0: {@link #WINDUP}). Kingdoms' red swings use it. */
	public static void glint(ServerLevel level, Vec3 at, boolean heavy, int windup) {
		glint(level, at, heavy, windup, null);
	}

	/** {@link #glint(ServerLevel, Vec3, boolean, int)} riding {@code owner} (null: fixed where it's put). */
	public static void glint(ServerLevel level, Vec3 at, boolean heavy, int windup, @Nullable LivingEntity owner) {
		// Andy (2026-12-16): "the star attack indicator should be removed everywhere that it appears", "just the red star for
		// heavy blows": a light blow shows no star, only its sound (and the cue round the crosshair)
		if (heavy) {
			send(level, at, HEAVY_TELL_COLOR, HEAVY_GLINT_SIZE * (0.95F + level.getRandom().nextFloat() * 0.1F), HEAVY_GLINT_SIZE, windup, 8, owner);
		}
		if (owner != null) {
			// (Fiery beasts) a glint on a beast (Kingdoms' creatures tell this way too): its body winds up with it
			BeastMoments.tell(owner, windup, heavy);
		}
		warn(level, at, owner, heavy ? HEAVY : LIGHT);
		if (heavy) {
			// (a master fused with a fighter near calls it)
			com.jaymospowers.power.zfighter.ZFighterMasterVoice.heavy(level, at);
		}
	}

	/**
	 * A yellow tell at {@code at}: a gold star, its white heart, a ring of gold dust, and the ping (a lower bell than
	 * white with a soft drum under it). Public for the monsters whose blows can't be blocked
	 * ({@link Guard#UNBLOCKABLE_TAG}) and for Kingdoms.
	 */
	public static void yellow(ServerLevel level, Vec3 at, int windup) {
		yellow(level, at, windup, null);
	}

	/** {@link #yellow(ServerLevel, Vec3, int)} riding {@code owner} (null: fixed where it's put). */
	public static void yellow(ServerLevel level, Vec3 at, int windup, @Nullable LivingEntity owner) {
		// (2026-12-16) no gold star any more: the striker's sound at a middling pitch and a soft drum
		if (owner != null) {
			BeastMoments.tell(owner, windup, true);
		}
		warn(level, at, owner, YELLOW);
	}

	/**
	 * A tell's star (size {@code star}), its white heart (a share of {@code size}), its ring of {@code motes} dust and its
	 * sparks, sent to each player in range. Andy (2026-12-03): "reduce the size of the spark by 80% it is way too large in
	 * the fov and distracting during combat" ... "every star": the dust ring at {@link #STAR_SHARE} for everyone, and one
	 * spark instead of three.
	 */
	private static void send(ServerLevel level, Vec3 at, int color, float star, float size, int windup, int motes, @Nullable LivingEntity owner) {
		int follow = owner == null ? -1 : owner.getId();
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(at) > GLINT_RANGE * GLINT_RANGE) {
				continue;
			}
			level.sendParticles(player, new Glint(color, star, false, windup, follow), true, true, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.sendParticles(player, new Glint(0xFFFFFF, size * CORE_SHARE, true, windup, follow), true, true, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.sendParticles(player, new DustParticleOptions(color, TELL_SIZE * STAR_SHARE), false, false, at.x, at.y, at.z, motes,
				0.12 * STAR_SHARE, 0.12 * STAR_SHARE, 0.12 * STAR_SHARE, 0.0);
			level.sendParticles(player, ParticleTypes.ELECTRIC_SPARK, false, false, at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0.05);
		}
	}

	private static void tick(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<Mob, Pending>> it = new ArrayList<>(PENDING.entrySet()).iterator(); it.hasNext(); ) {
			Map.Entry<Mob, Pending> entry = it.next();
			Mob mob = entry.getKey();
			Pending pending = entry.getValue();
			if (!(mob.level() instanceof ServerLevel level) || mob.isRemoved() || !mob.isAlive()) {
				PENDING.remove(mob);
				// (Hellish Quart picks) killed with its blow already falling: it lands all the same (Afterblow)
				if (mob.level() instanceof ServerLevel dying && !mob.isRemoved() && Afterblow.falling(pending.hitAt(), dying.getGameTime())) {
					Afterblow.land(dying, mob, pending.target());
				}
				continue;
			}
			long now = level.getGameTime();
			if (pending.tellAt() >= 0L && now >= pending.tellAt() && now < pending.hitAt()) {
				// the charge comes out: the red star (on its line, for a player), the drum and the cue, just before the blow
				int left = (int)(pending.hitAt() - now);
				if (pending.target() instanceof net.minecraft.world.entity.player.Player) {
					Vec3 at = lineAt(mob, pending.line());
					glint(level, at, true, left, mob);
				} else {
					tell(level, mob, true, left);
				}
				IncomingBlows.aimed(mob, pending.target(), left, true, false, pending.line());
				pending = new Pending(pending.target(), pending.hitAt(), true, pending.line(), pending.feintAt(), pending.feintTo(), -1L);
				PENDING.put(mob, pending);
			}
			if (now == pending.feintAt()) {
				// the veteran's feint: the blade turns to another line, and a quick second glint shows where; the gathering
				// motes scatter and gather again into the new line's shape
				Pending turned = new Pending(pending.target(), pending.hitAt(), pending.heavy(), pending.feintTo(), -1L, pending.feintTo(), pending.tellAt());
				PENDING.put(mob, turned);
				Vec3 at = lineAt(mob, turned.line());
				glint(level, at, turned.heavy(), (int) (turned.hitAt() - now), mob);
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, mob.getSoundSource(), 0.5F, 1.6F);
				// (Hellish Quart picks) and it steps aside, then in on the other side as the real blow comes (StepBlows)
				StepBlows.npcFeint(mob, turned.target(), turned.hitAt());
				// and the cue round your crosshair turns with it
				IncomingBlows.turned(mob, turned.target(), (int) (turned.hitAt() - now), turned.heavy(), turned.line());
				pending = turned;
			}
			if (now < pending.hitAt()) {
				hold(mob, pending.target(), pending.hitAt() - now);
				continue;
			}
			PENDING.remove(mob);
			mob.swingForAttack(InteractionHand.MAIN_HAND);
			LivingEntity target = pending.target();
			if (!target.isAlive() || target.level() != level || !inReach(mob, target) || !mob.getSensing().hasLineOfSight(target)) {
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, mob.getSoundSource(), 0.6F, 0.8F);
				continue;
			}
			boolean heavy = pending.heavy();
			if (heavy) {
				mob.addTag(Guard.UNPARRYABLE_TAG);
			}
			if (target instanceof net.minecraft.world.entity.player.Player) {
				GuardStances.aim(mob, pending.line(), now + 1);
			}
			try {
				mob.doHurtTarget(level, target);
			} finally {
				GuardStances.landed(mob);
				if (heavy) {
					mob.removeTag(Guard.UNPARRYABLE_TAG);
				}
			}
		}
	}

	/**
	 * Mid wind-up: arms kept up (a zombie's goal lowers them each tick by its cooldown), and the step in
	 * {@link #LUNGE_LEAD} ticks before the blow, on the ground and not already touching.
	 */
	private static void hold(Mob mob, LivingEntity target, long left) {
		if (!Dismember.armless(mob)) {
			mob.setAggressive(true);
		}
		if (left != LUNGE_LEAD || !mob.onGround() || mob.isPassenger()
			|| mob.getBoundingBox().inflate(REACH_SLACK).intersects(target.getBoundingBox())) {
			return;
		}
		Vec3 toward = new Vec3(target.getX() - mob.getX(), 0.0, target.getZ() - mob.getZ());
		if (toward.lengthSqr() > 1.0E-4) {
			mob.push(toward.normalize().scale(LUNGE_SPEED));
		}
	}

	private static boolean inReach(Mob mob, LivingEntity target) {
		return mob.isWithinMeleeAttackRange(target)
			|| mob.getBoundingBox().inflate(REACH_SLACK).intersects(target.getBoundingBox());
	}
}
