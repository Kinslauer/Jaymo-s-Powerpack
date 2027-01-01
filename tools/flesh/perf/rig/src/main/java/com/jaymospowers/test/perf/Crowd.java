package com.jaymospowers.test.perf;

import com.jaymoskitchen.pw.combat.PerfKitchen;
import com.jaymospowers.fight.PerfPowers;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only: the big fight. Sixty armed mobs in pairs that strike and guard as they do in play, twenty beasts among them, in a
 * walled yard; and, if asked, {@link #SHOVES} shoves landed a tick by the game's own shoving code, at people and beasts in turn.
 */
public final class Crowd {
	public static final boolean POWERS = FabricLoader.getInstance().isModLoaded("jaymospowers");
	static final int PEOPLE = 60, BEASTS = 20, SHOVES = 4, HALF = 13;
	private static final List<EntityType<? extends Mob>> KINDS = List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.VINDICATOR, EntityTypes.WITHER_SKELETON,
		EntityTypes.HUSK, EntityTypes.PIGLIN_BRUTE);
	private static final List<EntityType<? extends Mob>> WILD = List.of(EntityTypes.WOLF, EntityTypes.COW, EntityTypes.HORSE, EntityTypes.PIG, EntityTypes.SHEEP,
		EntityTypes.POLAR_BEAR, EntityTypes.HOGLIN, EntityTypes.RAVAGER, EntityTypes.GOAT, EntityTypes.FOX);

	private final ServerLevel level;
	private final Vec3 middle;
	private final Mob[] bodies = new Mob[PEOPLE + BEASTS];
	private int turn;
	/** What came of it: shoves asked for, ticks anyone spent on the ground, strokes under way, and bodies that had to be replaced. */
	public long shoves, down, striking, replaced, ticks, moved;
	private final Vec3[] last = new Vec3[PEOPLE + BEASTS];

	public Crowd(final ServerLevel level, final BlockPos floor) {
		this.level = level;
		this.middle = new Vec3(floor.getX() + 0.5, floor.getY() + 1, floor.getZ() + 0.5);
		for (int i = 0; i < this.bodies.length; i++) {
			this.spawn(i);
		}
	}

	/** The yard: a stone floor, a glass wall three high, open above. */
	public static void yard(final ServerLevel level, final BlockPos floor) {
		for (BlockPos p : BlockPos.betweenClosed(floor.offset(-HALF - 1, 0, -HALF - 1), floor.offset(HALF + 1, 8, HALF + 1))) {
			final int y = p.getY() - floor.getY();
			final boolean edge = Math.abs(p.getX() - floor.getX()) > HALF || Math.abs(p.getZ() - floor.getZ()) > HALF;
			level.setBlock(p, y == 0 ? Blocks.STONE.defaultBlockState() : edge && y < 4 ? Blocks.GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
		}
	}

	private Vec3 place(final int i) {
		if (i < PEOPLE) {
			final int pair = i / 2;
			return this.middle.add((pair % 6 - 2.5) * 4.0, 0.0, (pair / 6 - 2) * 5.0 + (i % 2) * 1.7);
		}
		final int j = i - PEOPLE;
		return this.middle.add((j % 5 - 2) * 4.0, 0.0, (j / 5 - 1.5) * 5.0 + 3.3 - 2.5);
	}

	private void spawn(final int i) {
		final EntityType<? extends Mob> type = i < PEOPLE ? KINDS.get(i % KINDS.size()) : WILD.get((i - PEOPLE) % WILD.size());
		final Mob body = type.create(this.level, EntitySpawnReason.MOB_SUMMONED);
		final Vec3 at = this.place(i);
		body.setBaby(false);
		body.snapTo(at.x, at.y, at.z, i % 2 == 0 ? 0.0F : 180.0F, 0.0F);
		body.setPersistenceRequired();
		body.getRandom().setSeed(4619L * 31 + i);
		if (body instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin piglin) {
			piglin.setImmuneToZombification(true);
		}
		if (body instanceof net.minecraft.world.entity.monster.hoglin.Hoglin hoglin) {
			hoglin.setImmuneToZombification(true);
		}
		if (i < PEOPLE) {
			body.setLeftHanded(false);
			body.setItemInHand(InteractionHand.MAIN_HAND, POWERS ? PerfPowers.weapon(i) : new ItemStack(i % 3 == 0 ? Items.IRON_AXE : Items.IRON_SWORD));
		}
		body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024.0);
		body.setHealth(body.getMaxHealth());
		this.level.addFreshEntity(body);
		this.bodies[i] = body;
		this.last[i] = at;
	}

	/** Before the world's tick, and no part of what's measured: whoever died or got out is put back, and everyone knows their foe. */
	public void ready() {
		for (int i = 0; i < this.bodies.length; i++) {
			final Mob body = this.bodies[i];
			if (!body.isAlive() || body.isRemoved() || Math.abs(body.getX() - this.middle.x) > HALF + 1 || Math.abs(body.getZ() - this.middle.z) > HALF + 1) {
				body.discard();
				this.spawn(i);
				this.replaced++;
			}
			this.bodies[i].setHealth(this.bodies[i].getMaxHealth());
		}
		for (int i = 0; i < PEOPLE; i++) {
			this.bodies[i].setTarget(this.bodies[i ^ 1]);
		}
	}

	/** The shoves, by the game's own code. Measured. */
	public void shove() {
		for (int n = 0; n < SHOVES; n++) {
			final int at = this.turn++;
			final Mob owner = this.bodies[at * 7 % PEOPLE];
			// (every fourth at a beast, which is stood before whoever shoves it)
			final Mob foe = n == 3 ? this.bodies[PEOPLE + at / 4 % BEASTS] : this.bodies[at * 7 % PEOPLE ^ 1];
			if (n == 3 || foe.distanceToSqr(owner) > 4.0) {
				final Vec3 before = owner.position().add(Vec3.directionFromRotation(0.0F, owner.getYRot()).scale(0.9 + foe.getBbWidth() * 0.5));
				foe.snapTo(before.x, owner.getY(), before.z, foe.getYRot(), 0.0F);
			}
			final Vec3 to = foe.position().subtract(owner.position());
			final float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			owner.setYRot(yaw);
			owner.setYBodyRot(yaw);
			owner.setYHeadRot(yaw);
			if (POWERS) {
				PerfPowers.guardBash(owner);
			} else {
				PerfKitchen.shove(owner, at);
			}
			this.shoves++;
		}
	}

	/** After the world's tick, and not measured. */
	public void count() {
		this.ticks++;
		for (int i = 0; i < this.bodies.length; i++) {
			final Mob body = this.bodies[i];
			this.down += isDown(body) ? 1 : 0;
			this.striking += POWERS && PerfPowers.striking(body) ? 1 : 0;
			this.moved += body.position().distanceToSqr(this.last[i]) > 1.0E-4 ? 1 : 0;
			this.last[i] = body.position();
		}
	}

	static boolean isDown(final LivingEntity body) {
		return POWERS ? PerfPowers.isDown(body) : PerfKitchen.isDown(body);
	}

	/** One line of what the fight was, so two versions' can be seen to be alike. */
	public String told() {
		return String.format(java.util.Locale.ROOT, "shoves=%d down_share=%.4f striking_share=%.4f moving_share=%.4f replaced=%d ticks=%d", this.shoves,
			this.down / (double) (this.ticks * this.bodies.length), this.striking / (double) (this.ticks * PEOPLE), this.moved / (double) (this.ticks * this.bodies.length),
			this.replaced, this.ticks);
	}

	public void clear() {
		for (Mob body : this.bodies) {
			body.discard();
		}
	}
}
