package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.Attention;
import com.jaymoskingdoms.CastleCourts;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.GroundSeats;
import com.jaymoskingdoms.HiddenCourt;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.combat.Stakes;
import com.jaymoskingdoms.VampireAlarm;
import com.jaymoskingdoms.night.changelings.Takers;
import com.jaymoskingdoms.night.changelings.TakersCellar;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.night.werewolves.WerewolfPlayers;
import com.jaymoskingdoms.world.hunters.HunterKit;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.0) Vampires, stage 1 of the 0.10.0 drop ({@code docs/Vampires-Plan.md}): the Elder, and vampirism spreading
 * through the world's people. Our own; nothing of any vampire mod's is used.
 *
 * <p><b>The Elder.</b> One per world. From day {@link #ELDER_FIRST_DAY}, by day, an ordinary grown villager in a
 * settlement near a player quietly becomes him ({@link #arrive}). By day he's a villager like any other (his own name,
 * his job, his family). At nightfall he hunts the nearest person he can reach, whoever they are (villagers, guards, lords,
 * kings; never children), holds them and drinks until they're dead, rests a little, and goes after the next. Slain, he's
 * gone; another may come once {@link #ELDER_RETURN_DAYS} days have passed.
 *
 * <p><b>The bite.</b> Anyone bitten who lives (they broke free, the guards drove him off, the vampire let go) turns at
 * the next nightfall ({@link #BITTEN}). Killed outright, they stay dead. What they become is rolled as they turn:
 * {@link Kind#FEEDER feeders} hunt every night until they've fed, to the kill; {@link Kind#ABSTAINER abstainers} fight the
 * hunger and sleep the night through, until {@link #THIRST_NIGHTS} nights unfed break them and they bite someone once and
 * let go; {@link Kind#HUNTER hunters} hunt their own kind.
 *
 * <p><b>Being seen.</b> A vampire hunting or fighting at night shows itself ({@link #exposed}: red eyes, the blood as it
 * feeds) till dawn: guards go for it ({@link Folk}'s targets, {@link MobCombat#foe}), villagers run ({@link Frights}).
 * Whoever it attacks fights back. Fire burns a vampire twice over; by day they're weak, and pass for the living.
 *
 * <p>Kept on the person ({@link #VAMPIRE}, {@link #BITTEN}) and on the Overworld ({@link #ELDER}). Players aren't
 * turned yet (stage 3): a vampire's bite only weakens one. Operators: {@code /kingdom vampire elder|turn <kind>|cure|where}.
 */
public final class Vampires {
	// ---- tuning --------------------------------------------------------------------------------------------------------

	/** The Elder comes no sooner than this day of the world; slain, the next no sooner than this many days later. */
	static final long ELDER_FIRST_DAY = 6, ELDER_RETURN_DAYS = 30;
	/** How often (ticks) the world looks for its Elder, and how far round a player he may be found (not nearer than the second). */
	static final int ARRIVE_EVERY = 600;
	static final double ARRIVE_RANGE = 64.0, ARRIVE_UNSEEN = 20.0;
	/** Extra health: the Elder's, any other vampire's. */
	static final double ELDER_HEALTH = 20.0, VAMPIRE_HEALTH = 8.0;
	/** At night: how much faster they move (times), and how far they look for prey (blocks). */
	static final double NIGHT_SPEED = 0.35, PREY_RANGE = 24.0;
	/** A bite: how near (blocks), how often (ticks), how much it takes (the Elder, the others), how much of it heals the biter. */
	static final double BITE_REACH = 2.2;
	static final int BITE_EVERY = 20;
	static final float ELDER_BITE = 5.0F, BITE = 3.0F, HEAL_SHARE = 0.75F;
	/** The bitten are held (Slowness level, ticks), the Elder's grip tighter. */
	static final int HOLD = 3, ELDER_HOLD = 5, HOLD_TICKS = 40;
	/** A player bitten (they don't turn till stage 3): Weakness and Hunger this long. */
	static final int PLAYER_BITE_TICKS = 200;
	/** Claws, for whoever fights one: the Elder's, the others'. */
	static final float ELDER_CLAW = 6.0F, CLAW = 4.0F;
	/** The Elder rests this long after a kill before he hunts again (ticks). */
	static final int ELDER_REST = 2400;
	/** An abstainer holds out this many nights unfed. */
	static final int THIRST_NIGHTS = 3;
	/** Chances of each kind as someone turns: feeder, abstainer (the rest are hunters). */
	static final float FEEDER_CHANCE = 0.5F, ABSTAINER_CHANCE = 0.3F;
	/** A chase given up after this long without a bite (ticks), or when the prey's this far off. */
	static final int GIVE_UP_TICKS = 20 * 40;
	static final double LOSE_RANGE = 40.0;
	/** Someone who hurt it is fought for this long after (ticks), within this range; under this share of health it runs instead. */
	static final int GRUDGE_TICKS = 200;
	static final double GRUDGE_RANGE = 16.0;
	static final float FLEE_AT = 0.3F;
	/** At night: health back every second while not fighting. */
	static final float NIGHT_REGEN = 0.5F;
	/** Fire's damage to a vampire (times). */
	static final float FIRE_FACTOR = 2.0F;
	/** (0.7.640) A wooden skewer (Jaymo's Powers' Armory) driven into a vampire, as a stake: its blow times this, a dhampir's times the other. */
	static final float STAKE_FACTOR = 5.0F, STAKE_DHAMPIR_FACTOR = 2.0F;
	public static final String STAKE_ITEM = "jaymospowers:wooden_skewer";
	/** Andy (2026-12-24): "Throwing sticks should work like stakes ... with 70% effectiveness". Thrown, one is this much of a stake. */
	public static final String STICK_ITEM = "jaymospowers:throwing_stick";
	public static final float STICK_SHARE = 0.7F;
	/** Walk speeds (a villager's brain, a folk's navigation). */
	static final float VILLAGER_HUNT_SPEED = 0.9F;
	static final double FOLK_HUNT_SPEED = 1.2;
	/** A night, by the time of day: from this till {@link #NIGHT_TO}. */
	public static final long NIGHT_FROM = 12800L, NIGHT_TO = 23200L;
	private static final long DAY = 24000L;
	private static final int BLOOD = 0x8A0303, EYES = 0xFF1A1A;
	/** The Elder's bat form: prey further than this he flies to (and he looks this far for it), how fast he flies (blocks a tick), how high over the higher end, how long at most (ticks), how far he flees, how long before he can change again (ticks). */
	static final double BAT_MIN = 12.0, ELDER_PREY_RANGE = 48.0, BAT_SPEED = 0.7, BAT_CRUISE = 5.0, BAT_FLEE = 32.0;
	static final int BAT_MAX_TICKS = 20 * 20, BAT_COOLDOWN = 20 * 30;
	/** A blow to the bat: the Elder takes this many times it, and he's knocked out of the form. */
	static final float BAT_HURT_FACTOR = 2.0F;
	/** Whoever within this of the Elder (blocks) has him for a target loses him while he flies; looked over this often (ticks). */
	static final double BAT_SHAKE_OFF = 64.0;
	static final int BAT_SHAKE_EVERY = 10;
	static final String BAT_TAG = "jaymoskingdoms_elder_bat";
	/**
	 * Once its prey is down, what the vampire does: drains them to the death, kills them with one blow, or leaves them where
	 * they lie (chances; the rest leave). An abstainer always leaves after its one bite. Whatever it chose, it then flees.
	 */
	static final float DRAIN_CHANCE = 0.4F, KILL_CHANCE = 0.3F;
	/** The killing blow on the downed (Powers kills anyone downed at 6 or more). */
	static final float KILL_DAMAGE = 10.0F;
	/** Draining the downed stops after this long at most (ticks): it's had its fill and goes. */
	static final int DRAIN_MAX_TICKS = 20 * 6;
	/** Fleeing: for how long (ticks), how far it runs (blocks), how many spots it weighs for the darkest, its speed (times walking). */
	static final int FLEE_TICKS = 20 * 20;
	static final int FLEE_DISTANCE = 20, FLEE_TRIES = 6;
	static final float VILLAGER_FLEE_SPEED = 1.1F;
	static final double FOLK_FLEE_SPEED = 1.5;
	/** It won't take on, or stay near, this many armed people (guards, a weapon or a torch in hand) within this range (blocks). */
	static final int GROUP_ARMED = 2;
	static final double GROUP_RANGE = 10.0;
	/** A mob vampire's weaknesses: fire's damage (times; a vampire player's stays {@link #FIRE_FACTOR}), a blow from a torch in either hand (times, and the seconds it burns), a burning arrow (times), a silver weapon (times). */
	static final float MOB_FIRE_FACTOR = 4.0F, TORCH_FACTOR = 3.0F, FLAME_ARROW_FACTOR = 3.0F, SILVER_FACTOR = 4.0F;
	/** A vampire player's silver and torch weaknesses (a dhampir has none); their fire, burning arrows and stake stay as they were. */
	static final float PLAYER_SILVER_FACTOR = 2.0F, PLAYER_TORCH_FACTOR = 1.5F;
	static final int TORCH_BURN_SECONDS = 5;

	// ---- what's kept ---------------------------------------------------------------------------------------------------

	/** What a vampire is. */
	public enum Kind {
		ELDER, FEEDER, ABSTAINER, HUNTER,
		/** (stage 3) a player ({@link VampirePlayers}). */
		PLAYER,
		/** (0.7.66) a player half turned ({@link VampirePlayers#ateGold}): none of the weaknesses. */
		DHAMPIR;

		public String id() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		static @Nullable Kind parse(String id) {
			for (Kind k : values()) {
				if (k.id().equals(id)) {
					return k;
				}
			}
			return null;
		}
	}

	/** A vampire: its kind, the last night it fed (see {@link #nightIndex}), and the game time it last killed. */
	record Vampire(String kind, long fedNight, long fedAt) {
		static final Codec<Vampire> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Vampire::kind),
			Codec.LONG.fieldOf("fed_night").forGetter(Vampire::fedNight),
			Codec.LONG.fieldOf("fed_at").forGetter(Vampire::fedAt)).apply(i, Vampire::new));
		/** (0.7.24) A vampire player is sent to every client (blood vision for them, the looks for everyone); villagers never are. */
		static final StreamCodec<ByteBuf, Vampire> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Vampire::kind, ByteBufCodecs.VAR_LONG, Vampire::fedNight, ByteBufCodecs.VAR_LONG, Vampire::fedAt, Vampire::new);

		Kind type() {
			Kind k = Kind.parse(this.kind);
			return k == null ? Kind.FEEDER : k;
		}
	}

	/** The world's Elder: who he is ("" for none yet or none now), and the day the last one was slain (-1 if never). */
	record Elder(String uuid, long slainDay) {
		static final Codec<Elder> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("uuid").forGetter(Elder::uuid),
			Codec.LONG.fieldOf("slain_day").forGetter(Elder::slainDay)).apply(i, Elder::new));
	}

	public static final AttachmentType<Vampire> VAMPIRE = AttachmentRegistry.create(JaymosKingdoms.id("vampire"),
		builder -> builder.persistent(Vampire.CODEC).copyOnDeath().syncWith(Vampire.STREAM_CODEC.cast(), (target, viewer) -> target instanceof Player));
	/** On the bitten who aren't turned yet: the Overworld clock when they were bitten. */
	public static final AttachmentType<Long> BITTEN = AttachmentRegistry.create(JaymosKingdoms.id("vampire_bitten"),
		builder -> builder.persistent(Codec.LONG));
	public static final AttachmentType<Elder> ELDER = AttachmentRegistry.create(JaymosKingdoms.id("elder_vampire"),
		builder -> builder.persistent(Elder.CODEC));

	private static final net.minecraft.resources.Identifier HEALTH = JaymosKingdoms.id("vampire_health");
	private static final net.minecraft.resources.Identifier SPEED = JaymosKingdoms.id("vampire_night_speed");

	/** A chase under way. */
	private static final class Hunt {
		final UUID prey;
		final long since;
		long lastBite;
		boolean bit;
		/** What it does once the prey is down. */
		final Outcome outcome;
		/** When the prey went down under it (-1: not yet). */
		long downedAt = -1L;

		Hunt(UUID prey, long since, Outcome outcome) {
			this.prey = prey;
			this.since = since;
			this.lastBite = since;
			this.outcome = outcome;
		}
	}

	/** Once the prey is down: drain them dead, kill them, or leave them. */
	enum Outcome { DRAIN, KILL, LEAVE,
		/** A taker's ({@link Takers}): drag them down to its cellar. */
		DRAG }

	/** (Takers) {@code mob} stops what it was hunting and stands down: it was seen. */
	public static void standDown(PathfinderMob mob) {
		if (HUNTS.remove(mob.getUUID()) != null) {
			release(mob);
		}
		FLEES.remove(mob.getUUID());
		EXPOSED.remove(mob.getUUID());
		speed(mob, false);
	}

	/** A vampire running from the scene: from where, until when (game time). */
	private record Flee(Vec3 from, long until) {
	}

	/** Loaded vampires and bitten, by UUID; chases; who has shown itself (the night it did). */
	private static final Map<UUID, PathfinderMob> LOADED = new HashMap<>();
	private static final Map<UUID, Hunt> HUNTS = new HashMap<>();
	private static final Map<UUID, Long> EXPOSED = new HashMap<>();
	/** Vampires running from the scene; and the last one each fed on or left, never hunted again the same night. */
	private static final Map<UUID, Flee> FLEES = new HashMap<>();
	private static final Map<UUID, UUID> LAST_PREY = new HashMap<>();
	/** Elders in flight (by their UUID), and when each may change again (game time). */
	private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();
	private static final Map<UUID, Long> BAT_READY = new HashMap<>();

	/** The Elder flying as a bat: the bat, and where he's going (his prey, or a place to hide). */
	private static final class Flight {
		final PathfinderMob elder;
		final Bat bat;
		final @Nullable LivingEntity prey;
		Vec3 to;
		double cruise;
		int ticks;

		Flight(PathfinderMob elder, Bat bat, @Nullable LivingEntity prey, Vec3 to) {
			this.elder = elder;
			this.bat = bat;
			this.prey = prey;
			this.to = to;
			this.cruise = Math.max(elder.getY(), to.y) + BAT_CRUISE;
		}
	}

	private Vampires() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(BAT_TAG) && FLIGHTS.values().stream().noneMatch(f -> f.bat == entity)) {
				// (a bat left over from a flight cut short by a restart)
				entity.discard();
				return;
			}
			if (entity instanceof PathfinderMob mob && (mob.hasAttached(VAMPIRE) || mob.hasAttached(BITTEN))) {
				LOADED.put(mob.getUUID(), mob);
				if (!FLIGHTS.containsKey(mob.getUUID()) && mob.isNoGravity()) {
					human(mob);
				}
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Vampires::allowDamage);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> new ArrayList<>(FLIGHTS.values()).forEach(f -> land(f, false)));
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> LOADED.remove(entity.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(Vampires::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(Vampires::died);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (taken > 0.0F && source.is(DamageTypeTags.IS_FIRE) && isVampire(entity) && kind(entity) != Kind.DHAMPIR && entity.isAlive()) {
				// (a mob vampire burns far worse; a vampire player as before)
				float factor = entity instanceof Player ? FIRE_FACTOR : MOB_FIRE_FACTOR;
				entity.setHealth(Math.max(0.5F, entity.getHealth() - taken * (factor - 1.0F)));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			HUNTS.clear();
			FLEES.clear();
			LAST_PREY.clear();
			FLIGHTS.clear();
			BAT_READY.clear();
			EXPOSED.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("vampire").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("elder").executes(c -> makeElder(c.getSource())))
				.then(Commands.literal("turn").then(Commands.argument("kind", StringArgumentType.word())
					.suggests((c, b) -> {
						for (Kind k : Kind.values()) {
							if (k != Kind.ELDER && k != Kind.PLAYER && k != Kind.DHAMPIR) {
								b.suggest(k.id());
							}
						}
						return b.buildFuture();
					})
					.executes(c -> turnNearest(c.getSource(), StringArgumentType.getString(c, "kind")))))
				.then(Commands.literal("cure").executes(c -> cureNearest(c.getSource())))
				.then(Commands.literal("where").executes(c -> where(c.getSource()))))));
	}

	// ---- who's what ----------------------------------------------------------------------------------------------------

	/**
	 * (0.7.640) A wooden skewer stabbed into a vampire (mob or player) bites like a stake: its blow lands {@link #STAKE_FACTOR}
	 * times over (a dhampir, half-blooded, {@link #STAKE_DHAMPIR_FACTOR}), with a splash of dark blood. Only the blow of the
	 * hand that holds it, so a held skewer never adds to fire or a spell. A throwing stick thrown into one does the same at
	 * {@link #STICK_SHARE} of it. For {@code LivingEntityHurtMixin}.
	 */
	public static float staked(LivingEntity self, DamageSource source, float amount) {
		boolean stick = amount > 0.0F && !Stakes.thrownStick(source).isEmpty();
		if (amount <= 0.0F || !stick && (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker)) {
			return amount;
		}
		Kind kind = kind(self);
		if (kind == null || !stick && !STAKE_ITEM.equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(((LivingEntity)source.getEntity()).getMainHandItem().getItem()).toString())) {
			return amount;
		}
		if (self.level() instanceof ServerLevel asleep && com.jaymoskingdoms.creatures.OldRules.stakeAsleep(asleep, self)) {
			return 0.0F;
		}
		HiddenCourt.burned(self, source.getEntity() instanceof LivingEntity by ? by : null);
		if (self.level() instanceof ServerLevel level) {
			level.sendParticles(Fx.wisp(0x5A0A0A, 1.2F), self.getX(), self.getY(0.65), self.getZ(), 14, 0.2, 0.2, 0.2, 0.0);
			level.sendParticles(ParticleTypes.SMOKE, self.getX(), self.getY(0.65), self.getZ(), 6, 0.15, 0.15, 0.15, 0.01);
			level.playSound(null, self.getX(), self.getY(), self.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.6F);
		}
		return amount * (kind == Kind.DHAMPIR ? STAKE_DHAMPIR_FACTOR : STAKE_FACTOR) * (stick ? STICK_SHARE : 1.0F);
	}

	/**
	 * A mob vampire's weaknesses, on top of the stake: a blow from someone with a torch in either hand lands
	 * {@link #TORCH_FACTOR} times over and sets it burning; a burning arrow {@link #FLAME_ARROW_FACTOR} times; a silver
	 * weapon (the silver sword, anything silver but the realms' coins) {@link #SILVER_FACTOR} times. Burning itself is
	 * {@link #MOB_FIRE_FACTOR}. A vampire player (not a dhampir) takes the torch and silver too, but milder ({@link #PLAYER_TORCH_FACTOR},
	 * {@link #PLAYER_SILVER_FACTOR}) and is not set alight; their fire and arrows are left as they are. For {@code LivingEntityHurtMixin}.
	 */
	public static float weakness(LivingEntity self, DamageSource source, float amount) {
		boolean player = self instanceof Player;
		if (amount <= 0.0F || !isVampire(self) || player && kind(self) == Kind.DHAMPIR || !(self.level() instanceof ServerLevel level)) {
			return amount;
		}
		// (a Night Bleeder's own: a wooden blade)
		amount = NpcVampires.wood(self, source, amount);
		Entity direct = source.getDirectEntity();
		if (!player && direct instanceof net.minecraft.world.entity.projectile.Projectile arrow && arrow.isOnFire()) {
			return amount * FLAME_ARROW_FACTOR;
		}
		if (!(source.getEntity() instanceof LivingEntity attacker) || direct != attacker) {
			return amount;
		}
		float factor = 1.0F;
		if (torch(attacker.getMainHandItem()) || torch(attacker.getOffhandItem())) {
			factor *= player ? PLAYER_TORCH_FACTOR : TORCH_FACTOR;
			if (!player) {
				self.igniteForSeconds(TORCH_BURN_SECONDS);
			}
			level.sendParticles(ParticleTypes.FLAME, self.getX(), self.getY(0.6), self.getZ(), 10, 0.2, 0.3, 0.2, 0.02);
		}
		if (torch(attacker.getMainHandItem()) || torch(attacker.getOffhandItem()) || silver(attacker.getMainHandItem())) {
			HiddenCourt.burned(self, attacker);
		}
		if (silver(attacker.getMainHandItem())) {
			factor *= player ? PLAYER_SILVER_FACTOR : SILVER_FACTOR;
			level.sendParticles(ParticleTypes.SMOKE, self.getX(), self.getY(0.6), self.getZ(), 12, 0.2, 0.3, 0.2, 0.02);
			level.playSound(null, self.getX(), self.getY(), self.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.8F, 1.4F);
		}
		return amount * factor;
	}

	public static boolean torch(net.minecraft.world.item.ItemStack stack) {
		return stack.is(net.minecraft.world.item.Items.TORCH) || stack.is(net.minecraft.world.item.Items.SOUL_TORCH);
	}

	/** A silver weapon (silver as {@link Garlic#bane} has it, without the garlic; a weapon, not an ingot or a nugget). */
	public static boolean silver(net.minecraft.world.item.ItemStack stack) {
		return stack.has(net.minecraft.core.component.DataComponents.WEAPON) && !Garlic.garlic(stack) && Garlic.bane(stack);
	}

	public static boolean isVampire(Entity e) {
		return e.hasAttached(VAMPIRE);
	}

	public static @Nullable Kind kind(Entity e) {
		Vampire v = e.getAttached(VAMPIRE);
		return v == null ? null : v.type();
	}

	/** (0.7.332) How long (ticks) since the last bite the pallor starts to show, and the time without one at which it's full. */
	static final long PALLOR_FROM = 6000L, PALLOR_FULL = 48000L;

	/**
	 * (0.7.332) How ashen a vampire player's skin shows (0-1): barely when they fed within the day, fully when starving. Read
	 * from the synced {@link Vampire#fedAt()}, so it works on either side; 0 for anyone who isn't one.
	 */
	public static float pallor(Entity e) {
		Vampire v = e.getAttached(VAMPIRE);
		if (v == null) {
			return 0.0F;
		}
		long since = Math.max(0L, e.level().getGameTime() - v.fedAt());
		return net.minecraft.util.Mth.clamp((since - PALLOR_FROM) / (float)(PALLOR_FULL - PALLOR_FROM), 0.0F, 1.0F);
	}

	/** Whom {@code e} is hunting just now (a world vampire's chase, {@link Hunt}), or null. */
	public static @Nullable UUID prey(Entity e) {
		Hunt h = HUNTS.get(e.getUUID());
		return h == null ? null : h.prey;
	}

	/** A vampire that has shown itself tonight: guards go for it, villagers run. */
	public static boolean exposed(Entity e) {
		Long night = EXPOSED.get(e.getUUID());
		// (0.7.332) or named to the realm by a priest ({@link Accusations})
		return night != null && e.isAlive() && isVampire(e) && night == nightIndex(e.level().getOverworldClockTime()) && about(e.level().getServer(), e.level().getOverworldClockTime())
			|| isVampire(e) && Accusations.exposed(e);
	}

	/** One of the world's people a vampire may feed on: a grown villager (MCA's too), or a realm's folk; not another vampire. */
	public static boolean person(LivingEntity e) {
		return e.isAlive() && !e.isBaby() && !isVampire(e) && (e instanceof Villager || e instanceof Folk) && !Lycans.changed(e);
	}

	/**
	 * (0.7.615, Andy: "how do i feed in the nether?" ... "yes as long as there arent zombies") The Nether's living folk a
	 * vampire can drink from: grown piglins, piglin brutes and Hornkin, never a zombified one (zombified piglins are their
	 * own kind, never a {@code Piglin}). Their blood feeds like anyone's, but a bitten one never turns.
	 */
	static boolean netherPrey(LivingEntity e) {
		if (!e.isAlive() || e.isBaby()) {
			return false;
		}
		if (e instanceof net.minecraft.world.entity.monster.piglin.Piglin || e instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute) {
			return true;
		}
		return e instanceof com.jaymoskingdoms.nether.Hornkin hornkin && !hornkin.zombified();
	}

	/** (stage 3) A player a vampire would drink from: in survival, not one of them, not a beast. */
	public static boolean mortal(LivingEntity e) {
		return e instanceof ServerPlayer p && p.isAlive() && !p.isCreative() && !p.isSpectator() && !isVampire(p) && !WerewolfPlayers.beast(p);
	}

	public static boolean night(long clock) {
		long t = Math.floorMod(clock, DAY);
		return t >= NIGHT_FROM && t < NIGHT_TO;
	}

	/** Whether they go about at {@code clock}: by night, and at any hour with no sun in the sky ({@link ShutSky}). */
	public static boolean about(@Nullable MinecraftServer server, long clock) {
		return night(clock) || ShutSky.shut(server);
	}

	/** Every one of them there is in the world now. */
	static List<PathfinderMob> abroad() {
		return new ArrayList<>(LOADED.values());
	}

	/** The night {@code clock} belongs to: a morning counts with the night before it. */
	public static long nightIndex(long clock) {
		return Math.floorDiv(clock - NIGHT_FROM, DAY);
	}

	// ---- every tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		long clock = overworld.getOverworldClockTime();
		long now = overworld.getGameTime();
		boolean night = night(clock), about = night || ShutSky.shut(server);
		if (now % ARRIVE_EVERY == 0 && !night) {
			arrive(overworld, clock);
		}
		if (!FLIGHTS.isEmpty()) {
			for (Flight f : new ArrayList<>(FLIGHTS.values())) {
				fly(f, night);
			}
		}
		if (LOADED.isEmpty()) {
			return;
		}
		for (Iterator<PathfinderMob> it = new ArrayList<>(LOADED.values()).iterator(); it.hasNext(); ) {
			PathfinderMob mob = it.next();
			if (!mob.isAlive() || mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
				LOADED.remove(mob.getUUID());
				continue;
			}
			if ((now + mob.getId()) % 5 != 0 || FLIGHTS.containsKey(mob.getUUID())) {
				continue;
			}
			Long bitten = mob.getAttached(BITTEN);
			if (bitten != null && night && nightIndex(clock) > nightIndex(bitten)) {
				turn(level, mob, roll(level.getRandom()));
			}
			Vampire v = mob.getAttached(VAMPIRE);
			if (v == null) {
				continue;
			}
			if (ShutSky.sworn(mob)) {
				continue;
			}
			if (!night && about && ShutSky.burnt(level, mob)) {
				dayStep(mob);
			} else if (about) {
				nightStep(level, mob, v, clock, now);
			} else {
				dayStep(mob);
			}
		}
	}

	private static Kind roll(RandomSource random) {
		float r = random.nextFloat();
		return r < FEEDER_CHANCE ? Kind.FEEDER : r < FEEDER_CHANCE + ABSTAINER_CHANCE ? Kind.ABSTAINER : Kind.HUNTER;
	}

	/** By day: just one of the living, if a weak one. */
	private static void dayStep(PathfinderMob mob) {
		if (HUNTS.remove(mob.getUUID()) != null | FLEES.remove(mob.getUUID()) != null) {
			release(mob);
		}
		LAST_PREY.remove(mob.getUUID());
		speed(mob, false);
		if (mob.tickCount % 100 < 5) {
			mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 140, 0, true, false, false));
		}
	}

	private static void nightStep(ServerLevel level, PathfinderMob mob, Vampire v, long clock, long now) {
		Kind kind = v.type();
		long nightNo = nightIndex(clock);
		if (CastleCourts.home(mob)) {
			courtStep(level, mob, v, nightNo, now);
			return;
		}
		// running from the scene: it keeps running till it's well away, and hunts nobody meanwhile
		Flee fleeing = FLEES.get(mob.getUUID());
		if (fleeing != null) {
			if (now < fleeing.until() && mob.position().distanceTo(fleeing.from()) < FLEE_DISTANCE * 1.5) {
				speed(mob, true);
				eyes(level, mob);
				if (mob.getNavigation().isDone() || mob.tickCount % 40 < 5) {
					runFrom(level, mob, fleeing.from());
				}
				return;
			}
			FLEES.remove(mob.getUUID());
			release(mob);
		}
		// someone hurt it
		LivingEntity foe = mob.getLastHurtByMob();
		if (foe != null && (!foe.isAlive() || mob.tickCount - mob.getLastHurtByMobTimestamp() > GRUDGE_TICKS || foe.distanceTo(mob) > GRUDGE_RANGE
			|| foe instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()))) {
			foe = null;
		}
		Hunt hunt = HUNTS.get(mob.getUUID());
		LivingEntity prey = hunt == null ? null : level.getEntity(hunt.prey) instanceof LivingEntity l ? l : null;
		// (Andy: "they are not equipped for fights with large parties"): hit by anyone but a lone prey, badly hurt, or with
		// several armed people about, it runs at once; a lone victim who fights back is fair game
		if (foe != null && (foe != prey || mob.getHealth() < mob.getMaxHealth() * FLEE_AT) || prey != null && armedNear(level, mob, mob) >= GROUP_ARMED) {
			flee(level, mob, foe != null ? foe : prey, nightNo, now);
			return;
		}
		if (prey != null && hunt.downedAt >= 0L && !Downed.isDowned(prey)) {
			// (Andy: Morven "kept feeding on the person who was downed, and instantly downing them again") they were got up
			// (tended, or rose): it never goes back for them; it's had what it came for, and goes
			fed(mob, v, nightNo, now);
			flee(level, mob, prey, nightNo, now);
			return;
		}
		if (prey != null && (!prey.isAlive() || prey.distanceTo(mob) > LOSE_RANGE || now - hunt.lastBite > GIVE_UP_TICKS)) {
			HUNTS.remove(mob.getUUID());
			release(mob);
			hunt = null;
			prey = null;
		}
		if (prey == null && kind == Kind.ELDER && NightbornBlood.court(level, mob, now)) {
			// (0.7.88) one of the Nightborn near: he'd sooner have them as kin
			speed(mob, false);
			return;
		}
		if (prey == null && hungry(level, v, kind, nightNo, now)) {
			prey = mob.hasAttached(Takers.TAKER) ? Takers.sleptOn(mob, nightNo) ? null : Takers.vampirePrey(level, mob) : findPrey(level, mob, kind);
			if (prey != null) {
				hunt = new Hunt(prey.getUUID(), now, TakersCellar.hasRoom(mob) ? Outcome.DRAG : outcome(level.getRandom(), kind));
				HUNTS.put(mob.getUUID(), hunt);
			}
		}
		if (prey == null || hunt == null) {
			speed(mob, false);
			if (mob.tickCount % 20 < 5 && mob.getHealth() < mob.getMaxHealth() && mob.getLastHurtByMob() == null) {
				mob.heal(NIGHT_REGEN);
			}
			return;
		}
		// on the hunt: it shows itself (a taker, creeping up on its prey, shows nothing till it's near, and gives up when a guard sees)
		if (mob.isSleeping()) {
			mob.stopSleeping();
		}
		if (Takers.abort(level, mob, prey)) {
			HUNTS.remove(mob.getUUID());
			release(mob);
			speed(mob, false);
			return;
		}
		boolean hidden = Takers.stalking(mob, prey);
		if (!hidden) {
			expose(mob, nightNo);
			eyes(level, mob);
		}
		speed(mob, !hidden);
		// (Andy, 2026-12-01: NPC vampires "should" take the night's shapes) any of them flies to prey a way off, not the Elder alone
		if (!hidden && foe == null && mob.distanceTo(prey) > BAT_MIN && batReady(mob, now)) {
			takeOff(level, mob, prey, prey.position());
			return;
		}
		chase(mob, prey);
		if (!hidden) {
			// the stare on its prey, and on whoever fights it the gaze, the colony, a Bleeder's bats and leap (NpcVampires)
			NpcVampires.hunting(level, mob, prey, foe, now);
		}
		if (hunt.downedAt >= 0L && now - hunt.downedAt > DRAIN_MAX_TICKS) {
			// (drained all it could hold: it leaves what's left of them)
			fed(mob, v, nightNo, now);
			flee(level, mob, prey, nightNo, now);
			return;
		}
		if (mob.distanceTo(prey) <= BITE_REACH && now - hunt.lastBite >= BITE_EVERY && mob.hasLineOfSight(prey)) {
			hunt.lastBite = now;
			strike(level, mob, v, kind, prey, nightNo, now, foe == prey);
			if (mob.hasAttached(Takers.TAKER)) {
				Takers.stained(mob);
			}
			// whoever sees it feed cries out, runs or fights (VampireAlarm)
			VampireAlarm.seen(level, mob, prey);
			if (!prey.isAlive()) {
				// (fed to the kill: fed() was had in strike; it leaves the body)
				flee(level, mob, prey, nightNo, now);
				return;
			}
			if (kind == Kind.ABSTAINER && hunt.bit) {
				// (it let go after one bite: it's fed, ashamed, and it goes)
				fed(mob, v, nightNo, now);
				flee(level, mob, prey, nightNo, now);
				return;
			}
			if (hunt.bit && Downed.isDowned(prey) && (person(prey) || mortal(prey))) {
				afterDowned(level, mob, v, hunt, prey, nightNo, now);
			}
		}
	}

	/**
	 * One of a vampire court's own in its castle after dark ({@link CastleCourts}): it hunts the living in the walls who
	 * aren't the court's, up to {@link CastleCourts#HUNTERS} to each, and doesn't run from them however many or well armed;
	 * whoever has fallen to it is left be for the night.
	 */
	private static void courtStep(ServerLevel level, PathfinderMob mob, Vampire v, long nightNo, long now) {
		FLEES.remove(mob.getUUID());
		Hunt hunt = HUNTS.get(mob.getUUID());
		LivingEntity prey = hunt != null && level.getEntity(hunt.prey) instanceof LivingEntity l ? l : null;
		if (hunt != null && prey != null && hunt.bit && Downed.isDowned(prey)) {
			CastleCourts.had(prey, nightNo);
			fed(mob, v, nightNo, now);
			return;
		}
		if (hunt != null && (prey == null || !CastleCourts.still(level, mob, prey))) {
			HUNTS.remove(mob.getUUID());
			release(mob);
			hunt = null;
		}
		if (hunt == null) {
			prey = Downed.isDowned(mob) ? null : CastleCourts.quarry(level, mob, PREY_RANGE, nightNo);
			UUID id = prey == null ? null : prey.getUUID();
			if (id != null && HUNTS.values().stream().filter(h -> h.prey.equals(id)).count() < CastleCourts.HUNTERS) {
				hunt = new Hunt(id, now, Outcome.LEAVE);
				HUNTS.put(mob.getUUID(), hunt);
			}
		}
		if (hunt == null || prey == null) {
			speed(mob, false);
			if (mob.tickCount % 20 < 5 && mob.getHealth() < mob.getMaxHealth() && mob.getLastHurtByMob() == null) {
				mob.heal(NIGHT_REGEN);
			}
			return;
		}
		if (mob.isSleeping()) {
			mob.stopSleeping();
		}
		GroundSeats.standUp(mob);
		expose(mob, nightNo);
		eyes(level, mob);
		speed(mob, true);
		chase(mob, prey);
		NpcVampires.hunting(level, mob, prey, mob.getLastHurtByMob() == prey ? prey : null, now);
		if (mob.distanceTo(prey) <= BITE_REACH && now - hunt.lastBite >= BITE_EVERY && mob.hasLineOfSight(prey)) {
			hunt.lastBite = now;
			strike(level, mob, v, v.type(), prey, nightNo, now, false);
		}
	}

	/** What it does once a hunt starts and its prey falls: an abstainer only ever leaves them. */
	private static Outcome outcome(RandomSource random, Kind kind) {
		if (kind == Kind.ABSTAINER || kind == Kind.HUNTER) {
			return Outcome.LEAVE;
		}
		float r = random.nextFloat();
		return r < DRAIN_CHANCE ? Outcome.DRAIN : r < DRAIN_CHANCE + KILL_CHANCE ? Outcome.KILL : Outcome.LEAVE;
	}

	/**
	 * Its prey lies downed: one feeding, then it's done with them. It drains them (biting on, up to
	 * {@link #DRAIN_MAX_TICKS}, till they die), kills them with one blow, or leaves them; and then it flees. Never feeds on
	 * them again, nor downs them again once they're up (nightStep).
	 */
	private static void afterDowned(ServerLevel level, PathfinderMob mob, Vampire v, Hunt hunt, LivingEntity prey, long nightNo, long now) {
		if (hunt.downedAt < 0L) {
			hunt.downedAt = now;
		}
		switch (hunt.outcome) {
			case DRAIN -> {
				// (bites on, next steps, till they're dead or it's full)
			}
			case KILL -> {
				prey.hurtServer(level, level.damageSources().mobAttack(mob), KILL_DAMAGE);
				fed(mob, v, nightNo, now);
				flee(level, mob, prey, nightNo, now);
			}
			case LEAVE -> {
				fed(mob, v, nightNo, now);
				flee(level, mob, prey, nightNo, now);
			}
			case DRAG -> {
				// (a taker takes them down to its cellar, and goes home unseen)
				if (TakersCellar.drag(level, mob, prey)) {
					fed(mob, v, nightNo, now);
					HUNTS.remove(mob.getUUID());
					release(mob);
				} else {
					fed(mob, v, nightNo, now);
					flee(level, mob, prey, nightNo, now);
				}
			}
		}
	}

	/** Armed people within {@link #GROUP_RANGE} of {@code center} (not downed, not its own kind; {@code center} counts too, the vampire never): guards, anyone with a weapon or a torch in hand. */
	static int armedNear(ServerLevel level, LivingEntity center, PathfinderMob vampire) {
		return level.getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(GROUP_RANGE),
			e -> e != vampire && e.isAlive() && !isVampire(e) && !Downed.isDowned(e) && !(e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()))
				&& (e instanceof Player || e instanceof Villager || e instanceof Folk) && armed(e)).size();
	}

	static boolean armed(LivingEntity e) {
		net.minecraft.world.item.ItemStack main = e.getMainHandItem();
		return Downed.isGuard(e) || e instanceof Folk folk && folk.combatant() || VampireAlarm.defending(e)
			|| main.has(net.minecraft.core.component.DataComponents.WEAPON) || torch(main) || torch(e.getOffhandItem());
	}

	private static boolean hungry(ServerLevel level, Vampire v, Kind kind, long nightNo, long now) {
		return switch (kind) {
			case ELDER -> now - v.fedAt() >= NewMoon.elderRest(level.getServer()) || now < v.fedAt();
			case FEEDER, HUNTER -> v.fedNight() < nightNo;
			case ABSTAINER -> nightNo - v.fedNight() >= THIRST_NIGHTS;
			case PLAYER, DHAMPIR -> false;
		};
	}

	/** The nearest one it'd go for: anyone (a hunter: a vampire that's shown itself). */
	private static @Nullable LivingEntity findPrey(ServerLevel level, PathfinderMob mob, Kind kind) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(kind == Kind.ELDER ? ELDER_PREY_RANGE : PREY_RANGE),
			e -> e != mob && !e.getUUID().equals(LAST_PREY.get(mob.getUUID())) && !Downed.isDowned(e)
				&& (kind == Kind.HUNTER ? e.isAlive() && exposed(e) : person(e) || mortal(e) && !(kind == Kind.ELDER && NightbornBlood.kin(e)))
				&& !Fledglings.spares(mob, e) && !CastleCourts.spares(mob, e)
				// (a lone victim: nobody it would go for with several armed about them)
				&& armedNear(level, e, mob) < GROUP_ARMED)) {
			double d = e.distanceToSqr(mob);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** A bite (or, at a vampire or a player who fights it, claws). */
	private static void strike(ServerLevel level, PathfinderMob mob, Vampire v, Kind kind, LivingEntity prey, long nightNo, long now, boolean fighting) {
		boolean elder = kind == Kind.ELDER;
		DamageSource source = level.damageSources().mobAttack(mob);
		mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		mob.getLookControl().setLookAt(prey, 30.0F, 30.0F);
		if (isVampire(prey) || fighting && !person(prey) && !mortal(prey)) {
			// claws
			prey.hurtServer(level, source, elder ? ELDER_CLAW : CLAW);
			level.playSound(null, prey.blockPosition(), SoundEvents.VEX_HURT, SoundSource.HOSTILE, 0.8F, 0.6F);
			if (prey instanceof ServerPlayer player) {
				player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, PLAYER_BITE_TICKS, 0));
			}
			if (!prey.isAlive()) {
				fed(mob, v, nightNo, now);
			}
			return;
		}
		if (HunterKit.slips(level, mob, prey)) {
			// a wreath or a hunter's coat: the bite slips off and it breaks away
			flee(level, mob, prey, nightNo, now);
			return;
		}
		if (prey.isSleeping()) {
			prey.stopSleeping();
		}
		float bite = NightbornBlood.bite(prey, elder ? ELDER_BITE : BITE);
		if (bite <= 0.0F) {
			// (0.7.88) Old Blood: a Nightborn's blood won't let it take them; it's had its fill
			fed(mob, v, nightNo, now);
			return;
		}
		prey.hurtServer(level, source, bite);
		if (HunterKit.sour(prey)) {
			// sour blood (the garlic draught): it retches, lets go and gets nothing from the bite
			HunterKit.retch(level, mob);
			flee(level, mob, prey, nightNo, now);
			return;
		}
		prey.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOLD_TICKS, elder ? ELDER_HOLD : HOLD, false, false, false));
		mob.heal(bite * HEAL_SHARE);
		// a Night Bleeder's bite carries the plague
		NpcVampires.bit(level, mob, prey);
		HUNTS.computeIfPresent(mob.getUUID(), (id, h) -> {
			h.bit = true;
			return h;
		});
		level.sendParticles(PowersCompat.blood(BLOOD, 1.0F), prey.getX(), prey.getEyeY() - 0.25, prey.getZ(), 8, 0.15, 0.15, 0.15, 0.0);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, prey.getX(), prey.getEyeY() - 0.2, prey.getZ(), 2, 0.1, 0.1, 0.1, 0.1);
		level.playSound(null, mob.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.HOSTILE, 0.9F, 0.55F);
		if (!prey.isAlive()) {
			fed(mob, v, nightNo, now);
			return;
		}
		if (prey instanceof ServerPlayer player) {
			// (a player bitten turns at the next nightfall, VampirePlayers)
			player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, PLAYER_BITE_TICKS, 0));
			player.addEffect(new MobEffectInstance(MobEffects.HUNGER, PLAYER_BITE_TICKS, 1));
			VampirePlayers.bitten(player);
			// (Andy, 2026-12-02: "this vampire turned me, then seemed to forget about it?") it's their sire now
			Sires.bit(mob, player);
			return;
		}
		// (the wolf's curse in the blood: it won't take)
		if (!prey.hasAttached(BITTEN) && !Lycans.cursed(prey) && prey instanceof PathfinderMob p) {
			bite(p, level.getOverworldClockTime());
		}
	}

	/** {@code p} was bitten (at {@code clock}): they turn at the next nightfall. */
	static void bite(PathfinderMob p, long clock) {
		p.setAttached(BITTEN, clock);
		LOADED.put(p.getUUID(), p);
	}

	private static void fed(PathfinderMob mob, Vampire v, long nightNo, long now) {
		mob.setAttached(VAMPIRE, new Vampire(v.kind(), nightNo, now));
		Fledglings.fed(mob);
		Hunt had = HUNTS.remove(mob.getUUID());
		if (had != null) {
			LAST_PREY.put(mob.getUUID(), had.prey);
		}
		release(mob);
	}

	/** {@code mob} goes after {@code prey} now, as if it had picked it (a fledgling turned on its sire). */
	static void huntNow(ServerLevel level, PathfinderMob mob, LivingEntity prey) {
		Hunt had = HUNTS.get(mob.getUUID());
		if (had == null || !had.prey.equals(prey.getUUID())) {
			HUNTS.put(mob.getUUID(), new Hunt(prey.getUUID(), level.getGameTime(), Outcome.LEAVE));
		}
	}

	/** (Nightfall) A vampire fed raw beef by hand: the hunger's quieted for tonight, as if it had fed. */
	public static boolean feedBeef(PathfinderMob mob) {
		Vampire v = mob.getAttached(VAMPIRE);
		if (v == null) {
			return false;
		}
		long clock = mob.level().getOverworldClockTime();
		fed(mob, v, nightIndex(clock), mob.level().getGameTime());
		return true;
	}

	/** (Nightfall) A half-turned player: none of a vampire's weaknesses. */
	public static boolean dhampir(Entity e) {
		return kind(e) == Kind.DHAMPIR;
	}

	/** (0.7.88) The Elder drank from someone who offered: he's fed, and rests. */
	static void fedElder(PathfinderMob elder, long clock, long now) {
		Vampire v = elder.getAttached(VAMPIRE);
		if (v != null) {
			fed(elder, v, nightIndex(clock), now);
		}
	}

	public static void expose(LivingEntity mob, long nightNo) {
		EXPOSED.put(mob.getUUID(), nightNo);
	}

	/** Red eyes in the dark. */
	private static void eyes(ServerLevel level, PathfinderMob mob) {
		Vec3 look = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		Vec3 side = new Vec3(-look.z, 0.0, look.x).scale(0.11);
		Vec3 at = mob.getEyePosition().add(look.scale(0.3));
		ParticleOptions eye = Fx.wisp(EYES, 0.45F);
		level.sendParticles(eye, at.x + side.x, at.y, at.z + side.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(eye, at.x - side.x, at.y, at.z - side.z, 1, 0.0, 0.0, 0.0, 0.0);
	}

	public static void chase(PathfinderMob mob, LivingEntity prey) {
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(prey, true), VILLAGER_HUNT_SPEED, 1);
		} else {
			mob.getNavigation().moveTo(prey, FOLK_HUNT_SPEED);
			if (mob instanceof Folk folk && folk.combatant()) {
				// (its own blows too, and it won't be put to bed)
				folk.setTarget(prey);
			}
		}
	}

	/**
	 * It breaks off and runs from the scene ({@code from}: whoever it runs from, or the one it fed on), shown for what it
	 * is, for {@link #FLEE_TICKS}: fast, toward the darkest place it can reach away from there (the Elder as a bat, when he
	 * can change). Whoever it was hunting it won't hunt again tonight.
	 */
	private static void flee(ServerLevel level, PathfinderMob mob, @Nullable LivingEntity from, long nightNo, long now) {
		expose(mob, nightNo);
		Hunt had = HUNTS.remove(mob.getUUID());
		if (had != null) {
			LAST_PREY.put(mob.getUUID(), had.prey);
		}
		release(mob);
		Vec3 at = from != null ? from.position() : mob.position();
		FLEES.put(mob.getUUID(), new Flee(at, now + FLEE_TICKS));
		eyes(level, mob);
		// hurt as it goes, it goes to mist (NpcVampires); else, any of them, a bat
		if (NpcVampires.mist(level, mob, now)) {
			speed(mob, true);
			runFrom(level, mob, at);
			return;
		}
		if (batReady(mob, now)) {
			Vec3 dir = mob.position().subtract(at).multiply(1.0, 0.0, 1.0);
			dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, mob.getYRot()) : dir.normalize();
			takeOff(level, mob, null, ground(level, dir.scale(BAT_FLEE).add(mob.position())));
			return;
		}
		speed(mob, true);
		runFrom(level, mob, at);
	}

	/** Off away from {@code from}, to the darkest of a few spots it can reach (straight away if it finds none). */
	private static void runFrom(ServerLevel level, PathfinderMob mob, Vec3 from) {
		Vec3 best = null;
		int bestLight = Integer.MAX_VALUE;
		for (int i = 0; i < FLEE_TRIES; i++) {
			Vec3 to = LandRandomPos.getPosAway(mob, FLEE_DISTANCE, 7, from);
			if (to == null) {
				continue;
			}
			int light = level.getMaxLocalRawBrightness(BlockPos.containing(to));
			if (light < bestLight) {
				bestLight = light;
				best = to;
			}
		}
		if (best == null) {
			Vec3 dir = mob.position().subtract(from).multiply(1.0, 0.0, 1.0);
			dir = dir.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, mob.getYRot()) : dir.normalize();
			best = dir.scale(FLEE_DISTANCE).add(mob.position());
		}
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPosTracker(BlockPos.containing(best)), VILLAGER_FLEE_SPEED, 1);
		} else {
			mob.getNavigation().moveTo(best.x, best.y, best.z, FOLK_FLEE_SPEED);
		}
	}

	/** It's running from the scene just now. */
	static boolean fleeing(Entity e) {
		return FLEES.containsKey(e.getUUID());
	}

	static void release(PathfinderMob mob) {
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		} else if (mob instanceof Folk folk) {
			folk.setTarget(null);
		}
		mob.getNavigation().stop();
	}

	private static void speed(PathfinderMob mob, boolean hunting) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (hunting) {
			if (speed.getModifier(SPEED) == null) {
				speed.addTransientModifier(new AttributeModifier(SPEED, NIGHT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else if (speed.getModifier(SPEED) != null) {
			speed.removeModifier(SPEED);
		}
	}

	// ---- the Elder's bat form ------------------------------------------------------------------------------------------

	private static boolean batReady(PathfinderMob mob, long now) {
		return now >= BAT_READY.getOrDefault(mob.getUUID(), 0L) && !mob.isPassenger() && !mob.isVehicle();
	}

	private static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos column = BlockPos.containing(at);
		return Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column));
	}

	/**
	 * A vampire searching for a missing child ({@link ChildSnatching}, Andy 2026-12-16: "those that can fly should take to the
	 * skies to serach"): at night, if its bat form is ready, it flies as a bat for {@code to}, over the roofs. True while it's in
	 * the air (taken off now or already flying), false if it can't (day, resting its wings, not an NPC vampire).
	 */
	public static boolean searchFlight(ServerLevel level, PathfinderMob mob, Vec3 to) {
		if (FLIGHTS.containsKey(mob.getUUID())) {
			return true;
		}
		Kind k = kind(mob);
		if (k == null || k == Kind.PLAYER || !night(level.getOverworldClockTime()) || !batReady(mob, level.getGameTime())) {
			return false;
		}
		takeOff(level, mob, null, to);
		return FLIGHTS.containsKey(mob.getUUID());
	}

	/** He bursts into a bat (in a puff of smoke) and flies for {@code to}, or after {@code prey}. */
	private static void takeOff(ServerLevel level, PathfinderMob elder, @Nullable LivingEntity prey, Vec3 to) {
		Bat bat = EntityTypes.BAT.create(level, EntitySpawnReason.TRIGGERED);
		if (bat == null) {
			return;
		}
		bat.snapTo(elder.getX(), elder.getEyeY() - 0.4, elder.getZ(), elder.getYRot(), 0.0F);
		bat.setNoAi(true);
		bat.setNoGravity(true);
		bat.setResting(false);
		bat.addTag(BAT_TAG);
		bat.setCustomName(elder.getName());
		bat.setCustomNameVisible(false);
		// (known before it's in the world, or the load hook takes it for a leftover)
		FLIGHTS.put(elder.getUUID(), new Flight(elder, bat, prey, to));
		level.addFreshEntity(bat);
		release(elder);
		shakeOff(level, elder);
		elder.setInvisible(true);
		elder.setNoGravity(true);
		elder.noPhysics = true;
		level.sendParticles(ParticleTypes.LARGE_SMOKE, elder.getX(), elder.getY(0.5), elder.getZ(), 24, 0.3, 0.6, 0.3, 0.03);
		level.playSound(null, elder.blockPosition(), SoundEvents.BAT_TAKEOFF, SoundSource.HOSTILE, 1.0F, 0.6F);
	}

	/** A tick of flight: up over the roofs, across, and down on his prey (or wherever he was going); at dawn he lands. */
	private static void fly(Flight f, boolean night) {
		PathfinderMob elder = f.elder;
		Bat bat = f.bat;
		if (!elder.isAlive() || elder.isRemoved() || !bat.isAlive() || bat.isRemoved() || !night || ++f.ticks > BAT_MAX_TICKS
			|| f.prey != null && !f.prey.isAlive()) {
			land(f, true);
			return;
		}
		if (f.prey != null) {
			f.to = f.prey.position();
		}
		Vec3 at = bat.position();
		Vec3 flat = new Vec3(f.to.x - at.x, 0.0, f.to.z - at.z);
		double across = flat.length();
		f.cruise = Math.max(f.cruise, f.to.y + BAT_CRUISE);
		// (over the roofs while far off, dropping as he nears)
		double wantY = across > 12.0 ? f.cruise : across > 4.0 ? f.to.y + 1.0 + (f.cruise - f.to.y - 1.0) * (across - 4.0) / 8.0 : f.to.y + 1.0;
		Vec3 target = across > 1.0 ? new Vec3(f.to.x, wantY, f.to.z) : f.to.add(0.0, 1.0, 0.0);
		Vec3 step = target.subtract(at);
		if (step.length() < 1.2 && across < 1.5) {
			land(f, true);
			return;
		}
		step = step.normalize().scale(BAT_SPEED);
		// (a little flutter)
		step = step.add(0.0, Math.sin(f.ticks * 0.9) * 0.08, 0.0);
		Vec3 next = at.add(step);
		bat.setDeltaMovement(step);
		bat.setPos(next.x, next.y, next.z);
		bat.setYRot((float)(Math.toDegrees(Math.atan2(-step.x, step.z))));
		bat.setYHeadRot(bat.getYRot());
		elder.setPos(next.x, next.y - 0.5, next.z);
		elder.setDeltaMovement(Vec3.ZERO);
		elder.fallDistance = 0.0;
		if (f.ticks % 4 == 0 && bat.level() instanceof ServerLevel level) {
			level.sendParticles(Fx.wisp(EYES, 0.4F), next.x, next.y + 0.2, next.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
		if (f.ticks % BAT_SHAKE_EVERY == 0 && elder.level() instanceof ServerLevel level) {
			shakeOff(level, elder);
		}
	}

	/**
	 * Andy (2026-11-22, a clip of guards at a tower): guards kept after an Elder who had fled as a bat, his body invisible
	 * and unhurtable in the air beside it: crawling after a place they had no path to, swinging and shooting at nothing.
	 * Whoever has him for a target lets go (the bat itself can still be struck); once he lands they find him again.
	 */
	private static void shakeOff(ServerLevel level, PathfinderMob elder) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, elder.getBoundingBox().inflate(BAT_SHAKE_OFF), m -> m != elder)) {
			Downed.letGo(m, elder);
		}
	}

	/** He takes his own shape again where the bat is (on the ground under it, if it's flying free). */
	private static void land(Flight f, boolean cooldown) {
		FLIGHTS.remove(f.elder.getUUID());
		PathfinderMob elder = f.elder;
		Vec3 at = f.bat.isRemoved() ? elder.position() : f.bat.position();
		f.bat.discard();
		if (!elder.isRemoved() && elder.level() instanceof ServerLevel level) {
			Vec3 feet = f.prey != null && f.prey.isAlive() && f.prey.distanceToSqr(at) < 9.0 ? f.prey.position() : ground(level, at);
			if (feet.y > at.y + 1.0) {
				// (under a roof: wherever the bat is)
				feet = at;
			}
			Vec3 down = feet;
			// (0.7.281) his own shape where the bat is, whoever spoke to him last
			Attention.carry(() -> elder.teleportTo(down.x, down.y, down.z));
			human(elder);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, feet.x, feet.y + 1.0, feet.z, 24, 0.3, 0.6, 0.3, 0.03);
			level.playSound(null, elder.blockPosition(), SoundEvents.BAT_TAKEOFF, SoundSource.HOSTILE, 1.0F, 0.5F);
			if (cooldown) {
				BAT_READY.put(elder.getUUID(), level.getGameTime() + BAT_COOLDOWN);
			}
		}
	}

	private static void human(PathfinderMob elder) {
		elder.setInvisible(false);
		elder.setNoGravity(false);
		elder.noPhysics = false;
		elder.fallDistance = 0.0;
	}

	/** In flight the Elder can't be hurt; a blow to his bat knocks him out of it, and he takes it twice over. */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (FLIGHTS.containsKey(entity.getUUID())) {
			return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
		}
		if (!entity.entityTags().contains(BAT_TAG)) {
			return true;
		}
		for (Flight f : new ArrayList<>(FLIGHTS.values())) {
			if (f.bat == entity) {
				if (source.getEntity() != null && entity.level() instanceof ServerLevel level) {
					land(f, true);
					f.elder.hurtServer(level, source, amount * BAT_HURT_FACTOR);
				}
				return false;
			}
		}
		return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	// ---- turning -------------------------------------------------------------------------------------------------------

	/** {@code mob} becomes a vampire of {@code kind} (never fed). */
	public static void turn(ServerLevel level, PathfinderMob mob, Kind kind) {
		// (Hunter's Road 7) under Powers' healing-stopper dust a body does not turn
		if (PowersCompat.unhealed(mob)) {
			return;
		}
		mob.removeAttached(BITTEN);
		mob.setAttached(VAMPIRE, new Vampire(kind.id(), nightIndex(level.getOverworldClockTime()) - (kind == Kind.ABSTAINER ? 0 : 1), 0L));
		// one a player's bite turned is that player's fledgling
		Fledglings.turned(level, mob);
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.removeModifier(HEALTH);
			health.addPermanentModifier(new AttributeModifier(HEALTH, kind == Kind.ELDER ? ELDER_HEALTH : VAMPIRE_HEALTH, AttributeModifier.Operation.ADD_VALUE));
			mob.setHealth(mob.getMaxHealth());
		}
		LOADED.put(mob.getUUID(), mob);
		level.sendParticles(ParticleTypes.SMOKE, mob.getX(), mob.getY(1.0), mob.getZ(), 10, 0.25, 0.2, 0.25, 0.01);
		JaymosKingdoms.LOGGER.debug("{} turned: {}", mob.getName().getString(), kind.id());
	}

	/** {@code mob} is human again. */
	public static void cure(PathfinderMob mob) {
		mob.removeAttached(VAMPIRE);
		mob.removeAttached(BITTEN);
		Fledglings.freed(mob);
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.removeModifier(HEALTH);
			mob.setHealth(Math.min(mob.getHealth(), mob.getMaxHealth()));
		}
		speed(mob, false);
		if (HUNTS.remove(mob.getUUID()) != null) {
			release(mob);
		}
		EXPOSED.remove(mob.getUUID());
		LOADED.remove(mob.getUUID());
		if (mob.level() instanceof ServerLevel level) {
			Elder e = level.getServer().overworld().getAttached(ELDER);
			if (e != null && e.uuid().equals(mob.getUUID().toString())) {
				level.getServer().overworld().setAttached(ELDER, new Elder("", Math.floorDiv(level.getOverworldClockTime(), DAY)));
			}
		}
	}

	// ---- the Elder -----------------------------------------------------------------------------------------------------

	/** By day, with no Elder in the world: one comes, a grown villager near a player but out of their sight. */
	private static void arrive(ServerLevel overworld, long clock) {
		long day = Math.floorDiv(clock, DAY);
		Elder e = overworld.getAttached(ELDER);
		if (day < ELDER_FIRST_DAY || e != null && (!e.uuid().isEmpty() || e.slainDay() >= 0 && day - e.slainDay() < ELDER_RETURN_DAYS)) {
			return;
		}
		List<ServerPlayer> players = overworld.players().stream().filter(p -> !p.isSpectator()).toList();
		if (players.isEmpty()) {
			return;
		}
		ServerPlayer near = players.get(overworld.getRandom().nextInt(players.size()));
		List<Villager> candidates = overworld.getEntitiesOfClass(Villager.class, near.getBoundingBox().inflate(ARRIVE_RANGE),
			v -> person(v) && !v.hasAttached(BITTEN) && players.stream().noneMatch(p -> p.distanceTo(v) < ARRIVE_UNSEEN));
		if (candidates.isEmpty()) {
			return;
		}
		Villager chosen = candidates.get(overworld.getRandom().nextInt(candidates.size()));
		becomeElder(overworld, chosen);
	}

	private static void becomeElder(ServerLevel overworld, PathfinderMob mob) {
		Elder e = overworld.getAttached(ELDER);
		overworld.setAttached(ELDER, new Elder(mob.getUUID().toString(), e == null ? -1 : e.slainDay()));
		turn((ServerLevel)mob.level(), mob, Kind.ELDER);
		JaymosKingdoms.LOGGER.info("The Elder Vampire walks among the living: {} at {}", mob.getName().getString(), mob.blockPosition().toShortString());
	}

	private static void died(LivingEntity entity, DamageSource source) {
		HunterKit.slew(entity, source);
		UUID id = entity.getUUID();
		HUNTS.remove(id);
		FLEES.remove(id);
		LAST_PREY.remove(id);
		EXPOSED.remove(id);
		LOADED.remove(id);
		if (kind(entity) != Kind.ELDER || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		ServerLevel overworld = level.getServer().overworld();
		Elder e = overworld.getAttached(ELDER);
		if (e != null && e.uuid().equals(id.toString())) {
			overworld.setAttached(ELDER, new Elder("", Math.floorDiv(overworld.getOverworldClockTime(), DAY)));
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, entity.getX(), entity.getY(0.5), entity.getZ(), 30, 0.4, 0.6, 0.4, 0.02);
		level.playSound(null, entity.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 1.2F, 0.5F);
		JaymosKingdoms.LOGGER.info("The Elder Vampire {} was slain", entity.getName().getString());
	}

	// ---- operators -----------------------------------------------------------------------------------------------------

	private static @Nullable PathfinderMob nearest(CommandSourceStack source, boolean vampire) {
		ServerLevel level = source.getLevel();
		Vec3 at = source.getPosition();
		PathfinderMob best = null;
		double bestD = Double.MAX_VALUE;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, new net.minecraft.world.phys.AABB(at, at).inflate(16.0),
			m -> vampire ? isVampire(m) || m.hasAttached(BITTEN) : person(m))) {
			double d = m.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	private static int makeElder(CommandSourceStack source) {
		ServerLevel overworld = source.getServer().overworld();
		Elder e = overworld.getAttached(ELDER);
		if (e != null && !e.uuid().isEmpty()) {
			Entity old = overworld.getEntity(UUID.fromString(e.uuid()));
			if (old instanceof PathfinderMob m && m.isAlive()) {
				source.sendFailure(Component.literal("The Elder is already " + m.getName().getString() + ", at " + m.blockPosition().toShortString()));
				return 0;
			}
		}
		PathfinderMob mob = nearest(source, false);
		if (mob == null) {
			source.sendFailure(Component.literal("No grown villager or folk within 16 blocks"));
			return 0;
		}
		becomeElder(overworld, mob);
		source.sendSuccess(() -> Component.literal(mob.getName().getString() + " is the Elder Vampire"), true);
		return 1;
	}

	private static int turnNearest(CommandSourceStack source, String id) {
		Kind kind = Kind.parse(id);
		if (kind == null || kind == Kind.ELDER || kind == Kind.PLAYER || kind == Kind.DHAMPIR) {
			source.sendFailure(Component.literal("feeder, abstainer or hunter"));
			return 0;
		}
		PathfinderMob mob = nearest(source, false);
		if (mob == null) {
			source.sendFailure(Component.literal("No grown villager or folk within 16 blocks"));
			return 0;
		}
		turn(source.getLevel(), mob, kind);
		source.sendSuccess(() -> Component.literal(mob.getName().getString() + " is a vampire (" + kind.id() + ")"), true);
		return 1;
	}

	private static int cureNearest(CommandSourceStack source) {
		PathfinderMob mob = nearest(source, true);
		if (mob == null) {
			source.sendFailure(Component.literal("No vampire or bitten within 16 blocks"));
			return 0;
		}
		cure(mob);
		source.sendSuccess(() -> Component.literal(mob.getName().getString() + " is human again"), true);
		return 1;
	}

	private static int where(CommandSourceStack source) {
		ServerLevel overworld = source.getServer().overworld();
		Elder e = overworld.getAttached(ELDER);
		if (e == null || e.uuid().isEmpty()) {
			long day = Math.floorDiv(overworld.getOverworldClockTime(), DAY);
			long due = e == null || e.slainDay() < 0 ? ELDER_FIRST_DAY : e.slainDay() + ELDER_RETURN_DAYS;
			source.sendSuccess(() -> Component.literal("No Elder walks the world" + (day < due ? " (one may come from day " + due + ")" : " (one comes soon, near a player)")), false);
			return 1;
		}
		UUID id = UUID.fromString(e.uuid());
		for (ServerLevel level : source.getServer().getAllLevels()) {
			if (level.getEntity(id) instanceof PathfinderMob m) {
				source.sendSuccess(() -> Component.literal("The Elder is " + m.getName().getString() + ", at " + m.blockPosition().toShortString()), false);
				return 1;
			}
		}
		source.sendSuccess(() -> Component.literal("The Elder is out of the loaded world"), false);
		return 1;
	}
}
