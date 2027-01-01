package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Parties;
import com.jaymoskingdoms.ScreenGlow;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;

/**
 * Smoke Screen (Thief tree, Mythos track c2, after Mercenaries &amp; Artificers' idea; our own code): a smoke bomb a Thief
 * with it throws (Jaymo's Powers' {@code gear.belt.SmokeBombs}) hides only the Thief's side, the Thief, their party, their
 * beasts and their hired band. Foes standing in its thick smoke aren't hidden: they glow through walls on the screens of
 * the Thief and their party while they're in it and for {@link #GLOW_AFTER} ticks after. Guards keeping watch
 * ({@link GuardWatch}) lose whoever the smoke hides: no glimpse of them, and what suspicion they had is dropped.
 * <p>
 * Jaymo's Powers asks, by reflection, as it looks over a bomb's cloud: {@link #screens}, {@link #foe}, {@link #hid}.
 */
public final class SmokeScreen {
	/** The Thief node. */
	public static final String NODE = "thief_smoke_screen";
	/** How long (ticks) a foe glows after the smoke last showed it (the cloud is looked over every 5 ticks). */
	static final int GLOW_AFTER = 60, LOOK_EVERY = 5;
	/** How long (ticks) one look's hiding from the guards lasts. */
	static final int HIDDEN_TICKS = 10;

	/** Each Thief's foes shown since the last send (entity ids). */
	private static final Map<UUID, Set<Integer>> SHOWN = new HashMap<>();
	/** Who the smoke hides from the guards, until when (game time). */
	private static final Map<UUID, Long> HIDDEN = new HashMap<>();

	private SmokeScreen() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeScreen::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOWN.clear();
			HIDDEN.clear();
		});
	}

	/** Whether {@code thief}'s smoke bombs screen their side. */
	public static boolean screens(ServerPlayer thief) {
		return ClassTrees.has(thief, NODE) > 0;
	}

	/** Whether {@code e}, in {@code thief}'s screening smoke, is a foe (shown, and glowing for the Thief's side) rather than hidden. */
	public static boolean foe(ServerPlayer thief, LivingEntity e) {
		if (allied(thief, e)) {
			return false;
		}
		SHOWN.computeIfAbsent(thief.getUUID(), id -> new HashSet<>()).add(e.getId());
		return true;
	}

	/** {@code e} is hidden in {@code thief}'s screening smoke: the guards lose them. */
	public static void hid(ServerPlayer thief, LivingEntity e) {
		HIDDEN.put(e.getUUID(), e.level().getGameTime() + HIDDEN_TICKS);
	}

	/** Whether a Smoke Screen hides {@code e} from the guards now. */
	public static boolean hidden(Entity e) {
		Long until = HIDDEN.get(e.getUUID());
		return until != null && until > e.level().getGameTime();
	}

	/** {@code e} is on {@code thief}'s side: the Thief, one of their party, a beast of theirs, or one of their band. */
	public static boolean allied(ServerPlayer thief, LivingEntity e) {
		for (ServerPlayer member : Parties.members(thief)) {
			if (e == member || e instanceof ServerPlayer other && Parties.allied(member, other)
				|| e instanceof OwnableEntity pet && pet.getOwner() == member || Comrades.side(e).equals(Comrades.side(member))) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (!SHOWN.isEmpty()) {
			for (Map.Entry<UUID, Set<Integer>> e : SHOWN.entrySet()) {
				ServerPlayer thief = server.getPlayerList().getPlayer(e.getKey());
				if (thief == null) {
					continue;
				}
				for (ServerPlayer member : Parties.members(thief)) {
					if (member.level() == thief.level()) {
						ScreenGlow.show(member, e.getValue(), GLOW_AFTER + LOOK_EVERY);
					}
				}
			}
			SHOWN.clear();
		}
		if (server.getTickCount() % 100 == 0 && !HIDDEN.isEmpty()) {
			long now = server.overworld().getGameTime();
			for (Iterator<Long> it = HIDDEN.values().iterator(); it.hasNext();) {
				if (it.next() <= now) {
					it.remove();
				}
			}
		}
	}
}
