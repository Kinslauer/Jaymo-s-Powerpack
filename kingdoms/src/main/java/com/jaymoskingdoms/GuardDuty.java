package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Guards on duty wear their gear, day or night (Andy, 2026-12-19: "if guards are on duty, they need to wear their gear, i often
 * see them on post but because it's night they are changed. it should only be that they disrobe at home, or off duty"; his
 * picks g1 to g5 on the jail and guards page).
 *
 * <p>MCA dresses and arms a guard only while its own day has him at work ({@code VillagerTasksMCA.isOnDuty}: the WORK
 * activity, a player followed, a foe). Our night duty never touched that, so the hall's and the gate's night watch, the
 * jailer and a guard walking a prisoner in all stood their posts in their shirts. Now ({@link #wears}, from
 * {@code McaEquipmentMixin}):
 * <ul>
 * <li><b>On duty</b> (g2): MCA's own working hours, or ours: a guard's watch by day ({@link Rulers#offDuty}), the night
 * watch in the hall or at the gate ({@link HallWatch#nightWatch}), an arrest, a hearing or an escort, a guard sent to
 * search the cells, a royal's escort, a retinue, an audience led, a foe. Full gear all the while, and weapons as by day
 * (g4: holstered when calm, drawn for trouble).</li>
 * <li><b>Off duty</b> (g1): he walks home as he is, in full gear, and changes there (within {@link #HOME_REACH} of his
 * bed); he dresses again at home before he sets out for duty. One with no home keeps it on till he lies down. His weapons
 * are put by at home ({@link Holsters}).</li>
 * <li><b>At home</b> (g3): the heavy pieces off; the padding, mail and hose stay on until he lies down for the night, and go
 * back on when he gets up ({@link #layers}).</li>
 * <li><b>The jailer</b> (g5) lives in the guard room: in gear while he's awake, asleep in its bed in his under-layers after
 * the evening meal ({@link Gaols}).</li>
 * </ul>
 */
public final class GuardDuty {
	/** "At home": this near his bed across, and this near up or down (blocks). */
	static final double HOME_REACH = 10.0, HOME_RISE = 5.0;
	/** The sleepers round each player are looked at this often (ticks), this far out (blocks). */
	static final int LAYERS_EVERY = 40;
	static final double LAYERS_RANGE = 64.0;

	/** On a guard asleep: the under-layers he took off to lie down, to go back on when he gets up. Saved. */
	static final AttachmentType<List<ItemStack>> LAID_BY = AttachmentRegistry.create(JaymosKingdoms.id("layers_laid_by"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC.listOf()));

	private GuardDuty() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GuardDuty::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			// (killed in his sleep: what he'd laid by is there with him)
			List<ItemStack> laid = entity.getAttached(LAID_BY);
			if (laid != null && entity.level() instanceof ServerLevel level) {
				entity.removeAttached(LAID_BY);
				for (ItemStack piece : laid) {
					if (!piece.isEmpty()) {
						entity.spawnAtLocation(level, piece);
					}
				}
			}
		});
	}

	/** A realm's guard or archer (an MCA villager working for a faction), the ruler aside. */
	private static @Nullable Worker guard(Villager v) {
		if (!(v instanceof Worker w) || w.role() != Folk.GUARD && w.role() != Folk.ARCHER || Rulers.is(v)) {
			return null;
		}
		return w;
	}

	/**
	 * From {@code McaEquipmentMixin}, in place of MCA's own "is he at work" ({@code mca}): whether {@code v} wears his gear
	 * now. Anyone not a guard or archer: MCA's answer.
	 */
	public static boolean wears(Villager v, boolean mca) {
		Worker w = guard(v);
		if (w == null || !(v.level() instanceof ServerLevel level)) {
			return mca;
		}
		if (v.isSleeping()) {
			// (g3, g5) lying down: the heavy pieces off
			return false;
		}
		if (mca || v.entityTags().contains(Gaols.TAG)) {
			// (g5) the jailer is on duty whenever he's awake
			return true;
		}
		if (onDuty(level, v, w)) {
			return true;
		}
		// (g1) off duty: only at home
		return !atHome(level, v);
	}

	/** (g2) Whether {@code v} is on duty now: his watch, the night watch, or a task of the law's in hand. */
	static boolean onDuty(ServerLevel level, PathfinderMob v, Worker w) {
		if (v.getTarget() != null || Arrests.busy(v) || Hearings.busy(v) || Gaols.searching(v) || Royals.escortOf(w) != null || Retinue.sent(v)
			|| Audiences.leading(v)) {
			return true;
		}
		long t = Royals.timeOfDay(level);
		if (HallWatch.nightWatch(v, w, t)) {
			return true;
		}
		if (w.role() == Folk.GUARD) {
			return !Rulers.offDuty(v, w, t);
		}
		// (an archer keeps the day's watch, and goes off at the guards' evening)
		return t >= Royals.DAWN && t < Rulers.GUARD_EVENING;
	}

	/** (g1) Whether {@code v} is home: by his bed. One with no home never is (he keeps his gear on till he lies down). */
	static boolean atHome(ServerLevel level, Villager v) {
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension()) {
			return false;
		}
		BlockPos at = home.pos();
		double dx = v.getX() - (at.getX() + 0.5), dz = v.getZ() - (at.getZ() + 0.5);
		return dx * dx + dz * dz <= HOME_REACH * HOME_REACH && Math.abs(v.getY() - at.getY()) <= HOME_RISE;
	}

	// ---- the under-layers at bedtime (g3) ----------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % LAYERS_EVERY != 0L) {
			return;
		}
		List<Villager> seen = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(LAYERS_RANGE),
				v -> v.isAlive() && !seen.contains(v) && guard(v) != null)) {
				seen.add(v);
			}
		}
		for (Villager v : seen) {
			layers(v);
		}
	}

	/** Lying down, the padding, mail and hose come off and are laid by; up again, they go back on. */
	static void layers(Villager v) {
		List<ItemStack> laid = v.getAttached(LAID_BY);
		if (v.isSleeping() && laid == null) {
			List<ItemStack> off = new ArrayList<>();
			boolean any = false;
			for (Harness.Slot slot : Harness.Slot.values()) {
				ItemStack piece = Harness.UNDER_LAYERS.contains(slot) ? Harness.get(v, slot) : ItemStack.EMPTY;
				off.add(piece.copy());
				if (!piece.isEmpty()) {
					any = true;
					Harness.set(v, slot, ItemStack.EMPTY);
				}
			}
			if (any) {
				v.setAttached(LAID_BY, off);
			}
		} else if (!v.isSleeping() && laid != null) {
			v.removeAttached(LAID_BY);
			for (Harness.Slot slot : Harness.Slot.values()) {
				ItemStack piece = slot.ordinal() < laid.size() ? laid.get(slot.ordinal()) : ItemStack.EMPTY;
				if (!piece.isEmpty() && Harness.get(v, slot).isEmpty()) {
					Harness.set(v, slot, piece);
				}
			}
		}
	}
}
