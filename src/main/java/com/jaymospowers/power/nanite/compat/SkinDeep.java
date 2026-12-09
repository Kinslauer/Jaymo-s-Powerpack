package com.jaymospowers.power.nanite.compat;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Set;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.WorldPowers;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Nanotech Body next to Skin Deep (sh4de0's mod), when both are installed. Skin Deep isn't needed and isn't built
 * against: what this uses of it is reached by name, and only what it offers other mods (its hook for add-ons,
 * PlayerAbilities.addGate, and the state it keeps of each player). None of its code or files are copied or changed.
 * If any of that isn't there (another version of Skin Deep, say), this quietly does nothing.
 *
 * <ul>
 * <li>One body at a time: while Skin Deep's swarm is on, Skin Deep is in charge of the body (our cubes step aside,
 *     see the client's SkinDeepLook, and our automatic powers wait). Starting a Nanotech form switches the swarm off:
 *     while you're in one, the gate below doesn't allow the swarm.</li>
 * <li>Nanites unlock Skin Deep's big powers: without nanites, only its basics (the swarm, the cube, squeezing through
 *     gaps, soft landings); everything else (copying mobs, the boat, wings, blocks and water, transfer, carrying...)
 *     needs nanites taken in. In creative, or in a world set to /nanoworld skindeep open, all of it is open.</li>
 * </ul>
 * Skin Deep's own rules and skill tree still apply on top (each of its gates has to agree).
 */
public final class SkinDeep {
	private SkinDeep() {
	}

	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("skindeep");

	/** Skin Deep's powers anyone can use (by its own names): the swarm, the groups the rest sit in, the cube, squeezing through, soft landings. */
	static final Set<String> BASIC = Set.of("mod", "swarm", "forms", "movement", "protection", "cube", "squeeze", "falls");

	private static volatile boolean gate;
	private static @Nullable Method stateOf;
	private static @Nullable Method swarm;
	private static @Nullable Method refresh;
	private static @Nullable Method abilityId;

	/** At startup: finds what's needed of Skin Deep and hands it our gate. */
	public static void init() {
		if (!LOADED) {
			return;
		}
		try {
			final Class<?> powerHitbox = Class.forName("fr.skindeep.power.PowerHitbox");
			stateOf = powerHitbox.getMethod("stateOf", Player.class);
			swarm = Class.forName("fr.skindeep.network.PowerState").getMethod("swarm");
		} catch (ReflectiveOperationException | LinkageError e) {
			NaniteBody.LOG.warn("[nanotech] Skin Deep is installed, but its swarm state wasn't found (another version?): the two bodies won't take turns. {}", e.toString());
		}
		try {
			final Class<?> gateType = Class.forName("fr.skindeep.ability.AbilityGate");
			final Class<?> playerAbilities = Class.forName("fr.skindeep.server.PlayerAbilities");
			abilityId = Class.forName("fr.skindeep.ability.Ability").getMethod("id");
			refresh = playerAbilities.getMethod("refresh", ServerPlayer.class);
			final InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
				case "allows" -> args != null && args.length == 2 && args[0] instanceof ServerPlayer player ? allowsSafely(player, args[1]) : Boolean.TRUE;
				case "equals" -> args != null && args.length == 1 && proxy == args[0];
				case "hashCode" -> System.identityHashCode(proxy);
				case "toString" -> "Nanites (nanites unlock Skin Deep's big powers)";
				default -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null;
			};
			final Object ours = Proxy.newProxyInstance(gateType.getClassLoader(), new Class<?>[] {gateType}, handler);
			playerAbilities.getMethod("addGate", gateType).invoke(null, ours);
			gate = true;
			NaniteBody.LOG.info("[nanotech] Skin Deep is installed too: its big powers unlock with nanites, and the two bodies take turns");
		} catch (ReflectiveOperationException | LinkageError e) {
			NaniteBody.LOG.warn("[nanotech] Skin Deep is installed, but its hook for add-ons wasn't found (another version?): its powers stay as Skin Deep sets them. {}", e.toString());
		}
	}

	/** Is Skin Deep's swarm on for this player (on either side)? False without Skin Deep, or if it can't be told. */
	public static boolean swarmOn(final Player player) {
		final Method state = stateOf;
		final Method on = swarm;
		if (state == null || on == null) {
			return false;
		}
		try {
			final Object now = state.invoke(null, player);
			return now != null && Boolean.TRUE.equals(on.invoke(now));
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			stateOf = null; // something changed under us: stop asking, rather than fail every tick
			NaniteBody.LOG.warn("[nanotech] Couldn't read Skin Deep's swarm state; the two bodies won't take turns: {}", e.toString());
			return false;
		}
	}

	/** A Nanotech form you started yourself (while you're in one, Skin Deep's swarm waits); the landing splash happens on its own. */
	public static boolean deliberate(final NanoForm form) {
		return form != NanoForm.HUMAN && form != NanoForm.CUSHION;
	}

	/**
	 * Our part of what Skin Deep lets this player use, by its own name for the power (all of Skin Deep's gates have to
	 * agree). Called by Skin Deep, on the server.
	 */
	static boolean allows(final ServerPlayer player, final String ability) {
		final NanoState state = NanoAttachments.get(player);
		if (ability.equals("swarm") && state.absorbed() && deliberate(state.form())) {
			return false; // in a Nanotech form: the swarm waits (and, if it was on, goes off)
		}
		if (BASIC.contains(ability) || WorldPowers.skinDeepOpen || player.isCreative() || player.isSpectator()) {
			return true;
		}
		return state.absorbed();
	}

	private static Boolean allowsSafely(final ServerPlayer player, final Object ability) {
		try {
			final Method id = abilityId;
			return id == null || allows(player, String.valueOf(id.invoke(ability)));
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			return Boolean.TRUE; // never take away more than we mean to
		}
	}

	/**
	 * Something our gate goes by changed for this player (nanites taken in or out, a Nanotech form started or ended):
	 * Skin Deep looks again now rather than at its next check (a fraction of a second later).
	 */
	public static void changed(final ServerPlayer player) {
		final Method again = refresh;
		if (!gate || again == null || player.level().getServer() == null) {
			return;
		}
		try {
			again.invoke(null, player);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			refresh = null;
			NaniteBody.LOG.warn("[nanotech] Couldn't ask Skin Deep to look again: {}", e.toString());
		}
	}

	/** The world's setting changed: everyone's looked at again. */
	public static void changedForEveryone(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			changed(player);
		}
	}

	/** Is our gate in Skin Deep (so its big powers wait for nanites)? */
	public static boolean gated() {
		return gate;
	}
}
