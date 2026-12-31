package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.player.skills.Classes;
import com.mojang.serialization.Codec;
import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.animal.feline.Ocelot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The druid's cat (Black Panther port, row C8; Andy: "druid"; the Black Panther Mod's summoned panther goddess, CC0 1.0, in idea
 * only, and not summoned: nothing of its look, name or code). A Druid ({@link Classes#is} {@link PlayerClass#DRUID}) who feeds a
 * wild ocelot raw cod or salmon by hand {@link #FEEDS} times has its trust: it becomes their cat ({@link #OWNER}).
 * <ul>
 * <li><b>A jungle cat grown bold</b>: {@link #SCALE} bigger, {@link #HEALTH} health, {@link #DAMAGE} a bite, and it no longer
 * shies from people.</li>
 * <li><b>Beside them</b>: it follows its Druid ({@link #FOLLOW_FAR}, catching up past {@link #CATCH_UP} as a hound does), and
 * goes for whoever hurt them or whom they hurt in the last {@link #FOE_TICKS}, within {@link #FOE_RANGE} of them. Sneak and use
 * an empty hand on it to have it stay, again to have it follow.</li>
 * <li><b>Downed, not dead</b>: it carries Kingdoms' downable tag ({@link Downed#DOWNABLE_TAG}), so with Jaymo's Powers a
 * blow that would kill it puts it down to be bound and fed back up like any hound. If it dies all the same it is gone: no rite
 * calls it back, and a new one has to be won over.</li>
 * <li><b>One at a time</b>: winning a new cat lets the old one go wild ({@link #CAT} on the Druid).</li>
 * </ul>
 * Test hook: {@code /kingdom cat} (gamemasters) gives you a cat at your feet.
 */
public final class DruidCat {
	// ---- tuning ----
	/** Hand-fed fish before a wild ocelot is won. */
	static final int FEEDS = 4;
	/** The cat: size added (a share), health, bite, speed. */
	static final double SCALE = 0.45, HEALTH = 26.0, DAMAGE = 5.0, SPEED = 0.34;
	/** It walks back to its Druid past this far (blocks), and is beside them again past this far. */
	static final double FOLLOW_FAR = 6.0, CATCH_UP = 32.0;
	/** It goes for whoever its Druid fought in this long (ticks), within this far of them (blocks). */
	static final int FOE_TICKS = 200;
	static final double FOE_RANGE = 20.0;
	/** Looked over this often (ticks). */
	static final int EVERY = 10;

	/** On a cat: its Druid's id. On a wild ocelot: fish fed by hand so far. On a cat: staying put. Saved. */
	public static final AttachmentType<String> OWNER = AttachmentRegistry.create(JaymosKingdoms.id("druid_cat_owner"),
		b -> b.persistent(Codec.STRING));
	static final AttachmentType<Integer> FED = AttachmentRegistry.create(JaymosKingdoms.id("druid_cat_fed"),
		b -> b.persistent(Codec.INT));
	static final AttachmentType<Boolean> STAY = AttachmentRegistry.create(JaymosKingdoms.id("druid_cat_stay"),
		b -> b.persistent(Codec.BOOL));
	/** On a Druid: their cat's id (kept through death). */
	static final AttachmentType<String> CAT = AttachmentRegistry.create(JaymosKingdoms.id("druid_cat"),
		b -> b.persistent(Codec.STRING).copyOnDeath());

	private static final Set<Ocelot> CATS = Collections.newSetFromMap(new WeakHashMap<>());

	private DruidCat() {
	}

	public static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(entity instanceof Ocelot ocelot) || !ocelot.isAlive()) {
				return InteractionResult.PASS;
			}
			return use(sp, ocelot);
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Ocelot ocelot && ocelot.hasAttached(OWNER)) {
				CATS.add(ocelot);
				ready(ocelot);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Ocelot ocelot) {
				CATS.remove(ocelot);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(DruidCat::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CATS.clear());
		// (a test hook for gamemasters: a cat of your own at your feet)
		net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(
			net.minecraft.commands.Commands.literal("kingdom").then(net.minecraft.commands.Commands.literal("cat")
				.requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_GAMEMASTERS))
				.executes(c -> {
					ServerPlayer player = c.getSource().getPlayerOrException();
					Ocelot ocelot = EntityTypes.OCELOT.create(player.level(), EntitySpawnReason.COMMAND);
					if (ocelot == null) {
						return 0;
					}
					ocelot.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
					player.level().addFreshEntity(ocelot);
					won(player, ocelot);
					c.getSource().sendSuccess(() -> Component.literal("A druid's cat is yours."), false);
					return 1;
				}))));
	}

	public static boolean is(Entity entity) {
		return entity instanceof Ocelot && entity.hasAttached(OWNER);
	}

	// ---- winning one -----------------------------------------------------------------------------------------------

	private static InteractionResult use(ServerPlayer player, Ocelot ocelot) {
		ItemStack held = player.getMainHandItem();
		String mine = player.getStringUUID();
		if (ocelot.hasAttached(OWNER)) {
			if (!mine.equals(ocelot.getAttached(OWNER)) || !player.isShiftKeyDown() || !held.isEmpty()) {
				return InteractionResult.PASS;
			}
			boolean stay = !ocelot.getAttachedOrElse(STAY, false);
			ocelot.setAttached(STAY, stay);
			ocelot.getNavigation().stop();
			player.sendOverlayMessage(Component.translatable(stay ? "message.jaymoskingdoms.druid_cat.stay" : "message.jaymoskingdoms.druid_cat.follow")
				.withStyle(ChatFormatting.GREEN));
			return InteractionResult.SUCCESS;
		}
		if (!(held.is(Items.COD) || held.is(Items.SALMON)) || !Classes.is(player, PlayerClass.DRUID) || ocelot.isBaby()) {
			return InteractionResult.PASS;
		}
		ServerLevel level = player.level();
		if (!player.isCreative()) {
			held.shrink(1);
		}
		int fed = ocelot.getAttachedOrElse(FED, 0) + 1;
		level.playSound(null, ocelot.getX(), ocelot.getY(), ocelot.getZ(), SoundEvents.OCELOT_AMBIENT, SoundSource.NEUTRAL, 1.0F, 1.0F);
		if (fed < FEEDS) {
			ocelot.setAttached(FED, fed);
			level.sendParticles(ParticleTypes.SMOKE, ocelot.getX(), ocelot.getY() + 0.6, ocelot.getZ(), 4, 0.25, 0.2, 0.25, 0.01);
			return InteractionResult.SUCCESS;
		}
		won(player, ocelot);
		return InteractionResult.SUCCESS;
	}

	/** {@code ocelot} is {@code player}'s cat now; an old one goes wild. */
	static void won(ServerPlayer player, Ocelot ocelot) {
		String old = player.getAttached(CAT);
		if (old != null && player.level().getServer() != null) {
			for (ServerLevel level : player.level().getServer().getAllLevels()) {
				Entity was = level.getEntity(UUID.fromString(old));
				if (was instanceof Ocelot oldCat && oldCat != ocelot) {
					release(oldCat);
				}
			}
		}
		ocelot.removeAttached(FED);
		ocelot.setAttached(OWNER, player.getStringUUID());
		player.setAttached(CAT, ocelot.getStringUUID());
		ocelot.setPersistenceRequired();
		ocelot.addTag(Downed.DOWNABLE_TAG);
		set(ocelot, Attributes.MAX_HEALTH, HEALTH);
		set(ocelot, Attributes.ATTACK_DAMAGE, DAMAGE);
		set(ocelot, Attributes.MOVEMENT_SPEED, SPEED);
		AttributeInstance scale = ocelot.getAttribute(Attributes.SCALE);
		if (scale != null && !scale.hasModifier(JaymosKingdoms.id("druid_cat_size"))) {
			scale.addPermanentModifier(new AttributeModifier(JaymosKingdoms.id("druid_cat_size"), SCALE, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
		ocelot.setHealth(ocelot.getMaxHealth());
		CATS.add(ocelot);
		ready(ocelot);
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.HEART, ocelot.getX(), ocelot.getY() + 0.8, ocelot.getZ(), 7, 0.4, 0.3, 0.4, 0.02);
		level.playSound(null, ocelot.getX(), ocelot.getY(), ocelot.getZ(), SoundEvents.OCELOT_AMBIENT, SoundSource.NEUTRAL, 1.2F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.druid_cat.won").withStyle(ChatFormatting.GREEN));
	}

	/** Its Druid has a new cat: this one goes back to the wild. */
	private static void release(Ocelot ocelot) {
		ocelot.removeAttached(OWNER);
		ocelot.removeAttached(STAY);
		ocelot.setTarget(null);
		CATS.remove(ocelot);
	}

	private static void set(Ocelot ocelot, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = ocelot.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	/** Its goals as a druid's cat (goals aren't saved: given again on every load): it bites, and shies from nobody. */
	private static void ready(Ocelot ocelot) {
		var goals = ((com.jaymoskingdoms.mixin.MobAccessor) ocelot).jaymoskingdoms$goals();
		goals.removeAllGoals(g -> g instanceof AvoidEntityGoal);
		goals.removeAllGoals(g -> g instanceof MeleeAttackGoal);
		goals.addGoal(1, new MeleeAttackGoal(ocelot, 1.4, true));
	}

	// ---- beside them -----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Ocelot cat : new java.util.ArrayList<>(CATS)) {
			if (cat.isRemoved() || !cat.isAlive() || !(cat.level() instanceof ServerLevel level)) {
				CATS.remove(cat);
				continue;
			}
			look(server, level, cat);
		}
	}

	private static void look(MinecraftServer server, ServerLevel level, Ocelot cat) {
		String owner = cat.getAttached(OWNER);
		ServerPlayer druid = owner == null ? null : server.getPlayerList().getPlayer(UUID.fromString(owner));
		if (druid != null && !cat.getStringUUID().equals(druid.getAttached(CAT))) {
			// its Druid has won another since: it goes wild
			release(cat);
			return;
		}
		if (druid == null || druid.level() != level || PowersCompat.downedState(cat) > 0) {
			return;
		}
		if (server.getTickCount() % 40 == 0) {
			// (a reload of its trust can bring the shying back)
			((com.jaymoskingdoms.mixin.MobAccessor) cat).jaymoskingdoms$goals().removeAllGoals(g -> g instanceof AvoidEntityGoal);
		}
		LivingEntity foe = foe(druid, cat);
		if (foe != null) {
			cat.setTarget(foe);
			return;
		}
		LivingEntity target = cat.getTarget();
		if (target != null && (!target.isAlive() || target.distanceTo(druid) > FOE_RANGE)) {
			cat.setTarget(null);
		}
		if (cat.getTarget() != null || cat.getAttachedOrElse(STAY, false)) {
			return;
		}
		double d = cat.distanceTo(druid);
		if (d > CATCH_UP && !druid.isSpectator()) {
			Vec3 behind = druid.position().subtract(druid.getLookAngle().multiply(1.5, 0.0, 1.5));
			cat.snapTo(behind.x, druid.getY(), behind.z, druid.getYRot(), 0.0F);
			cat.getNavigation().stop();
		} else if (d > FOLLOW_FAR) {
			cat.getNavigation().moveTo(druid, 1.3);
		}
	}

	/** Whoever its Druid fought just now, near enough to go for. */
	private static @Nullable LivingEntity foe(ServerPlayer druid, Ocelot cat) {
		int now = druid.tickCount;
		LivingEntity hurtBy = druid.getLastHurtByMob();
		if (fair(druid, cat, hurtBy) && now - druid.getLastHurtByMobTimestamp() <= FOE_TICKS) {
			return hurtBy;
		}
		LivingEntity hurt = druid.getLastHurtMob();
		if (fair(druid, cat, hurt) && now - druid.getLastHurtMobTimestamp() <= FOE_TICKS) {
			return hurt;
		}
		return null;
	}

	private static boolean fair(ServerPlayer druid, Ocelot cat, @Nullable LivingEntity e) {
		if (e == null || e == cat || e == druid || !e.isAlive() || is(e) || e.distanceTo(druid) > FOE_RANGE || PowersCompat.downedState(e) > 0) {
			return false;
		}
		return !(e instanceof Player p) || !p.isCreative() && !p.isSpectator();
	}
}
