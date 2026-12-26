package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.fishing.Species;
import com.jaymoskitchen.pw.fishing.Tackle;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A fish that belongs to a fed spot ({@link FedSpots}) keeps near it, and comes to whoever stands at the water with food it eats in
 * hand, waiting under them with its nose up.
 */
final class HomeGoal extends Goal {
	/** How far from its spot it strays before it turns back, and how far off it sees food in a hand (blocks). */
	static final double RANGE = 10.0, SEES = 8.0;
	private static final double SPEED = 1.1, GLIDE = 0.07, WAITS = 1.4;
	private static final float NOSE_UP = 24.0F;

	private final Mob fish;
	private @Nullable Player giver;

	HomeGoal(Mob fish) {
		this.fish = fish;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	private boolean ready() {
		return fish.isInWater() && FishMind.free(fish);
	}

	private @Nullable Player giver() {
		return fish.level().getNearestPlayer(fish.getX(), fish.getY(), fish.getZ(), SEES,
			e -> e instanceof Player p && !p.isSpectator() && (offers(p.getMainHandItem()) || offers(p.getOffhandItem())));
	}

	private boolean offers(ItemStack held) {
		Tackle.Cat cat = FishFood.cat(held);
		Species sp = cat == null ? null : FishMind.species(fish);
		return sp != null && FishFood.eats(sp, cat);
	}

	private boolean strayed() {
		FedSpots.Home home = fish.getAttached(FedSpots.HOME);
		return home != null && !home.pos().closerToCenterThan(fish.position(), RANGE);
	}

	@Override
	public boolean canUse() {
		if (fish.getRandom().nextInt(10) != 0 || !FedSpots.tame(fish) || !ready()) {
			return false;
		}
		giver = giver();
		return giver != null || strayed();
	}

	@Override
	public boolean canContinueToUse() {
		if (!ready()) {
			return false;
		}
		if (giver != null) {
			return giver.isAlive() && giver.distanceToSqr(fish) < SEES * SEES * 1.6 && (offers(giver.getMainHandItem()) || offers(giver.getOffhandItem()));
		}
		return strayed() && !fish.getNavigation().isDone();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		FedSpots.Home home = fish.getAttached(FedSpots.HOME);
		if (giver == null && home != null) {
			BlockPos to = home.pos();
			fish.getNavigation().moveTo(to.getX() + 0.5, to.getY() - 0.5, to.getZ() + 0.5, SPEED);
		}
	}

	@Override
	public void tick() {
		if (giver == null) {
			return;
		}
		// toward them as near as the water goes, up at the top
		double surface = Swim.surface(fish.level(), fish.position(), 6);
		double y = Double.isNaN(surface) ? fish.getY() : surface - fish.getBbHeight() - 0.1;
		Vec3 off = new Vec3(giver.getX() - fish.getX(), 0.0, giver.getZ() - fish.getZ());
		double away = off.horizontalDistance();
		Vec3 way = away < 1.0E-3 ? Vec3.ZERO : off.scale(1.0 / away);
		boolean wait = away < WAITS || !Swim.water(fish.level(), Swim.middle(fish).add(way.scale(0.4 + fish.getBbWidth() * 0.5)));
		Vec3 step = (wait ? Vec3.ZERO : way.scale(GLIDE)).add(0.0, Math.clamp((y - fish.getY()) * 0.2, -0.05, 0.05), 0.0);
		Swim.step(fish, step, 8.0F);
		if (away > 1.0E-3) {
			Swim.face(fish, Swim.yawOf(way), 8.0F);
		}
		FishMind.tilt(fish, wait ? -NOSE_UP : 0.0F);
	}

	@Override
	public void stop() {
		giver = null;
		FishMind.tilt(fish, 0.0F);
	}
}
