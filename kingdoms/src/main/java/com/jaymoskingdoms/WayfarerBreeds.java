package com.jaymoskingdoms;

import com.jaymoskingdoms.world.animals.Breeds;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The Dog Whisperer and the Cat Fanatic (Wayfarers part 6, Andy's picks d2 and d4 of 2026-12-08; lore "Breeds"). Wren
 * Halloway knows dogs and Tansy Purcell cats ({@link Breeds}); living with you, each helps you with their own kind:
 * <ul>
 * <li><b>Where a breed lives</b> (hail wheel, {@link #find}): once a day, a breed you don't have yet, how far and which way,
 * pinned on your journal map like Corwin's places.</li>
 * <li><b>A pup or kitten</b> ({@link #week}): once a week, when you're near, one of a breed you've already found, tamed to
 * you.</li>
 * <li><b>Training</b> (hail wheel, {@link #train}): leave a pup or kitten of yours with them (it goes on a lead at their heel)
 * and a day later it comes back trained: tougher, keeping to your heel, never wandering off; a trained dog guards you
 * better, going for monsters that come at you ({@link #heel}).</li>
 * <li><b>A crossbreed born</b> near them ({@link #crossBorn}): they name it, and say what it's a cross of.</li>
 * </ul>
 * The breeds you have are the ones you've owned ({@link #FOUND}), seen about you now and then ({@link #look}).
 */
public final class WayfarerBreeds {
	// ===== the knobs ================================================================================================
	/** How often a player's own dogs and cats are looked at, to know their breeds (ticks), and how far round them. */
	static final int LOOK_EVERY = 600;
	static final double LOOK_RANGE = 48.0;
	/** One breed's whereabouts a day each. */
	static final long FIND_EVERY = 24000L;
	/** A pup or kitten each week (days), when the host is this near (blocks). */
	static final int PUP_DAYS = 7;
	static final double PUP_NEAR = 8.0;
	/** How near the wayfarer a young one of yours must be to be left with them; how long it's with them (ticks); how far it strays on the lead. */
	static final double TRAIN_NEAR = 8.0, LEAD = 5.0;
	static final long TRAIN_TICKS = 24000L;
	/** A trained one: health more (dogs, cats), a dog's bite more, how near your heel it keeps, how far it guards you. */
	static final double TRAINED_HEALTH_DOG = 6.0, TRAINED_HEALTH_CAT = 4.0, TRAINED_BITE = 2.0;
	static final double HEEL = 5.0, HEEL_FAR = 24.0, GUARD = 8.0;
	/** How near a crossbreed's birth a breed wayfarer must be to name it. */
	static final double NAME_NEAR = 16.0;
	/** Lines each moment has ({@code wayfarer.jaymoskingdoms.help.<calling>.<moment>.<n>}). */
	static final int LINES = 3;
	// ================================================================================================================

	static final String WHISPERER = "dog_whisperer", FANATIC = "cat_fanatic";

	/** The breeds a player has owned ("dog:ashen"...). Saved, kept through death. */
	static final AttachmentType<List<String>> FOUND = AttachmentRegistry.create(JaymosKingdoms.id("breeds_found"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
	/** When each kind's last pup or kitten was given a player ("dog"/"cat" → the day). Saved, kept through death. */
	static final AttachmentType<Map<String, Long>> PUPS = AttachmentRegistry.create(JaymosKingdoms.id("breeds_pups"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	/** A young one left with a wayfarer: who has it, and when it's done (game time). */
	record Training(String trainer, long until) {
		static final Codec<Training> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("trainer").forGetter(Training::trainer),
				Codec.LONG.fieldOf("until").forGetter(Training::until))
			.apply(i, Training::new));
	}

	static final AttachmentType<Training> TRAINING = AttachmentRegistry.create(JaymosKingdoms.id("pet_training"),
		builder -> builder.persistent(Training.CODEC));
	/** A trained dog or cat. */
	static final AttachmentType<Boolean> TRAINED = AttachmentRegistry.create(JaymosKingdoms.id("pet_trained"),
		builder -> builder.persistent(Codec.BOOL));

	private static final net.minecraft.resources.Identifier HEALTH = JaymosKingdoms.id("trained_health"), BITE = JaymosKingdoms.id("trained_bite");

	/** Loaded young ones in training, and trained ones. */
	private static final Set<UUID> IN_TRAINING = new HashSet<>(), TRAINED_HERE = new HashSet<>();
	/** "player|calling" → the day they were last told a breed's whereabouts. */
	private static final Map<String, Long> FOUND_TOLD = new HashMap<>();

	private WayfarerBreeds() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WayfarerBreeds::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity.hasAttached(TRAINING)) {
				IN_TRAINING.add(entity.getUUID());
			}
			if (Boolean.TRUE.equals(entity.getAttached(TRAINED))) {
				TRAINED_HERE.add(entity.getUUID());
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
			IN_TRAINING.remove(entity.getUUID());
			TRAINED_HERE.remove(entity.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			IN_TRAINING.clear();
			TRAINED_HERE.clear();
			FOUND_TOLD.clear();
		});
	}

	/** The kind a breed wayfarer knows ("dog", "cat"), or null if {@code w} is none. */
	static @Nullable String kindOf(Wayfarers.Wayfarer w) {
		return WHISPERER.equals(w.calling()) ? "dog" : FANATIC.equals(w.calling()) ? "cat" : null;
	}

	private static void line(ServerLevel level, Villager v, ServerPlayer player, Wayfarers.Wayfarer w, String moment, Object... args) {
		Speech.sayTo(level, v, player, Component.translatable(Wayfarers.helpKey(v, w.calling() + "." + moment) + "." + level.getRandom().nextInt(LINES), args),
			Speech.WHITE);
	}

	// ---- the breeds you have ------------------------------------------------------------------------------------------

	static List<String> found(ServerPlayer player) {
		return player.getAttachedOrElse(FOUND, List.of());
	}

	private static void found(ServerPlayer player, String breed) {
		List<String> was = found(player);
		if (!was.contains(breed)) {
			List<String> now = new ArrayList<>(was);
			now.add(breed);
			player.setAttached(FOUND, List.copyOf(now));
		}
	}

	/** A player's own dogs and cats about them: their breeds are theirs now. */
	private static void look(ServerPlayer player) {
		for (TamableAnimal pet : player.level().getEntitiesOfClass(TamableAnimal.class, player.getBoundingBox().inflate(LOOK_RANGE),
			a -> (a instanceof Wolf || a instanceof Cat) && a.isOwnedBy(player))) {
			String breed = Breeds.of(pet);
			if (breed != null) {
				found(player, breed);
			}
		}
	}

	// ---- where a breed lives ------------------------------------------------------------------------------------------

	/** (hail wheel) {@code player} asks {@code v} where a breed of their kind lives that the player hasn't got. */
	static void find(ServerLevel level, ServerPlayer player, Villager v, Wayfarers.Wayfarer w) {
		String kind = kindOf(w);
		if (kind == null) {
			return;
		}
		String key = player.getUUID() + "|" + w.calling();
		long day = Deeds.today(level.getServer());
		Long told = FOUND_TOLD.get(key);
		if (told != null && told == day) {
			line(level, v, player, w, "find.later");
			return;
		}
		look(player);
		List<String> have = found(player);
		Map<String, Long> pins = player.getAttachedOrElse(WayfarerHelp.PINS, Map.of());
		List<String> lack = new ArrayList<>();
		for (String breed : Breeds.WHERE.keySet()) {
			if (Breeds.kind(breed).equals(kind) && !have.contains(breed) && !pins.containsKey("breed:" + breed)) {
				lack.add(breed);
			}
		}
		if (lack.isEmpty()) {
			line(level, v, player, w, "find.all");
			return;
		}
		java.util.Collections.shuffle(lack, new java.util.Random(level.getRandom().nextLong()));
		// (a few tries: the land one lives in may be nowhere near)
		for (int i = 0; i < Math.min(3, lack.size()); i++) {
			String breed = lack.get(i);
			BlockPos at = WayfarerHelp.find(level, player.blockPosition(), Breeds.WHERE.get(breed));
			if (at == null) {
				continue;
			}
			FOUND_TOLD.put(key, day);
			WayfarerHelp.pin(player, "breed:" + breed, at);
			int far = (int) (Math.round(Math.sqrt(at.distSqr(player.blockPosition())) / 50.0) * 50);
			line(level, v, player, w, "find.found", Breeds.name(breed), WayfarerHelp.place(Breeds.WHERE.get(breed)), Math.max(50, far),
				com.jaymoskingdoms.disasters.Storms.direction(player.getX(), player.getZ(), at.getX(), at.getZ()));
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
			return;
		}
		line(level, v, player, w, "find.none");
	}

	// ---- a pup or kitten a week ---------------------------------------------------------------------------------------

	/** (each second, from {@link Wayfarers}) A breed wayfarer living with {@code host} brings them a young one once a week. */
	static void week(ServerLevel level, Wayfarers.Wayfarer w, Villager v, @Nullable ServerPlayer host) {
		String kind = kindOf(w);
		if (kind == null || host == null || host.level() != level || v.distanceToSqr(host) > PUP_NEAR * PUP_NEAR || !Routines.idle(v)) {
			return;
		}
		long day = Deeds.today(level.getServer());
		Map<String, Long> pups = host.getAttachedOrElse(PUPS, Map.of());
		Long last = pups.get(kind);
		if (last != null && day - last < PUP_DAYS) {
			return;
		}
		List<String> have = new ArrayList<>();
		for (String breed : found(host)) {
			if (Breeds.kind(breed).equals(kind)) {
				have.add(breed);
			}
		}
		if (have.isEmpty()) {
			return;
		}
		String breed = have.get(level.getRandom().nextInt(have.size()));
		TamableAnimal young = "dog".equals(kind) ? EntityTypes.WOLF.create(level, EntitySpawnReason.BREEDING)
			: EntityTypes.CAT.create(level, EntitySpawnReason.BREEDING);
		if (young == null) {
			return;
		}
		young.setPos(v.getX(), v.getY(), v.getZ());
		young.setBaby(true);
		young.tame(host);
		Breeds.set(level, young, breed);
		level.addFreshEntity(young);
		Map<String, Long> out = new HashMap<>(pups);
		out.put(kind, day);
		host.setAttached(PUPS, out);
		v.getLookControl().setLookAt(host);
		level.sendParticles(ParticleTypes.HEART, young.getX(), young.getY() + 0.6, young.getZ(), 4, 0.3, 0.2, 0.3, 0.0);
		line(level, v, host, w, "pup", Breeds.name(breed));
	}

	// ---- training -------------------------------------------------------------------------------------------------------

	/** (hail wheel) {@code player} leaves a pup or kitten of theirs with {@code v} for a day. */
	static void train(ServerLevel level, ServerPlayer player, Villager v, Wayfarers.Wayfarer w) {
		String kind = kindOf(w);
		if (kind == null) {
			return;
		}
		for (UUID id : IN_TRAINING) {
			Entity e = level.getEntity(id);
			Training t = e == null ? null : e.getAttached(TRAINING);
			if (t != null && t.trainer().equals(v.getStringUUID()) && e instanceof TamableAnimal a && a.isOwnedBy(player)) {
				line(level, v, player, w, "train.busy");
				return;
			}
		}
		TamableAnimal young = null;
		double best = TRAIN_NEAR * TRAIN_NEAR;
		for (TamableAnimal a : level.getEntitiesOfClass(TamableAnimal.class, v.getBoundingBox().inflate(TRAIN_NEAR),
			a -> ("dog".equals(kind) ? a instanceof Wolf : a instanceof Cat) && a.isBaby() && a.isOwnedBy(player) && a.isAlive()
				&& !a.hasAttached(TRAINING) && !Boolean.TRUE.equals(a.getAttached(TRAINED)))) {
			double d = a.distanceToSqr(v);
			if (d < best) {
				best = d;
				young = a;
			}
		}
		if (young == null) {
			line(level, v, player, w, "train.none");
			return;
		}
		young.setAttached(TRAINING, new Training(v.getStringUUID(), level.getGameTime() + TRAIN_TICKS));
		young.setOrderedToSit(false);
		young.setInSittingPose(false);
		young.setLeashedTo(v, true);
		IN_TRAINING.add(young.getUUID());
		level.playSound(null, young.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 0.8F, 1.0F);
		line(level, v, player, w, "train.start");
	}

	/** A young one's day with its trainer: kept on the lead at their heel, and trained once the day is out. */
	private static void training(ServerLevel level, TamableAnimal young, Training t, long now) {
		Entity trainer = level.getEntity(UUID.fromString(t.trainer()));
		if (!(trainer instanceof Villager v) || !v.isAlive()) {
			// (the trainer's dead, or gone a day past the end: it goes home untrained; just out of reach, it waits)
			if (trainer != null || now > t.until() + TRAIN_TICKS) {
				end(young);
			}
			return;
		}
		if (now >= t.until()) {
			end(young);
			trained(young);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, young.getX(), young.getY() + 0.6, young.getZ(), 8, 0.3, 0.3, 0.3, 0.0);
			Wayfarers.Wayfarer w = Wayfarers.cast(v);
			LivingEntity owner = young.getOwner();
			if (w != null && owner instanceof ServerPlayer player && player.level() == level && player.distanceToSqr(v) < 32.0 * 32.0) {
				line(level, v, player, w, "train.done");
			}
			return;
		}
		if (!young.isLeashed()) {
			young.setLeashedTo(v, true);
		}
		if (young.distanceToSqr(v) > LEAD * LEAD * 2.0) {
			// (pulled along: it never gets so far as to snap the lead)
			young.teleportTo(v.getX(), v.getY(), v.getZ());
		} else if (young.distanceToSqr(v) > LEAD * LEAD) {
			young.getNavigation().moveTo(v, 1.2);
		}
	}

	private static void end(TamableAnimal young) {
		young.removeAttached(TRAINING);
		IN_TRAINING.remove(young.getUUID());
		if (young.isLeashed()) {
			young.removeLeash();
		}
	}

	/** {@code young} is trained: tougher (and a dog bites harder), healed, and keeps to its owner's heel from now on. */
	private static void trained(TamableAnimal young) {
		young.setAttached(TRAINED, true);
		TRAINED_HERE.add(young.getUUID());
		boolean dog = young instanceof Wolf;
		AttributeInstance health = young.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && !health.hasModifier(HEALTH)) {
			health.addPermanentModifier(new AttributeModifier(HEALTH, dog ? TRAINED_HEALTH_DOG : TRAINED_HEALTH_CAT, AttributeModifier.Operation.ADD_VALUE));
		}
		AttributeInstance bite = dog ? young.getAttribute(Attributes.ATTACK_DAMAGE) : null;
		if (bite != null && !bite.hasModifier(BITE)) {
			bite.addPermanentModifier(new AttributeModifier(BITE, TRAINED_BITE, AttributeModifier.Operation.ADD_VALUE));
		}
		young.setHealth(young.getMaxHealth());
	}

	/**
	 * A trained one keeps to its owner's heel ({@link #HEEL}) when it's not told to sit, and never wanders off; a trained dog
	 * goes for a monster near its owner ({@link #GUARD}) that's after them, or close by (never a creeper).
	 */
	private static void heel(ServerLevel level, TamableAnimal pet) {
		if (pet.isOrderedToSit() || pet.isLeashed() || pet.isPassenger() || !(pet.getOwner() instanceof ServerPlayer owner) || owner.level() != level
			|| owner.isSpectator()) {
			return;
		}
		double d = pet.distanceToSqr(owner);
		if (pet instanceof Wolf && pet.getTarget() == null) {
			Monster foe = null;
			double near = GUARD * GUARD;
			for (Monster m : level.getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(GUARD),
				m -> m.isAlive() && !(m instanceof Creeper) && (m.getTarget() == owner || m.distanceToSqr(owner) < 16.0))) {
				double md = m.distanceToSqr(owner);
				if (md < near) {
					near = md;
					foe = m;
				}
			}
			if (foe != null) {
				pet.setTarget(foe);
				return;
			}
		}
		if (pet.getTarget() == null && d > HEEL * HEEL && d < HEEL_FAR * HEEL_FAR && pet.getNavigation().isDone()) {
			pet.getNavigation().moveTo(owner, 1.2);
		}
	}

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % 20 != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (UUID id : List.copyOf(IN_TRAINING)) {
			if (level.getEntity(id) instanceof TamableAnimal young && young.isAlive()) {
				Training t = young.getAttached(TRAINING);
				if (t == null) {
					IN_TRAINING.remove(id);
				} else {
					training(level, young, t, now);
				}
			}
		}
		for (UUID id : List.copyOf(TRAINED_HERE)) {
			if (level.getEntity(id) instanceof TamableAnimal pet && pet.isAlive()) {
				heel(level, pet);
			}
		}
		if (tick % LOOK_EVERY == 0) {
			for (ServerPlayer player : level.players()) {
				look(player);
			}
		}
	}

	// ---- crossbreeds --------------------------------------------------------------------------------------------------

	/** (from {@link Breeds#bred}) A crossbreed is born by {@code mother}: a breed wayfarer of its kind near names it. */
	public static void crossBorn(ServerLevel level, Entity mother, String cross, String a, String b) {
		String kind = Breeds.kind(cross);
		LivingEntity owner = mother instanceof TamableAnimal t ? t.getOwner() : null;
		if (!(owner instanceof ServerPlayer player)) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, mother.getBoundingBox().inflate(NAME_NEAR), Wayfarers::is)) {
			Wayfarers.Wayfarer w = Wayfarers.cast(v);
			if (w != null && kind.equals(kindOf(w)) && player.distanceToSqr(v) < NAME_NEAR * NAME_NEAR * 4) {
				line(level, v, player, w, "cross", Breeds.name(cross), Breeds.name(a), Breeds.name(b));
				return;
			}
		}
	}
}
