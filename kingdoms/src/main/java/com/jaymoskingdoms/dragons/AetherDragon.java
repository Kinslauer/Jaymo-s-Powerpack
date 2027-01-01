package com.jaymoskingdoms.dragons;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.SkyDragonRaids;
import com.jaymoskingdoms.Stacked;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Aether Dragon, the feathered sky dragon of the Aether: white plumes, blue-feathered wings, a gold crest and
 * whiskers. Andy sent the Aether Dragon mod (hp12138, its CurseForge listing dedicated to the public domain; credits in
 * {@code kingdoms/art/aether_dragon-CREDITS.md}): its model, skin and animations are drawn as they came (GeckoLib,
 * {@code kingdoms/art/aether_dragon.bbmodel}); everything it does is our own. It flies over the Aether's islands with
 * Aetherion and the wind dragons ({@link Dragons}, Andy: "it should fly around the Aether") and leaves players be until one
 * hurts it. Then, besides the swoop, the hover and the tail sweep every dragon has:
 * <ul>
 * <li><b>Gale breath:</b> its breath is a blast of wind ({@link #GALE_RANGE} blocks), hurting a little and hurling back
 * everything it catches; no block is touched.</li>
 * <li><b>Feather volley</b> ({@link #FEATHERS_MOVE}): it beats its wings and looses blade-feathers at up to
 * {@link #FEATHERS} foes in sight.</li>
 * <li><b>Thunder marks</b> ({@link #THUNDER_MOVE}): worn below {@link #THUNDER_BELOW} of its health, it marks the ground
 * under its foes with rings, and lightning strikes each a moment later; whoever is still on the ring is hurt and thrown.
 * No real lightning, so nothing burns.</li>
 * </ul>
 * On the ground its bite is a claw swipe.
 * <p>Andy (2026-12-24): "it should attack kingdoms up there and be dreaded by all npcs. they fight it with everything
 * they have. and it leaves when below 35%. none of them have been able to kill it yet". So a wild one now and then comes
 * down on a sky village, town or the sky castle near it ({@link #raid}) and goes for its people, one after another, while
 * they shoot and cast at it and the rest hide ({@link SkyDragonRaids}). It leaves (climbs away and is gone,
 * {@link #leave}) once below {@link #LEAVE_AT} of its health, or when the raid has gone on {@link #RAID_TICKS}. What the
 * people do to it stops at that share ({@link #hurtServer}), so none of them has ever killed it. A player can: whoever
 * brings it below a third before it gets away crashes it as any dragon is crashed, to be finished or tamed. Golden apples
 * are its favourite; the Divine-born, whose villages are in the Aether, win it over twice as fast; ridden, R is the gale.
 */
public class AetherDragon extends WindDragon implements GeoEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	// ---- body ----
	static final double HEALTH = 380.0, ARMOR = 10.0, TOUGHNESS = 4.0, SPEED = 0.25, BITE = 16.0;
	/** Wild: light and quick for its size, its wings all feathers. */
	static final double CRUISE = 0.75, SWOOP = 1.5;
	/** Its riders' seat (the model's saddle, about 2.9 blocks up and 1.7 ahead of its middle) and its mouth. */
	static final double SEAT_HEIGHT = 3.0, SEAT_FRONT = 1.7, SEAT_BACK = 0.8;
	static final double MOUTH_AHEAD_GROUND = 5.9, MOUTH_UP_GROUND = 2.0, MOUTH_AHEAD_AIR = 6.0, MOUTH_UP_AIR = 1.8;
	static final float FLAP_DRAIN = 1.2F, GLIDE_DRAIN = 0.15F;

	// ---- the gale ----
	/** How far it reaches (blocks), how wide it is there, its damage, how hard it hurls (blocks a tick) and how often it strikes (ticks). */
	static final double GALE_RANGE = 20.0, GALE_WIDTH = 3.0, GALE_THROW = 1.1;
	static final float GALE_DAMAGE = 4.0F;
	static final int GALE_EVERY = 5;
	static final int GALE_COLOR = 0xDDF4FF;

	// ---- the moves ----
	public static final int NONE = 0, FEATHERS_MOVE = 1, THUNDER_MOVE = 2;
	/** How long each move lasts (ticks): the volley and the thunder (their animations' lengths). */
	static final int[] ACTION_TICKS = {0, 50, 60};
	/** The volley: when in its move the feathers fly (tick), how often (ticks), how far it looks (blocks), how many foes, and each feather's damage. */
	static final int FEATHERS_AT = 24, FEATHERS_EVERY = 240, FEATHERS = 5;
	static final double FEATHERS_RANGE = 24.0;
	static final float FEATHER_DAMAGE = 8.0F;
	static final int FEATHER_COLOR = 0xFFE9A8;
	/** The thunder: below this share of its health; how often (ticks); when its marks strike (tick in the move); how many; their reach, damage and throw. */
	static final float THUNDER_BELOW = 0.6F;
	static final int THUNDER_EVERY = 460, THUNDER_AT = 40, MARKS = 6;
	static final double MARK_RADIUS = 2.6, MARK_THROW = 0.7, MARK_SPREAD = 10.0;
	static final float MARK_DAMAGE = 13.0F;
	static final int THUNDER_COLOR = 0xBFE6FF;
	/** How far its thunder's warning reaches (blocks). */
	static final double MESSAGE_RADIUS = 64.0;

	// ---- raids and leaving ----
	/** Below this share of its health a wild one breaks off and leaves; what anyone but a player does to it stops here. */
	public static final float LEAVE_AT = 0.35F;
	/** Within this much (health) of that share, a blow it shrugged off still sends it away. */
	static final float LEAVE_SLACK = 2.0F;
	/** Leaving: it is gone once no player is this near (blocks), or after this long (ticks) whoever is chasing it. */
	static final double LEAVE_GONE = 96.0;
	static final int LEAVE_MAX = 1200;
	/** Raids: how often it looks for a settlement (ticks), the odds it comes down on one it finds, how far it looks (blocks),
	 * how long it waits after it turns up before the first and between raids (ticks), and how long a raid lasts. */
	static final int RAID_LOOK = 200, RAID_FIRST = 400, RAID_GAP = 6000, RAID_TICKS = 2400;
	static final float RAID_ODDS = 0.5F;
	static final double RAID_REACH = 160.0;
	/** A raid with nobody left out of doors to go for ends this soon (ticks). */
	static final int RAID_EMPTY = 600;
	/** How often in a raid it picks its next victim and the people answer it (ticks). */
	static final int RAID_EVERY = 10;

	private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(AetherDragon.class, EntityDataSerializers.INT);

	private int move = NONE, moveStart, feathersIn = FEATHERS_EVERY / 2, thunderIn = THUNDER_EVERY / 3;
	private boolean leftClaw;
	private @Nullable LivingEntity moveTarget;
	/** Where its thunder will strike, set when it marks them. */
	private final List<Vec3> marks = new ArrayList<>();
	/** The settlement it is raiding (null when none), until when, how long it has found nobody to go for, and whether the alarm was cried. */
	private @Nullable Vec3 raidAt;
	private int raidUntil, raidEmpty, nextRaid = RAID_FIRST;
	private boolean alarmed;
	/** Whether it is leaving, and since when. */
	private boolean leaving;
	private int leftAt;

	public AetherDragon(EntityType<? extends AetherDragon> type, Level level) {
		super(type, level);
		this.xpReward = 110;
	}

	/** Drawn and animated by GeckoLib from the mod's own model and animations ({@link AetherDragonAnimations}). */
	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		AetherDragonAnimations.register(controllers);
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return dragonAttributes(HEALTH, ARMOR, TOUGHNESS, SPEED, BITE);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_ACTION, NONE);
	}

	@Override
	public boolean favourite(ItemStack stack) {
		return stack.is(Items.GOLDEN_APPLE);
	}

	@Override
	protected float bondFactor(Player player) {
		return Heritage.is(player, Heritage.Kind.DIVINE) ? BOND_FACTOR : 1.0F;
	}

	/** It leaves players be until one hurts it. */
	@Override
	protected boolean aggressive() {
		return false;
	}

	@Override
	protected boolean windDragon() {
		return false;
	}

	@Override
	protected BossEvent.BossBarColor barColor() {
		return BossEvent.BossBarColor.WHITE;
	}

	@Override
	protected double cruiseSpeed() {
		return CRUISE;
	}

	@Override
	protected double swoopSpeed() {
		return SWOOP;
	}

	@Override
	protected float flapDrain() {
		return FLAP_DRAIN;
	}

	@Override
	protected float glideDrain() {
		return GLIDE_DRAIN;
	}

	@Override
	protected float flapVolume() {
		return 2.3F;
	}

	@Override
	protected double breathRange() {
		return GALE_RANGE;
	}

	@Override
	protected double mouthAhead(boolean flying) {
		return flying ? MOUTH_AHEAD_AIR : MOUTH_AHEAD_GROUND;
	}

	@Override
	protected double mouthUp(boolean flying) {
		return flying ? MOUTH_UP_AIR : MOUTH_UP_GROUND;
	}

	@Override
	protected Vec3 seat(int index) {
		return new Vec3(0.0, SEAT_HEIGHT, index == 0 ? SEAT_FRONT : SEAT_BACK);
	}

	@Override
	public int action() {
		return this.entityData.get(DATA_ACTION);
	}

	@Override
	public int actionTicks(int action) {
		return action <= 0 || action >= ACTION_TICKS.length ? 0 : ACTION_TICKS[action];
	}

	private void begin(int move, @Nullable LivingEntity target) {
		this.move = move;
		this.moveStart = this.tickCount;
		this.moveTarget = target;
		this.entityData.set(DATA_ACTION, move);
		if (move == FEATHERS_MOVE) {
			this.triggerAnim("action", "feathers");
		} else if (move == THUNDER_MOVE) {
			this.triggerAnim("action", "thunder");
		}
	}

	/** Its bite: on the ground a claw swipe is shown (the claw animations are standing ones), aloft only the bite itself. */
	@Override
	protected void bitten(LivingEntity target) {
		if (this.move == NONE && this.onGround()) {
			this.leftClaw = !this.leftClaw;
			this.triggerAnim("action", this.leftClaw ? "claw_left" : "claw_right");
		}
	}

	@Override
	protected void swept() {
		this.triggerAnim("action", "tail_spin");
	}

	// ---- the gale ----

	/** A blast of wind from its mouth along {@code aim}, widening as it goes and stopped by the first block. */
	@Override
	protected void breathe(ServerLevel level, Vec3 mouth, Vec3 aim, boolean griefing) {
		if (this.tickCount % GALE_EVERY != 0) {
			return;
		}
		Vec3 far = mouth.add(aim.scale(GALE_RANGE));
		HitResult hit = level.clip(new ClipContext(mouth, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		Vec3 end = hit.getType() == HitResult.Type.MISS ? far : hit.getLocation();
		double length = end.distanceTo(mouth);
		Fx.wave(level, mouth, aim, length, (float) GALE_WIDTH, GALE_COLOR, GALE_EVERY * 2);
		if (com.jaymoskingdoms.Soundscape.due(this, "gale", GALE_EVERY * 3, GALE_EVERY * 5)) {
			com.jaymoskingdoms.Soundscape.play(level, mouth, SoundSource.HOSTILE,
				com.jaymoskingdoms.Soundscape.Layer.of(2.0F, 2.6F, 0.8F, 1.0F, SoundEvents.ELYTRA_FLYING),
				com.jaymoskingdoms.Soundscape.Layer.of(0.8F, 1.2F, 1.2F, 1.5F, SoundEvents.BREEZE_WIND_CHARGE_BURST.value()).chance(0.4F));
		}
		AABB box = new AABB(mouth, end).inflate(GALE_WIDTH);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> spareable(e) && !(e instanceof WindDragon))) {
			Vec3 c = e.getBoundingBox().getCenter();
			double along = c.subtract(mouth).dot(aim);
			if (along < 0.0 || along > length) {
				continue;
			}
			// the gale widens from its jaws to its full width at the far end
			double width = 0.8 + (GALE_WIDTH - 0.8) * along / GALE_RANGE;
			if (c.distanceTo(mouth.add(aim.scale(along))) < width + e.getBbWidth() * 0.5) {
				e.hurtServer(level, this.damageSources().mobAttack(this), GALE_DAMAGE);
				e.push(aim.x * GALE_THROW, Math.max(0.15, aim.y * GALE_THROW + 0.15), aim.z * GALE_THROW);
				e.syncVelocity = true;
			}
		}
	}

	// ---- the fight ----

	@Override
	protected void fight(ServerLevel level, LivingEntity target) {
		if (this.move == FEATHERS_MOVE || this.move == THUNDER_MOVE) {
			// it holds where it is, beating its wings, while the move plays
			this.getNavigation().stop();
			this.setDeltaMovement(this.getDeltaMovement().scale(0.6));
			this.getLookControl().setLookAt(target);
			return;
		}
		super.fight(level, target);
		double distance = this.distanceTo(target) - this.getBbWidth() * 0.5;
		if (--this.thunderIn <= 0 && this.move == NONE && this.getHealth() < this.getMaxHealth() * THUNDER_BELOW && distance < FEATHERS_RANGE) {
			this.thunderIn = THUNDER_EVERY + this.random.nextInt(200);
			thunder(level, target);
			return;
		}
		if (--this.feathersIn <= 0 && this.move == NONE && distance < FEATHERS_RANGE && this.hasLineOfSight(target)) {
			this.feathersIn = FEATHERS_EVERY + this.random.nextInt(120);
			begin(FEATHERS_MOVE, target);
			level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.HOSTILE, 4.0F, 1.2F);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (!this.isTamed()) {
			wildTick(level);
		}
		if (this.move == NONE) {
			return;
		}
		int age = this.tickCount - this.moveStart;
		if (this.move == FEATHERS_MOVE && age == FEATHERS_AT) {
			volley(level);
		}
		if (this.move == THUNDER_MOVE) {
			if (age < THUNDER_AT && age % 4 == 0) {
				for (Vec3 at : this.marks) {
					ring(level, at, age);
				}
			}
			if (age == THUNDER_AT) {
				for (Vec3 at : this.marks) {
					strike(level, at);
				}
				this.marks.clear();
			}
		}
		if (age >= ACTION_TICKS[this.move]) {
			this.move = NONE;
			this.moveTarget = null;
			this.marks.clear();
			this.entityData.set(DATA_ACTION, NONE);
		}
	}

	// ---- raids and leaving ----

	/** A wild one's raids and its leaving, every tick. */
	private void wildTick(ServerLevel level) {
		if (this.leaving) {
			if (grounded()) {
				// (a player brought it down before it got away: it's theirs to finish or tame now)
				this.leaving = false;
				return;
			}
			this.wild = Wild.FLEE;
			this.wildTicks = 0;
			if (this.tickCount - this.leftAt > LEAVE_MAX || level.getNearestPlayer(this, LEAVE_GONE) == null) {
				this.discard();
			}
			return;
		}
		if (grounded()) {
			return;
		}
		if (this.getHealth() < this.getMaxHealth() * LEAVE_AT + LEAVE_SLACK) {
			leave(level, true);
			return;
		}
		if (this.raidAt != null) {
			raidTick(level);
		} else if (this.tickCount >= this.nextRaid && this.tickCount % RAID_LOOK == 0 && !fighting() && !this.isVehicle()
			&& Stacked.in(this, Dragons.AETHER) && this.random.nextFloat() < RAID_ODDS) {
			raid(level);
		}
	}

	/** It comes down on the nearest settlement of the Aether's people, if there is one near. */
	private void raid(ServerLevel level) {
		Vec3 at = SkyDragonRaids.settlement(level, this, RAID_REACH);
		if (at == null) {
			return;
		}
		this.raidAt = at;
		this.raidUntil = this.tickCount + RAID_TICKS;
		this.raidEmpty = 0;
		this.alarmed = false;
		this.home = at;
		level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 6.0F, 1.1F);
		flare();
	}

	private void raidTick(ServerLevel level) {
		Vec3 at = this.raidAt;
		if (at == null) {
			return;
		}
		if (this.tickCount > this.raidUntil || this.raidEmpty > RAID_EMPTY) {
			// it has had its fill (or everyone is in): it leaves
			this.raidAt = null;
			leave(level, false);
			return;
		}
		if (this.tickCount % RAID_EVERY != 0) {
			return;
		}
		this.home = at;
		boolean over = this.position().subtract(at).horizontalDistance() < SkyDragonRaids.REACH + 16.0;
		LivingEntity target = this.getTarget();
		if (target == null || !target.isAlive() || com.jaymoskingdoms.Downed.isDowned(target)) {
			LivingEntity prey = SkyDragonRaids.prey(level, this, at);
			this.setTarget(prey);
			this.raidEmpty = prey == null ? this.raidEmpty + RAID_EVERY : 0;
		}
		if (over) {
			if (!this.alarmed) {
				this.alarmed = true;
				SkyDragonRaids.alarm(level, this, at);
			}
			SkyDragonRaids.answer(level, this, at);
		}
	}

	/**
	 * It breaks off and leaves: up and away from whoever is near, gone once it is well away ({@code beaten}: it was worn
	 * down, else the raid was over).
	 */
	private void leave(ServerLevel level, boolean beaten) {
		if (this.leaving || this.isTamed()) {
			return;
		}
		this.leaving = true;
		this.leftAt = this.tickCount;
		this.raidAt = null;
		this.marks.clear();
		this.move = NONE;
		this.entityData.set(DATA_ACTION, NONE);
		this.setTarget(null);
		takeOff();
		this.wild = Wild.FLEE;
		this.wildTicks = 0;
		level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 6.0F, beaten ? 0.8F : 1.2F);
		flare();
		String key = beaten ? "message.jaymoskingdoms.aether_dragon.leaves" : "message.jaymoskingdoms.aether_dragon.sated";
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) < MESSAGE_RADIUS * MESSAGE_RADIUS) {
				player.sendOverlayMessage(Component.translatable(key).withStyle(ChatFormatting.AQUA));
			}
		}
	}

	/**
	 * What anyone but a player (or a player's dragon) does to a wild one stops at {@link #LEAVE_AT} of its health: no one
	 * in the Aether has ever killed it. Below that share it leaves.
	 */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (!this.isTamed() && credited(level, source) == null && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			float floor = this.getMaxHealth() * LEAVE_AT;
			if (this.getHealth() - damage < floor) {
				damage = this.getHealth() - floor;
				if (damage <= 0.0F) {
					leave(level, true);
					return false;
				}
			}
		}
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && this.isAlive() && !this.isTamed() && !grounded() && this.getHealth() < this.getMaxHealth() * LEAVE_AT + LEAVE_SLACK) {
			leave(level, true);
		}
		return hurt;
	}

	/** Its chest, where the feathers are loosed from. */
	private Vec3 chest() {
		return this.position().add(0.0, this.getBbHeight() * 0.6, 0.0);
	}

	/** The volley: a blade-feather at each of up to {@link #FEATHERS} foes it can see, its target first. */
	private void volley(ServerLevel level) {
		Vec3 from = chest();
		List<LivingEntity> foes = new ArrayList<>();
		if (this.moveTarget != null && this.moveTarget.isAlive()) {
			foes.add(this.moveTarget);
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(FEATHERS_RANGE),
			e -> spareable(e) && !(e instanceof WindDragon) && (e instanceof Player || e == this.getTarget() || this.raidAt != null && SkyDragonRaids.folk(e)))) {
			if (foes.size() >= FEATHERS) {
				break;
			}
			if (!foes.contains(e)) {
				foes.add(e);
			}
		}
		level.playSound(null, this.blockPosition(), SoundEvents.TRIDENT_THROW.value(), SoundSource.HOSTILE, 3.0F, 1.4F);
		for (LivingEntity e : foes) {
			if (!this.hasLineOfSight(e)) {
				continue;
			}
			Vec3 to = e.getBoundingBox().getCenter();
			Fx.stroke(level, from, to, 0.35F, FEATHER_COLOR);
			if (e.hurtServer(level, this.damageSources().mobAttack(this), FEATHER_DAMAGE)) {
				level.playSound(null, e.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 1.5F, 1.3F);
			}
		}
	}

	/** Starts the thunder: a mark on the ground under each foe near (its target first), the rest scattered round them. */
	private void thunder(ServerLevel level, LivingEntity target) {
		begin(THUNDER_MOVE, target);
		this.marks.clear();
		this.marks.add(ground(level, target.position()));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(FEATHERS_RANGE),
			e -> e != target && spareable(e) && e instanceof Player)) {
			if (this.marks.size() >= MARKS / 2) {
				break;
			}
			this.marks.add(ground(level, e.position()));
		}
		while (this.marks.size() < MARKS) {
			double angle = this.random.nextDouble() * Math.PI * 2.0;
			double dist = 3.0 + this.random.nextDouble() * MARK_SPREAD;
			this.marks.add(ground(level, target.position().add(Math.cos(angle) * dist, 0.0, Math.sin(angle) * dist)));
		}
		level.playSound(null, this.blockPosition(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 6.0F, 1.4F);
		flare();
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(this) < MESSAGE_RADIUS * MESSAGE_RADIUS) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.aether_dragon.thunder").withStyle(ChatFormatting.AQUA));
			}
		}
	}

	/** Where a mark lies on the ground under (or about) {@code at}. */
	private static Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at.x, at.y + 2.0, at.z);
		for (int i = 0; i < 24; i++, pos = pos.below()) {
			if (level.getBlockState(pos).isSolid()) {
				return new Vec3(at.x, pos.getY() + 1.0, at.z);
			}
		}
		return at;
	}

	/** A mark's warning: a ring on the ground, brighter as the strike nears. */
	private static void ring(ServerLevel level, Vec3 at, int age) {
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) MARK_RADIUS, THUNDER_COLOR);
		if (age > THUNDER_AT / 2) {
			level.sendParticles(Fx.GLOW, at.x, at.y + 0.2, at.z, 4, MARK_RADIUS * 0.5, 0.1, MARK_RADIUS * 0.5, 0.0);
		}
	}

	/** A mark struck: a bolt from the sky onto it, and everyone on it hurt and thrown. */
	private void strike(ServerLevel level, Vec3 at) {
		Fx.bolt(level, at.add(0.0, 18.0, 0.0), at, 0.5F, THUNDER_COLOR, 8);
		Fx.blast(level, at.add(0.0, 0.3, 0.0), (float) MARK_RADIUS, THUNDER_COLOR);
		level.playSound(null, BlockPos.containing(at), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 3.0F, 1.2F);
		level.playSound(null, BlockPos.containing(at), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 2.0F, 1.0F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(MARK_RADIUS, 2.5, MARK_RADIUS),
			e -> spareable(e) && !(e instanceof WindDragon))) {
			if (e.hurtServer(level, this.damageSources().indirectMagic(this, this), MARK_DAMAGE)) {
				Vec3 away = e.position().subtract(at).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
				e.push(away.x * MARK_THROW, 0.45, away.z * MARK_THROW);
				e.syncVelocity = true;
			}
		}
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return super.removeWhenFarAway(distance) && !fighting();
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 1.25F;
	}

	@Override
	protected float beatSeconds() {
		return 1.9F;
	}
}
