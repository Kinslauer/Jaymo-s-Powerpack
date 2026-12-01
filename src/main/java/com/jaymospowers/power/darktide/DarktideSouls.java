package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.stamina.Feathers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.phys.Vec3;

/**
 * The summoner's side of Necromancy (Andy's Awakening pick "Soul summoner", folded into Darktide).
 * <ul>
 * <li><b>Kills give shadows.</b> Corrupted or not, whatever you (or a risen shadow of yours) kill gives up its shadow at once,
 * with no body to kneel over; its corpse is marked ({@link #TAKEN_TAG}) so the same shadow is not taken from it again. A
 * villager, and anything with {@link #GREAT_HEALTH} health or more, still has to be taken from the body (Z held).</li>
 * <li><b>They cost stamina to keep.</b> Every risen shadow wears {@link #UPKEEP} of a feather a tick off your row. Run dry
 * and the newest sinks back into the dark: it is not lost, and neither is one that melts when the corruption lifts or you
 * leave. One that <b>dies</b> is gone for good.</li>
 * <li><b>The soul menu</b> (sprint + Z) lists the shadows you hold, with their ranks. Name them, give each an order and a
 * temper, give one up into another of its kind, and keep up to {@link #WAVES} <b>waves</b> of as many as may stand at once
 * ({@link DarktideTide#mostRisen}). A tap of C raises all of the chosen wave that is not up yet (with no wave set, the
 * last shadow taken).</li>
 * </ul>
 */
public final class DarktideSouls {
	// ---- tuning ----
	/** A kill with this much health or more does not give its shadow up at once. */
	static final float GREAT_HEALTH = 100.0F;
	/** How far from where it died a kill's corpse is looked for (blocks), and for how long after (ticks). */
	static final double CORPSE_REACH = 3.0;
	static final int CORPSE_TICKS = 5;
	/** Stamina (half-feathers a tick) each risen shadow wears off, and how often a spent master loses one (ticks). */
	static final float UPKEEP = 0.04F;
	static final int SINK_EVERY = 20;
	/** A corpse whose shadow a kill already gave up. Kept on the corpse for good: it stays true. */
	static final String TAKEN_TAG = "jaymospowers_shadow_taken";

	/** The single wave kept before there were three ({@link #WAVE_SETS}); still declared so older saves load, never read. */
	static final AttachmentType<List<String>> WAVE = AttachmentRegistry.create(JaymosPowers.id("darktide_wave"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());

	private record Kill(ServerLevel level, Vec3 at, EntityType<?> type, long until) {
	}

	/** How many shadows {@code player} has taken over a life (the army grows with it, {@link DarktideTide#mostRisen}). */
	static final AttachmentType<Integer> TAKEN = AttachmentRegistry.create(JaymosPowers.id("darktide_taken"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	static int takenCount(ServerPlayer player) {
		Integer n = player.getAttached(TAKEN);
		return n == null ? 0 : n;
	}

	/** One more shadow taken. */
	static void counted(ServerPlayer player) {
		player.setAttached(TAKEN, takenCount(player) + 1);
	}

	private static final List<Kill> KILLS = new ArrayList<>();

	private DarktideSouls() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register(DarktideSouls::afterDeath);
		ServerTickEvents.END_SERVER_TICK.register(DarktideSouls::tick);
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.SoulsDone.TYPE, (payload, ctx) -> done(ctx.player(), payload));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> KILLS.clear());
	}

	// ---- kills give shadows -------------------------------------------------------------------------------------------

	private static void afterDeath(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || mob instanceof AbstractVillager
			|| mob.getMaxHealth() >= GREAT_HEALTH || mob.entityTags().contains(DarktideTide.NO_CORPSE_TAG)) {
			return;
		}
		Entity by = source.getEntity();
		ServerPlayer killer = by instanceof ServerPlayer p ? p : by == null ? null : DarktideTide.masterOf(by, level.getServer());
		if (killer == null || !DarktidePower.has(killer)) {
			return;
		}
		List<String> shadows = DarktideState.mutable(DarktideState.save(killer).shadows());
		// the risen count too: each must have room to sink back
		if (shadows.size() + DarktideTide.risenShadows(killer).size() >= DarktideTide.MAX_SHADOWS) {
			return;
		}
		shadows.add(DarktideShadow.fresh(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString(), null).write());
		counted(killer);
		com.jaymospowers.core.trials.PowerTrials.count(killer, "darktide.shadow", 1);
		killer.setAttached(DarktideState.SAVE, DarktideState.save(killer).withShadows(shadows));
		KILLS.add(new Kill(level, mob.position(), mob.getType(), level.getGameTime() + CORPSE_TICKS));
		Vec3 from = mob.getBoundingBox().getCenter();
		MagicFx.stroke(level, from, killer.getEyePosition().add(0.0, -0.4, 0.0), 0.08F, DarktideLooks.INK);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.4F), from.x, from.y, from.z, 8, 0.3, 0.3, 0.3, 0.03);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.7F, 0.8F);
		killer.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_taken", mob.getType().getDescription(), shadows.size(),
			DarktideTide.MAX_SHADOWS).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
	}

	/** Whether the shadow of {@code corpse} went to a kill already. */
	static boolean taken(Entity corpse) {
		return corpse.entityTags().contains(TAKEN_TAG);
	}

	/** The kills whose shadows were taken: the corpse each left is marked, once Jaymo's Kitchen has laid it. */
	private static void markCorpses() {
		for (Iterator<Kill> it = KILLS.iterator(); it.hasNext(); ) {
			Kill kill = it.next();
			Entity corpse = null;
			double best = CORPSE_REACH * CORPSE_REACH;
			for (Entity e : kill.level.getEntities((Entity) null, new net.minecraft.world.phys.AABB(kill.at, kill.at).inflate(CORPSE_REACH),
				e -> !taken(e) && KitchenCompat.freeCorpseOf(e) == kill.type)) {
				double d = e.distanceToSqr(kill.at);
				if (d <= best) {
					best = d;
					corpse = e;
				}
			}
			if (corpse != null) {
				corpse.addTag(TAKEN_TAG);
				it.remove();
			} else if (kill.level.getGameTime() >= kill.until) {
				it.remove();
			}
		}
	}

	// ---- the waves ----------------------------------------------------------------------------------------------------

	/** How many waves can be kept; a wave is a list of shadow keys ({@link DarktideShadow#key}). */
	static final int WAVES = 3;
	/** The waves kept in the soul menu, and which one C raises. Saved, kept through death. */
	static final AttachmentType<List<List<String>>> WAVE_SETS = AttachmentRegistry.create(JaymosPowers.id("darktide_waves"),
		builder -> builder.persistent(Codec.STRING.listOf().listOf()).copyOnDeath());
	static final AttachmentType<Integer> ACTIVE_WAVE = AttachmentRegistry.create(JaymosPowers.id("darktide_active_wave"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	static List<List<String>> waves(ServerPlayer player) {
		List<List<String>> stored = player.getAttached(WAVE_SETS);
		List<List<String>> out = new ArrayList<>();
		for (int i = 0; i < WAVES; i++) {
			out.add(stored != null && i < stored.size() ? new ArrayList<>(stored.get(i)) : new ArrayList<>());
		}
		return out;
	}

	static int active(ServerPlayer player) {
		Integer active = player.getAttached(ACTIVE_WAVE);
		return active == null ? 0 : Math.floorMod(active, WAVES);
	}

	/** The wave C raises. */
	static List<String> wave(ServerPlayer player) {
		return waves(player).get(active(player));
	}

	/**
	 * The shadows of {@code player}'s wave that are not up yet, taken out of {@code shadows} (as many as there is room for).
	 * Empty with no wave set, or when all of it is up.
	 */
	static List<String> pending(ServerPlayer player, List<String> shadows, int room) {
		List<String> want = new ArrayList<>(wave(player));
		want.removeAll(DarktideTide.risenShadows(player));
		List<String> out = new ArrayList<>();
		for (String key : want) {
			if (out.size() >= room) {
				break;
			}
			int at = DarktideShadow.find(shadows, key);
			if (at >= 0) {
				out.add(shadows.remove(at));
			}
		}
		return out;
	}

	/** Sprint + Z: the soul menu opens. True if it did (the key is taken). */
	static boolean openMenu(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, DarktideNet.Souls.TYPE)) {
			return false;
		}
		List<String> shadows = DarktideState.save(player).shadows();
		// only for the corrupted with shadows held, and never over a corpse in the sights (Z there is the harvest)
		if (!DarktidePower.corrupted(player) || shadows.isEmpty() || DarktideTide.aimedCorpse(player) != null) {
			return false;
		}
		List<String> upgraded = DarktideShadow.upgrade(shadows);
		if (upgraded != shadows) {
			// shadows kept the old way get records (and keys); the waves that named them the old way are let go
			shadows = upgraded;
			player.setAttached(DarktideState.SAVE, DarktideState.save(player).withShadows(shadows));
			player.removeAttached(WAVE_SETS);
		}
		List<DarktideNet.Soul> souls = new ArrayList<>();
		List<String> keys = new ArrayList<>();
		for (String stored : shadows) {
			DarktideShadow shadow = DarktideShadow.read(stored);
			keys.add(shadow.key);
			souls.add(new DarktideNet.Soul(shadow.type, shadow.name, shadow.kills, shadow.rank(), shadow.order, shadow.temper, shadow.look != null));
		}
		List<List<Integer>> picked = new ArrayList<>();
		// how many of each wave are up already (they stay in it, and take room)
		List<String> risen = DarktideTide.risenShadows(player);
		List<Integer> up = new ArrayList<>();
		for (List<String> wave : waves(player)) {
			int n = 0;
			for (String key : wave) {
				if (risen.contains(key)) {
					n++;
				}
			}
			up.add(n);
		}
		for (List<String> wave : waves(player)) {
			List<Integer> in = new ArrayList<>();
			for (int i = 0; i < keys.size(); i++) {
				if (wave.contains(keys.get(i))) {
					in.add(i);
				}
			}
			picked.add(in);
		}
		DarktidePower.live(player).menuKeys = keys;
		ServerPlayNetworking.send(player, new DarktideNet.Souls(souls, picked, up, active(player), DarktideTide.mostRisen(player)));
		return true;
	}

	/** The menu closed: names, orders and tempers set, shadows given up into others, the waves picked. */
	private static void done(ServerPlayer player, DarktideNet.SoulsDone done) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live == null || live.menuKeys == null || !DarktidePower.has(player)) {
			return;
		}
		List<String> keys = live.menuKeys;
		live.menuKeys = null;
		List<String> shadows = DarktideState.mutable(DarktideState.save(player).shadows());
		for (int i = 0; i < keys.size(); i++) {
			int at = DarktideShadow.find(shadows, keys.get(i));
			if (at < 0) {
				continue;
			}
			DarktideShadow shadow = DarktideShadow.read(shadows.get(at));
			if (i < done.names().size()) {
				shadow.name = cleanName(done.names().get(i));
			}
			if (i < done.orders().size()) {
				shadow.order = Math.floorMod(done.orders().get(i), DarktideShadow.ORDERS);
			}
			if (i < done.tempers().size()) {
				shadow.temper = Math.floorMod(done.tempers().get(i), DarktideShadow.TEMPERS);
			}
			shadows.set(at, shadow.write());
		}
		// a shadow given up into another of its kind adds half its kills to it
		List<String> gone = new ArrayList<>();
		List<Integer> fusions = done.fusions();
		for (int f = 0; f + 1 < fusions.size(); f += 2) {
			int from = fusions.get(f), into = fusions.get(f + 1);
			if (from == into || from < 0 || into < 0 || from >= keys.size() || into >= keys.size()) {
				continue;
			}
			int a = DarktideShadow.find(shadows, keys.get(from));
			int b = DarktideShadow.find(shadows, keys.get(into));
			if (a < 0 || b < 0) {
				continue;
			}
			DarktideShadow donor = DarktideShadow.read(shadows.get(a));
			DarktideShadow kept = DarktideShadow.read(shadows.get(b));
			if (!donor.type.equals(kept.type) || donor.look != null || kept.look != null) {
				continue;
			}
			kept.kills += donor.kills / 2;
			// what it was handed comes back to you
			donor.items(player.level().registryAccess()).values().forEach(stack -> DarktideArmy.give(player, stack));
			shadows.set(b, kept.write());
			shadows.remove(a);
			gone.add(donor.key);
		}
		if (!gone.isEmpty()) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.8F, 0.5F);
			player.level().sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.4, 0.5, 0.4, 0.02);
		}
		player.setAttached(DarktideState.SAVE, DarktideState.save(player).withShadows(shadows));
		// the waves: those of each old wave that are up now stay in it, then the shadows picked there
		int most = DarktideTide.mostRisen(player);
		List<String> up = DarktideTide.risenShadows(player);
		List<List<String>> old = waves(player);
		List<List<String>> waves = new ArrayList<>();
		for (int w = 0; w < WAVES; w++) {
			List<String> wave = new ArrayList<>();
			for (String key : old.get(w)) {
				if (up.contains(key)) {
					wave.add(key);
				}
			}
			List<Integer> picked = w < done.waves().size() ? done.waves().get(w) : List.of();
			for (int i : new java.util.TreeSet<>(picked)) {
				if (i >= 0 && i < keys.size() && wave.size() < most && !gone.contains(keys.get(i)) && !wave.contains(keys.get(i))) {
					wave.add(keys.get(i));
				}
			}
			waves.add(List.copyOf(wave));
		}
		player.setAttached(WAVE_SETS, List.copyOf(waves));
		int active = Math.floorMod(done.active(), WAVES);
		player.setAttached(ACTIVE_WAVE, active);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.wave_set", waves.get(active).size(), most)
			.withStyle(ChatFormatting.DARK_AQUA));
	}

	/** A name typed in the menu, made safe: no formatting codes or control characters, at most {@link DarktideShadow#MAX_NAME}. */
	private static String cleanName(String typed) {
		String name = ChatFormatting.stripFormatting(typed);
		StringBuilder out = new StringBuilder();
		for (int i = 0; name != null && i < name.length() && out.length() < DarktideShadow.MAX_NAME; i++) {
			char c = name.charAt(i);
			if (c >= ' ' && c != 127) {
				out.append(c);
			}
		}
		return out.toString().strip();
	}

	// ---- upkeep -------------------------------------------------------------------------------------------------------

	/** Each tick for a Darktide user with shadows up: they wear the stamina down, and a spent master loses the newest. */
	static void upkeep(ServerPlayer player, DarktideLive live) {
		int kept = live.risen.size() + DarktideArmy.bondCount(player);
		if (kept == 0) {
			return;
		}
		Feathers.drain(player, UPKEEP * kept);
		if (player.tickCount % SINK_EVERY == 0 && !player.isCreative() && !player.isSpectator() && Feathers.view(player).exhausted()
			&& DarktideTide.sinkNewest(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shadow_sinks").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		}
	}

	private static void tick(MinecraftServer server) {
		if (!KILLS.isEmpty()) {
			markCorpses();
		}
	}
}
