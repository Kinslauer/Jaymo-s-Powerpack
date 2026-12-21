package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.SeenFighting;
import com.jaymospowers.combat.StanceAbility;
import com.jaymospowers.power.nanite.mixin.MannequinAccess;
import com.jaymospowers.power.zfighter.PracticeDummy;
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
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * <b>The Within's training dummies</b> (Andy's picks for the Within, 2026-12-14). Each realm has three pale pads east of its
 * floor ({@link Within#dummySpot}); use one empty-handed and a dummy stands up on it (sneak and use it to send the dummy
 * away, and whatever it wears comes back to you). Up to three at once, one a pad.
 * <ul>
 * <li><b>It takes blows</b> and never falls: each one's number floats up off it, after what it wears, as on the Sparring
 * Dummy ({@link PracticeDummy}), and the blow, the bout's total and the damage a second show above your hotbar.</li>
 * <li><b>It wears what you hand it</b>: use armour, a shield or a weapon on it.</li>
 * <li><b>Its guard</b> covers one line you pick (low, middle or high), or none, or it changes lines after every exchange. A
 * blow on the covered line meets its <b>defence</b>: a block, a parry (you're shoved back), a dodge (it steps aside), or
 * one of the stance abilities ({@link StanceAbility.Ability}: slips aside, takes it at a cut, turns you aside, shoulders
 * you back, or waits and answers with a blow). A blow on any other line lands.</li>
 * <li><b>It fights like someone you've met</b>: any kind you've seen fight ({@link SeenFighting}), at that kind's best seen.
 * It waits, steps in, shows its blow's line as every blow does ({@link AttackTells#tellLine}), red and feints too if the
 * kind's do, strikes, and is open for a moment after, all at a real fight's pace (Andy, 2026-12-17: "Within combat
 * should be realtime combat speed"): it swings again {@link #REST} ticks after its opening closes, as a fighter out in the
 * world does. With none picked it stands still.</li>
 * <li><b>Timing</b>: how you met each of its blows ({@link StopTiming}), and how your blows fell against its rhythm: before
 * its blow (you struck first, and spoiled it), in its opening after it (how far in), or after its guard was back (how
 * late).</li>
 * <li><b>Stays on you</b>: after an exchange, a dodge or a push it fights on from where it stands while you're within
 * {@link #STAY} blocks of it; once you step further away it goes back to the middle of its pad.</li>
 * </ul>
 * <b>Its settings are changed on it, in the realm</b>: use it empty-handed to change the setting shown, sneak and use it
 * empty-handed for the next setting (its guard, its defence, who it fights like, and taking off what it wears). Its name
 * says how it's set. A dummy's blow never kills: at the last it stops short ({@code ALLOW_DEATH}).
 * <p>
 * Ticked only while loaded, and only with a player in the Within near it; nothing scans the world.
 */
public final class WithinDummies {
	/** Tag on every dummy. */
	public static final String TAG = "jaymospowers_within_dummy";
	/** The pad a dummy stands on. */
	static final Block PAD = Blocks.CHISELED_QUARTZ_BLOCK;
	// ---- tuning ----
	/** Someone this near (blocks) gets a dummy's attention; one that fights won't follow further than this from its pad. */
	static final double NOTICE = 7.0, LEASH = 4.0;
	/** It keeps fighting from where it stands while its foe is this near it (blocks); further, it goes back to its pad. */
	static final double STAY = 4.0;
	/** Its reach, and the reach it starts a blow from (blocks, from its middle to yours). */
	static final double REACH = 2.6, START_REACH = 2.2;
	/** How fast it steps in (scaled by its kind's speed against a zombie's 0.23) and back (blocks a tick). */
	static final double STEP_SPEED = 0.22, BACK_SPEED = 0.2, KIND_SPEED = 0.23;
	/** It gives up stepping in after this many ticks. */
	static final int STEP_MOST = 40;
	/** A plain blow's wind-up (ticks) for a green fighter, and how much quicker each step of skill makes it. */
	static final int WINDUP = AttackTells.LINED_WINDUP, WINDUP_SKILL = 2;
	/**
	 * Its opening after a blow (ticks) for a green fighter, how much shorter each step of skill makes it, and its least: the
	 * rest of a real fighter's swing after its blow falls (about 0.3 to 0.5 s).
	 */
	static final int OPENING = 10, OPENING_SKILL = 1, OPENING_LEAST = 6;
	/** Its wait from its opening closing to its next blow (ticks): a real fighter's, Kingdoms' MobCombat recovery. */
	static final int REST = 4;
	/** A blow this long after its opening closed is late; later still, it's a fresh one (ticks). */
	static final int LATE = 20;
	/** Its blows: never under this, and never over a kind's most ({@link SeenFighting}). */
	static final float LEAST_DAMAGE = 1.0F;
	/** A dodge's step aside, a parry's shove of you, a shoulder's, a turn's (blocks a tick). */
	static final double DODGE_STEP = 0.5, PARRY_SHOVE = 0.5;
	/** Wait and answer: its answer comes this many ticks after the blow it waited out, at this much of its kind's blow. */
	static final int ANSWER_TICKS = StanceAbility.ANSWER_HOLD + 2;
	static final float ANSWER_SHARE = 0.6F;
	/** A changing guard: a new line this long after a blow it met, standing still (ticks). */
	static final int CHANGE_AFTER = 10;
	/** Its blows are told back this long after they start (ticks). */
	static final int WATCH_TICKS = 60;

	// guard settings
	static final int OPEN = 0, LOW = 1, MIDDLE = 2, HIGH = 3, CHANGING = 4, GUARDS = 5;
	// defences: block, parry, dodge, then each stance ability that meets a blow, in its order (Seize meets none)
	static final int BLOCK = 0, PARRY = 1, DODGE = 2, ABILITY = 3;
	static final int DEFENCES = ABILITY + StanceAbility.Ability.DEFENCES;
	// the settings pages
	static final int PAGE_GUARD = 0, PAGE_DEFENCE = 1, PAGE_FIGHTS = 2, PAGE_ARMOUR = 3, PAGES = 4;

	/**
	 * How a dummy is set: its pad ({@code spot}, 0 to 2), its guard, its defence, whom it fights like ({@code fights}: a
	 * {@link SeenFighting} kind; empty: it stands still) and how ({@code fighter}), and the settings page in hand.
	 */
	public record Setup(int spot, int guard, int defence, String fights, SeenFighting.@Nullable Fighter fighter, int page) {
		public static final Codec<Setup> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("spot", 0).forGetter(Setup::spot),
			Codec.INT.optionalFieldOf("guard", OPEN).forGetter(Setup::guard),
			Codec.INT.optionalFieldOf("defence", BLOCK).forGetter(Setup::defence),
			Codec.STRING.optionalFieldOf("fights", "").forGetter(Setup::fights),
			SeenFighting.Fighter.CODEC.optionalFieldOf("fighter").forGetter(s -> java.util.Optional.ofNullable(s.fighter())),
			Codec.INT.optionalFieldOf("page", PAGE_GUARD).forGetter(Setup::page)
		).apply(i, (spot, guard, defence, fights, fighter, page) -> new Setup(spot, guard, defence, fights, fighter.orElse(null), page)));

		Setup with(int guard, int defence, String fights, SeenFighting.@Nullable Fighter fighter, int page) {
			return new Setup(spot, guard, defence, fights, fighter, page);
		}

		boolean fighting() {
			return fighter != null && !fights.isEmpty();
		}

		StanceAbility.@Nullable Ability ability() {
			return defence >= ABILITY && defence < DEFENCES ? StanceAbility.Ability.values()[defence - ABILITY] : null;
		}
	}

	/** On a dummy: how it's set. Saved with it. */
	public static final AttachmentType<Setup> SETUP = AttachmentRegistry.create(JaymosPowers.id("within_dummy"),
		builder -> builder.persistent(Setup.CODEC));

	/** What a dummy is doing in an exchange. */
	enum Phase {
		/** On its pad, guard up. */
		REST,
		/** Stepping in to reach. */
		STEP,
		/** Its blow coming. */
		WINDUP,
		/** Its blow thrown: open. */
		OPENING,
		/** Back to its pad (its foe stepped away, or it went too far), guard up again. */
		BACK
	}

	/** A loaded dummy's moment-to-moment state (not saved: an exchange starts over after a reload). */
	private static final class Live {
		final Mannequin dummy;
		Phase phase = Phase.REST;
		/** When the phase began, and when it moves on (its blow lands at {@code until} in a wind-up). */
		long since, until;
		/** The guard's line now (for a changing guard), and when it next changes (-1: not waiting to). */
		int line = GuardStances.MID;
		long changeAt = -1L;
		/** The blow coming: at whom, on which line, red, the feint's tick and line (-1: none), the red tell's tick (-1: shown). */
		@Nullable ServerPlayer target;
		int blowLine;
		boolean heavy;
		long feintAt = -1L, redAt = -1L;
		int feintTo;
		/** When its last opening closed (for a late blow), and a waited-out blow's answer (-1: none) and at whom. */
		long openingClosed = Long.MIN_VALUE / 2;
		long answerAt = -1L;
		@Nullable ServerPlayer answerTo;
		/** The bout: when it began, the last blow, the total. */
		long boutStart, boutLast;
		float boutTotal;

		Live(Mannequin dummy) {
			this.dummy = dummy;
		}
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private WithinDummies() {
	}

	static void init() {
		StopTiming.init();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mannequin dummy && isDummy(entity)) {
				LIVE.put(entity.getUUID(), new Live(dummy));
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (isDummy(entity)) {
				LIVE.remove(entity.getUUID());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
		ServerTickEvents.END_SERVER_TICK.register(WithinDummies::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!isDummy(entity)) {
				return true;
			}
			if (entity.level() instanceof ServerLevel level && amount > 0.0F) {
				Live live = LIVE.get(entity.getUUID());
				if (live != null) {
					struck(level, live, source, amount);
				}
			}
			return false;
		});
		// a dummy's blow never strikes you down: at the last it stops short (registered before the Within's own, which would wake you in your body)
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && isDummy(source.getEntity())) {
				player.setHealth(1.0F);
				return false;
			}
			return true;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !player.getMainHandItem().isEmpty()
				|| level.dimension() != Within.LEVEL || padAt(hit.getBlockPos()) < 0 || !level.getBlockState(hit.getBlockPos()).is(PAD)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				pad(server, sp, hit.getBlockPos());
			}
			return InteractionResult.SUCCESS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(entity instanceof Mannequin dummy) || !isDummy(entity) || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel server) {
				used(server, sp, dummy);
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** Whether {@code entity} is one of the Within's training dummies. */
	public static boolean isDummy(@Nullable Entity entity) {
		return entity instanceof Mannequin && entity.entityTags().contains(TAG);
	}

	// ---------------------------------------------------------------- the pads

	/** Which of its realm's three pads {@code pos} (the pad block itself) is, or -1. */
	static int padAt(BlockPos pos) {
		if (pos.getY() != Within.FLOOR - 1) {
			return -1;
		}
		int realm = Within.realmAt(pos);
		for (int i = 0; i < Within.DUMMY_SPOTS.length; i++) {
			if (Within.dummySpot(realm, i).below().equals(pos)) {
				return i;
			}
		}
		return -1;
	}

	/** Lays the three pads of realm {@code realm} where they're missing (from {@link Within#build}). */
	static void build(ServerLevel within, int realm) {
		for (int i = 0; i < Within.DUMMY_SPOTS.length; i++) {
			BlockPos pad = Within.dummySpot(realm, i).below();
			if (!within.getBlockState(pad).is(PAD)) {
				within.setBlock(pad, PAD.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	/** {@code player} used pad {@code pos} empty-handed: a dummy stands up on it; sneaking, the one on it goes. */
	private static void pad(ServerLevel level, ServerPlayer player, BlockPos pos) {
		int spot = padAt(pos);
		Mannequin there = on(level, pos.above(), spot);
		Vec3 at = Vec3.atBottomCenterOf(pos.above());
		if (player.isShiftKeyDown()) {
			if (there != null) {
				PracticeDummy.strip(level, player, there);
				LIVE.remove(there.getUUID());
				there.discard();
				level.sendParticles(ParticleTypes.POOF, at.x, at.y + 1.0, at.z, 12, 0.3, 0.6, 0.3, 0.02);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_STAND_BREAK, SoundSource.PLAYERS, 0.8F, 1.0F);
			}
			return;
		}
		if (there != null) {
			tell(player, there);
			return;
		}
		Mannequin dummy = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (dummy == null) {
			return;
		}
		dummy.addTag(TAG);
		((MannequinAccess)dummy).nanotech$hideDescription(true);
		// facing the realm's middle (west)
		dummy.snapTo(at.x, at.y, at.z, 90.0F, 0.0F);
		dummy.setAttached(SETUP, new Setup(spot, OPEN, BLOCK, "", null, PAGE_GUARD));
		name(dummy, setupOf(dummy));
		if (!level.addFreshEntity(dummy)) {
			return;
		}
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 10, 0.3, 0.1, 0.3, 0.01);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_STAND_PLACE, SoundSource.PLAYERS, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.dummy.up").withStyle(ChatFormatting.AQUA));
	}

	/** The dummy of pad {@code spot} standing near {@code pos}, or null. */
	private static @Nullable Mannequin on(ServerLevel level, BlockPos pos, int spot) {
		for (Mannequin m : level.getEntitiesOfClass(Mannequin.class, new AABB(pos).inflate(LEASH + 1.0), WithinDummies::isDummy)) {
			if (setupOf(m).spot() == spot) {
				return m;
			}
		}
		return null;
	}

	static Setup setupOf(Mannequin dummy) {
		Setup setup = dummy.getAttached(SETUP);
		return setup != null ? setup : new Setup(0, OPEN, BLOCK, "", null, PAGE_GUARD);
	}

	/** Where {@code dummy}'s pad is: the middle of its block, on the floor. */
	static Vec3 home(Mannequin dummy) {
		return Vec3.atBottomCenterOf(Within.dummySpot(Within.realmAt(dummy.blockPosition()), setupOf(dummy).spot()));
	}

	// ---------------------------------------------------------------- its settings

	/** {@code player} used the dummy: what they hold goes on it; empty-handed, the setting shown changes (sneaking, the next setting). */
	private static void used(ServerLevel level, ServerPlayer player, Mannequin dummy) {
		if (!player.getMainHandItem().isEmpty()) {
			PracticeDummy.dress(level, player, dummy);
			return;
		}
		Setup setup = setupOf(dummy);
		if (player.isShiftKeyDown()) {
			setup = setup.with(setup.guard(), setup.defence(), setup.fights(), setup.fighter(), (setup.page() + 1) % PAGES);
		} else {
			switch (setup.page()) {
				case PAGE_GUARD -> setup = setup.with((setup.guard() + 1) % GUARDS, setup.defence(), setup.fights(), setup.fighter(), setup.page());
				case PAGE_DEFENCE -> setup = setup.with(setup.guard(), (setup.defence() + 1) % DEFENCES, setup.fights(), setup.fighter(), setup.page());
				case PAGE_FIGHTS -> {
					Map<String, SeenFighting.Fighter> seen = SeenFighting.seen(player);
					if (seen.isEmpty() && setup.fights().isEmpty()) {
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.dummy.none_seen").withStyle(ChatFormatting.GRAY));
						return;
					}
					// static, then each kind seen, in order of their keys
					List<String> kinds = new ArrayList<>(seen.keySet());
					kinds.sort(null);
					int at = kinds.indexOf(setup.fights());
					String next = at + 1 < kinds.size() ? kinds.get(at + 1) : "";
					setup = setup.with(setup.guard(), setup.defence(), next, next.isEmpty() ? null : seen.get(next), setup.page());
				}
				default -> {
					PracticeDummy.strip(level, player, dummy);
					level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.9F);
				}
			}
			level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.4F, 1.4F);
		}
		dummy.setAttached(SETUP, setup);
		Live live = LIVE.get(dummy.getUUID());
		if (live != null) {
			live.line = lineOf(setup.guard(), live.line);
			if (live.phase != Phase.REST && !setup.fighting()) {
				calledOff(live);
			}
		}
		name(dummy, setup);
		tell(player, dummy);
	}

	/** Shows {@code player} the setting in hand on {@code dummy}, and how to change it. */
	private static void tell(ServerPlayer player, Mannequin dummy) {
		Setup setup = setupOf(dummy);
		Component value = switch (setup.page()) {
			case PAGE_GUARD -> guardName(setup.guard());
			case PAGE_DEFENCE -> defenceName(setup.defence());
			case PAGE_FIGHTS -> fightsName(setup);
			default -> Component.translatable("message.jaymospowers.within.dummy.armour_off");
		};
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.dummy.setting",
			Component.translatable("message.jaymospowers.within.dummy.page." + setup.page()), value).withStyle(ChatFormatting.AQUA));
	}

	/** Its name: how it's set, over its head. */
	private static void name(Mannequin dummy, Setup setup) {
		dummy.setCustomName(Component.translatable("entity.jaymospowers.within_dummy", guardName(setup.guard()),
			defenceName(setup.defence()), fightsName(setup)));
		dummy.setCustomNameVisible(true);
	}

	static Component guardName(int guard) {
		return Component.translatable("message.jaymospowers.within.dummy.guard." + Mth.clamp(guard, 0, GUARDS - 1));
	}

	static Component defenceName(int defence) {
		if (defence >= ABILITY && defence < DEFENCES) {
			return Component.translatable(StanceAbility.Ability.values()[defence - ABILITY].key());
		}
		return Component.translatable("message.jaymospowers.within.dummy.defence." + Mth.clamp(defence, 0, ABILITY - 1));
	}

	static Component fightsName(Setup setup) {
		return setup.fighting() ? Component.translatable("message.jaymospowers.within.dummy.fights", SeenFighting.name(setup.fights()))
			: Component.translatable("message.jaymospowers.within.dummy.still");
	}

	/** The guard line a setting holds ({@code now}: a changing guard's line just now; open: none, as the middle). */
	static int lineOf(int guard, int now) {
		return switch (guard) {
			case LOW -> GuardStances.LOW;
			case MIDDLE -> GuardStances.MID;
			case HIGH -> GuardStances.HIGH;
			default -> now;
		};
	}

	// ---------------------------------------------------------------- struck

	/** A blow on the dummy: it meets its defence, or lands (its number), and the striker hears how it fell against its rhythm. */
	private static void struck(ServerLevel level, Live live, DamageSource source, float amount) {
		Mannequin dummy = live.dummy;
		Setup setup = setupOf(dummy);
		long now = level.getGameTime();
		ServerPlayer striker = source.getEntity() instanceof ServerPlayer p ? p : null;
		int line = GuardStances.line(dummy, source);
		Component timing = null;
		boolean guarding = live.phase == Phase.REST || live.phase == Phase.BACK || live.phase == Phase.STEP;
		if (live.phase == Phase.WINDUP) {
			// struck first: its blow is spoiled
			timing = Component.translatable("message.jaymospowers.within.dummy.first", live.until - now);
			word(level, dummy, "first", StopTiming.WORD_COLOR_GOOD);
			calledOff(live);
		} else if (live.phase == Phase.OPENING) {
			timing = Component.translatable("message.jaymospowers.within.dummy.punish", now - live.since, live.until - live.since);
		} else if (setup.fighting() && now - live.openingClosed <= LATE) {
			timing = Component.translatable("message.jaymospowers.within.dummy.late", now - live.openingClosed);
		}
		if (guarding && setup.guard() != OPEN && line == live.line && defend(level, live, setup, source, striker, amount, line, timing)) {
			met(live, setup, now);
			return;
		}
		land(level, live, source, amount, striker, line, timing);
		met(live, setup, now);
	}

	/** The blow on the covered line meets the dummy's defence: true if it stopped it (else it lands, at a cut, by the caller). */
	private static boolean defend(ServerLevel level, Live live, Setup setup, DamageSource source, @Nullable ServerPlayer striker, float amount,
		int line, @Nullable Component timing) {
		Mannequin dummy = live.dummy;
		StanceAbility.Ability ability = setup.ability();
		String word;
		if (ability == null) {
			switch (setup.defence()) {
				case PARRY -> {
					word = "parried";
					level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.9F, 1.5F);
					shove(striker, dummy, PARRY_SHOVE);
				}
				case DODGE -> {
					word = "dodged";
					aside(dummy, striker);
				}
				default -> {
					word = "blocked";
					level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.8F, 1.0F);
				}
			}
		} else {
			switch (ability) {
				case SIDE_SLIP -> aside(dummy, striker);
				case TAKE_IT -> {
					// it braces and takes it at a cut: the number still shows
					land(level, live, source, amount * StanceAbility.TAKE_CUT, striker, line, timing);
					word(level, dummy, "took_it", StopTiming.WORD_COLOR_FAIR);
					return true;
				}
				case TURN_ASIDE -> shove(striker, dummy, StanceAbility.TURN_THROW);
				case SHOULDER_THROUGH -> shove(striker, dummy, StanceAbility.SHOULDER_PUSH);
				case WAIT_AND_ANSWER -> {
					live.answerAt = level.getGameTime() + ANSWER_TICKS;
					live.answerTo = striker;
				}
			}
			word = ability.id();
			level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		word(level, dummy, word, StopTiming.WORD_COLOR_FAIR);
		if (striker != null) {
			Component said = Component.translatable("message.jaymospowers.within.dummy.met", Component.translatable(
				"message.jaymospowers.within.timing.line." + StopTiming.lineName(line)));
			striker.sendOverlayMessage((timing == null ? said.copy() : timing.copy().append(" ").append(said)).withStyle(ChatFormatting.WHITE));
		}
		return true;
	}

	/** The blow lands: it flinches, its number floats up, the striker hears the blow, the bout and its timing. */
	private static void land(ServerLevel level, Live live, DamageSource source, float amount, @Nullable ServerPlayer striker, int line,
		@Nullable Component timing) {
		Mannequin dummy = live.dummy;
		float dealt = PracticeDummy.dealt(level, dummy, source, amount);
		level.broadcastDamageEvent(dummy, source);
		level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.ARMOR_STAND_HIT, SoundSource.PLAYERS, 0.8F, 1.0F);
		PracticeDummy.show(level, dummy, PracticeDummy.numberText(dealt, PracticeDummy.colour(source)));
		long now = level.getGameTime();
		if (live.boutTotal <= 0.0F || now - live.boutLast > PracticeDummy.BOUT_GAP) {
			live.boutStart = now;
			live.boutTotal = 0.0F;
		}
		live.boutLast = now;
		live.boutTotal += dealt;
		if (striker != null) {
			float seconds = Math.max(1.0F, (now - live.boutStart) / 20.0F);
			Component bout = Component.translatable("message.jaymospowers.practice_dummy.bout", PracticeDummy.one(dealt), PracticeDummy.one(live.boutTotal),
				PracticeDummy.one(live.boutTotal / seconds));
			striker.sendOverlayMessage((timing == null ? bout.copy() : timing.copy().append(" ").append(bout)).withStyle(ChatFormatting.WHITE));
		}
	}

	/** A blow met (landed or stopped): a changing guard picks its next line a moment later. */
	private static void met(Live live, Setup setup, long now) {
		if (setup.guard() == CHANGING && !setup.fighting()) {
			live.changeAt = now + CHANGE_AFTER;
		}
	}

	/** The dummy steps aside from {@code from}'s blow (it fights on from there, or goes back to its pad if they're gone). */
	static void aside(LivingEntity dummy, @Nullable LivingEntity from) {
		Vec3 facing = from == null ? Vec3.directionFromRotation(0.0F, dummy.getYRot()) : from.position().subtract(dummy.position());
		Vec3 side = new Vec3(-facing.z, 0.0, facing.x);
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		if (dummy.getRandom().nextBoolean()) {
			side = side.scale(-1.0);
		}
		dummy.setDeltaMovement(side.x * DODGE_STEP, 0.15, side.z * DODGE_STEP);
		dummy.level().playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	/** {@code who} is shoved back from {@code from} by {@code force}. */
	static void shove(@Nullable LivingEntity who, LivingEntity from, double force) {
		if (who == null) {
			return;
		}
		Vec3 away = who.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, from.getYRot()) : away.normalize();
		who.push(away.x * force, 0.1, away.z * force);
		who.syncVelocity = true;
		who.needsSync = true;
	}

	/** A word floating up off the dummy. */
	static void word(ServerLevel level, LivingEntity dummy, String word, int colour) {
		PracticeDummy.show(level, dummy, Component.translatable("message.jaymospowers.within.dummy.word." + word).withStyle(s -> s.withColor(colour)));
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		if (LIVE.isEmpty()) {
			return;
		}
		ServerLevel within = server.getLevel(Within.LEVEL);
		if (within == null || within.players().isEmpty()) {
			return;
		}
		long now = within.getGameTime();
		for (Iterator<Live> it = LIVE.values().iterator(); it.hasNext();) {
			Live live = it.next();
			Mannequin dummy = live.dummy;
			if (dummy.isRemoved()) {
				it.remove();
				continue;
			}
			if (dummy.level() != within) {
				continue;
			}
			ServerPlayer near = nearest(within, dummy);
			if (near == null && live.phase == Phase.REST && live.answerAt < 0L && atHome(dummy)) {
				continue;
			}
			step(within, live, setupOf(dummy), near, now);
		}
	}

	/** The nearest player within {@link #NOTICE} of the dummy's pad, or null. */
	private static @Nullable ServerPlayer nearest(ServerLevel level, Mannequin dummy) {
		Vec3 home = home(dummy);
		ServerPlayer best = null;
		double bestDistance = NOTICE * NOTICE;
		for (ServerPlayer player : level.players()) {
			double d = player.position().distanceToSqr(home);
			if (d <= bestDistance && player.isAlive() && !player.isSpectator()) {
				best = player;
				bestDistance = d;
			}
		}
		return best;
	}

	private static boolean atHome(Mannequin dummy) {
		Vec3 home = home(dummy);
		return dummy.position().subtract(home).horizontalDistanceSqr() < 0.02;
	}

	private static void step(ServerLevel level, Live live, Setup setup, @Nullable ServerPlayer near, long now) {
		Mannequin dummy = live.dummy;
		if (near != null) {
			face(dummy, near);
		}
		if (live.answerAt >= 0L && now >= live.answerAt) {
			// waited it out: its answer
			ServerPlayer to = live.answerTo;
			live.answerAt = -1L;
			live.answerTo = null;
			if (to != null && to.isAlive() && to.distanceTo(dummy) <= REACH + 0.5) {
				dummy.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				float damage = setup.fighting() ? Math.max(LEAST_DAMAGE, setup.fighter().damage() * ANSWER_SHARE) : LEAST_DAMAGE;
				StopTiming.watch(to, dummy, WATCH_TICKS);
				to.hurtServer(level, level.damageSources().mobAttack(dummy), damage);
			}
		}
		if (live.changeAt >= 0L && now >= live.changeAt && live.phase == Phase.REST) {
			live.changeAt = -1L;
			newLine(level, live);
		}
		switch (live.phase) {
			case REST -> {
				// it stays where it is while its foe is close; with nobody close it goes back to its pad first
				boolean staying = setup.fighting() && near != null && near.distanceTo(dummy) <= STAY;
				if (!staying && !back(dummy)) {
					return;
				}
				if (!setup.fighting() || near == null || now < live.until) {
					return;
				}
				if (near.distanceTo(dummy) > START_REACH) {
					enter(live, Phase.STEP, now, now + STEP_MOST);
				} else {
					windUp(level, live, setup, near, now);
				}
			}
			case STEP -> {
				if (!setup.fighting() || near == null || now >= live.until || dummy.position().distanceTo(home(dummy)) > LEASH) {
					enter(live, Phase.BACK, now, now);
					return;
				}
				if (near.distanceTo(dummy) <= START_REACH) {
					dummy.setDeltaMovement(0.0, dummy.getDeltaMovement().y, 0.0);
					windUp(level, live, setup, near, now);
					return;
				}
				Vec3 to = near.position().subtract(dummy.position()).multiply(1.0, 0.0, 1.0);
				if (to.lengthSqr() > 1.0E-4) {
					double speed = STEP_SPEED * Mth.clamp(setup.fighter().speed() / KIND_SPEED, 0.6, 1.6);
					Vec3 v = to.normalize().scale(speed);
					dummy.setDeltaMovement(v.x, dummy.getDeltaMovement().y, v.z);
				}
			}
			case WINDUP -> blowTick(level, live, setup, now);
			case OPENING -> {
				if (now >= live.until) {
					live.openingClosed = now;
					rest(level, live, setup, now);
				}
			}
			case BACK -> {
				if (back(dummy)) {
					rest(level, live, setup, now);
				}
			}
		}
	}

	/** An exchange is over: its guard up where it stands, its next blow {@link #REST} ticks off (a changing guard takes another line). */
	private static void rest(ServerLevel level, Live live, Setup setup, long now) {
		enter(live, Phase.REST, now, now + REST);
		if (setup.guard() == CHANGING) {
			newLine(level, live);
		}
	}

	private static void enter(Live live, Phase phase, long now, long until) {
		live.phase = phase;
		live.since = now;
		live.until = until;
	}

	/** Slides the dummy toward its pad; true once it's there (and set square on it). */
	private static boolean back(Mannequin dummy) {
		Vec3 home = home(dummy);
		Vec3 to = home.subtract(dummy.position()).multiply(1.0, 0.0, 1.0);
		double d = to.length();
		if (d < 0.15) {
			if (d > 1.0E-3) {
				dummy.snapTo(home.x, dummy.getY(), home.z, dummy.getYRot(), 0.0F);
			}
			dummy.setDeltaMovement(0.0, dummy.getDeltaMovement().y, 0.0);
			return true;
		}
		Vec3 v = to.scale(Math.min(BACK_SPEED, d * 0.5) / d);
		dummy.setDeltaMovement(v.x, dummy.getDeltaMovement().y, v.z);
		return false;
	}

	private static void face(Mannequin dummy, LivingEntity who) {
		Vec3 to = who.position().subtract(dummy.position());
		if (to.horizontalDistanceSqr() < 1.0E-4) {
			return;
		}
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		dummy.setYRot(yaw);
		dummy.setYHeadRot(yaw);
		dummy.setYBodyRot(yaw);
	}

	/** A changing guard takes another line, and says so. */
	private static void newLine(ServerLevel level, Live live) {
		int line = live.line + 1 + live.dummy.getRandom().nextInt(2);
		live.line = Math.floorMod(line + 1, 3) - 1;
		int guard = live.line == GuardStances.HIGH ? HIGH : live.line == GuardStances.LOW ? LOW : MIDDLE;
		PracticeDummy.show(level, live.dummy, guardName(guard).copy().withStyle(ChatFormatting.AQUA));
	}

	// ---------------------------------------------------------------- its blow

	/** Its blow begins at {@code target}: its line (the open one, most often), red now and then, a feint if its kind feints. */
	private static void windUp(ServerLevel level, Live live, Setup setup, ServerPlayer target, long now) {
		SeenFighting.Fighter fighter = setup.fighter();
		Mannequin dummy = live.dummy;
		live.target = target;
		live.blowLine = pick(dummy, target);
		live.heavy = fighter.heavy() && dummy.getRandom().nextFloat() < AttackTells.RED_CHANCE;
		int windup = live.heavy ? Mth.randomBetweenInclusive(dummy.getRandom(), AttackTells.SHAPE_SOLID, AttackTells.HEAVY_WINDUP_MOST)
			: Math.max(AttackTells.SHAPE_SOLID, WINDUP - WINDUP_SKILL * fighter.skill());
		enter(live, Phase.WINDUP, now, now + windup);
		boolean feint = !live.heavy && fighter.veteran() && windup - AttackTells.SHAPE_SOLID >= 2 * AttackTells.FEINT_LEAD
			&& dummy.getRandom().nextFloat() < GuardStances.FEINT_CHANCE;
		live.feintAt = feint ? live.until - AttackTells.SHAPE_SOLID - AttackTells.FEINT_LEAD : -1L;
		live.feintTo = feint ? other(dummy, target, live.blowLine) : live.blowLine;
		live.redAt = live.heavy ? live.until - AttackTells.SHAPE_SOLID : -1L;
		StopTiming.watch(target, dummy, windup + WATCH_TICKS);
		if (!live.heavy) {
			AttackTells.tellLine(level, dummy, target, live.blowLine, false, windup);
		}
		GuardStances.aim(dummy, live.blowLine, live.until + 1);
	}

	/** Mid blow: a red one's tell comes out late, a feint turns, and at its tick it lands (if you're still in reach). */
	private static void blowTick(ServerLevel level, Live live, Setup setup, long now) {
		Mannequin dummy = live.dummy;
		ServerPlayer target = live.target;
		if (target == null || !target.isAlive() || target.level() != level || !setup.fighting()) {
			calledOff(live);
			return;
		}
		if (now == live.redAt) {
			AttackTells.tellLine(level, dummy, target, live.blowLine, true, (int)(live.until - now));
		}
		if (now == live.feintAt) {
			live.blowLine = live.feintTo;
			AttackTells.tellLine(level, dummy, target, live.blowLine, false, (int)(live.until - now));
			GuardStances.aim(dummy, live.blowLine, live.until + 1);
			level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F);
		}
		if (now < live.until) {
			return;
		}
		dummy.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (target.distanceTo(dummy) <= REACH + 0.5) {
			if (live.heavy) {
				dummy.addTag(Guard.UNPARRYABLE_TAG);
			}
			GuardStances.aim(dummy, live.blowLine, now + 1);
			try {
				target.hurtServer(level, level.damageSources().mobAttack(dummy), Math.max(LEAST_DAMAGE, setup.fighter().damage()));
			} finally {
				GuardStances.landed(dummy);
				dummy.removeTag(Guard.UNPARRYABLE_TAG);
			}
		} else {
			GuardStances.landed(dummy);
			level.playSound(null, dummy.getX(), dummy.getY(), dummy.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.6F, 0.8F);
		}
		int skill = setup.fighter().skill();
		enter(live, Phase.OPENING, now, now + Math.max(OPENING_LEAST, OPENING - OPENING_SKILL * skill));
	}

	/** Its blow is off (struck first, or its foe gone): the tell goes, and it rests (going back to its pad if nobody's close). */
	private static void calledOff(Live live) {
		if (live.phase == Phase.WINDUP) {
			AttackTells.cancel(live.dummy);
			GuardStances.landed(live.dummy);
		}
		live.target = null;
		if (live.dummy.level() instanceof ServerLevel level) {
			rest(level, live, setupOf(live.dummy), level.getGameTime());
		}
	}

	/** A line for its blow at {@code target}: the one their guard leaves open, most often (as a mob picks, {@link GuardStances#pick}). */
	private static int pick(Mannequin dummy, LivingEntity target) {
		int stance = GuardStances.stance(target);
		float roll = dummy.getRandom().nextFloat();
		if (stance == GuardStances.MID) {
			return roll < 0.3F ? GuardStances.HIGH : roll < 0.55F ? GuardStances.LOW : GuardStances.MID;
		}
		return roll < 0.55F ? -stance : roll < 0.7F ? stance : GuardStances.MID;
	}

	/** Another line than {@code shown}, for a feint: the open one if their guard covers {@code shown}, else one or the other. */
	private static int other(Mannequin dummy, LivingEntity target, int shown) {
		int stance = GuardStances.stance(target);
		if (stance != GuardStances.MID && stance != shown) {
			return -stance;
		}
		if (shown == GuardStances.MID) {
			return dummy.getRandom().nextBoolean() ? GuardStances.HIGH : GuardStances.LOW;
		}
		return -shown;
	}

}
