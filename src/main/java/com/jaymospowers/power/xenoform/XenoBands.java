package com.jaymospowers.power.xenoform;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jspecify.annotations.Nullable;

/**
 * The world's Xeno-Band (and the rival band): who wears each, how many band items are loose, and the wrist bauble
 * lifecycle that puts a band on and takes it off.
 * <ul>
 * <li>Put on in the wrist bauble slot ({@link Baubles#WRIST_SLOT}): Xenoform takes over as the wearer's active power
 * ({@link Powers#of}), carrying the band's aliens, upgrades and style. Someone without a power gets all of it; someone
 * with another power wears it at {@link #BESIDE_CHARGE} charge and without Ultimates, and gets their own power back
 * intact when they take it off.</li>
 * <li>Once on it stays on ({@link #stuck}; Andy, 2026-12-29: "should not be able to be taken off until mastered or with
 * the galvan", who are our Ocellan): until all four of its abilities are learned, or the star smith, an Ocellan, takes it
 * off ({@link #freed}). Beside another power it teaches nothing, so there it is the smith or nothing. It still drops with
 * the other baubles at the wearer's death, and can still be torn off a downed one.</li>
 * <li>Aliens, upgrades and style are mirrored back onto the worn band item as they change, so taking the band off,
 * swapping it, dropping it on death or having it torn off while downed always keeps everything the band learned.</li>
 * <li>A downed wearer: another player taps them (the body menu) and tears the band off their wrist.</li>
 * <li>A loose band destroyed (lava, fire, the void, despawned): back among the stars.</li>
 * </ul>
 */
public final class XenoBands {
	/** Charge and unforged timer share when wearing the band beside another power of your own. */
	public static final float BESIDE_CHARGE = 0.5F;

	/** The world's band: everyone wearing one, and how many band items are loose. */
	public record Count(List<String> wearers, int loose) {
		public static final Count NONE = new Count(List.of(), 0);
		public static final Codec<Count> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.listOf().optionalFieldOf("wearers", List.of()).forGetter(Count::wearers),
				Codec.INT.optionalFieldOf("loose", 0).forGetter(Count::loose))
			.apply(i, Count::new));
	}

	/** A powerless wearer's Xenoform mastery and fate, kept across taking the band off and putting it back on. */
	public record Progress(int unlocked, int points, List<String> chosen, int rankPoints, Fate.State fate) {
		public static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("unlocked", -1).forGetter(Progress::unlocked),
				Codec.INT.optionalFieldOf("points", 0).forGetter(Progress::points),
				Codec.STRING.listOf().optionalFieldOf("chosen", List.of()).forGetter(Progress::chosen),
				Codec.INT.optionalFieldOf("rank_points", 0).forGetter(Progress::rankPoints),
				Fate.State.CODEC.optionalFieldOf("fate", Fate.State.NONE).forGetter(Progress::fate))
			.apply(i, Progress::new));
	}

	public static final AttachmentType<Count> COUNT = AttachmentRegistry.create(JaymosPowers.id("xeno_bands"),
		builder -> builder.persistent(Count.CODEC));
	/** The rival band's own count: its wearers, and its loose items (the hunter's wrist counts as loose). */
	public static final AttachmentType<Count> RIVAL_COUNT = AttachmentRegistry.create(JaymosPowers.id("rival_bands"),
		builder -> builder.persistent(Count.CODEC));
	/** Whether this player is currently wearing a Xeno-Band in their wrist bauble slot (synced to everyone). */
	public static final AttachmentType<Boolean> WEARING = AttachmentRegistry.create(JaymosPowers.id("xeno_band_wearing"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** The id of the band item currently worn in the wrist slot, so direct swaps in the slot are detected. */
	public static final AttachmentType<UUID> WORN_ID = AttachmentRegistry.create(JaymosPowers.id("xeno_band_worn_id"),
		builder -> builder.persistent(UUIDUtil.CODEC).copyOnDeath());
	/** Saved Xenoform mastery and fate of a player whose band is off, or worn beside another power (their client is told, for {@link #stuck}). */
	public static final AttachmentType<Progress> PROGRESS = AttachmentRegistry.create(JaymosPowers.id("xeno_band_progress"),
		builder -> builder.persistent(Progress.CODEC).copyOnDeath().syncWith(ByteBufCodecs.fromCodec(Progress.CODEC), AttachmentSyncPredicate.targetOnly()));

	private static final String UPGRADES_KEY = "xeno_upgrades", STYLE_KEY = "xeno_style", ALIENS_KEY = "xeno_aliens", BAND_ID_KEY = "xeno_band_id";
	private static final Set<UUID> SYNCING = new HashSet<>();

	private XenoBands() {
	}

	static void init() {
		// migrate pre-bauble Xenoform players into the wrist slot on join, and ensure every wearer is counted
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			migrateLegacy(handler.player);
			if (XenoformPower.has(handler.player)) {
				worn(handler.player, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SYNCING.clear());
		// a downed wearer's band is torn off from the body menu (a tap of use on them)
		com.jaymospowers.core.BodyMenu.add("jaymospowers:xeno_band", 80,
			(taker, body) -> body instanceof ServerPlayer player && player != taker && com.jaymospowers.core.wounds.Downed.isDowned(player)
				&& XenoformPower.has(player),
			(taker, body) -> {
				takenBy((ServerPlayer) body, taker);
				return false;
			});
		// a loose band destroyed goes back to the stars (one picked up leaves an emptied stack behind: not destroyed)
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && entity.getRemovalReason() != null && entity.getRemovalReason().shouldDestroy()
				&& XenoBandItem.isBand(item.getItem()) && !item.getItem().isEmpty()) {
				destroyed(level.getServer(), item.getItem().is(XenoBandItem.RIVAL));
			}
		});
	}

	// ---- wearing state ------------------------------------------------------------------------------------------------

	/** Whether {@code player} is currently wearing a Xeno-Band in their wrist bauble slot (both sides). */
	public static boolean wearing(Player player) {
		return Boolean.TRUE.equals(player.getAttached(WEARING));
	}

	/** Whether {@code player} wears a Xeno-Band beside another power of their own (half charge, no Ultimates; both sides). */
	public static boolean besidePower(Player player) {
		if (!wearing(player)) {
			return false;
		}
		Power own = Powers.own(player);
		return own != null && own != XenoformPower.INSTANCE;
	}

	/**
	 * Whether {@code player} has mastered the band: every ability of it learned. Beside another power {@link Mastery} is that
	 * power's, so what counts is what the band alone had taught them ({@link #PROGRESS}). Both sides, for the player's own client.
	 */
	public static boolean mastered(Player player) {
		if (!besidePower(player)) {
			return Mastery.unlocked(player) >= Mastery.ALL;
		}
		Progress alone = player.getAttached(PROGRESS);
		return alone != null && (alone.unlocked() < 0 || alone.unlocked() >= Mastery.ALL);
	}

	/** Whether the band {@code player} wears won't come off by their own hand: not mastered yet, and they aren't in creative. Both sides. */
	public static boolean stuck(Player player) {
		return wearing(player) && !player.isCreative() && !mastered(player);
	}

	/** {@code player} pulled at a band that is {@link #stuck}: it says what would get it off. */
	public static void holdsFast(ServerPlayer player) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.7F, 0.7F);
		player.sendOverlayMessage(Component.translatable(besidePower(player) ? "message.jaymospowers.xenoform.band_stuck_beside"
			: "message.jaymospowers.xenoform.band_stuck").withStyle(ChatFormatting.GRAY));
	}

	/** The star smith takes {@code player}'s band off, mastered or not: it goes into their pack. False if they wear none. */
	static boolean freed(ServerPlayer player) {
		if (!wearing(player)) {
			return false;
		}
		unequip(player, true);
		return true;
	}

	/** Keeps {@code player}'s active Xeno-Band state in step with their wrist bauble slot (called from {@link Baubles#refresh}). */
	public static void sync(ServerPlayer player) {
		if (!SYNCING.add(player.getUUID())) {
			return;
		}
		try {
			ItemStack slot = Baubles.at(player, Baubles.WRIST_SLOT);
			boolean hasBand = XenoBandItem.isBand(slot);
			boolean wasWearing = wearing(player);
			UUID wasId = player.getAttached(WORN_ID);
			if (hasBand) {
				UUID id = ensureId(slot);
				if (!wasWearing) {
					putOn(player, slot, id);
				} else if (!id.equals(wasId)) {
					takeOff(player, true, false);
					putOn(player, slot, id);
				}
			} else if (wasWearing) {
				takeOff(player, true, true);
			}
		} finally {
			SYNCING.remove(player.getUUID());
		}
	}

	/** Moves a pre-bauble Xenoform wearer's band into their wrist slot so they can take it off like anyone else. */
	private static void migrateLegacy(ServerPlayer player) {
		if (Powers.own(player) != XenoformPower.INSTANCE || wearing(player)) {
			return;
		}
		ItemStack existing = Baubles.at(player, Baubles.WRIST_SLOT);
		if (XenoBandItem.isBand(existing)) {
			return;
		}
		ItemStack band = currentStack(player);
		UUID id = ensureId(band);
		if (!existing.isEmpty()) {
			player.getInventory().placeItemBackInInventory(existing.copy(), Prediction.SERVER_ONLY);
		}
		List<ItemStack> worn = Baubles.worn(player);
		worn.set(Baubles.WRIST_SLOT, band);
		player.removeAttached(Powers.POWER);
		player.setAttached(WEARING, true);
		player.setAttached(WORN_ID, id);
		Baubles.setWorn(player, worn);
	}

	private static void putOn(ServerPlayer player, ItemStack stack, UUID id) {
		boolean rival = stack.is(XenoBandItem.RIVAL);
		Power own = Powers.own(player);
		if (own == XenoformPower.INSTANCE) {
			player.removeAttached(Powers.POWER);
			own = null;
		} else if (own != null) {
			// pause active flight, holds or toggles of their own power without losing its mastery, fate or data
			Powers.releaseKeys(player);
			own.onDowned(player);
		}
		List<String> aliens = aliensOf(stack);
		if (aliens.isEmpty() && rival) {
			aliens = XenoBandItem.RIVAL_ALIENS;
		}
		if (aliens.isEmpty()) {
			List<XenoForm> starters = XenoForms.all().subList(0, Math.min(XenoForms.STARTERS, XenoForms.all().size()));
			XenoForm first = starters.get(player.getRandom().nextInt(starters.size()));
			aliens = List.of(first.id);
		}
		player.setAttached(XenoformState.BAND, new XenoformState.Band(aliens, 0));
		BandUpgrades.Upgrades upgrades = upgradesOf(stack);
		if (upgrades == null) {
			player.removeAttached(BandUpgrades.UPGRADES);
		} else {
			player.setAttached(BandUpgrades.UPGRADES, upgrades);
		}
		BandStyle.Style style = styleOf(stack);
		if (style == null) {
			player.removeAttached(BandStyle.STYLE);
		} else {
			player.setAttached(BandStyle.STYLE, style);
		}
		if (rival) {
			player.setAttached(XenoformState.RIVAL, true);
			player.addTag(XenoformState.RIVAL_TAG);
		} else {
			player.removeAttached(XenoformState.RIVAL);
			player.removeTag(XenoformState.RIVAL_TAG);
		}
		player.setAttached(WEARING, true);
		player.setAttached(WORN_ID, id);
		if (own == null) {
			restoreProgress(player);
		}
		XenoformPower.Live live = XenoformPower.live(player);
		int cap = XenoformPower.capacity(player);
		if (live.charge > cap) {
			live.charge = cap;
		}
		live.hudDirty = true;
		saveToStack(player, stack);
		worn(player, true);
		Training.applyPerks(player);
		String msg = "message.jaymospowers.xenoform." + (rival ? "rival_closes" : "band_closes")
			+ (own == null ? "" : stuck(player) ? "_beside_stuck" : "_beside");
		player.sendSystemMessage(Component.translatable(msg).withStyle(rival ? ChatFormatting.DARK_RED : ChatFormatting.GREEN));
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.6F);
		level.sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.3, 0.4, 0.3, 0.06);
	}

	private static void takeOff(ServerPlayer player, boolean countLoose, boolean notify) {
		boolean wasRival = XenoformState.rival(player);
		Power own = Powers.own(player);
		boolean wasBeside = own != null && own != XenoformPower.INSTANCE;
		XenoformPower.onBandRemoved(player, notify);
		if (!wasBeside) {
			saveProgress(player);
			Mastery.unlockAll(player);
			Fate.reset(player);
		}
		player.removeAttached(WEARING);
		player.removeAttached(WORN_ID);
		unworn(player);
		if (countLoose) {
			loosed(player.level().getServer(), wasRival);
		}
		Training.applyPerks(player);
		if (notify) {
			ServerLevel level = player.level();
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.0F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.6F, 1.3F);
			if (wasBeside) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.xenoform.band_off_power", own.name()).withStyle(ChatFormatting.GRAY));
			} else {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.xenoform.band_off").withStyle(ChatFormatting.GRAY));
			}
		}
	}

	/** Removes a worn band from the wrist slot back into {@code player}'s pack, stuck or not (for {@code /power clear}). */
	public static void unequipToInventory(ServerPlayer player) {
		unequip(player, false);
	}

	/** An open worn panel holds its own list of what is worn and writes it back as it closes: closed before a band is taken from under it. */
	private static void closePanel(ServerPlayer player) {
		if (player.containerMenu instanceof com.jaymospowers.baubles.BaublesMenu) {
			player.closeContainer();
		}
	}

	/** The life {@code player} led is over and all they had goes with it: a band still on their wrist goes back to the stars. */
	public static void lifeOver(ServerPlayer player) {
		if (!wearing(player)) {
			return;
		}
		closePanel(player);
		takeOff(player, false, false);
		List<ItemStack> worn = Baubles.worn(player);
		worn.set(Baubles.WRIST_SLOT, ItemStack.EMPTY);
		Baubles.setWorn(player, worn);
	}

	private static void unequip(ServerPlayer player, boolean notify) {
		if (!wearing(player)) {
			return;
		}
		closePanel(player);
		saveWorn(player);
		ItemStack stack = Baubles.at(player, Baubles.WRIST_SLOT).copy();
		takeOff(player, true, notify);
		List<ItemStack> worn = Baubles.worn(player);
		worn.set(Baubles.WRIST_SLOT, ItemStack.EMPTY);
		Baubles.setWorn(player, worn);
		if (!stack.isEmpty()) {
			player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		}
	}

	/** {@code power} is about to be {@code player}'s own, who had none: what the band alone had learned is kept for when it is alone again. */
	public static void ownComes(ServerPlayer player, Power power) {
		if (wearing(player) && power != XenoformPower.INSTANCE) {
			saveProgress(player);
		}
	}

	private static void saveProgress(ServerPlayer player) {
		Integer unlocked = player.getAttached(Mastery.UNLOCKED);
		int points = Mastery.points(player);
		List<String> chosen = player.getAttachedOrElse(Mastery.CHOSEN, List.of());
		int rankPoints = Mastery.rankPoints(player);
		Fate.State fate = Fate.state(player);
		player.setAttached(PROGRESS, new Progress(unlocked == null ? -1 : unlocked, points, chosen, rankPoints, fate));
	}

	private static void restoreProgress(ServerPlayer player) {
		Progress saved = player.getAttached(PROGRESS);
		if (saved == null) {
			if (player.isCreative()) {
				Mastery.unlockAll(player);
			} else {
				Mastery.startFresh(player);
			}
			Fate.reset(player);
			return;
		}
		player.removeAttached(PROGRESS);
		if (saved.unlocked() < 0) {
			player.removeAttached(Mastery.UNLOCKED);
		} else {
			player.setAttached(Mastery.UNLOCKED, saved.unlocked());
		}
		if (saved.points() > 0) {
			player.setAttached(Mastery.POINTS, saved.points());
		} else {
			player.removeAttached(Mastery.POINTS);
		}
		if (saved.chosen().isEmpty()) {
			player.removeAttached(Mastery.CHOSEN);
		} else {
			player.setAttached(Mastery.CHOSEN, saved.chosen());
		}
		if (saved.rankPoints() > 0) {
			player.setAttached(Mastery.RANK_POINTS, saved.rankPoints());
		} else {
			player.removeAttached(Mastery.RANK_POINTS);
		}
		if (saved.fate().equals(Fate.State.NONE)) {
			Fate.reset(player);
		} else {
			Fate.set(player, saved.fate());
		}
	}

	/** Writes the wearer's current aliens, upgrades and style back onto the band sitting in their wrist slot. */
	public static void saveWorn(ServerPlayer player) {
		if (!wearing(player)) {
			return;
		}
		ItemStack stack = Baubles.at(player, Baubles.WRIST_SLOT);
		if (XenoBandItem.isBand(stack)) {
			saveToStack(player, stack);
		}
	}

	private static void saveToStack(ServerPlayer player, ItemStack stack) {
		List<String> aliens = XenoformState.band(player).unlocked();
		BandUpgrades.Upgrades upgrades = player.getAttached(BandUpgrades.UPGRADES);
		BandStyle.Style style = player.getAttached(BandStyle.STYLE);
		UUID id = ensureId(stack);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putString(BAND_ID_KEY, id.toString());
			if (aliens.isEmpty()) {
				tag.remove(ALIENS_KEY);
			} else {
				tag.putString(ALIENS_KEY, String.join(",", aliens));
			}
			if (upgrades == null || upgrades.equals(BandUpgrades.Upgrades.NONE)) {
				tag.remove(UPGRADES_KEY);
			} else {
				BandUpgrades.Upgrades.CODEC.encodeStart(NbtOps.INSTANCE, upgrades).result().ifPresent(t -> tag.put(UPGRADES_KEY, t));
			}
			if (style == null || style.equals(BandStyle.Style.NONE)) {
				tag.remove(STYLE_KEY);
			} else {
				BandStyle.Style.CODEC.encodeStart(NbtOps.INSTANCE, style).result().ifPresent(t -> tag.put(STYLE_KEY, t));
			}
		});
	}

	private static UUID ensureId(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data != null) {
			String raw = data.copyTag().getStringOr(BAND_ID_KEY, "");
			if (!raw.isEmpty()) {
				try {
					return UUID.fromString(raw);
				} catch (IllegalArgumentException ignored) {
				}
			}
		}
		UUID id = UUID.randomUUID();
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(BAND_ID_KEY, id.toString()));
		return id;
	}

	private static ItemStack currentStack(ServerPlayer player) {
		List<String> aliens = XenoformState.band(player).unlocked();
		boolean rival = XenoformState.rival(player);
		BandUpgrades.Upgrades upgrades = player.getAttached(BandUpgrades.UPGRADES);
		BandStyle.Style style = player.getAttached(BandStyle.STYLE);
		return styled(item(aliens, rival, upgrades), style);
	}

	// ---- world count --------------------------------------------------------------------------------------------------

	public static Count count(MinecraftServer server) {
		return count(server, false);
	}

	public static Count count(MinecraftServer server, boolean rival) {
		Count count = server.overworld().getAttached(rival ? RIVAL_COUNT : COUNT);
		return count == null ? Count.NONE : count;
	}

	private static void set(MinecraftServer server, boolean rival, Count count) {
		server.overworld().setAttached(rival ? RIVAL_COUNT : COUNT, count);
	}

	/** Whether the rival band is out of the world entirely (no wearer, none loose): a new hunter may come with it. */
	public static boolean rivalFree(MinecraftServer server) {
		Count count = count(server, true);
		return count.wearers().isEmpty() && count.loose() <= 0;
	}

	/** Whether a fallen star may hold the band: nobody wears it and none is loose. */
	public static boolean available(MinecraftServer server) {
		Count count = count(server);
		return count.wearers().isEmpty() && count.loose() <= 0;
	}

	/** A band came out of a star (or was handed out): one more loose. */
	static void loosed(MinecraftServer server) {
		loosed(server, false);
	}

	static void loosed(MinecraftServer server, boolean rival) {
		Count count = count(server, rival);
		set(server, rival, new Count(count.wearers(), count.loose() + 1));
	}

	/** {@code player} wears it now ({@code fromItem}: a loose band was put on). */
	static void worn(ServerPlayer player, boolean fromItem) {
		MinecraftServer server = player.level().getServer();
		boolean rival = XenoformState.rival(player);
		Count count = count(server, rival);
		String id = player.getUUID().toString();
		List<String> wearers = new ArrayList<>(count.wearers());
		if (!wearers.contains(id)) {
			wearers.add(id);
		}
		set(server, rival, new Count(List.copyOf(wearers), fromItem ? Math.max(0, count.loose() - 1) : count.loose()));
	}

	/** {@code player} no longer wears it (taken off, or the power ended). */
	static void unworn(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		String id = player.getUUID().toString();
		for (boolean rival : new boolean[] {false, true}) {
			Count count = count(server, rival);
			if (count.wearers().contains(id)) {
				List<String> wearers = new ArrayList<>(count.wearers());
				wearers.remove(id);
				set(server, rival, new Count(List.copyOf(wearers), count.loose()));
			}
		}
	}

	static void destroyed(MinecraftServer server, boolean rival) {
		Count count = count(server, rival);
		if (count.loose() > 0) {
			set(server, rival, new Count(count.wearers(), count.loose() - 1));
		}
	}

	/** The band is torn off {@code player}'s wrist by {@code killer}, with every alien it held. */
	static void takenBy(ServerPlayer player, ServerPlayer killer) {
		ItemStack taken;
		if (wearing(player)) {
			closePanel(player);
			saveWorn(player);
			taken = Baubles.at(player, Baubles.WRIST_SLOT).copy();
			takeOff(player, true, false);
			List<ItemStack> worn = Baubles.worn(player);
			worn.set(Baubles.WRIST_SLOT, ItemStack.EMPTY);
			Baubles.setWorn(player, worn);
		} else {
			boolean rival = XenoformState.rival(player);
			taken = currentStack(player);
			Powers.set(player, null);
			player.removeAttached(XenoformState.BAND);
			player.removeAttached(BandUpgrades.UPGRADES);
			loosed(killer.level().getServer(), rival);
		}
		killer.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		killer.getInventory().placeItemBackInInventory(taken, Prediction.SERVER_ONLY);
		killer.sendSystemMessage(Component.translatable("message.jaymospowers.xenoform.band_won", player.getDisplayName()).withStyle(ChatFormatting.GREEN));
		player.sendSystemMessage(Component.translatable("message.jaymospowers.xenoform.band_lost", killer.getDisplayName()).withStyle(ChatFormatting.RED));
		ServerLevel level = killer.level();
		level.playSound(null, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, killer.getX(), killer.getY(), killer.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 1.4F);
	}

	/**
	 * {@code player} gives the power up: the band comes off with every alien it learned, their power is gone, and the band
	 * is returned (loose again) for the caller to leave behind.
	 */
	public static ItemStack surrender(ServerPlayer player) {
		if (wearing(player)) {
			closePanel(player);
			saveWorn(player);
			ItemStack stack = Baubles.at(player, Baubles.WRIST_SLOT).copy();
			takeOff(player, true, false);
			List<ItemStack> worn = Baubles.worn(player);
			worn.set(Baubles.WRIST_SLOT, ItemStack.EMPTY);
			Baubles.setWorn(player, worn);
			return stack;
		}
		boolean rival = XenoformState.rival(player);
		ItemStack stack = currentStack(player);
		Powers.set(player, null);
		player.removeAttached(XenoformState.BAND);
		player.removeAttached(BandUpgrades.UPGRADES);
		loosed(player.level().getServer(), rival);
		return stack;
	}

	// ---- stack data helpers -------------------------------------------------------------------------------------------

	/** A band item that still holds {@code aliens} (a band taken off a wearer keeps what it learned). */
	static ItemStack item(List<String> aliens) {
		return item(aliens, false, null);
	}

	/** Either band, holding its aliens and its reforge, modules and skills. */
	static ItemStack item(List<String> aliens, boolean rival, BandUpgrades.@Nullable Upgrades upgrades) {
		ItemStack stack = new ItemStack(rival ? XenoBandItem.RIVAL : XenoBandItem.BAND);
		CompoundTag tag = new CompoundTag();
		tag.putString(BAND_ID_KEY, UUID.randomUUID().toString());
		if (!aliens.isEmpty()) {
			tag.putString(ALIENS_KEY, String.join(",", aliens));
		}
		if (upgrades != null) {
			BandUpgrades.Upgrades.CODEC.encodeStart(NbtOps.INSTANCE, upgrades).result().ifPresent(t -> tag.put(UPGRADES_KEY, t));
		}
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** {@code stack} carrying how its band was dressed ({@link BandStyle}), when it was. */
	static ItemStack styled(ItemStack stack, BandStyle.@Nullable Style style) {
		if (style == null || style.equals(BandStyle.Style.NONE)) {
			return stack;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
		BandStyle.Style.CODEC.encodeStart(NbtOps.INSTANCE, style).result().ifPresent(t -> tag.put(STYLE_KEY, t));
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** How a band item's band was dressed, or null for plain. */
	static BandStyle.@Nullable Style styleOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		Tag tag = data.copyTag().get(STYLE_KEY);
		return tag == null ? null : BandStyle.Style.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
	}

	/** The reforge, modules and skills a band item carries, or null for none. */
	static BandUpgrades.@Nullable Upgrades upgradesOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		Tag tag = data.copyTag().get(UPGRADES_KEY);
		return tag == null ? null : BandUpgrades.Upgrades.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
	}

	/** The aliens a band item holds (none for one fresh from a star). */
	static List<String> aliensOf(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String held = data == null ? "" : data.copyTag().getStringOr(ALIENS_KEY, "");
		return held.isEmpty() ? List.of() : List.of(held.split(","));
	}

	/** For the debug command: forget every wearer and loose band, so the next star may carry it. */
	static void reset(MinecraftServer server) {
		set(server, false, Count.NONE);
		set(server, true, Count.NONE);
	}
}
