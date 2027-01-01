package com.jaymospowers.client;

import com.jaymospowers.api.Power;
import com.jaymospowers.client.mixin.BossBarsAccessor;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-13): "When you get an overlapping technique, a window should open telling you, and allow you to rebind
 * or unbind right there." When something you just gained (a power's key unlocking, a heritage, a class, a suit) works on
 * a key that something else you can already use also works on, {@link KeyClashScreen} opens at a calm moment and lets
 * you rebind or unbind either one, keep both, or leave it for later (Andy's picks, 2026-12-15). Once a session, at world
 * join, every such clash you already have is offered too.
 * <p>
 * Only keys that do something for you now count ({@link #live}): a power's keys only for your power and only once they
 * answer, another power's own keys never, the situational keys (leave limbo, skip a cutscene) never. Some shares are
 * planned and never asked about ({@link #PLANNED}): F guards in a fight and swaps hands outside one, JEI's keys only
 * work in its screens. Other mods say which of their keys work for you now through {@link #SHARE_LIVE} in Fabric
 * Loader's object share (a {@code Map<String, Predicate<Player>>}: a key mapping's name, or a name ending in {@code *}
 * for every name it starts), and name their planned shares through {@link #SHARE_PLANNED} (a {@code Set<String>} of
 * {@code "a|b"}, names or {@code *} prefixes). A mod named in {@link #ASKS_FIRST} counts only the keys it vouches for.
 * "Keep both" is kept in the config folder ({@link #KEEP_FILE}).
 */
public final class KeyClashes {
	// ===== the knobs ================================================================================================
	/** Ticks in the world, and ticks with your feet on the ground and out of any fight, before the window opens. */
	static final int SETTLE = 60, CALM = 60;
	/** Ticks between looks at what works for you now. */
	static final int EVERY = 20;
	/** A creature this near (blocks) that's out to hurt someone means it isn't a calm moment. */
	static final double DANGER = 24.0;
	/** The file in the config folder listing, one {@code a|b} pair per line, the shares the player keeps. */
	static final String KEEP_FILE = "jaymospowers-key-clashes-keep.txt";
	// ================================================================================================================

	/** Object share: other mods' liveness tests, by key mapping name (or {@code prefix*}). */
	public static final String SHARE_LIVE = "jaymospowers:key_live";
	/** Object share: other mods' planned shares, {@code "a|b"}. */
	public static final String SHARE_PLANNED = "jaymospowers:key_planned";

	/** Shares that are meant: never a clash. */
	static final List<String> PLANNED = List.of(
		"key.jaymospowers.guard|key.swapOffhand",
		// (Andy, 2026-12-17) Y switches the grip with a weapon in hand, and opens the Z Fighter's wheel without one
		"key.jaymospowers.grip|key.jaymospowers.zfighter_wheel",
		"key.jaymospowers.limbo_leave|key.jaymospowers.skip_cinematic");
	/** Mods whose keys count only once the mod says they work for you ({@link #SHARE_LIVE}): their class, heritage and form keys share keys on purpose. */
	static final List<String> ASKS_FIRST = List.of("key.jaymoskingdoms.");
	/** Keys that only work in one moment (a cutscene, limbo, a pod's flight, being swallowed, a gun's laser): never a clash. */
	static final Set<String> SITUATIONAL = Set.of("key.jaymospowers.skip_cinematic", "key.jaymospowers.limbo_leave",
		"key.jaymospowers.swallowed", "key.jaymospowers.pod_autopilot", "key.jaymospowers.ship_slide", "key.jaymospowers.ship_jump",
		"key.jaymospowers.ship_power_engines", "key.jaymospowers.ship_power_guns", "key.jaymospowers.ship_power_shields", "key.jaymospowers.ship_power_even", "key.jaymospowers.laser");

	private static final Set<String> SEEN = new HashSet<>();
	private static final Deque<String> QUEUE = new ArrayDeque<>();
	private static Set<String> lastLive = Set.of();
	private static @Nullable Set<String> keep;
	private static boolean joined;
	private static int inWorld, calm;
	/** Clashes opened in this run (the window's "Clash 2 of 4"), back to 0 once none wait or are open. */
	private static int opened;
	/** When a clash window last closed with another waiting: the next one slides in and flashes (Andy, 2026-12-16). */
	private static long handedOverAt = Long.MIN_VALUE;
	/** How soon after the last window closed the next one still counts as handed over. */
	private static final long HANDOVER_MS = 4000L;

	private KeyClashes() {
	}

	static void register() {
		FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_LIVE, new ConcurrentHashMap<String, Predicate<Player>>());
		FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_PLANNED, ConcurrentHashMap.<String>newKeySet());
		ClientTickEvents.END_CLIENT_TICK.register(KeyClashes::tick);
	}

	private static void tick(Minecraft minecraft) {
		Player player = minecraft.player;
		if (player == null) {
			inWorld = 0;
			calm = 0;
			joined = false;
			SEEN.clear();
			QUEUE.clear();
			lastLive = Set.of();
			return;
		}
		inWorld++;
		calm = busy(minecraft, player) ? 0 : calm + 1;
		if (inWorld < SETTLE) {
			return;
		}
		if (inWorld % EVERY == 0 || !joined) {
			look(minecraft, player);
		}
		if (QUEUE.isEmpty() && !(minecraft.gui.screen() instanceof KeyClashScreen)) {
			opened = 0;
		}
		if (QUEUE.isEmpty() || calm < CALM || minecraft.gui.screen() != null || hunted(player)) {
			return;
		}
		while (!QUEUE.isEmpty()) {
			String key = QUEUE.poll();
			List<KeyMapping> sharing = clashing(minecraft, player, key);
			if (sharing.size() > 1) {
				opened++;
				boolean handedOver = net.minecraft.util.Util.getMillis() - handedOverAt < HANDOVER_MS;
				handedOverAt = Long.MIN_VALUE;
				minecraft.gui.setScreen(new KeyClashScreen(key, sharing, opened, opened + waiting(minecraft, player), handedOver));
				return;
			}
		}
	}

	/** Whether your hands are full: hurt, locked on, riding, off the ground (a dive or a fall), down, or with a boss's bar up. */
	private static boolean busy(Minecraft minecraft, Player player) {
		return player.hurtTime > 0 || com.jaymospowers.core.LockOn.target(player) != null || player.isPassenger()
			|| !player.onGround() && !player.isInWater() && !player.onClimbable() || com.jaymospowers.core.wounds.Downed.isDowned(player)
			|| !((BossBarsAccessor)minecraft.gui.hud.getBossOverlay()).jaymospowers$bossBars().isEmpty();
	}

	/** Whether something near is out to hurt someone (all a client is told of a creature's target); asked only as a window would open. */
	private static boolean hunted(Player player) {
		if (player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(DANGER), m -> m.isAlive() && m.isAggressive()).isEmpty()) {
			return false;
		}
		calm = CALM - EVERY;
		return true;
	}

	/** Looks at what works for you now: a clash where something just started working is queued (at join, every clash). */
	private static void look(Minecraft minecraft, Player player) {
		Map<String, List<KeyMapping>> byKey = byKey(minecraft, player);
		Set<String> live = new HashSet<>();
		byKey.values().forEach(list -> list.forEach(m -> live.add(m.getName())));
		for (Map.Entry<String, List<KeyMapping>> entry : byKey.entrySet()) {
			List<KeyMapping> list = entry.getValue();
			for (int i = 0; i < list.size(); i++) {
				for (int j = i + 1; j < list.size(); j++) {
					KeyMapping a = list.get(i), b = list.get(j);
					if (!clash(a, b)) {
						continue;
					}
					String pair = pair(a.getName(), b.getName()) + "@" + entry.getKey();
					// (a share made by rebinding in Controls, between two things that already worked, is the player's choice)
					boolean gained = !joined || !lastLive.contains(a.getName()) || !lastLive.contains(b.getName());
					if (SEEN.add(pair) && gained && !QUEUE.contains(entry.getKey())) {
						QUEUE.add(entry.getKey());
					}
				}
			}
		}
		lastLive = live;
		joined = true;
	}

	/** Every bound key mapping that works for you now, by the key it's on. */
	private static Map<String, List<KeyMapping>> byKey(Minecraft minecraft, Player player) {
		Map<String, List<KeyMapping>> byKey = new LinkedHashMap<>();
		for (KeyMapping mapping : minecraft.options.keyMappings) {
			if (live(mapping, player)) {
				byKey.computeIfAbsent(KeyMappingHelper.getBoundKeyOf(mapping).getName(), k -> new ArrayList<>()).add(mapping);
			}
		}
		return byKey;
	}

	/** The key mappings on {@code key} that work for you now and clash with another there (empty if none do). */
	static List<KeyMapping> clashing(Minecraft minecraft, Player player, String key) {
		List<KeyMapping> on = byKey(minecraft, player).getOrDefault(key, List.of());
		List<KeyMapping> out = new ArrayList<>();
		for (KeyMapping a : on) {
			for (KeyMapping b : on) {
				if (a != b && clash(a, b)) {
					out.add(a);
					break;
				}
			}
		}
		return out;
	}

	/** Key mappings other than {@code mapping} bound to {@code key} that work for you now. */
	public static List<KeyMapping> alsoOn(Minecraft minecraft, Player player, InputConstants.Key key, KeyMapping mapping) {
		List<KeyMapping> out = new ArrayList<>();
		for (KeyMapping other : minecraft.options.keyMappings) {
			if (other != mapping && live(other, player) && KeyMappingHelper.getBoundKeyOf(other).equals(key) && !planned(mapping.getName(), other.getName())) {
				out.add(other);
			}
		}
		return out;
	}

	private static boolean clash(KeyMapping a, KeyMapping b) {
		return !planned(a.getName(), b.getName()) && !keep().contains(pair(a.getName(), b.getName()));
	}

	/** Whether {@code mapping} is bound and does something for you now. */
	static boolean live(KeyMapping mapping, Player player) {
		if (mapping.isUnbound() || KeyMapping.Category.DEBUG.equals(mapping.getCategory())) {
			return false;
		}
		String name = mapping.getName();
		if (name.startsWith("key.jei.") || SITUATIONAL.contains(name)) {
			return false;
		}
		Predicate<Player> shared = sharedTest(name);
		if (shared != null) {
			return shared.test(player);
		}
		for (String prefix : ASKS_FIRST) {
			if (name.startsWith(prefix)) {
				return false;
			}
		}
		if (name.startsWith("key.jaymospowers.") || name.startsWith("key.jaymosnanites.")) {
			return ours(name.substring(name.indexOf('.', 4) + 1), name.startsWith("key.jaymosnanites."), player);
		}
		return true;
	}

	/** Powers' own keys: a power's keys while you have it and they answer, a suit's while you wear it. */
	static boolean ours(String id, boolean nanites, Player player) {
		if (nanites) {
			return com.jaymospowers.power.nanite.form.NanoAttachments.get(player).absorbed();
		}
		Power power = com.jaymospowers.core.Powers.of(player);
		String path = power == null ? "" : power.id().getPath();
		switch (id) {
			case "ability_1", "ability_2", "ability_3", "ability_4", "mode", "ultimate", "web_symbiote" -> {
				String slot = "web_symbiote".equals(id) ? "special" : id;
				if (power == null) {
					return id.startsWith("ability_") && (com.jaymospowers.rig.Rig.wearsAny(player) || com.jaymospowers.rig.RigCall.parked(player));
				}
				for (KeyGuide.Line line : KeyGuide.lines(power, player)) {
					if (slot.equals(line.slot()) && !line.locked()) {
						return true;
					}
				}
				return false;
			}
			case "zfighter_wheel", "ki_sense", "impact_frames", "scouter_scan" -> {
				return "zfighter".equals(path);
			}
			case "dino_roar", "dino_special" -> {
				return com.jaymospowers.client.dino.DinoClient.riddenDino() != null;
			}
			case "costume_mask" -> {
				com.jaymospowers.costume.CostumeDesign worn = com.jaymospowers.costume.Costume.worn(player);
				return worn != null && worn.mask() != com.jaymospowers.costume.CostumeDesign.Mask.NONE;
			}
			default -> {
			}
		}
		if (id.startsWith("web_")) {
			return "web".equals(path);
		}
		if (id.startsWith("speed_")) {
			return "chrono".equals(path);
		}
		if (id.startsWith("arsenal_")) {
			return "arsenal".equals(path);
		}
		if (id.startsWith("wind_storm_")) {
			return "wind".equals(path);
		}
		if (id.equals("rig") || id.startsWith("rig_piece_")) {
			return com.jaymospowers.rig.Rig.wearsAny(player) || com.jaymospowers.rig.RigCall.parked(player);
		}
		return true;
	}

	@SuppressWarnings("unchecked")
	private static @Nullable Predicate<Player> sharedTest(String name) {
		if (!(FabricLoader.getInstance().getObjectShare().get(SHARE_LIVE) instanceof Map<?, ?> map)) {
			return null;
		}
		Object exact = map.get(name);
		if (exact instanceof Predicate<?> test) {
			return (Predicate<Player>)test;
		}
		Predicate<Player> best = null;
		int bestLength = -1;
		for (Map.Entry<?, ?> entry : map.entrySet()) {
			if (entry.getKey() instanceof String key && key.endsWith("*") && name.startsWith(key.substring(0, key.length() - 1))
				&& key.length() > bestLength && entry.getValue() instanceof Predicate<?> test) {
				best = (Predicate<Player>)test;
				bestLength = key.length();
			}
		}
		return best;
	}

	/** Whether {@code a} and {@code b} share a key on purpose. */
	static boolean planned(String a, String b) {
		List<String> pairs = new ArrayList<>(PLANNED);
		if (FabricLoader.getInstance().getObjectShare().get(SHARE_PLANNED) instanceof Set<?> shared) {
			for (Object pair : shared) {
				if (pair instanceof String text) {
					pairs.add(text);
				}
			}
		}
		for (String pair : pairs) {
			int bar = pair.indexOf('|');
			if (bar < 0) {
				continue;
			}
			String x = pair.substring(0, bar), y = pair.substring(bar + 1);
			if (matches(x, a) && matches(y, b) || matches(x, b) && matches(y, a)) {
				return true;
			}
		}
		return false;
	}

	private static boolean matches(String pattern, String name) {
		return pattern.endsWith("*") ? name.startsWith(pattern.substring(0, pattern.length() - 1)) : pattern.equals(name);
	}

	private static String pair(String a, String b) {
		return a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
	}

	/** How many clashes still wait their turn after the one open now. */
	static int waiting(Minecraft minecraft, Player player) {
		int n = 0;
		for (String key : QUEUE) {
			if (clashing(minecraft, player, key).size() > 1) {
				n++;
			}
		}
		return n;
	}

	/** Skip every clash still waiting (Later, then Skip all); they're offered again next time you join a world. */
	static void skipAll() {
		QUEUE.clear();
	}

	/** A clash window closed: if another waits, it's handed over (it slides in and flashes, so the change shows). */
	static void closed(Minecraft minecraft) {
		if (minecraft.player != null && waiting(minecraft, minecraft.player) > 0) {
			handedOverAt = net.minecraft.util.Util.getMillis();
		}
	}

	/** Keep every share among {@code mappings}: never ask about these pairs again. */
	static void keepBoth(List<KeyMapping> mappings) {
		Set<String> pairs = keep();
		boolean added = false;
		for (int i = 0; i < mappings.size(); i++) {
			for (int j = i + 1; j < mappings.size(); j++) {
				added |= pairs.add(pair(mappings.get(i).getName(), mappings.get(j).getName()));
			}
		}
		if (added) {
			try {
				Files.write(path(), pairs);
			} catch (IOException e) {
				com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't write {}", path(), e);
			}
		}
	}

	private static Set<String> keep() {
		if (keep == null) {
			keep = new LinkedHashSet<>();
			Path path = path();
			if (Files.exists(path)) {
				try {
					for (String line : Files.readAllLines(path)) {
						if (!line.isBlank()) {
							keep.add(line.strip());
						}
					}
				} catch (IOException e) {
					com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't read {}", path, e);
				}
			}
		}
		return keep;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(KEEP_FILE);
	}
}
