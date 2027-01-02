package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.minecraft.network.codec.ByteBufCodecs;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Reef King (Black Panther port, row B7; the god-king of the Black Panther Mod's Klyntar, CC0 1.0, in idea only: its fight
 * and numbers are ours and Xanu wears his Black Reef film likeness): the oldest of the black, risen on its throne on the
 * {@link ReefWorld Black Reef} in a raider's body grown to {@link #SCALE} more than its size ({@link WebInhabit}, the black strain),
 * {@link #HEALTH} health, under a boss bar. It fights as the hive's red one does ({@link WebHiveBoss}), readable and punishable,
 * with its own moves, every one drawn back (for {@link #WINDUP} ticks, or {@link #DRAWS}) and marked in white on the black ground:
 * <ul>
 * <li>the <b>slam</b>: both fists down {@link #SLAM_AHEAD} ahead, everyone within {@link #SLAM_RADIUS};</li>
 * <li>the <b>spears</b>: {@link #SPEARS} lines of black spikes torn up out of the ground towards its foe, {@link #SPEAR_REACH} long,
 * fanned {@link #SPEAR_FAN} degrees apart;</li>
 * <li>the <b>draw</b>: tendrils pull everyone within {@link #DRAW_REACH} in, then everyone within {@link #DRAW_RADIUS} is crushed;</li>
 * <li>and the Living Blade, poured up out of its shadow in the shape the move wants (Andy's picks, 2026-12-29): a <b>sword</b> swept
 * wide round it, an <b>axe</b> it leaps with and brings down where it marked, and a <b>whip</b> that hauls in whoever it catches.</li>
 * </ul>
 * It wears a black <b>plate</b> blows slide off ({@link #PLATE}); fire, a blast, a loud noise or starlight cracks it, and it closes again
 * after {@link #PLATE_BACK}. Once, it calls the great drake and fights from its back ({@link KingRide}). Below {@link #RIPS_AT} it tears a
 * symbiote off its wearer ({@link #HELD}: back when it's down), or turns a white one ({@link KingsWhite}). And once a fight, the first player it puts down is got up by the star with
 * its light in them ({@link #STARRED}).
 * <p>
 * A slam, spears or a swing of the blade that catch nobody, a heavy blow ({@link #HEAVY_BLOW}) while it draws back, or the anti's pale wash leave it
 * reeling for {@link #STAGGER_TICKS}, taking {@link #STAGGERED_TAKEN} as much. Below {@link #FRENZY_AT} it is faster and its moves
 * run on. It goes down, not dies (a raider's body: {@link Downed}); downed, the black leaves the body and its living blade
 * ({@link LivingBlade}) falls at its feet, and whoever bled it has won the {@link AllBlack}. It rises again after {@link ReefWorld#KING_REST}.
 */
public final class ReefKing {
	// ---- tuning ----
	/** Its body: health, damage, size (scale added) and speed. */
	static final double HEALTH = 1000.0, DAMAGE = 12.0, SCALE = 1.2, SPEED = 0.3;
	/** It goes for anyone within this of it, and keeps within this of its throne (blocks); the boss bar shows this far. */
	static final double GUARD = 32.0, LEASH = 28.0, SEEN = 64.0;
	/** Every move's wind-up (ticks: 0.9 s), and the time between moves. */
	static final int WINDUP = 18, COOLDOWN = 45;
	/** The slam: how far ahead it lands, its reach and its blow. */
	static final double SLAM_AHEAD = 2.5, SLAM_RADIUS = 4.5;
	static final float SLAM_DAMAGE = 16.0F;
	/** The spears: how many lines, how far apart (degrees), how long and how wide; their blow and how high they throw. */
	static final int SPEARS = 3;
	static final double SPEAR_FAN = 22.0, SPEAR_REACH = 14.0, SPEAR_WIDTH = 1.1, SPEAR_THROW = 0.7;
	static final float SPEAR_DAMAGE = 12.0F;
	/** The draw: how far its tendrils reach, how hard they pull, and the crush's reach and blow. */
	static final double DRAW_REACH = 8.0, DRAW_PULL = 0.9, DRAW_RADIUS = 3.5;
	static final float DRAW_DAMAGE = 10.0F;
	/** A foe this near is drawn in rather than speared. */
	static final double CLOSE = 4.0;
	/** The Living Blade, drawn out of its shadow: longer drawn back than its bare moves. A sword's sweep: how far, how wide a cut, its blow. */
	static final int DRAWS = 24;
	static final double SWORD_REACH = 6.5, SWORD_ARC = 150.0;
	static final float SWORD_DAMAGE = 15.0F;
	/** An axe's leap: from how far, when it leaves the ground, how wide it lands, its blow. */
	static final double AXE_FROM = 15.0, AXE_RADIUS = 5.0;
	static final int AXE_LEAPS = 10;
	static final float AXE_DAMAGE = 20.0F;
	/** A whip's crack: how far, how wide, its blow, and how hard it hauls in whoever it catches. */
	static final double WHIP_REACH = 18.0, WHIP_WIDTH = 1.5, WHIP_HAUL = 1.5;
	static final float WHIP_DAMAGE = 9.0F;
	/** Its black plate: how many steps of resistance it gives, how long till it closes again once cracked (ticks), and in its frenzy. */
	static final int PLATE = 3, PLATE_BACK = 300, PLATE_BACK_FRENZY = 200;
	/** The star's own light keeps the plate from closing this near its middle (blocks), and a Star Piece thrown down this near cracks it. */
	static final double STARLIT = 33.0, PIECE_NEAR = 4.5;
	/** The rip: below this share of its health it goes for a symbiote's wearer this near, drawing it out of them this long (ticks). */
	static final float RIPS_AT = 0.5F;
	static final double RIP_REACH = 12.0;
	static final int RIP_TICKS = 34;
	/** The star's light: how long whoever gets up with it has it (ticks), and how much more their blows do him. */
	static final int LIGHT_TICKS = 1200;
	static final float LIGHT_MORE = 0.75F;
	/** A blow this heavy while it draws back staggers it; staggered this long, it takes this much more. */
	static final float HEAVY_BLOW = 9.0F, STAGGERED_TAKEN = 1.5F;
	static final int STAGGER_TICKS = 50;
	/** Frenzy below this share of its health: this much faster, its moves this much sooner, this chance a move runs on. */
	static final float FRENZY_AT = 0.4F, FRENZY_COOLDOWN = 0.5F, CHAIN_CHANCE = 0.5F;
	static final double FRENZY_SPEED = 0.3;
	/** Its colour, and the white it marks the black ground with. */
	static final int BLACK = 0x16121C;
	public static final int BONE_WHITE = 0xE8E0D0;

	static final int READY = 0, SLAM = 1, SPEAR = 2, DRAW = 3, STAGGER = 4, SWORD = 5, AXE = 6, WHIP = 7, RIP = 8, RIDE = 9;

	/** Sync the appearance alone. His throne position stays on the server. */
	public static final AttachmentType<Boolean> WINGED = AttachmentRegistry.create(JaymosPowers.id("xanu_winged"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** On the risen body: the throne it rose on. */
	public static final AttachmentType<Long> KING = AttachmentRegistry.create(JaymosPowers.id("reef_king"),
		b -> b.persistent(Codec.LONG));
	/** On a player: the symbiote he tore off them, kept till he's down. */
	public static final AttachmentType<WebSymbioteState> HELD = AttachmentRegistry.create(JaymosPowers.id("reef_king_held"),
		b -> b.persistent(WebSymbioteState.CODEC).copyOnDeath());
	/** On a player: they burn with the star's light until then (the game's time). */
	public static final AttachmentType<Long> STARRED = AttachmentRegistry.create(JaymosPowers.id("reef_king_starred"),
		b -> b.persistent(Codec.LONG));

	/** On him: the giant that walks with him has come, and is done ({@link Pallbearer}). */
	static final AttachmentType<Boolean> BORNE = AttachmentRegistry.create(JaymosPowers.id("reef_king_borne"), b -> b.persistent(Codec.BOOL));

	static final class Fight {
		int state = READY, stateTicks, nextMove = COOLDOWN;
		boolean frenzy;
		/** The plate is on; when it was cracked, how long till it's back; how many blows have slid off it. */
		boolean plated = true;
		int bare, slid;
		/** The star has lit somebody already; who has been torn from; and the ride. */
		boolean lit, rode;
		final Set<UUID> torn = new HashSet<>();
		/** The players who have drawn his blood: the All-Black is theirs when he's down. */
		final Set<UUID> bled = new HashSet<>();
		final KingRide ride = new KingRide();
		@Nullable Vec3 aim;
		@Nullable ServerBossEvent bar;
		final Set<Integer> struck = new HashSet<>();
	}

	private static final Map<Mob, Fight> FIGHTS = new WeakHashMap<>();
	/** Whoever the star is about to get up, and in how many ticks. */
	private static final Map<UUID, Integer> RISING = new java.util.HashMap<>();
	private static final Set<Mob> KINGS = Collections.newSetFromMap(new WeakHashMap<>());

	private ReefKing() {
	}

	static void register() {
		KingsWhite.register();
		KingTug.register();
		AllBlack.register();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob body && KingSeized.kneeling(body)) body.setAttached(WINGED, false);
			if (entity instanceof Mob mob && mob.hasAttached(KING)) {
				KINGS.add(mob);
				mob.setAttached(WINGED, false);
				((com.jaymospowers.mixin.MobGoalsAccessor)mob).jaymospowers$goals().removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				KINGS.remove(mob);
				Fight fight = FIGHTS.remove(mob);
				if (fight != null && fight.bar != null) {
					fight.bar.removeAllPlayers();
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Mob king : new ArrayList<>(KINGS)) {
				if (king.isRemoved() || !(king.level() instanceof ServerLevel level)) {
					KINGS.remove(king);
				} else {
					tick(level, king);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KINGS.clear();
			RISING.clear();
			FIGHTS.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!(entity instanceof Mob king) || !is(king) || !(king.level() instanceof ServerLevel level) || Downed.isDowned(king)) {
				return;
			}
			Fight fight = FIGHTS.get(king);
			if (fight == null) {
				return;
			}
			if (source.getEntity() instanceof ServerPlayer player && taken > 0.0F) {
				fight.bled.add(player.getUUID());
			}
			if (source.getEntity() instanceof ServerPlayer player && starred(player) && taken > 0.0F && king.isAlive()) {
				king.setHealth(Math.max(1.0F, king.getHealth() - taken * LIGHT_MORE));
			}
			if (fight.state == RIDE) {
				fight.ride.hurt += taken;
			} else if (fight.state == STAGGER && taken > 0.0F && king.isAlive()) {
				king.setHealth(Math.max(1.0F, king.getHealth() - taken * (STAGGERED_TAKEN - 1.0F)));
			} else if (fight.state != READY && fight.stateTicks < windup(fight.state) && taken >= HEAVY_BLOW) {
				stagger(level, king, fight);
			}
		});
		// fire, a blast and starlight crack its plate before the blow is reckoned; anything else slides off
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof Mob king && is(king) && king.level() instanceof ServerLevel level && FIGHTS.get(king) instanceof Fight fight && fight.plated && amount > 0.0F) {
				if (cracks(source)) {
					crack(level, king, fight);
				} else if (source.getEntity() instanceof ServerPlayer player && king.tickCount % 2 == 0) {
					level.playSound(null, king.getX(), king.getY() + 1.0, king.getZ(), SoundEvents.NETHERITE_BLOCK_HIT, SoundSource.HOSTILE, 1.4F, 0.6F);
					level.sendParticles(MagicFx.spark(0x8C84A8, 1.0F), king.getX(), king.getY() + king.getBbHeight() * 0.6, king.getZ(), 6, 0.5, 0.6, 0.5, 0.05);
					if (++fight.slid == 4) {
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.plate").withStyle(net.minecraft.ChatFormatting.GRAY));
					}
				}
			}
			return true;
		});
		Downed.WENT_DOWN_LISTENERS.add((player, source) -> light(player));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (UUID id : new ArrayList<>(RISING.keySet())) {
				if (RISING.merge(id, -1, Integer::sum) <= 0) {
					RISING.remove(id);
					if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer player) {
						rise(player.level(), player);
					}
				}
			}
			if (server.getTickCount() % 20 == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					keep(player);
				}
			}
		});
	}

	public static boolean is(LivingEntity entity) {
		return entity.hasAttached(KING);
	}

	/** The nearest of him, or of a shadow of him, that's up and can be fought within {@code within} of {@code at}, or null. (Kingdoms' ShutSky asks, by name.) */
	public static @Nullable LivingEntity nearest(ServerLevel level, Vec3 at, double within) {
		Mob best = null;
		double near = within * within;
		for (Mob king : KINGS) {
			double d = king.position().distanceToSqr(at);
			if (king.level() == level && king.isAlive() && !king.isRemoved() && !Downed.isDowned(king) && d < near) {
				best = king;
				near = d;
			}
		}
		return best;
	}

	/** Him, up (and loaded) on {@code level}, and no shadow of him; or null. */
	static @Nullable Mob himself(ServerLevel level) {
		for (Mob king : KINGS) {
			if (king.level() == level && king.isAlive() && !king.isRemoved() && !Downed.isDowned(king) && !ShellShadow.is(king)) {
				return king;
			}
		}
		return null;
	}

	/** Whether {@code player} strikes with light: the star's own, or a Star Piece in hand. */
	static boolean lit(ServerPlayer player) {
		return starred(player) || player.getMainHandItem().is(com.jaymospowers.power.zfighter.fuel.PodFuel.STAR_PIECE);
	}

	/** Whether a King is up (and loaded) on {@code level}. */
	static boolean up(ServerLevel level) {
		return himself(level) != null;
	}

	/** A body for it, standing at {@code at}, not yet in the world. */
	static @Nullable Mob body(ServerLevel level, Vec3 at, float yaw) {
		Mob body = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
		if (body != null) {
			body.snapTo(at.x, at.y, at.z, yaw, 0.0F);
			body.setYHeadRot(yaw);
			body.setYBodyRot(yaw);
			// (it's an illager's body, and one of those in so many carries a totem: this one never does, or he'd be saved from his own end)
			body.setAttached(com.jaymospowers.baubles.WornTotems.CARRIED, false);
		}
		return body;
	}

	/** The black closes over that body and it grows to its size. */
	static void dress(ServerLevel level, Mob body) {
		WebInhabit.inhabit(level, body, WebSymbioteStrain.BLACK);
		modify(body, Attributes.SCALE, "reef_king_scale", SCALE, AttributeModifier.Operation.ADD_VALUE);
		body.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(ReefWorld.LIVING_BLADE));
		body.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0.0F);
	}

	/** It rises on {@code throne}. */
	public static boolean rise(ServerLevel level, BlockPos throne) {
		Mob body = body(level, Vec3.atBottomCenterOf(throne), 0.0F);
		if (body == null) {
			return false;
		}
		body.setAttached(KING, throne.asLong());
		body.setPersistenceRequired();
		if (!level.addFreshEntity(body)) {
			return false;
		}
		dress(level, body);
		AttributeInstance health = body.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH * (1.0 - Taken.weakens(level.getServer())) - WebInhabit.HEALTH_BONUS);
		}
		set(body, Attributes.ATTACK_DAMAGE, DAMAGE);
		set(body, Attributes.MOVEMENT_SPEED, SPEED);
		set(body, Attributes.KNOCKBACK_RESISTANCE, 0.9);
		body.setHealth(body.getMaxHealth());
		Vec3 c = body.position();
		MagicFx.blast(level, c.add(0.0, 1.5, 0.0), 6.0F, BLACK);
		MagicFx.ring(level, c.add(0.0, 0.1, 0.0), 8.0F, BONE_WHITE);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 3.0F, 0.6F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.7F);
		com.jaymospowers.core.Shakes.around(level, c, 64.0, 1.4F);
		return true;
	}

	private static void set(Mob mob, Holder<Attribute> attribute, double value) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.setBaseValue(value);
		}
	}

	private static void modify(Mob mob, Holder<Attribute> attribute, String id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null && !instance.hasModifier(JaymosPowers.id(id))) {
			instance.addPermanentModifier(new AttributeModifier(JaymosPowers.id(id), amount, operation));
		}
	}

	// ---- the fight ---------------------------------------------------------------------------------------------------

	private static void tick(ServerLevel level, Mob king) {
		Fight fight = FIGHTS.computeIfAbsent(king, k -> new Fight());
		if (Downed.isDowned(king) || !king.isAlive()) {
			beaten(level, king, fight);
			return;
		}
		boolean shadow = ShellShadow.is(king);
		if (shadow) {
			// (only a shadow of him: no plate, no ride, nothing to lose)
			fight.plated = false;
			fight.rode = fight.lit = true;
		} else {
			ShellNights.abide(level, king);
			if (king.isRemoved()) {
				return;
			}
			plate(level, king, fight);
		}
		bar(level, king, fight);
		Vec3 throne = Vec3.atBottomCenterOf(BlockPos.of(king.getAttachedOrElse(KING, 0L)));
		if (!shadow && !fight.frenzy && king.getHealth() <= king.getMaxHealth() * FRENZY_AT) {
			fight.frenzy = true;
			king.setAttached(WINGED, true);
			modify(king, Attributes.MOVEMENT_SPEED, "reef_king_frenzy", FRENZY_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			MagicFx.blast(level, king.position().add(0.0, 2.0, 0.0), 7.0F, BLACK);
			level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.5F);
			com.jaymospowers.core.Shakes.around(level, king.position(), 40.0, 1.0F);
		}
		if (fight.state == RIDE) {
			fight.stateTicks++;
			if (!fight.ride.tick(level, king, throne)) {
				// off its back, down hard, and open
				stagger(level, king, fight);
			}
			return;
		}
		LivingEntity target = pick(level, king, throne);
		if (shadow && target == null) {
			// (with nobody of you by, whoever's in the street)
			target = king.getTarget() instanceof Mob one && one.isAlive() && one.distanceTo(king) < GUARD ? one : king.tickCount % 20 == 0 ? ShellNights.nearest(level, king, GUARD) : null;
		}
		if (!fight.rode && fight.state == READY && target != null && king.getHealth() <= king.getMaxHealth() * KingRide.AT) {
			fight.rode = true;
			crack(level, king, fight);
			if (fight.ride.mount(level, king, throne)) {
				fight.state = RIDE;
				fight.stateTicks = 0;
				return;
			}
		}
		king.setTarget(target);
		if (target == null && king.position().distanceToSqr(throne) > 4.0 && king.tickCount % 20 == 0) {
			king.getNavigation().moveTo(throne.x, throne.y, throne.z, 1.0);
		}
		fight.stateTicks++;
		switch (fight.state) {
			case READY -> {
				if (target != null && king.tickCount % 10 == 0 && king.distanceTo(target) > SLAM_AHEAD + 1.5) {
					king.getNavigation().moveTo(target, 1.2);
				}
				if (target != null && --fight.nextMove <= 0 && king.distanceTo(target) <= (shadow ? reach(king.getAttachedOrElse(ShellShadow.MOVE, SLAM)) : WHIP_REACH - 1.0)) {
					begin(level, king, fight, target);
				}
			}
			case STAGGER -> {
				king.getNavigation().stop();
				king.setDeltaMovement(0.0, king.getDeltaMovement().y, 0.0);
				if (king.tickCount % 5 == 0) {
					level.sendParticles(MagicFx.wisp(0xFFE070, 0.8F), king.getX(), king.getEyeY() + 0.5, king.getZ(), 3, 0.4, 0.1, 0.4, 0.02);
				}
				if (fight.stateTicks >= STAGGER_TICKS) {
					king.setNoAi(false);
					ready(king, fight);
				}
			}
			default -> move(level, king, fight);
		}
	}

	/** The nearest player near it, never one past its leash from the throne. */
	private static @Nullable LivingEntity pick(ServerLevel level, Mob king, Vec3 throne) {
		LivingEntity best = null;
		double bestD = GUARD * GUARD;
		for (Player p : level.players()) {
			if (!p.isAlive() || p.isCreative() || p.isSpectator() || Downed.isDowned(p) || p.position().distanceToSqr(throne) > (LEASH + GUARD) * (LEASH + GUARD)) {
				continue;
			}
			double d = p.distanceToSqr(king);
			if (d < bestD) {
				best = p;
				bestD = d;
			}
		}
		return best;
	}

	/** Which move: the tearing off when there's a symbiote to tear, else one that reaches, by chance. */
	private static int choose(ServerLevel level, Mob king, Fight fight, LivingEntity target, double d) {
		Integer only = king.getAttached(ShellShadow.MOVE);
		if (only != null) {
			return only;
		}
		if (d <= RIP_REACH - 2.0 && king.getHealth() <= king.getMaxHealth() * RIPS_AT && target instanceof ServerPlayer player && WebSymbiote.isBonded(player)
			&& !player.hasAttached(HELD) && !KingsWhite.is(player) && !fight.torn.contains(player.getUUID())) {
			return RIP;
		}
		int[] moves = d <= CLOSE ? new int[] {DRAW, SLAM, SWORD, SWORD} : d <= SLAM_RADIUS + SLAM_AHEAD ? new int[] {SLAM, SWORD, SWORD, AXE}
			: d <= SPEAR_REACH ? new int[] {SPEAR, SPEAR, AXE, WHIP} : new int[] {WHIP};
		return moves[level.getRandom().nextInt(moves.length)];
	}

	/** From how near a move is made by something that knows no other (blocks). */
	private static double reach(int move) {
		return switch (move) {
			case SPEAR -> SPEAR_REACH - 2.0;
			case SWORD -> SWORD_REACH - 1.5;
			case AXE -> AXE_FROM - 3.0;
			case WHIP -> WHIP_REACH - 3.0;
			default -> SLAM_RADIUS + SLAM_AHEAD - 1.0;
		};
	}

	/** How long a move is drawn back (ticks). */
	private static int windup(int move) {
		return move == RIP ? RIP_TICKS : move == SWORD || move == AXE || move == WHIP ? DRAWS : WINDUP;
	}

	/** Turns the Living Blade into what the move wants, pouring up out of its shadow into its hand. */
	private static void draw(ServerLevel level, Mob king, String shape) {
		ItemStack blade = new ItemStack(ReefWorld.LIVING_BLADE);
		if (!shape.isEmpty()) {
			blade.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, JaymosPowers.id("living_blade_" + shape));
		}
		king.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, blade);
		king.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0.0F);
		MagicFx.pool(level, king.position().add(0.0, 0.05, 0.0), 3.0F, BLACK, DRAWS + 6);
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.HOSTILE, 2.0F, 0.5F);
	}

	/** A move drawn back: which one, and where it will land, marked in white. */
	private static void begin(ServerLevel level, Mob king, Fight fight, LivingEntity target) {
		double d = king.distanceTo(target);
		int move = choose(level, king, fight, target, d);
		fight.state = move;
		fight.stateTicks = 0;
		fight.struck.clear();
		king.getNavigation().stop();
		king.getLookControl().setLookAt(target);
		Vec3 flat = new Vec3(target.getX() - king.getX(), 0.0, target.getZ() - king.getZ());
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, king.getYRot()) : flat.normalize();
		Vec3 feet = king.position().add(0.0, 0.1, 0.0);
		switch (move) {
			case SLAM -> {
				fight.aim = king.position().add(flat.scale(SLAM_AHEAD));
				MagicFx.sigil(level, fight.aim.add(0.0, 0.05, 0.0), (float)SLAM_RADIUS, BONE_WHITE, WINDUP);
			}
			case SPEAR -> {
				fight.aim = flat;
				for (int i = 0; i < SPEARS; i++) {
					Vec3 line = spear(flat, i);
					MagicFx.stroke(level, feet, feet.add(line.scale(SPEAR_REACH)), (float)SPEAR_WIDTH, BONE_WHITE);
				}
			}
			case SWORD -> {
				draw(level, king, "");
				fight.aim = flat;
				Vec3 side = new Vec3(-flat.z, 0.0, flat.x);
				MagicFx.swing(level, feet, flat, side, SWORD_REACH, SWORD_ARC, 0.5F, BONE_WHITE, DRAWS);
				MagicFx.swing(level, feet, flat, side, SWORD_REACH * 0.5, SWORD_ARC, 0.3F, BONE_WHITE, DRAWS);
			}
			case AXE -> {
				draw(level, king, "axe");
				fight.aim = target.position();
				MagicFx.sigil(level, fight.aim.add(0.0, 0.05, 0.0), (float)AXE_RADIUS, BONE_WHITE, DRAWS);
			}
			case WHIP -> {
				draw(level, king, "whip");
				fight.aim = flat;
				MagicFx.stroke(level, feet, feet.add(flat.scale(WHIP_REACH)), (float)WHIP_WIDTH, BONE_WHITE);
			}
			case RIP -> {
				fight.aim = target.position();
				fight.torn.add(target.getUUID());
				king.setTarget(target);
				if (target instanceof ServerPlayer player) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.rip").withStyle(net.minecraft.ChatFormatting.DARK_RED));
				}
			}
			default -> {
				fight.aim = king.position();
				MagicFx.ring(level, feet, (float)DRAW_REACH, BONE_WHITE);
				MagicFx.ring(level, feet, (float)DRAW_RADIUS, BONE_WHITE);
			}
		}
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.8F, 0.9F);
	}

	/** Spear line {@code i} of the fan round {@code ahead}. */
	private static Vec3 spear(Vec3 ahead, int i) {
		double turn = Math.toRadians((i - (SPEARS - 1) / 2.0) * SPEAR_FAN);
		double c = Math.cos(turn), s = Math.sin(turn);
		return new Vec3(ahead.x * c - ahead.z * s, 0.0, ahead.x * s + ahead.z * c);
	}

	private static void move(ServerLevel level, Mob king, Fight fight) {
		Vec3 aim = fight.aim;
		if (aim == null) {
			ready(king, fight);
			return;
		}
		if (fight.stateTicks < windup(fight.state)) {
			if (fight.state == AXE && fight.stateTicks >= AXE_LEAPS) {
				// up, and down where it marked
				leap(king, fight, aim);
				return;
			}
			if (fight.state == RIP && !ripping(level, king, fight)) {
				return;
			}
			// drawn back: still, rearing, black welling off it
			king.getNavigation().stop();
			king.setDeltaMovement(0.0, king.getDeltaMovement().y, 0.0);
			if (fight.stateTicks % 4 == 0) {
				level.sendParticles(MagicFx.wisp(BLACK, 1.4F), king.getX(), king.getY() + king.getBbHeight(), king.getZ(), 5, 0.5, 0.3, 0.5, 0.04);
			}
			if (fight.state == DRAW && fight.stateTicks >= WINDUP / 2) {
				// the tendrils already have hold: everyone in reach is hauled in
				pull(level, king);
			}
			return;
		}
		switch (fight.state) {
			case SLAM -> {
				boolean hit = strike(level, king, fight, aim, SLAM_RADIUS, SLAM_DAMAGE, 0.5, 0.35);
				MagicFx.blast(level, aim.add(0.0, 0.3, 0.0), (float)SLAM_RADIUS, BLACK);
				level.playSound(null, aim.x, aim.y, aim.z, SoundEvents.WARDEN_ATTACK_IMPACT, SoundSource.HOSTILE, 2.5F, 0.5F);
				com.jaymospowers.core.Shakes.around(level, aim, 20.0, 1.0F);
				finish(level, king, fight, hit);
			}
			case SPEAR -> {
				Vec3 feet = king.position();
				boolean hit = false;
				for (int i = 0; i < SPEARS; i++) {
					Vec3 line = spear(aim, i);
					for (double t = 1.0; t <= SPEAR_REACH; t += 1.0) {
						Vec3 at = feet.add(line.scale(t));
						hit |= strike(level, king, fight, at, SPEAR_WIDTH, SPEAR_DAMAGE, 0.1, SPEAR_THROW);
						if ((int)t % 2 == 0) {
							level.sendParticles(MagicFx.spark(BONE_WHITE, 1.2F), at.x, at.y + 0.6, at.z, 3, 0.2, 0.4, 0.2, 0.02);
						}
					}
					MagicFx.stroke(level, feet.add(0.0, 0.4, 0.0), feet.add(line.scale(SPEAR_REACH)).add(0.0, 0.4, 0.0), (float)SPEAR_WIDTH, BLACK);
				}
				level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 2.0F, 0.6F);
				finish(level, king, fight, hit);
			}
			case SWORD -> {
				Vec3 at = king.position().add(0.0, 1.1, 0.0), side = new Vec3(-aim.z, 0.0, aim.x);
				boolean hit = false;
				for (int i = 0; i <= 6; i++) {
					double turn = Math.toRadians((i / 6.0 - 0.5) * SWORD_ARC);
					Vec3 way = aim.scale(Math.cos(turn)).add(side.scale(Math.sin(turn)));
					for (double t = 1.5; t <= SWORD_REACH; t += 1.6) {
						hit |= strike(level, king, fight, king.position().add(way.scale(t)), 1.6, SWORD_DAMAGE, 0.7, 0.25);
					}
				}
				MagicFx.swing(level, at, aim, side, SWORD_REACH * 0.8, SWORD_ARC, 1.4F, BLACK, 8);
				MagicFx.swing(level, at, aim, side, SWORD_REACH * 0.9, SWORD_ARC, 0.35F, 0xD91622, 8);
				king.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 2.2F, 0.5F);
				finish(level, king, fight, hit);
			}
			case AXE -> {
				king.setDeltaMovement(0.0, -0.6, 0.0);
				boolean hit = strike(level, king, fight, aim, AXE_RADIUS, AXE_DAMAGE, 0.6, 0.5);
				MagicFx.blast(level, aim.add(0.0, 0.3, 0.0), (float)AXE_RADIUS, BLACK);
				MagicFx.shardBurst(level, aim, 9, (float)AXE_RADIUS, 1.0F, BLACK, 26);
				king.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, aim.x, aim.y, aim.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 2.5F, 0.6F);
				com.jaymospowers.core.Shakes.around(level, aim, 26.0, 1.3F);
				finish(level, king, fight, hit);
			}
			case WHIP -> {
				Vec3 feet = king.position();
				boolean hit = false;
				for (double t = 1.5; t <= WHIP_REACH; t += 1.0) {
					// (it hauls: thrown towards him, not away)
					hit |= strike(level, king, fight, feet.add(aim.scale(t)), WHIP_WIDTH, WHIP_DAMAGE, -WHIP_HAUL, 0.32);
				}
				Vec3 hand = feet.add(0.0, king.getBbHeight() * 0.6, 0.0);
				MagicFx.stroke(level, hand, feet.add(aim.scale(WHIP_REACH)).add(0.0, 0.6, 0.0), new Vec3(0.0, 2.0, 0.0), 0.5F, 0xD91622, 9);
				MagicFx.stroke(level, hand, feet.add(aim.scale(WHIP_REACH)).add(0.0, 0.6, 0.0), new Vec3(0.0, 1.6, 0.0), 0.9F, BLACK, 9);
				king.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.HOSTILE, 2.0F, 0.6F);
				finish(level, king, fight, hit);
			}
			case RIP -> {
				if (king.getTarget() instanceof ServerPlayer player) {
					rip(level, king, player);
				}
				ready(king, fight);
			}
			default -> {
				strike(level, king, fight, king.position(), DRAW_RADIUS, DRAW_DAMAGE, 0.6, 0.3);
				MagicFx.ring(level, king.position().add(0.0, 0.8, 0.0), (float)DRAW_RADIUS, BLACK);
				level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.SLIME_ATTACK, SoundSource.HOSTILE, 2.0F, 0.4F);
				// (the draw that catches nobody leaves no opening: it is the one move it can throw safely)
				finish(level, king, fight, true);
			}
		}
	}

	/** The axe's leap: carried over to where it marked, up and down again. */
	private static void leap(Mob king, Fight fight, Vec3 aim) {
		int left = DRAWS - fight.stateTicks;
		Vec3 to = aim.subtract(king.position());
		king.getNavigation().stop();
		king.setDeltaMovement(to.x / Math.max(1, left), left > (DRAWS - AXE_LEAPS) / 2 ? 0.55 : -0.62, to.z / Math.max(1, left));
		king.needsSync = true;
		king.fallDistance = 0.0;
	}

	/** Drawing the symbiote out of its wearer; false when they got away from it. */
	private static boolean ripping(ServerLevel level, Mob king, Fight fight) {
		if (!(king.getTarget() instanceof ServerPlayer player) || !player.isAlive() || Downed.isDowned(player) || !WebSymbiote.isBonded(player) || player.distanceTo(king) > RIP_REACH || !king.hasLineOfSight(player)) {
			ready(king, fight);
			return false;
		}
		king.getLookControl().setLookAt(player);
		if (fight.stateTicks % 4 == 0) {
			Vec3 from = player.position().add(0.0, 1.1, 0.0), to = king.position().add(0.0, king.getBbHeight() * 0.6, 0.0);
			for (int i = 0; i < 3; i++) {
				MagicFx.stroke(level, from, to, new Vec3(level.getRandom().nextDouble() - 0.5, 0.8, level.getRandom().nextDouble() - 0.5).scale(1.6), 0.18F, BLACK, 6);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.2F, 0.4F);
			com.jaymospowers.core.Shakes.send(player, 0.4F);
		}
		return true;
	}

	/** Off it comes, and into him; a white one he turns where it is. */
	static void rip(ServerLevel level, Mob king, ServerPlayer player) {
		WebSymbioteState had = WebSymbiote.state(player);
		if (!had.bonded()) {
			return;
		}
		if (had.kind() == WebSymbioteStrain.WHITE) {
			KingsWhite.turn(level, king, player);
			return;
		}
		player.setAttached(HELD, had);
		WebSymbiote.withdraw(player).discard();
		player.hurtServer(level, level.damageSources().mobAttack(king), 6.0F);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.8, 0.4, 0.1);
		MagicFx.blast(level, player.position().add(0.0, 1.0, 0.0), 2.4F, BLACK);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 1.8F, 0.4F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.tug").withStyle(net.minecraft.ChatFormatting.DARK_RED));
		KingTug.begins(player, king);
	}

	/** Gives {@code player} back what he tore off them, as it was. */
	static void giveBack(ServerPlayer player) {
		WebSymbioteState had = player.removeAttached(HELD);
		if (had == null || !had.bonded() || WebSymbiote.isBonded(player)) {
			return;
		}
		WebSymbiote.bond(player, player.position(), had.kind());
		WebSymbiote.set(player, had);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.back").withStyle(net.minecraft.ChatFormatting.DARK_PURPLE));
	}

	/** Once a second: whoever he tore from has it back as soon as there's no King up near them, and the star's light goes out in its time. */
	private static void keep(ServerPlayer player) {
		if ((player.hasAttached(HELD) || player.hasAttached(KingsWhite.TURNED)) && player.isAlive()) {
			boolean near = false;
			for (Mob king : KINGS) {
				near |= !ShellShadow.is(king) && king.level() == player.level() && king.isAlive() && !king.isRemoved() && !Downed.isDowned(king) && king.distanceTo(player) < SEEN * 2.5;
			}
			if (!near) {
				giveBack(player);
				KingsWhite.loose(player);
			} else if (KingsWhite.is(player)) {
				KingsWhite.shows(player);
			}
		}
		Long until = player.getAttached(STARRED);
		if (until != null) {
			ServerLevel level = player.level();
			if (level.getGameTime() >= until || !player.isAlive()) {
				player.removeAttached(STARRED);
			} else {
				level.sendParticles(MagicFx.wisp(0xFFD070, 1.2F), player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.4, 0.7, 0.4, 0.03);
			}
		}
	}

	/** Whether he's lying open. */
	static boolean reeling(Mob king) {
		Fight fight = FIGHTS.get(king);
		return fight != null && fight.state == STAGGER;
	}

	static boolean starred(ServerPlayer player) {
		return StarHost.is(player) || player.getAttachedOrElse(STARRED, 0L) > player.level().getGameTime();
	}

	/** Somebody has gone down near him: the first of them in a fight gets up again with the star's light in them. */
	private static void light(ServerPlayer player) {
		ServerLevel level = player.level();
		for (Mob king : KINGS) {
			Fight fight = FIGHTS.get(king);
			if (fight == null || fight.lit || king.level() != level || !king.isAlive() || king.distanceTo(player) > SEEN) {
				continue;
			}
			fight.lit = true;
			player.setAttached(STARRED, level.getGameTime() + LIGHT_TICKS);
			// (in a moment: they're only just going down)
			RISING.put(player.getUUID(), 12);
			return;
		}
	}

	private static void rise(ServerLevel level, ServerPlayer player) {
		if (!player.isAlive() || player.isRemoved()) {
			return;
		}
		Downed.undo(level, player);
		player.setHealth(player.getMaxHealth());
		player.clearFire();
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, LIGHT_TICKS, 0, false, false));
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, LIGHT_TICKS, 1, false, false));
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.STRENGTH, LIGHT_TICKS, 1, false, false));
		player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.GLOWING, LIGHT_TICKS, 0, false, false));
		Vec3 at = player.position();
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 5.0F, 0xFFD070);
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), 9.0F, 0xFFF0C8);
		MagicFx.beam(level, com.jaymospowers.power.web.reef.ReefLand.belly(at) ? com.jaymospowers.power.web.reef.ReefLand.STAR : at.add(0.0, 40.0, 0.0), at, 0.6F, 0xFFD070, 30);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.0F, 1.2F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.starred").withStyle(net.minecraft.ChatFormatting.GOLD));
	}

	// ---- its plate ---------------------------------------------------------------------------------------------------

	private static boolean cracks(net.minecraft.world.damagesource.DamageSource source) {
		return source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) || source.is(net.minecraft.world.damagesource.DamageTypes.SONIC_BOOM)
			|| source.getEntity() instanceof ServerPlayer player && lit(player);
	}

	/** The plate splits and falls off it. */
	private static void crack(ServerLevel level, Mob king, Fight fight) {
		fight.bare = fight.frenzy ? PLATE_BACK_FRENZY : PLATE_BACK;
		if (!fight.plated) {
			return;
		}
		fight.plated = false;
		king.removeEffect(net.minecraft.world.effect.MobEffects.RESISTANCE);
		Vec3 at = king.position().add(0.0, king.getBbHeight() * 0.5, 0.0);
		MagicFx.shardBurst(level, at, 12, 3.0F, 0.8F, BLACK, 30);
		MagicFx.ring(level, at, 3.0F, 0xFFB060);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BREAK.value(), SoundSource.HOSTILE, 2.5F, 0.5F);
	}

	/** A loud noise at {@code pos}, heard {@code range} blocks off: his plate can't bear one. */
	static void heard(ServerLevel level, Vec3 pos, double range) {
		for (Mob king : new ArrayList<>(KINGS)) {
			Fight fight = FIGHTS.get(king);
			if (fight != null && fight.plated && king.level() == level && king.position().distanceToSqr(pos) <= range * range) {
				crack(level, king, fight);
			}
		}
	}

	/** Keeps the plate on, or off until it closes again; starlight and burning keep it open. */
	private static void plate(ServerLevel level, Mob king, Fight fight) {
		if (king.tickCount % 5 == 0) {
			boolean lit = king.isOnFire() || ReefWorld.is(level) && king.position().add(0.0, 2.0, 0.0).distanceTo(com.jaymospowers.power.web.reef.ReefLand.STAR) < STARLIT;
			for (ItemEntity piece : level.getEntitiesOfClass(ItemEntity.class, king.getBoundingBox().inflate(PIECE_NEAR), piece -> piece.getItem().is(com.jaymospowers.power.zfighter.fuel.PodFuel.STAR_PIECE))) {
				if (!lit && fight.plated) {
					piece.getItem().shrink(1);
					if (piece.getItem().isEmpty()) {
						piece.discard();
					}
					MagicFx.blast(level, piece.position(), 3.0F, 0xFFD070);
					lit = true;
				}
			}
			if (lit) {
				crack(level, king, fight);
			}
		}
		if (!fight.plated && --fight.bare <= 0 && fight.state != STAGGER) {
			fight.plated = true;
			MagicFx.ring(level, king.position().add(0.0, 1.0, 0.0), 2.2F, BLACK);
			level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.HOSTILE, 2.0F, 0.5F);
		}
		if (fight.plated && king.tickCount % 20 == 0) {
			king.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 60, PLATE, false, false));
		}
		if (fight.bar != null) {
			fight.bar.setColor(fight.plated ? BossEvent.BossBarColor.WHITE : BossEvent.BossBarColor.RED);
		}
	}

	/** The great drake he's on has been hurt. */
	static void mountHurt(GreatDrake drake, float taken) {
		for (Fight fight : FIGHTS.values()) {
			if (fight.state == RIDE && fight.ride.drake == drake) {
				fight.ride.hurt += taken;
			}
		}
	}

	/** Everyone within the draw's reach is hauled towards it. */
	private static void pull(ServerLevel level, Mob king) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, king.getBoundingBox().inflate(DRAW_REACH),
			e -> e != king && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
			Vec3 in = king.position().subtract(e.position()).multiply(1.0, 0.0, 1.0);
			if (in.lengthSqr() > DRAW_RADIUS * DRAW_RADIUS * 0.25 && in.lengthSqr() <= DRAW_REACH * DRAW_REACH) {
				Vec3 pull = in.normalize().scale(DRAW_PULL * 0.25);
				com.jaymospowers.core.Tug.draw(e, new Vec3(pull.x, 0.02, pull.z));
			}
		}
	}

	/** Everyone within {@code radius} of {@code at} not struck yet this move takes the blow; whether anyone did. */
	private static boolean strike(ServerLevel level, Mob king, Fight fight, Vec3 at, double radius, float damage, double throwOut, double throwUp) {
		boolean any = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(BlockPos.containing(at)).inflate(radius + 1.0),
			e -> e != king && e.isAlive() && !fight.struck.contains(e.getId()) && e.position().distanceToSqr(at) <= radius * radius)) {
			if (e instanceof Player p && (p.isCreative() || p.isSpectator())) {
				continue;
			}
			fight.struck.add(e.getId());
			e.hurtServer(level, level.damageSources().mobAttack(king), damage * ShellShadow.share(king));
			Vec3 away = e.position().subtract(king.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(throwOut);
			e.push(away.x, throwUp, away.z);
			e.needsSync = true;
			any = true;
		}
		return any;
	}

	private static void finish(ServerLevel level, Mob king, Fight fight, boolean hit) {
		if (!hit) {
			stagger(level, king, fight);
			return;
		}
		ready(king, fight);
		if (fight.frenzy && level.getRandom().nextFloat() < CHAIN_CHANCE) {
			fight.nextMove = 1;
		}
	}

	private static void ready(Mob king, Fight fight) {
		fight.state = READY;
		fight.stateTicks = 0;
		fight.aim = null;
		fight.nextMove = Math.round(COOLDOWN * (fight.frenzy ? FRENZY_COOLDOWN : 1.0F));
	}

	static void stagger(ServerLevel level, Mob king, @Nullable Fight fight) {
		if (fight == null) {
			fight = FIGHTS.get(king);
			if (fight == null) {
				return;
			}
		}
		fight.state = STAGGER;
		fight.stateTicks = 0;
		fight.aim = null;
		king.getNavigation().stop();
		king.setNoAi(true);
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 2.5F, 0.5F);
		level.sendParticles(MagicFx.wisp(0xFFE070, 1.0F), king.getX(), king.getEyeY() + 0.5, king.getZ(), 12, 0.5, 0.2, 0.5, 0.05);
	}

	/** The black cut of a woken Living Blade has gone through him: his plate splits. */
	static void split(ServerLevel level, Mob king) {
		Fight fight = FIGHTS.get(king);
		if (fight != null) {
			crack(level, king, fight);
		}
	}

	/** The anti's pale wash reached it: it reels (it can't be torn out of a body it has worn this long). */
	static void washed(ServerLevel level, Mob king) {
		stagger(level, king, null);
	}

	/** Downed: the black leaves the body, its blade falls at its feet, and it rests before it rises again. */
	private static void beaten(ServerLevel level, Mob king, Fight fight) {
		KINGS.remove(king);
		FIGHTS.remove(king);
		if (fight.bar != null) {
			fight.bar.removeAllPlayers();
		}
		if (ShellShadow.is(king)) {
			ShellShadow.beaten(level, king);
			return;
		}
		fight.ride.end(king);
		Pallbearer.over(level);
		king.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		for (ServerPlayer player : level.players()) {
			giveBack(player);
			KingsWhite.loose(player);
		}
		for (UUID id : fight.bled) {
			if (level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer player) {
				AllBlack.win(player);
			}
		}
		king.removeAttached(KING);
		king.removeAttached(WINGED);
		king.setNoAi(false);
		// (what was taken off him was for this fight)
		level.getServer().overworld().removeAttached(Taken.LOOSED);
		ReefWorld.kingBeaten(level);
		if (Unburied.cut(level.getServer())) {
			// (nothing stands him up any more; his blade goes with his place)
			Unburied.dies(level, king, Unburied.beater(level, king));
			return;
		}
		if (KingSeized.can(level)) {
			// (he can't stand, and he can be taken hold of)
			KingSeized.kneel(level, king);
		} else {
			if (WebInhabit.isHost(king)) {
				WebInhabit.loosen(level, king);
			}
			BlackShell.beaten(level);
		}
		ItemEntity blade = new ItemEntity(level, king.getX(), king.getY() + 0.5, king.getZ(), new ItemStack(ReefWorld.LIVING_BLADE));
		blade.setDefaultPickUpDelay();
		level.addFreshEntity(blade);
		MagicFx.blast(level, king.position().add(0.0, 1.0, 0.0), 4.0F, BLACK);
		level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.HOSTILE, 2.5F, 0.8F);
	}

	private static void bar(ServerLevel level, Mob king, Fight fight) {
		if (fight.bar == null) {
			fight.bar = new ServerBossEvent(king.getUUID(), Component.translatable(ShellShadow.is(king) ? "boss.jaymospowers.reef_king.shadow" : "boss.jaymospowers.reef_king"), BossEvent.BossBarColor.WHITE,
				BossEvent.BossBarOverlay.NOTCHED_10);
		}
		fight.bar.setProgress(Math.max(0.0F, king.getHealth() / king.getMaxHealth()));
		if (king.tickCount % 10 != 0) {
			return;
		}
		com.jaymospowers.core.BossBars.prune(fight.bar, level);
		for (ServerPlayer player : level.players()) {
			boolean near = player.distanceToSqr(king) <= SEEN * SEEN;
			if (near && !fight.bar.getPlayers().contains(player)) {
				fight.bar.addPlayer(player);
			} else if (!near && fight.bar.getPlayers().contains(player)) {
				fight.bar.removePlayer(player);
			}
		}
	}
}
