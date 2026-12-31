package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * (0.5.49) The traveller's journal: a book bound with a map (crafted from the two). Carry one and the journal key (M) or
 * using it opens its three pages: your quests, a map of the land about you with your quests and the settlements on it,
 * and what each settlement thinks of you. Without one in your inventory the key does nothing but remind you.
 */
public final class Journal {
	/** Settlements this far from the player (blocks) are written in; further off, only those that know your name. */
	static final double PLACES_RANGE = 3000.0;
	/** The most settlements written in. */
	static final int MAX_PLACES = 48;

	public static Item JOURNAL;

	/**
	 * (0.7.649) Andy: "everyone spawns with a journal now". Whether {@code player} has been given their journal: with their
	 * life story's kit, or (anyone from before) once on joining. Saved, kept through death; a lost journal isn't replaced.
	 */
	static final AttachmentType<Boolean> GIVEN = AttachmentRegistry.create(JaymosKingdoms.id("journal_given"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** The quest {@code player} tracks alone on screen ({@link Pin}): its id in their log. Saved, kept through death. */
	static final AttachmentType<String> PINNED = AttachmentRegistry.create(JaymosKingdoms.id("journal_pinned"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());

	/**
	 * One quest as the journal shows it. {@code quest}: its id in the player's log (it can be tracked), or "" for anything else written here.
	 * {@code target}: roughly which way it lies; {@code mark}: where it's numbered on the map, only what's been found ({@link QuestMarks}).
	 */
	public record Entry(boolean royal, boolean ready, Component title, Component giver, Component text, Component objective, Optional<BlockPos> target,
		String quest, Optional<BlockPos> mark) {
		public Entry(boolean royal, boolean ready, Component title, Component giver, Component text, Component objective, Optional<BlockPos> target) {
			this(royal, ready, title, giver, text, objective, target, "", target);
		}
	}

	/**
	 * One settlement: its name, kind ({@link FactionType} ordinal), colour, seat, and (if it rates you) your reputation and
	 * its word; (0.7.475) what it's called (a lang key: a greenskin camp by its tier) and whether it's marked as a realm.
	 */
	public record Place(String name, int type, int color, BlockPos seat, boolean rated, int reputation, String word, String kind, boolean realm) {
	}

	/**
	 * Server → player: open the journal. {@code here}: the player stands in the settlements' world (markers belong on the map).
	 * {@code stories}: their tales, the ones under way first ({@link Tales#stories}); {@code past}: the quests they're done
	 * with, newest first ({@link QuestPast}).
	 */
	public record Book(List<Entry> entries, List<Place> places, boolean here, List<Tales.Story> stories, List<QuestPast.Entry> past)
		implements CustomPacketPayload {
		public static final Type<Book> TYPE = new Type<>(JaymosKingdoms.id("journal_book"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Book> CODEC = CustomPacketPayload.codec(Book::write, Book::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(entries.size());
			for (Entry e : entries) {
				buf.writeBoolean(e.royal);
				buf.writeBoolean(e.ready);
				ComponentSerialization.STREAM_CODEC.encode(buf, e.title);
				ComponentSerialization.STREAM_CODEC.encode(buf, e.giver);
				ComponentSerialization.STREAM_CODEC.encode(buf, e.text);
				ComponentSerialization.STREAM_CODEC.encode(buf, e.objective);
				buf.writeBoolean(e.target.isPresent());
				e.target.ifPresent(buf::writeBlockPos);
				buf.writeUtf(e.quest);
				buf.writeBoolean(e.mark.isPresent());
				e.mark.ifPresent(buf::writeBlockPos);
			}
			buf.writeVarInt(places.size());
			for (Place p : places) {
				buf.writeUtf(p.name);
				buf.writeVarInt(p.type);
				buf.writeInt(p.color);
				buf.writeBlockPos(p.seat);
				buf.writeBoolean(p.rated);
				buf.writeInt(p.reputation);
				buf.writeUtf(p.word);
				buf.writeUtf(p.kind);
				buf.writeBoolean(p.realm);
			}
			buf.writeBoolean(here);
			buf.writeVarInt(stories.size());
			for (Tales.Story s : stories) {
				ComponentSerialization.STREAM_CODEC.encode(buf, s.title());
				buf.writeVarInt(s.state());
				ComponentSerialization.STREAM_CODEC.encode(buf, s.now());
				buf.writeVarInt(s.lines().size());
				for (Component line : s.lines()) {
					ComponentSerialization.STREAM_CODEC.encode(buf, line);
				}
				buf.writeVarInt(s.map().size());
				for (Tales.MapPart m : s.map()) {
					ComponentSerialization.STREAM_CODEC.encode(buf, m.label());
					ComponentSerialization.STREAM_CODEC.encode(buf, m.chose());
					buf.writeVarInt(m.ways());
				}
			}
			buf.writeVarInt(past.size());
			for (QuestPast.Entry p : past) {
				ComponentSerialization.STREAM_CODEC.encode(buf, p.title());
				buf.writeVarInt(p.how());
				ComponentSerialization.STREAM_CODEC.encode(buf, p.text());
				buf.writeVarLong(p.day());
			}
		}

		private static Book read(RegistryFriendlyByteBuf buf) {
			int n = buf.readVarInt();
			List<Entry> entries = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				boolean royal = buf.readBoolean(), ready = buf.readBoolean();
				Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
				Component giver = ComponentSerialization.STREAM_CODEC.decode(buf);
				Component text = ComponentSerialization.STREAM_CODEC.decode(buf);
				Component objective = ComponentSerialization.STREAM_CODEC.decode(buf);
				Optional<BlockPos> target = buf.readBoolean() ? Optional.of(buf.readBlockPos()) : Optional.empty();
				String quest = buf.readUtf();
				entries.add(new Entry(royal, ready, title, giver, text, objective, target, quest, buf.readBoolean() ? Optional.of(buf.readBlockPos()) : Optional.empty()));
			}
			n = buf.readVarInt();
			List<Place> places = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				places.add(new Place(buf.readUtf(), buf.readVarInt(), buf.readInt(), buf.readBlockPos(), buf.readBoolean(), buf.readInt(), buf.readUtf(),
					buf.readUtf(), buf.readBoolean()));
			}
			boolean here = buf.readBoolean();
			n = buf.readVarInt();
			List<Tales.Story> stories = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
				int state = buf.readVarInt();
				Component now = ComponentSerialization.STREAM_CODEC.decode(buf);
				int count = buf.readVarInt();
				List<Component> lines = new ArrayList<>();
				for (int j = 0; j < count; j++) {
					lines.add(ComponentSerialization.STREAM_CODEC.decode(buf));
				}
				int parts = buf.readVarInt();
				List<Tales.MapPart> map = new ArrayList<>();
				for (int j = 0; j < parts; j++) {
					map.add(new Tales.MapPart(ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt()));
				}
				stories.add(new Tales.Story(title, state, now, lines, map));
			}
			n = buf.readVarInt();
			List<QuestPast.Entry> past = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				past.add(new QuestPast.Entry(ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf),
					buf.readVarLong()));
			}
			return new Book(entries, places, here, stories, past);
		}

		@Override
		public Type<Book> type() {
			return TYPE;
		}
	}

	/** Player → server: the journal key was pressed. */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("journal_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Player → server: track quest {@code quest} alone on screen ("": none, the tracker lists the quests as it did). */
	public record Pin(String quest) implements CustomPacketPayload {
		public static final Type<Pin> TYPE = new Type<>(JaymosKingdoms.id("journal_pin"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pin> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeUtf(p.quest), buf -> new Pin(buf.readUtf()));

		@Override
		public Type<Pin> type() {
			return TYPE;
		}
	}

	/** The journal itself: using it opens it. */
	static final class JournalItem extends Item {
		JournalItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer sp) {
				open(sp);
			}
			return InteractionResult.SUCCESS;
		}
	}

	private Journal() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("journal"));
		JOURNAL = Registry.register(BuiltInRegistries.ITEM, key, new JournalItem(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(Items.MAP, JOURNAL));
		// (0.7.649) a journal for everyone already past their life story (the story's kit gives the newcomers theirs)
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (!LifeStory.owed(handler.player)) {
				handOut(handler.player);
			}
		});
		PayloadTypeRegistry.clientboundPlay().register(Book.TYPE, Book.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (carries(player)) {
				open(player);
			} else {
				player.sendOverlayMessage(Component.translatable("journal.jaymoskingdoms.need").withStyle(ChatFormatting.GRAY));
			}
		});
		Casebook.register();
		PayloadTypeRegistry.serverboundPlay().register(Pin.TYPE, Pin.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pin.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (Quests.quest(player, payload.quest()) == null) {
				player.removeAttached(PINNED);
			} else {
				player.setAttached(PINNED, payload.quest());
			}
			Quests.sync(player, true);
		});
	}

	/** The id of the quest {@code player} tracks alone, or "". A pin whose quest has left their log is dropped here. */
	static String pinned(ServerPlayer player) {
		String id = player.getAttachedOrElse(PINNED, "");
		if (!id.isEmpty() && Quests.quest(player, id) == null) {
			// (a tale that's resting between its parts keeps its pin for when the next part comes)
			if (!id.startsWith(Tales.QUEST) || Tales.run(player, id.substring(Tales.QUEST.length())) == null) {
				player.removeAttached(PINNED);
			}
			return "";
		}
		return id;
	}

	/**
	 * Whether {@code player} has a journal anywhere in their inventory, or (0.7.636) wears one in a Jaymo's Powers bauble
	 * slot (belt or charm; tags under data/jaymospowers). The worn list syncs to its wearer, so this holds on the client too.
	 */
	public static boolean carries(Player player) {
		if (player.getInventory().contains(stack -> stack.is(JOURNAL))) {
			return true;
		}
		for (var worn : PowersCompat.baubles(player)) {
			if (worn.is(JOURNAL)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Gives {@code player} their journal, once ({@link #GIVEN}): worn in Jaymo's Powers' charm slot (Andy's pick), or in
	 * the pack when that slot is taken or Powers isn't loaded.
	 */
	static void handOut(ServerPlayer player) {
		if (player.getAttachedOrElse(GIVEN, false)) {
			return;
		}
		player.setAttached(GIVEN, true);
		if (!carries(player)) {
			ItemStack journal = new ItemStack(JOURNAL);
			if (!PowersCompat.wearCharm(player, journal)) {
				player.getInventory().placeItemBackInInventory(journal, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
	}

	/** A hard start: no journal for {@code player}, now or when they next join (they craft their own). */
	static void withhold(ServerPlayer player) {
		player.setAttached(GIVEN, true);
	}

	/** Writes up {@code player}'s journal and sends it to them to open. */
	static void open(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Book.TYPE)) {
			return;
		}
		ServerLevel level = player.level();
		var server = level.getServer();
		List<Entry> entries = new ArrayList<>();
		for (Quest q : Quests.log(player)) {
			Faction f = Factions.get(server, q.giver().faction());
			Component giver = f == null ? Component.literal(q.giver().name())
				: Component.translatable("journal.jaymoskingdoms.giver", q.giver().name(), f.name());
			boolean ready = Quests.ready(player, q);
			Optional<BlockPos> target = ready ? f == null ? Optional.empty() : Optional.of(f.seat()) : q.objective().pos();
			Component text = Quests.storyErrand(q)
				? Quests.text(q).copy().append("\n\n").append(Component.translatable("journal.jaymoskingdoms.story_errand").withStyle(net.minecraft.ChatFormatting.DARK_GREEN))
				: Quests.text(q);
			// (the map is of the settlements' world)
			Optional<BlockPos> mark = Optional.ofNullable(QuestMarks.mark(player, q))
				.filter(m -> m.dimension().equals(Factions.level(server).dimension().identifier().toString())).map(QuestMarks.Mark::pos);
			entries.add(new Entry(q.royal(), ready, Quests.title(q), giver, text, Quests.objective(level, player, q), target, q.id(), mark));
		}
		// (0.7.220) your jobs' orders
		entries.addAll(Careers.journal(player));
		// (0.7.431) your sworn foes among the tribes' captains, and the captains you know something of
		entries.addAll(Captains.journal(player));
		// the camp that held you, while it's worth telling at home
		entries.addAll(TakenHome.journal(player));
		// (0.7.523) your promises to villagers
		entries.addAll(Promises.journal(player));
		// the great foes you have seen
		entries.addAll(JournalLog.journal(player));
		// the places a wayfarer Explorer has pinned for you
		entries.addAll(WayfarerHelp.journal(player));
		// (0.7.31) the weather foretold, first
		Component weather = DisasterRelief.journal(level, player);
		if (weather != null) {
			entries.add(0, new Entry(false, false, Component.translatable("journal.jaymoskingdoms.forecast"),
				Component.translatable("journal.jaymoskingdoms.forecast.by"), weather, Component.translatable("journal.jaymoskingdoms.forecast.objective"),
				Optional.empty()));
		}
		Map<String, Integer> known = player.getAttachedOrElse(Reputation.REPUTATION, Map.of());
		List<Place> places = new ArrayList<>();
		for (Faction f : Factions.all(server).stream()
			.filter(f -> !f.fallen() && (known.containsKey(Integer.toString(f.id())) || f.seat().distToCenterSqr(player.position()) < PLACES_RANGE * PLACES_RANGE))
			.sorted(Comparator.comparingDouble(f -> f.seat().distToCenterSqr(player.position())))
			.limit(MAX_PLACES).toList()) {
			boolean rated = f.type() != FactionType.BARBARIAN;
			int rep = rated ? Reputation.get(player, f.id()) : 0;
			places.add(new Place(f.name(), f.type().ordinal(), f.styleColor(server).getTextureDiffuseColor(), f.seat(), rated, rep, rated ? Reputation.word(rep) : "",
				Hordes.journalKind(server, f), f.type() == FactionType.KINGDOM || Hordes.realm(server, f.id())));
		}
		Casebook.send(player);
		// (the People, Places and Secrets pages)
		Crumbs.send(player);
		ServerPlayNetworking.send(player, new Book(entries, places, level == Factions.level(server), Tales.stories(player), QuestPast.of(player)));
	}
}
