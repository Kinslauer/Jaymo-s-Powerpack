package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What else a night under the {@link BlackShell} brings (Andy's picks, 2026-12-30; docs/Reef-Invasion-Plan.md): every night after the
 * first, one thing more than his drakes, "and it gets worse the longer he's up there". What hasn't been seen since he came goes first,
 * then whatever was longest ago. One at a time, only where somebody is, and all of it over by dawn or when the sky breaks.
 */
public final class ShellThings {
	/** How long after his drakes it begins (ticks), and how often it's tried again if there was no room for any (ticks). */
	private static final int AFTER = 500, AGAIN = 400;
	/** The longest an operator's try of one goes on (ticks). */
	private static final int TRIED = 6000;

	/** One thing that can come with a night. */
	public interface Thing {
		/** Starts it; false if there's no place for it tonight. */
		boolean begins(ServerLevel home, Night night);

		/** One tick of it; false once it's over. */
		default boolean tick(ServerLevel home, Night night) {
			return true;
		}

		/** Dawn, or the sky has broken, or it was over: whatever it put there goes. */
		default void ends(ServerLevel home, Night night) {
		}
	}

	/** Tonight: where his drakes came down, whom for, and which night it is (the first is 0). */
	public static final class Night {
		public final Vec3 at;
		public final ServerPlayer who;
		public final int number;
		/** Since the thing began. */
		public int ticks;
		/** An operator's trying it, whatever the hour. */
		boolean tried;

		Night(Vec3 at, ServerPlayer who, int number) {
			this.at = at;
			this.who = who;
			this.number = number;
		}

		/** How much worse it is than it was: from {@code least}, one more every {@code every} nights, {@code most} at the most. */
		public int more(int least, int every, int most) {
			return Math.min(most, least + this.number / every);
		}
	}

	private record Entry(String id, int from, Thing thing) {
	}

	/** On the Overworld: what has come since he did, the latest last. */
	private static final AttachmentType<List<String>> SEEN = AttachmentRegistry.create(JaymosPowers.id("black_shell_seen"), b -> b.persistent(Codec.STRING.listOf()));

	private static final List<Entry> ALL = new ArrayList<>();

	private static @Nullable Night night;
	private static @Nullable Entry now;
	private static int waits;

	private ShellThings() {
	}

	static void register() {
		add("beasts", 1, new ShellBeasts());
		add("nest", 1, new ShellNest());
		add("shadow", 2, new ShellShadow());
		add("splinter", 2, WildSplinter.THING);
		add("tomb", 2, new ShellTomb());
		add("ship", 1, new KingdomsThing.Wreck());
		add("jail", 1, new KingdomsThing.Fought("ShellPrisoners"));
		add("deep", 2, new KingdomsThing.Fought("ShellDeep"));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			night = null;
			now = null;
		});
	}

	/** Adds a thing that can come from the {@code from}th night on (the first is 0). */
	public static void add(String id, int from, Thing thing) {
		ALL.removeIf(entry -> entry.id.equals(id));
		ALL.add(new Entry(id, from, thing));
	}

	static List<String> ids() {
		return ALL.stream().map(Entry::id).toList();
	}

	/** Which is on now, or null. */
	public static @Nullable String on() {
		return now == null ? null : now.id;
	}

	// ---- a night of it -------------------------------------------------------------------------------------------------

	/** His drakes are down on {@code at}: something more follows them. */
	static void falls(ServerLevel home, Vec3 at, ServerPlayer who, int number) {
		over(home);
		if (number > 0) {
			night = new Night(at, who, number);
			waits = AFTER;
		}
	}

	/** Starts {@code id} by {@code who} at once; false if it's unknown or there's no place for it. */
	static boolean start(ServerLevel home, String id, ServerPlayer who) {
		for (Entry entry : ALL) {
			if (entry.id.equals(id)) {
				over(home);
				night = new Night(who.position(), who, Math.max(1, ShellNights.nights(home.getServer())));
				night.tried = true;
				return begin(home, entry);
			}
		}
		return false;
	}

	/** (Every tick the black is here.) */
	static void tick(ServerLevel home, boolean dark) {
		Night night = ShellThings.night;
		if (night == null) {
			return;
		}
		if (!dark && !night.tried || night.tried && night.ticks > TRIED) {
			over(home);
			return;
		}
		if (now != null) {
			night.ticks++;
			if (!now.thing.tick(home, night)) {
				over(home);
			}
			return;
		}
		if (--waits > 0) {
			return;
		}
		waits = AGAIN;
		if (night.who.isRemoved() || !night.who.isAlive() || night.who.level() != home) {
			return;
		}
		List<String> can = new ArrayList<>();
		for (Entry entry : ALL) {
			if (entry.from <= night.number) {
				can.add(entry.id);
			}
		}
		for (String id : order(can, home.getAttachedOrElse(SEEN, List.of()), new Random(home.getRandom().nextLong()))) {
			for (Entry entry : ALL) {
				if (entry.id.equals(id) && begin(home, entry)) {
					return;
				}
			}
		}
	}

	private static boolean begin(ServerLevel home, Entry entry) {
		if (night == null || !entry.thing.begins(home, night)) {
			return false;
		}
		night.ticks = 0;
		now = entry;
		List<String> seen = new ArrayList<>(home.getAttachedOrElse(SEEN, List.of()));
		seen.remove(entry.id);
		seen.add(entry.id);
		home.setAttached(SEEN, List.copyOf(seen));
		return true;
	}

	/** Which to try first: what hasn't come yet, in no order, then the rest, the longest ago first. */
	static List<String> order(List<String> can, List<String> seen, Random random) {
		List<String> fresh = new ArrayList<>(can);
		fresh.removeAll(seen);
		Collections.shuffle(fresh, random);
		for (String id : seen) {
			if (can.contains(id)) {
				fresh.add(id);
			}
		}
		return fresh;
	}

	/** Tonight's is over, however it went. */
	static void over(ServerLevel home) {
		Entry was = now;
		Night of = night;
		now = null;
		night = null;
		if (was != null && of != null) {
			was.thing.ends(home, of);
		}
	}

	/** He's come afresh. */
	static void begins(MinecraftServer server) {
		server.overworld().removeAttached(SEEN);
	}
}
