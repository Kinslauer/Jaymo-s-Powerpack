package com.jaymospowers.client.fishing;

import com.jaymospowers.fishing.life.FishCues;
import com.jaymospowers.fishing.life.FishMind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A big school under the water shows from above as a dark patch moving on it (Andy's pick, 2026-12-26). Each client works it out
 * for itself from the fish it can see: every {@link #LOOK_EVERY} ticks fish swimming close together are counted as one school
 * ({@link School}), and one of {@link #SCHOOL} or more gets a few soft dark shapes lying on the water over it, wavering as they
 * follow it, fainter the deeper it swims. Nothing is drawn with your eyes under the water.
 */
final class SchoolShade {
	/** How often the fish are looked over (ticks), how far off (blocks), and how near each other one school's fish are. */
	private static final int LOOK_EVERY = 10;
	private static final double SEEN = 64.0, TOGETHER = 4.5;
	/** The fewest fish that show as a patch, and the fewest it's kept for. */
	private static final int SCHOOL = 5, KEPT = 3;
	/** How deep a school still shows (blocks), and how dark the patch is just under the top. */
	private static final int DEEP = 9;
	private static final float DARK = 0.34F;
	/** Shapes to a patch, and the least and most a patch is across (blocks, half of it). */
	private static final int SHAPES = 3;
	private static final float LEAST = 1.0F, MOST = 4.0F;

	private static final List<School> SCHOOLS = new ArrayList<>();
	private static @Nullable SpriteSet sprites;
	private static @Nullable ClientLevel in;
	/** The most patches at once. */
	private static IntSupplier most = () -> 12;

	private SchoolShade() {
	}

	static void register(IntSupplier most) {
		SchoolShade.most = most;
		ParticleProviderRegistry.getInstance().register(FishCues.SHADE, set -> {
			sprites = set;
			// (made only from here, never by type)
			return (options, level, x, y, z, xd, yd, zd, random) -> null;
		});
		ClientTickEvents.END_CLIENT_TICK.register(SchoolShade::tick);
	}

	/** Fish swimming together: where they are, how far they spread, the water's top over them, and how dark they show. */
	private static final class School {
		List<Entity> fish;
		Vec3 centre = Vec3.ZERO;
		float spread;
		double top;
		float dark;
		boolean gone;

		School(List<Entity> fish) {
			this.fish = fish;
		}

		/** Where the school is now; it's gone once too few are left. */
		void follow(ClientLevel level) {
			fish.removeIf(f -> f.isRemoved() || !f.isInWater());
			if (fish.size() < KEPT) {
				gone = true;
				return;
			}
			Vec3 sum = Vec3.ZERO;
			for (Entity f : fish) {
				sum = sum.add(f.position());
			}
			centre = sum.scale(1.0 / fish.size());
			double far = 0.0;
			for (Entity f : fish) {
				far += f.position().subtract(centre).horizontalDistance();
			}
			spread = Mth.clamp((float) (far / fish.size()) * 1.5F, LEAST, MOST);
			BlockPos.MutableBlockPos at = BlockPos.containing(centre).mutable();
			float shown = 0.0F;
			for (int up = 0; up <= DEEP; up++, at.move(0, 1, 0)) {
				if (!level.getFluidState(at).is(FluidTags.WATER)) {
					break;
				}
				if (!level.getFluidState(at.above()).is(FluidTags.WATER)) {
					if (level.getBlockState(at.above()).isAir()) {
						top = at.getY() + level.getFluidState(at).getHeight(level, at);
						shown = DARK * (1.0F - up / (float) (DEEP + 1)) * Math.min(1.0F, fish.size() / 9.0F + 0.35F);
					}
					break;
				}
			}
			dark = shown;
		}
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level != in) {
			SCHOOLS.clear();
			in = level;
		}
		if (level == null || sprites == null || minecraft.player == null || minecraft.isPaused()) {
			return;
		}
		if (minecraft.player.tickCount % LOOK_EVERY == 0) {
			look(minecraft, level);
		}
		for (School school : SCHOOLS) {
			school.follow(level);
		}
		SCHOOLS.removeIf(s -> s.gone);
	}

	/** Counts the fish in view into schools: each known one first takes the fish near it, then new ones are made. */
	private static void look(Minecraft minecraft, ClientLevel level) {
		Vec3 eye = minecraft.player.getEyePosition();
		List<Entity> loose = new ArrayList<>();
		for (Entity e : level.entitiesForRendering()) {
			if (FishMind.lives(e) && !(e instanceof com.jaymospowers.fishing.CloudFish) && e.isInWater() && e.distanceToSqr(eye) < SEEN * SEEN) {
				loose.add(e);
			}
		}
		for (School school : SCHOOLS) {
			if (school.centre != Vec3.ZERO) {
				List<Entity> now = near(loose, school.centre, school.fish.isEmpty() ? null : school.fish.getFirst());
				loose.removeAll(new HashSet<>(now));
				school.fish = now;
			}
		}
		Set<Entity> taken = new HashSet<>();
		for (Entity first : loose) {
			if (SCHOOLS.size() >= most.getAsInt()) {
				return;
			}
			if (taken.contains(first)) {
				continue;
			}
			List<Entity> together = near(loose, first.position(), first);
			together.removeAll(taken);
			if (together.size() < SCHOOL) {
				continue;
			}
			taken.addAll(together);
			School school = new School(together);
			school.follow(level);
			SCHOOLS.add(school);
			for (int i = 0; i < SHAPES; i++) {
				minecraft.particleEngine.add(new Shape(level, school, i, sprites));
			}
		}
	}

	private static List<Entity> near(List<Entity> fish, Vec3 at, @Nullable Entity kind) {
		List<Entity> out = new ArrayList<>();
		for (Entity e : fish) {
			if ((kind == null || e.getType() == kind.getType()) && e.position().distanceToSqr(at) < TOGETHER * TOGETHER) {
				out.add(e);
			}
		}
		return out;
	}

	/** One soft dark shape of a school's patch, lying on the water and wandering round its middle. */
	private static final class Shape extends SingleQuadParticle {
		private static final int FADE = 20;
		private final School school;
		private final float turn, pace;
		private int fading;

		Shape(ClientLevel level, School school, int index, SpriteSet sprites) {
			super(level, school.centre.x, school.top, school.centre.z, sprites.get(level.getRandom()));
			this.school = school;
			this.turn = index * Mth.TWO_PI / SHAPES;
			this.pace = 0.02F + this.random.nextFloat() * 0.02F;
			this.lifetime = Integer.MAX_VALUE;
			this.gravity = 0.0F;
			this.hasPhysics = false;
			this.setColor(0.03F, 0.08F, 0.11F);
			this.alpha = 0.0F;
			this.quadSize = school.spread;
			this.roll = this.random.nextFloat() * Mth.TWO_PI;
			this.oRoll = this.roll;
			place();
			this.xo = this.x;
			this.yo = this.y;
			this.zo = this.z;
		}

		private void place() {
			float a = turn + this.age * pace;
			double out = school.spread * 0.4;
			this.setPos(school.centre.x + Mth.cos(a) * out, school.top + 0.015 + 0.004 * turn, school.centre.z + Mth.sin(a * 1.3F) * out);
		}

		@Override
		public void tick() {
			this.xo = this.x;
			this.yo = this.y;
			this.zo = this.z;
			this.oRoll = this.roll;
			this.age++;
			boolean over = school.gone || school.dark <= 0.0F;
			if (school.gone && ++fading > FADE) {
				this.remove();
				return;
			}
			boolean under = Minecraft.getInstance().gameRenderer.mainCamera().position().y < school.top;
			float wanted = over || under ? 0.0F : school.dark;
			this.alpha += (wanted - this.alpha) * 0.12F;
			this.quadSize += (school.spread * (0.75F + 0.12F * Mth.sin(this.age * 0.07F + turn)) - this.quadSize) * 0.1F;
			this.roll += 0.004F;
			if (!school.gone) {
				double x = this.x, y = this.y, z = this.z;
				place();
				if (this.age > 1) {
					// eased after the school, so a fish joining or leaving never makes it jump
					this.setPos(Mth.lerp(0.15, x, this.x), Math.abs(this.y - y) > 1.0 ? this.y : Mth.lerp(0.3, y, this.y), Mth.lerp(0.15, z, this.z));
				}
			}
		}

		@Override
		public SingleQuadParticle.FacingCameraMode getFacingCameraMode() {
			return (rotation, camera, partial) -> rotation.rotationX(-Mth.HALF_PI);
		}

		@Override
		protected SingleQuadParticle.Layer getLayer() {
			return SingleQuadParticle.Layer.TRANSLUCENT;
		}
	}
}
