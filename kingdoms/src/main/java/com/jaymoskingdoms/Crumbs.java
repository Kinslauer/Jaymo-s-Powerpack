package com.jaymoskingdoms;

import com.jaymoskingdoms.world.hunters.Bestiary;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * The journal's People, Places and Secrets pages (Andy's pick B7, after Fable's stories pieced together like crumbs). They
 * hold only what you've learned: a letter found on the dead tells you who they had at home and where, a private paper
 * tells you who someone loves or loathes, a wanted notice tells you an outlaw's habits. Nothing says a line was added; you
 * find it the next time you open the book. The people whose names you know ({@link JournalLog#PEOPLE}) and the places
 * you've walked into ({@link JournalLog#PLACES}) are listed there too.
 */
public final class Crumbs {
	/**
	 * The pages. {@link #BESTIARY} is written fresh each time the journal opens, never kept as notes: the fish log Jaymo's
	 * Powers keeps (when it's loaded) and the beasts you've learned of ({@link Bestiary#journalNotes}).
	 */
	public static final int PEOPLE = 0, PLACES = 1, SECRETS = 2, BESTIARY = 3;
	/** The most notes kept (the oldest go first), and the most lines under one. */
	static final int MOST_NOTES = 150, MOST_LINES = 12;

	/**
	 * One subject on a page: which page, its key (a person's UUID, "town:" and a settlement's id, a paper's id...), what
	 * it's called, what you've learned of it (oldest first), the day last written to, and where it is if that's known.
	 */
	public record Note(int tab, String key, Component name, List<Component> lines, long day, Optional<BlockPos> pos) {
		static final Codec<Note> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("tab").forGetter(Note::tab),
			Codec.STRING.fieldOf("key").forGetter(Note::key),
			ComponentSerialization.CODEC.fieldOf("name").forGetter(Note::name),
			ComponentSerialization.CODEC.listOf().fieldOf("lines").forGetter(Note::lines),
			Codec.LONG.fieldOf("day").forGetter(Note::day),
			BlockPos.CODEC.optionalFieldOf("pos").forGetter(Note::pos)).apply(i, Note::new));
	}

	/** On a player: their notes, the last written to first. Saved, kept through death. */
	static final AttachmentType<List<Note>> NOTES = AttachmentRegistry.create(JaymosKingdoms.id("journal_crumbs"),
		builder -> builder.persistent(Note.CODEC.listOf()).copyOnDeath());

	/** Server to player: the four pages, sent with the journal. */
	public record Sync(List<Note> notes) implements CustomPacketPayload {
		public static final Type<Sync> TYPE = new Type<>(JaymosKingdoms.id("journal_crumbs"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Sync> CODEC = CustomPacketPayload.codec(Sync::write, Sync::read);
		public static final Sync EMPTY = new Sync(List.of());

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(notes.size());
			for (Note n : notes) {
				buf.writeVarInt(n.tab());
				buf.writeUtf(n.key());
				ComponentSerialization.STREAM_CODEC.encode(buf, n.name());
				buf.writeVarInt(n.lines().size());
				for (Component line : n.lines()) {
					ComponentSerialization.STREAM_CODEC.encode(buf, line);
				}
				buf.writeVarLong(n.day());
				buf.writeBoolean(n.pos().isPresent());
				n.pos().ifPresent(buf::writeBlockPos);
			}
		}

		private static Sync read(RegistryFriendlyByteBuf buf) {
			List<Note> notes = new ArrayList<>();
			for (int n = buf.readVarInt(); n > 0; n--) {
				int tab = buf.readVarInt();
				String key = buf.readUtf();
				Component name = ComponentSerialization.STREAM_CODEC.decode(buf);
				List<Component> lines = new ArrayList<>();
				for (int l = buf.readVarInt(); l > 0; l--) {
					lines.add(ComponentSerialization.STREAM_CODEC.decode(buf));
				}
				long day = buf.readVarLong();
				Optional<BlockPos> pos = buf.readBoolean() ? Optional.of(buf.readBlockPos()) : Optional.empty();
				notes.add(new Note(tab, key, name, lines, day, pos));
			}
			return new Sync(notes);
		}

		@Override
		public Type<Sync> type() {
			return TYPE;
		}
	}

	private Crumbs() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Sync.TYPE, Sync.CODEC);
	}

	/**
	 * {@code player} has learned {@code line} of {@code name} (on page {@code tab}, under {@code key}): it goes in their
	 * journal, quietly, unless it's there already. {@code pos}: where it is, if that's known (kept once known). Public for
	 * Jaymo's Powers (a demon master's parting words, under his name).
	 */
	public static void note(ServerPlayer player, int tab, String key, Component name, Component line, @Nullable BlockPos pos) {
		List<Note> notes = new ArrayList<>(player.getAttachedOrElse(NOTES, List.of()));
		long day = player.level().getGameTime() / 24000L;
		Note was = null;
		int at = -1;
		for (int i = 0; i < notes.size(); i++) {
			Note n = notes.get(i);
			if (n.tab() == tab && n.key().equals(key)) {
				was = n;
				at = i;
				break;
			}
		}
		List<Component> lines = new ArrayList<>(was == null ? List.of() : was.lines());
		boolean known = false;
		for (Component l : lines) {
			// (the same words with the same names: a translation's text can't be compared here, the server has none)
			if (l.equals(line)) {
				known = true;
				break;
			}
		}
		Optional<BlockPos> where = pos != null ? Optional.of(pos.immutable()) : was == null ? Optional.empty() : was.pos();
		if (known && (was == null || was.pos().equals(where) && (was.name().equals(name) || name.getString().isBlank()))) {
			return;
		}
		if (!known) {
			lines.add(line);
		}
		while (lines.size() > MOST_LINES) {
			lines.removeFirst();
		}
		if (at >= 0) {
			notes.remove(at);
		}
		notes.addFirst(new Note(tab, key, name.getString().isBlank() && was != null ? was.name() : name, List.copyOf(lines), day, where));
		while (notes.size() > MOST_NOTES) {
			notes.removeLast();
		}
		player.setAttached(NOTES, List.copyOf(notes));
	}

	/** A person's note: under their UUID. */
	public static void person(ServerPlayer player, String uuid, String name, Component line) {
		note(player, PEOPLE, uuid, Component.literal(name), line, null);
	}

	/** A settlement's note: under its id. */
	static void town(ServerPlayer player, @Nullable Faction f, Component line) {
		if (f != null) {
			note(player, PLACES, "town:" + f.id(), Component.literal(f.name()), line, f.seat());
		}
	}

	/**
	 * Writes up the four pages and sends them to {@code player}: their notes, then everyone whose name they know and
	 * every place they've walked into that has no note of its own, then the Bestiary.
	 */
	static void send(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Sync.TYPE)) {
			return;
		}
		List<Note> notes = new ArrayList<>(player.getAttachedOrElse(NOTES, List.of()));
		Set<String> keyed = new HashSet<>();
		for (Note n : notes) {
			keyed.add(n.tab() + "|" + n.key());
		}
		// (the names you know, by name)
		Map<String, String> people = player.getAttachedOrElse(JournalLog.PEOPLE, Map.of());
		TreeMap<String, String> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (var e : people.entrySet()) {
			if (!keyed.contains(PEOPLE + "|" + e.getKey())) {
				byName.put(e.getValue() + "|" + e.getKey(), e.getKey());
			}
		}
		Component met = Component.translatable("journal.jaymoskingdoms.crumbs.met");
		for (var e : byName.entrySet()) {
			notes.add(new Note(PEOPLE, e.getValue(), Component.literal(people.get(e.getValue())), List.of(met), 0L, Optional.empty()));
		}
		// (what the people ledger holds on each of them: how they bear toward you, when you last dealt, what passed)
		for (int i = 0; i < notes.size(); i++) {
			Note n = notes.get(i);
			if (n.tab() != PEOPLE) {
				continue;
			}
			UUID id;
			try {
				id = UUID.fromString(n.key());
			} catch (IllegalArgumentException notAPerson) {
				continue;
			}
			List<Component> ledger = PeopleLedger.page(player, id);
			if (!ledger.isEmpty()) {
				List<Component> lines = new ArrayList<>(ledger);
				for (Component line : n.lines()) {
					if (!line.equals(met)) {
						lines.add(line);
					}
				}
				notes.set(i, new Note(n.tab(), n.key(), n.name(), List.copyOf(lines), n.day(), n.pos()));
			}
		}
		// (the places walked into, the last first)
		List<String> places = JournalLog.places(player);
		for (int i = places.size() - 1; i >= 0; i--) {
			String[] parts = places.get(i).split("\\|");
			if (parts.length != 4 || keyed.contains(PLACES + "|" + places.get(i))) {
				continue;
			}
			BlockPos at = new BlockPos(Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
			String id = parts[0];
			String name = com.jaymoskingdoms.films.PlaceIntros.pretty(id.substring(id.indexOf(':') + 1));
			notes.add(new Note(PLACES, places.get(i), Component.literal(name), List.of(Component.translatable("journal.jaymoskingdoms.crumbs.walked", at.getX(), at.getZ())), 0L,
				Optional.of(at)));
		}
		// (the Bestiary: the fish, then the beasts)
		for (Object[] f : PowersCompat.fishNotes(player)) {
			if (f.length == 4 && f[0] instanceof String key && f[1] instanceof Component name && f[2] instanceof List<?> lines && f[3] instanceof Long day) {
				List<Component> text = new ArrayList<>();
				for (Object line : lines) {
					if (line instanceof Component c) {
						text.add(c);
					}
				}
				notes.add(new Note(BESTIARY, key, name, List.copyOf(text), day, Optional.empty()));
			}
		}
		notes.addAll(Bestiary.journalNotes(player));
		ServerPlayNetworking.send(player, new Sync(notes));
	}
}
