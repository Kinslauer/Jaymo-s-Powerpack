package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.player.gear.WornRelics;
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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's field-battle picks a1-a2, 2026-12-19) What a field battle leaves behind once it's over.
 * <ul>
 * <li><b>The field</b> (a1) stays as it ended: the dead and the downed where they fell (Kitchen bodies, rotting on their
 * own clock, the looters and bearers coming for them as for any), the stakes, mantlets and banks of its works, and any
 * engine left standing. After {@link #OLD_AFTER} it's an <b>old battlefield</b> ({@link WornRelics.OldBattlefield}):
 * patches of trampled earth and gravel along where the lines met, more of them the more fell, with finds under them to
 * brush up (bones, arrowheads, nails of mail, worn armour) and its echo for the soul fire lantern ({@link Echoes}). It
 * turns while nobody is looking at it.</li>
 * <li><b>Songs</b> (a2): the word of every battle already goes round the roads and the town boards ({@link RoadWord}).
 * The big ones (a great war's, or {@link #BIG_FELL} or more fallen) are sung of too: for {@link #SONG_LIFE} after, a
 * tavern's bard within {@link #SONG_REACH} sometimes sings it over their tune, verse by verse, naming who won, who lost,
 * where, and the player who did most there.</li>
 * </ul>
 */
final class FieldLegacy {
	/** A field turns into an old battlefield this long after it was fought. */
	static final long OLD_AFTER = 3L * 24000L;
	/** Patches of it: one, and one more per this many fallen, up to this many; this far apart along the lines. */
	static final int FELL_PER_PATCH = 6, PATCHES_MOST = 6;
	static final double PATCH_APART = 9.0, PATCH_JITTER = 6.0;
	/** Sung of: a great war's, or this many fallen; for this long; by bards this near. */
	static final int BIG_FELL = 12;
	static final long SONG_LIFE = 10L * 24000L;
	static final double SONG_REACH = 2000.0;
	/** A bard sings of one this often when a song starts; its verses: the first this long in, then this far apart. */
	static final float SING_CHANCE = 0.5F;
	static final long VERSE_FIRST = 100L, VERSE_GAP = 240L;
	static final int VERSES = 4;
	/** The town it's named for, if one is this near. */
	static final double NEAR_TOWN = 600.0;
	/** At most this many kept. */
	static final int MOST = 64;

	/** A field fought: where and which way, when, what kind (its word's), who won and lost, how many fell, a great war's, its hero, its town, turned old yet. */
	record Field(BlockPos at, float yaw, long when, String what, String winner, String loser, int fell, boolean great, String hero, String near,
		boolean old) {
		static final Codec<Field> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("at").forGetter(Field::at),
			Codec.FLOAT.fieldOf("yaw").forGetter(Field::yaw),
			Codec.LONG.fieldOf("when").forGetter(Field::when),
			Codec.STRING.fieldOf("what").forGetter(Field::what),
			Codec.STRING.fieldOf("winner").forGetter(Field::winner),
			Codec.STRING.fieldOf("loser").forGetter(Field::loser),
			Codec.INT.fieldOf("fell").forGetter(Field::fell),
			Codec.BOOL.fieldOf("great").forGetter(Field::great),
			Codec.STRING.optionalFieldOf("hero", "").forGetter(Field::hero),
			Codec.STRING.optionalFieldOf("near", "").forGetter(Field::near),
			Codec.BOOL.fieldOf("old").forGetter(Field::old)
		).apply(i, Field::new));

		boolean big() {
			return this.great || this.fell >= BIG_FELL;
		}
	}

	/** On the Overworld: the fields fought, oldest first. Saved. */
	static final AttachmentType<List<Field>> FIELDS = AttachmentRegistry.create(JaymosKingdoms.id("field_legacy"),
		builder -> builder.persistent(Field.CODEC.listOf()));

	/** A bard singing of a field: which (its time), the next verse, when. */
	private record Singing(long field, int verse, long at) {
	}

	private static final Map<UUID, Singing> SINGING = new HashMap<>();

	private FieldLegacy() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FieldLegacy::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SINGING.clear());
	}

	/** (FieldBattles.decide) Battle {@code b} won by host {@code winner}: remembered. */
	static void record(ServerLevel level, FieldBattles.Battle b, int winner, String won, String lost, int fell, @Nullable String hero) {
		MinecraftServer server = level.getServer();
		ServerLevel overworld = Factions.level(server);
		if (level != overworld) {
			return;
		}
		Faction town = Tales.nearest(server, b.field, null, false);
		String near = town != null && Math.sqrt(town.seat().distSqr(b.field)) <= NEAR_TOWN ? town.name() : "";
		String what = FieldMusters.word(b, winner);
		List<Field> all = new ArrayList<>(overworld.getAttachedOrElse(FIELDS, List.of()));
		all.add(new Field(b.field.immutable(), b.yaw, overworld.getGameTime(), what, won, lost, fell, b.great(), hero == null ? "" : hero, near, false));
		while (all.size() > MOST) {
			all.removeFirst();
		}
		overworld.setAttached(FIELDS, List.copyOf(all));
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 20 == 7 && !SINGING.isEmpty()) {
			verses(level, now);
		}
		if (now % 200 != 77) {
			return;
		}
		List<Field> all = level.getAttachedOrElse(FIELDS, List.of());
		if (all.isEmpty()) {
			return;
		}
		List<Field> next = new ArrayList<>();
		boolean changed = false;
		for (Field f : all) {
			long age = now - f.when();
			if (f.old() && age > SONG_LIFE) {
				// (turned and sung out: the ground and the word keep it now)
				changed = true;
				continue;
			}
			if (!f.old() && age >= OLD_AFTER) {
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, f.at());
				if (level.isPositionEntityTicking(ground) && !Board.inPlainView(level, ground)) {
					turn(level, f);
					f = new Field(f.at(), f.yaw(), f.when(), f.what(), f.winner(), f.loser(), f.fell(), f.great(), f.hero(), f.near(), true);
					changed = true;
				}
			}
			next.add(f);
		}
		if (changed) {
			level.setAttached(FIELDS, List.copyOf(next));
		}
	}

	/** (a1) {@code f}'s ground turned old battlefield: trampled patches along where the lines met, finds under them. */
	private static void turn(ServerLevel level, Field f) {
		RandomSource random = level.getRandom();
		int patches = Mth.clamp(1 + f.fell() / FELL_PER_PATCH, 1, PATCHES_MOST);
		Vec3 ahead = Formations.facing(f.yaw()), right = new Vec3(-ahead.z, 0.0, ahead.x);
		Vec3 middle = Vec3.atBottomCenterOf(f.at());
		WornRelics.OldBattlefield feature = new WornRelics.OldBattlefield();
		int placed = 0;
		for (int i = 0; i < patches; i++) {
			Vec3 spot = middle.add(right.scale((i - (patches - 1) / 2.0) * PATCH_APART))
				.add(ahead.scale((random.nextDouble() - 0.5) * 2.0 * PATCH_JITTER));
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(spot));
			if (!level.isPositionEntityTicking(top)) {
				continue;
			}
			if (feature.place(level, level.getChunkSource().getGenerator(), random, top.below())) {
				placed++;
			}
		}
		JaymosKingdoms.LOGGER.info("[field] the field at {} ({} v {}) is an old battlefield now: {} of {} patches", f.at(), f.winner(), f.loser(), placed, patches);
	}

	/** (Bards.play) {@code bard} starts a song, playing till {@code until}: now and then they sing a big battle of late over it. */
	static void sing(ServerLevel level, Villager bard, long until) {
		long now = level.getGameTime();
		if (level != Factions.level(level.getServer()) || level.getRandom().nextFloat() >= SING_CHANCE
			|| until - now < VERSE_FIRST + VERSE_GAP * (VERSES - 1)) {
			return;
		}
		List<Field> big = new ArrayList<>();
		for (Field f : level.getAttachedOrElse(FIELDS, List.<Field>of())) {
			if (f.big() && now - f.when() <= SONG_LIFE && f.at().distSqr(bard.blockPosition()) <= SONG_REACH * SONG_REACH) {
				big.add(f);
			}
		}
		if (big.isEmpty()) {
			return;
		}
		Field f = big.get(level.getRandom().nextInt(big.size()));
		SINGING.put(bard.getUUID(), new Singing(f.when(), 0, now + VERSE_FIRST));
	}

	private static void verses(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Singing>> it = SINGING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Singing> e = it.next();
			Singing s = e.getValue();
			if (now < s.at()) {
				continue;
			}
			Entity found = level.getEntity(e.getKey());
			Field f = field(level, s.field());
			if (!(found instanceof Villager bard) || !bard.isAlive() || !Bards.holdsLute(bard) || f == null) {
				it.remove();
				continue;
			}
			Speech.say(level, bard, verse(f, s.verse()), Speech.GOLD, Bards.HEAR);
			if (s.verse() + 1 >= VERSES) {
				it.remove();
			} else {
				e.setValue(new Singing(s.field(), s.verse() + 1, now + VERSE_GAP));
			}
		}
	}

	private static @Nullable Field field(ServerLevel level, long when) {
		for (Field f : level.getAttachedOrElse(FIELDS, List.<Field>of())) {
			if (f.when() == when) {
				return f;
			}
		}
		return null;
	}

	/** Verse {@code n} of the song of {@code f}: {@code song.jaymoskingdoms.field.<kind>.<n>}, the third naming its hero if it has one. */
	static Component verse(Field f, int n) {
		String kind = f.what().startsWith("horde_") ? f.what() : f.what().startsWith("rising_") ? f.what() : "battle";
		Component place = f.near().isEmpty() ? Component.translatable("song.jaymoskingdoms.field.open") : Component.translatable("song.jaymoskingdoms.field.near",
			f.near());
		String key = "song.jaymoskingdoms.field." + kind + "." + n;
		if (n == 2 && !f.hero().isEmpty()) {
			key = "song.jaymoskingdoms.field.hero";
		}
		return Component.translatable(key, f.winner(), f.loser(), place, Integer.toString(f.fell()), f.hero());
	}
}
