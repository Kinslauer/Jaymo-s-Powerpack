package com.jaymoskingdoms;

import com.jaymoskingdoms.deep.DeepBeast;
import com.jaymoskingdoms.deep.DeepSpecies;
import com.jaymoskingdoms.deep.Deeps;
import com.jaymoskingdoms.sailing.Fleet;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Wake the deep (Andy's pick, 2026-12-30): by the sea, one of the Deep Ones walks up out of the water and offers to send up what sleeps
 * under it. Say yes and a sea giant ({@link DeepBeast}) comes ashore, no danger to anybody that night, and takes his drakes out of the air.
 * When the night's over it's still there, and hungry: feed it four fish or a body and it goes home full; don't, and it feeds itself. Begun
 * and ended by Jaymo's Powers ({@code KingdomsThing}).
 */
public final class ShellDeep {
	// ---- tuning ----
	/** How far off the sea may be, how long the giant's kept fed (ticks), and how long one of them stays once answered. */
	private static final int SEA = 120, NIGHT = 13_000, GOES = 240;
	private static final String TAG = "jaymoskingdoms_shell_deep";

	private static ShellNightFolk.@Nullable Herald herald;
	private static @Nullable DeepBeast giant;
	private static int left;

	private ShellDeep() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && (herald == null || herald.mob != entity)) {
				// (its night's long over)
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			herald = null;
			giant = null;
		});
	}

	/** Called by Powers (reflection). */
	public static boolean begins(ServerLevel level, Vec3 at, int night) {
		if (giant != null && giant.isAlive() && !giant.isRemoved()
			|| !(level.getNearestPlayer(at.x, at.y, at.z, 96.0, e -> e instanceof Player p && !p.isSpectator() && p.isAlive()) instanceof ServerPlayer who)) {
			return false;
		}
		BlockPos sea = Fleet.openSea(level, who.blockPosition(), SEA, 60, level.getRandom());
		if (sea == null) {
			return false;
		}
		Vec3 toSea = Vec3.atCenterOf(sea).subtract(who.position()).multiply(1.0, 0.0, 1.0).normalize();
		Vec3 up = ShellNightFolk.ground(level, who.position().add(toSea.scale(18.0)), 0.0, 10.0);
		if (up == null) {
			up = ShellNightFolk.ground(level, who.position(), 10.0, 20.0);
		}
		Villager one = up == null ? null : McaCompat.spawnGuard(level, up);
		if (one == null) {
			return false;
		}
		dress(level, one);
		left = 0;
		DeepSpecies kind = night < 4 ? DeepSpecies.HORNCREST : night < 7 ? DeepSpecies.BEHEMOTH : DeepSpecies.MATRIARCH;
		herald = new ShellNightFolk.Herald(one, who, p -> Menus.ask(p, one, Component.translatable("talk.jaymoskingdoms.shell_deep.one"), line("ask"),
			List.of(line("ask.more"), line("ask.after")), List.of(
				Menus.Choice.of(line("wake"), by -> {
					giant = Deeps.call(level, by, kind, NIGHT);
					ShellNightFolk.say(level, one, by, giant == null ? "shell_deep.none" : "shell_deep.wake.answer", Speech.GOLD);
					if (giant != null) {
						level.playSound(null, one.getX(), one.getY(), one.getZ(), SoundEvents.CONDUIT_ACTIVATE, SoundSource.NEUTRAL, 3.0F, 0.5F);
					}
				}),
				Menus.Choice.of(line("sleep"), by -> ShellNightFolk.say(level, one, by, "shell_deep.sleep.answer", Speech.WHITE)))));
		return true;
	}

	private static Component line(String key) {
		return Component.translatable("talk.jaymoskingdoms.shell_deep." + key);
	}

	private static void dress(ServerLevel level, Villager one) {
		one.addTag(TAG);
		VillagerHeritage.born(one, Heritage.Kind.TIDEBORN, null);
		HeritageVariants.set(one, level.getRandom().nextBoolean() ? HeritageVariants.Variant.MORAY : HeritageVariants.Variant.MANTAWING);
		for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND)) {
			one.setItemSlot(slot, ItemStack.EMPTY);
		}
		one.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SEA_LANTERN));
		one.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		one.setPermanentlyInvulnerable(true);
		splash(level, one.position());
	}

	private static void splash(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 1.0, at.z, 60, 0.4, 0.8, 0.4, 0.1);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 1.0F, 0.7F);
	}

	/** Called by Powers (reflection), every tick of it. */
	public static boolean tick(ServerLevel level) {
		if (herald != null) {
			boolean on = herald.tick(level);
			if (!on || herald.asked && ++left > GOES && !Menus.askedBy(herald.who, herald.mob)) {
				goes(level);
			}
		}
		return herald != null || fighting();
	}

	private static void goes(ServerLevel level) {
		if (herald != null) {
			if (!herald.mob.isRemoved()) {
				splash(level, herald.mob.position());
				herald.mob.discard();
			}
			herald = null;
		}
	}

	/** Called by Powers (reflection): the giant's up, so there are drakes for it. */
	public static boolean fighting() {
		return giant != null && giant.isAlive() && !giant.isRemoved();
	}

	/** Called by Powers (reflection): the night's over. The giant isn't, till it's fed. */
	public static void ends(ServerLevel level) {
		goes(level);
		if (giant != null && !giant.isRemoved()) {
			giant.letGo();
		}
		giant = null;
	}
}
