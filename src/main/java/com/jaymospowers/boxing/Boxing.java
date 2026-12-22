package com.jaymospowers.boxing;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.stamina.Feathers;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Jung) <b>Boxing</b>: three fist styles, for anyone, with fist gear ({@link BoxingGear}) or a bare fist in the main hand
 * ({@link #fists}: Andy, 2026-12-09, "fist gear is no longer required for styles"). A boxer is
 * weak outside {@link #RANGE} blocks and quick inside it. This class holds who knows which style at what level, and
 * the punch itself: the rest of the design (evades, strong attacks, blocks, blur, the combo breaker, the looks, the
 * teachers) comes in later patches; {@code docs/Boxing-Plan.md} is the whole of it.
 * <ul>
 * <li><b>Styles</b> ({@link Style}): the Arrow Slit (inside pressure), the Long Guard (range) and the Bastion
 * (counters). A player learns one, and another only once every style they know is mastered ({@link #MAX_LEVEL});
 * {@link #learn} enforces it. Each style has its own level, 1 to {@link #MAX_LEVEL}.</li>
 * <li><b>The punch</b>: a left click on a living thing. The server throws it in place of the game's own attack, so
 * it does {@link #PUNCH_DAMAGE} whatever the level (a cestus adds its own): levels never add damage. Which punch it is comes from the style's
 * string ({@link Style#punch}); a pause of {@link #STRING_RESET} ticks starts the string again. One click, one punch,
 * like a combo fighter: a click at the air or a block throws one too ({@link AirPunch}); holding the button throws no
 * more (the client swallows the held attack); a click up to {@link #BUFFER} ticks before the next is due waits its
 * turn, one at a time, and an earlier one is lost.</li>
 * <li><b>Speed and windup</b> ({@link FistPace}, Andy 2026-12-18): one punch every {@link #interval} ticks, by Finesse
 * (three and a half at none, two at full: Andy 2026-12-22 doubled his 12-18 seven to three), slowed by armour worn
 * without the Might to carry it; levels no longer change it. A punch
 * lands {@link FistPace#LAND} of the way through (its stamina is spent as it starts), on the one it was aimed at if they
 * are still in reach then; the next can't start until it has. The attack-speed attribute is set to match, so the game's
 * own attack indicator shows the rhythm.</li>
 * <li><b>Hit immunity</b>: a boxer's punch is never swallowed by the immunity their own last punch left, so the
 * levels whose rhythm is quicker than the game's ten ticks (8 and up) really land that fast. Other weapons gain
 * nothing from it.</li>
 * <li><b>Stamina</b>: a punch costs {@link #COST_FIRST} half-feathers at level 1, down to {@link #COST_LAST} at level
 * {@link #MAX_LEVEL} (four punches to an icon), cut by how much quicker the pace is ({@link FistPace#windShare}). A boxer
 * who is exhausted ({@link Feathers}) is <b>gassed</b>: half pace ({@link FistPace#GASSED}), {@link #GASSED_CUT} weaker and
 * never more than {@link #GASSED_CAP}.</li>
 * </ul>
 * Without a style, fist gear is a plain weak weapon and none of this runs. A bare fist boxes as fist gear does, but only in
 * combat mode, so walking, digging, opening doors and freerunning with an empty hand stay as they were ({@link #fists}).
 */
public final class Boxing {
	// ---- tuning ----
	/** The top level of a style: full mastery. */
	public static final int MAX_LEVEL = 10;
	/** A punch that comes this many ticks early still counts (lag); the rhythm is kept on average. */
	static final int EARLY_SLACK = 2;
	/** A basic punch, at any level. */
	public static final float PUNCH_DAMAGE = 1.5F;
	/** How far a punch reaches (blocks, eye to the target's body). */
	public static final double RANGE = 2.0;
	/** The share of the game's knockback a punch keeps, so a flurry doesn't shove its target out of reach. */
	static final double PUNCH_KNOCKBACK = 0.25;
	/** A punch's stamina (half-feathers; two to an icon) at level 1 and at level {@link #MAX_LEVEL}. */
	public static final float COST_FIRST = 2.0F, COST_LAST = 0.5F;
	/** Gassed: the share of the damage lost, and the most one punch can do (the pace is {@link FistPace#GASSED}). */
	public static final float GASSED_CUT = 0.45F, GASSED_CAP = 2.0F;
	/**
	 * (Andy's Branching picks, 2026-12-17: "half a block more reach and harder hits, but each kick costs more wind and
	 * recovers slower, and you're easier to knock down mid-kick"; "heavy boots (iron and up) hit a bit harder but slow the
	 * kicks"): a kick's damage and stamina share, Branching's pace (ticks between blows), its extra reach (blocks), the
	 * posture a hit mid-kick takes, how long after the windup a kick is still out (ticks); heavy boots' damage and pace,
	 * and the least armour that makes boots heavy; the tornado kick's take-off (upward speed).
	 */
	public static final float KICK_DAMAGE = 1.35F, KICK_COST = 1.5F, KICK_PACE = 1.25F, MID_KICK_POSTURE = 2.0F;
	public static final double KICK_REACH = 0.5;
	static final int KICK_OUT_TICKS = 6;
	public static final float BOOTS_DAMAGE = 1.15F, BOOTS_PACE = 1.1F;
	static final double HEAVY_BOOTS_ARMOUR = 2.0, TORNADO_HOP = 0.42;
	private static final Identifier KICK_REACH_ID = JaymosPowers.id("branching_reach");
	/** This long (ticks) without a punch and the string starts again. */
	static final int STRING_RESET = 30;
	/**
	 * (Jung: "handles click-spam cleanly") A click this many ticks or less before the next punch is due waits its turn
	 * (one at a time); a click earlier than that is ignored, so mashing doesn't stack punches up or run them on by
	 * itself once you stop.
	 */
	static final int BUFFER = 8;
	/** A boxer's block, per blow stopped (half-feathers; one icon), and the Arrow Slit's tight guard (an icon and a half). */
	public static final float BLOCK_COST = 2.0F, ARROW_SLIT_BLOCK_COST = 3.0F;
	/** The breath of a tiring and of a gassed boxer: a puff every this many ticks, and how many wisps a gassed one is. */
	static final int TIRING_BREATH = 50, GASSED_BREATH = 20, GASSED_PUFFS = 3;
	/** Where the breath shows: this far ahead of the eyes, this far below them (blocks). */
	static final double BREATH_AHEAD = 0.35, BREATH_BELOW = 0.2;
	/** With this many half-feathers or fewer left in the row (four icons), a boxer is tiring: a warning, nothing more. */
	public static final int TIRING_FEATHERS = 8 * Feathers.SCALE;
	/** Gassed: Mining Fatigue is kept up in spells this long (ticks), renewed this often. */
	static final int FATIGUE_TICKS = 40, FATIGUE_EVERY = 20;
	/** The game's own hit immunity lasts this long (ticks) after a hit. */
	static final int IMMUNITY_GATE = 10;

	/** The punches of the strings. The lead hand is the left, but the Bastion stands southpaw: its lead is the right. */
	public enum Punch {
		JAB, CROSS, LEAD_HOOK, REAR_HOOK, UPPERCUT, PULL_COUNTER, STRAIGHT,
		// (Andy, 2026-12-10, "More animations?": four more for each style's string, picked on the menu's Fists pages)
		/** The lead hook dug in under the ribs. */
		LEAD_BODY_HOOK,
		/** Half hook, half uppercut: the lead fist scooped in under the elbow, to the liver. */
		SHOVEL_HOOK,
		/** An uppercut off the lead hand. */
		LEAD_UPPERCUT,
		/** Two jabs in one: a flick to find the range, then the real one. */
		DOUBLE_JAB,
		/** The jab with the knees bent, to the chest. */
		BODY_JAB,
		/** The rear straight thrown as the lead foot steps in, the whole body behind it. */
		STEP_STRAIGHT,
		/** The rear hand looped over the top of the foe's guard. */
		OVERHAND,
		/** A lead hook thrown as the boxer pivots off the line, so the foe comes on into nothing. */
		CHECK_HOOK,
		/** The cross bent down to the body. */
		BODY_CROSS,
		// (Andy, 2026-12-17, "add new moves to fists ... in the same way": four big ones, in the styles' pick lists)
		/** The lead elbow swung level across, short and hard, the hips turned right through it. */
		ELBOW,
		/** The rear hand: the boxer spins right round on the balls of the feet and the back of the fist whips out across. */
		SPINNING_BACKFIST,
		/** A hop off the rear foot, that leg kicked back, into a cross thrown as the lead foot lands. */
		SUPERMAN,
		/** The rear fist raised high and brought straight down like a hammer, the body bent in over it. */
		HAMMER_FIST,
		// (Andy, 2026-12-17: "a taekwondo influenced style with flashy kicks, so players could spec into that": Branching's kicks)
		/** The lead knee lifted and the foot snapped out ahead, the ball of the foot first. */
		FRONT_KICK,
		/** The lead leg's turning kick: the knee lifted and turned over, the shin snapped round at the head. */
		ROUNDHOUSE,
		/** The rear leg's turning kick, the hips turned right through it. */
		REAR_ROUNDHOUSE,
		/** The lead leg chambered and thrust straight out to the side, the body leant away behind the heel. */
		SIDE_KICK,
		/** A half turn away, and the rear heel driven straight back at the foe. */
		BACK_KICK,
		/** The rear leg raised straight up high and the heel chopped down. */
		AXE_KICK,
		/** A whole turn, the rear leg swung round straight and the heel hooked in at three quarters. */
		SPINNING_HOOK_KICK,
		/** The finisher: a turn and a jump, and the rear leg's roundhouse in the air as the body comes round. */
		TORNADO_KICK,
		/** Kicking while in the air: the lead leg thrust out to the side, the other tucked up. */
		FLYING_SIDE_KICK;

		/** Whether it is a kick (Branching's: more reach and harder, but dearer and slower; {@link #KICK_DAMAGE}). */
		public boolean kick() {
			return ordinal() >= FRONT_KICK.ordinal();
		}

		/** Whether it turns the kicker round (the view turns with it, Andy: "any turning attacks need to really turn the player camera too"). */
		public boolean turning() {
			return this == SPINNING_BACKFIST || this == BACK_KICK || this == SPINNING_HOOK_KICK || this == TORNADO_KICK;
		}

		/** Whether the lead hand throws it (else the rear). */
		public boolean lead() {
			return switch (this) {
				case JAB, LEAD_HOOK, LEAD_BODY_HOOK, SHOVEL_HOOK, LEAD_UPPERCUT, DOUBLE_JAB, BODY_JAB, CHECK_HOOK, ELBOW, FRONT_KICK, ROUNDHOUSE, SIDE_KICK,
					FLYING_SIDE_KICK -> true;
				default -> false;
			};
		}

		/** Whether it goes to the body (aimed low; it costs the one hit extra wind: {@link #bodyShot}). */
		public boolean body() {
			return this == LEAD_BODY_HOOK || this == SHOVEL_HOOK || this == BODY_JAB || this == BODY_CROSS;
		}

		/** Whether it is a hook (swept in from the side). */
		public boolean hook() {
			return this == LEAD_HOOK || this == REAR_HOOK || this == LEAD_BODY_HOOK || this == CHECK_HOOK;
		}

		/** Whether it rises from below (an uppercut, or the shovel hook's scoop). */
		public boolean rising() {
			return this == UPPERCUT || this == LEAD_UPPERCUT || this == SHOVEL_HOOK;
		}
	}

	/** The three styles. Their order is saved: add new ones at the end. */
	public enum Style {
		/** Inside pressure: jab, cross, lead hook, and round again for as long as the flurry lasts. */
		ARROW_SLIT("arrow_slit"),
		/** Range and control: jab, cross, jab. */
		LONG_GUARD("long_guard"),
		/** Counters, southpaw: the right jab and the left cross in turn until the counters come. */
		BASTION("bastion"),
		/** (Andy, 2026-12-17) Kicks, side-on and bouncing: lead roundhouse, rear roundhouse, back kick, and the tornado kick to finish. */
		BRANCHING("branching");

		public final String id;

		Style(String id) {
			this.id = id;
		}

		/**
		 * The punch at {@code step} of this style's string (0 = the first). The hands take turns (Andy, 2026-12-18: "Im
		 * throwing single right armed punches despite having two fists"): lead, rear, lead, then the finisher off the rear.
		 */
		public Punch punch(int step) {
			return switch (this) {
				case ARROW_SLIT -> step % 3 == 0 ? Punch.JAB : step % 3 == 1 ? Punch.CROSS : Punch.LEAD_HOOK;
				case LONG_GUARD, BASTION -> step % 3 == 1 ? Punch.CROSS : Punch.JAB;
				case BRANCHING -> step % 3 == 0 ? Punch.ROUNDHOUSE : step % 3 == 1 ? Punch.REAR_ROUNDHOUSE : Punch.BACK_KICK;
			};
		}

		/**
		 * The punches this style throws in the string, its finisher among them: what its string can be set to
		 * ({@code combat.StringPicks#fistPicked}; Andy, 2026-12-10: "only the punches your style already throws").
		 */
		public java.util.List<Punch> pool() {
			return switch (this) {
				// (Andy, 2026-12-10: four more each)
				case ARROW_SLIT -> java.util.List.of(Punch.JAB, Punch.LEAD_HOOK, Punch.CROSS, Punch.UPPERCUT,
					Punch.REAR_HOOK, Punch.LEAD_BODY_HOOK, Punch.SHOVEL_HOOK, Punch.LEAD_UPPERCUT,
					// (Andy, 2026-12-17: the new moves, each where it suits the style: in close, the elbow and the hammer fist)
					Punch.ELBOW, Punch.HAMMER_FIST);
				case LONG_GUARD -> java.util.List.of(Punch.JAB, Punch.CROSS, Punch.STRAIGHT,
					Punch.DOUBLE_JAB, Punch.BODY_JAB, Punch.STEP_STRAIGHT, Punch.OVERHAND,
					// (at range: the superman punch closes it, the spinning backfist surprises)
					Punch.SUPERMAN, Punch.SPINNING_BACKFIST);
				case BASTION -> java.util.List.of(Punch.JAB, Punch.CROSS,
					Punch.REAR_HOOK, Punch.CHECK_HOOK, Punch.LEAD_UPPERCUT, Punch.BODY_CROSS,
					// (off a turned blow: the elbow in close, the spinning backfist off the pivot)
					Punch.ELBOW, Punch.SPINNING_BACKFIST);
				// (Andy's pick: "a jab and a cross are in its pick list, but its own string is all kicks")
				case BRANCHING -> java.util.List.of(Punch.ROUNDHOUSE, Punch.REAR_ROUNDHOUSE, Punch.BACK_KICK, Punch.TORNADO_KICK,
					Punch.FRONT_KICK, Punch.SIDE_KICK, Punch.AXE_KICK, Punch.SPINNING_HOOK_KICK, Punch.JAB, Punch.CROSS);
			};
		}

		/**
		 * The punch its own string throws at {@code place} (a movement key's, W 0 to S 3, or 4 the finisher): what a place
		 * left on default throws.
		 */
		public Punch own(int place) {
			if (place >= com.jaymospowers.combat.StringPicks.KEYS) {
				return clashFinisher(this);
			}
			// (a movement key's place throws the style's punch of that key's shape, combat.strings.Steer)
			Punch shaped = com.jaymospowers.combat.strings.Steer.punch(pool(), place);
			return shaped != null ? shaped : punch(place);
		}

		/** The style with this {@link #id}, or null. */
		public static @Nullable Style byId(String id) {
			for (Style style : values()) {
				if (style.id.equals(id)) {
					return style;
				}
			}
			return null;
		}
	}

	/**
	 * The style a player boxes in: 0 for none, else the style's place in {@link Style} plus one. Saved, kept through
	 * death, and told to everyone (a stance is there to be read).
	 */
	public static final AttachmentType<Integer> STYLE = AttachmentRegistry.create(JaymosPowers.id("boxing_style"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** Every style's level, four bits each in {@link Style} order (0: not learned). Saved, kept through death, told to its owner. */
	public static final AttachmentType<Integer> LEVELS = AttachmentRegistry.create(JaymosPowers.id("boxing_levels"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/**
	 * How a boxer looks just now, told to everyone (not saved): how spent they are in the low two bits ({@link #FRESH},
	 * {@link #TIRING}, {@link #GASSED}), the last punch thrown above them ({@link Punch}'s place plus one), and a count
	 * that turns with every punch so each one is told, and above that how long the punch winds up ({@link
	 * #LOOK_WINDUP_SHIFT}). The client's poses read it.
	 */
	public static final AttachmentType<Integer> LOOK = AttachmentRegistry.create(JaymosPowers.id("boxing_look"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** Where {@link #LOOK} keeps the punch (five bits, above the spent bits) and the count (eight bits, above that). */
	static final int LOOK_PUNCH_SHIFT = 2, LOOK_COUNT_SHIFT = 7;
	/** Where {@link #LOOK} keeps the windup (ticks, five bits), above the punch count. */
	static final int LOOK_WINDUP_SHIFT = 15;
	public static final int FRESH = 0, TIRING = 1, GASSED = 2;

	private static final Identifier SPEED = JaymosPowers.id("boxing_speed");

	/** A boxer's rhythm (server). */
	private static final class State {
		/** The game time the next punch is due. */
		long readyAt;
		/** The part of a tick the last punch's pace left over ({@link FistPace#cycle} goes in halves), for the next. */
		float paceCarry;
		/** The game time of the last punch thrown, and where the string stands. */
		long lastPunch = Long.MIN_VALUE / 2;
		int step;
		@Nullable Punch last;
		/** Stamina owed that hasn't come to a whole half-feather yet. */
		float owed;
		/** The last one a punch landed on (entity id), and when. */
		int victim = -1;
		long landed = Long.MIN_VALUE / 2;
		/** Punches told to everyone so far (so each {@link #LOOK} differs from the last). */
		int shown;
		/** What the attack-speed modifier was last set for (0: taken off). */
		int applied;
		/** A click that came too early: the one it was aimed at (entity id, or {@link Boxing#AIR}), thrown as soon as the rhythm allows; -1 for none. */
		int queued = -1;
		/** A punch winding up: the one it is aimed at (entity id, or {@link Boxing#AIR}; -1 for none), when it lands, its strong attack if it is one, and whether it was thrown gassed. */
		int winding = -1;
		long landAt;
		BoxingEvades.@Nullable Strong strong;
		boolean windGassed;
		/** The strong attack a punch of the string carries, until it lands ({@link Boxing#clashThrow}). */
		BoxingEvades.@Nullable Strong clashStrong;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	/** In {@link State#queued} and {@link State#winding}: a punch thrown at the air, at nobody. */
	private static final int AIR = -2;

	/**
	 * (Jung: "left clicks still don't do jabs and crosses") A boxer's left click at the air (or at a block): the client
	 * asks, and the server throws the string's next punch at nobody ({@link #punchAir}), so shadowboxing runs the
	 * string (jab, cross...) and everyone sees it, the way a click on a foe does.
	 */
	public record AirPunch() implements CustomPacketPayload {
		public static final Type<AirPunch> TYPE = new Type<>(JaymosPowers.id("boxing_air_punch"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, AirPunch> CODEC = StreamCodec.unit(new AirPunch());

		@Override
		public Type<AirPunch> type() {
			return TYPE;
		}
	}

	/** Client to server: box in the style at this place of {@link Style} (-1: none), from the menu's Boxing styles page. */
	public record UseStyle(int style) implements CustomPacketPayload {
		public static final Type<UseStyle> TYPE = new Type<>(JaymosPowers.id("boxing_use_style"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, UseStyle> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, UseStyle::style, UseStyle::new);

		@Override
		public Type<UseStyle> type() {
			return TYPE;
		}
	}

	private Boxing() {
	}

	public static void init() {
		BoxingGear.init();
		OffhandPunch.init();
		Wrists.init();
		// the punch takes the left click only after every other rule has had its say (a downed or armless player, a
		// finisher, Kingdoms' tag with a child, the fight pit, captives...), so in a later phase than theirs
		Identifier late = JaymosPowers.id("boxing_punch");
		AttackEntityCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, late);
		AttackEntityCallback.EVENT.register(late, (player, level, hand, entity, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer boxer)
				|| !(entity instanceof LivingEntity target) || !boxing(boxer)) {
				// (the client's own swing and attack indicator run as usual; the server decides the punch)
				return InteractionResult.PASS;
			}
			punch(boxer, target.getId(), false);
			return InteractionResult.SUCCESS;
		});
		PayloadTypeRegistry.serverboundPlay().register(AirPunch.TYPE, AirPunch.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(AirPunch.TYPE, (payload, ctx) -> punchAir(ctx.player()));
		PayloadTypeRegistry.serverboundPlay().register(UseStyle.TYPE, UseStyle.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(UseStyle.TYPE, (payload, ctx) -> {
			int at = payload.style();
			if (at >= -1 && at < Style.values().length) {
				use(ctx.player(), at < 0 ? null : Style.values()[at]);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Boxing::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
		BoxingEvades.init();
		BoxingTraining.init();
		PressurePoints.init();
		BoxingDebug.register();
	}

	// ---- who knows what ----------------------------------------------------------------------------------------------

	/**
	 * The style {@code player} boxes in, or null: none taken up, or one they only had while in creative ({@link #known})
	 * and don't know now.
	 */
	public static @Nullable Style style(Player player) {
		Integer stored = player.getAttached(STYLE);
		int index = stored == null ? 0 : stored;
		Style style = index >= 1 && index <= Style.values().length ? Style.values()[index - 1] : null;
		return style != null && known(player, style) ? style : null;
	}

	/** {@code player}'s level in {@code style}: 0 if not learned, else 1 to {@link #MAX_LEVEL}. */
	public static int level(Player player, Style style) {
		Integer stored = player.getAttached(LEVELS);
		int packed = stored == null ? 0 : stored;
		return Mth.clamp(packed >> style.ordinal() * 4 & 0xF, 0, MAX_LEVEL);
	}

	/**
	 * Whether {@code player} may box in {@code style} and set its string: learnt, or in creative, where every style is
	 * open as if learnt (Andy, 2026-12-15: "Yes, unlock in creative", as costume patterns are). Creative changes no level:
	 * a style only open there fights at level 1's pace, and leaving creative leaves what was learnt as it was. Both sides.
	 */
	public static boolean known(Player player, Style style) {
		return level(player, style) > 0 || player.isCreative();
	}

	/** Whether {@code player} has {@code style} at {@link #MAX_LEVEL}. */
	public static boolean mastered(Player player, Style style) {
		return level(player, style) >= MAX_LEVEL;
	}

	/**
	 * The punches {@code player} may set {@code style}'s string to: the style's own ({@link Style#pool}), and once it is
	 * mastered, every punch of every style they know (Andy, 2026-12-10). In creative every style counts as known and
	 * mastered, so every punch is open ({@link #known}). Both sides (levels are told to their owner).
	 */
	public static java.util.List<Punch> pickable(Player player, Style style) {
		if (!mastered(player, style) && !player.isCreative()) {
			return style.pool();
		}
		java.util.List<Punch> all = new java.util.ArrayList<>(style.pool());
		for (Style other : Style.values()) {
			if (other != style && known(player, other)) {
				for (Punch punch : other.pool()) {
					if (!all.contains(punch)) {
						all.add(punch);
					}
				}
			}
		}
		return all;
	}

	/** Whether {@code player} may learn {@code style} now: not known yet, and every style they do know is mastered. */
	public static boolean canLearn(Player player, Style style) {
		if (level(player, style) > 0) {
			return false;
		}
		for (Style known : Style.values()) {
			int level = level(player, known);
			if (level > 0 && level < MAX_LEVEL) {
				return false;
			}
		}
		return true;
	}

	/** Teaches {@code style} at level 1 and makes it the one {@code player} boxes in; false if they can't learn it yet. */
	public static boolean learn(ServerPlayer player, Style style) {
		if (!canLearn(player, style)) {
			return false;
		}
		setLevel(player, style, 1);
		use(player, style);
		return true;
	}

	/**
	 * (Andy, 2026-12-17: "monk should start with all fist and kick styles unlocked") Every style {@code player} doesn't
	 * know yet, at level 1, past the one-at-a-time rule; and the Arrow Slit to box in if they box in none. How many were
	 * new. From Jaymo's Kingdoms' Monks.
	 */
	public static int grantAll(ServerPlayer player) {
		int granted = 0;
		for (Style style : Style.values()) {
			if (level(player, style) <= 0) {
				setLevel(player, style, 1);
				granted++;
			}
		}
		if (style(player) == null) {
			use(player, Style.ARROW_SLIT);
		}
		return granted;
	}

	/** Makes {@code style} (null: none) the one {@code player} boxes in; false if they don't know it ({@link #known}). */
	public static boolean use(ServerPlayer player, @Nullable Style style) {
		if (style != null && !known(player, style)) {
			return false;
		}
		player.setAttached(STYLE, style == null ? 0 : style.ordinal() + 1);
		if (style != null) {
			// (guard stances) the guard goes to the style's own line, so a style taken up any way stands as itself
			int line = style == Style.ARROW_SLIT ? com.jaymospowers.combat.GuardStances.HIGH
				: style == Style.BASTION ? com.jaymospowers.combat.GuardStances.LOW
				: style == Style.BRANCHING ? com.jaymospowers.combat.GuardStances.LONG : com.jaymospowers.combat.GuardStances.MID;
			if (line == com.jaymospowers.combat.GuardStances.MID) {
				player.removeAttached(com.jaymospowers.combat.GuardStances.STANCE);
			} else {
				player.setAttached(com.jaymospowers.combat.GuardStances.STANCE, line);
			}
		}
		return true;
	}

	/** Sets {@code player}'s level in {@code style} (0 forgets it; the style they box in is dropped with it). */
	public static void setLevel(ServerPlayer player, Style style, int level) {
		Integer stored = player.getAttached(LEVELS);
		int packed = stored == null ? 0 : stored;
		int shift = style.ordinal() * 4;
		player.setAttached(LEVELS, packed & ~(0xF << shift) | Mth.clamp(level, 0, MAX_LEVEL) << shift);
		if (level <= 0 && style(player) == style) {
			player.setAttached(STYLE, 0);
		}
	}

	/** Whether {@code player} is boxing right now: a style they know ({@link #known}), and their fists up ({@link #fists}). */
	public static boolean boxing(Player player) {
		Style style = style(player);
		return style != null && known(player, style) && !player.isSpectator() && fists(player);
	}

	/**
	 * Whether {@code player}'s main hand boxes (both sides). Andy (2026-12-09): "change this so fist gear is no longer
	 * required for styles". Fist gear always does (it keeps its own extras: a cestus's damage, the bracers' block, its
	 * wear, its look). A bare fist does in combat mode ({@code combat/CombatStance}), where the
	 * stance was only ever shown, so an empty hand outside a fight digs, opens, places and freeruns as it always has. A Z
	 * Fighter's bare hands stay his own art (his combos, guard and counters); with fist gear he boxes like anyone. Anything
	 * else in hand (a blade, a tool, a block) never boxes.
	 */
	public static boolean fists(Player player) {
		if (BoxingGear.strapsOn(player.getMainHandItem())) {
			// fist gear held is only an item, which never boxes: strapped on, it is the fist's (Wrists)
			return false;
		}
		ItemStack main = com.jaymospowers.baubles.HandPlace.main(player);
		if (BoxingGear.isGear(main)) {
			return true;
		}
		if (OffhandPunch.knuckles(main) >= 0) {
			// (Andy, 2026-12-18) Kingdoms' fighting knuckles box as bare fists do: in combat mode, with their own numbers
			return com.jaymospowers.combat.CombatStance.on(player);
		}
		return main.isEmpty() && com.jaymospowers.combat.CombatStance.on(player)
			&& !com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE);
	}

	/**
	 * Whether {@code player}'s main hand is a boxer's: fist gear, or nothing (for what counts toward a style, in or out of
	 * combat mode); a Z Fighter's bare hands are his own art's, not a style's.
	 */
	public static boolean bareOrGear(Player player) {
		if (BoxingGear.strapsOn(player.getMainHandItem())) {
			return false;
		}
		ItemStack main = com.jaymospowers.baubles.HandPlace.main(player);
		return BoxingGear.isGear(main) || OffhandPunch.knuckles(main) >= 0
			|| main.isEmpty() && !com.jaymospowers.core.Powers.has(player, com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE);
	}

	/** How spent {@code player} looks ({@link #FRESH}, {@link #TIRING}, {@link #GASSED}), as everyone is told it (both sides). */
	public static int spent(Player player) {
		Integer look = player.getAttached(LOOK);
		return look == null ? FRESH : look & 3;
	}

	/** The last punch {@code player} was seen to throw, or null (both sides). */
	public static @Nullable Punch shownPunch(Player player) {
		Integer look = player.getAttached(LOOK);
		int index = look == null ? 0 : look >> LOOK_PUNCH_SHIFT & 0x1F;
		return index >= 1 && index <= Punch.values().length ? Punch.values()[index - 1] : null;
	}

	/** Whether {@code player} is boxing and running low: {@link #TIRING_FEATHERS} or fewer left, but not yet {@link #gassed}. */
	public static boolean tiring(Player player) {
		return boxing(player) && !player.isCreative() && !gassed(player) && Feathers.view(player).feathers() <= TIRING_FEATHERS;
	}

	/** Whether {@code player} is out of stamina ({@link Feathers}' exhausted state). */
	public static boolean gassed(Player player) {
		return !player.isCreative() && Feathers.view(player).exhausted();
	}

	/**
	 * How long {@code player}'s punches wind up, as everyone is told it ({@link #LOOK}, from their first punch), else
	 * from their own pace (both sides).
	 */
	public static int windup(Player player) {
		Integer look = player.getAttached(LOOK);
		int told = look == null ? 0 : look >> LOOK_WINDUP_SHIFT & 0x1F;
		if (told > 0) {
			return told;
		}
		return FistPace.impact(interval(player));
	}

	/** Ticks between {@code player}'s punches now ({@link FistPace#cycle}: Finesse, armour, kicks, wind). */
	public static int interval(Player player) {
		return Math.max(2, Math.round(FistPace.cycle(player)));
	}

	/** {@code player}'s punch, start to the next, in half ticks (two at the least), for the attack speed shown. */
	private static int halves(Player player) {
		return Math.max(4, Math.round(FistPace.cycle(player) * 2.0F));
	}

	/** Whether {@code player} kicks in heavy boots (iron and up: anything that isn't leather; Andy's pick). Both sides. */
	public static boolean heavyBoots(Player player) {
		ItemStack feet = player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET);
		if (feet.isEmpty() || feet.is(net.minecraft.world.item.Items.LEATHER_BOOTS)) {
			return false;
		}
		net.minecraft.world.item.equipment.Equippable worn = feet.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
		net.minecraft.world.item.component.ItemAttributeModifiers mods = feet.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
		if (worn == null || mods == null) {
			return false;
		}
		// (iron boots give two armour; leather and cloth give one or none)
		double armour = 0.0;
		for (net.minecraft.world.item.component.ItemAttributeModifiers.Entry entry : mods.modifiers()) {
			if (entry.attribute().is(Attributes.ARMOR)) {
				armour += entry.modifier().amount();
			}
		}
		return armour >= HEAVY_BOOTS_ARMOUR;
	}

	/**
	 * Whether {@code player} is in the middle of a kick (winding up or out): Branching's trade, "you're easier to knock down
	 * mid-kick" ({@code combat.Poise} takes {@link #MID_KICK_POSTURE} times the posture off them then). Server.
	 */
	public static boolean midKick(Player player) {
		State state = STATES.get(player.getUUID());
		return state != null && state.last != null && state.last.kick()
			&& player.level().getGameTime() - state.lastPunch <= windup(player) + KICK_OUT_TICKS;
	}

	/** A punch's stamina (half-feathers) at {@code level}. */
	public static float costAt(int level) {
		return COST_FIRST + (COST_LAST - COST_FIRST) * (Mth.clamp(level, 1, MAX_LEVEL) - 1) / (MAX_LEVEL - 1);
	}

	/** The last punch {@code player} threw, or null (server). */
	public static @Nullable Punch lastPunch(ServerPlayer player) {
		State state = STATES.get(player.getUUID());
		return state == null ? null : state.last;
	}

	// ---- the punch ---------------------------------------------------------------------------------------------------

	/**
	 * What one blocked blow costs {@code boxer} (half-feathers): by the blow, whatever its weight, more in the Arrow Slit's
	 * tight guard, less the better the gear raised ({@link BoxingGear#blockCostShare}). For {@code combat/Guard}.
	 */
	public static float blockCost(Player boxer) {
		return (style(boxer) == Style.ARROW_SLIT ? ARROW_SLIT_BLOCK_COST : BLOCK_COST) * BoxingGear.wornBlockCostShare(boxer);
	}

	/** Whether {@code target} has a guard up that {@code boxer}'s punch runs into (a block, from their front). */
	private static boolean blockedBy(LivingEntity target, ServerPlayer boxer) {
		if (!target.isBlocking()) {
			return false;
		}
		Vec3 facing = target.getLookAngle().multiply(1.0, 0.0, 1.0);
		Vec3 toBoxer = boxer.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		return facing.dot(toBoxer) > 0.0;
	}

	/** Spends {@code cost} half-feathers of {@code boxer}'s stamina, fractions carried over; false if there is none to spend. */
	public static boolean spend(ServerPlayer boxer, float cost) {
		if (gassed(boxer)) {
			return false;
		}
		State state = STATES.computeIfAbsent(boxer.getUUID(), id -> new State());
		state.owed += cost;
		int whole = (int)state.owed;
		if (whole > 0) {
			state.owed -= whole;
			return Feathers.spend(boxer, whole);
		}
		return true;
	}

	/** A left click at the air ({@link AirPunch}): the string's next punch, at nobody, if this player is boxing and able. */
	private static void punchAir(ServerPlayer boxer) {
		if (boxing(boxer) && boxer.isAlive() && !com.jaymospowers.core.wounds.Downed.isDowned(boxer)) {
			punch(boxer, AIR, false);
		}
	}

	/** {@code target}: the one it is aimed at (entity id), or {@link #AIR}. {@code queued}: a click that came early, thrown now that the rhythm allows. */
	private static void punch(ServerPlayer boxer, int target, boolean queued) {
		ServerLevel level = boxer.level();
		Style style = style(boxer);
		if (style == null) {
			return;
		}
		State state = STATES.computeIfAbsent(boxer.getUUID(), id -> new State());
		long now = level.getGameTime();
		if (!queued && now < state.readyAt - BUFFER) {
			// far too soon: the click is lost (a combo fighter's click, not a held trigger)
			return;
		}
		if (state.winding != -1 || now < state.readyAt - EARLY_SLACK) {
			// too soon (or the last punch is still winding up): one punch waits its turn ({@link #tick}); nothing is spent yet.
			// A click at the air never takes the place of one waiting for a foe.
			if (target != AIR || state.queued == -1) {
				state.queued = target;
			}
			return;
		}
		state.queued = -1;
		boolean gassed = gassed(boxer);
		// (a half-tick pace, since Andy doubled it on 2026-12-22, carries over to the next punch, as the string engine's does)
		float cycle = FistPace.cycle(boxer) + state.paceCarry;
		int interval = Math.max(2, (int) cycle);
		state.paceCarry = Mth.clamp(cycle - interval, 0.0F, 1.0F);
		// an early punch borrows from the next one, so the rhythm holds on average
		state.readyAt = Math.max(now, state.readyAt) + interval;
		if (now - state.lastPunch > STRING_RESET) {
			state.step = 0;
		}
		// a strong attack an evade earned comes before the string (and never when gassed)
		BoxingEvades.Strong strong = gassed ? null : BoxingEvades.takeStrong(boxer, now);
		// (the string's three and its finisher, so the hands keep taking turns round and round)
		int at = state.step++ % 4;
		Punch punch = strong != null ? strong.punch() : at == 3 ? clashFinisher(style) : style.punch(at);
		state.last = punch;
		// everyone is told which punch it is (and how spent the boxer is), for the poses
		int windup = FistPace.impact(interval);
		boxer.setAttached(LOOK, (gassed ? GASSED : tiring(boxer) ? TIRING : FRESH) | punch.ordinal() + 1 << LOOK_PUNCH_SHIFT | (state.shown++ & 0xFF) << LOOK_COUNT_SHIFT
			| windup << LOOK_WINDUP_SHIFT);
		state.lastPunch = now;
		boolean heavy = strong != null && strong.heavy();
		if (heavy) {
			// (a strong attack costs the same at every level)
			spend(boxer, BoxingEvades.STRONG_COST);
		} else if (!gassed) {
			spend(boxer, costAt(level(boxer, style)) * FistPace.windShare(boxer));
		}
		// the windup: the blow lands in a moment ({@link #tick}, {@link #land}), if the foe is still there to hit
		state.winding = target;
		state.landAt = now + windup;
		state.strong = strong;
		state.windGassed = gassed;
	}

	/** A punch thrown at the air comes to its end: the swish, and a strong attack it carried is spent. */
	private static void whiff(ServerPlayer boxer, State state) {
		Punch punch = state.last;
		boolean heavy = state.strong != null && state.strong.heavy();
		state.strong = null;
		float pitch = soundPitch(punch, heavy);
		boxer.level().playSound(null, boxer.getX(), boxer.getEyeY(), boxer.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.25F, pitch + 0.4F);
	}

	/** The punch {@code boxer} wound up lands on {@code target}, if it is still in reach. */
	private static void land(ServerPlayer boxer, LivingEntity target, State state) {
		ServerLevel level = boxer.level();
		long now = level.getGameTime();
		Punch punch = state.last;
		BoxingEvades.Strong strong = state.strong;
		boolean gassed = state.windGassed;
		boolean heavy = strong != null && strong.heavy();
		state.strong = null;
		float pitch = soundPitch(punch, heavy);
		double reach = RANGE + (strong == null ? 0.0 : strong.reach());
		if (!target.isAlive() || target.getBoundingBox().distanceToSqr(boxer.getEyePosition()) > reach * reach
			|| BoxingEvades.outOfReach(boxer, target, now)) {
			// out of reach (or slipped clear by the combo breaker): the punch is thrown at the air
			level.playSound(null, boxer.getX(), boxer.getEyeY(), boxer.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.4F, pitch + 0.3F);
			return;
		}
		// (a cestus hits harder; levels never do)
		float damage = (strong != null ? strong.damage() : PUNCH_DAMAGE) + BoxingGear.punchBonus(com.jaymospowers.baubles.HandPlace.main(boxer));
		if (gassed) {
			damage = Math.min(GASSED_CAP, damage * (1.0F - GASSED_CUT));
		}
		if (state.victim == target.getId() && now - state.landed <= IMMUNITY_GATE) {
			// the immunity this boxer's own last punch left never swallows the next one
			target.setInvulnerableTime(0);
		}
		// (a punch into a raised guard still lands what gets through, but it isn't one of the combo breaker's row)
		boolean blocked = blockedBy(target, boxer);
		Vec3 before = target.getDeltaMovement();
		if (!target.hurtServer(level, level.damageSources().playerAttack(boxer), damage)) {
			return;
		}
		state.victim = target.getId();
		state.landed = now;
		// most of the shove is taken back, so a flurry stays in reach (the pull counter keeps all of it and more)
		Vec3 after = target.getDeltaMovement();
		target.setDeltaMovement(before.add(after.subtract(before).scale(strong != null ? strong.knockback() : PUNCH_KNOCKBACK)));
		target.syncVelocity = true;
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, heavy ? 1.0F : 0.8F, pitch);
		if (strong != null) {
			BoxingEvades.strongLanded(boxer, target, strong, now);
		}
		if (!blocked) {
			BoxingEvades.landed(boxer, target, now);
		}
		BoxingTraining.landed(boxer, target, now);
		if (!blocked) {
			PressurePoints.landed(boxer, target);
			bodyShot(target, punch);
		}
		ItemStack gear = com.jaymospowers.baubles.HandPlace.main(boxer);
		if (BoxingGear.isGear(gear)) {
			gear.hurtAndBreak(1, boxer, InteractionHand.MAIN_HAND);
		}
	}

	/** Branching's half a block more reach ({@link #KICK_REACH}), on or off. */
	private static void kickReach(ServerPlayer player, boolean on) {
		AttributeInstance range = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
		if (range == null || range.hasModifier(KICK_REACH_ID) == on) {
			return;
		}
		if (on) {
			range.addTransientModifier(new AttributeModifier(KICK_REACH_ID, KICK_REACH, AttributeModifier.Operation.ADD_VALUE));
		} else {
			range.removeModifier(KICK_REACH_ID);
		}
	}

	/** A punch's sound pitch: the jabs high and quick, the straights lower, a body shot a dull thud, a heavy one lowest. */
	static float soundPitch(@Nullable Punch punch, boolean heavy) {
		if (heavy) {
			return 0.7F;
		}
		if (punch == null) {
			return 1.05F;
		}
		return punch.body() ? 0.8F : switch (punch) {
			case JAB, DOUBLE_JAB -> 1.3F;
			case CROSS, STEP_STRAIGHT, OVERHAND, SUPERMAN -> 0.9F;
			case ELBOW, HAMMER_FIST, AXE_KICK, BACK_KICK, SIDE_KICK, FLYING_SIDE_KICK -> 0.8F;
			case ROUNDHOUSE, REAR_ROUNDHOUSE, SPINNING_HOOK_KICK, TORNADO_KICK, FRONT_KICK -> 0.9F;
			case SPINNING_BACKFIST -> 1.15F;
			default -> 1.05F;
		};
	}

	/** What a body shot that gets through takes off a player's stamina (half-feathers), on top of the blow. */
	static final float BODY_WIND = 2.0F;
	/** ... and off a fighting NPC's wind (Kingdoms' NpcStamina, out of its 20). */
	static final float BODY_WIND_NPC = 3.0F;

	/**
	 * A body shot ({@link Punch#body}) that got through costs {@code target} extra wind (Andy, 2026-12-10: "Body shots aim
	 * low and cost the foe extra wind"): a player's stamina drains, a Kingdoms fighter's wind is spent.
	 */
	static void bodyShot(LivingEntity target, @Nullable Punch punch) {
		if (punch == null || !punch.body()) {
			return;
		}
		if (target instanceof ServerPlayer player) {
			Feathers.drain(player, BODY_WIND);
		} else if (target instanceof net.minecraft.world.entity.Mob mob) {
			com.jaymospowers.compat.KingdomsCompat.call("NpcStamina", "spend", new Class<?>[] {net.minecraft.world.entity.Mob.class, float.class}, null,
				mob, BODY_WIND_NPC);
		}
	}

	// ---- in the string --------------------------------------------------------------------------------------

	/**
	 * Andy (2026-11-29): Boxing's three styles go into the 4-hit string ({@link BoxingClash}). Its timing, reach
	 * and wind-up are the string's; the style picks the punch. The first three blows step through the style's own string
	 * (the Arrow Slit's jab, cross, lead hook; the Long Guard's and the Bastion's jab, cross, jab), picking up where
	 * the last left off (a pause of {@link #STRING_RESET} starts it again), and the fourth is the style's finisher
	 * ({@link #clashFinisher}). A strong attack an evade earned still comes first. Each punch costs its stamina, gassed is
	 * still gassed, and it lands as a boxer's punch does: its damage is Boxing's (levels never add any), and the evades,
	 * training, pressure points and gear wear all follow it.
	 */
	static Punch clashThrow(ServerPlayer boxer, boolean fourth, int windup) {
		Style style = style(boxer);
		State state = STATES.computeIfAbsent(boxer.getUUID(), id -> new State());
		long now = boxer.level().getGameTime();
		if (now - state.lastPunch > STRING_RESET) {
			state.step = 0;
		}
		// whatever its own rhythm had waiting is dropped: the string throws the punches now
		state.queued = -1;
		state.winding = -1;
		boolean gassed = gassed(boxer);
		BoxingEvades.Strong strong = gassed ? null : BoxingEvades.takeStrong(boxer, now);
		// (the punch picked for this place of the style's string, on the menu's Fists page: combat.StringPicks)
		Punch picked = strong != null ? null : com.jaymospowers.combat.StringPicks.fistPicked(boxer, style, com.jaymospowers.combat.Fighting.blowNumber(boxer), fourth);
		// (steered by a movement key and left on default: the punch of that key's shape, combat.strings.Steer)
		int keyed = strong != null || picked != null || fourth || style == null ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(boxer);
		Punch steered = keyed < 0 ? null : style.own(keyed);
		Punch punch = strong != null ? strong.punch() : picked != null ? picked : steered != null ? steered : fourth ? clashFinisher(style)
			: style.punch(state.step);
		if (style == Style.BRANCHING && strong == null && !fourth && !boxer.onGround() && punch.kick()) {
			// (Andy's pick: "kicking while jumping throws a flying side kick")
			punch = Punch.FLYING_SIDE_KICK;
		}
		if (punch == Punch.TORNADO_KICK && boxer.onGround()) {
			// ("the jumping spin kick takes off by itself")
			boxer.setDeltaMovement(boxer.getDeltaMovement().x, TORNADO_HOP, boxer.getDeltaMovement().z);
			boxer.needsSync = true;
			boxer.syncVelocity = true;
		}
		if (strong == null && !fourth) {
			state.step++;
		}
		state.last = punch;
		// (the Within: the punch thrown, among the style's moves or the strong attacks, combat.moves.MoveData)
		com.jaymospowers.combat.moves.MoveData.thrownId(boxer, strong != null ? "boxing_strong" : style == null ? "" : "boxing_" + style.id,
			"Boxing.Punch." + punch.name());
		boxer.setAttached(LOOK, (gassed ? GASSED : tiring(boxer) ? TIRING : FRESH) | punch.ordinal() + 1 << LOOK_PUNCH_SHIFT | (state.shown++ & 0xFF) << LOOK_COUNT_SHIFT
			| Mth.clamp(windup, 1, 31) << LOOK_WINDUP_SHIFT);
		state.lastPunch = now;
		if (strong != null && strong.heavy()) {
			spend(boxer, BoxingEvades.STRONG_COST);
		} else if (!gassed) {
			spend(boxer, costAt(level(boxer, style)) * (punch.kick() ? KICK_COST : 1.0F) * FistPace.windShare(boxer));
		}
		state.strong = strong;
		state.windGassed = gassed;
		state.clashStrong = strong;
		return punch;
	}

	/** The plain punches of fists with no style learnt ({@link #plainThrow}): what a movement key's shape picks from. */
	static final java.util.List<Punch> PLAIN_POOL = java.util.List.of(Punch.JAB, Punch.CROSS, Punch.LEAD_HOOK, Punch.REAR_HOOK, Punch.UPPERCUT);

	/**
	 * (Andy, 2026-12-18: "remove whatever disjointed animations there are and replace with the new ones") Fists that box in
	 * no style yet ({@link #fists} without {@link #boxing}) throw the string as plain punches drawn by the boxer's own
	 * poses, in place of the spinning gauntlet clips they had: jab and cross by turns (both fists), a movement key's shape
	 * (W a jab, A the lead hook, D the rear hook, S the cross), and the rear uppercut to finish. Told to everyone by
	 * {@link #LOOK} as a style's punches are; their damage, reach and stamina stay the string's plain blow's.
	 */
	static Punch plainThrow(ServerPlayer boxer, boolean fourth, int windup) {
		State state = STATES.computeIfAbsent(boxer.getUUID(), id -> new State());
		long now = boxer.level().getGameTime();
		if (now - state.lastPunch > STRING_RESET) {
			state.step = 0;
		}
		state.queued = -1;
		state.winding = -1;
		int keyed = fourth ? -1 : com.jaymospowers.combat.strings.StringEngine.steeredPlace(boxer);
		Punch steered = keyed < 0 ? null : com.jaymospowers.combat.strings.Steer.punch(PLAIN_POOL, keyed);
		Punch punch = fourth ? Punch.UPPERCUT : steered != null ? steered : state.step % 2 == 0 ? Punch.JAB : Punch.CROSS;
		if (!fourth) {
			state.step++;
		}
		state.last = punch;
		state.strong = null;
		state.clashStrong = null;
		state.windGassed = false;
		boxer.setAttached(LOOK, (gassed(boxer) ? GASSED : FRESH) | punch.ordinal() + 1 << LOOK_PUNCH_SHIFT | (state.shown++ & 0xFF) << LOOK_COUNT_SHIFT
			| Mth.clamp(windup, 1, 31) << LOOK_WINDUP_SHIFT);
		state.lastPunch = now;
		return punch;
	}

	/** A style's last blow of the string: the Arrow Slit's uppercut, the Long Guard's straight, the Bastion's cross, Branching's tornado kick. */
	static Punch clashFinisher(@Nullable Style style) {
		return style == Style.ARROW_SLIT ? Punch.UPPERCUT : style == Style.LONG_GUARD ? Punch.STRAIGHT : style == Style.BRANCHING ? Punch.TORNADO_KICK
			: Punch.CROSS;
	}

	/** A boxer's fourth blow of the string hits this much harder than a plain punch (a strong attack keeps its own). */
	static final float CLASH_FINISHER_SHARE = 1.5F;

	/** The damage of {@code boxer}'s punch thrown in the string ({@link #clashThrow}): Boxing's, not the plain blow's. */
	static float clashDamage(ServerPlayer boxer, boolean fourth) {
		State state = STATES.get(boxer.getUUID());
		BoxingEvades.Strong strong = state == null ? null : state.clashStrong;
		float damage = (strong != null ? strong.damage() : fourth ? PUNCH_DAMAGE * CLASH_FINISHER_SHARE : PUNCH_DAMAGE)
			+ BoxingGear.punchBonus(com.jaymospowers.baubles.HandPlace.main(boxer));
		if (state != null && state.last != null && state.last.kick()) {
			// a kick: harder, and harder again in heavy boots
			damage *= KICK_DAMAGE * (heavyBoots(boxer) ? BOOTS_DAMAGE : 1.0F);
		}
		if (state != null && state.windGassed) {
			damage = Math.min(GASSED_CAP, damage * (1.0F - GASSED_CUT));
		}
		return damage;
	}

	/** {@code boxer}'s punch in the string landed on {@code target}: what a landed punch earns follows it. */
	static void clashLanded(ServerPlayer boxer, LivingEntity target) {
		State state = STATES.get(boxer.getUUID());
		if (state == null) {
			return;
		}
		ServerLevel level = boxer.level();
		long now = level.getGameTime();
		BoxingEvades.Strong strong = state.clashStrong;
		state.clashStrong = null;
		state.strong = null;
		state.victim = target.getId();
		state.landed = now;
		Punch punch = state.last;
		boolean heavy = strong != null && strong.heavy();
		float pitch = soundPitch(punch, heavy);
		level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, heavy ? 1.0F : 0.8F, pitch);
		boolean blocked = blockedBy(target, boxer);
		if (strong != null) {
			BoxingEvades.strongLanded(boxer, target, strong, now);
		}
		if (!blocked) {
			BoxingEvades.landed(boxer, target, now);
		}
		BoxingTraining.landed(boxer, target, now);
		if (!blocked) {
			PressurePoints.landed(boxer, target);
			bodyShot(target, punch);
		}
		ItemStack gear = com.jaymospowers.baubles.HandPlace.main(boxer);
		if (BoxingGear.isGear(gear)) {
			gear.hurtAndBreak(1, boxer, InteractionHand.MAIN_HAND);
		}
	}

	// ---- the rhythm, shown ---------------------------------------------------------------------------------------------

	/**
	 * Tiring or gassed, a boxer shows it: everyone is told ({@link #LOOK}), and their breath shows, a faint puff now and
	 * then when tiring, a clear one with every breath when gassed. No sound.
	 */
	private static void breath(ServerPlayer player, boolean boxing) {
		Integer look = player.getAttached(LOOK);
		if (!boxing) {
			// (fists with no style throw plain punches told the same way, plainThrow: theirs stays while they're up)
			if (look != null && !fists(player)) {
				player.removeAttached(LOOK);
			}
			return;
		}
		int spent = gassed(player) ? GASSED : tiring(player) ? TIRING : FRESH;
		if ((look == null ? FRESH : look & 3) != spent) {
			player.setAttached(LOOK, (look == null ? 0 : look & ~3) | spent);
		}
		if (spent == FRESH || player.tickCount % (spent == GASSED ? GASSED_BREATH : TIRING_BREATH) != 0) {
			return;
		}
		Vec3 mouth = player.getEyePosition().add(player.getLookAngle().scale(BREATH_AHEAD)).add(0.0, -BREATH_BELOW, 0.0);
		player.level().sendParticles(ParticleTypes.WHITE_SMOKE, mouth.x, mouth.y, mouth.z, spent == GASSED ? GASSED_PUFFS : 1, 0.03, 0.02, 0.03, 0.005);
	}

	/** Keeps each boxer's attack speed at their rhythm, so the game's own attack indicator fills in time with it. */
	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean boxing = boxing(player);
			State state = STATES.get(player.getUUID());
			if (state != null && state.winding != -1 && (!boxing || player.level().getGameTime() >= state.landAt)) {
				// the windup is over: the blow lands (a boxer who put the gear away meanwhile throws nothing)
				int id = state.winding;
				state.winding = -1;
				// (nor does one knocked down or killed while it wound up)
				if (boxing && player.isAlive() && !com.jaymospowers.core.wounds.Downed.isDowned(player)) {
					if (id == AIR) {
						whiff(player, state);
					} else if (player.level().getEntity(id) instanceof LivingEntity target) {
						land(player, target, state);
					}
				}
			}
			if (state != null && state.queued != -1) {
				if (!boxing) {
					state.queued = -1;
				} else if (player.level().getGameTime() >= state.readyAt) {
					// the click that came early, in its turn
					int id = state.queued;
					state.queued = -1;
					if (id == AIR || player.level().getEntity(id) instanceof LivingEntity) {
						punch(player, id, true);
					}
				}
			}
			breath(player, boxing);
			if (boxing && player.tickCount % FATIGUE_EVERY == 0 && gassed(player)) {
				// gassed: the arms are lead
				player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, FATIGUE_TICKS, 0));
			}
			kickReach(player, boxing && style(player) == Style.BRANCHING);
			// (Andy, 2026-12-18) every fist fighter's attack speed shows their pace, styled or not (FistPace)
			boolean paced = boxing || FistPace.fists(player);
			if (!paced && (state == null || state.applied == 0)) {
				continue;
			}
			if (state == null) {
				state = new State();
				STATES.put(player.getUUID(), state);
			}
			// (the held item is part of it: other gear has other speeds of its own)
			// (in half ticks: the pace goes in halves since Andy doubled it, 2026-12-22)
			int wanted = paced ? halves(player) << 16 | System.identityHashCode(com.jaymospowers.baubles.HandPlace.main(player).getItem()) & 0xFFFF : 0;
			if (wanted == state.applied) {
				continue;
			}
			state.applied = wanted;
			AttributeInstance speed = player.getAttribute(Attributes.ATTACK_SPEED);
			if (speed == null) {
				continue;
			}
			speed.removeModifier(SPEED);
			if (paced) {
				// what the hand and the gear give by themselves, brought to one punch every interval
				speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED, 40.0 / halves(player) - speed.getValue(),
					AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}
}
