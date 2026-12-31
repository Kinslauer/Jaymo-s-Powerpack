package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.farshore.ShoreSwell;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Who was there (docs/Longbone-Wakes-Plan.md, step 7). Kerrec writes it down: whoever was at each part of it when it really happened, by the name
 * they go by; going back through it later isn't being there. And Longbone knows them too: once it has turned over, its hide gives under any of
 * them who falls on it, and the eye at the camp opens for them and nobody else.
 */
public final class LongboneBook {
	/** What there was to be there for, in the order it went. */
	public enum Deed {
		WOKE, RAN, HELD, HAULED, SAW;

		String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		int bit() {
			return 1 << this.ordinal();
		}
	}

	/** Somebody in it: what they were called, and what they were there for (a bit each). */
	public record Entry(String name, int deeds) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.STRING.fieldOf("name").forGetter(Entry::name), Codec.INT.fieldOf("deeds").forGetter(Entry::deeds)).apply(i, Entry::new));
	}

	/** On the Overworld: everybody in it, by their id. */
	public static final AttachmentType<Map<String, Entry>> THERE = AttachmentRegistry.create(JaymosPowers.id("longbone_there"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Entry.CODEC)));
	/** How many names go on a page. */
	private static final int NAMES = 9;
	private static final String KEY = "book.jaymospowers.longbone.", LORE = "jaymoskingdoms_lore";

	private LongboneBook() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer player) || !source.is(DamageTypeTags.IS_FALL) || player.level().dimension() != ShoreWorld.LONGBONE.level()) {
				return true;
			}
			BlockPos under = player.getOnPos();
			if (!LongboneTurn.turned(player.level().getServer()) || !catches(player, player.level().getBlockState(under))) {
				return true;
			}
			gives(player.level(), player);
			return false;
		});
	}

	/** Whether the ground {@code under} them, on Longbone, would give for {@code player}: hide does, for whoever it knows; bone never does. */
	static boolean catches(ServerPlayer player, BlockState under) {
		return ShoreSwell.hide(under) && knows(player);
	}

	private static void gives(ServerLevel level, ServerPlayer player) {
		level.playSound(null, player.blockPosition(), LongboneSounds.THUMP, SoundSource.AMBIENT, 0.8F, 0.6F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, player.level().getBlockState(player.getOnPos())), player.getX(), player.getY() + 0.1, player.getZ(), 20, 0.9, 0.1, 0.9, 0.05);
	}

	private static Map<String, Entry> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(THERE, Map.of());
	}

	/** Whether {@code player} was there for any of it. */
	public static boolean knows(Player player) {
		return player instanceof ServerPlayer one && all(one.level().getServer()).containsKey(one.getStringUUID());
	}

	/** {@code players} were there for {@code deed}. */
	static void marks(MinecraftServer server, Collection<ServerPlayer> players, Deed deed) {
		Map<String, Entry> all = new LinkedHashMap<>(all(server));
		for (ServerPlayer player : players) {
			Entry was = all.get(player.getStringUUID());
			all.put(player.getStringUUID(), new Entry(name(player), (was == null ? 0 : was.deeds) | deed.bit()));
		}
		server.overworld().setAttached(THERE, Map.copyOf(all));
	}

	/** What they go by in play, and not their account's name: their costume's while they're masked, so the book gives nobody away. */
	private static String name(ServerPlayer player) {
		return KingdomsCompat.call("DigCrew", "goesBy", new Class<?>[] {ServerPlayer.class}, null, player) instanceof String name ? name : player.getName().getString();
	}

	static void forget(MinecraftServer server) {
		server.overworld().removeAttached(THERE);
	}

	/** Everybody who was there for {@code deed}, by name. */
	static List<String> names(MinecraftServer server, Deed deed) {
		return all(server).values().stream().filter(e -> (e.deeds & deed.bit()) != 0).map(Entry::name).sorted(String.CASE_INSENSITIVE_ORDER).toList();
	}

	/** A copy of it, as it stands now. */
	static ItemStack copy(MinecraftServer server) {
		List<Filterable<Component>> pages = new ArrayList<>();
		pages.add(Filterable.passThrough(Component.translatable(KEY + "begins")));
		for (Deed deed : Deed.values()) {
			pages.add(Filterable.passThrough(Component.translatable(KEY + deed.key())));
			List<String> names = names(server, deed);
			for (int from = 0; from < names.size(); from += NAMES) {
				MutableComponent page = Component.translatable(KEY + "there").append("\n");
				names.subList(from, Math.min(names.size(), from + NAMES)).forEach(name -> page.append("\n" + name));
				pages.add(Filterable.passThrough(page));
			}
		}
		pages.add(Filterable.passThrough(Component.translatable(KEY + "ends")));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("The Hill That Looked"), LongboneCrew.Who.KERREC.name, 0, pages, true));
		CompoundTag tag = new CompoundTag();
		tag.putString(LORE, JaymosPowers.id("longbone").toString());
		book.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return book;
	}

	/** Whether {@code player} has a copy on them that says all that one made now would. */
	private static boolean has(ServerPlayer player, ItemStack now) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (ItemStack.isSameItemSameComponents(player.getInventory().getItem(i), now)) {
				return true;
			}
		}
		return false;
	}

	/** Kerrec gives {@code player} a copy; what she says of it ("kerrec.<this>"). */
	static String gives(ServerPlayer player) {
		ItemStack book = copy(player.level().getServer());
		if (has(player, book)) {
			return "book.have";
		}
		if (!player.getInventory().add(book)) {
			player.drop(book, false, Prediction.SERVER_ONLY);
		}
		return knows(player) ? "book" : "book.not";
	}
}
