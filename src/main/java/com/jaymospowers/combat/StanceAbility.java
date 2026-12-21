package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.HitStop;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.stamina.Dodge;
import com.jaymospowers.stamina.Feathers;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The stance ability: what a tap of attack with the guard key (F) held does, in place of the shove (which kept its own
 * Shove key, {@link Shove}). Each character has one, picked in the Within (the realm and its editor call {@link #set};
 * until they exist, {@code /powerdebug stance <ability>} sets it for testing). It's a player attachment in our namespace,
 * so Reincarnate wipes it with the rest of the character ({@code Mortality.wipe}); an ordinary death keeps it.
 * <p>
 * Every ability opens a short window from the tap. It costs feathers as it starts, it lets the guard down while it runs
 * (the client's {@code BashClient#guardDown}), it can't be used mid swing or in a flinch ({@link Tempo#guardLocked}), and
 * it has its own wait before the next. The five, all of them answering a blow from the front:
 * <ul>
 * <li><b>Side slip</b> ({@link Ability#SIDE_SLIP}). The way you hold picks it: left or right (or nothing) slips sideways out
 * of the blow, and anything that comes in the first {@link #SLIP_WINDOW} ticks misses; back ducks, and a high blow misses
 * for {@link #DUCK_WINDOW} ticks; forward hops, and a low sweep misses for {@link #HOP_WINDOW}. A blow that misses leaves
 * its thrower open to you ({@link #SLIP_OPENING}, {@link Vulnerable#mark}); a duck or a hop that read the line right also
 * makes your next blow a riposte ({@link Tempo#riposteReady}). A mid blow catches a duck or a hop.</li>
 * <li><b>Take it</b> ({@link Ability#TAKE_IT}). Braced for {@link #TAKE_WINDOW} ticks: blows from the front land at
 * {@link #TAKE_CUT} less ({@link #TAKE_RED_CUT} for a red one), and you don't flinch, reel or get knocked back. Your
 * posture pays for it ({@link Poise}): a blow that would break it breaks the brace and lands whole. Each blow taken
 * readies a riposte. A yellow (unblockable) blow is taken like any other.</li>
 * <li><b>Turn aside</b> ({@link Ability#TURN_ASIDE}). For {@link #TURN_WINDOW} ticks a melee blow from the front is turned
 * off its line: a parry ({@link Guard#parried}: sparks, the feathers back, the riposte) that also throws the attacker
 * across your front, turns them away and leaves them open ({@link #TURN_OPENING}). A red blow can't be turned.</li>
 * <li><b>Shoulder through</b> ({@link Ability#SHOULDER_THROUGH}). You step in behind your shoulder; for
 * {@link #SHOULDER_WINDOW} ticks the first one in front of you winding up or swinging ({@link Bash#attack}) has the blow
 * broken ({@link Bash#interrupt}), takes a heavy blow to their posture and is pushed back. A blow that lands on you in the
 * window is jammed ({@link #SHOULDER_JAM} of it) and breaks the same way; a red one lands whole. Shouldering into nothing
 * leaves you open ({@link #SHOULDER_WHIFF}).</li>
 * <li><b>Wait and answer</b> ({@link Ability#WAIT_AND_ANSWER}). You hold still for {@link #WAIT_WINDOW} ticks, barely
 * moving; a melee blow from the front in that time misses, and if its thrower is in reach you answer at once
 * ({@link #ANSWER_FACTOR} of your blow, a hard stagger and a hit stop), and get feathers back. A red blow isn't waited out.
 * If nothing comes you're left open ({@link #WAIT_WHIFF}): a feint or a held blow beats it.</li>
 * </ul>
 * Fair to NPCs: an ability meets their blows and a player's the same way, through the same checks; each has its counter
 * among what fighters already do (a red heavy goes through Turn aside and Wait and answer, a mid blow through a duck or a
 * hop, a delay through Wait and answer, a second blow after the brace's posture is spent through Take it), and the waits
 * and feathers stop it being held up all fight. Every blow an ability meets fires {@link #MET}.
 * <p>
 * A sixth, <b>Seize</b> ({@link Ability#SEIZE}; Andy's picks, 2026-12-21: "make the old F+M1 grab one of the selectable
 * choices"), answers nothing: the tap starts the grab at once, with a quicker sweep than the held grab ({@link Seize#seize}).
 * It's the one every character has from the start. The other five are Kingdoms skills ({@link Ability#perk}, 2 points
 * each under Weapon Forms): one not learnt can't be picked in the Within, and a pick that isn't learnt (or no longer is)
 * is Seize till it is ({@link #of}). Without Kingdoms all six are open.
 */
public final class StanceAbility {
	// ===== the knobs ================================================================================================
	/** The ability a character has before they pick one in the Within, and the one that needs no skill. */
	public static final Ability DEFAULT = Ability.SEIZE;
	/** Seize: the wait before the next tap (ticks; the grab keeps its own waits, {@link Seize#LOCKED_TICKS}). */
	public static final int SEIZE_COOLDOWN = 10;
	/** A blow counts as from the front inside this many degrees each side of where you face. */
	public static final double FRONT = 75.0;
	/** The server lets a tap through this many ticks early (client and server clocks differ a little). */
	static final int SLACK = 2;

	/** Side slip: feathers (halves) for the slip, the duck and the hop; their windows (ticks); the wait before the next. */
	public static final int SLIP_COST = 4, DUCK_COST = 2, HOP_COST = 2;
	public static final int SLIP_WINDOW = 5, DUCK_WINDOW = 8, HOP_WINDOW = 8, SLIP_COOLDOWN = 16;
	/** Side slip: the sideways step (blocks a tick), the hop's lift (blocks a tick). */
	public static final double SLIP_STEP = 0.6, HOP_UP = 0.36;
	/** Side slip: how long a missed thrower is open to you, and the riposte a right read readies (ticks). */
	public static final int SLIP_OPENING = 20, READ_RIPOSTE = 25;

	/** Take it: feathers, the brace's length, the wait, and the riposte each blow taken readies (ticks). */
	public static final int TAKE_COST = 3, TAKE_WINDOW = 12, TAKE_COOLDOWN = 30, TAKE_RIPOSTE = 25;
	/** Take it: the share of a blow cut, of a red blow, and how wide the front it braces against is (degrees each side). */
	public static final float TAKE_CUT = 0.5F, TAKE_RED_CUT = 0.25F;
	public static final double TAKE_ANGLE = 90.0;

	/** Turn aside: feathers, the window, the wait, and how long the turned attacker is open to you (ticks). */
	public static final int TURN_COST = 2, TURN_WINDOW = 6, TURN_COOLDOWN = 20, TURN_OPENING = 20;
	/** Turn aside: how hard the attacker is thrown across your front (blocks a tick), and how far an NPC is turned away (degrees). */
	public static final double TURN_THROW = 0.5;
	public static final float TURN_YAW = 50.0F;

	/** Shoulder through: feathers, the window, the wait, and how long a shoulder into nothing leaves you open (ticks). */
	public static final int SHOULDER_COST = 3, SHOULDER_WINDOW = 8, SHOULDER_COOLDOWN = 24, SHOULDER_WHIFF = 10;
	/** Shoulder through: the step in and the push back (blocks a tick), its reach (blocks) and width (degrees each side). */
	public static final double SHOULDER_STEP = 0.5, SHOULDER_PUSH = 0.6, SHOULDER_REACH = 2.2, SHOULDER_ANGLE = 50.0;
	/** Shoulder through: the share of a blow that lands on you as you jam it. */
	public static final float SHOULDER_JAM = 0.35F;

	/** Wait and answer: feathers, the wait's length, the wait before the next, and how long an empty wait leaves you open (ticks). */
	public static final int WAIT_COST = 2, WAIT_WINDOW = 14, WAIT_COOLDOWN = 30, WAIT_WHIFF = 12;
	/** Wait and answer: feathers back for an answer, and the answer's hit stop (ticks). */
	public static final int WAIT_REFUND = 2, ANSWER_HOLD = 3;
	/** Wait and answer: how much of your speed is held back while you wait (a share), and how far an answer reaches (blocks). */
	public static final double WAIT_SLOW = -0.85, ANSWER_REACH = 3.5;
	/** Wait and answer: the answer's damage (times your attack damage, and at least), and its stagger (a full blow is 1). */
	public static final float ANSWER_FACTOR = 1.5F, ANSWER_LEAST = 2.0F, ANSWER_STAGGER = 1.0F;

	/** The brace's colour (its ground and the ring where a blow is taken). */
	public static final int BRACE_COLOR = 0xB8A888;
	/** How long each pose is drawn ({@link Bash#MOVE}'s kinds; ticks). */
	public static final int DUCK_TICKS = 10, HOP_TICKS = 10, TURN_TICKS = 8, SHOULDER_TICKS = 8, ANSWER_TICKS = 7;
	// ================================================================================================================

	/**
	 * The six abilities. Their ids are saved and typed in the test command; their names are {@code stance.jaymospowers.<id>}.
	 * The five that meet a blow come first (the Within's dummies take them as defences, {@link #DEFENCES}); Seize is last,
	 * so no saved pick moves.
	 */
	public enum Ability {
		SIDE_SLIP("side_slip", SLIP_COOLDOWN, "stance_side_slip"),
		TAKE_IT("take_it", TAKE_COOLDOWN, "stance_take_it"),
		TURN_ASIDE("turn_aside", TURN_COOLDOWN, "stance_turn_aside"),
		SHOULDER_THROUGH("shoulder_through", SHOULDER_COOLDOWN, "stance_shoulder_through"),
		WAIT_AND_ANSWER("wait_and_answer", WAIT_COOLDOWN, "stance_wait_and_answer"),
		SEIZE("seize", SEIZE_COOLDOWN, "");

		/** How many come first and meet a blow (all but Seize). */
		public static final int DEFENCES = 5;

		public static final Codec<Ability> CODEC = Codec.STRING.comapFlatMap(id -> {
			Ability ability = byId(id);
			return ability == null ? DataResult.error(() -> "No stance ability " + id) : DataResult.success(ability);
		}, Ability::id);
		public static final StreamCodec<ByteBuf, Ability> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
			i -> values()[Mth.clamp(i, 0, values().length - 1)], Ability::ordinal);

		private final String id;
		private final int cooldown;
		private final String perk;

		Ability(String id, int cooldown, String perk) {
			this.id = id;
			this.cooldown = cooldown;
			this.perk = perk;
		}

		/** The Kingdoms skill that opens it ({@code skill.jaymoskingdoms.perk.<perk>}); empty for one everyone has. */
		public String perk() {
			return perk;
		}

		/** Whether it meets a blow (all but Seize). */
		public boolean defensive() {
			return this != SEIZE;
		}

		public String id() {
			return id;
		}

		/** Ticks from one use to the next. */
		public int cooldown() {
			return cooldown;
		}

		/** Its name's lang key. */
		public String key() {
			return "stance.jaymospowers." + id;
		}

		public static @Nullable Ability byId(String id) {
			for (Ability ability : values()) {
				if (ability.id.equals(id)) {
					return ability;
				}
			}
			return null;
		}
	}

	/** The character's pick, saved, kept through an ordinary death, wiped by Reincarnate; told to its owner. */
	public static final AttachmentType<Ability> CHOSEN = AttachmentRegistry.create(JaymosPowers.id("stance_ability"),
		builder -> builder.persistent(Ability.CODEC).copyOnDeath().syncWith(Ability.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Told of every blow a stance ability meets (one that slips past, is taken, turned, broken or answered). */
	@FunctionalInterface
	public interface Met {
		void met(ServerPlayer player, @Nullable LivingEntity attacker, Ability ability);
	}

	public static final Event<Met> MET = EventFactory.createArrayBacked(Met.class, listeners -> (player, attacker, ability) -> {
		for (Met listener : listeners) {
			listener.met(player, attacker, ability);
		}
	});

	/** Which way a side slip went. */
	public static final int SIDE_LEFT = 0, SIDE_RIGHT = 1, DUCK = 2, HOP = 3;

	/** One use under way: which, which way (a side slip's), until when its window holds, and whether it met a blow. */
	private static final class Use {
		final Ability ability;
		final int way;
		final long until;
		boolean met;

		Use(Ability ability, int way, long until) {
			this.ability = ability;
			this.way = way;
			this.until = until;
		}
	}

	private static final Map<UUID, Use> USES = new HashMap<>();
	/** When each may use their ability again (game time). */
	private static final Map<UUID, Long> NEXT = new HashMap<>();
	/** The side each slipped to last, for a slip with no way held (it goes the other way). */
	private static final Map<UUID, Integer> LAST_SIDE = new HashMap<>();
	/** When each last had a blow braced against or jammed (game time): that blow doesn't flinch them. */
	private static final Map<UUID, Long> BRACED = new HashMap<>();
	/** Before everyone else's damage checks (the guard's, the dodge's), so a blow this meets isn't also blocked or paid for. */
	private static final Identifier FIRST = JaymosPowers.id("stance_ability_first");
	private static final Identifier ROOT_ID = JaymosPowers.id("stance_root"), STILL_ID = JaymosPowers.id("stance_still");

	private StanceAbility() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(FIRST, StanceAbility::allow);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(StanceAbility::after);
		ServerTickEvents.END_SERVER_TICK.register(StanceAbility::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			USES.clear();
			NEXT.clear();
			LAST_SIDE.clear();
			BRACED.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> dispatcher.register(
			Commands.literal("powerdebug")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("stance")
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						Ability chosen = player.getAttached(CHOSEN);
						c.getSource().sendSuccess(() -> Component.literal("Stance ability: " + of(player).id() + (chosen == null ? " (the default)" : "")), false);
						return 1;
					})
					.then(Commands.argument("ability", StringArgumentType.word())
						.suggests((c, builder) -> {
							java.util.List<String> ids = new ArrayList<>();
							for (Ability ability : Ability.values()) {
								ids.add(ability.id());
							}
							ids.add("default");
							return SharedSuggestionProvider.suggest(ids, builder);
						})
						.executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							String id = StringArgumentType.getString(c, "ability");
							Ability ability = Ability.byId(id);
							if (ability == null && !id.equals("default")) {
								c.getSource().sendFailure(Component.literal("No stance ability " + id));
								return 0;
							}
							set(player, ability);
							c.getSource().sendSuccess(() -> Component.literal("Stance ability: " + of(player).id()), false);
							return 1;
						})))));
	}

	// ---- the pick (the Within's editor calls these) ------------------------------------------------------------------

	/**
	 * {@code player}'s stance ability (either side; the owner's client has the pick and the Kingdoms skills synced): their
	 * pick if they've learnt it, else {@link #DEFAULT} (Andy's picks, 2026-12-21: an unlearnt pick falls back to Seize).
	 */
	public static Ability of(Player player) {
		Ability chosen = player.getAttached(CHOSEN);
		return chosen == null || !learnt(player, chosen) ? DEFAULT : chosen;
	}

	/** Whether {@code player} may use {@code ability}: it needs no skill, they're in creative, Kingdoms isn't here, or they've learnt its skill. */
	public static boolean learnt(Player player, Ability ability) {
		return ability.perk().isEmpty() || player.isCreative() || !KINGDOMS
			|| com.jaymospowers.core.finisher.Finishers.questionPerk(player, ability.perk());
	}

	private static final boolean KINGDOMS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms");

	/** {@code player}'s own pick, or null if they've made none yet. */
	public static @Nullable Ability chosen(Player player) {
		return player.getAttached(CHOSEN);
	}

	/** Server: {@code player}'s stance ability is {@code ability} from now on (null: back to {@link #DEFAULT}). One not learnt is refused. */
	public static void set(ServerPlayer player, @Nullable Ability ability) {
		if (ability != null && !learnt(player, ability)) {
			return;
		}
		end(player);
		if (ability == null) {
			player.removeAttached(CHOSEN);
		} else {
			player.setAttached(CHOSEN, ability);
		}
	}

	/**
	 * Whether {@code player} could use their ability just now (both sides): not mid swing or flinching, the least it can
	 * cost to hand, and for a side slip on their feet (as the dodge asks, {@link Dodge#canDodge}'s ground rules).
	 */
	public static boolean ready(Player player) {
		if (player.isSpectator() || !player.isAlive() || Tempo.guardLocked(player)) {
			return false;
		}
		Ability ability = of(player);
		if (ability == Ability.SIDE_SLIP) {
			return Tempo.dodgeLocked(player) ? false
				: player.onGround() && !player.isPassenger() && Breaks.legsUsable(player) && !Crawl.crawling(player) && Feathers.canSpend(player, Math.min(DUCK_COST, HOP_COST));
		}
		return Feathers.canSpend(player, cost(ability, SIDE_LEFT));
	}

	/** How long {@code player}'s ability holds the guard down once tapped (ticks; a side slip's longest way). */
	public static int window(Player player) {
		Ability ability = of(player);
		return ability == Ability.SIDE_SLIP ? Math.max(SLIP_WINDOW, Math.max(DUCK_WINDOW, HOP_WINDOW)) : window(ability, SIDE_LEFT);
	}

	/** Whether {@code player} is braced in Take it's window just now: planted, nothing staggers or throws them (server; {@link Stances#immovable}). */
	public static boolean rooted(LivingEntity body) {
		Use use = USES.isEmpty() ? null : USES.get(body.getUUID());
		return use != null && use.ability == Ability.TAKE_IT && body.level().getGameTime() <= use.until;
	}

	/** Whether {@code player} is in their ability's window just now (server). */
	public static boolean active(Player player) {
		Use use = USES.get(player.getUUID());
		return use != null && player.level().getGameTime() <= use.until;
	}

	private static int cost(Ability ability, int way) {
		return switch (ability) {
			case SIDE_SLIP -> way == DUCK ? DUCK_COST : way == HOP ? HOP_COST : SLIP_COST;
			case TAKE_IT -> TAKE_COST;
			case TURN_ASIDE -> TURN_COST;
			case SHOULDER_THROUGH -> SHOULDER_COST;
			case WAIT_AND_ANSWER -> WAIT_COST;
			case SEIZE -> 0;
		};
	}

	private static int window(Ability ability, int way) {
		return switch (ability) {
			case SIDE_SLIP -> way == DUCK ? DUCK_WINDOW : way == HOP ? HOP_WINDOW : SLIP_WINDOW;
			case TAKE_IT -> TAKE_WINDOW;
			case TURN_ASIDE -> TURN_WINDOW;
			case SHOULDER_THROUGH -> SHOULDER_WINDOW;
			case WAIT_AND_ANSWER -> WAIT_WINDOW;
			case SEIZE -> 0;
		};
	}

	/** How long one of the stance poses ({@link Bash#DUCK} ... {@link Bash#ANSWER}) is drawn (ticks). */
	public static int poseTicks(int kind) {
		return switch (kind) {
			case Bash.DUCK -> DUCK_TICKS;
			case Bash.HOP -> HOP_TICKS;
			case Bash.BRACE -> TAKE_WINDOW;
			case Bash.TURN -> TURN_TICKS;
			case Bash.SHOULDER -> SHOULDER_TICKS;
			case Bash.WAIT -> WAIT_WINDOW;
			default -> ANSWER_TICKS;
		};
	}

	// ---- the tap ---------------------------------------------------------------------------------------------------

	/** The guard key's tap of attack ({@link Bash}), where it used to shove: {@code player}'s ability, if it's ready and paid for. */
	public static void use(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long next = NEXT.get(player.getUUID());
		if (!ready(player) || next != null && now < next - SLACK) {
			return;
		}
		Ability ability = of(player);
		if (ability == Ability.SEIZE) {
			// the grab, at once: it keeps its own waits, and the guard comes down with its sweep
			if (Seize.seize(player)) {
				NEXT.put(player.getUUID(), now + ability.cooldown());
				if (Guard.raised(player)) {
					player.stopUsingItem();
				}
			}
			return;
		}
		int way = ability == Ability.SIDE_SLIP ? way(player) : SIDE_LEFT;
		if (!Feathers.spend(player, cost(ability, way))) {
			return;
		}
		NEXT.put(player.getUUID(), now + ability.cooldown());
		if (Guard.raised(player)) {
			// the guard comes down for it (and the client keeps it down while the window holds: BashClient)
			player.stopUsingItem();
		}
		USES.put(player.getUUID(), new Use(ability, way, now + window(ability, way)));
		switch (ability) {
			case SIDE_SLIP -> slip(level, player, way, now);
			case TAKE_IT -> {
				Bash.pose(player, Bash.BRACE);
				modifier(player, Attributes.KNOCKBACK_RESISTANCE, ROOT_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
				MagicFx.pool(level, player.position().add(0.0, 0.05, 0.0), 0.7F, BRACE_COLOR, TAKE_WINDOW);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.6F, 0.7F);
			}
			case TURN_ASIDE -> {
				Bash.pose(player, Bash.TURN);
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.35F, 1.6F);
			}
			case SHOULDER_THROUGH -> {
				Bash.pose(player, Bash.SHOULDER);
				modifier(player, Attributes.KNOCKBACK_RESISTANCE, ROOT_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
				step(player, Vec3.directionFromRotation(0.0F, player.getYRot()), SHOULDER_STEP, 0.0);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.7F, 0.7F);
				// (a blow already winding up in front is met at once)
				shoulder(player);
			}
			case WAIT_AND_ANSWER -> {
				Bash.pose(player, Bash.WAIT);
				modifier(player, Attributes.MOVEMENT_SPEED, STILL_ID, WAIT_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4F, 0.6F);
			}
		}
	}

	/** Which way a side slip goes, by the keys held: left or right slips, back ducks, forward hops, nothing slips away from the last side. */
	private static int way(ServerPlayer player) {
		Input held = player.getLastClientInput();
		if (held.left() != held.right()) {
			return held.left() ? SIDE_LEFT : SIDE_RIGHT;
		}
		if (held.backward() && !held.forward()) {
			return DUCK;
		}
		if (held.forward() && !held.backward()) {
			return HOP;
		}
		Integer last = LAST_SIDE.get(player.getUUID());
		return last != null && last == SIDE_LEFT ? SIDE_RIGHT : SIDE_LEFT;
	}

	private static void slip(ServerLevel level, ServerPlayer player, int way, long now) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		if (way == DUCK) {
			Bash.pose(player, Bash.DUCK);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.3F);
			return;
		}
		if (way == HOP) {
			Bash.pose(player, Bash.HOP);
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x, HOP_UP, v.z);
			player.syncVelocity = true;
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.6F, 1.2F);
			return;
		}
		LAST_SIDE.put(player.getUUID(), way);
		// (the player's left, as the keys mean it)
		Vec3 left = new Vec3(facing.z, 0.0, -facing.x);
		Vec3 dir = way == SIDE_LEFT ? left : left.reverse();
		step(player, dir, SLIP_STEP, 0.0);
		// drawn as the dodge's low skid, that way, for everyone (EvadePose)
		player.setAttached(Dodge.ROLLING, new Dodge.Rolling(now, (float) dir.x, (float) dir.z, Dodge.DASH));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.6F, 1.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.5F, 0.9F);
		level.sendParticles(ParticleTypes.POOF, player.getX(), player.getY() + 0.1, player.getZ(), 3, 0.2, 0.02, 0.2, 0.02);
	}

	/** {@code player} is moved {@code push} blocks a tick along {@code dir} (on the ground), with {@code up} of lift. */
	private static void step(ServerPlayer player, Vec3 dir, double push, double up) {
		if (!player.onGround() || player.isPassenger()) {
			return;
		}
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(dir.x * push, up > 0.0 ? up : v.y, dir.z * push);
		player.syncVelocity = true;
	}

	// ---- blows on their way ------------------------------------------------------------------------------------------

	/** A blow on its way to {@code entity}: false (none of it lands) when a slip, a turn or a wait meets it. */
	private static boolean allow(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || amount <= 0.0F || USES.isEmpty()) {
			return true;
		}
		Use use = USES.get(player.getUUID());
		if (use == null || player.level().getGameTime() > use.until || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
			|| source.is(DamageTypeTags.IS_EXPLOSION)) {
			return true;
		}
		Entity direct = source.getDirectEntity();
		boolean projectile = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
		boolean melee = !projectile && direct instanceof LivingEntity && direct == attacker;
		if (!melee && !projectile) {
			return true;
		}
		switch (use.ability) {
			case SIDE_SLIP -> {
				int line = use.way == DUCK || use.way == HOP ? GuardStances.line(player, source) : GuardStances.MID;
				if (use.way == DUCK && line != GuardStances.HIGH || use.way == HOP && line != GuardStances.LOW) {
					return true;
				}
				slipped(player, use, attacker);
				return false;
			}
			case TURN_ASIDE -> {
				if (!melee || !metFront(player, source, FRONT) || red(attacker) || Guard.shot(source)) {
					return true;
				}
				turn(player, attacker, source);
				return false;
			}
			case WAIT_AND_ANSWER -> {
				if (!melee || !metFront(player, source, FRONT) || red(attacker) || Guard.shot(source)) {
					return true;
				}
				answer(player, attacker);
				return false;
			}
			default -> {
				return true;
			}
		}
	}

	/**
	 * A blow on its way to {@code victim}, from the front of the damage chain ({@link Stances#adjust}): what of it a brace
	 * lets through ({@link #TAKE_CUT}), or a shoulder jams ({@link #SHOULDER_JAM}). A blow that would break the posture
	 * breaks the brace instead, and lands whole. It only notes the blow ({@link #BRACED}); what it does comes once it has
	 * landed ({@link #after}), since this runs for a blow the hurt timer then turns away too.
	 */
	public static float taken(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0.0F || USES.isEmpty() || !(victim instanceof ServerPlayer player)) {
			return damage;
		}
		Use use = USES.get(player.getUUID());
		if (use == null || !braces(player, use, source)) {
			return damage;
		}
		LivingEntity attacker = (LivingEntity) source.getEntity();
		if (use.ability == Ability.TAKE_IT && !Poise.wouldAbsorb(player, attacker)) {
			return damage;
		}
		BRACED.put(player.getUUID(), player.level().getGameTime());
		boolean red = red(attacker);
		if (use.ability == Ability.TAKE_IT) {
			return damage * (1.0F - (red ? TAKE_RED_CUT : TAKE_CUT));
		}
		return red ? damage : damage * SHOULDER_JAM;
	}

	/** Whether the blow landing on {@code player} this tick was braced against or jammed: it doesn't flinch them ({@link Tempo}). */
	public static boolean unshaken(ServerPlayer player) {
		Long at = BRACED.get(player.getUUID());
		return at != null && at == player.level().getGameTime();
	}

	/** Whether a blow {@code source} meets {@code player}'s brace (Take it) or shoulder (Shoulder through): melee, from the front, in the window. */
	private static boolean braces(ServerPlayer player, Use use, DamageSource source) {
		return (use.ability == Ability.TAKE_IT || use.ability == Ability.SHOULDER_THROUGH) && player.level().getGameTime() <= use.until
			&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && source.getEntity() instanceof LivingEntity attacker && attacker != player
			&& source.getDirectEntity() == attacker && metFront(player, source, use.ability == Ability.TAKE_IT ? TAKE_ANGLE : FRONT);
	}

	/** A blow landed: a brace took it, or a shoulder jammed it. */
	private static void after(LivingEntity entity, DamageSource source, float base, float taken, boolean blocked) {
		if (USES.isEmpty() || !(entity instanceof ServerPlayer player) || !player.isAlive() || !unshaken(player)) {
			return;
		}
		Use use = USES.get(player.getUUID());
		if (use == null || !(source.getEntity() instanceof LivingEntity attacker)) {
			return;
		}
		ServerLevel level = player.level();
		if (use.ability == Ability.SHOULDER_THROUGH) {
			if (attacker.isAlive()) {
				broke(player, attacker, Bash.SWING);
			}
			return;
		}
		// Take it: the posture pays (FieryCombat fills it for every blow; once a blow)
		if (!Poise.handledNow(player, attacker)) {
			Poise.hit(player, attacker, false);
		}
		if (Poise.brokeNow(player)) {
			// the brace gave: it's over (Poise has them reel)
			end(player);
			return;
		}
		use.met = true;
		Tempo.riposteReady(player, TAKE_RIPOSTE);
		Vec3 at = player.getBoundingBox().getCenter();
		Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition() : attacker.getEyePosition();
		Vec3 toward = from.subtract(at).multiply(1.0, 0.0, 1.0);
		toward = toward.lengthSqr() > 1.0E-4 ? toward.normalize() : Vec3.directionFromRotation(0.0F, player.getYRot());
		MagicFx.ring(level, at.add(toward.scale(0.4)), toward, 0.6F, BRACE_COLOR, MagicFx.RING_TICKS);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, 0.6F);
		Shakes.send(player, 0.15F, from);
		MET.invoker().met(player, attacker, Ability.TAKE_IT);
	}

	// ---- what each does ---------------------------------------------------------------------------------------------

	/** A slip, a duck or a hop made a blow miss: its thrower is open to {@code player} (and a right read readies a riposte). */
	private static void slipped(ServerPlayer player, Use use, @Nullable LivingEntity attacker) {
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + (use.way == DUCK ? 1.6 : use.way == HOP ? 0.3 : 1.0), player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F, 1.6F);
		if (use.met) {
			return;
		}
		use.met = true;
		if (attacker != null) {
			Vulnerable.mark(attacker, SLIP_OPENING, player);
			IncomingBlows.met(player, attacker, IncomingBlows.PAST);
		}
		if (use.way == DUCK || use.way == HOP) {
			Tempo.riposteReady(player, READ_RIPOSTE);
		}
		MET.invoker().met(player, attacker, Ability.SIDE_SLIP);
	}

	/** Turn aside: {@code attacker}'s blow is parried and thrown across {@code player}'s front, the attacker turned away and open. */
	private static void turn(ServerPlayer player, LivingEntity attacker, DamageSource source) {
		end(player);
		Vec3 from = source.getSourcePosition();
		Guard.parried(player, attacker, from, false);
		if (!attacker.isAlive()) {
			MET.invoker().met(player, attacker, Ability.TURN_ASIDE);
			return;
		}
		Vec3 to = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		to = to.lengthSqr() > 1.0E-4 ? to.normalize() : Vec3.directionFromRotation(0.0F, player.getYRot());
		// across the front, the way the weapon arm turns it (the right hand sweeps to the left)
		boolean leftHanded = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
		Vec3 across = leftHanded ? new Vec3(-to.z, 0.0, to.x) : new Vec3(to.z, 0.0, -to.x);
		if (!Stances.immovable(attacker)) {
			attacker.push(across.x * TURN_THROW, 0.05, across.z * TURN_THROW);
			attacker.needsSync = true;
			if (attacker instanceof Mob mob) {
				float yaw = mob.getYRot() + (leftHanded ? -TURN_YAW : TURN_YAW);
				mob.setYRot(yaw);
				mob.setYHeadRot(yaw);
				mob.yBodyRot = yaw;
			}
		}
		Vulnerable.mark(attacker, TURN_OPENING, player);
		MET.invoker().met(player, attacker, Ability.TURN_ASIDE);
	}

	/** Wait and answer: the blow misses, and {@code attacker}, in reach, is answered at once. */
	private static void answer(ServerPlayer player, @Nullable LivingEntity attacker) {
		end(player);
		ServerLevel level = player.level();
		Feathers.refund(player, WAIT_REFUND);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.7F, 1.3F);
		if (attacker == null || !attacker.isAlive() || player.distanceTo(attacker) > ANSWER_REACH) {
			MET.invoker().met(player, attacker, Ability.WAIT_AND_ANSWER);
			return;
		}
		Bash.pose(player, Bash.ANSWER);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		float damage = Math.max(ANSWER_LEAST, (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * ANSWER_FACTOR;
		attacker.setInvulnerableTime(0);
		attacker.hurtServer(level, level.damageSources().playerAttack(player), damage);
		Vec3 at = attacker.getBoundingBox().getCenter();
		if (attacker.isAlive()) {
			Stagger.stagger(level, attacker, player, player.position(), ANSWER_STAGGER, 0);
			HitStop.hit(player, attacker, ANSWER_HOLD);
		}
		CritCue.cue(level, at, player);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.9F);
		MET.invoker().met(player, attacker, Ability.WAIT_AND_ANSWER);
	}

	/** Shoulder through: the first one in front winding up or swinging has it broken. True if one was. */
	private static boolean shoulder(ServerPlayer player) {
		for (LivingEntity target : Bash.inFront(player, SHOULDER_REACH, SHOULDER_ANGLE)) {
			int caught = Bash.attack(target);
			if (caught != Bash.NONE) {
				broke(player, target, caught);
				return true;
			}
		}
		return false;
	}

	/** {@code player} shouldered through {@code target}'s blow, {@code caught} that far into it: broken, posture hit, pushed back. */
	private static void broke(ServerPlayer player, LivingEntity target, int caught) {
		end(player);
		ServerLevel level = player.level();
		Bash.interrupt(player, target, caught, false);
		if (target.isAlive()) {
			Poise.hit(target, player, false, true);
			Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() > 1.0E-4 ? away.normalize() : Vec3.directionFromRotation(0.0F, player.getYRot());
			if (!Stances.immovable(target)) {
				target.push(away.x * SHOULDER_PUSH, 0.1, away.z * SHOULDER_PUSH);
				WallBang.knocked(target, player);
				target.needsSync = true;
			}
			HitStop.hit(player, target, Shove.HOLD + 1);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.7F);
		Shakes.send(player, 0.2F, target.getEyePosition());
		MET.invoker().met(player, target, Ability.SHOULDER_THROUGH);
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (USES.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Use> entry : new ArrayList<>(USES.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Use use = entry.getValue();
			if (player == null || !player.isAlive()) {
				USES.remove(entry.getKey());
				if (player != null) {
					modifiers(player, false);
				}
				continue;
			}
			long now = player.level().getGameTime();
			if (now > use.until) {
				end(player);
				if (!use.met) {
					whiff(player, use);
				}
			} else if (use.ability == Ability.SHOULDER_THROUGH) {
				shoulder(player);
			}
		}
	}

	/** A window that met nothing: a shoulder into nothing and an empty wait leave you open a moment. */
	private static void whiff(ServerPlayer player, Use use) {
		int ticks = use.ability == Ability.SHOULDER_THROUGH ? SHOULDER_WHIFF : use.ability == Ability.WAIT_AND_ANSWER ? WAIT_WHIFF : 0;
		if (ticks > 0) {
			Tempo.lockGuard(player, ticks, false);
			Tempo.lockDodge(player, ticks);
		}
	}

	/** {@code player}'s use under way is over (met, broken, or its window run out). */
	private static void end(ServerPlayer player) {
		if (USES.remove(player.getUUID()) != null) {
			modifiers(player, false);
		}
	}

	private static void forget(ServerPlayer player) {
		end(player);
		NEXT.remove(player.getUUID());
		LAST_SIDE.remove(player.getUUID());
		BRACED.remove(player.getUUID());
	}

	private static void modifiers(ServerPlayer player, boolean on) {
		if (!on) {
			modifier(player, Attributes.KNOCKBACK_RESISTANCE, ROOT_ID, 0.0, AttributeModifier.Operation.ADD_VALUE);
			modifier(player, Attributes.MOVEMENT_SPEED, STILL_ID, 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		}
	}

	private static void modifier(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0.0) {
			instance.removeModifier(id);
		} else {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		}
	}

	// ---- small helpers ------------------------------------------------------------------------------------------------

	/** Whether {@code attacker} is throwing a red blow (one only a tight parry, a block or a dodge meets). */
	private static boolean red(@Nullable LivingEntity attacker) {
		return attacker != null && attacker.entityTags().contains(Guard.UNPARRYABLE_TAG);
	}

	/** Whether {@code source} comes at {@code player} from inside {@code degrees} each side of where they face. */
	private static boolean metFront(ServerPlayer player, DamageSource source, double degrees) {
		Vec3 from = source.getSourcePosition();
		if (from == null) {
			return false;
		}
		Vec3 flat = from.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (flat.lengthSqr() < 1.0E-4) {
			return true;
		}
		return flat.normalize().dot(Vec3.directionFromRotation(0.0F, player.getYRot())) >= Math.cos(Math.toRadians(degrees));
	}
}
