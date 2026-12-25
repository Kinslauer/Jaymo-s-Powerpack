package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.Vec3;

/**
 * The eagles other mods bring, living by our ways (Andy, 2026-12-23: "Put the behaviours on the two eagles we have"): Cube
 * Animals' golden eagle and Alex's Mobs' bald eagle, through {@code mixin/cubeanimals/GoldenEagleMixin} and
 * {@code mixin/alexsmobs/BaldEagleMixin}. Their own goals are taken out and ours put in; a bald eagle that's been raised gets
 * Alex's back, with his falconry.
 */
public final class EagleGuest implements EagleBody {
	/** What the mixins make of the other mod's eagle. */
	public interface Host {
		EagleGuest jaymoskingdoms$eagle();

		/** Shows {@code way} by its own mod's flags. */
		void jaymoskingdoms$show(Way way);

		/** Whether it goes by its own mod's ways just now. */
		boolean jaymoskingdoms$theirs();

		/** A player has just won it over. */
		void jaymoskingdoms$raised();
	}

	private final Mob mob;
	private final Host host;
	final EagleMind mind;
	private Way way = Way.STANDING;
	private boolean set, theirs;
	/** Their own goals, kept by for when they get them back. */
	private final List<WrappedGoal> goals = new ArrayList<>(), targets = new ArrayList<>();

	public EagleGuest(Mob mob) {
		this.mob = mob;
		this.host = (Host) mob;
		this.mind = new EagleMind(mob, this);
	}

	@Override
	public Way way() {
		return this.way;
	}

	@Override
	public void way(Way way) {
		this.way = way;
		this.host.jaymoskingdoms$show(way);
	}

	@Override
	public void fidget(Fidget what) {
		// (they have no moves for it: EagleDay turns their heads)
	}

	@Override
	public SoundEvent screech() {
		return PrimalEagles.SCREECH;
	}

	/** Whether it goes by our ways. */
	boolean ours() {
		return this.set && !this.theirs;
	}

	/** (Every server tick, from its own AI step.) */
	public void tick(ServerLevel level) {
		boolean theirs = this.host.jaymoskingdoms$theirs();
		if (!this.set || theirs != this.theirs) {
			this.change(theirs);
		}
		if (theirs) {
			return;
		}
		this.host.jaymoskingdoms$show(this.way);
		this.mind.think(level);
		for (Entity caught : this.mob.getPassengers()) {
			caught.resetFallDistance();
		}
	}

	private void change(boolean theirs) {
		GoalSelector goals = ((MobAccessor) this.mob).jaymoskingdoms$goals(), targets = ((MobAccessor) this.mob).jaymoskingdoms$targets();
		if (theirs) {
			if (this.set) {
				goals.removeAllGoals(g -> g instanceof EagleMind.Ours);
				targets.removeAllGoals(g -> g instanceof EagleMind.Ours);
				this.goals.forEach(g -> goals.addGoal(g.getPriority(), g.getGoal()));
				this.targets.forEach(g -> targets.addGoal(g.getPriority(), g.getGoal()));
				this.goals.clear();
				this.targets.clear();
				this.mind.letGo();
				this.mind.land();
			}
		} else {
			take(goals, this.goals);
			take(targets, this.targets);
			this.mind.goals(goals, targets);
		}
		this.set = true;
		this.theirs = theirs;
	}

	private static void take(GoalSelector from, List<WrappedGoal> into) {
		for (WrappedGoal g : List.copyOf(from.getAvailableGoals())) {
			if (!common(g.getGoal())) {
				into.add(g);
			}
		}
		from.removeAllGoals(g -> !common(g));
	}

	/** Goals of theirs that sit well with ours. */
	private static boolean common(Goal goal) {
		return goal instanceof TemptGoal || goal instanceof LookAtPlayerGoal || goal instanceof RandomLookAroundGoal;
	}

	/** On the wing by our ways, it moves just as it's steered. False when it isn't. */
	public boolean travel() {
		if (!this.ours() || !this.way.aloft() || !this.mob.isNoGravity()) {
			return false;
		}
		this.mob.move(MoverType.SELF, this.mob.getDeltaMovement());
		this.mob.setDeltaMovement(this.mob.getDeltaMovement().scale(WildEagle.DRAG));
		return true;
	}

	/** Where {@code caught} hangs in its talons. */
	public Vec3 hold(Entity caught) {
		return EagleMind.hold(this.mob, caught);
	}

	public void hurt() {
		if (this.ours()) {
			this.mind.hurt();
		}
	}

	/** Paths flown the way {@link EagleMind#steer} flies; Cube's own way when it isn't on the wing by ours. */
	public static final class Wings extends FlyingMoveControl<Mob> {
		private final EagleGuest guest;

		public Wings(Mob mob, EagleGuest guest) {
			super(mob, 45, false);
			this.guest = guest;
		}

		@Override
		public void tick() {
			if (!this.guest.ours() || !this.guest.way.aloft()) {
				super.tick();
			} else if (this.operation == Operation.MOVE_TO) {
				this.operation = Operation.WAIT;
				this.guest.mind.steer(new Vec3(this.wantedX, this.wantedY, this.wantedZ), EagleMind.PACE * this.speedModifier, 0.25);
			}
		}
	}
}
