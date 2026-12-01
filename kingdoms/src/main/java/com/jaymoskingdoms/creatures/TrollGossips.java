package com.jaymoskingdoms.creatures;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * What a troll thinks of each player, and what the trolls round it have told it (after TrollGossips in The Conjunction of the
 * Spheres by Tenebris Mors, MIT: the same plan of a reputation and a friendship for each player, each fed by a few kinds of
 * deed, each decaying by the day, and passed from troll to troll; the names, numbers and kinds of deed here are our own).
 * <ul>
 * <li><b>Reputation</b> is how the troll rates a player: a drink or a meal raises it, a trade a little, a defended friend more,
 * a blow or a dead troll drops it (below zero it is a grudge).</li>
 * <li><b>Friendship</b> is slower, and only goes up: drink and food, a defended friend. A troll follows or keeps a post for
 * a friend, not for someone it merely likes.</li>
 * </ul>
 * Each {@link Deed} caps how high it can raise either, and each fades by its own amount each day ({@link #decay}). A troll
 * tells the trolls beside it of players it knows and they don't ({@link #shareWith}), a little weaker than it holds them.
 */
public final class TrollGossips {
	/** The kinds of deed a troll notes: what each adds to reputation and friendship, the most each can lift, and what a day takes. */
	public enum Deed {
		BARTER(8, 4, 40, 160, 2, 0, 12),
		FEED(20, 20, 80, 240, 6, 0, 24),
		DRINK(35, 40, 120, 300, 8, 1, 30),
		DEFEND(15, 15, 150, 240, 1, 0, 12),
		HURT(-60, -30, 200, 0, 12, 0, 20),
		KILLED_TROLL(-120, -80, 200, 0, 10, 0, 40);

		public final int reputation, friendship, mostReputation, mostFriendship, dayReputation, dayFriendship, shareLoss;

		Deed(int reputation, int friendship, int mostReputation, int mostFriendship, int dayReputation, int dayFriendship, int shareLoss) {
			this.reputation = reputation;
			this.friendship = friendship;
			this.mostReputation = mostReputation;
			this.mostFriendship = mostFriendship;
			this.dayReputation = dayReputation;
			this.dayFriendship = dayFriendship;
			this.shareLoss = shareLoss;
		}
	}

	/** What one troll holds of one player, kept apart for each deed. */
	private record Entry(UUID player, int deed, int reputation, int friendship) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("player").forGetter(Entry::player),
			Codec.INT.fieldOf("deed").forGetter(Entry::deed),
			Codec.INT.fieldOf("reputation").forGetter(Entry::reputation),
			Codec.INT.fieldOf("friendship").forGetter(Entry::friendship)).apply(i, Entry::new));
		static final Codec<List<Entry>> LIST = CODEC.listOf();
	}

	/** Player to (deed ordinal to {reputation, friendship}). */
	private final Map<UUID, Map<Integer, int[]>> known = new HashMap<>();

	/** A player's reputation with this troll (every deed together). */
	public int reputation(UUID player) {
		Map<Integer, int[]> deeds = this.known.get(player);
		int sum = 0;
		if (deeds != null) {
			for (int[] v : deeds.values()) {
				sum += v[0];
			}
		}
		return sum;
	}

	/** A player's friendship with this troll (every deed together). */
	public int friendship(UUID player) {
		Map<Integer, int[]> deeds = this.known.get(player);
		int sum = 0;
		if (deeds != null) {
			for (int[] v : deeds.values()) {
				sum += v[1];
			}
		}
		return Math.max(0, sum);
	}

	/** The troll notes {@code deed} of {@code player}, at {@code times} its usual weight (a strong drink counts for more than one). */
	public void note(UUID player, Deed deed, float times) {
		int[] v = this.known.computeIfAbsent(player, k -> new HashMap<>()).computeIfAbsent(deed.ordinal(), k -> new int[2]);
		v[0] = clamp(v[0] + Math.round(deed.reputation * times), deed);
		v[1] = Math.max(0, Math.min(v[1] + Math.round(deed.friendship * times), Math.max(deed.mostFriendship, 0)));
		if (deed.friendship < 0) {
			// a grudge eats the friendship of every other deed, too
			this.known.get(player).forEach((k, other) -> {
				if (k != deed.ordinal()) {
					other[1] = Math.max(0, other[1] + Math.round(deed.friendship * times));
				}
			});
		}
	}

	private static int clamp(int value, Deed deed) {
		return deed.reputation >= 0 ? Math.min(value, deed.mostReputation) : Math.max(value, -deed.mostReputation);
	}

	/** A day goes by: every deed fades toward nothing, and what has gone to nothing is forgotten. */
	public void decay() {
		Iterator<Map.Entry<UUID, Map<Integer, int[]>>> players = this.known.entrySet().iterator();
		while (players.hasNext()) {
			Map<Integer, int[]> deeds = players.next().getValue();
			deeds.entrySet().removeIf(e -> {
				Deed deed = Deed.values()[e.getKey()];
				int[] v = e.getValue();
				v[0] = v[0] > 0 ? Math.max(0, v[0] - deed.dayReputation) : Math.min(0, v[0] + deed.dayReputation);
				v[1] = Math.max(0, v[1] - deed.dayFriendship);
				return v[0] == 0 && v[1] == 0;
			});
			if (deeds.isEmpty()) {
				players.remove();
			}
		}
	}

	/** Players this troll knows nothing of that {@code other} does: {@code other}'s word of each, a little weakened. */
	public boolean shareWith(TrollGossips other) {
		boolean told = false;
		for (Map.Entry<UUID, Map<Integer, int[]>> player : this.known.entrySet()) {
			if (other.known.containsKey(player.getKey())) {
				continue;
			}
			Map<Integer, int[]> copy = new HashMap<>();
			for (Map.Entry<Integer, int[]> deed : player.getValue().entrySet()) {
				int loss = Deed.values()[deed.getKey()].shareLoss;
				int rep = deed.getValue()[0];
				int weaker = rep > 0 ? Math.max(1, rep - loss) : Math.min(-1, rep + loss);
				copy.put(deed.getKey(), new int[] {weaker, Math.max(0, deed.getValue()[1] - loss)});
			}
			other.known.put(player.getKey(), copy);
			told = true;
		}
		return told;
	}

	/** Keeps every deed in {@code output}. */
	void save(ValueOutput output) {
		List<Entry> list = new ArrayList<>();
		this.known.forEach((player, deeds) -> deeds.forEach((deed, v) -> list.add(new Entry(player, deed, v[0], v[1]))));
		output.store("Gossip", Entry.LIST, list);
	}

	/** Takes back what {@link #save} kept. */
	void load(ValueInput input) {
		this.known.clear();
		for (Entry e : input.read("Gossip", Entry.LIST).orElse(List.of())) {
			if (e.deed >= 0 && e.deed < Deed.values().length) {
				this.known.computeIfAbsent(e.player, k -> new HashMap<>()).put(e.deed, new int[] {e.reputation, e.friendship});
			}
		}
	}
}
