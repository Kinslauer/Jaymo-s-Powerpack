package com.jaymoskingdoms;

import com.jaymoskingdoms.world.animals.Breeds;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * What the wayfarers who live with you do for you (Andy's picks: "professions give help, not trades"; docs/TravellerNPCs-Plan.md,
 * patch 3). Each helps only their host, while they live with them ({@link Wayfarers#STAYING}), and not if wary of them.
 * <ul>
 * <li><b>The Champion</b> (Bertrand): while he lives with you and is home, no monster comes out of the dark anywhere on your
 * home: the ground round all of that Home's landmarks, and {@link #WARD_MARGIN} more (Andy: "a non magic version of
 * wards", "same as the mage ward"). Not raids, hordes or bosses, which the natural spawner never brings; and it fails
 * while he is away, downed or dead, or while a raid is on the home ({@link #turnsAway}).</li>
 * <li><b>The Nurse</b> (Maud): "Could you see to me?" on the hail wheel: she heals you, every part (Jaymo's Powers'
 * wounds, set bones) and takes away what ails you (the harmful effects of the base game), once a day
 * ({@link #TREAT_EVERY}).</li>
 * <li><b>The Explorer</b> (Corwin): "Know any places worth seeing?": he names a place you've not been pointed to, a kind of
 * land ({@link #BIOMES}) or a building of the old world ({@link #STRUCTURES}), says how far and which way, and pins it
 * on your journal map (Andy: "an exact pin on the journal map, and the spoken directions"). The pin goes once you
 * reach it ({@link #REACHED}). Once a day.</li>
 * <li><b>The Guide</b> (Rosamund): "Teach me something": she tells you one of the story's hints (the loading-screen
 * tips that teach the mods), a new one each time she can.</li>
 * </ul>
 */
public final class WayfarerHelp {
	// ===== the knobs ================================================================================================
	/** How far past the outermost of a Home's landmarks the Champion's ward reaches (blocks). */
	static final int WARD_MARGIN = 16;
	/** How far from their Home landmark a landmark counts as that Home's (blocks). */
	static final double HOME_REACH = Wayfarers.LIFE_RANGE;
	/** How long between two treatments, and two places named, for one player (ticks). */
	static final long TREAT_EVERY = 24000L, EXPLORE_EVERY = 24000L;
	/** How far the Explorer looks for a building (chunks) and a kind of land (blocks). */
	static final int STRUCTURE_REACH = 100, BIOME_REACH = 3200;
	/** How near a pin you must come for it to be reached (blocks), and how often that's looked at (ticks). */
	static final double REACHED = 48.0;
	static final int REACHED_EVERY = 100;
	/** Lines each kind of help has ({@code wayfarer.jaymoskingdoms.help.<what>.<n>}). */
	static final int LINES = 3;
	// ================================================================================================================

	/** The buildings the Explorer knows of (the base game's). */
	static final List<String> STRUCTURES = List.of("village_plains", "village_desert", "village_savanna", "village_snowy", "village_taiga",
		"desert_pyramid", "jungle_pyramid", "swamp_hut", "igloo", "pillager_outpost", "mansion", "monument", "trail_ruins", "ancient_city",
		"trial_chambers", "ruined_portal");
	/** The kinds of land the Explorer knows of (the base game's). */
	static final List<String> BIOMES = List.of("cherry_grove", "mushroom_fields", "badlands", "ice_spikes", "bamboo_jungle", "flower_forest",
		"pale_garden", "mangrove_swamp", "sunflower_plains", "meadow");

	/** A place the Explorer pinned for a player: by "structure:village_plains" or "biome:meadow", its spot. Saved, kept through death. */
	static final AttachmentType<Map<String, Long>> PINS = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_pins"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());
	/** Every place the Explorer has named to a player (pinned or reached), so he names new ones. Saved, kept through death. */
	static final AttachmentType<List<String>> NAMED = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_named"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	/** The Champions' wards this second: where each holds (x and z; any height). */
	private static final List<AABB> WARDS = new ArrayList<>();
	/** "player|help" → when it was last given (game time). */
	private static final Map<String, Long> GIVEN = new HashMap<>();
	/** The story hints the Guide has told each player, so she tells new ones. Not kept. */
	private static final Map<UUID, List<Integer>> TOLD = new HashMap<>();
	private static int hints = -1;

	/** The help each calling gives on the hail wheel. */
	enum Help {
		TREAT("nurse"), EXPLORE("explorer"), TEACH("guide"),
		/** The Necromancer's: the body lying near her brought back ({@link WayfarerNecromancer#raise}). */
		RAISE("necromancer"),
		/** The Dog Whisperer's and the Cat Fanatic's: where a breed you lack lives ({@link WayfarerBreeds#find}), and a pup or kitten trained ({@link WayfarerBreeds#train}). */
		BREED("dog_whisperer", "cat_fanatic"), TRAIN("dog_whisperer", "cat_fanatic"),
		/** (patch 8) The Mender's gear mended, the Storyteller's tale, the Hunter's hunt with you ({@link WayfarerCallings}). */
		MEND("mender"), TALE("storyteller"), HUNT("hunter");

		final List<String> callings;

		Help(String... callings) {
			this.callings = List.of(callings);
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	private WayfarerHelp() {
	}

	static void clear() {
		WARDS.clear();
		GIVEN.clear();
		TOLD.clear();
	}

	// ---- the Champion's ward ---------------------------------------------------------------------------------------

	/** (each second, from {@link Wayfarers}) Where the Champions' wards hold now. */
	static void refresh(ServerLevel level) {
		WARDS.clear();
		for (Map.Entry<String, Wayfarers.Stay> e : Wayfarers.stays(level).entrySet()) {
			Wayfarers.Wayfarer w = Wayfarers.byId(e.getKey());
			Wayfarers.Stay s = e.getValue();
			UUID host = Wayfarers.hostId(s);
			UUID body = s.bodyId();
			if (w == null || !"champion".equals(w.calling()) || s.state() != Wayfarers.STAYING || host == null || body == null) {
				continue;
			}
			if (!(level.getEntity(body) instanceof Villager champion) || !champion.isAlive() || Downed.isDowned(champion)) {
				continue;
			}
			AABB ward = home(level, host, s.home());
			if (ward == null || !ward.contains(champion.getX(), ward.minY + 1.0, champion.getZ())) {
				// (away from home)
				continue;
			}
			if (level.getRaidAt(s.home()) != null) {
				// (a raid on the home: the ward fails while it lasts)
				continue;
			}
			WARDS.add(ward);
		}
	}

	/** The ground of {@code host}'s home round their Home landmark at {@code home}: all its landmarks, and {@link #WARD_MARGIN} more. */
	static @Nullable AABB home(ServerLevel level, UUID host, BlockPos home) {
		List<Landmarks.Mark> marks = Landmarks.owned(level, host, home, HOME_REACH, null);
		if (marks.isEmpty()) {
			return null;
		}
		int minX = home.getX(), maxX = home.getX(), minZ = home.getZ(), maxZ = home.getZ();
		for (Landmarks.Mark m : marks) {
			minX = Math.min(minX, m.pos().getX());
			maxX = Math.max(maxX, m.pos().getX());
			minZ = Math.min(minZ, m.pos().getZ());
			maxZ = Math.max(maxZ, m.pos().getZ());
		}
		return new AABB(minX - WARD_MARGIN, level.getMinY(), minZ - WARD_MARGIN, maxX + WARD_MARGIN + 1, level.getMaxY() + 1, maxZ + WARD_MARGIN + 1);
	}

	/** (the natural spawner) A monster coming out of the dark on a Champion's home doesn't. */
	public static boolean turnsAway(ServerLevel level, Entity entity) {
		if (WARDS.isEmpty() || !(entity instanceof Enemy) || level != Factions.level(level.getServer())) {
			return false;
		}
		for (AABB ward : WARDS) {
			if (ward.contains(entity.getX(), ward.minY + 1.0, entity.getZ())) {
				return true;
			}
		}
		return false;
	}

	// ---- the hail wheel ---------------------------------------------------------------------------------------------

	/** The help {@code mob} gives {@code player} on the hail wheel (none, one or two): a wayfarer of that calling living with them. */
	static List<Help> offered(ServerPlayer player, Mob mob) {
		if (!Wayfarers.is(mob) || !(mob.level() instanceof ServerLevel level) || level != Factions.level(level.getServer())) {
			return List.of();
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(mob);
		Wayfarers.Stay s = w == null ? null : Wayfarers.stays(level).get(w.id());
		if (s == null || s.state() != Wayfarers.STAYING || !mob.getUUID().equals(s.bodyId()) || !player.getUUID().equals(Wayfarers.hostId(s))) {
			return List.of();
		}
		List<Help> out = new ArrayList<>();
		for (Help h : Help.values()) {
			if (h.callings.contains(w.calling())) {
				out.add(h);
			}
		}
		return out;
	}

	/** {@code player} asks {@code mob} for their help. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob, Help help) {
		if (!offered(player, mob).contains(help) || !(mob instanceof Villager v)) {
			return;
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(v);
		if (w == null) {
			return;
		}
		if (Introductions.wary(player, v) || Recollections.rememberer(v) && Recollections.refuses(v, player)) {
			Wayfarers.sayTo(level, v, player, w, "refuse", Wayfarers.REFUSE);
			return;
		}
		v.getLookControl().setLookAt(player);
		switch (help) {
			case TREAT -> treat(level, player, v);
			case EXPLORE -> explore(level, player, v);
			case TEACH -> teach(level, player, v);
			case RAISE -> WayfarerNecromancer.raise(level, player, v);
			case BREED -> WayfarerBreeds.find(level, player, v, w);
			case TRAIN -> WayfarerBreeds.train(level, player, v, w);
			case MEND -> WayfarerCallings.mend(level, player, v);
			case TALE -> WayfarerCallings.tale(level, player, v);
			case HUNT -> WayfarerCallings.hunt(level, player, v, w);
		}
	}

	static void line(ServerLevel level, Villager v, ServerPlayer player, String moment, Object... args) {
		Speech.sayTo(level, v, player, Component.translatable(Wayfarers.helpKey(v, moment) + "." + level.getRandom().nextInt(LINES), args),
			Speech.WHITE);
	}

	/** Not yet: given less than {@code every} ago. Otherwise marks it given now. */
	static boolean tooSoon(ServerLevel level, ServerPlayer player, Help help, long every) {
		String key = player.getUUID() + "|" + help.key();
		long now = level.getGameTime();
		Long was = GIVEN.get(key);
		if (was != null && now - was < every) {
			return true;
		}
		GIVEN.put(key, now);
		return false;
	}

	// ---- the Nurse ------------------------------------------------------------------------------------------------

	private static void treat(ServerLevel level, ServerPlayer player, Villager nurse) {
		List<Holder<MobEffect>> ails = new ArrayList<>();
		for (MobEffectInstance e : player.getActiveEffects()) {
			Holder<MobEffect> effect = e.getEffect();
			if (effect.value().getCategory() == MobEffectCategory.HARMFUL
				&& effect.unwrapKey().map(k -> k.identifier().getNamespace().equals("minecraft")).orElse(false)) {
				ails.add(effect);
			}
		}
		if (tooSoon(level, player, Help.TREAT, TREAT_EVERY)) {
			line(level, nurse, player, "treat.later");
			return;
		}
		boolean mended = PowersCompat.setBones(player);
		mended |= PowersCompat.healEveryPart(player, player.getMaxHealth()) > 0.0F;
		mended |= player.getHealth() < player.getMaxHealth() || !ails.isEmpty();
		if (!mended) {
			// nothing to see to: the day isn't spent
			GIVEN.remove(player.getUUID() + "|" + Help.TREAT.key());
			line(level, nurse, player, "treat.well");
			return;
		}
		player.setHealth(player.getMaxHealth());
		for (Holder<MobEffect> effect : ails) {
			player.removeEffect(effect);
		}
		level.sendParticles(ParticleTypes.HEART, player.getX(), player.getEyeY() + 0.3, player.getZ(), 5, 0.4, 0.3, 0.4, 0.0);
		level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.8F, 1.1F);
		line(level, nurse, player, "treat.done");
	}

	// ---- the Explorer ---------------------------------------------------------------------------------------------

	private static void explore(ServerLevel level, ServerPlayer player, Villager explorer) {
		if (tooSoon(level, player, Help.EXPLORE, EXPLORE_EVERY)) {
			line(level, explorer, player, "explore.later");
			return;
		}
		List<String> named = player.getAttachedOrElse(NAMED, List.of());
		List<String> fresh = new ArrayList<>();
		for (String s : STRUCTURES) {
			fresh.add("structure:" + s);
		}
		for (String b : BIOMES) {
			fresh.add("biome:" + b);
		}
		fresh.removeAll(named);
		java.util.Collections.shuffle(fresh, new java.util.Random(level.getRandom().nextLong()));
		// (a few tries: a place may not be within reach of here at all)
		for (int i = 0; i < Math.min(3, fresh.size()); i++) {
			String key = fresh.get(i);
			BlockPos at = find(level, player.blockPosition(), key);
			if (at == null) {
				continue;
			}
			List<String> now = new ArrayList<>(named);
			now.add(key);
			player.setAttached(NAMED, List.copyOf(now));
			Map<String, Long> pins = new HashMap<>(player.getAttachedOrElse(PINS, Map.of()));
			pins.put(key, at.asLong());
			player.setAttached(PINS, Map.copyOf(pins));
			int far = (int) (Math.round(Math.sqrt(at.distSqr(player.blockPosition())) / 50.0) * 50);
			line(level, explorer, player, "explore.found", place(key), Math.max(50, far),
				com.jaymoskingdoms.disasters.Storms.direction(player.getX(), player.getZ(), at.getX(), at.getZ()));
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
			return;
		}
		// nothing found: the day isn't spent
		GIVEN.remove(player.getUUID() + "|" + Help.EXPLORE.key());
		line(level, explorer, player, "explore.none");
	}

	/** Not given after all (nothing to give): the day isn't spent. */
	static void ungiven(ServerPlayer player, Help help) {
		GIVEN.remove(player.getUUID() + "|" + help.key());
	}

	/** {@code player} has {@code key} pinned on their journal map at {@code at}. */
	static void pin(ServerPlayer player, String key, BlockPos at) {
		Map<String, Long> pins = new HashMap<>(player.getAttachedOrElse(PINS, Map.of()));
		pins.put(key, at.asLong());
		player.setAttached(PINS, Map.copyOf(pins));
	}

	/**
	 * The nearest place of {@code key} to {@code from}, or null: "structure:village_plains", "biome:meadow", or a tag of either
	 * ("structure_tag:village", "biome_tag:is_jungle").
	 */
	static @Nullable BlockPos find(ServerLevel level, BlockPos from, String key) {
		// (the pack's Better Ocean Monuments stops the base game's monuments; its own are on the monument maps' tag)
		if (key.equals("structure:monument")) {
			key = "structure_tag:on_ocean_monument_maps";
		}
		String id = key.substring(key.indexOf(':') + 1);
		if (key.startsWith("structure_tag:")) {
			Optional<HolderSet.Named<Structure>> tag = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
				.get(net.minecraft.tags.TagKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace(id)));
			if (tag.isEmpty()) {
				return null;
			}
			Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator().findNearestMapStructure(level, tag.get(), from, STRUCTURE_REACH, false);
			return found == null ? null : found.getFirst();
		}
		if (key.startsWith("biome_tag:")) {
			net.minecraft.tags.TagKey<Biome> tag = net.minecraft.tags.TagKey.create(Registries.BIOME, Identifier.withDefaultNamespace(id));
			Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(h -> h.is(tag), from, BIOME_REACH, 32, 64);
			return found == null ? null : found.getFirst();
		}
		if (key.startsWith("structure:")) {
			Optional<Holder.Reference<Structure>> holder = level.registryAccess().lookupOrThrow(Registries.STRUCTURE)
				.get(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace(id)));
			if (holder.isEmpty()) {
				return null;
			}
			Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
				.findNearestMapStructure(level, HolderSet.direct(holder.get()), from, STRUCTURE_REACH, false);
			return found == null ? null : found.getFirst();
		}
		ResourceKey<Biome> biome = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(id));
		Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(h -> h.is(biome), from, BIOME_REACH, 32, 64);
		return found == null ? null : found.getFirst();
	}

	/** What a place is called ("a cherry grove", "a desert temple"; a breed's pin: "where Ashen dogs live"). */
	static Component place(String key) {
		if (key.startsWith("breed:")) {
			String breed = key.substring("breed:".length());
			return Component.translatable("wayfarer.jaymoskingdoms.place.breed_" + Breeds.kind(breed), Breeds.name(breed));
		}
		return Component.translatable("wayfarer.jaymoskingdoms.place." + key.replace(':', '.'));
	}

	/** (every {@link #REACHED_EVERY} ticks) The pins {@code player} has come to are taken off the map. */
	static void reached(ServerPlayer player) {
		Map<String, Long> pins = player.getAttachedOrElse(PINS, Map.of());
		if (pins.isEmpty() || player.level() != Factions.level(player.level().getServer())) {
			return;
		}
		Map<String, Long> left = new HashMap<>(pins);
		// (on the ground near it, whatever the height: a pin may be on a hill or down in a valley)
		left.values().removeIf(at -> {
			BlockPos p = BlockPos.of(at);
			double dx = p.getX() + 0.5 - player.getX(), dz = p.getZ() + 0.5 - player.getZ();
			return dx * dx + dz * dz < REACHED * REACHED;
		});
		if (left.size() != pins.size()) {
			if (left.isEmpty()) {
				player.removeAttached(PINS);
			} else {
				player.setAttached(PINS, Map.copyOf(left));
			}
		}
	}

	/** The pins, as the journal shows them: each a place to go, with the Explorer's name, on the map. */
	static List<Journal.Entry> journal(ServerPlayer player) {
		List<Journal.Entry> out = new ArrayList<>();
		for (Map.Entry<String, Long> e : player.getAttachedOrElse(PINS, Map.<String, Long>of()).entrySet()) {
			Component where = place(e.getKey());
			out.add(new Journal.Entry(false, false, Component.translatable("journal.jaymoskingdoms.wayfarer_pin.title", where),
				Component.translatable(e.getKey().startsWith("breed:") ? "journal.jaymoskingdoms.wayfarer_pin.by_" + Breeds.kind(e.getKey().substring(6))
					: "journal.jaymoskingdoms.wayfarer_pin.by"), Component.translatable("journal.jaymoskingdoms.wayfarer_pin.text", where),
				Component.translatable("journal.jaymoskingdoms.wayfarer_pin.objective"), Optional.of(BlockPos.of(e.getValue()))));
		}
		return out;
	}

	// ---- the Guide ------------------------------------------------------------------------------------------------

	private static void teach(ServerLevel level, ServerPlayer player, Villager guide) {
		int count = hints();
		List<Integer> told = TOLD.computeIfAbsent(player.getUUID(), id -> new ArrayList<>());
		if (told.size() >= count) {
			told.clear();
		}
		int n;
		int tries = 0;
		do {
			n = 1 + level.getRandom().nextInt(count);
		} while ((told.contains(n) || !known(n)) && ++tries < 50);
		told.add(n);
		line(level, guide, player, "teach", Component.translatable("gui.jaymoskingdoms.story.hint." + n));
	}

	/** How many story hints there are: counted from the language when it has them, else the count the story screen deals. */
	private static int hints() {
		if (hints < 0) {
			Language language = Language.getInstance();
			int n = 0;
			while (language.has("gui.jaymoskingdoms.story.hint." + (n + 1)) || language.has("gui.jaymoskingdoms.story.hint." + (n + 2))) {
				n++;
			}
			hints = n > 0 ? n : 414;
		}
		return hints;
	}

	/** Hint {@code n} has a line (always so where the language has none of them to check). */
	private static boolean known(int n) {
		Language language = Language.getInstance();
		return language.has("gui.jaymoskingdoms.story.hint." + n) || !language.has("gui.jaymoskingdoms.story.hint.1");
	}
}
