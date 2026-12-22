package com.jaymospowers.power.nanite.pickup;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.server.JunkServer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * What your nanites do with each kind of thing lying on the ground: pick it up (draw it in to you, as Drops
 * come to you does; everything to begin with), leave it (they don't draw it in; walking over it still picks it up,
 * unless you've switched that off too), or eat it (you keep one stack, and what you pick up past that is eaten: the old
 * "junk", only with Eat junk on). Set in the pickup screen, one kind at a time or many; kept with you, and sent to you.
 */
public final class PickupFilter {
	public static final int PICK_UP = 0;
	public static final int LEAVE = 1;
	public static final int EAT = 2;
	/** The most kinds either list holds (there are fewer kinds of thing than this). */
	public static final int MOST = 4096;
	/** To begin with: everything picked up, the old junk kinds eaten (only once Eat junk is switched on). */
	public static final PickupFilter DEFAULT = new PickupFilter(List.of(), JunkServer.DEFAULTS, false);

	private final Set<Item> leave;
	private final Set<Item> eat;
	private final boolean walkLeaves;

	public PickupFilter(final Collection<Item> leave, final Collection<Item> eat, final boolean walkLeaves) {
		final Set<Item> eats = new LinkedHashSet<>();
		for (Item item : eat) {
			if (item != Items.AIR && eats.size() < MOST) {
				eats.add(item);
			}
		}
		final Set<Item> leaves = new LinkedHashSet<>();
		for (Item item : leave) {
			if (item != Items.AIR && !eats.contains(item) && leaves.size() < MOST) {
				leaves.add(item);
			}
		}
		this.leave = Collections.unmodifiableSet(leaves);
		this.eat = Collections.unmodifiableSet(eats);
		this.walkLeaves = walkLeaves;
	}

	public static final Codec<PickupFilter> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		BuiltInRegistries.ITEM.byNameCodec().listOf().optionalFieldOf("leave", List.of()).forGetter(PickupFilter::leaveList),
		BuiltInRegistries.ITEM.byNameCodec().listOf().optionalFieldOf("eat", List.of()).forGetter(PickupFilter::eatList),
		Codec.BOOL.optionalFieldOf("walk_leaves", false).forGetter(PickupFilter::walkLeaves)
	).apply(instance, PickupFilter::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, PickupFilter> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list(MOST)), PickupFilter::leaveList,
		ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list(MOST)), PickupFilter::eatList,
		ByteBufCodecs.BOOL, PickupFilter::walkLeaves,
		PickupFilter::new);

	/** This player's. */
	public static PickupFilter of(final Player player) {
		return player.getAttachedOrElse(NanoAttachments.PICKUP, DEFAULT);
	}

	public int mode(final Item item) {
		return this.eat.contains(item) ? EAT : this.leave.contains(item) ? LEAVE : PICK_UP;
	}

	public boolean eats(final Item item) {
		return this.eat.contains(item);
	}

	public boolean leaves(final Item item) {
		return this.leave.contains(item);
	}

	public boolean walkLeaves() {
		return this.walkLeaves;
	}

	public List<Item> leaveList() {
		return List.copyOf(this.leave);
	}

	public List<Item> eatList() {
		return List.copyOf(this.eat);
	}

	public int leaving() {
		return this.leave.size();
	}

	public int eating() {
		return this.eat.size();
	}

	/** The same, with these kinds set to `mode`. */
	public PickupFilter with(final Collection<Item> items, final int mode) {
		final Set<Item> leaves = new LinkedHashSet<>(this.leave);
		final Set<Item> eats = new LinkedHashSet<>(this.eat);
		for (Item item : items) {
			leaves.remove(item);
			eats.remove(item);
			if (mode == LEAVE) {
				leaves.add(item);
			} else if (mode == EAT) {
				eats.add(item);
			}
		}
		return new PickupFilter(leaves, eats, this.walkLeaves);
	}

	public PickupFilter with(final Item item, final int mode) {
		return this.with(List.of(item), mode);
	}

	public PickupFilter withWalkLeaves(final boolean walkLeaves) {
		return new PickupFilter(this.leave, this.eat, walkLeaves);
	}

	/** Picked up and left alone swapped for these kinds (eaten ones stay eaten). */
	public PickupFilter inverted(final Collection<Item> items) {
		final List<Item> toLeave = new ArrayList<>();
		final List<Item> toTake = new ArrayList<>();
		for (Item item : items) {
			final int mode = this.mode(item);
			if (mode == PICK_UP) {
				toLeave.add(item);
			} else if (mode == LEAVE) {
				toTake.add(item);
			}
		}
		return this.with(toLeave, LEAVE).with(toTake, PICK_UP);
	}

	@Override
	public boolean equals(final Object other) {
		return other instanceof PickupFilter that && this.walkLeaves == that.walkLeaves && this.leave.equals(that.leave) && this.eat.equals(that.eat);
	}

	@Override
	public int hashCode() {
		return (this.leave.hashCode() * 31 + this.eat.hashCode()) * 2 + (this.walkLeaves ? 1 : 0);
	}
}
