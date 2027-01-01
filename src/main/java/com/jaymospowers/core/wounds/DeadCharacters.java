package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.core.OneHolder;
import com.jaymospowers.core.Powers;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.impl.attachment.AttachmentRegistryImpl;
import net.fabricmc.fabric.impl.attachment.AttachmentTargetImpl;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

/**
 * Andy, 2026-12-03: "can we add a command to restore a dead character? this smp isnt intended to be hardcore, but deaths will
 * be final. this will be for testing." Each character whose life ends is kept on the server, where no player can reach it,
 * and an op can bring it back:
 * <ul>
 * <li>{@code /deadcharacters list [player]}: the kept characters, newest first;</li>
 * <li>{@code /deadcharacters restore <player> [which]}: brings back {@code which} (1, the newest, by default). Someone not on
 * their feet (away, or on the death screen) gets it back as soon as they are.</li>
 * </ul>
 * Gamemasters only: the command, and its names in tab completion, are hidden from everyone else. Deaths stay final in play.
 * <p>
 * <b>When a character is kept.</b> At the final death itself ({@link #dying}, before anything is dropped), and when a life ends
 * without one ({@link #lifeEnds}: chosen to reincarnate, or lost in the Other World). Also the life a restore replaces, so a
 * restore can be undone. The newest {@link #KEPT_MAX} of each player are kept, in {@code <world>/jaymospowers/dead_characters}.
 * <p>
 * <b>What is kept.</b> Every saved mark of ours that would outlast a death (power, skills and their trees, class, heritage,
 * story, Valor, karma, bonds, quests, reputation, scars, lost limbs, backpack...), all they carried and wore, the ender chest,
 * the baubles, experience, the body's own stats (base health and the like, with their lasting perks), their spawn point, their
 * good effects, and through Kingdoms ({@code com.jaymoskingdoms.KeptLives}) their MCA look and name, the banks, and how the
 * world remembers that life. A restored character stands up whole: the wounds, breaks and timers they died of don't come back.
 * <p>
 * Not undone: what forgot the old life at once when it ended (villagers then about, animals gone wild, companions lost, a
 * party left, an heir paid), and the gear left with the body, which is still where they fell.
 */
public final class DeadCharacters {
	/** How many characters are kept per player. */
	static final int KEPT_MAX = 10;
	/** How many lines a list shows at most. */
	static final int LIST_MAX = 20;
	/** Ours, but no part of the character: the life's end itself, and its black screen. */
	private static final Set<Identifier> NOT_KEPT = Set.of(
		JaymosPowers.id("mortality_final"), JaymosPowers.id("mortality_reborning"), JaymosPowers.id("mortality_wake_line"),
		JaymosPowers.id("mortality_turn_tint"));

	/** Players to be given a kept character back once they're on their feet: id → the file. */
	private static final Map<UUID, Path> OWED = new LinkedHashMap<>();

	private static boolean lookedForKingdoms;
	private static @Nullable MethodHandle kingdomsKeep, kingdomsBringBack;

	private DeadCharacters() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> command(dispatcher));
		ServerLifecycleEvents.SERVER_STARTED.register(DeadCharacters::loadOwed);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OWED.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (OWED.isEmpty() || server.getTickCount() % 20 != 0) {
				return;
			}
			for (Map.Entry<UUID, Path> e : List.copyOf(OWED.entrySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player != null && player.isAlive()) {
					forgetOwed(server, e.getKey());
					restore(player, e.getValue());
				}
			}
		});
	}

	// ---- keeping ----------------------------------------------------------------------------------------------------------

	/**
	 * (From the start of {@code ServerPlayer.die}) {@code player} is dying: a final death is kept now, before anything they
	 * carry or wear is dropped. One kept already for this death (a rewound one, a second death before the rebirth) stands.
	 */
	public static void dying(ServerPlayer player) {
		try {
			if (!Mortality.isFinal(player) || player.isCreative() || player.isSpectator()) {
				return;
			}
			MinecraftServer server = player.level().getServer();
			if (pending(server, player.getUUID()) != null) {
				return;
			}
			keep(player, player.getAttachedOrElse(Mortality.FINAL, "final"), true);
			com.jaymospowers.power.web.BlackDead.died(player);
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.error("Couldn't keep {}'s dead character", player.getScoreboardName(), e);
		}
	}

	/**
	 * ({@link Mortality#endLife}) {@code player}'s life ends now: the character kept at its final death is no longer waiting,
	 * or, with none (chosen to reincarnate, lost in the Other World), it is kept now, as it is.
	 */
	static void lifeEnds(ServerPlayer player) {
		try {
			MinecraftServer server = player.level().getServer();
			Path pending = pending(server, player.getUUID());
			if (pending != null) {
				CompoundTag tag = read(pending);
				if (tag != null) {
					tag.putBoolean("pending", false);
					write(pending, tag);
				}
				return;
			}
			keep(player, player.getAttachedOrElse(Mortality.FINAL, "final"), false);
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.error("Couldn't keep {}'s dead character", player.getScoreboardName(), e);
		}
	}

	/** ({@link Mortality#undoFinal}) A Chrono rewound {@code player}'s final death: the character kept at it is dropped. */
	static void notDead(ServerPlayer player) {
		Path pending = pending(player.level().getServer(), player.getUUID());
		if (pending != null) {
			com.jaymospowers.power.web.BlackDead.lives(player);
			try {
				Files.deleteIfExists(pending);
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't drop {}'s kept character", player.getScoreboardName(), e);
			}
		}
	}

	/** Keeps {@code player}'s character as it is now ({@code how}: how it ended; {@code pending}: the rebirth is still to come). */
	static @Nullable Path keep(ServerPlayer player, String how, boolean pending) {
		MinecraftServer server = player.level().getServer();
		DynamicOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		CompoundTag tag = new CompoundTag();
		tag.putString("uuid", player.getUUID().toString());
		tag.putString("name", player.getGameProfile().name());
		tag.putLong("kept", System.currentTimeMillis());
		tag.putString("how", how);
		tag.putBoolean("pending", pending);
		tag.putString("dimension", player.level().dimension().identifier().toString());
		tag.putInt("x", player.getBlockX());
		tag.putInt("y", player.getBlockY());
		tag.putInt("z", player.getBlockZ());
		Power power = Powers.of(player);
		if (power != null) {
			tag.putString("power", power.id().toString());
		}
		// their marks: those of our mods' that are saved and would outlast a death
		CompoundTag marks = new CompoundTag();
		if (player instanceof AttachmentTargetImpl target && target.fabric_getAttachments() != null) {
			for (Map.Entry<AttachmentType<?>, ?> e : target.fabric_getAttachments().entrySet()) {
				AttachmentType<?> type = e.getKey();
				Identifier id = type.identifier();
				if (!Mortality.ours(id) || NOT_KEPT.contains(id) || !type.isPersistent() || !type.copyOnDeath() || type.persistenceCodec() == null) {
					continue;
				}
				encode(type.persistenceCodec(), e.getValue(), ops).ifPresentOrElse(t -> marks.put(id.toString(), t),
					() -> JaymosPowers.LOGGER.warn("Couldn't keep {}'s {} for a restore", player.getScoreboardName(), id));
			}
		}
		tag.put("marks", marks);
		tag.put("inventory", stacks(player.getInventory(), ops));
		tag.put("ender", stacks(player.getEnderChestInventory(), ops));
		ListTag baubles = new ListTag();
		List<ItemStack> worn = Baubles.worn(player);
		for (int i = 0; i < worn.size(); i++) {
			ItemStack stack = worn.get(i);
			if (!stack.isEmpty()) {
				int slot = i;
				ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(t -> {
					CompoundTag at = new CompoundTag();
					at.putInt("slot", slot);
					at.put("item", t);
					baubles.add(at);
				});
			}
		}
		tag.put("baubles", baubles);
		tag.putInt("xp_level", player.experienceLevel);
		tag.putFloat("xp_progress", player.experienceProgress);
		tag.putInt("xp_total", player.totalExperience);
		tag.putInt("food", player.getFoodData().getFoodLevel());
		tag.putFloat("saturation", player.getFoodData().getSaturationLevel());
		ListTag effects = new ListTag();
		for (MobEffectInstance effect : player.getActiveEffects()) {
			if (effect.getEffect().value().isBeneficial()) {
				MobEffectInstance.CODEC.encodeStart(ops, effect).result().ifPresent(effects::add);
			}
		}
		tag.put("effects", effects);
		ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
		if (respawn != null) {
			ServerPlayer.RespawnConfig.CODEC.encodeStart(ops, respawn).result().ifPresent(t -> tag.put("respawn", t));
		}
		AttributeInstance.Packed.LIST_CODEC.encodeStart(ops, player.getAttributes().pack()).result().ifPresent(t -> tag.put("attributes", t));
		CompoundTag kingdoms = kingdomsKeep(player);
		if (kingdoms != null) {
			tag.put("kingdoms", kingdoms);
		}
		Path dir = dir(server, player.getUUID());
		Path file = dir.resolve(System.currentTimeMillis() + ".dat");
		try {
			Files.createDirectories(dir);
			if (pending) {
				// (an older one still waiting was never born again: a rewind the game didn't tell us of)
				for (Path old : files(dir)) {
					CompoundTag t = read(old);
					if (t != null && t.getBooleanOr("pending", false)) {
						t.putBoolean("pending", false);
						write(old, t);
					}
				}
			}
			NbtIo.writeCompressed(tag, file);
			List<Path> all = files(dir);
			for (int i = KEPT_MAX; i < all.size(); i++) {
				Files.deleteIfExists(all.get(i));
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.error("Couldn't write {}'s dead character", player.getScoreboardName(), e);
			return null;
		}
		JaymosPowers.LOGGER.info("Kept {}'s character ({}, {} marks) for an op's restore", player.getScoreboardName(), how, marks.size());
		return file;
	}

	@SuppressWarnings("unchecked")
	private static <A> java.util.Optional<Tag> encode(Codec<A> codec, Object value, DynamicOps<Tag> ops) {
		try {
			return codec.encodeStart(ops, (A)value).result();
		} catch (RuntimeException e) {
			return java.util.Optional.empty();
		}
	}

	private static ListTag stacks(net.minecraft.world.Container container, DynamicOps<Tag> ops) {
		ListTag list = new ListTag();
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack stack = container.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			int slot = i;
			ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(t -> {
				CompoundTag at = new CompoundTag();
				at.putInt("slot", slot);
				at.put("item", t);
				list.add(at);
			});
		}
		return list;
	}

	// ---- bringing back ----------------------------------------------------------------------------------------------------

	/**
	 * {@code player} (alive) is given back the character kept in {@code file}: the life they have now is kept first (so this
	 * can be undone), then wiped, and the old one's marks, gear, body and standing in the world put back. They stand whole
	 * where they are.
	 */
	static boolean restore(ServerPlayer player, Path file) {
		CompoundTag tag = read(file);
		if (tag == null) {
			return false;
		}
		keep(player, "replaced", false);
		DynamicOps<Tag> ops = player.registryAccess().createSerializationContext(NbtOps.INSTANCE);
		player.closeContainer();
		// the new life's power goes as a power goes (what it had running ends)
		if (Powers.of(player) != null) {
			Powers.set(player, null);
		}
		Mortality.wipe(player);
		CompoundTag marks = tag.getCompoundOrEmpty("marks");
		int put = 0;
		for (String key : marks.keySet()) {
			Identifier id = Identifier.tryParse(key);
			AttachmentType<?> type = id == null ? null : AttachmentRegistryImpl.get(id);
			Tag value = marks.get(key);
			if (type == null || type.persistenceCodec() == null || value == null || !putMark(player, type, value, ops)) {
				JaymosPowers.LOGGER.warn("Couldn't bring back {}'s {}", player.getScoreboardName(), key);
				continue;
			}
			put++;
		}
		Power power = Powers.of(player);
		OneHolder.record(player, power);
		putStacks(player.getInventory(), tag.getListOrEmpty("inventory"), ops);
		putStacks(player.getEnderChestInventory(), tag.getListOrEmpty("ender"), ops);
		List<ItemStack> worn = new ArrayList<>(java.util.Collections.nCopies(Baubles.worn(player).size(), ItemStack.EMPTY));
		for (Tag t : tag.getListOrEmpty("baubles")) {
			if (t instanceof CompoundTag at) {
				int slot = at.getIntOr("slot", -1);
				Tag item = at.get("item");
				if (slot >= 0 && slot < worn.size() && item != null) {
					ItemStack.CODEC.parse(ops, item).result().ifPresent(stack -> worn.set(slot, stack));
				}
			}
		}
		Baubles.setWorn(player, worn);
		// the body's own stats and their lasting perks as the old life had them (what is worn adds its own as ever)
		Tag attributes = tag.get("attributes");
		if (attributes != null) {
			AttributeInstance.Packed.LIST_CODEC.parse(ops, attributes).result().ifPresent(packed -> {
				for (AttributeInstance.Packed now : player.getAttributes().pack()) {
					AttributeInstance instance = player.getAttributes().getInstance(now.attribute());
					if (instance != null) {
						for (net.minecraft.world.entity.ai.attributes.AttributeModifier m : now.modifiers()) {
							instance.removeModifier(m.id());
						}
						player.getAttributes().resetBaseValue(now.attribute());
					}
				}
				player.getAttributes().apply(packed);
			});
		}
		player.experienceProgress = tag.getFloatOr("xp_progress", 0.0F);
		player.totalExperience = tag.getIntOr("xp_total", 0);
		player.setExperienceLevels(tag.getIntOr("xp_level", 0));
		player.removeAllEffects();
		for (Tag t : tag.getListOrEmpty("effects")) {
			MobEffectInstance.CODEC.parse(ops, t).result().ifPresent(player::addEffect);
		}
		Tag respawn = tag.get("respawn");
		player.setRespawnPosition(respawn == null ? null : ServerPlayer.RespawnConfig.CODEC.parse(ops, respawn).result().orElse(null), false);
		// whole again: the death's wounds, breaks and timers don't come back with them
		Mortality.restored(player);
		CompoundTag kingdoms = tag.getCompoundOrEmpty("kingdoms");
		if (!kingdoms.isEmpty()) {
			kingdomsBringBack(player, kingdoms);
		}
		player.setHealth(player.getMaxHealth());
		player.getFoodData().setFoodLevel(tag.getIntOr("food", 20));
		player.getFoodData().setSaturation(tag.getFloatOr("saturation", 5.0F));
		player.inventoryMenu.broadcastChanges();
		player.sendSystemMessage(Component.translatable("message.jaymospowers.dead_characters.restored").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
		tag.putLong("restored", System.currentTimeMillis());
		tag.putBoolean("pending", false);
		write(file, tag);
		JaymosPowers.LOGGER.info("Brought back {}'s character from {} ({} marks)", player.getScoreboardName(), file.getFileName(), put);
		return true;
	}

	@SuppressWarnings("unchecked")
	private static <A> boolean putMark(ServerPlayer player, AttachmentType<A> type, Tag value, DynamicOps<Tag> ops) {
		try {
			A a = type.persistenceCodec().parse(ops, value).result().orElse(null);
			if (a == null) {
				return false;
			}
			player.setAttached(type, a);
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	private static void putStacks(net.minecraft.world.Container container, ListTag list, DynamicOps<Tag> ops) {
		container.clearContent();
		for (Tag t : list) {
			if (t instanceof CompoundTag at) {
				int slot = at.getIntOr("slot", -1);
				Tag item = at.get("item");
				if (slot >= 0 && slot < container.getContainerSize() && item != null) {
					ItemStack.CODEC.parse(ops, item).result().ifPresent(stack -> container.setItem(slot, stack));
				}
			}
		}
	}

	// ---- Kingdoms -----------------------------------------------------------------------------------------------------------

	private static void lookForKingdoms() {
		if (lookedForKingdoms) {
			return;
		}
		lookedForKingdoms = true;
		try {
			Class<?> kept = Class.forName("com.jaymoskingdoms.KeptLives");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			kingdomsKeep = lookup.findStatic(kept, "keep", MethodType.methodType(CompoundTag.class, ServerPlayer.class));
			kingdomsBringBack = lookup.findStatic(kept, "bringBack", MethodType.methodType(void.class, ServerPlayer.class, CompoundTag.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			kingdomsKeep = null;
			kingdomsBringBack = null;
		}
	}

	private static @Nullable CompoundTag kingdomsKeep(ServerPlayer player) {
		lookForKingdoms();
		if (kingdomsKeep == null) {
			return null;
		}
		try {
			return (CompoundTag)kingdomsKeep.invokeExact(player);
		} catch (Throwable e) {
			JaymosPowers.LOGGER.warn("Kingdoms couldn't keep {}'s character", player.getScoreboardName(), e);
			return null;
		}
	}

	private static void kingdomsBringBack(ServerPlayer player, CompoundTag kept) {
		lookForKingdoms();
		if (kingdomsBringBack == null) {
			return;
		}
		try {
			kingdomsBringBack.invokeExact(player, kept);
		} catch (Throwable e) {
			JaymosPowers.LOGGER.warn("Kingdoms couldn't bring back {}'s character", player.getScoreboardName(), e);
		}
	}

	// ---- the store ----------------------------------------------------------------------------------------------------------

	private static Path root(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve(JaymosPowers.MOD_ID).resolve("dead_characters");
	}

	private static Path dir(MinecraftServer server, UUID id) {
		return root(server).resolve(id.toString());
	}

	/** The kept characters in {@code dir}, newest first. */
	private static List<Path> files(Path dir) {
		if (!Files.isDirectory(dir)) {
			return List.of();
		}
		try (Stream<Path> s = Files.list(dir)) {
			return s.filter(p -> p.getFileName().toString().endsWith(".dat"))
				.sorted(Comparator.comparingLong(DeadCharacters::stamp).reversed()).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	private static long stamp(Path file) {
		String name = file.getFileName().toString();
		try {
			return Long.parseLong(name.substring(0, name.length() - ".dat".length()));
		} catch (NumberFormatException e) {
			return 0L;
		}
	}

	/** The character kept at {@code id}'s final death that is still waiting for the rebirth, if any. */
	private static @Nullable Path pending(MinecraftServer server, UUID id) {
		for (Path file : files(dir(server, id))) {
			CompoundTag tag = read(file);
			if (tag != null && tag.getBooleanOr("pending", false)) {
				return file;
			}
		}
		return null;
	}

	private static @Nullable CompoundTag read(Path file) {
		try {
			return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the kept character {}", file, e);
			return null;
		}
	}

	private static void write(Path file, CompoundTag tag) {
		try {
			NbtIo.writeCompressed(tag, file);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't write the kept character {}", file, e);
		}
	}

	/** One kept character, as a list shows it. */
	private record Kept(UUID id, String name, Path file, CompoundTag tag) {
	}

	/** Every player's kept characters, by player, newest first. */
	private static Map<UUID, List<Kept>> all(MinecraftServer server) {
		Map<UUID, List<Kept>> out = new LinkedHashMap<>();
		Path root = root(server);
		if (!Files.isDirectory(root)) {
			return out;
		}
		List<Path> dirs;
		try (Stream<Path> s = Files.list(root)) {
			dirs = s.filter(Files::isDirectory).toList();
		} catch (IOException e) {
			return out;
		}
		for (Path dir : dirs) {
			UUID id;
			try {
				id = UUID.fromString(dir.getFileName().toString());
			} catch (IllegalArgumentException e) {
				continue;
			}
			List<Kept> kept = new ArrayList<>();
			for (Path file : files(dir)) {
				CompoundTag tag = read(file);
				if (tag != null) {
					kept.add(new Kept(id, tag.getStringOr("name", id.toString()), file, tag));
				}
			}
			if (!kept.isEmpty()) {
				out.put(id, kept);
			}
		}
		return out;
	}

	/** The kept characters of the player called {@code name} (their username, any case), newest first. */
	private static List<Kept> of(MinecraftServer server, String name) {
		ServerPlayer online = server.getPlayerList().getPlayerByName(name);
		Map<UUID, List<Kept>> all = all(server);
		if (online != null && all.containsKey(online.getUUID())) {
			return all.get(online.getUUID());
		}
		for (List<Kept> kept : all.values()) {
			if (kept.get(0).name().equalsIgnoreCase(name)) {
				return kept;
			}
		}
		return List.of();
	}

	private static void loadOwed(MinecraftServer server) {
		OWED.clear();
		for (List<Kept> kept : all(server).values()) {
			Path marker = kept.get(0).file().resolveSibling("owed");
			if (!Files.isRegularFile(marker)) {
				continue;
			}
			try {
				Path file = marker.resolveSibling(Files.readString(marker).strip());
				if (Files.isRegularFile(file)) {
					OWED.put(kept.get(0).id(), file);
				} else {
					Files.deleteIfExists(marker);
				}
			} catch (IOException e) {
				JaymosPowers.LOGGER.warn("Couldn't read who is owed a character", e);
			}
		}
	}

	private static void owe(MinecraftServer server, UUID id, Path file) {
		OWED.put(id, file);
		try {
			Files.writeString(dir(server, id).resolve("owed"), file.getFileName().toString());
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't note that {} is owed a character", id, e);
		}
	}

	private static void forgetOwed(MinecraftServer server, UUID id) {
		OWED.remove(id);
		try {
			Files.deleteIfExists(dir(server, id).resolve("owed"));
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't clear that {} is owed a character", id, e);
		}
	}

	// ---- the command ----------------------------------------------------------------------------------------------------------

	private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("deadcharacters")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("list")
				.executes(c -> list(c.getSource(), null))
				.then(Commands.argument("player", StringArgumentType.word())
					.suggests((c, b) -> SharedSuggestionProvider.suggest(names(c.getSource().getServer()), b))
					.executes(c -> list(c.getSource(), StringArgumentType.getString(c, "player")))))
			.then(Commands.literal("restore")
				.then(Commands.argument("player", StringArgumentType.word())
					.suggests((c, b) -> SharedSuggestionProvider.suggest(names(c.getSource().getServer()), b))
					.executes(c -> restore(c.getSource(), StringArgumentType.getString(c, "player"), 1))
					.then(Commands.argument("which", IntegerArgumentType.integer(1, KEPT_MAX))
						.executes(c -> restore(c.getSource(), StringArgumentType.getString(c, "player"), IntegerArgumentType.getInteger(c, "which")))))));
	}

	private static List<String> names(MinecraftServer server) {
		Set<String> out = new HashSet<>();
		for (List<Kept> kept : all(server).values()) {
			out.add(kept.get(0).name());
		}
		return out.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList();
	}

	private static int list(CommandSourceStack source, @Nullable String name) {
		MinecraftServer server = source.getServer();
		List<Kept> shown = new ArrayList<>();
		Map<Kept, Integer> which = new java.util.HashMap<>();
		if (name != null) {
			List<Kept> kept = of(server, name);
			for (int i = 0; i < kept.size(); i++) {
				shown.add(kept.get(i));
				which.put(kept.get(i), i + 1);
			}
		} else {
			for (List<Kept> kept : all(server).values()) {
				for (int i = 0; i < kept.size(); i++) {
					shown.add(kept.get(i));
					which.put(kept.get(i), i + 1);
				}
			}
			shown.sort(Comparator.comparingLong((Kept k) -> k.tag().getLongOr("kept", 0L)).reversed());
		}
		if (shown.isEmpty()) {
			source.sendFailure(name == null ? Component.translatable("commands.jaymospowers.dead_characters.none")
				: Component.translatable("commands.jaymospowers.dead_characters.none_for", name));
			return 0;
		}
		source.sendSuccess(() -> Component.translatable("commands.jaymospowers.dead_characters.header"), false);
		long now = System.currentTimeMillis();
		for (Kept k : shown.subList(0, Math.min(LIST_MAX, shown.size()))) {
			CompoundTag t = k.tag();
			int n = which.get(k);
			String run = "/deadcharacters restore " + k.name() + " " + n;
			String character = t.getCompoundOrEmpty("kingdoms").getStringOr("name", "");
			MutableComponent line = Component.translatable("commands.jaymospowers.dead_characters.line", k.name(), n,
				character.isBlank() || character.equals(k.name()) ? Component.empty() : Component.literal(" (" + character + ")"),
				ago(now - t.getLongOr("kept", now)), how(t.getStringOr("how", "final")),
				t.getStringOr("dimension", "?").replace("minecraft:", "") + " " + t.getIntOr("x", 0) + " " + t.getIntOr("y", 0) + " " + t.getIntOr("z", 0),
				t.contains("power") ? Component.literal(t.getStringOr("power", "").replace(JaymosPowers.MOD_ID + ":", "")) : Component.translatable("commands.jaymospowers.dead_characters.no_power"));
			if (t.contains("restored")) {
				line.append(Component.translatable("commands.jaymospowers.dead_characters.was_restored", ago(now - t.getLongOr("restored", now))).withStyle(ChatFormatting.GREEN));
			} else if (t.getBooleanOr("pending", false)) {
				line.append(Component.translatable("commands.jaymospowers.dead_characters.waiting").withStyle(ChatFormatting.GRAY));
			}
			line.withStyle(style -> style.withClickEvent(new ClickEvent.SuggestCommand(run))
				.withHoverEvent(new HoverEvent.ShowText(Component.translatable("commands.jaymospowers.dead_characters.click", run))));
			source.sendSuccess(() -> line, false);
		}
		return shown.size();
	}

	private static Component how(String how) {
		return switch (how) {
			case Reincarnate.CHOSEN -> Component.translatable("commands.jaymospowers.dead_characters.how.chosen");
			case Reincarnate.COMMANDED -> Component.translatable("commands.jaymospowers.dead_characters.how.commanded");
			case "replaced" -> Component.translatable("commands.jaymospowers.dead_characters.how.replaced");
			case "other" -> Component.translatable("commands.jaymospowers.dead_characters.how.other");
			default -> Component.translatable("commands.jaymospowers.dead_characters.how.died", how.replace('_', ' '));
		};
	}

	private static String ago(long ms) {
		long m = Math.max(0L, ms) / 60000L, h = m / 60L, d = h / 24L;
		return d > 0 ? String.format(Locale.ROOT, "%dd %dh", d, h % 24L) : h > 0 ? String.format(Locale.ROOT, "%dh %dm", h, m % 60L) : m + "m";
	}

	private static int restore(CommandSourceStack source, String name, int which) {
		MinecraftServer server = source.getServer();
		List<Kept> kept = of(server, name);
		if (kept.isEmpty()) {
			source.sendFailure(Component.translatable("commands.jaymospowers.dead_characters.none_for", name));
			return 0;
		}
		if (which > kept.size()) {
			source.sendFailure(Component.translatable("commands.jaymospowers.dead_characters.only", kept.get(0).name(), kept.size()));
			return 0;
		}
		Kept k = kept.get(which - 1);
		String ago = ago(System.currentTimeMillis() - k.tag().getLongOr("kept", 0L));
		ServerPlayer player = server.getPlayerList().getPlayer(k.id());
		if (player == null || !player.isAlive()) {
			owe(server, k.id(), k.file());
			source.sendSuccess(() -> Component.translatable("commands.jaymospowers.dead_characters.owed", k.name(), ago), true);
			return 1;
		}
		forgetOwed(server, k.id());
		if (!restore(player, k.file())) {
			source.sendFailure(Component.translatable("commands.jaymospowers.dead_characters.unreadable", k.name()));
			return 0;
		}
		source.sendSuccess(() -> Component.translatable("commands.jaymospowers.dead_characters.done", k.name(), ago), true);
		return 1;
	}
}
