package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Arcana;
import com.jaymoskingdoms.CourtWizards;
import com.jaymoskingdoms.DruidCat;
import com.jaymoskingdoms.Druids;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LifeStory;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Restoration;
import com.jaymoskingdoms.SignIn;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Spellcraft;
import com.jaymoskingdoms.StartingSkills;
import com.jaymoskingdoms.StoryStasis;
import com.jaymoskingdoms.TalkNet;
import com.jaymoskingdoms.WeaponModGuns;
import com.jaymoskingdoms.fight.combat.Disciplines;
import com.jaymoskingdoms.player.faith.Clerics;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Vows;
import com.jaymoskingdoms.player.gear.Javelins;
import com.jaymoskingdoms.player.training.ClassTeachers;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;
import com.jaymoskingdoms.money.Money;

/**
 * (0.6.0) Player classes: what you're good with. The first time you come into a world a screen asks you to pick one of
 * nine (Thief, Warlord, Mage, Archer, Survivalist, Brute, Marksman, Sorcerer, Rider); the pick is for keeps, unless you find a
 * Writ of Rebirth ({@link #WRIT}: rare chest loot, or a court wizard sells one a week), which unmakes it and asks again.
 * A class sits beside a power and beside the skill tree ({@link Skills}): the class is what you're good with, the tree
 * how far you've practised it.
 *
 * <p>Every class's numbers live in {@link ClassPerks}. Gear is recognised by item tags ({@code #jaymoskingdoms:light_blades},
 * {@code two_handed}, {@code bludgeons}, {@code guns}, {@code light_armor}, {@code heavy_armor}), so every mod's weapons
 * count. Heavy armour weighs on everyone a little since classes came ({@link ClassPerks#HEAVY_ARMOR_SLOW}); the
 * Warlord feels half of it, the Brute twice.
 *
 * <p>A Mage picks a first spell and a Sorcerer an element on the same screen; those come into their own with the
 * casting (stage 2). Ops: {@code /kingdom class set <players> <class>}, {@code /kingdom class clear <players>},
 * {@code /kingdom class get <player>}.
 */
public final class Classes {
	/**
	 * (class trees, Andy's page note) The class saved for a player who chose to start with no class yet: they learn one later
	 * from a class's teacher ({@link SecondClass#offers}). {@link #classOf} is null for them, but they are not unmade.
	 */
	public static final String NONE_KEY = "none";
	/** The class choice that means "no class yet". */
	public static final int NONE_CHOICE = -1;
	/** The share of a class's perks, pools and numbers its holder has when it is their second class. */
	public static final float SECOND_SHARE = 0.5F;
	/** How often a court wizard will sell you a Writ of Rebirth (ticks): once a Minecraft week. */
	static final long WRIT_EVERY = 24000L * 7L;
	/** What he asks for one. */
	static final int WRIT_SILVER = 30;
	/** The chance a rare chest (stronghold library, ancient city, woodland mansion) holds a writ. */
	static final float WRIT_LOOT_CHANCE = 0.08F;
	/** Enderscape's stronghold library (optional; matched by id, never linked): its strongholds replace the vanilla ones. */
	private static final ResourceKey<LootTable> ENDERSCAPE_LIBRARY = ResourceKey.create(Registries.LOOT_TABLE,
		Identifier.fromNamespaceAndPath("enderscape", "stronghold/chest/library"));
	/** Stellarity's stronghold libraries, the halls' and the portal room's (optional; by id): its strongholds are the pack's. */
	private static final ResourceKey<LootTable> STELLARITY_LIBRARY = ResourceKey.create(Registries.LOOT_TABLE,
		Identifier.fromNamespaceAndPath("stellarity", "stronghold/library")), STELLARITY_PORTAL_LIBRARY = ResourceKey.create(Registries.LOOT_TABLE,
		Identifier.fromNamespaceAndPath("stellarity", "stronghold/portal_room/library"));
	/** The chance a rare chest holds a wizard's staff (a Mage's "find one"); a slain court wizard drops his this often. */
	public static final float STAFF_LOOT_CHANCE = 0.1F, STAFF_DROP_CHANCE = 0.5F;

	/** The two classes the Ranger replaced; a character saved as either is a Ranger when it loads. */
	static final java.util.Set<String> LEGACY = java.util.Set.of("archer", "survivalist");

	/**
	 * The classes. {@code options}: what the class picks besides (a Mage's first spell, a Sorcerer's element, a Cleric's and a
	 * Warlock's patron, a Paladin's oath). The Ranger and the Hunter pick nothing: their favoured foes are fixed
	 * ({@link Rangers#favoured}). The Hunter (Andy, 2026-12-02: "yes based of witchers") is the monster hunter of the old
	 * Ranger's Hunter road, a class of its own. The Ranger took over the old Archer and Survivalist: {@link #byKey} still reads their keys, so old saves
	 * come in as Rangers.
	 */
	public enum PlayerClass {
		THIEF, WARLORD, MAGE("fire", "arcane", "warding", "mending"), BRUTE, MARKSMAN,
		SORCERER("water", "fire", "earth", "air", "lightning", "ice", "restoration", "death", "blood", "wild"), RIDER,
		// Andy: Clerics never pledge to the Ash Whisperer; she backs only death, blood and the evil sorceries (Warlocks keep her)
		CLERIC("hearthkeeper", "anvil_father", "deep_mother", "green_huntsman", "lantern_warden", "crowned_sun", "truth"),
		DRUID, MONK, PALADIN("mercy", "justice", "honour"), RANGER, HUNTER,
		// (Andy, Black Panther pick A8) a Warlock's pact is with a demon, never a patron god (Demon)
		WARLOCK("gloam", "ash", "abyss", "reaper"),
		TINKERER, ARTIFICER;

		public final List<String> options;

		PlayerClass(String... options) {
			this.options = List.of(options);
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static @Nullable PlayerClass byKey(String key) {
			for (PlayerClass c : values()) {
				if (c.key().equals(key)) {
					return c;
				}
			}
			// the Archer and the Survivalist are Rangers now
			return LEGACY.contains(key) ? RANGER : null;
		}

		/**
		 * The lang key of an option as this class has it. A Sorcerer's options are elements ({@link #elementKey}): their
		 * "fire" is the element Fire, where a Mage's "fire" is the spell Fire Bolt.
		 */
		public String optionKey(String option) {
			return this == SORCERER ? elementKey(option) : "class.jaymoskingdoms.option." + option;
		}
	}

	/**
	 * The lang key of a Sorcerer's element (and an imbued blade's). Andy: "change fire bolt for sorcerers to fire". Only
	 * fire is shared with a Mage's spell, so only fire has a key of its own; the rest are their option keys.
	 */
	public static String elementKey(String element) {
		return "fire".equals(element) ? "class.jaymoskingdoms.option.element.fire" : "class.jaymoskingdoms.option." + element;
	}

	/**
	 * A player's class, what they picked with it ("" for nothing), the spells a Mage knows (the first is what they picked)
	 * and which of them is on their staff.
	 */
	public record Chosen(String cls, String option, List<String> spells, int selected) {
		public static final Chosen NONE = new Chosen("", "", List.of(), 0);
		static final Codec<Chosen> CODEC = RecordCodecBuilder.<Chosen>create(i -> i.group(
			Codec.STRING.optionalFieldOf("class", "").forGetter(Chosen::cls),
			Codec.STRING.optionalFieldOf("option", "").forGetter(Chosen::option),
			Codec.STRING.listOf().optionalFieldOf("spells", List.of()).forGetter(Chosen::spells),
			Codec.INT.optionalFieldOf("selected", 0).forGetter(Chosen::selected)
		).apply(i, Chosen::new)).xmap(Chosen::migrated, c -> c);
		static final StreamCodec<RegistryFriendlyByteBuf, Chosen> STREAM_CODEC = StreamCodec.of(
			(buf, c) -> {
				buf.writeUtf(c.cls);
				buf.writeUtf(c.option);
				buf.writeVarInt(c.spells.size());
				for (String s : c.spells) {
					buf.writeUtf(s);
				}
				buf.writeVarInt(c.selected);
			}, buf -> {
				String cls = buf.readUtf(), option = buf.readUtf();
				int n = buf.readVarInt();
				List<String> spells = new java.util.ArrayList<>();
				for (int i = 0; i < n; i++) {
					spells.add(buf.readUtf());
				}
				return new Chosen(cls, option, List.copyOf(spells), buf.readVarInt());
			});

		/**
		 * A character saved as an Archer or a Survivalist is a Ranger: the favoured foe is still to pick (they are asked, see
		 * {@link Rangers}), and what they had picked besides is dropped.
		 */
		Chosen migrated() {
			return LEGACY.contains(this.cls) ? new Chosen(PlayerClass.RANGER.key(), "", List.of(), 0) : this;
		}

		/** The spell on the staff, or "" with none. */
		public String spell() {
			return this.spells.isEmpty() ? "" : this.spells.get(Math.floorMod(this.selected, this.spells.size()));
		}

		public @Nullable PlayerClass playerClass() {
			return PlayerClass.byKey(this.cls);
		}
	}

	/** Each player's class. Saved, kept through death, synced to its own player (the screens). */
	public static final AttachmentType<Chosen> CLASS = AttachmentRegistry.create(JaymosKingdoms.id("class"),
		builder -> builder.persistent(Chosen.CODEC).copyOnDeath().syncWith(Chosen.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));
	/** The second class a player learned from a master ({@link SecondClass}); same shape as the first. Saved, kept through death, synced to its own player. */
	public static final AttachmentType<Chosen> SECOND = AttachmentRegistry.create(JaymosKingdoms.id("second_class"),
		builder -> builder.persistent(Chosen.CODEC).copyOnDeath().syncWith(Chosen.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));
	/**
	 * Specialization: changing what you picked with your class (a Mage's spell, a Sorcerer's element, a Paladin's oath)
	 * after the first pick costs this much silver and a wait of this many ticks since the last change (ten minutes). What the class
	 * has earned (its levels, points and perks, the spells you know) is kept. A Cleric's or Warlock's patron is the Patrons' own
	 * ({@link Patrons}), not changed here.
	 */
	public static final int RESPEC_SILVER = 250;
	public static final long RESPEC_WAIT_TICKS = 24000L;
	/** The game time a player last changed what they picked with their class. Saved, kept through death, synced to its own player (the class screen shows the wait). */
	public static final AttachmentType<Long> RESPEC_AT = AttachmentRegistry.create(JaymosKingdoms.id("class_respec_at"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath().syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** When a player last bought a writ from a court wizard (game time). Saved, kept through death. */
	public static final AttachmentType<Long> WRIT_BOUGHT = AttachmentRegistry.create(JaymosKingdoms.id("writ_bought"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/**
	 * Server → player: pick a class (the screen opens; {@code forced}: it can't be shut without picking). {@code second}: 0 for the
	 * first class, else one more than the ordinal of the class a master is teaching them as their second (the screen shows only that).
	 */
	public record Open(boolean forced, int second) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("class_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeBoolean(p.forced);
				buf.writeVarInt(p.second);
			}, buf -> new Open(buf.readBoolean(), buf.readVarInt()));

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Player → server: they picked class {@code cls} (its ordinal) and {@code option} (an index into its options, or -1); {@code second}: as the class a master teaches. */
	public record Choose(int cls, int option, boolean second) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosKingdoms.id("class_choose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.cls);
				buf.writeVarInt(p.option + 1);
				buf.writeBoolean(p.second);
			}, buf -> new Choose(buf.readVarInt(), buf.readVarInt() - 1, buf.readBoolean()));

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	public static Item WRIT;

	/** Player → the court wizard who offered them a writ (entity id). */
	private static final Map<UUID, Integer> WRIT_OFFERS = new HashMap<>();

	/** (0.7.45) While a player makes their character, mobs within this range that go for them are called off, this often (ticks). */
	static final int UNMADE_SHOO_RANGE = 32, UNMADE_SHOO_EVERY = 10;

	private Classes() {
	}

	public static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("writ_of_rebirth"));
		WRIT = Registry.register(BuiltInRegistries.ITEM, key, new Writ(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE)));
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, context) -> choose(context.player(), payload));
		ServerPlayerEvents.JOIN.register(player -> {
			refresh(player);
			// (0.7.45) Andy: "force character creation on spawn". MCA's destiny screen (your look, where you start) comes
			// first and can't be shut; the class screen follows it ({@link #afterDestiny}) and can't be shut either.
			// (0.7.57) the heritage screen ({@link Heritage}) sits between them
			// (0.7.229) Andy: "can you choose your characters story BEFORE the MCA creator and name choosing?" a newcomer's
			// life story opens at once; MCA's creator waits for it on their client (McaDestinyWaitMixin) and comes after
			// an offline account not signed in yet can't answer any of it: it starts once they have (SignIn)
			if (!SignIn.waitFor(player) && (LifeStory.owed(player) || !McaCompat.destinyPending(player))) {
				next(player);
			}
		});
		// (0.7.45) until both are done the player can't be hurt and nothing hunts them
		// (0.7.229: and while MCA's creator is still up after the story put them somewhere, a cave or a camp's woods)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer sp && (unmade(sp) || McaCompat.destinyPending(sp) || StoryStasis.holding(sp))
			&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> refresh(newPlayer));
		// (what's held and worn changes what a class is good with)
		ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, next) -> {
			if (entity instanceof ServerPlayer sp) {
				refresh(sp);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Classes::tick);
		Spellcraft.register();
		if (Javelins.WEAPONMOD_LOADED) {
			WeaponModGuns.register();
		}
		Clerics.register();
		Druids.register();
		DruidCat.register();
		Monks.register();
		JaymosKingdoms.LOGGER.debug("disciplines attachments: {}", Disciplines.DATA);
		Paladins.register();
		Rangers.register();
		Warlocks.register();
		Tinkerers.register();
		Artificers.register();
		ClassTeachers.register();
		Rests.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Clerics.clear();
			Druids.clear();
			Monks.clear();
			Paladins.clear();
			Vows.clear();
			Rangers.clear();
			Tinkerers.clear();
			Artificers.clear();
			ClassTeachers.clear();
			SecondClass.clear();
			Feats.clear();
			Paths.clear();
			WRIT_OFFERS.clear();
			OFFER_KINDS.clear();
			ClassPerks.clear();
			Spellcraft.clear();
		});
		// a writ, or a wizard's staff, in the rarest chests
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.unwrapKey().filter(k -> k.equals(BuiltInLootTables.STRONGHOLD_LIBRARY) || k.equals(ENDERSCAPE_LIBRARY) || k.equals(STELLARITY_LIBRARY) || k.equals(STELLARITY_PORTAL_LIBRARY) || k.equals(BuiltInLootTables.ANCIENT_CITY)
				|| k.equals(BuiltInLootTables.WOODLAND_MANSION)).isPresent()) {
				if (context.getRandom().nextFloat() < WRIT_LOOT_CHANCE) {
					drops.add(new ItemStack(WRIT));
				}
				if (context.getRandom().nextFloat() < STAFF_LOOT_CHANCE) {
					drops.add(new ItemStack(Arcana.WIZARD_STAFF));
				}
				// (0.7.212) and, rarely, the strongest of the healing scrolls
				if (context.getRandom().nextFloat() < Restoration.SCROLL_LOOT_CHANCE) {
					drops.add(new ItemStack(Arcana.SCROLL_RESTORATION));
				}
			}
		});
	}

	private static void tick(MinecraftServer server) {
		ClassPerks.serverTick(server);
		boolean shoo = server.getTickCount() % UNMADE_SHOO_EVERY == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (shoo && (unmade(player) || McaCompat.destinyPending(player))) {
				for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(UNMADE_SHOO_RANGE), m -> m.getTarget() == player)) {
					mob.setTarget(null);
				}
			}
			if (player.isAlive() && !player.isSpectator()) {
				ClassPerks.tick(player);
				ClassesSeen.tick(player);
				Paths.tick(player);
				Spellcraft.tick(player);
				Mana.tick(player);
				com.jaymoskingdoms.spirits.Spirits.tick(player);
			}
		}
	}

	public static Chosen of(Player player) {
		return player.getAttachedOrElse(CLASS, Chosen.NONE);
	}

	public static @Nullable PlayerClass classOf(Player player) {
		return of(player).playerClass();
	}

	/** Whether {@code player} started with no class yet and hasn't learned one. */
	public static boolean classless(Player player) {
		return NONE_KEY.equals(of(player).cls());
	}

	/** Whether {@code player} has made the class step of their character: a class, or no class yet. */
	public static boolean decided(Player player) {
		return !of(player).cls().isEmpty();
	}

	/** Whether {@code player} holds {@code cls}, as their first class or the second they learned. */
	public static boolean is(Player player, PlayerClass cls) {
		return classOf(player) == cls || second(player) == cls;
	}

	/** The second class {@code player} learned from a master, or null. */
	public static @Nullable PlayerClass second(Player player) {
		return player.getAttachedOrElse(SECOND, Chosen.NONE).playerClass();
	}

	/** What {@code player} picked with their second class. */
	public static Chosen secondOf(Player player) {
		return player.getAttachedOrElse(SECOND, Chosen.NONE);
	}

	/** The classes {@code player} holds: the first, then the second (none for a character not yet made). */
	public static List<PlayerClass> both(Player player) {
		PlayerClass first = classOf(player), second = second(player);
		return first == null ? List.of() : second == null ? List.of(first) : List.of(first, second);
	}

	/** How much of {@code cls}'s numbers {@code player} has: all of the first class, {@link #SECOND_SHARE} of the second, none of the rest. */
	public static float share(Player player, PlayerClass cls) {
		return classOf(player) == cls ? 1.0F : second(player) == cls ? SECOND_SHARE : 0.0F;
	}

	/** What {@code player} picked with {@code cls} (a patron, an oath, a foe), from whichever slot holds it. */
	public static String optionOf(Player player, PlayerClass cls) {
		return classOf(player) == cls ? of(player).option() : second(player) == cls ? secondOf(player).option() : "";
	}

	/** A pool of {@code n} (turnings, shapes, ki) as {@code player} has it in {@code cls}: the second class's is a share of it, at least one. */
	public static int scaled(Player player, PlayerClass cls, int n) {
		return share(player, cls) >= 1.0F ? n : Math.max(1, Math.round(n * SECOND_SHARE));
	}

	/** Puts {@code player}'s class on them as they stand (their attributes). */
	public static void refresh(ServerPlayer player) {
		ClassPerks.attributes(player);
		// (0.7.57) a class gives a free point in its favoured attribute
		Stats.attributes(player);
		// feats and paths that work through the body
		Feats.attributes(player);
		Paths.attributes(player);
	}

	/**
	 * (0.7.45) Whether {@code player} is still making their character: no class yet (and their client has this mod,
	 * so the screen is up for them), or MCA's destiny screen still to finish.
	 */
	public static boolean unmade(ServerPlayer player) {
		return !decided(player) && ServerPlayNetworking.canSend(player, Open.TYPE) || Heritage.of(player) == null && Heritage.canAsk(player);
	}

	/** (0.7.45) MCA's destiny screen was just finished: (0.7.57) the heritage screen is next, then the class screen; neither can be shut without picking. */
	public static void afterDestiny(ServerPlayer player) {
		// (0.7.304) the story told first sets out now, from stasis (StoryStasis)
		LifeStory.depart(player);
		// (0.7.229) a few safe seconds now they're really there
		LifeStory.arrived(player);
		next(player);
	}

	/**
	 * (0.7.57) Puts up the next step of character creation {@code player} still owes: their heritage, then their class.
	 * (0.7.216) A newcomer tells their life story instead ({@link LifeStory}), which makes both at once.
	 */
	public static void next(ServerPlayer player) {
		if (LifeStory.owed(player)) {
			LifeStory.ask(player, true);
		} else if (Heritage.of(player) == null && Heritage.canAsk(player)) {
			Heritage.ask(player, true);
		} else if (!decided(player)) {
			ask(player, true);
		}
	}

	/** Opens the class screen for {@code player} (if their client has this mod). */
	public static void ask(ServerPlayer player, boolean forced) {
		if (ServerPlayNetworking.canSend(player, Open.TYPE)) {
			ServerPlayNetworking.send(player, new Open(forced, 0));
		}
	}

	private static void choose(ServerPlayer player, Choose choose) {
		PlayerClass[] all = PlayerClass.values();
		if (choose.cls() == NONE_CHOICE && !choose.second()) {
			// (class trees) no class yet: one is learned later from a teacher
			if (!decided(player)) {
				setNone(player);
			}
			return;
		}
		// (specialization) the class you hold, a different pick under it: it costs silver and a wait
		if (!choose.second() && decided(player) && !player.isCreative() && choose.cls() >= 0 && choose.cls() < all.length && all[choose.cls()] == classOf(player)) {
			respec(player, all[choose.cls()], choose.option());
			return;
		}
		// (a creative player may switch, from the H menu's class tab)
		if (choose.cls() < 0 || choose.cls() >= all.length || !choose.second() && decided(player) && !player.isCreative()) {
			return;
		}
		PlayerClass cls = all[choose.cls()];
		String option = choose.option() >= 0 && choose.option() < cls.options.size() ? cls.options.get(choose.option()) : "";
		if (!cls.options.isEmpty() && option.isEmpty()) {
			return;
		}
		if (choose.second()) {
			// (a Cleric taken as a second class picks its patron freely: Andy, "or they multi class into it")
			SecondClass.chosen(player, cls, option);
			return;
		}
		// (Andy, 2026-11-17) a first-class Cleric serves the patron their life story raised them to, if it names one
		String raised = storyPatron(player, cls);
		if (raised != null) {
			option = raised;
		}
		if (classOf(player) != null) {
			clear(player);
		}
		set(player, cls, option);
	}

	/** Whether {@code cls}'s pick can be changed after the first pick (a patron can't: it is the Patrons' own). */
	public static boolean respecable(PlayerClass cls) {
		return !cls.options.isEmpty() && cls != PlayerClass.CLERIC && cls != PlayerClass.WARLOCK;
	}

	/** Ticks until {@code player} may change their pick again (0: now). Only the client's synced copy is needed for the screen. */
	public static long respecWait(Player player, long now) {
		Long at = player.getAttached(RESPEC_AT);
		return at == null ? 0L : Math.max(0L, at + RESPEC_WAIT_TICKS - now);
	}

	/**
	 * (specialization) {@code player}, who holds {@code cls}, picks another of its options: pays {@link #RESPEC_SILVER} and waits
	 * {@link #RESPEC_WAIT_TICKS} before the next change. Their levels, points, perks and spells are kept.
	 */
	private static void respec(ServerPlayer player, PlayerClass cls, int index) {
		String option = index >= 0 && index < cls.options.size() ? cls.options.get(index) : "";
		Chosen old = of(player);
		if (!respecable(cls) || option.isEmpty() || option.equals(old.option())) {
			return;
		}
		long now = player.level().getGameTime(), wait = respecWait(player, now);
		if (wait > 0L) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.respec.wait", (wait + 1199L) / 1200L).withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!Money.canPay(player, Money.worth(RESPEC_SILVER))) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.respec.poor", RESPEC_SILVER).withStyle(ChatFormatting.GRAY));
			return;
		}
		Money.charge(player, Money.worth(RESPEC_SILVER));
		List<String> spells = new java.util.ArrayList<>(old.spells());
		for (String spell : startingSpells(cls, option)) {
			if (!spells.contains(spell)) {
				spells.add(spell);
			}
		}
		player.setAttached(CLASS, new Chosen(cls.key(), option, List.copyOf(spells), old.selected()));
		player.setAttached(RESPEC_AT, now);
		refresh(player);
		if (cls == PlayerClass.PALADIN) {
			Paladins.begin(player, option);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.2F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.respec.done", Component.translatable("class.jaymoskingdoms." + cls.key()),
			Component.translatable(cls.optionKey(option))).withStyle(ChatFormatting.GOLD));
	}

	/**
	 * The patron a first-class Cleric serves: the one their life story says they grew up praying to; null for any other class
	 * (a Warlock's pact is with a demon, never a patron), no faith, or one the class can't take (a Cleric never serves the Ash Whisperer).
	 */
	public static @Nullable String storyPatron(Player player, PlayerClass cls) {
		String faith = player.getAttached(LifeStory.FAITH);
		return cls == PlayerClass.CLERIC && faith != null && cls.options.contains(faith) ? faith : null;
	}

	/** The spells a new {@code cls} starts with (a Mage's first, a Cleric's prayer, a Druid's rites, a Warlock's pact). */
	static List<String> startingSpells(PlayerClass cls, String option) {
		return switch (cls) {
			case MAGE -> List.of(option);
			case CLERIC, DRUID, WARLOCK -> ClassCasters.starting(cls, option);
			default -> List.of();
		};
	}

	/** Makes {@code player} a {@code cls}: their attributes, their first things (a Mage's staff), the word of it. */
	public static void set(ServerPlayer player, PlayerClass cls, String option) {
		// a first class that is the second one already held takes its place
		if (second(player) == cls) {
			player.removeAttached(SECOND);
		}
		player.setAttached(CLASS, new Chosen(cls.key(), option, startingSpells(cls, option), 0));
		refresh(player);
		begin(player, cls, option);
		StartingSkills.give(player, cls);
		// (no class starts with gear, Andy's word: a Mage gets the staff's recipe from a court wizard, or finds one)
		if (cls == PlayerClass.MAGE) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.mage_staff").withStyle(ChatFormatting.GRAY));
		}
		// (but a Rider is nothing without a horse: Andy, "add everything you thought up")
		if (cls == PlayerClass.RIDER) {
			com.jaymoskingdoms.equestrian.Riders.starter(player);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 0.9F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.chosen", Component.translatable("class.jaymoskingdoms." + cls.key()))
			.withStyle(ChatFormatting.GOLD));
	}

	/** (class trees, Andy's page note) {@code player} starts with no class yet: any class's teacher can teach them one later. */
	public static void setNone(ServerPlayer player) {
		player.setAttached(CLASS, new Chosen(NONE_KEY, "", List.of(), 0));
		refresh(player);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.none").withStyle(ChatFormatting.GRAY));
	}

	/** The classes' own beginnings: a patron sworn, an oath taken, a foe and land to pick, a first style of fighting. */
	static void begin(ServerPlayer player, PlayerClass cls, String option) {
		switch (cls) {
			case CLERIC -> Clerics.begin(player, option);
			case PALADIN -> Paladins.begin(player, option);
			case RANGER -> Rangers.begin(player);
			case WARLOCK -> Warlocks.begin(player, option);
			case MONK -> Monks.begin(player);
			case DRUID -> Druids.begin(player);
			case TINKERER -> Tinkerers.begin(player);
			case ARTIFICER -> Artificers.begin(player);
			default -> {
			}
		}
	}

	/** {@code player}'s class becomes {@code cls}: what the old one gave goes (its oath, pact, shapes and paths), the second class and feats stay. */
	public static void replace(ServerPlayer player, PlayerClass cls, String option) {
		Druids.unmake(player);
		Paladins.unmake(player);
		Warlocks.unmake(player);
		Paths.unmake(player);
		player.removeAttached(CLASS);
		set(player, cls, option);
	}

	/**
	 * Takes {@code player}'s classes away (their attributes with them), and what the classes gave them: the second class, the
	 * paths and the feats too (a Writ of Rebirth remakes the whole character).
	 */
	public static void clear(ServerPlayer player) {
		// (class trees) the classes' levels go with them, and every rank paid from them
		ClassTrees.unmake(player, both(player));
		Druids.unmake(player);
		Paladins.unmake(player);
		Warlocks.unmake(player);
		SecondClass.unmake(player);
		Feats.unmake(player);
		Paths.unmake(player);
		player.removeAttached(SECOND);
		player.removeAttached(CLASS);
		// (a new life's Rider gets a horse of their own)
		player.removeTag(com.jaymoskingdoms.equestrian.Riders.STARTER_TAG);
		refresh(player);
	}

	// ---- the signature gear --------------------------------------------------------------------------------------

	/**
	 * The gear a class is good with, for its card on the screen (the first of them is its portrait); nobody starts with
	 * any of it. Items of other mods (Armory's dagger, Balkon's flintlock) are looked up by id, with a vanilla stand-in
	 * when they're not there.
	 */
	public static List<ItemStack> gear(PlayerClass cls, String option) {
		return switch (cls) {
			// (0.7.520) the RPG Series' tier-one kit where it's there (RpgKit): a rogue's flint dagger and rogue's leathers
			// (Andy's starting weapon picks, 2026-12-17, s7: a step down a metal) a stone dagger, not an iron one
			case THIEF -> List.of(any(1, "jaymospowers:stone_dagger", "jaymospowers:iron_dagger", "minecraft:stone_sword"), any(1, "rogues:flint_dagger"),
				RpgKit.or("rogues:rogue_armor_chest", "minecraft:leather_chestplate"), new ItemStack(Items.LEATHER_LEGGINGS),
				RpgKit.or("rogues:rogue_armor_feet", "minecraft:leather_boots"));
			// (s4, Andy's card 2026-12-17) an iron broadsword, not the claymore (26 Might)
			case WARLORD -> List.of(any(1, "jaymospowers:iron_broadsword", "minecraft:iron_sword"),
				RpgKit.or("rogues:warrior_armor_chest", "minecraft:iron_chestplate"), new ItemStack(Items.IRON_BOOTS));
			case MAGE -> List.of(new ItemStack(Arcana.WIZARD_STAFF), any(1, RpgKit.wand(option)), new ItemStack(switch (option) {
				case "fire" -> Arcana.SCROLL_FIRE;
				case "warding" -> Arcana.SCROLL_WARDING;
				default -> Arcana.SCROLL_ARCANE;
			}, 3), RpgKit.or("wizards:wizard_robe_head", "minecraft:leather_helmet"), any(1, "wizards:wizard_robe_chest"));
			// the old Archer's and Survivalist's gear, folded into one: a bow and quiver, a hand axe, and the boots
			// (s7) the hand axe, which asks as an iron axe, is a stone hatchet
			case RANGER -> List.of(new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 32), any(1, "archers:small_quiver"),
				any(1, "jaymospowers:stone_hatchet", "minecraft:stone_axe"), RpgKit.or("archers:archer_armor_head", "minecraft:leather_helmet"),
				RpgKit.or("archers:archer_armor_feet", "minecraft:leather_boots"));
			// the Hunter: a steel sword and a silver one (HunterBlades), a bow, hunter's leathers, and a bomb (Powers' hunter's alchemy).
			// (Andy's picks s2, 2026-12-17: "the longsword requires more might so they should get a regular sword instead") an iron
			// sword, not the longsword (26 Might); a bow and arrows, not a crossbow (12 Might)
			case HUNTER -> List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(com.jaymoskingdoms.monsters.Monsters.SILVER_SWORD),
				new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 16), any(1, "jaymospowers:bomb_fire_burst", "minecraft:fire_charge"),
				any(1, "jaymospowers:hunters_leathers_chestplate", "minecraft:leather_chestplate"), any(1, "jaymospowers:hunters_leathers_boots", "minecraft:leather_boots"));
			// the Truth's priests carry a blank book, not a symbol (Clerics.prayerBook)
			case CLERIC -> List.of(new ItemStack(Patron.TRUTH.key.equals(option) ? Items.WRITABLE_BOOK : Clerics.HOLY_SYMBOL), new ItemStack(Arcana.HEALER_STAFF),
				new ItemStack(Arcana.SCROLL_MENDING),
				new ItemStack(Items.CHAINMAIL_CHESTPLATE), new ItemStack(Items.SHIELD));
			case DRUID -> List.of(new ItemStack(Druids.SPRIG), new ItemStack(Items.OAK_SAPLING), new ItemStack(Items.BONE_MEAL), new ItemStack(Items.LEATHER_CHESTPLATE),
				new ItemStack(Items.LEATHER_BOOTS));
			// (s7) stone knuckles, a step down from the iron cestus (there's no stone cestus)
			case MONK -> List.of(new ItemStack(Items.LEATHER_HELMET), any(1, "jaymoskingdoms:stone_knuckles", "jaymospowers:iron_cestus", "minecraft:leather_boots"),
				new ItemStack(Items.PAPER),
				new ItemStack(Items.FEATHER));
			// (s3) a flanged mace and the shield, not the longsword
			case PALADIN -> List.of(new ItemStack(Clerics.HOLY_SYMBOL), any(1, "jaymospowers:iron_flanged_mace", "minecraft:iron_sword"), new ItemStack(Items.SHIELD),
				new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_BOOTS));
			case WARLOCK -> List.of(new ItemStack(Warlocks.SEAL), new ItemStack(Arcana.SCROLL_ARCANE), new ItemStack(Items.LEATHER_CHESTPLATE),
				new ItemStack(Items.BOOK), new ItemStack(Items.AMETHYST_SHARD));
			// (s6: "an iron hatchet ... and the dagger") the crafters keep the dagger and carry a hatchet too
			case TINKERER -> List.of(any(1, "tconstruct:tinker_station", "minecraft:crafting_table"), any(1, "jaymospowers:iron_dagger", "minecraft:iron_pickaxe"),
				any(1, "jaymospowers:iron_hatchet", "minecraft:iron_axe"), new ItemStack(Items.GOLDEN_BOOTS), new ItemStack(Items.SHIELD), new ItemStack(Items.REDSTONE));
			case ARTIFICER -> List.of(any(1, "jaymospowers:iron_dagger", "minecraft:iron_sword"), any(1, "jaymospowers:iron_hatchet", "minecraft:iron_axe"),
				new ItemStack(Items.AMETHYST_SHARD, 8), new ItemStack(Items.GLASS_BOTTLE, 6),
				new ItemStack(Items.BLAZE_POWDER, 2), new ItemStack(Items.FEATHER, 4), new ItemStack(Items.LEATHER_CHESTPLATE));
			// (s7) a stone flanged mace, a step down from iron
			case BRUTE -> List.of(any(1, "jaymospowers:stone_flanged_mace", "jaymospowers:iron_flanged_mace", "minecraft:stone_axe"), new ItemStack(Items.SHIELD),
				RpgKit.or("rogues:berserker_armor_chest", "minecraft:chainmail_chestplate"));
			// Andy (2026-11-15): "Marksmen should get a flintlock not a musket" (WeaponMod's flintlock pistol; it fires the
			// same musket rounds)
			case MARKSMAN -> List.of(any(1, "weaponmod:flintlock", "minecraft:crossbow"), any(16, "weaponmod:bullet", "minecraft:arrow"),
				any(1, "archers:rapid_crossbow"), new ItemStack(Items.ARROW, 16), RpgKit.or("archers:archer_armor_chest", "minecraft:leather_chestplate"));
			// (s5: "an iron dagger instead ... and the staff") a dagger and a wooden quarterstaff, not an iron sword
			case SORCERER -> List.of(any(1, "jaymospowers:iron_dagger", "minecraft:iron_sword"), any(1, "jaymospowers:wooden_quarterstaff"),
				new ItemStack(Items.LEATHER_CHESTPLATE), new ItemStack(Items.LEATHER_LEGGINGS));
			// Andy (2026-11-26): riders start with a spear, not a lance
			// (s7) a copper spear, a step down from iron
			case RIDER -> List.of(any(1, "minecraft:copper_spear", "minecraft:iron_spear", "minecraft:iron_sword"), new ItemStack(Items.LEATHER_CHESTPLATE),
				new ItemStack(Items.LEATHER_BOOTS), new ItemStack(Items.WHEAT, 8));
		};
	}

	/** {@code n} of the first of {@code ids} that is an item here. */
	private static ItemStack any(int n, String... ids) {
		for (String id : ids) {
			java.util.Optional<net.minecraft.core.Holder.Reference<Item>> item = BuiltInRegistries.ITEM.get(net.minecraft.resources.Identifier.parse(id));
			if (item.isPresent()) {
				return new ItemStack(item.get().value(), n);
			}
		}
		return ItemStack.EMPTY;
	}

	// ---- the writ ------------------------------------------------------------------------------------------------

	/** The Writ of Rebirth: read (right-click), it unmakes your class (0.7.419: and your whole story) and asks you to tell it again. */
	static final class Writ extends Item {
		Writ(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			if (!decided(sp)) {
				next(sp);
				return InteractionResult.SUCCESS;
			}
			if (!ServerPlayNetworking.canSend(sp, LifeStory.Open.TYPE)) {
				// (0.7.419) no story screen on their client: the writ would only unmake them
				return InteractionResult.FAIL;
			}
			sp.getItemInHand(hand).consume(1, sp);
			// (0.7.419) a Writ reopens the whole life story, from the first page to the road (the roads open by then show); it was only the class
			LifeStory.unmake(sp);
			level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.8F, 1.1F);
			sp.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.reborn").withStyle(ChatFormatting.LIGHT_PURPLE));
			next(sp);
			return InteractionResult.SUCCESS;
		}
	}

	/** The wizard's staff's recipe, which a court wizard teaches a Mage. */
	static final ResourceKey<Recipe<?>> STAFF_RECIPE = ResourceKey.create(Registries.RECIPE, JaymosKingdoms.id("wizard_staff"));

	/** Whether {@code player} is a Mage who hasn't been taught the staff yet. */
	static boolean wantsStaff(ServerPlayer player) {
		return is(player, PlayerClass.MAGE) && !player.getRecipeBook().contains(STAFF_RECIPE);
	}

	/** (0.7.212) What each option of a player's open offer from a court wizard is: staff, writ, a healer's kind, no. */
	private static final Map<UUID, List<String>> OFFER_KINDS = new HashMap<>();

	/**
	 * A player spoke to a court wizard with no perks to unmake: he teaches a Mage how a staff is made, and offers a writ,
	 * if he hasn't sold them one this week. (0.7.212) And his healing: your wounds mended, a Scroll of Mending, and for a
	 * friend of the realm a Scroll of Restoration ({@link Restoration#services}).
	 */
	static void writOffer(ServerPlayer player, LivingEntity wizard) {
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = player.getAttached(WRIT_BOUGHT);
		boolean writ = last == null || now - last >= WRIT_EVERY || now < last;
		boolean staff = wantsStaff(player);
		List<String> kinds = new java.util.ArrayList<>();
		if (staff) {
			kinds.add("staff");
		}
		// the storm's wares, next to the staff (a lightning wand, staff and runes, in coin: StormWares)
		kinds.addAll(com.jaymoskingdoms.storm.StormWares.kinds());
		if (writ) {
			kinds.add("writ");
		}
		kinds.addAll(Restoration.services(player, wizard, true));
		kinds.add("no");
		WRIT_OFFERS.put(player.getUUID(), wizard.getId());
		OFFER_KINDS.put(player.getUUID(), List.copyOf(kinds));
		List<Component> options = new java.util.ArrayList<>();
		List<Boolean> enabled = new java.util.ArrayList<>();
		for (String kind : kinds) {
			switch (kind) {
				case "staff" -> {
					options.add(Component.translatable("talk.jaymoskingdoms.wizard.staff.yes"));
					enabled.add(true);
				}
				case "writ" -> {
					options.add(Component.translatable("talk.jaymoskingdoms.wizard.writ.yes", WRIT_SILVER));
					enabled.add(Money.canPay(player, Money.worth(WRIT_SILVER)));
				}
				default -> {
					if (com.jaymoskingdoms.storm.StormWares.is(kind)) {
						options.add(com.jaymoskingdoms.storm.StormWares.line(player, kind));
						enabled.add(com.jaymoskingdoms.storm.StormWares.open(player, kind));
					} else {
						options.add(Restoration.optionLine(player, wizard, kind));
						enabled.add(Restoration.optionOpen(player, wizard, kind));
					}
				}
			}
		}
		Component words = staff ? Component.translatable("talk.jaymoskingdoms.wizard.staff", WRIT_SILVER)
			: writ ? Component.translatable("talk.jaymoskingdoms.wizard.writ", WRIT_SILVER) : Component.translatable("talk.jaymoskingdoms.healer.ask");
		ServerPlayNetworking.send(player, new TalkNet.Ask(wizard.getId(), Introductions.called(player, wizard), words, options, enabled));
	}

	/** An answer to the wizard's offer; false when it wasn't one (0.7.212: then perhaps a cleric's, {@link Restoration#answer}). */
	static boolean answer(ServerPlayer player, TalkNet.Answer answer) {
		Integer offer = WRIT_OFFERS.get(player.getUUID());
		if (offer == null || offer != answer.entityId()) {
			return Restoration.answer(player, answer) || ClassTeachers.answer(player, answer);
		}
		WRIT_OFFERS.remove(player.getUUID());
		List<String> kinds = OFFER_KINDS.remove(player.getUUID());
		if (kinds == null || answer.option() < 0 || answer.option() >= kinds.size() || !(player.level().getEntity(answer.entityId()) instanceof LivingEntity wizard)
			|| !CourtWizards.is(wizard) || wizard.distanceTo(player) > 8.0) {
			return true;
		}
		ServerLevel level = (ServerLevel) player.level();
		String kind = kinds.get(answer.option());
		if (kind.equals("staff") && wantsStaff(player)) {
			// the staff's recipe: into the recipe book, and said out loud
			player.awardRecipesByKey(List.of(STAFF_RECIPE));
			Speech.tell(level, wizard, player, Component.translatable("talk.jaymoskingdoms.wizard.staff.done"), Speech.GOLD);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.class.staff_recipe").withStyle(ChatFormatting.LIGHT_PURPLE));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
			return true;
		}
		if (com.jaymoskingdoms.storm.StormWares.is(kind)) {
			com.jaymoskingdoms.storm.StormWares.sell(player, wizard, kind);
			return true;
		}
		if (!kind.equals("writ")) {
			Restoration.serve(player, wizard, kind);
			return true;
		}
		if (!Money.canPay(player, Money.worth(WRIT_SILVER))) {
			return true;
		}
		Long last = player.getAttached(WRIT_BOUGHT);
		long now = level.getGameTime();
		if (last != null && now - last < WRIT_EVERY && now >= last) {
			return true;
		}
		Money.charge(player, Money.worth(WRIT_SILVER)); // (0.7.498) silver coins, not emeralds
		player.setAttached(WRIT_BOUGHT, player.level().getGameTime());
		player.getInventory().placeItemBackInInventory(new ItemStack(WRIT), Prediction.SERVER_ONLY);
		Speech.tell(level, wizard, player, Component.translatable("talk.jaymoskingdoms.wizard.writ.done"), Speech.GOLD);
		return true;
	}

	// ---- commands ------------------------------------------------------------------------------------------------

	/** {@code /kingdom class set|clear|get}, for ops. */
	public static LiteralArgumentBuilder<CommandSourceStack> command() {
		var players = Commands.argument("players", EntityArgument.players());
		for (PlayerClass cls : PlayerClass.values()) {
			LiteralArgumentBuilder<CommandSourceStack> name = Commands.literal(cls.key());
			if (cls.options.isEmpty()) {
				name.executes(c -> setCommand(c, cls, ""));
			} else {
				for (String option : cls.options) {
					name.then(Commands.literal(option).executes(c -> setCommand(c, cls, option)));
				}
			}
			players.then(name);
		}
		return Commands.literal("class").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("set").then(players))
			.then(Commands.literal("clear").then(Commands.argument("players", EntityArgument.players()).executes(c -> {
				int n = 0;
				for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
					clear(p);
					ask(p, true);
					n++;
				}
				int count = n;
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.class.cleared", count), true);
				return n;
			})))
			.then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player()).executes(c -> {
				ServerPlayer p = EntityArgument.getPlayer(c, "player");
				Chosen chosen = of(p);
				PlayerClass cls = chosen.playerClass();
				c.getSource().sendSuccess(() -> cls == null ? Component.translatable("command.jaymoskingdoms.class.none", p.getDisplayName())
					: Component.translatable("command.jaymoskingdoms.class.is", p.getDisplayName(), Component.translatable("class.jaymoskingdoms." + cls.key()),
						chosen.option().isEmpty() ? "" : " (" + chosen.option() + ")"), false);
				return 1;
			})));
	}

	private static int setCommand(CommandContext<CommandSourceStack> c, PlayerClass cls, String option) throws CommandSyntaxException {
		int n = 0;
		for (ServerPlayer p : EntityArgument.getPlayers(c, "players")) {
			set(p, cls, option);
			n++;
		}
		int count = n;
		c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.class.set", count, Component.translatable("class.jaymoskingdoms." + cls.key())), true);
		return n;
	}
}
