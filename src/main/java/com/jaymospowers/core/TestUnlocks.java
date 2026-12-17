package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.alchemy.Essence;
import com.jaymospowers.alchemy.Knowledge;
import com.jaymospowers.alchemy.Research;
import com.jaymospowers.api.Power;
import com.jaymospowers.armory.Twinblade;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.combat.Learning;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.costume.CostumePatterns;
import com.jaymospowers.costume.CostumeSets;
import com.jaymospowers.enchanting.EnchantRecipes;
import com.jaymospowers.enchanting.Enchanting;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.DynamicOps;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl;
import net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jspecify.annotations.Nullable;

/**
 * Unlock everything, for testing (Andy, 2026-12-17: "there needs to be a command to unlock everything, as creative isnt a
 * good enough solution. and commands require op anyway."). {@code /unlockall} needs no op: anyone may use it on themselves
 * while the server's testing switch is on ({@link #FILE}, {@code unlockall=true}, written on as the file is made; set it
 * false for release). Ops may always use it. {@code /unlockall <player>} does it for someone else (Andy's picks, 2026-12-17).
 * The Settings page has the same as buttons, for ops (client {@code menu.SettingsCatalog}).
 * <p>
 * It plays the big milestone fanfare once, as a real level does, and opens: this mod's part here ({@link #powers}: the power's every ability and
 * last Mastery rank and each power's own extras, every learnable swing, every boxing style mastered, every enchantment's
 * every level, every costume pattern, every recipe in the recipe book, all of alchemy, the twinblade, every expression), and Jaymo's Kingdoms' part
 * ({@code com.jaymoskingdoms.TestUnlocks}: the skill tree, Knowledge, world tiers, starts, earned heritages, Forms, styles,
 * spells, Valor, tongues, the bestiary). One with no power yet gets a pick of any power instead ({@link #PICK}: the powers
 * screen opens on every power, the Legendary Warrior-born Z Fighter among them), and that power comes unlocked too.
 * <p>
 * {@code /unlockall undo} puts back what the unlock changed: just before it runs, every saved mark of our mods on the player
 * is read, and after it, every one that changed is kept as it was ({@link #UNDO}). A second unlock keeps the first's
 * "before". A new character wipes our marks, the undo with them.
 */
public final class TestUnlocks {
	/** The switch, in the config folder. */
	static final String FILE = "jaymos-testing.properties";
	static final String KEY = "unlockall";
	/** What the unlock changed: {@code had} (each mark's value before, by id) and {@code fresh} (the ids it added). Saved, kept through death. */
	public static final AttachmentType<CompoundTag> UNDO = AttachmentRegistry.create(JaymosPowers.id("unlockall_undo"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());
	/**
	 * Owed a pick of any power by {@code /unlockall} (one who had none): the powers screen offers every power, and
	 * {@link Powers#choose} takes one ({@link #picked}). Saved, kept through death, synced to them (their screen).
	 */
	public static final AttachmentType<Boolean> PICK = AttachmentRegistry.create(JaymosPowers.id("unlockall_pick"),
		builder -> builder.persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/** On a picked power's id: the Z Fighter's legendary line (a Legendary Warrior-born). */
	public static final String LEGENDARY = "#legendary";
	/** The fanfare's colour (gold). */
	private static final int GOLD = 0xFFC94A;
	/** The mods whose marks are read for the undo. */
	private static final Set<String> OURS = Set.of(JaymosPowers.MOD_ID, "jaymoskingdoms", "jaymoskitchen");
	private static final String HAD = "had", FRESH = "fresh", RECIPES = "recipes";

	private static long readAt = Long.MIN_VALUE;
	private static boolean on = true;
	private static boolean lookedForKingdoms;
	private static @Nullable MethodHandle kingdomsUnlock, kingdomsUndo, kingdomsRefresh, kingdomsWarriorborn;

	private TestUnlocks() {
	}

	public static void init() {
		JaymosPowers.LOGGER.debug("unlockall attachments: {}, {}", UNDO, PICK);
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> command(dispatcher));
	}

	// ---- the switch -------------------------------------------------------------------------------------------------------

	/** Whether {@code /unlockall} is open to everyone: the switch file says so (made, switched on, the first time it's asked). */
	static boolean on() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve(FILE);
		try {
			if (!Files.exists(file)) {
				try (Writer w = Files.newBufferedWriter(file)) {
					w.write("# Jaymo's Powers testing switches.\n");
					w.write("# unlockall=true lets any player use /unlockall on themselves (no op needed). Set it to false for release.\n");
					w.write(KEY + "=true\n");
				}
			}
			long at = Files.getLastModifiedTime(file).toMillis();
			if (at != readAt) {
				Properties p = new Properties();
				try (Reader r = Files.newBufferedReader(file)) {
					p.load(r);
				}
				on = Boolean.parseBoolean(p.getProperty(KEY, "true").trim());
				readAt = at;
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't read {}: /unlockall stays {}", file, on ? "open" : "ops only", e);
		}
		return on;
	}

	private static boolean allowed(CommandSourceStack source) {
		return on() || Commands.LEVEL_GAMEMASTERS.check(source.permissions());
	}

	private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("unlockall").requires(TestUnlocks::allowed)
			.executes(c -> unlockCommand(c, c.getSource().getPlayerOrException()))
			.then(Commands.argument("player", EntityArgument.player())
				.executes(c -> unlockCommand(c, EntityArgument.getPlayer(c, "player"))))
			.then(Commands.literal("undo")
				.executes(c -> undoCommand(c, c.getSource().getPlayerOrException()))
				.then(Commands.argument("player", EntityArgument.player())
					.executes(c -> undoCommand(c, EntityArgument.getPlayer(c, "player"))))));
	}

	private static int unlockCommand(CommandContext<CommandSourceStack> c, ServerPlayer player) {
		unlock(player);
		// the big milestone fanfare, once (its gold line says what opened)
		Component chat = Component.translatable(player.hasAttached(PICK) ? "commands.jaymospowers.unlockall.done_pick" : "commands.jaymospowers.unlockall.done");
		Milestones.fanfare(player, Component.translatable("commands.jaymospowers.unlockall.title"),
			Component.translatable("commands.jaymospowers.unlockall.subtitle"), chat, GOLD, Milestones.GRAND);
		if (player.hasAttached(PICK)) {
			ServerPlayNetworking.send(player, new com.jaymospowers.net.PowerPayloads.OpenPowerPick());
		}
		if (c.getSource().getPlayer() != player) {
			c.getSource().sendSuccess(() -> Component.translatable("commands.jaymospowers.unlockall.done_for", player.getDisplayName()), true);
		}
		return 1;
	}

	private static int undoCommand(CommandContext<CommandSourceStack> c, ServerPlayer player) throws CommandSyntaxException {
		if (!undo(player)) {
			c.getSource().sendFailure(Component.translatable("commands.jaymospowers.unlockall.nothing", player.getDisplayName()));
			return 0;
		}
		player.sendSystemMessage(Component.translatable("commands.jaymospowers.unlockall.undone").withStyle(ChatFormatting.GRAY));
		if (c.getSource().getPlayer() != player) {
			c.getSource().sendSuccess(() -> Component.translatable("commands.jaymospowers.unlockall.undone_for", player.getDisplayName()), true);
		}
		return 1;
	}

	// ---- unlocking and undoing --------------------------------------------------------------------------------------------

	/** Unlocks everything for {@code player}, keeping what it changed for an undo. */
	public static void unlock(ServerPlayer player) {
		Set<String> taught = new LinkedHashSet<>();
		recorded(player, () -> {
			taught.addAll(recipes(player));
			powers(player);
			kingdoms(player, "unlock");
		});
		CompoundTag record = player.getAttachedOrElse(UNDO, new CompoundTag()).copy();
		ListTag recipes = record.getListOrEmpty(RECIPES).copy();
		taught.forEach(k -> recipes.add(StringTag.valueOf(k)));
		record.put(RECIPES, recipes);
		player.setAttached(UNDO, record);
		refresh(player);
		JaymosPowers.LOGGER.info("{} was given /unlockall", player.getScoreboardName());
	}

	/**
	 * {@code player}, owed a pick ({@link #PICK}), took {@code power} ({@code legendary}: Z Fighter as a Legendary
	 * Warrior-born, the heritage made Warrior-born first): it's theirs, and unlocked like the rest. False if no pick is owed.
	 */
	static boolean picked(ServerPlayer player, Power power, boolean legendary) {
		if (!player.getAttachedOrElse(PICK, false)) {
			return false;
		}
		recorded(player, () -> {
			player.removeAttached(PICK);
			boolean legend = legendary && power == com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE;
			if (legend) {
				kingdoms(player, "warriorborn");
			}
			OneHolder.bypassed(() -> Powers.set(player, power));
			if (legend) {
				com.jaymospowers.power.zfighter.ZFighterLegendary.bornLegend(player);
			}
			powers(player);
		});
		refresh(player);
		Component name = power.name().copy().withStyle(style -> style.withColor(power.color()).withBold(true));
		Milestones.fanfare(player, Component.translatable("message.jaymospowers.chosen", name),
			legendary ? Component.translatable("commands.jaymospowers.unlockall.legendary") : null, null, power.color(), Milestones.MAJOR);
		return true;
	}

	/** Runs {@code change} on {@code player}, keeping how every mark it changed was (the first time each was changed). */
	private static void recorded(ServerPlayer player, Runnable change) {
		Map<Identifier, Tag> before = marks(player);
		change.run();
		Map<Identifier, Tag> after = marks(player);
		CompoundTag record = player.getAttachedOrElse(UNDO, new CompoundTag()).copy();
		CompoundTag had = record.getCompoundOrEmpty(HAD);
		Set<String> fresh = new LinkedHashSet<>();
		for (Tag t : record.getListOrEmpty(FRESH)) {
			t.asString().ifPresent(fresh::add);
		}
		Set<Identifier> ids = new HashSet<>(before.keySet());
		ids.addAll(after.keySet());
		for (Identifier id : ids) {
			String key = id.toString();
			if (Objects.equals(before.get(id), after.get(id)) || had.contains(key) || fresh.contains(key)) {
				// (unchanged, or an earlier change already kept how it was)
				continue;
			}
			Tag was = before.get(id);
			if (was == null) {
				fresh.add(key);
			} else {
				had.put(key, was);
			}
		}
		record.put(HAD, had);
		ListTag list = new ListTag();
		fresh.forEach(k -> list.add(StringTag.valueOf(k)));
		record.put(FRESH, list);
		player.setAttached(UNDO, record);
	}

	/** Puts back what {@link #unlock} changed on {@code player}. False if it was never used on this character. */
	public static boolean undo(ServerPlayer player) {
		CompoundTag record = player.getAttached(UNDO);
		if (record == null) {
			return false;
		}
		DynamicOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		CompoundTag had = record.getCompoundOrEmpty(HAD);
		String powerKey = Powers.POWER.identifier().toString();
		boolean powerChanged = had.contains(powerKey) || record.getListOrEmpty(FRESH).stream().anyMatch(t -> t.asString().orElse("").equals(powerKey));
		if (powerChanged) {
			// a power taken from the pick lets go of its hold first (its own clean-up); the marks below put back the rest
			Powers.set(player, null);
		}
		for (String key : had.keySet()) {
			AttachmentType<?> type = type(key);
			Tag value = had.get(key);
			if (type == null || value == null || !put(player, type, value, ops)) {
				JaymosPowers.LOGGER.warn("Couldn't put back {}'s {} after /unlockall", player.getScoreboardName(), key);
			}
		}
		for (Tag t : record.getListOrEmpty(FRESH)) {
			AttachmentType<?> type = t.asString().map(TestUnlocks::type).orElse(null);
			if (type != null) {
				player.removeAttached(type);
			}
		}
		// the recipes it taught, forgotten again
		RecipeManager manager = player.level().getServer().getRecipeManager();
		List<RecipeHolder<?>> forget = new ArrayList<>();
		for (Tag t : record.getListOrEmpty(RECIPES)) {
			t.asString().map(Identifier::tryParse).map(id -> ResourceKey.create(Registries.RECIPE, id))
				.flatMap(manager::byKey).ifPresent(forget::add);
		}
		if (!forget.isEmpty()) {
			player.resetRecipes(forget);
		}
		player.removeAttached(UNDO);
		kingdoms(player, "undo");
		Power power = Powers.of(player);
		if (powerChanged && power != null) {
			power.onGained(player);
		}
		refresh(player);
		JaymosPowers.LOGGER.info("{} undid /unlockall", player.getScoreboardName());
		return true;
	}

	/** Every saved mark of our mods on {@code player}, as it would be saved. */
	private static Map<Identifier, Tag> marks(ServerPlayer player) {
		Map<Identifier, Tag> out = new HashMap<>();
		if (!(player instanceof AttachmentTargetImpl target) || target.fabric_getAttachments() == null) {
			return out;
		}
		DynamicOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		for (Map.Entry<AttachmentType<?>, ?> e : target.fabric_getAttachments().entrySet()) {
			AttachmentType<?> type = e.getKey();
			Identifier id = type.identifier();
			if (!OURS.contains(id.getNamespace()) || type == UNDO || !type.isPersistent() || type.persistenceCodec() == null) {
				continue;
			}
			encode(type, e.getValue(), ops).ifPresent(t -> out.put(id, t));
		}
		return out;
	}

	@SuppressWarnings("unchecked")
	private static <A> java.util.Optional<Tag> encode(AttachmentType<A> type, Object value, DynamicOps<Tag> ops) {
		try {
			return Objects.requireNonNull(type.persistenceCodec()).encodeStart(ops, (A)value).result();
		} catch (RuntimeException e) {
			return java.util.Optional.empty();
		}
	}

	private static <A> boolean put(ServerPlayer player, AttachmentType<A> type, Tag value, DynamicOps<Tag> ops) {
		try {
			A a = Objects.requireNonNull(type.persistenceCodec()).parse(ops, value).result().orElse(null);
			if (a == null) {
				return false;
			}
			player.setAttached(type, a);
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	private static @Nullable AttachmentType<?> type(String key) {
		Identifier id = Identifier.tryParse(key);
		return id == null ? null : AttachmentRegistryImpl.get(id);
	}

	/** What hangs off the marks put on again: rank perks and the like (Kingdoms' skill-tree stats too). */
	private static void refresh(ServerPlayer player) {
		Training.applyPerks(player);
		kingdoms(player, "refresh");
	}

	/**
	 * Every recipe in the recipe book, so every craft a teacher or a class hands out (staffs, holy symbols, sprigs, seals,
	 * gadgets) can be made too. Returns the ones it taught, for the undo.
	 */
	private static Set<String> recipes(ServerPlayer player) {
		Set<String> taught = new LinkedHashSet<>();
		List<RecipeHolder<?>> all = new ArrayList<>();
		for (RecipeHolder<?> recipe : player.level().getServer().getRecipeManager().getRecipes()) {
			if (!player.getRecipeBook().contains(recipe.id())) {
				all.add(recipe);
				taught.add(recipe.id().identifier().toString());
			}
		}
		if (!all.isEmpty()) {
			player.awardRecipes(all);
		}
		return taught;
	}

	// ---- this mod's part --------------------------------------------------------------------------------------------------

	/** Everything Jaymo's Powers holds back from {@code player}. */
	static void powers(ServerPlayer player) {
		Power power = Powers.of(player);
		if (power == null) {
			// none yet: a pick of any power (the powers screen), unlocked like the rest once taken
			player.setAttached(PICK, true);
		} else {
			// every ability (as a power given by hand has them) and the last Mastery rank
			Mastery.unlockAll(player);
			player.setAttached(Mastery.RANK_POINTS, Training.RANK_AT[Training.RANKS]);
			Roads.learned(player);
			// each power's own extras
			com.jaymospowers.power.zfighter.ZFighterTraining.unlockAll(player);
			if (com.jaymospowers.power.xenoform.XenoformPower.has(player)) {
				com.jaymospowers.power.xenoform.XenoForms.all().forEach(f -> com.jaymospowers.power.xenoform.XenoformPower.unlock(player, f));
			}
		}
		// every swing a weapon offers past its own, learnt (Learning)
		Set<String> swings = new LinkedHashSet<>(player.getAttachedOrElse(Learning.LEARNT, List.of()));
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			List<String> attacks;
			try {
				attacks = BetterCombatClash.attacks(stack);
			} catch (RuntimeException | LinkageError e) {
				continue;
			}
			for (int i = Math.max(0, BetterCombatClash.own(stack)); i < attacks.size(); i++) {
				swings.add(Learning.SWING + attacks.get(i));
			}
		}
		player.setAttached(Learning.LEARNT, List.copyOf(swings));
		player.removeAttached(Learning.PROGRESS);
		// every boxing style, mastered
		for (Boxing.Style style : Boxing.Style.values()) {
			Boxing.setLevel(player, style, Boxing.MAX_LEVEL);
		}
		// every enchantment's every level
		Map<String, Integer> enchants = new HashMap<>(player.getAttachedOrElse(Enchanting.LEARNED, Map.of()));
		player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(holder -> {
			Holder<Enchantment> h = holder;
			enchants.merge(h.getRegisteredName(), EnchantRecipes.maxLevel(h), Math::max);
		});
		player.setAttached(Enchanting.LEARNED, Map.copyOf(enchants));
		// every costume pattern
		for (CostumeSets.Piece piece : CostumePatterns.all()) {
			CostumePatterns.learn(player, piece);
		}
		// all of alchemy: every essence seen, every entry read
		Knowledge.State was = Knowledge.of(player);
		Set<String> research = new HashSet<>(was.research());
		for (Research.Entry entry : Research.all()) {
			research.add(entry.id());
		}
		player.setAttached(Knowledge.KNOWLEDGE, new Knowledge.State(Set.copyOf(EnumSet.allOf(Essence.class)), was.insight(), Set.copyOf(research)));
		player.setAttached(Twinblade.KNOWN, true);
		player.setAttached(Expressions.LEARNED, (1 << Expressions.TICKS.length) - 1);
		player.setAttached(com.jaymospowers.core.within.Within.TAUGHT, true);
	}

	// ---- Jaymo's Kingdoms' part -------------------------------------------------------------------------------------------

	/** Kingdoms' {@code TestUnlocks.<what>(ServerPlayer)}, if Kingdoms is here. */
	private static void kingdoms(ServerPlayer player, String what) {
		if (!lookedForKingdoms) {
			lookedForKingdoms = true;
			try {
				Class<?> k = Class.forName("com.jaymoskingdoms.TestUnlocks");
				MethodType t = MethodType.methodType(void.class, ServerPlayer.class);
				kingdomsUnlock = MethodHandles.publicLookup().findStatic(k, "unlock", t);
				kingdomsUndo = MethodHandles.publicLookup().findStatic(k, "undo", t);
				kingdomsRefresh = MethodHandles.publicLookup().findStatic(k, "refresh", t);
				kingdomsWarriorborn = MethodHandles.publicLookup().findStatic(k, "warriorborn", t);
			} catch (ReflectiveOperationException | LinkageError e) {
				// (no Kingdoms)
			}
		}
		MethodHandle handle = switch (what) {
			case "unlock" -> kingdomsUnlock;
			case "undo" -> kingdomsUndo;
			case "warriorborn" -> kingdomsWarriorborn;
			default -> kingdomsRefresh;
		};
		if (handle == null) {
			return;
		}
		try {
			handle.invoke(player);
		} catch (Throwable e) {
			JaymosPowers.LOGGER.error("Kingdoms' /unlockall {} failed for {}", what, player.getScoreboardName(), e);
		}
	}
}
