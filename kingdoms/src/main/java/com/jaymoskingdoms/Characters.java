package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The recurring cast (Andy's picks c1-c7, after Mebahel's named villagers who come back; ideas only): people who are the
 * same person in every tale of a world. Each is written in {@code data/jaymoskingdoms/characters/<id>.json}: the names
 * they may have ({@code names}, and {@code born} for one who goes by another name than the one they were given), their
 * body, trade and blood, and what they believe. A world rolls each one's names once, the first time a tale needs them
 * (c2), and keeps them ({@link #PEOPLE}, on the overworld): their name, their home town, their body as it last stood (so
 * the same face, voice and memories come back), who has met them, who has gone against what they believe, who they
 * joined, and whether they're dead.
 * <p>
 * A tale's cast role says {@code "character": "<id>"} (and {@code "as": "born"} for the name they were given). When the
 * tale sets them out ({@link TaleCast}), the one person is brought: walked in from where they stand if they're about,
 * or put back from their kept body, or made the first time. When their part is over they go as any of a tale's people
 * do, and their body is kept for the next tale. Only their own tales and others' cameos bring them back; the tale files
 * space their tales out over weeks with {@code since:} needs (c3).
 * <p>
 * They go down in a fight like anyone and get up again: only a player's hand, or a tale's ending ({@code "kills"}), kills
 * them (c6). Then their later tales close, their home town speaks of it to those who knew them, and they lie under a
 * mound with a stone that has their name, at the edge of their home town. At the end of their arc a tale's ending can
 * have them join you ({@code "joins"} with the {@code fits:<id>} condition: only if you never went against what they
 * believe, c5); then they're a companion with orders, bond and these beliefs, and they have lines of their own when
 * you take on a tale together and when it ends.
 */
public final class Characters {
	/** A companion of the cast this near you (blocks) speaks up about the tale you take on or end. */
	static final double REMARK_RANGE = 24.0;
	/** Lines per remark. */
	static final int LINES = 3;
	/** A grave is dug this far (blocks) from the home town's seat, at the least and the most. */
	static final int GRAVE_LEAST = 14, GRAVE_MOST = 22;

	/** One of the cast, as a world keeps them. */
	record Person(String name, String born, String uuid, int gen, CompoundTag body, int home, boolean dead, long grave, String joined, List<String> met,
		List<String> affronted) {
		static final Codec<Person> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Person::name),
			Codec.STRING.optionalFieldOf("born", "").forGetter(Person::born),
			Codec.STRING.optionalFieldOf("uuid", "").forGetter(Person::uuid),
			Codec.INT.optionalFieldOf("gen", 0).forGetter(Person::gen),
			CompoundTag.CODEC.optionalFieldOf("body", new CompoundTag()).forGetter(Person::body),
			Codec.INT.optionalFieldOf("home", -1).forGetter(Person::home),
			Codec.BOOL.optionalFieldOf("dead", false).forGetter(Person::dead),
			Codec.LONG.optionalFieldOf("grave", 0L).forGetter(Person::grave),
			Codec.STRING.optionalFieldOf("joined", "").forGetter(Person::joined),
			Codec.STRING.listOf().optionalFieldOf("met", List.of()).forGetter(Person::met),
			Codec.STRING.listOf().optionalFieldOf("affronted", List.of()).forGetter(Person::affronted)).apply(i, Person::new));

		Person withBody(String uuid, int gen, CompoundTag body) {
			return new Person(name, born, uuid, gen, body, home, dead, grave, joined, met, affronted);
		}

		Person withHome(int home) {
			return new Person(name, born, uuid, gen, body, home, dead, grave, joined, met, affronted);
		}

		Person meeting(String player) {
			if (met.contains(player)) {
				return this;
			}
			List<String> m = new ArrayList<>(met);
			m.add(player);
			return new Person(name, born, uuid, gen, body, home, dead, grave, joined, List.copyOf(m), affronted);
		}

		Person affronting(String player) {
			if (affronted.contains(player)) {
				return this;
			}
			List<String> a = new ArrayList<>(affronted);
			a.add(player);
			return new Person(name, born, uuid, gen, body, home, dead, grave, joined, met, List.copyOf(a));
		}

		Person joining(String player) {
			return new Person(name, born, uuid, gen, body, home, dead, grave, player, met, affronted);
		}

		Person dying(long grave) {
			return new Person(name, born, uuid, gen, new CompoundTag(), home, true, grave, "", met, affronted);
		}
	}

	/** On a body of the cast: who they are, and which of their bodies this is (an older one is put out of the world when it loads). */
	record Who(String id, int gen) {
		static final Codec<Who> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("id").forGetter(Who::id),
			Codec.INT.fieldOf("gen").forGetter(Who::gen)).apply(i, Who::new));
	}

	/** On the overworld: the cast as this world has them, by id. */
	static final AttachmentType<Map<String, Person>> PEOPLE = AttachmentRegistry.create(JaymosKingdoms.id("characters"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Person.CODEC)));
	/** On a body of the cast. */
	static final AttachmentType<Who> CHARACTER = AttachmentRegistry.create(JaymosKingdoms.id("character"), builder -> builder.persistent(Who.CODEC));

	/** Every character file loaded, by id. */
	private static Map<String, JsonObject> all = Map.of();
	/** Bodies being killed by a tale's ending (their deaths are let through). */
	private static final Set<UUID> FATAL = new java.util.HashSet<>();

	private Characters() {
	}

	static void register() {
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(JaymosKingdoms.id("characters"),
			new SimpleJsonResourceReloadListener<>(ExtraCodecs.JSON, FileToIdConverter.json("characters")) {
				@Override
				protected void apply(Map<Identifier, JsonElement> loaded, ResourceManager manager, ProfilerFiller profiler) {
					Map<String, JsonObject> read = new LinkedHashMap<>();
					loaded.forEach((id, file) -> {
						if (file.isJsonObject() && !Tale.strings(file.getAsJsonObject().get("names")).isEmpty()) {
							read.put(id.getPath(), file.getAsJsonObject());
						} else {
							JaymosKingdoms.LOGGER.warn("Character {} has no names; left out", id);
						}
					});
					all = read;
				}
			});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Who who = entity.getAttached(CHARACTER);
			if (who == null) {
				return;
			}
			Person p = people(level.getServer()).get(who.id());
			// (an older body of theirs, from before they were brought elsewhere, or one of someone now dead)
			if (p == null || p.dead() || who.gen() < p.gen() || !p.uuid().equals(entity.getUUID().toString())) {
				entity.discard();
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.isAlive() && mob.getRemovalReason() == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
				// (their chunk went with them: their body as it stood is kept)
				keep(level, mob);
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register(Characters::allowDeath);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Who who = entity.getAttached(CHARACTER);
			if (who != null && entity.level() instanceof ServerLevel level) {
				FATAL.remove(entity.getUUID());
				died(level, who.id(), entity.blockPosition());
			}
		});
	}

	// ---- who they are ------------------------------------------------------------------------------------------------------

	static @Nullable JsonObject file(String id) {
		return all.get(id);
	}

	static boolean known(String id) {
		return all.containsKey(id);
	}

	private static Map<String, Person> people(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(PEOPLE, Map.of());
	}

	private static void put(MinecraftServer server, String id, Person p) {
		Map<String, Person> now = new HashMap<>(people(server));
		now.put(id, p);
		Factions.level(server).setAttached(PEOPLE, Map.copyOf(now));
	}

	/** {@code id} as this world has them: rolled now (names, once for good) if no tale has needed them yet. Null if there's no such character. */
	static @Nullable Person person(MinecraftServer server, String id) {
		Person p = people(server).get(id);
		if (p != null) {
			return p;
		}
		JsonObject file = all.get(id);
		if (file == null) {
			return null;
		}
		RandomSource random = Factions.level(server).getRandom();
		List<String> names = Tale.strings(file.get("names")), born = Tale.strings(file.get("born"));
		p = new Person(names.get(random.nextInt(names.size())), born.isEmpty() ? "" : born.get(random.nextInt(born.size())), "", 0, new CompoundTag(), -1,
			false, 0L, "", List.of(), List.of());
		put(server, id, p);
		return p;
	}

	/**
	 * {@code id}'s name in this world: {@code as} "" for the name they go by, "born" for the one they were given; ".first"
	 * after either for the first word of it.
	 */
	static String name(MinecraftServer server, String id, String as) {
		Person p = person(server, id);
		if (p == null) {
			return id;
		}
		boolean first = as.endsWith("first");
		String which = as.startsWith("born") && !p.born().isEmpty() ? p.born() : p.name();
		if (first) {
			int space = which.indexOf(' ');
			return space > 0 ? which.substring(0, space) : which;
		}
		return which;
	}

	static boolean dead(MinecraftServer server, String id) {
		Person p = people(server).get(id);
		return p != null && p.dead();
	}

	/** Whether {@code player} has met {@code id} in a tale (a foe beaten and let go counts). */
	static boolean met(ServerPlayer player, String id) {
		Person p = people(player.level().getServer()).get(id);
		return p != null && p.met().contains(player.getUUID().toString());
	}

	/** The characters a tale's cast brings (role to id). */
	static Map<String, String> of(Tale tale) {
		Map<String, String> out = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> e : Tale.object(tale.json, "cast").entrySet()) {
			if (e.getValue().isJsonObject()) {
				String id = Tale.string(e.getValue().getAsJsonObject(), "character", "");
				if (!id.isEmpty()) {
					out.put(e.getKey(), id);
				}
			}
		}
		return out;
	}

	/** Whether {@code tale} can be told to {@code player} as far as its cast goes: none of them dead, none gone off with someone else. */
	static boolean free(ServerPlayer player, Tale tale) {
		MinecraftServer server = player.level().getServer();
		for (String id : of(tale).values()) {
			Person p = people(server).get(id);
			if (p != null && (p.dead() || !p.joined().isEmpty() && !p.joined().equals(player.getUUID().toString()))) {
				return false;
			}
		}
		return true;
	}

	/** {@code fits:<id>}: {@code player} has never gone against what {@code id} believes, in a tale they were in. */
	static boolean fits(ServerPlayer player, String id) {
		Person p = person(player.level().getServer(), id);
		return p != null && !p.dead() && !p.affronted().contains(player.getUUID().toString());
	}

	/** What {@code id} believes, as the character file says. */
	static Set<Convictions.Belief> beliefs(String id) {
		Set<Convictions.Belief> out = java.util.EnumSet.noneOf(Convictions.Belief.class);
		JsonObject file = all.get(id);
		if (file != null) {
			for (String key : Tale.strings(file.get("beliefs"))) {
				Convictions.Belief b = Convictions.Belief.byKey(key);
				if (b != null) {
					out.add(b);
				}
			}
		}
		return out;
	}

	/** ({@link Tales#affront}) {@code player} did something {@code against} these beliefs in {@code tale}: each of its cast who holds one remembers. */
	static void affronted(ServerPlayer player, Tale tale, List<String> against) {
		MinecraftServer server = player.level().getServer();
		for (String id : of(tale).values()) {
			Person p = person(server, id);
			if (p == null) {
				continue;
			}
			for (String key : against) {
				Convictions.Belief b = Convictions.Belief.byKey(key);
				if (b != null && beliefs(id).contains(b)) {
					put(server, id, p.affronting(player.getUUID().toString()));
					break;
				}
			}
		}
	}

	// ---- their body -----------------------------------------------------------------------------------------------------------

	private static @Nullable Entity loaded(MinecraftServer server, String uuid) {
		if (uuid.isEmpty()) {
			return null;
		}
		UUID id;
		try {
			id = UUID.fromString(uuid);
		} catch (IllegalArgumentException e) {
			return null;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Entity e = level.getEntity(id);
			if (e != null && e.isAlive()) {
				return e;
			}
		}
		return null;
	}

	/** Whether {@code mob} goes with someone now (a follower, sworn, or kept under orders). */
	private static boolean companion(Mob mob) {
		return Bonds.lordOf(mob) != null || mob instanceof Villager v && McaCompat.following(v) != null;
	}

	/**
	 * ({@link TaleCast}) {@code id} brought to {@code at} for {@code role} of {@code instance}: their own body, walked in,
	 * put back, or made the first time. Null when they can't come (dead, or off with someone far from here).
	 */
	static @Nullable Mob appear(ServerLevel level, ServerPlayer player, String instance, String role, JsonObject body, String id, BlockPos at) {
		MinecraftServer server = level.getServer();
		Person p = person(server, id);
		if (p == null || p.dead()) {
			return null;
		}
		if (p.home() < 0) {
			// (where they're first met is home)
			Faction near = Tales.nearest(server, at, null, false);
			if (near != null) {
				p = p.withHome(near.id());
			}
		}
		p = p.meeting(player.getUUID().toString());
		put(server, id, p);
		Entity there = loaded(server, p.uuid());
		Mob mob = null;
		if (there instanceof Mob m && companion(m)) {
			// (with whoever they go with: here only if they are)
			put(server, id, p);
			return m.level() == level && at.distToCenterSqr(m.position()) < 64 * 64 ? m : null;
		}
		if (there instanceof Mob m && m.level() == level) {
			// (about already: they come)
			m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, m.getYRot(), 0.0F);
			m.getNavigation().stop();
			mob = m;
		} else {
			if (there != null) {
				// (in another world: their body is taken from there and brought)
				keep(there.level() instanceof ServerLevel l ? l : level, (Mob)there);
				p = people(server).get(id);
				there.discard();
			}
			if (p != null && !p.body().isEmpty()) {
				mob = putBack(level, id, p, at);
			}
		}
		if (mob == null) {
			String name = name(server, id, Tale.string(body, "as", ""));
			mob = TaleCast.spawn(level, instance, role, body, name, at, false);
			if (mob == null) {
				return null;
			}
			String blood = Tale.string(body, "heritage", Tale.string(all.getOrDefault(id, new JsonObject()), "heritage", ""));
			Heritage.Kind kind = blood.isEmpty() ? null : Heritage.Kind.byKey(blood);
			if (kind != null) {
				VillagerHeritage.born(mob, kind, null);
			}
			Person now = people(server).get(id);
			int gen = (now == null ? 0 : now.gen()) + 1;
			mob.setAttached(CHARACTER, new Who(id, gen));
			put(server, id, (now == null ? p : now).withBody(mob.getUUID().toString(), gen, new CompoundTag()));
			return mob;
		}
		// (the name they're known by here: the one they were given, or the one they took)
		mob.setCustomName(Component.literal(name(server, id, Tale.string(body, "as", ""))));
		TaleCast.enlist(level, mob, instance, role, body, at);
		return mob;
	}

	/** {@code id}'s kept body, put into the world at {@code at} as their newest. */
	private static @Nullable Mob putBack(ServerLevel level, String id, Person p, BlockPos at) {
		Entity made = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), p.body()), level,
			EntitySpawnReason.LOAD, e -> {
				e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, e.getYRot(), 0.0F);
				return e;
			});
		if (!(made instanceof Mob mob)) {
			return null;
		}
		int gen = p.gen() + 1;
		mob.setAttached(CHARACTER, new Who(id, gen));
		mob.removeAttached(TaleCast.CAST);
		// (the record first: the load event sees this body as theirs)
		put(level.getServer(), id, p.withBody(mob.getUUID().toString(), gen, new CompoundTag()));
		if (!level.addFreshEntity(mob)) {
			put(level.getServer(), id, p);
			return null;
		}
		return mob;
	}

	/** {@code mob}, if it's the cast's newest body of someone, is kept as it stands (before it goes, or its ground is put away). */
	static void keep(ServerLevel level, Mob mob) {
		Who who = mob.getAttached(CHARACTER);
		if (who == null) {
			return;
		}
		Person p = people(level.getServer()).get(who.id());
		if (p == null || p.dead() || who.gen() != p.gen() || !p.uuid().equals(mob.getUUID().toString())) {
			return;
		}
		TaleCast.Cast cast = mob.getAttached(TaleCast.CAST);
		mob.removeAttached(TaleCast.CAST);
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
		if (mob.saveAsPassenger(out)) {
			put(level.getServer(), who.id(), p.withBody(p.uuid(), p.gen(), out.buildResult()));
		}
		if (cast != null) {
			mob.setAttached(TaleCast.CAST, cast);
		}
	}

	/** ({@link TaleCast}) {@code mob} has joined {@code player}: if they're one of the cast, the world knows whose they are. */
	static void joined(Mob mob, ServerPlayer player) {
		Who who = mob.getAttached(CHARACTER);
		if (who != null && mob.level() instanceof ServerLevel level) {
			Person p = people(level.getServer()).get(who.id());
			if (p != null) {
				put(level.getServer(), who.id(), p.joining(player.getUUID().toString()));
			}
		}
	}

	// ---- their death ------------------------------------------------------------------------------------------------------------

	/** Only a player's hand, a tale's ending, or falling out of the world kills one of the cast; anything else leaves them down. */
	private static boolean allowDeath(LivingEntity entity, DamageSource source, float amount) {
		if (!entity.hasAttached(CHARACTER) || FATAL.contains(entity.getUUID())) {
			return true;
		}
		Entity by = source.getEntity();
		if (by instanceof Player || source.is(DamageTypes.FELL_OUT_OF_WORLD) || source.is(DamageTypes.GENERIC_KILL)) {
			return true;
		}
		entity.setHealth(Math.max(1.0F, entity.getMaxHealth() * 0.1F));
		// (down, not dead: and the bleeding's stopped, so they come round)
		entity.addTag(Downed.BANDAGED_TAG);
		return false;
	}

	/** ({@link Tales}' ending {@code "kills"}) {@code id} dies of the tale: their body if it's about, or the word of it if not. */
	static void kill(ServerLevel level, String id) {
		MinecraftServer server = level.getServer();
		Person p = people(server).get(id);
		if (p == null || p.dead()) {
			return;
		}
		Entity there = loaded(server, p.uuid());
		if (there instanceof LivingEntity body && there.level() instanceof ServerLevel own) {
			FATAL.add(body.getUUID());
			if (body instanceof Mob m) {
				m.setPermanentlyInvulnerable(false);
			}
			body.hurtServer(own, own.damageSources().genericKill(), Float.MAX_VALUE);
			if (body.isAlive()) {
				FATAL.remove(body.getUUID());
				body.discard();
				died(level, id, body.blockPosition());
			}
			return;
		}
		died(level, id, null);
	}

	/** {@code id} is dead: their tales close, their home town speaks of it to those who knew them, and they're buried at home. */
	private static void died(ServerLevel level, String id, @Nullable BlockPos where) {
		MinecraftServer server = level.getServer();
		Person p = people(server).get(id);
		if (p == null || p.dead()) {
			return;
		}
		Faction home = p.home() >= 0 ? Factions.get(server, p.home()) : null;
		BlockPos grave = home == null ? null : grave(Factions.level(server), home, p.name());
		put(server, id, p.dying(grave == null ? 0L : grave.asLong()));
		Tales.castGone(server, id, p.uuid());
		for (String uuid : p.met()) {
			ServerPlayer known = server.getPlayerList().getPlayer(UUID.fromString(uuid));
			if (known == null || home == null) {
				continue;
			}
			int n = level.getRandom().nextInt(LINES);
			List<Component> lines = new ArrayList<>();
			lines.add(Component.translatable("character.jaymoskingdoms.dead." + n, p.name()));
			if (grave != null) {
				lines.add(Component.translatable("character.jaymoskingdoms.buried", p.name(), home.name()));
			}
			Overheard.townTalk(known, home.id(), lines, true);
		}
	}

	/** A mound with a stone at its head, the name on it, a little way out from {@code home}'s seat. Null if there's no ground for it. */
	private static @Nullable BlockPos grave(ServerLevel level, Faction home, String name) {
		RandomSource random = level.getRandom();
		BlockPos seat = home.seat();
		for (int tries = 0; tries < 8; tries++) {
			double angle = random.nextDouble() * Math.PI * 2;
			int dist = GRAVE_LEAST + random.nextInt(GRAVE_MOST - GRAVE_LEAST + 1);
			int x = seat.getX() + (int)Math.round(Math.cos(angle) * dist), z = seat.getZ() + (int)Math.round(Math.sin(angle) * dist);
			level.getChunk(x >> 4, z >> 4);
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
			BlockPos head = top.north();
			if (!level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP) || !level.getFluidState(top).isEmpty()
				|| !level.getBlockState(top).canBeReplaced() || !level.getBlockState(head).canBeReplaced()
				|| !level.getBlockState(head.below()).isFaceSturdy(level, head.below(), Direction.UP)) {
				continue;
			}
			level.setBlockAndUpdate(top, Graves.GRAVE.defaultBlockState());
			level.setBlockAndUpdate(head, com.jaymoskingdoms.graveyard.init.TGBlocks.GRAVESTONE.get().defaultBlockState()
				.setValue(com.jaymoskingdoms.graveyard.blocks.GravestoneBlock.FACING, Direction.SOUTH));
			if (level.getBlockEntity(head) instanceof com.jaymoskingdoms.graveyard.blockentities.GravestoneBlockEntity stone) {
				List<Component> lines = List.of(Component.empty(), Component.literal(name), Component.empty(), Component.empty());
				stone.setText(new SignText(lines, lines, net.minecraft.world.item.DyeColor.BLACK, false));
			}
			return top;
		}
		return null;
	}

	// ---- with you -----------------------------------------------------------------------------------------------------------------

	/**
	 * ({@link Tales}) {@code player} took on a tale ({@code how} "took"), or one ended ("done", or "badly"): each of the cast
	 * who goes with them and is near says a word of their own about it.
	 */
	static void remark(ServerPlayer player, String how) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		for (Mob m : Bonds.companions(player, REMARK_RANGE)) {
			Who who = m.getAttached(CHARACTER);
			if (who != null) {
				Speech.tell(level, m, player, Component.translatable("character.jaymoskingdoms." + who.id() + "." + how + "." + level.getRandom().nextInt(LINES),
					Recollections.nameTo(player, m)), Speech.WHITE);
			}
		}
	}

	/** Whether {@code m} is one of the cast, and who. */
	static @Nullable String id(Entity m) {
		Who who = m.getAttached(CHARACTER);
		return who == null ? null : who.id();
	}
}
