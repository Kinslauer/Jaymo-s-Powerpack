package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.power.arsenal.ArsenalStash;
import com.jaymospowers.power.arsenal.Summoned;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jspecify.annotations.Nullable;

/**
 * What can be brought home from a past day (Andy's pick, 2026-12-29: "One thing a trip, and the Farwatch want it back. Everything else
 * turns to dust at the door"). Your old chests still have in them what they had that day, so this decides how much can be doubled.
 * <ul>
 * <li>What you came with is written down as you go in ({@link #packs}). What there is more of as you come out is from there.</li>
 * <li>The one thing is what's in your hand as you go through the door: that stack. A box comes empty. Fall or die there, and you
 * wake with nothing from it ({@link #home}).</li>
 * <li>What you came with and changed there is yours (a sharper sword, a map drawn further), but a box or a bag has in it what it had.</li>
 * </ul>
 */
public final class PastLuggage {
	/** What somebody in a past day came with. */
	private static final AttachmentType<List<ItemStack>> CAME_WITH = AttachmentRegistry.create(JaymosPowers.id("past_came_with"),
		b -> b.persistent(ItemStack.CODEC.listOf()).copyOnDeath());

	/** The last thing somebody brought out of the past, from which day, and when (the game's time). */
	public record Taken(ItemStack what, int day, long at) {
		static final Codec<Taken> CODEC = RecordCodecBuilder.create(i -> i.group(
			ItemStack.CODEC.fieldOf("what").forGetter(Taken::what),
			Codec.INT.fieldOf("day").forGetter(Taken::day),
			Codec.LONG.fieldOf("at").forGetter(Taken::at)).apply(i, Taken::new));
	}

	public static final AttachmentType<Taken> TAKEN = AttachmentRegistry.create(JaymosPowers.id("past_taken"), b -> b.persistent(Taken.CODEC).copyOnDeath());

	/** What has other things in it: it goes home with what it came with in it. */
	private static final List<DataComponentType<?>> INSIDE = List.of(DataComponents.CONTAINER, DataComponents.BUNDLE_CONTENTS, DataComponents.CHARGED_PROJECTILES);

	/** One place a player keeps something. */
	private record Place(ItemStack stack, Consumer<ItemStack> put) {
	}

	private PastLuggage() {
	}

	static void init() {
		// (so its attachments are known as the first player loads)
	}

	/** Everywhere {@code player} can carry something out of a day: on them, in their ender chest, worn, and in an Arsenal's hoard. */
	private static List<Place> places(ServerPlayer player) {
		List<Place> all = new ArrayList<>();
		in(player.getInventory(), all);
		in(player.getEnderChestInventory(), all);
		List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		for (int i = 0; i < worn.size(); i++) {
			int slot = i;
			all.add(new Place(worn.get(i), stack -> {
				worn.set(slot, stack);
				Baubles.setWorn(player, List.copyOf(worn));
			}));
		}
		ItemContainerContents hoard = player.getAttached(ArsenalStash.STASH);
		if (hoard != null) {
			NonNullList<ItemStack> held = NonNullList.withSize(ArsenalStash.SIZE, ItemStack.EMPTY);
			hoard.copyInto(held);
			for (int i = 0; i < held.size(); i++) {
				int slot = i;
				all.add(new Place(held.get(i), stack -> {
					held.set(slot, stack);
					player.setAttached(ArsenalStash.STASH, ItemContainerContents.fromItems(held));
				}));
			}
		}
		all.removeIf(place -> place.stack.isEmpty() || Summoned.is(place.stack));
		return all;
	}

	private static void in(Container container, List<Place> all) {
		for (int i = 0; i < container.getContainerSize(); i++) {
			int slot = i;
			all.add(new Place(container.getItem(i), stack -> container.setItem(slot, stack)));
		}
	}

	/** {@code player} is about to go into a past day. */
	static void packs(ServerPlayer player) {
		player.closeContainer();
		player.setAttached(CAME_WITH, places(player).stream().map(place -> place.stack.copy()).toList());
	}

	/** {@code player} is on their way out of {@code day}, with {@code oneThing} of it or with nothing. */
	static void home(ServerPlayer player, int day, boolean oneThing) {
		List<ItemStack> came = player.getAttached(CAME_WITH);
		if (came == null) {
			return;
		}
		player.removeAttached(CAME_WITH);
		player.closeContainer();
		ItemStack inHand = player.getMainHandItem();
		List<Place> places = places(player);
		// (what's in your hand is counted last, so it's the thing from there if any of that kind is)
		places.sort(java.util.Comparator.comparing(place -> place.stack == inHand));
		List<ItemStack> left = new ArrayList<>(came.stream().map(ItemStack::copy).toList());
		int[] more = new int[places.size()];
		for (int i = 0; i < more.length; i++) {
			more[i] = match(places.get(i).stack, places.get(i).stack.getCount(), left, true, null);
		}
		int dust = 0;
		ItemStack taken = ItemStack.EMPTY;
		for (int i = 0; i < more.length; i++) {
			Place place = places.get(i);
			if (more[i] > 0) {
				more[i] = match(place.stack, more[i], left, false, place);
			}
			if (more[i] <= 0) {
				continue;
			}
			ItemStack stack = place.stack.copy();
			if (oneThing && place.stack == inHand) {
				INSIDE.forEach(stack::remove);
				taken = stack.copyWithCount(more[i]);
			} else {
				dust += more[i];
				stack.shrink(more[i]);
			}
			place.put.accept(stack.isEmpty() ? ItemStack.EMPTY : stack);
		}
		if (!taken.isEmpty()) {
			player.setAttached(TAKEN, new Taken(taken, day, player.level().getServer().overworld().getGameTime()));
		}
		if (dust > 0) {
			player.level().sendParticles(ParticleTypes.WHITE_ASH, player.getX(), player.getY() + 1.0, player.getZ(), 60, 0.4, 0.6, 0.4, 0.02);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SAND_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
			player.sendOverlayMessage((taken.isEmpty() ? Component.translatable("message.jaymospowers.past.dust")
				: Component.translatable("message.jaymospowers.past.dust.but", taken.getHoverName())).withStyle(ChatFormatting.GRAY));
		}
	}

	/**
	 * Takes up to {@code many} of what {@code stack} is off {@code left}: just the same ({@code same}), or the same kind of thing, changed since. A box
	 * changed since gets back what it had in it ({@code place}). Answers how many there's nothing for.
	 */
	private static int match(ItemStack stack, int many, List<ItemStack> left, boolean same, @Nullable Place place) {
		for (ItemStack one : left) {
			if (many > 0 && !one.isEmpty() && (same ? ItemStack.isSameItemSameComponents(one, stack) : ItemStack.isSameItem(one, stack))) {
				int some = Math.min(many, one.getCount());
				if (place != null && INSIDE.stream().anyMatch(what -> !java.util.Objects.equals(one.get(what), stack.get(what)))) {
					ItemStack back = stack.copy();
					INSIDE.forEach(what -> restore(what, one, back));
					place.put.accept(back);
				}
				one.shrink(some);
				many -= some;
			}
		}
		return many;
	}

	private static <T> void restore(DataComponentType<T> what, ItemStack from, ItemStack to) {
		T had = from.get(what);
		if (had == null) {
			to.remove(what);
		} else {
			to.set(what, had);
		}
	}
}
