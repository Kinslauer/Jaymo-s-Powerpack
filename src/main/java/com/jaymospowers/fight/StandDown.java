package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.Wounds;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Standing down mid-fight (Andy, 2026-12-17: "holstering during a fight, or exiting combat mode should calm those who can be,
 * like npcs or friendly pets"). A player stands down by turning combat mode off by their own hand (Tab, its key or the ] wheel,
 * {@link Off}; not when death or the end of Time Flow turns it off), or, with combat mode off, by Tab's bare hands putting a
 * weapon away ({@link #holstered}). From then until they strike
 * anyone, put combat mode back on, or (bare hands) take a weapon back in hand, they're stood down ({@link #SINCE}).
 * <p>
 * Those who can be calmed make up their minds within {@link #WAIT} (Andy's pick: "up to 5s"), each at their own pace. Here:
 * <ul>
 * <li>The player's own pets drop the people and animals they were set on and come back to heel, with a low whine; a monster
 * still on their owner they keep fighting. That holds for as long as the player stays stood down.</li>
 * <li>Another player's pet set on them calms, unless its owner is in the fight (struck them or was struck by them lately).</li>
 * <li>Wild wolves, polar bears and llamas angry at them let it go: beasts that only fight when crossed. Bees, endermen,
 * piglins and golems keep their anger.</li>
 * </ul>
 * People, village dogs, followers and townsfolk running from a drawn blade are Jaymo's Kingdoms' ({@code HolsterCalm}),
 * which asks {@link #since}, {@link #holstered}, {@link #mayCalm} and {@link #calmed} by reflection.
 * <p>
 * Two things stop one being calmed ({@link #mayCalm}). A shield left in the off hand doesn't count against a player, but one
 * who has seen them fight with a shield (a bash, a throw, a slam, a charge: {@link #shieldBlow}, {@link #SHIELD_KNOWN}) knows
 * it for a weapon and won't take it (Andy's note). And striking one they calmed within {@link #TRUST_TICKS} is treachery:
 * standing down won't calm that one for them again for {@link #DISTRUST_TICKS}.
 */
public final class StandDown {
	// ===== the knobs ================================================================================================
	/** How long (ticks) after standing down the last of those near has made up their mind. */
	public static final int WAIT = 100;
	/** One's own pets settle this soon (ticks); wild beasts between {@link #BEAST_FROM} and {@link #WAIT}. */
	static final int PET_WAIT = 20, BEAST_FROM = 40;
	/** How far (blocks) round the player the calming reaches, and how often (ticks) it is looked at. */
	static final double RANGE = 24.0;
	static final int EVERY = 5;
	/** A pet's owner struck or was struck by the player this lately (ticks): the owner is in the fight. */
	static final int OWNER_IN_IT = 20 * 30;
	/** Struck within this long (ticks) of being calmed is treachery; and then they won't be calmed for this long. */
	public static final long TRUST_TICKS = 20L * 120, DISTRUST_TICKS = 20L * 300;
	/** Who sees a shield blow (blocks, in sight) learns the player fights with one; how many players one remembers so. */
	static final double SHIELD_SEEN = 24.0;
	static final int SHIELD_MEMORY = 16;
	/** How long (ticks) combat mode still being on is let pass after combat mode was put off by hand (the client says so next). */
	static final int GRACE = 10;
	/** How fast a pet comes back to its owner. */
	static final double HEEL_SPEED = 1.2;
	// ================================================================================================================

	/** On a player stood down: the game time they did. Server's, synced to that player only. */
	public static final AttachmentType<Long> SINCE = AttachmentRegistry.create(JaymosPowers.id("stood_down"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));
	/** On anyone: the players they've seen fight with a shield. Saved. */
	public static final AttachmentType<List<UUID>> SHIELD_KNOWN = AttachmentRegistry.create(JaymosPowers.id("shield_known"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()));

	/**
	 * (Jaymo's Kingdoms, by reflection) True while the harm under way in a player's name is no blow they struck just now: an
	 * old wound of its own bleeding ({@code CombatArts.bleedTick}). Such harm ends no standing down and betrays no one.
	 */
	public static final List<BooleanSupplier> NO_BLOW = new ArrayList<>();

	/** Client to server: combat mode turned off by the player's own hand. */
	public record Off() implements CustomPacketPayload {
		public static final Off INSTANCE = new Off();
		public static final Type<Off> TYPE = new Type<>(JaymosPowers.id("stand_down"));
		public static final StreamCodec<ByteBuf, Off> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Off> type() {
			return TYPE;
		}
	}

	/** A player stood down: whether by bare hands (a weapon back in hand ends it), and each one near → when they make up their mind. */
	private static final class Down {
		final boolean bareHands;
		final Map<UUID, Long> due = new HashMap<>();
		final java.util.Set<UUID> done = new java.util.HashSet<>();

		Down(boolean bareHands) {
			this.bareHands = bareHands;
		}
	}

	private static final Map<UUID, Down> DOWN = new HashMap<>();
	/** One calmed → each player → when. */
	private static final Map<UUID, Map<UUID, Long>> CALMED = new HashMap<>();
	/** One betrayed → each player → till when they won't be calmed. */
	private static final Map<UUID, Map<UUID, Long>> DISTRUST = new HashMap<>();

	private StandDown() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Off.TYPE, Off.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Off.TYPE, (payload, context) -> start(context.player(), false));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && entity != player && !bleeds(source)) {
				struck(player, entity);
			}
		});
		// (a blow that kills outright isn't told above. One dying of their wounds, maybe long after, was struck before)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && entity != player && !source.is(Wounds.WOUNDS_DAMAGE) && !bleeds(source)) {
				struck(player, entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(StandDown::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> DOWN.remove(handler.player.getUUID())));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOWN.clear();
			CALMED.clear();
			DISTRUST.clear();
		});
	}

	/**
	 * Tab's bare hands just put {@code had} (what was in the main hand, else the off hand's) away and left the hands bare
	 * ({@code Toolbelt}): with combat mode off, that's standing down.
	 */
	public static void holstered(ServerPlayer player, ItemStack had) {
		if (BodyWeapons.kind(had) != null && player.getMainHandItem().isEmpty() && !FightMode.on(player)) {
			start(player, true);
		}
	}

	private static void start(ServerPlayer player, boolean bareHands) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		DOWN.put(player.getUUID(), new Down(bareHands));
		player.setAttached(SINCE, player.level().getGameTime());
	}

	private static void end(ServerPlayer player) {
		DOWN.remove(player.getUUID());
		if (player.hasAttached(SINCE)) {
			player.removeAttached(SINCE);
		}
	}

	/** When (game time) {@code player} stood down, or -1 if they aren't stood down. Server, and that player's own client. */
	public static long since(Player player) {
		Long since = player.getAttached(SINCE);
		return since == null ? -1L : since;
	}

	/** Whether {@code player} is stood down just now (their weapon holstered, or combat mode put off by hand, and no blow since). */
	public static boolean holstered(Player player) {
		return player.hasAttached(SINCE);
	}

	/**
	 * Whether {@code who} will be calmed by {@code player} standing down: not if they've been betrayed by them lately, nor if
	 * {@code player} keeps a shield in the off hand and {@code who} has seen them fight with one.
	 */
	public static boolean mayCalm(LivingEntity who, Player player) {
		Map<UUID, Long> distrust = DISTRUST.get(who.getUUID());
		Long until = distrust == null ? null : distrust.get(player.getUUID());
		if (until != null && until > who.level().getGameTime()) {
			return false;
		}
		if (BodyWeapons.kind(player.getOffhandItem()) == BodyWeapons.Kind.SHIELD) {
			List<UUID> known = who.getAttached(SHIELD_KNOWN);
			return known == null || !known.contains(player.getUUID());
		}
		return true;
	}

	/** {@code who} was just calmed by {@code player} standing down: a blow on them soon after is treachery. */
	public static void calmed(LivingEntity who, Player player) {
		CALMED.computeIfAbsent(who.getUUID(), k -> new HashMap<>()).put(player.getUUID(), who.level().getGameTime());
	}

	/**
	 * {@code player} struck {@code struck} with a shield (bash, throw, slam, charge, uppercut): they, and everyone in sight
	 * of the player within {@link #SHIELD_SEEN}, know now that the shield is a weapon in their hands.
	 */
	public static void shieldBlow(ServerPlayer player, LivingEntity struck) {
		learnShield(struck, player);
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SHIELD_SEEN),
			e -> e != player && e != struck && e.isAlive() && !(e instanceof Player) && e.hasLineOfSight(player))) {
			learnShield(e, player);
		}
	}

	private static void learnShield(LivingEntity who, ServerPlayer player) {
		if (who instanceof Player) {
			return;
		}
		List<UUID> known = who.getAttached(SHIELD_KNOWN);
		if (known != null && known.contains(player.getUUID())) {
			return;
		}
		List<UUID> next = new ArrayList<>(known == null ? List.of() : known);
		next.add(player.getUUID());
		while (next.size() > SHIELD_MEMORY) {
			next.remove(0);
		}
		who.setAttached(SHIELD_KNOWN, next);
	}

	/** Whether {@code source}'s harm is an old wound bleeding, Powers' own or another mod's ({@link #NO_BLOW}), and no new blow. */
	private static boolean bleeds(DamageSource source) {
		if (source.is(Bleeding.BLEEDING_DAMAGE)) {
			return true;
		}
		for (BooleanSupplier none : NO_BLOW) {
			if (none.getAsBoolean()) {
				return true;
			}
		}
		return false;
	}

	/** {@code player} struck {@code entity}: they're no longer stood down, and a blow on one they calmed is treachery. */
	private static void struck(ServerPlayer player, LivingEntity entity) {
		if (DOWN.containsKey(player.getUUID()) || player.hasAttached(SINCE)) {
			end(player);
		}
		Map<UUID, Long> calmed = CALMED.get(entity.getUUID());
		Long at = calmed == null ? null : calmed.remove(player.getUUID());
		if (at != null && entity.level().getGameTime() - at <= TRUST_TICKS) {
			DISTRUST.computeIfAbsent(entity.getUUID(), k -> new HashMap<>()).put(player.getUUID(), entity.level().getGameTime() + DISTRUST_TICKS);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		if (server.getTickCount() % 1200 == 0) {
			forget(server);
		}
		for (Iterator<Map.Entry<UUID, Down>> it = DOWN.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Down> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || player.isSpectator()) {
				it.remove();
				if (player != null && player.hasAttached(SINCE)) {
					player.removeAttached(SINCE);
				}
				continue;
			}
			if (!player.hasAttached(SINCE)) {
				// (died and back again between two looks: the new body never stood down)
				it.remove();
				continue;
			}
			Down down = e.getValue();
			// combat mode back on (by hand, or a lock on someone set on a fight), or (bare hands) a weapon back in hand; the
			// client's word that combat mode went off comes a moment after its word that it was put off by hand (GRACE)
			if (FightMode.on(player) && player.level().getGameTime() - since(player) > GRACE || down.bareHands && BodyWeapons.kind(player.getMainHandItem()) != null) {
				it.remove();
				if (player.hasAttached(SINCE)) {
					player.removeAttached(SINCE);
				}
				continue;
			}
			calm(player.level(), player, down);
		}
	}

	/** The pets and beasts round {@code player}, a few at a time as each makes up their mind. */
	private static void calm(ServerLevel level, ServerPlayer player, Down down) {
		long now = level.getGameTime();
		long since = since(player);
		boolean deciding = since >= 0 && now - since <= WAIT + EVERY;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE), Mob::isAlive)) {
			if (mob instanceof OwnableEntity pet && pet.getOwner() == player) {
				// one's own: for as long as you're stood down, people and animals are let be; a monster on you isn't
				LivingEntity target = target(mob);
				if (target != null && !(target instanceof Enemy) && now - since >= PET_WAIT) {
					heel(level, mob, player);
				}
				continue;
			}
			if (!deciding || down.done.contains(mob.getUUID()) || !setOn(mob, player)) {
				continue;
			}
			boolean beast = mob instanceof Wolf || mob instanceof PolarBear || mob instanceof Llama;
			LivingEntity owner = mob instanceof OwnableEntity pet ? pet.getOwner() : null;
			boolean othersPet = owner instanceof Player;
			if (!othersPet && (!beast || owner != null)) {
				// (a villager's dog is Jaymo's Kingdoms'; a bee, an enderman, a piglin or a golem keeps its anger)
				continue;
			}
			long due = down.due.computeIfAbsent(mob.getUUID(),
				k -> now + (othersPet ? PET_WAIT : BEAST_FROM + level.getRandom().nextInt(WAIT - BEAST_FROM + 1)));
			if (now < due) {
				continue;
			}
			down.done.add(mob.getUUID());
			if (!mayCalm(mob, player) || othersPet && inIt((Player)owner, player)) {
				continue;
			}
			settle(level, mob, player);
			calmed(mob, player);
		}
	}

	/** Whom {@code mob} is set on: its goal target, else its brain's attack target. */
	private static @Nullable LivingEntity target(Mob mob) {
		LivingEntity t = mob.getTarget();
		if (t == null && mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			t = mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null);
		}
		return t != null && t.isAlive() ? t : null;
	}

	/** Whether {@code mob} is set on {@code player}, or holds anger at them. */
	private static boolean setOn(Mob mob, ServerPlayer player) {
		if (target(mob) == player) {
			return true;
		}
		if (mob instanceof NeutralMob angry) {
			net.minecraft.world.entity.EntityReference<LivingEntity> ref = angry.getPersistentAngerTarget();
			return ref != null && player.getUUID().equals(ref.getUUID());
		}
		return false;
	}

	/** Whether {@code owner} is in the fight with {@code player}: one struck the other lately. */
	private static boolean inIt(Player owner, Player player) {
		return owner.getLastHurtByMob() == player && owner.tickCount - owner.getLastHurtByMobTimestamp() <= OWNER_IN_IT
			|| owner.getLastHurtMob() == player && owner.tickCount - owner.getLastHurtMobTimestamp() <= OWNER_IN_IT
			|| player.getLastHurtMob() == owner && player.tickCount - player.getLastHurtMobTimestamp() <= OWNER_IN_IT;
	}

	/** One's own pet lets its fight go and comes back to its owner, with a low whine (a cat's purr). */
	private static void heel(ServerLevel level, Mob pet, ServerPlayer owner) {
		forgetFight(pet);
		pet.getNavigation().moveTo(owner, HEEL_SPEED);
		settleSound(level, pet);
	}

	/** A beast, or another's pet, lets its anger go. */
	private static void settle(ServerLevel level, Mob mob, ServerPlayer player) {
		forgetFight(mob);
		mob.getNavigation().stop();
		settleSound(level, mob);
	}

	private static void forgetFight(Mob mob) {
		mob.setTarget(null);
		if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
			mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
		if (mob instanceof NeutralMob angry) {
			angry.stopBeingAngry();
		}
		mob.setLastHurtByMob(null);
		mob.setAggressive(false);
	}

	private static void settleSound(ServerLevel level, Mob mob) {
		// (the game's own whine and purr: the classic set, a wolf's or cat's own variant being kept to itself)
		if (mob instanceof Wolf wolf) {
			net.minecraft.world.entity.animal.wolf.WolfSoundVariant sounds = SoundEvents.WOLF_SOUNDS.get(net.minecraft.world.entity.animal.wolf.WolfSoundVariants.SoundSet.CLASSIC);
			level.playSound(null, wolf.getX(), wolf.getY(), wolf.getZ(), (wolf.isBaby() ? sounds.babySounds() : sounds.adultSounds()).whineSound().value(),
				SoundSource.NEUTRAL, 0.6F, 0.85F);
		} else if (mob instanceof Cat cat) {
			net.minecraft.world.entity.animal.feline.CatSoundVariant sounds = SoundEvents.CAT_SOUNDS.get(net.minecraft.world.entity.animal.feline.CatSoundVariants.SoundSet.CLASSIC);
			level.playSound(null, cat.getX(), cat.getY(), cat.getZ(), (cat.isBaby() ? sounds.babySounds() : sounds.adultSounds()).purrSound().value(),
				SoundSource.NEUTRAL, 0.7F, 1.0F);
		} else {
			mob.playAmbientSound();
		}
	}

	/** Drops calms and distrusts long past. */
	private static void forget(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		CALMED.values().removeIf(m -> {
			m.values().removeIf(at -> now - at > TRUST_TICKS);
			return m.isEmpty();
		});
		DISTRUST.values().removeIf(m -> {
			m.values().removeIf(until -> until <= now);
			return m.isEmpty();
		});
	}
}
