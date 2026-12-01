package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Tripped;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Twin batons (Andy's Black Panther pick A5; the idea and the moves' clips from the Black Panther Mod, CC0, see
 * {@code licenses/black-panther-mod/}; our own name and code). One item is the pair: hold it in the main hand with the
 * other hand free and the second baton is in that hand ({@code client/armory/TwinBatonsClient} draws it), so nothing
 * is ever put in the off hand to lose or copy. With anything in the off hand they fight as one plain club.
 * <ul>
 * <li><b>The string</b> (attack): a jab, then a hook under the ribs that leaves the foe winded, then a spinning jump
 * kick that strikes everyone round you, each blow inside {@link #COMBO_WINDOW} ticks of the last.</li>
 * <li><b>The throw</b> (hold the drop key, as any weapon is thrown, {@link ChargedThrow}): one baton glances from foe to
 * foe, up to {@link #RICOCHETS} of them, and comes home on its cable to the free hand. It is the baton itself, so
 * no shot is made from nothing; the one in flight is a copy no one can pick up.</li>
 * <li><b>Trip and vault</b> (use, aimed at someone within {@link #VAULT_RANGE}): the cable takes their legs (a sweep,
 * {@link Tripped#sweep}), it pulls you up and over them and both batons come down on them as you pass.</li>
 * <li><b>The cable</b> (use, looking up at a high point within {@link #ZIP_RANGE}): it fires and pulls you up to it.</li>
 * <li><b>The wheel</b> (sneak and use): the two linked on the cable, whirled overhead and swept down and round; shots
 * that come at you while they turn are turned back, and the sweep trips everyone near.</li>
 * </ul>
 * Use aimed at nothing a move fits passes on, so the batons still raise a guard (combat/Guard). Every move's pose is a
 * clip played on everyone's screen ({@code client/compat/CoreMotionPal}, from the synced {@link #MOVE}).
 */
public final class TwinBatons {
	// ===== the knobs ================================================================================================
	/** The string: the next blow must land within this many ticks of the last to carry on. */
	public static final int COMBO_WINDOW = 30;
	/** The string: a blow only counts at this much of a full swing or more. */
	public static final float COMBO_STRENGTH = 0.85F;
	/** The hook under the ribs: how long the foe is winded (slowed and weakened). */
	public static final int WINDED_TICKS = 40;
	/** The spinning kick: the tick it lands, how far round it reaches (blocks), what it deals, how hard it shoves. */
	public static final int KICK_AT = 4;
	public static final double KICK_RADIUS = 2.6;
	public static final float KICK_DAMAGE = 5.0F, KICK_SHOVE = 0.7F;
	/** The throw: what each foe it meets takes at full charge, its speed (blocks/tick) at full, the foes it glances on to and how far it looks for the next. */
	public static final float THROW_DAMAGE = 5.0F, THROW_SPEED = 1.8F;
	public static final int RICOCHETS = 3;
	public static final double RICOCHET_RANGE = 8.0;
	/** Trip and vault: how far away a foe can be, the ticks the trip holds them down, the tick you go up, the tick the blow lands, what it deals, how high you go and how far past them you come down. */
	public static final double VAULT_RANGE = 8.0;
	public static final int VAULT_TRIP_TICKS = 40, VAULT_LAUNCH_AT = 4, VAULT_STRIKE_AT = 8, VAULT_COOLDOWN = 60;
	public static final float VAULT_DAMAGE = 6.0F;
	public static final double VAULT_LIFT = 0.62, VAULT_PAST = 1.6;
	/** Trip and vault: the ticks you are in the air over them (the horizontal push is worked out from this). */
	public static final int VAULT_AIR_TICKS = 12;
	/** The cable: how far it reaches, how far above level you must look (degrees), the tick it fires, how fast it pulls (blocks/tick), the most ticks it pulls, how near the point it lets go. */
	public static final double ZIP_RANGE = 18.0;
	public static final float ZIP_LOOK_UP = 10.0F;
	public static final int ZIP_FIRE_AT = 2, ZIP_PULL_TICKS = 14, ZIP_COOLDOWN = 40;
	public static final double ZIP_SPEED = 1.1, ZIP_LET_GO = 1.8;
	/** The wheel: the tick it comes down, how far round it sweeps, what it deals, how long the swept stay down, the cooldown. */
	public static final int WHEEL_AT = 9, WHEEL_TRIP_TICKS = 50, WHEEL_COOLDOWN = 80;
	public static final double WHEEL_RADIUS = 4.5;
	public static final float WHEEL_DAMAGE = 4.0F;
	/** The wheel: shots nearer than this (blocks) while it turns are turned back, keeping this share of their speed. */
	public static final double DEFLECT_RADIUS = 3.0, DEFLECT_KEEP = 0.7;
	/** A foe the sweep can't put down is slowed instead, this hard (amplifier) for this long. */
	public static final int HOBBLE_LEVEL = 2, HOBBLE_TICKS = 40;
	// ================================================================================================================

	/** The moves, each with its clip ({@link #clip}). */
	public static final int JAB = 1, HOOK = 2, KICK = 3, THROW = 4, CATCH = 5, VAULT = 6, ZIP = 7, WHEEL = 8;

	public record Move(int kind, long start) {
		public static final StreamCodec<ByteBuf, Move> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Move::kind, ByteBufCodecs.VAR_LONG,
			Move::start, Move::new);
	}

	/** On a player making a baton move: synced to everyone, who play its clip. */
	public static final AttachmentType<Move> MOVE = AttachmentRegistry.create(JaymosPowers.id("twin_batons_move"),
		builder -> builder.syncWith(Move.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** On a player with a baton out on its throw, the tick it left: synced, so the free hand is drawn empty until it comes home. */
	public static final AttachmentType<Long> OUT = AttachmentRegistry.create(JaymosPowers.id("twin_batons_out"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** A baton out longer than this (ticks: its chunk unloaded under it, say) is taken to be home again. */
	public static final int OUT_AT_MOST = 200;

	static Item item;

	/** The pair, with how it's used on its tooltip (no lore there). */
	public static final class BatonsItem extends Item {
		public BatonsItem(Item.Properties properties) {
			super(properties);
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, net.minecraft.world.item.component.TooltipDisplay display,
			java.util.function.Consumer<net.minecraft.network.chat.Component> builder, net.minecraft.world.item.TooltipFlag flag) {
			for (String line : new String[] {"pair", "use", "wheel"}) {
				builder.accept(net.minecraft.network.chat.Component.translatable("item.jaymospowers.twin_batons.hint." + line)
					.withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			}
		}
	}

	/** Each player's place in the string: the blow they're on and the tick it landed. */
	private static final Map<Player, long[]> STRING = new WeakHashMap<>();

	/** Something a move does a few ticks after it starts. */
	private record Later(ServerPlayer player, int kind, long at, @Nullable LivingEntity target, Vec3 point) {
	}

	private static final List<Later> LATER = new ArrayList<>();

	private TwinBatons() {
	}

	/** Called before the weapon guard's own use (combat/Guard), so a move comes before a raised guard. */
	public static void init() {
		UseItemCallback.EVENT.register(TwinBatons::use);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer server && entity instanceof LivingEntity target
				&& paired(player) && player.getAttackStrengthScale(0.5F) >= COMBO_STRENGTH) {
				blow(server, target);
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(TwinBatons::tick);
	}

	public static Item item() {
		return item;
	}

	public static boolean is(ItemStack stack) {
		return item != null && stack.is(item);
	}

	/** The pair in hand: the batons in the main hand, the other hand free, and neither baton out on a throw. */
	public static boolean paired(Player player) {
		return is(player.getMainHandItem()) && player.getOffhandItem().isEmpty() && player.getAttached(OUT) == null;
	}

	/** Whether the free hand shows the second baton (both sides: {@code TwinBatonsClient} draws it). */
	public static boolean showsSecond(Player player) {
		return paired(player) && !player.isSpectator();
	}

	/** How long each move's clip plays (ticks: the clip's stop tick). */
	public static int length(int kind) {
		return switch (kind) {
			case JAB -> 12;
			case HOOK -> 15;
			case KICK -> 22;
			case THROW -> 18;
			case CATCH -> 14;
			case VAULT -> 24;
			case ZIP -> 30;
			case WHEEL -> 23;
			default -> 0;
		};
	}

	/** The clip each move plays ({@code assets/jaymospowers/player_animations/<clip>.json}). */
	public static @Nullable String clip(int kind) {
		return switch (kind) {
			case JAB -> "baton_jab";
			case HOOK -> "baton_liver_hook";
			case KICK -> "baton_tornado_kick";
			case THROW -> "baton_throw";
			case CATCH -> "baton_catch";
			case VAULT -> "baton_vault";
			case ZIP -> "baton_zip";
			case WHEEL -> "baton_nunchaku";
			default -> null;
		};
	}

	/** The move on {@code player} now, or null. */
	public static @Nullable Move playing(Player player) {
		Move move = player.getAttached(MOVE);
		return move != null && player.level().getGameTime() - move.start() < length(move.kind()) ? move : null;
	}

	private static void begin(ServerPlayer player, int kind) {
		player.setAttached(MOVE, new Move(kind, player.level().getGameTime()));
	}

	// ---------------------------------------------------------------- the string

	private static void blow(ServerPlayer player, LivingEntity target) {
		long now = player.level().getGameTime();
		long[] string = STRING.computeIfAbsent(player, p -> new long[] {0, Long.MIN_VALUE / 2});
		int step = now - string[1] <= COMBO_WINDOW ? (int)(string[0] % 3) + 1 : 1;
		string[0] = step;
		string[1] = now;
		begin(player, step == 1 ? JAB : step == 2 ? HOOK : KICK);
		ServerLevel level = player.level();
		if (step == 2) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WINDED_TICKS, 1), player);
			target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WINDED_TICKS, 0), player);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 0.8F);
		} else if (step == 3) {
			LATER.add(new Later(player, KICK, now + KICK_AT, target, Vec3.ZERO));
		}
	}

	private static void kick(ServerPlayer player, @Nullable LivingEntity already) {
		ServerLevel level = player.level();
		for (LivingEntity foe : foes(player, player.position(), KICK_RADIUS)) {
			if (foe == already) {
				continue;
			}
			if (foe.hurtServer(level, player.damageSources().playerAttack(player), KICK_DAMAGE)) {
				Vec3 away = foe.position().subtract(player.position());
				foe.knockback(KICK_SHOVE, -away.x, -away.z, player.damageSources().playerAttack(player), KICK_DAMAGE);
			}
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 0.9, player.getZ(), 3, 0.8, 0.1, 0.8, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.9F);
	}

	// ---------------------------------------------------------------- the throw

	/** From {@link ChargedThrow#release}: one baton of the pair thrown at {@code charge} (0-1). False if the pair isn't in hand. */
	static boolean throwOne(ServerPlayer player, float charge) {
		ItemStack held = player.getMainHandItem();
		if (!paired(player) || player.getCooldowns().isOnCooldown(held)) {
			return false;
		}
		ServerLevel level = player.level();
		ThrownWeapon baton = new ThrownWeapon(level, player, held.copyWithCount(1));
		// a copy of the pair's second baton: no one picks it up, and it comes home to the free hand
		baton.pickup = AbstractArrow.Pickup.DISALLOWED;
		baton.hurled(THROW_DAMAGE * (0.6F + 0.4F * charge), true);
		baton.ricochet(RICOCHETS, RICOCHET_RANGE);
		baton.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, THROW_SPEED * (0.6F + 0.4F * charge), 0.5F);
		level.addFreshEntity(baton);
		held.hurtAndBreak(1, player, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
		player.setAttached(OUT, level.getGameTime());
		begin(player, THROW);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.8F, 1.4F);
		// (Interactic's client took the hand's item out on the press: it's told it's still there)
		player.inventoryMenu.sendAllDataToRemote();
		return true;
	}

	/** The next foe a glancing baton at {@code from} goes on to: the nearest one {@code owner} is fighting, not yet struck, in sight. */
	static @Nullable LivingEntity nextFoe(Entity from, Player owner, Set<Integer> struck, double range) {
		LivingEntity best = null;
		double bestDistance = range * range;
		for (LivingEntity foe : foes(owner, from.position(), range)) {
			double distance = foe.distanceToSqr(from);
			if (!struck.contains(foe.getId()) && distance < bestDistance && foe.hasLineOfSight(from)) {
				best = foe;
				bestDistance = distance;
			}
		}
		return best;
	}

	/** From {@link ThrownWeapon}: the thrown baton is home in {@code owner}'s free hand (or gone with nobody to go to). */
	static void home(@Nullable Player owner) {
		if (owner instanceof ServerPlayer player) {
			player.removeAttached(OUT);
			if (is(player.getMainHandItem()) && player.getOffhandItem().isEmpty()) {
				begin(player, CATCH);
			}
		}
	}

	// ---------------------------------------------------------------- trip and vault, the cable, the wheel

	private static InteractionResult use(Player player, Level level, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !paired(player)) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getMainHandItem();
		if (player.getCooldowns().isOnCooldown(held) || playing(player) != null && playing(player).kind() >= THROW) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown()) {
			if (player instanceof ServerPlayer server) {
				wheel(server, held);
			}
			return InteractionResult.SUCCESS;
		}
		LivingEntity target = aimed(player, VAULT_RANGE);
		if (target != null) {
			if (player instanceof ServerPlayer server) {
				vault(server, held, target);
			}
			return InteractionResult.SUCCESS;
		}
		if (player.getXRot() <= -ZIP_LOOK_UP) {
			Vec3 eye = player.getEyePosition();
			BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(ZIP_RANGE)), ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.BLOCK) {
				if (player instanceof ServerPlayer server) {
					player.getCooldowns().addCooldown(held, ZIP_COOLDOWN);
					begin(server, ZIP);
					LATER.add(new Later(server, ZIP, level.getGameTime() + ZIP_FIRE_AT, null, hit.getLocation()));
					level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.7F, 1.5F);
				}
				return InteractionResult.SUCCESS;
			}
		}
		return InteractionResult.PASS;
	}

	private static void vault(ServerPlayer player, ItemStack held, LivingEntity target) {
		ServerLevel level = player.level();
		player.getCooldowns().addCooldown(held, VAULT_COOLDOWN);
		begin(player, VAULT);
		if (!Tripped.sweep(target, VAULT_TRIP_TICKS)) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOBBLE_TICKS, HOBBLE_LEVEL), player);
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.7F);
		long now = level.getGameTime();
		LATER.add(new Later(player, VAULT, now + VAULT_LAUNCH_AT, target, Vec3.ZERO));
		LATER.add(new Later(player, -VAULT, now + VAULT_STRIKE_AT, target, Vec3.ZERO));
	}

	/** Up and over {@code target}: a jump that comes down {@link #VAULT_PAST} beyond them. */
	private static void launch(ServerPlayer player, LivingEntity target) {
		Vec3 across = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (across.lengthSqr() < 1.0E-4) {
			across = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		}
		double distance = across.length() + VAULT_PAST;
		// the air slows a body 0.91 a tick: this push carries it the distance in VAULT_AIR_TICKS
		double push = distance * 0.09 / (1.0 - Math.pow(0.91, VAULT_AIR_TICKS));
		Vec3 motion = across.normalize().scale(push).add(0.0, VAULT_LIFT, 0.0);
		move(player, motion);
	}

	private static void strike(ServerPlayer player, LivingEntity target) {
		if (!target.isAlive() || target.distanceToSqr(player) > 16.0) {
			return;
		}
		ServerLevel level = player.level();
		if (target.hurtServer(level, player.damageSources().playerAttack(player), VAULT_DAMAGE)) {
			level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.7, target.getZ(), 14, 0.3, 0.3, 0.3, 0.3);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.8F);
		}
	}

	private static void wheel(ServerPlayer player, ItemStack held) {
		player.getCooldowns().addCooldown(held, WHEEL_COOLDOWN);
		begin(player, WHEEL);
		ServerLevel level = player.level();
		LATER.add(new Later(player, WHEEL, level.getGameTime() + WHEEL_AT, null, Vec3.ZERO));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.6F);
	}

	private static void sweep(ServerPlayer player) {
		ServerLevel level = player.level();
		for (LivingEntity foe : foes(player, player.position(), WHEEL_RADIUS)) {
			if (foe.hurtServer(level, player.damageSources().playerAttack(player), WHEEL_DAMAGE) && !Tripped.sweep(foe, WHEEL_TRIP_TICKS)) {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOBBLE_TICKS, HOBBLE_LEVEL), player);
			}
		}
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY() + 0.3, player.getZ(), 8, WHEEL_RADIUS * 0.5, 0.05, WHEEL_RADIUS * 0.5, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	/** While the wheel turns: shots coming at {@code player} are turned back the way they came. */
	private static void turnAside(ServerPlayer player) {
		AABB box = player.getBoundingBox().inflate(DEFLECT_RADIUS);
		for (Projectile shot : player.level().getEntitiesOfClass(Projectile.class, box, p -> p.getOwner() != player && !(p instanceof ThrownWeapon))) {
			Vec3 velocity = shot.getDeltaMovement();
			Vec3 toward = player.getBoundingBox().getCenter().subtract(shot.position());
			if (velocity.lengthSqr() < 0.01 || velocity.dot(toward) <= 0.0) {
				continue;
			}
			shot.setDeltaMovement(velocity.scale(-DEFLECT_KEEP));
			shot.setOwner(player);
			shot.needsSync = true;
			player.level().playSound(null, shot.getX(), shot.getY(), shot.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.7F, 1.4F);
		}
	}

	// ---------------------------------------------------------------- the tick

	private static void tick(MinecraftServer server) {
		for (Iterator<Later> it = LATER.iterator(); it.hasNext();) {
			Later later = it.next();
			ServerPlayer player = later.player();
			if (player.isRemoved() || !player.isAlive()) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			if (now < later.at()) {
				continue;
			}
			if (later.kind() == ZIP) {
				// the pull goes on until it's there or its time is up
				if (now - later.at() >= ZIP_PULL_TICKS || pull(player, later.point())) {
					it.remove();
				}
				continue;
			}
			it.remove();
			switch (later.kind()) {
				case KICK -> kick(player, later.target());
				case VAULT -> {
					if (later.target() != null) {
						launch(player, later.target());
					}
				}
				case -VAULT -> {
					if (later.target() != null) {
						strike(player, later.target());
					}
				}
				case WHEEL -> sweep(player);
				default -> {
				}
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long out = player.getAttached(OUT);
			if (out != null && player.level().getGameTime() - out > OUT_AT_MOST) {
				player.removeAttached(OUT);
			}
			Move move = player.getAttached(MOVE);
			if (move == null) {
				continue;
			}
			long t = player.level().getGameTime() - move.start();
			if (move.kind() == WHEEL && t < WHEEL_AT) {
				turnAside(player);
			}
			if (move.kind() == VAULT || move.kind() == ZIP) {
				// (no fall taken from your own flip or pull)
				player.resetFallDistance();
			}
			if (t >= length(move.kind()) || !player.isAlive()) {
				player.removeAttached(MOVE);
			}
		}
	}

	/** One tick of the cable's pull toward {@code point}: true once there. */
	private static boolean pull(ServerPlayer player, Vec3 point) {
		Vec3 to = point.subtract(player.position().add(0.0, 1.0, 0.0));
		if (to.length() < ZIP_LET_GO) {
			return true;
		}
		move(player, to.normalize().scale(ZIP_SPEED).add(0.0, 0.08, 0.0));
		return false;
	}

	private static void move(ServerPlayer player, Vec3 motion) {
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
		player.resetFallDistance();
	}

	// ---------------------------------------------------------------- who is a foe

	/** Who {@code player} is looking at within {@code reach}, if they're someone to fight. */
	static @Nullable LivingEntity aimed(Player player, double reach) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(reach));
		AABB box = player.getBoundingBox().expandTowards(player.getLookAngle().scale(reach)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity living && foe(player, living) && e.isPickable(), reach * reach);
		return hit != null && hit.getEntity() instanceof LivingEntity living && player.hasLineOfSight(living) ? living : null;
	}

	/** The foes round {@code at} within {@code radius}. */
	static List<LivingEntity> foes(Player player, Vec3 at, double radius) {
		return player.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
			e -> e.position().distanceToSqr(at) <= radius * radius && foe(player, e));
	}

	/**
	 * Someone {@code player} is fighting: a monster, anything after them or that they last struck or were struck by.
	 * Never themselves, an ally, their own pet, or a player they may not harm.
	 */
	static boolean foe(Player player, LivingEntity entity) {
		if (entity == player || !entity.isAlive() || entity.isSpectator() || entity.isAlliedTo(player)
			|| entity instanceof OwnableEntity pet && pet.getOwner() == player || entity instanceof Player other && !player.canHarmPlayer(other)) {
			return false;
		}
		return entity instanceof Enemy || entity instanceof Mob mob && mob.getTarget() == player || player.getLastHurtMob() == entity
			|| player.getLastHurtByMob() == entity;
	}
}
