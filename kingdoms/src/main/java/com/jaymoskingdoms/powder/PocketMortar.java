package com.jaymoskingdoms.powder;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.FieldMortar;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Mercenaries &amp; Artificers' 'Pestle' mortar (its model and its set-down, idle and shot animations, CC0) as a pocket
 * mortar ({@link Explosives}). Set down, it shells the spot its setter was looking at ({@link #mark}): one field-mortar
 * shell a second ({@link FieldMortar#pocketShot}), each taken from its setter's pack, for {@link #LIFE} ticks; then, or
 * when the shells run out or its setter sneaks and uses it, it folds back into their pack.
 */
public class PocketMortar extends Entity implements GeoEntity {
	/** How long it fires (ticks), how often (ticks), and how long it takes to set itself up first. */
	public static final int LIFE = 16 * 20, EVERY = 20, SETTLE = 50;
	static final double MUZZLE_HEIGHT = 0.7;
	static final RawAnimation PLACE = RawAnimation.begin().thenPlay("animation.mortar.place").thenLoop("animation.mortar.idle");
	static final RawAnimation SHOOT = RawAnimation.begin().thenPlay("animation.mortar.shoot");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable UUID owner;
	private Vec3 mark = Vec3.ZERO;
	private int age;
	private boolean counted;

	public PocketMortar(EntityType<? extends PocketMortar> type, Level level) {
		super(type, level);
	}

	void set(Vec3 at, Player owner, Vec3 mark) {
		double dx = mark.x - at.x, dz = mark.z - at.z;
		this.snapTo(at.x, at.y, at.z, (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG), 0.0F);
		this.owner = owner.getUUID();
		this.mark = mark;
	}

	public @Nullable UUID owner() {
		return this.owner;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (!this.counted && this.owner != null) {
			this.counted = true;
			Explosives.placed(level, this.owner, this);
		}
		this.age++;
		ServerPlayer player = this.owner == null ? null : level.getServer().getPlayerList().getPlayer(this.owner);
		if (player == null || player.level() != level || this.age > SETTLE + LIFE) {
			Explosives.takeBack(this);
			return;
		}
		if (this.age < SETTLE || (this.age - SETTLE) % EVERY != 0) {
			return;
		}
		if (!takeShell(player)) {
			Explosives.takeBack(this);
			return;
		}
		FieldMortar.pocketShot(level, player, this.position().add(0.0, MUZZLE_HEIGHT, 0.0), this.mark);
		this.triggerAnim("shot", "shoot");
	}

	/** A Siege Mark's shell ({@code SiegeMark}): one more, out of this mortar onto {@code at}, between its own. */
	public void markShot(ServerLevel level, ServerPlayer player, Vec3 at) {
		FieldMortar.pocketShot(level, player, this.position().add(0.0, MUZZLE_HEIGHT, 0.0), at);
		this.triggerAnim("shot", "shoot");
	}

	/** Takes one field-mortar shell from {@code player}'s pack (a creative player needs none). */
	private static boolean takeShell(ServerPlayer player) {
		if (player.isCreative()) {
			return true;
		}
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(FieldMortar.SHELL)) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (!player.isShiftKeyDown() || !player.getUUID().equals(this.owner)) {
			return InteractionResult.PASS;
		}
		if (this.level() instanceof ServerLevel) {
			Explosives.takeBack(this);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return false;
	}

	@Override
	public ItemStack getPickResult() {
		return new ItemStack(Explosives.MORTAR);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
		String s = in.getStringOr("Owner", "");
		try {
			this.owner = s.isEmpty() ? null : UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			this.owner = null;
		}
		this.mark = new Vec3(in.getDoubleOr("MarkX", this.getX()), in.getDoubleOr("MarkY", this.getY()), in.getDoubleOr("MarkZ", this.getZ()));
		this.age = in.getIntOr("Age", 0);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
		out.putString("Owner", this.owner == null ? "" : this.owner.toString());
		out.putDouble("MarkX", this.mark.x);
		out.putDouble("MarkY", this.mark.y);
		out.putDouble("MarkZ", this.mark.z);
		out.putInt("Age", this.age);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<PocketMortar>("main", 0, test -> test.setAndContinue(PLACE)));
		controllers.add(new AnimationController<PocketMortar>("shot", 0, test -> com.geckolib.animation.object.PlayState.STOP).triggerableAnim("shoot", SHOOT));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
