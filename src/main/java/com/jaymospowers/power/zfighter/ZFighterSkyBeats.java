package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The second saga's beats, What the Sky Left Behind (Andy's Z Fighter beat sheet, K1 to K5).
 * <ul>
 * <li><b>K1, the Keeper's story</b> ({@link #pillars}): at sundown on the Lookout's edge he points out over the world, and
 * one by one pillars of light rise where the sleepers lie, the view following his arm to each. Then he asks why you want
 * to know (for the world, for strength, out of curiosity: the hails wheel), and the answer is kept: it colours what he
 * says after.</li>
 * <li><b>K2</b>: the tale's three nights holding the town by a sleeper; on the third the stone pulses as they come
 * ({@link #pulse}).</li>
 * <li><b>K3</b>: without a second shape he walks you to the Chamber door and leaves you there with a line
 * ({@link #toDoor}); with one, he asks to see it, and the Lookout's flags snap in your aura ({@link #showForm}).</li>
 * <li><b>K4, the Tower</b> ({@link #tower}): the Hermit calls down from the top; up beside him, a look through his
 * spyglass at the nearest sleeper, smoke rising off it as it shifts in its sleep and birds lifting; then a bean for the
 * road, grumbling.</li>
 * <li><b>K5, the sleeper</b> ({@link #waking}, {@link #fallen}): its waking is seen (bars, its name, the ground shaking);
 * when it falls the stone goes dark, one of the far pillars of light goes out, and a soft wind passes over you.</li>
 * </ul>
 */
final class ZFighterSkyBeats {
	/** The pillars: at most four, drawn this far off at most (blocks) and this high; the scene's moments (ticks). */
	static final int PILLARS = 4;
	static final double PILLAR_FAR = 160.0, PILLAR_LOW = 30.0, PILLAR_HIGH = 140.0;
	static final int PILLAR_FIRST = 60, PILLAR_GAP = 70, PILLAR_LOOK = 55, PILLAR_COLOR = 0xFFF2C8;
	/** Waiting for sundown: how near the Keeper you have to stay. */
	static final double DUSK_NEAR = 24.0;
	/** The Chamber door is looked for this far round the Keeper; he stops this near it; you're with him this near. */
	static final int DOOR_SEARCH = 28;
	static final double DOOR_NEAR = 2.5, WITH_HIM = 7.0;
	/** Showing him your form: this near; the flags looked for this far round him. */
	static final double SHOW_NEAR = 16.0;
	static final int FLAG_SEARCH = 20;
	/** The Hermit: found this far from the Tower, and you're beside him this near. */
	static final double HERMIT_FAR = 48.0, HERMIT_NEAR = 6.0;
	static final int SCOPE_TICKS = 110;
	/** The Giant's waking is seen within this many blocks. */
	static final double WAKING_SEEN = 64.0;

	private static final class Pillars {
		final LivingEntity keeper;
		final Consumer<String> then;
		final List<Vec3> spots = new ArrayList<>();
		boolean started;
		int ticks;

		Pillars(LivingEntity keeper, Consumer<String> then) {
			this.keeper = keeper;
			this.then = then;
		}
	}

	private static final class Walk {
		final LivingEntity keeper;
		final Runnable then;
		final @Nullable BlockPos door;
		final List<BlockPos> flags = new ArrayList<>();

		Walk(LivingEntity keeper, Runnable then, @Nullable BlockPos door) {
			this.keeper = keeper;
			this.then = then;
			this.door = door;
		}
	}

	private static final Map<UUID, Pillars> PILLARS_SHOWN = new HashMap<>();
	private static final Map<UUID, Walk> DOORS = new HashMap<>();
	private static final Map<UUID, Walk> SHOWS = new HashMap<>();
	/** Fighters the Hermit has called down to, has shown the sleeper to (and when), and whose Tower beat is over. */
	private static final Set<UUID> CALLED = new HashSet<>(), TOWER_DONE = new HashSet<>();
	private static final Map<UUID, Long> SCOPED = new HashMap<>();
	/** Giants whose waking each fighter has seen. */
	private static final Map<UUID, Set<UUID>> WOKEN = new HashMap<>();

	private ZFighterSkyBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterSkyBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PILLARS_SHOWN.clear();
			DOORS.clear();
			SHOWS.clear();
			CALLED.clear();
			TOWER_DONE.clear();
			SCOPED.clear();
			WOKEN.clear();
		});
	}

	// ---- K1: the pillars of light, and why --------------------------------------------------------------------------

	/** The Keeper's story at sundown; {@code then} hears why you wanted to know ("world", "strength", "curious"). */
	static void pillars(ServerPlayer player, LivingEntity keeper, Consumer<String> then) {
		Pillars running = PILLARS_SHOWN.get(player.getUUID());
		if (running != null && running.keeper == keeper) {
			return;
		}
		Pillars p = new Pillars(keeper, then);
		PILLARS_SHOWN.put(player.getUUID(), p);
		if (!ZFighterTales.dusk(player.level())) {
			ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.sky.pillars.wait"));
		}
	}

	/** Where the pillars rise for {@code player}: toward each sleeper (or, with none known, the four winds), not too far to see. */
	private static List<Vec3> spots(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		List<BlockPos> sleepers = new ArrayList<>(ZFighterKingdoms.monoliths(level, true));
		sleepers.sort(Comparator.comparingDouble(b -> b.distSqr(player.blockPosition())));
		List<Vec3> out = new ArrayList<>();
		for (BlockPos foot : sleepers) {
			if (out.size() >= PILLARS) {
				break;
			}
			Vec3 way = new Vec3(foot.getX() + 0.5 - eye.x, 0.0, foot.getZ() + 0.5 - eye.z);
			double far = Math.min(PILLAR_FAR, way.length());
			out.add(way.lengthSqr() < 1.0E-4 ? eye : eye.add(way.normalize().scale(far)));
		}
		for (int i = 0; out.isEmpty() && i < PILLARS; i++) {
			double a = Math.PI / 4.0 + i * Math.PI / 2.0;
			out.add(eye.add(Math.cos(a) * PILLAR_FAR, 0.0, Math.sin(a) * PILLAR_FAR));
		}
		return out;
	}

	private static void pillarTick(ServerPlayer player, Pillars p) {
		ServerLevel level = player.level();
		if (!p.started) {
			if (!ZFighterTales.dusk(level) || player.distanceTo(p.keeper) > DUSK_NEAR) {
				return;
			}
			p.started = true;
			p.spots.addAll(spots(player));
			ZFighterTales.tell(player, p.keeper, Component.translatable("beats.jaymospowers.sky.pillars.look"));
		}
		int t = ++p.ticks;
		if (p.keeper instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		int shown = 0;
		for (int i = 0; i < p.spots.size(); i++) {
			int rise = PILLAR_FIRST + i * PILLAR_GAP;
			if (t < rise) {
				continue;
			}
			shown++;
			Vec3 at = p.spots.get(i);
			if (t == rise) {
				// he points: his arm, and your eyes follow it
				if (p.keeper instanceof Mob mob) {
					mob.getLookControl().setLookAt(at.x, at.y + 20.0, at.z);
				}
				p.keeper.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				ZFighterScenes.look(player, at.add(0.0, 40.0, 0.0), PILLAR_LOOK);
				ZFighterSagaBeats.hear(player, SoundEvents.BEACON_ACTIVATE, SoundSource.AMBIENT, 0.5F, 0.5F + 0.1F * i);
			}
			if (t % 4 == 0) {
				pillar(player, at, Math.min(1.0, (t - rise) / 30.0));
			}
		}
		int end = PILLAR_FIRST + p.spots.size() * PILLAR_GAP + 20;
		if (t == end) {
			ask(player, p);
		}
		if (t > end + 200 || shown == 0 && t > end) {
			PILLARS_SHOWN.remove(player.getUUID());
		}
	}

	/** One pillar of light at {@code at}, risen {@code grown} (0 to 1) of its height: seen by {@code player} however far. */
	private static void pillar(ServerPlayer player, Vec3 at, double grown) {
		ServerLevel level = player.level();
		double top = PILLAR_LOW + (PILLAR_HIGH + PILLAR_LOW) * grown;
		for (double y = -PILLAR_LOW; y < top - PILLAR_LOW; y += 3.0) {
			level.sendParticles(player, MagicFx.mote(PILLAR_COLOR, 3.5F), true, true, at.x, at.y + y, at.z, 1, 0.4, 0.6, 0.4, 0.0);
		}
	}

	/** Why do you want to know? Kept, and it colours what he says after. */
	private static void ask(ServerPlayer player, Pillars p) {
		Consumer<String> answer = why -> {
			ZFighterMemory.note(player, "why", why);
			p.then.accept(why);
		};
		if (!ZFighterNpcs.canAsk()) {
			answer.accept("curious");
			return;
		}
		ZFighterNpcs.ask(player, p.keeper, Component.translatable("beats.jaymospowers.sky.why.ask"), List.of(
			ZFighterNpcs.Option.of("beats.jaymospowers.sky.why.world", true, () -> answer.accept("world")),
			ZFighterNpcs.Option.of("beats.jaymospowers.sky.why.strength", true, () -> answer.accept("strength")),
			ZFighterNpcs.Option.of("beats.jaymospowers.sky.why.curious", true, () -> answer.accept("curious"))));
	}

	/** What the Keeper says, coloured by why you wanted to know (a lang key's last part follows it). */
	static Component keeper(ServerPlayer player, String key) {
		String why = ZFighterMemory.note(player, "why");
		return Component.translatable("beats.jaymospowers.sky." + key + "." + (why.isEmpty() ? "curious" : why));
	}

	// ---- K2: the stone pulses ----------------------------------------------------------------------------------------

	/** The sleeper's stone nearest {@code player} pulses: seen and heard from the town. */
	static void pulse(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos foot = ZFighterKingdoms.nearestMonolith(level, player.blockPosition());
		if (foot == null) {
			return;
		}
		Vec3 at = Vec3.atCenterOf(foot);
		Vec3 way = at.subtract(player.position()).horizontal();
		Vec3 seen = way.lengthSqr() < 1.0E-4 ? at : player.position().add(way.normalize().scale(Math.min(PILLAR_FAR, way.length())));
		for (int i = 0; i < 3; i++) {
			int k = i;
			ZFighterSagaBeats.later(i * 12, () -> {
				for (double y = 0.0; y < 40.0; y += 2.0) {
					level.sendParticles(player, MagicFx.mote(0xB070FF, 2.5F + k), true, true, seen.x, seen.y + y, seen.z, 2, 0.8, 0.3, 0.8, 0.0);
				}
			});
		}
		ZFighterSagaBeats.hear(player, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 1.0F, 0.5F);
		ZFighterSagaBeats.hear(player, SoundEvents.BEACON_POWER_SELECT, SoundSource.AMBIENT, 0.6F, 0.4F);
		ZFighterScenes.look(player, seen.add(0.0, 10.0, 0.0), 40);
	}

	// ---- K3: a second shape ------------------------------------------------------------------------------------------

	/** No second shape yet: the Keeper walks you to the Chamber door, and leaves you there with a line; then {@code then}. */
	static void toDoor(ServerPlayer player, LivingEntity keeper, Runnable then) {
		if (DOORS.containsKey(player.getUUID())) {
			return;
		}
		BlockPos door = door(player.level(), keeper.blockPosition());
		DOORS.put(player.getUUID(), new Walk(keeper, then, door));
		ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.sky.door.come"));
	}

	/** The Chamber door nearest {@code from} (its lower half), or null. */
	private static @Nullable BlockPos door(ServerLevel level, BlockPos from) {
		BlockPos best = null;
		for (BlockPos pos : BlockPos.betweenClosed(from.offset(-DOOR_SEARCH, -6, -DOOR_SEARCH), from.offset(DOOR_SEARCH, 6, DOOR_SEARCH))) {
			if (level.getBlockState(pos).is(ZFighterSites.CHAMBER_DOOR) && !level.getBlockState(pos.below()).is(ZFighterSites.CHAMBER_DOOR)
				&& (best == null || pos.distSqr(from) < best.distSqr(from))) {
				best = pos.immutable();
			}
		}
		return best;
	}

	/** You have a second shape: he asks to see it, and the Lookout's flags snap in your aura; then {@code then}. */
	static void showForm(ServerPlayer player, LivingEntity keeper, Runnable then) {
		if (SHOWS.containsKey(player.getUUID())) {
			return;
		}
		Walk show = new Walk(keeper, then, null);
		ServerLevel level = player.level();
		BlockPos at = keeper.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-FLAG_SEARCH, -4, -FLAG_SEARCH), at.offset(FLAG_SEARCH, 10, FLAG_SEARCH))) {
			var block = level.getBlockState(pos).getBlock();
			if ((block instanceof BannerBlock || block instanceof WallBannerBlock) && show.flags.size() < 32) {
				show.flags.add(pos.immutable());
			}
		}
		SHOWS.put(player.getUUID(), show);
		ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.sky.form.ask"));
	}

	// ---- K4: the Tower -------------------------------------------------------------------------------------------------

	/** At the Tower (its foot): the Hermit calls you up; up beside him, the spyglass and the bean. True once that's done. */
	static boolean tower(ServerPlayer player) {
		if (TOWER_DONE.remove(player.getUUID())) {
			return true;
		}
		ServerLevel level = player.level();
		LivingEntity hermit = hermit(player);
		if (hermit == null) {
			// (no Hermit up there: the foot is enough)
			return true;
		}
		if (player.distanceTo(hermit) > HERMIT_NEAR) {
			if (CALLED.add(player.getUUID())) {
				// up here! (heard from the top: his words carry down)
				if (!ZFighterKingdoms.say(hermit, Component.translatable("beats.jaymospowers.sky.hermit.up"), 0xFFFFFF, 220.0)) {
					player.sendOverlayMessage(Component.translatable("words.jaymospowers.said", hermit.getDisplayName(),
						Component.translatable("beats.jaymospowers.sky.hermit.up")));
				}
				ZFighterScenes.glance(player, hermit);
			}
			return false;
		}
		if (SCOPED.containsKey(player.getUUID())) {
			return false;
		}
		SCOPED.put(player.getUUID(), level.getGameTime());
		if (hermit instanceof Mob mob) {
			mob.getLookControl().setLookAt(player);
		}
		hermit.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ZFighterTales.tell(player, hermit, Component.translatable("beats.jaymospowers.sky.hermit.scope"));
		BlockPos foot = ZFighterKingdoms.nearestMonolith(level, player.blockPosition());
		if (foot != null) {
			Vec3 way = Vec3.atCenterOf(foot).subtract(player.getEyePosition()).horizontal();
			Vec3 seen = player.getEyePosition().add(way.lengthSqr() < 1.0E-4 ? Vec3.ZERO : way.normalize().scale(Math.min(PILLAR_FAR, way.length())))
				.add(0.0, -40.0, 0.0);
			ZFighterSagaBeats.later(30, () -> ZFighterScenes.scope(player, seen.add(0.0, 10.0, 0.0), SCOPE_TICKS - 30));
			// the Giant shifts in its sleep: smoke rises off the hill, birds lift
			for (int i = 0; i < 6; i++) {
				ZFighterSagaBeats.later(50 + i * 8, () -> {
					level.sendParticles(player, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, true, seen.x, seen.y + 2.0, seen.z, 6, 2.5, 1.0, 2.5, 0.02);
					level.sendParticles(player, ParticleTypes.CLOUD, true, true, seen.x, seen.y + 8.0, seen.z, 4, 3.0, 2.0, 3.0, 0.05);
				});
			}
			ZFighterSagaBeats.later(60, () -> {
				ZFighterSagaBeats.hear(player, SoundEvents.RAVAGER_ROAR, SoundSource.AMBIENT, 0.3F, 0.4F);
				ZFighterSagaBeats.hear(player, SoundEvents.PARROT_FLY, SoundSource.AMBIENT, 0.6F, 0.8F);
			});
		}
		ZFighterSagaBeats.later(SCOPE_TICKS + 10, () -> {
			ZFighterTales.tell(player, hermit, Component.translatable("beats.jaymospowers.sky.hermit.bean"));
			ZFighterSagas.give(player, new ItemStack(ZFighterItems.HERMIT_BEAN));
			SCOPED.remove(player.getUUID());
			CALLED.remove(player.getUUID());
			TOWER_DONE.add(player.getUUID());
		});
		return false;
	}

	private static @Nullable LivingEntity hermit(ServerPlayer player) {
		LivingEntity best = null;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(HERMIT_FAR, 260.0, HERMIT_FAR),
			e -> e.isAlive() && e.entityTags().contains(ZFighterSites.HERMIT_TAG))) {
			if (best == null || e.distanceToSqr(player) < best.distanceToSqr(player)) {
				best = e;
			}
		}
		return best;
	}

	// ---- K5: the sleeper ----------------------------------------------------------------------------------------------

	/** A Giant near you that you haven't seen wake: its waking, seen. */
	static void waking(ServerPlayer player) {
		ServerLevel level = player.level();
		for (LivingEntity giant : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(WAKING_SEEN),
			e -> e.isAlive() && ZFighterSagas.giant(e))) {
			if (!WOKEN.computeIfAbsent(player.getUUID(), k -> new HashSet<>()).add(giant.getUUID())) {
				continue;
			}
			ZFighterScenes.arrive(player, giant, giant.getDisplayName(), ZFighterScenes.Entrance.STANDING);
			// the ground shakes, the stone cracks
			level.playSound(null, giant.getX(), giant.getY(), giant.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 2.0F, 0.4F);
			level.playSound(null, giant.getX(), giant.getY(), giant.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.2F, 0.5F);
			BlockPos foot = ZFighterKingdoms.nearestMonolith(level, giant.blockPosition());
			if (foot != null) {
				level.sendParticles(ParticleTypes.EXPLOSION, foot.getX() + 0.5, foot.getY() + 3.0, foot.getZ() + 0.5, 6, 2.0, 3.0, 2.0, 0.0);
			}
			ZFighterScenes.ring(level, giant.position());
			return;
		}
	}

	/** Its Giant fallen: the stone goes dark, a far pillar of light goes out, and a soft wind passes over. */
	static void fallen(ServerPlayer player, Entity giant) {
		ServerLevel level = player.level();
		Vec3 at = giant.position();
		BlockPos foot = ZFighterKingdoms.nearestMonolith(level, giant.blockPosition());
		if (foot != null) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, foot.getX() + 0.5, foot.getY() + 4.0, foot.getZ() + 0.5, 40, 1.5, 6.0, 1.5, 0.02);
		}
		Vec3 high = at.add(0.0, 60.0, 0.0);
		ZFighterSagaBeats.later(40, () -> ZFighterScenes.look(player, high, 70));
		for (int i = 0; i < 10; i++) {
			double grown = 1.0 - i / 10.0;
			ZFighterSagaBeats.later(40 + i * 6, () -> pillar(player, at, grown));
		}
		ZFighterSagaBeats.later(130, () -> {
			// the Keeper's thousand-year breath: a soft wind over you
			ZFighterSagaBeats.hear(player, SoundEvents.ELYTRA_FLYING, SoundSource.AMBIENT, 0.35F, 0.6F);
			Vec3 from = player.position().add(-12.0, 1.5, 0.0);
			for (int i = 0; i < 30; i++) {
				level.sendParticles(player, MagicFx.mote(0xFFFFFF, 0.5F), true, false, from.x, from.y + player.getRandom().nextDouble() * 2.0,
					from.z + (player.getRandom().nextDouble() - 0.5) * 10.0, 0, 1.0, 0.0, 0.0, 0.6);
			}
		});
	}

	// ---- the tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		// a copy: pillarTick drops the player's own pillars from PILLARS_SHOWN when they end, mid-walk
		for (UUID id : new ArrayList<>(PILLARS_SHOWN.keySet())) {
			Pillars p = PILLARS_SHOWN.get(id);
			if (p == null) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !p.keeper.isAlive()) {
				PILLARS_SHOWN.remove(id, p);
			} else {
				pillarTick(player, p);
			}
		}
		PILLARS_SHOWN.values().removeIf(p -> p.ticks > PILLAR_FIRST + PILLARS * PILLAR_GAP + 400);
		for (Iterator<Map.Entry<UUID, Walk>> it = DOORS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Walk> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Walk walk = e.getValue();
			if (player == null || !walk.keeper.isAlive()) {
				it.remove();
				continue;
			}
			if (walk.door == null) {
				ZFighterTales.tell(player, walk.keeper, Component.translatable("beats.jaymospowers.sky.door.leave"));
				it.remove();
				walk.then.run();
				continue;
			}
			Vec3 door = Vec3.atBottomCenterOf(walk.door);
			if (walk.keeper.position().distanceTo(door) > DOOR_NEAR) {
				if (walk.keeper instanceof Mob mob && server.getTickCount() % 10 == 0) {
					mob.getNavigation().moveTo(door.x, door.y, door.z, 0.6);
				}
			} else if (player.distanceTo(walk.keeper) <= WITH_HIM) {
				if (walk.keeper instanceof Mob mob) {
					mob.getNavigation().stop();
					mob.getLookControl().setLookAt(player);
				}
				ZFighterTales.tell(player, walk.keeper, Component.translatable("beats.jaymospowers.sky.door.leave"));
				it.remove();
				walk.then.run();
			}
		}
		for (Iterator<Map.Entry<UUID, Walk>> it = SHOWS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Walk> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Walk show = e.getValue();
			if (player == null || !show.keeper.isAlive()) {
				it.remove();
				continue;
			}
			if (player.level() == show.keeper.level() && player.distanceTo(show.keeper) <= SHOW_NEAR && ZFighterPower.live(player).superOn()) {
				ServerLevel level = player.level();
				for (BlockPos flag : show.flags) {
					level.sendParticles(ParticleTypes.CLOUD, flag.getX() + 0.5, flag.getY() + 0.8, flag.getZ() + 0.5, 3, 0.2, 0.4, 0.2, 0.08);
				}
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_HIT, SoundSource.BLOCKS, 1.0F, 0.6F);
				ZFighterTales.tell(player, show.keeper, keeper(player, "form.seen"));
				it.remove();
				show.then.run();
			}
		}
	}
}
