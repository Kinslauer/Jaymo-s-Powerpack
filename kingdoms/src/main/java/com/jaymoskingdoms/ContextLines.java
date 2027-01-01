package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-11-23): "a low profile floating menu with all the possible controls when in context". Jaymo's Powers draws
 * the list by the crosshair ({@code client.hud.ContextHints}); these are Kingdoms' lines in it, worked out on the client
 * from what it knows: someone of the village to greet (your hand out, {@link Handshakes}), a ruler to bow to, or one you
 * know to talk to, or that they're busy ({@link ContextBusy}); a fainted one to shake awake ({@link Overcome}); and, sneaking up behind them empty handed, a pocket to pick
 * ({@link Pickpocket}, once you've learned how). Andy (2026-11-26) wanted every control there, not only the ones for the
 * sneak you're holding, so the list no longer changes when you sneak. Each line is {how ("tap" or "hold"), lang key, key bindings...}. Handed to Powers through Fabric Loader's object
 * share (Kingdoms doesn't depend on it); without Powers nothing is drawn.
 */
public final class ContextLines {
	private static final String SHARE = "jaymos:context_hints";

	private ContextLines() {
	}

	/** From the client's initializer. */
	@SuppressWarnings("unchecked")
	public static void register() {
		BiFunction<Player, Entity, List<String[]>> lines = ContextLines::lines;
		Object[] source = {JaymosKingdoms.id("context").toString(), lines};
		FabricLoader.getInstance().getObjectShare().whenAvailable(SHARE,
			(key, adder) -> ((java.util.function.Consumer<Object[]>) adder).accept(source));
		// (Andy, 2026-12-15, sparring a guard) Kitchen's interact key leaves someone busy fighting you alone: no outline, no prompt
		FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:interact_fighting",
			(java.util.function.Predicate<Entity>) e -> "fight".equals(ContextBusy.why(e.getId())) && ContextBusy.YOU.equals(ContextBusy.foe(e.getId())));
	}

	/**
	 * (Andy's picks, 2026-12-13: "the key talks (greet, bow, talk or busy)") Talking to an MCA villager is Kitchen's interact
	 * key now, its prompt the line that was here ({@link #talk}): an {@code Object[]} of {entity label, null, null, null}
	 * under Kitchen's key for Kingdoms ({@code Interact.PROVIDERS}). No act of its own: Kitchen gives them the right-click of
	 * an empty hand, which MCA answers. From the common initializer, so the server knows the key does something to them.
	 */
	public static void registerInteract() {
		BiFunction<Player, Entity, String> label = ContextLines::talk;
		// (Andy, 2026-12-21: "trouble with freeing captives") the key held on a captive after its press keeps working their
		// chain loose, as a held right-click does (PrisonTalk#keepWorking): Kitchen's entity hold
		java.util.function.BiPredicate<Player, Entity> hold = (player, entity) -> entity instanceof Villager v && Captives.bound(v)
			&& player instanceof net.minecraft.server.level.ServerPlayer sp && PrisonTalk.keepWorking(sp, v);
		FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:interact", new Object[] {label, null, null, null, hold});
	}

	/**
	 * What the interact key says to {@code target}: talk, greet, bow, or busy; null if it isn't someone to talk to. On the
	 * server, where who's known and who's busy aren't kept, any MCA adult awake is "talk".
	 */
	static @org.jspecify.annotations.Nullable String talk(Player player, Entity target) {
		if (!(target instanceof LivingEntity person) || !person.isAlive() || person.isBaby() || !(person instanceof Villager || person instanceof Folk)
			|| !McaCompat.isMca(person) || person.isSleeping() || person.getPose() == Pose.SLEEPING) {
			return null;
		}
		if (!player.level().isClientSide()) {
			return "jaymoskingdoms.context.talk";
		}
		if (Captives.bound(person) && !Shackles.tethered(player)) {
			// (Andy, 2026-12-21, the prompt said "greet" on someone in chains) not in chains yourself, the key works theirs loose
			return "jaymoskingdoms.context.free_chain";
		}
		String busy = ContextBusy.why(person.getId());
		if (busy != null) {
			return busyLine(person.getId(), busy);
		}
		boolean known = Introductions.knownHere(person);
		String action = Rulers.is(person) ? known ? "talk" : "bow" : known || Outlaws.is(person) ? "talk" : "greet";
		return "jaymoskingdoms.context." + action;
	}

	/**
	 * (busy-fighting picks s1, s2) The busy line for the one with entity id {@code id}: a fight names the foe, "busy
	 * (fighting a zombie)", "busy (fighting you)". Powers shows a line's text through its lang key, and text that is no key
	 * shows as written, so the named line is put together here.
	 */
	private static String busyLine(int id, String busy) {
		String foe = "fight".equals(busy) ? ContextBusy.foe(id) : null;
		if (foe == null) {
			return "jaymoskingdoms.context.busy." + busy;
		}
		net.minecraft.locale.Language language = net.minecraft.locale.Language.getInstance();
		if (ContextBusy.YOU.equals(foe)) {
			return language.getOrDefault("jaymoskingdoms.context.busy.fight_you");
		}
		return String.format(language.getOrDefault("jaymoskingdoms.context.busy.fight_foe"), foe);
	}

	static List<String[]> lines(Player player, Entity target) {
		List<String[]> list = new ArrayList<>();
		if (!(target instanceof LivingEntity person) || !person.isAlive() || person.isBaby() || !(person instanceof Villager || person instanceof Folk)) {
			return list;
		}
		// (someone downed or tied up is a body: Powers lists what can be done to them, and asks no one else)
		if (person.getPose() == Pose.SLEEPING && !person.isSleeping()) {
			// fainted from fright (Overcome): a shake brings them round
			list.add(new String[] {"tap", "jaymoskingdoms.context.shake_awake", "key.sneak", "key.use"});
			return list;
		}
		// Andy (2026-11-26): "the talk option should change with context. saying "busy" when they are". (Andy's picks,
		// 2026-12-13) That line is the interact key's prompt now ({@link #talk}); right-click still talks too
		// sneaking up behind them (or at their bedside) empty handed, the hand goes in their pocket (Pickpocket), which takes
		// the sneak click
		boolean pocket = Pickpocket.markable(person) && player.getMainHandItem().isEmpty() && player.distanceTo(person) <= Pickpocket.ATTACH_RANGE
			&& (person.isSleeping() || behind(player, person, Skills.behindCos(player, Pickpocket.BEHIND_COS)));
		if (pocket) {
			list.add(new String[] {"hold", "jaymoskingdoms.context.pickpocket", "key.sneak", "key.use"});
		}
		return list;
	}

	/** {@code player} stands behind {@code mark} (as {@link Pickpocket}'s own check, here for either side). */
	private static boolean behind(Player player, LivingEntity mark, double behindCos) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, mark.yBodyRot);
		Vec3 to = player.position().subtract(mark.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() < 1.0E-6 || facing.dot(to.normalize()) <= behindCos;
	}
}
