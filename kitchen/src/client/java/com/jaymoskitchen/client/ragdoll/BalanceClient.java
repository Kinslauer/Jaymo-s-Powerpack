package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.client.gore.blood.Heartbeat;
import com.jaymoskitchen.ragdoll.BalanceShoves;
import com.jaymoskitchen.ragdoll.LevelRagdollWorld;
import com.jaymoskitchen.ragdoll.RagdollNet;
import com.jaymoskitchen.ragdoll.RagdollWorld;
import com.jaymoskitchen.ragdoll.balance.BalanceBody;
import com.jaymoskitchen.ragdoll.balance.Build;
import com.jaymoskitchen.ragdoll.balance.Ground;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Iterator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.phys.Vec3;

/**
 * The bodies catching their balance on this client ({@link BalanceShoves}): one {@link BalanceBody} each, stepped once a
 * client tick along the way the game moves the body, and drawn by {@link BalanceDraw}. Nothing here moves the entity, its
 * box or its gameplay limbs, and nothing goes back to the server. Each viewer plants the feet under the path their own
 * game draws, so two viewers may see a step land a little differently.
 */
public final class BalanceClient {
	/** Most bodies at once, and with the lighter graphics; past that the farthest from the view goes back to its plain look. */
	private static final int MOST = 12, MOST_THIN = 4;
	/** How far from the view (blocks) a shove is worked out. */
	private static final double NEAR = 32.0;
	/** How much of the pose comes in, and goes out, a tick; and how fast it comes back after another pose had the body. */
	private static final float IN = 0.5F, OUT = 1.0F / 6.0F, BACK = 0.34F;
	/** How fast the arms go to, and from, a guard or a swing, a tick. */
	private static final float ARMS = 0.25F;
	/** It's over once it has stood steady this long (ticks), and at the latest this long after the reel was to end. */
	private static final int STEADY = 3, LATEST = 80;
	/** Fighting for its balance less than this is standing steady. */
	private static final float CALM = 0.05F;
	/** Moved further than this in a tick (blocks), it was put there. */
	private static final double PUT = 3.0;

	private static final Int2ObjectMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();

	private BalanceClient() {
	}

	/** One body keeping its balance. */
	static final class Track implements Ground {
		final BalanceBody body;
		final Build build;
		/** Goes on over a scene's pose: a film asked for it. */
		boolean overScene;
		private final LevelRagdollWorld world;
		private final RagdollWorld.Boxes boxes = new RagdollWorld.Boxes();
		private int tickCount, since, reel, calm;
		private double x, y, z;
		private float weight, weightO, gate = 1.0F, gateO = 1.0F, arms, armsO;
		private boolean hid, armsSeen, armsBusy;

		Track(LivingEntity entity, int seed) {
			// a player's model is drawn a little smaller than the game's other people, which are 32 pixels for 1.95 blocks
			double height = entity.getDimensions(Pose.STANDING).height(), width = entity.getDimensions(Pose.STANDING).width();
			this.build = Build.of(height, width).pixel(entity instanceof Player ? 0.9375 / 16.0 * entity.getScale() : height / 1.95 / 16.0);
			this.body = new BalanceBody(this.build, seed);
			this.body.place(entity.getX(), entity.getY(), entity.getZ(), entity.yBodyRot);
			// who falls is the server's say
			this.body.mayFall(false);
			this.world = new LevelRagdollWorld(entity.level(), entity);
			this.tickCount = entity.tickCount;
			at(entity);
		}

		private void at(LivingEntity entity) {
			this.x = entity.getX();
			this.y = entity.getY();
			this.z = entity.getZ();
		}

		@Override
		public void solids(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, Solids out) {
			this.boxes.clear();
			this.world.solids(minX, minY, minZ, maxX, maxY, maxZ, this.boxes);
			for (int b = 0; b < this.boxes.size(); b++) {
				out.add(this.boxes.get(b, 0), this.boxes.get(b, 1), this.boxes.get(b, 2), this.boxes.get(b, 3), this.boxes.get(b, 4),
					this.boxes.get(b, 5));
			}
		}

		private void shoved(LivingEntity entity, double vx, double vy, double vz, double height, float strength, int ticks) {
			boolean right = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
			double main = weigh(entity.getMainHandItem()), off = weigh(entity.getOffhandItem());
			this.body.load(right ? main : off, right ? off : main);
			this.body.shove(vx, vy, vz, height);
			if (ticks > 0) {
				this.body.stagger(vx, vz, strength, ticks);
			}
			this.reel = Math.max(this.reel - this.since, ticks);
			this.since = 0;
			this.calm = 0;
		}

		/** One tick along the way the game moved it. False once it's over. */
		private boolean tick(LivingEntity entity) {
			if (entity.tickCount == this.tickCount) {
				// the game is paused, or holds this body still
				return true;
			}
			this.tickCount = entity.tickCount;
			if (entity.distanceToSqr(this.x, this.y, this.z) > PUT * PUT) {
				return false;
			}
			at(entity);
			BalanceBody.State state = this.body.tickFollowed(this, this.x, this.y, this.z, entity.yBodyRot);
			this.since++;
			boolean steady = this.body.resting() || state == BalanceBody.State.STEADY && this.body.effort() < CALM;
			this.calm = steady && this.since > this.reel ? this.calm + 1 : 0;
			boolean over = this.calm >= STEADY || this.since > this.reel + LATEST || entity.isCrouching();
			this.weightO = this.weight;
			this.weight = Mth.clamp(this.weight + (over ? -OUT : IN), 0.0F, 1.0F);
			this.gateO = this.gate;
			this.gate = this.hid ? 0.0F : Math.min(1.0F, this.gate + BACK);
			this.hid = false;
			this.armsO = this.arms;
			this.arms = Mth.clamp(this.arms + (this.armsBusy ? ARMS : -ARMS), 0.0F, 1.0F);
			return !over || this.weight > 0.0F;
		}

		/** How much of the pose shows this frame (0 to 1). */
		float share(float partial) {
			return Mth.lerp(partial, this.weightO, this.weight) * Mth.lerp(partial, this.gateO, this.gate);
		}

		/** Another pose has the body this frame: this one is gone at once, and eases back in when that lets go. */
		void hide() {
			this.hid = true;
			this.gate = this.gateO = 0.0F;
		}

		/** How far the arms are left to whatever they're at (0 to 1): a guard, a swing ({@code busy} this frame). */
		float arms(boolean busy, float partial) {
			this.armsBusy = busy;
			if (!this.armsSeen) {
				this.armsSeen = true;
				this.arms = this.armsO = busy ? 1.0F : 0.0F;
			}
			return Mth.lerp(partial, this.armsO, this.arms);
		}
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(RagdollNet.Shoved.TYPE, (payload, ctx) -> {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.level != null && minecraft.level.getEntity(payload.entity()) instanceof LivingEntity entity) {
				shove(entity, payload.vx(), payload.vy(), payload.vz(), payload.height(), payload.strength(), payload.ticks(), payload.seed(), false);
			}
		});
		// (after the entities' own tick: where they stand now is where they're drawn at its end)
		ClientTickEvents.END_CLIENT_TICK.register(BalanceClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TRACKS.clear());
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> TRACKS.remove(entity.getId()));
	}

	/**
	 * {@code entity} is shoved here, for this viewer only ({@link BalanceShoves#shove} tells everyone): the arguments are
	 * that one's. {@code overScene}: a scene's own, drawn over its pose, which otherwise has the body to itself. False if it
	 * isn't a person on their feet, or there are nearer ones enough.
	 */
	public static boolean shove(LivingEntity entity, double vx, double vy, double vz, double height, float strength, int ticks, int seed,
		boolean overScene) {
		if (!BalanceShoves.onFeet(entity)) {
			return false;
		}
		Track track = TRACKS.get(entity.getId());
		if (track == null) {
			if (!overScene && !room(entity)) {
				return false;
			}
			track = new Track(entity, seed);
			TRACKS.put(entity.getId(), track);
		}
		track.overScene |= overScene;
		track.shoved(entity, vx, vy, vz, height, strength, ticks);
		return true;
	}

	/** Whether {@code entity} is catching its balance here now. */
	public static boolean on(Entity entity) {
		return !TRACKS.isEmpty() && TRACKS.containsKey(entity.getId());
	}

	static Track get(Entity entity) {
		return TRACKS.isEmpty() ? null : TRACKS.get(entity.getId());
	}

	/** Makes room for one more at {@code entity}, dropping the farthest if it's farther than this one. */
	private static boolean room(LivingEntity entity) {
		Entity camera = Minecraft.getInstance().getCameraEntity();
		if (camera == null) {
			return false;
		}
		Vec3 eye = camera.position();
		double here = entity.distanceToSqr(eye);
		if (here > NEAR * NEAR) {
			return false;
		}
		int most = Heartbeat.thin() ? MOST_THIN : MOST;
		while (TRACKS.size() >= most) {
			int farthest = 0;
			double far = here;
			for (Int2ObjectMap.Entry<Track> e : TRACKS.int2ObjectEntrySet()) {
				Track track = e.getValue();
				double d = eye.distanceToSqr(track.x, track.y, track.z);
				if (!track.overScene && d > far) {
					far = d;
					farthest = e.getIntKey();
				}
			}
			if (far <= here) {
				return false;
			}
			TRACKS.remove(farthest);
		}
		return true;
	}

	private static void tick(Minecraft minecraft) {
		if (TRACKS.isEmpty()) {
			return;
		}
		if (minecraft.level == null) {
			TRACKS.clear();
			return;
		}
		for (Iterator<Int2ObjectMap.Entry<Track>> all = TRACKS.int2ObjectEntrySet().iterator(); all.hasNext();) {
			Int2ObjectMap.Entry<Track> e = all.next();
			if (!(minecraft.level.getEntity(e.getIntKey()) instanceof LivingEntity entity) || !BalanceShoves.onFeet(entity)
				|| !e.getValue().tick(entity)) {
				all.remove();
			}
		}
	}

	/** About what a thing in the hand weighs (kilograms): a loaded arm swings lower and later. */
	private static double weigh(ItemStack stack) {
		if (stack.isEmpty()) {
			return 0.0;
		}
		if (stack.getItem() instanceof ShieldItem) {
			return 6.0;
		}
		return stack.is(Items.MACE) ? 8.0 : stack.is(ItemTags.AXES) ? 3.0 : stack.is(ItemTags.SWORDS) ? 1.5 : 0.5;
	}
}
