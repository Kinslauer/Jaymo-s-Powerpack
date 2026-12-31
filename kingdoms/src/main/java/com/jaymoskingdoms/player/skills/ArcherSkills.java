package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.night.vampires.NightGifts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The archer crossroads' skills on the RPG Series' skill bar (RPG classes patch 5, docs/RpgClasses-Plan.md "rpg-classes-5"). Like
 * the Brute's ({@link BruteSkills}) and the Way of Force's ({@link ForceSkills}), each is a perk of the Ranger's tree under its way
 * ({@link ArcherWays}) that, once learned, puts its skill on the bar: one more spell source ({@code jaymoskingdoms:arch_<skill>},
 * delivered here), shown only with a bow or crossbow in hand. Every arrow loosed is a real arrow out of the quiver (Andy's rule:
 * every shot spends real arrows or real items; nothing conjures an arrow), and a skill with nothing to shoot is refused.
 * <p>
 * Most are <b>readied shots</b>: pressed, the next arrow you loose from the bow carries it (for {@link #READY_TICKS}; another
 * readied shot takes its place). The rest go at once.
 * <ul>
 * <li><b>Ricochet</b> (A2, bounty hunter, readied): the arrow, striking a foe, flies on to the next foe within
 * {@link #RICOCHET_REACH} blocks, up to {@link #RICOCHET_BOUNCES} times. It is the same arrow going on, not a new one.</li>
 * <li><b>Crippling Shot</b> (A3, readied): as it leaves the string you spring back about {@link #SPRING_BLOCKS} blocks; the foe it
 * strikes is slowed ({@link #CRIPPLE_TICKS}).</li>
 * <li><b>Vanish</b> (A5): two decoys ({@link ArcherKit.Decoy}) stand where you were, and you are gone from sight for
 * {@link #VANISH_TICKS}: what was after you goes for the decoys, and a decoy bursts in a choking puff when a foe reaches it.</li>
 * <li><b>Volley</b> (A8, frost tracker): up to {@link #VOLLEY_ARROWS} arrows in a fan, spending one arrow for each one loosed.</li>
 * <li><b>Ice Burst</b> (A10): a burst of cold round you: foes within {@link #BURST_REACH} blocks are slowed and chilled, friends
 * quickened. A magic ring and snow, nothing thrown.</li>
 * <li><b>Double Nock</b> (A11, war bowman, readied): two arrows leave the string together, spending two.</li>
 * <li><b>Fire Arrow</b> (A12, readied): the arrow burns and bursts where it lands, harming and lighting what is near and setting
 * real fire to the ground round it, so it feeds a forest fire as any fire does (and a settlement turns out for it,
 * {@link Firefighting}).</li>
 * <li><b>Pinning Shot</b> (A14, readied): the foe it strikes is pinned to the ground for {@link #PIN_TICKS}, by the Ranger's own
 * leg pins ({@link ClassPerks#legPin}).</li>
 * <li><b>Line of Fire</b> (A15, readied): a burning bolt that sets the ground alight along its flight, up to {@link #LINE_FIRES}
 * fires.</li>
 * <li><b>Powder Keg</b> (A15): a keg of the sappers' powder (a block of TNT out of your pack, as the {@link Sappers}' kegs are)
 * set on the ground before you; it bursts when a foe comes within {@link #KEG_TRIGGER} blocks or something strikes it (an arrow
 * in it, a blow on it). Fire, a spark or another blast sets it off the same way, as a keg and not as loose TNT
 * ({@code ArcherKegMixin}), so it never breaks the ground and never sets off another keg. Its archer leaving the game takes
 * their kegs back up; a keg whose ground is unloaded is just their block of TNT again.</li>
 * </ul>
 * Fire is set and kegs are laid only where the archer may build ({@code mayInteract}: spawn protection, adventure mode).
 * The skills need no words and no free hand ({@link SpellParts#engineBlocked}), but a body held fast, netted, bound or down can't
 * draw.
 */
public final class ArcherSkills {
	/** A readied shot waits this long for the bow (ticks). */
	static final int READY_TICKS = 20 * 15;
	/** Ricochet: the bounces, how far it looks for the next foe (blocks), and the arrow's speed on the bounce (blocks a tick). */
	static final int RICOCHET_BOUNCES = 3;
	static final double RICOCHET_REACH = 8.0;
	static final float RICOCHET_SPEED = 2.2F;
	/** Crippling Shot: the spring's push back and up (blocks a tick: about {@link #SPRING_BLOCKS} blocks), and the slow it lays. */
	static final double SPRING_BACK = 0.8, SPRING_UP = 0.42, SPRING_BLOCKS = 4.0;
	static final int CRIPPLE_TICKS = 20 * 4, CRIPPLE_LEVEL = 1;
	/** Vanish: how long you are unseen (ticks), how far the decoys stand from you (blocks), and how far off foes are turned to them. */
	static final int VANISH_TICKS = 60;
	static final double DECOY_SIDE = 1.5, VANISH_REACH = 32.0;
	/** Volley: the most arrows, the fan's step between them (degrees), and their speed (a full draw's). */
	static final int VOLLEY_ARROWS = 5;
	static final float VOLLEY_STEP = 6.0F, SHOT_SPEED = 3.0F;
	/** Ice Burst: its reach (blocks), and the slow and quickening it lays (ticks, level). */
	static final double BURST_REACH = 5.0;
	static final int BURST_SLOW_TICKS = 20 * 5, BURST_SLOW_LEVEL = 1, BURST_SPEED_TICKS = 20 * 5, BURST_SPEED_LEVEL = 0;
	/** Double Nock: the second arrow's angle off the first (degrees). */
	static final float NOCK_ANGLE = 3.0F;
	/** Fire Arrow: how long it burns (seconds), its burst's reach (blocks), harm and the burn it lays (seconds), and the fires it sets. */
	static final float FIRE_SECONDS = 100.0F, FIRE_HARM = 4.0F, FIRE_BURN = 4.0F;
	static final double FIRE_REACH = 2.5;
	static final int FIRE_BLOCKS = 6, FIRE_SPREAD = 2;
	/** Pinning Shot: how long the foe is rooted (ticks). */
	static final int PIN_TICKS = 60;
	/** Line of Fire: the most fires it sets, and how far below the arrow it finds the ground (blocks). */
	static final int LINE_FIRES = 14, LINE_DROP = 3;
	/** Powder Keg: how far before you it is set (blocks), how near a foe sets it off (blocks), its blast, the wait before it is armed (ticks), and the most one archer keeps set. */
	static final double KEG_REACH = 4.0, KEG_TRIGGER = 2.0;
	static final float KEG_POWER = 3.0F;
	static final int KEG_ARM = 20, KEG_MOST = 3;
	/** The tag on every arrow already seen leaving a bow (it is saved, so an arrow coming back with its chunk isn't a fresh shot). */
	static final String SEEN_TAG = "jaymoskingdoms.archer_seen";

	/** The bar's spells: {@code jaymoskingdoms:arch_<skill>}. */
	static final String PREFIX = "arch_";
	public static final String RICOCHET = "ricochet", CRIPPLE = "crippling_shot", VANISH = "vanish", VOLLEY = "volley", ICE_BURST = "ice_burst",
		DOUBLE_NOCK = "double_nock", FIRE_ARROW = "fire_arrow", PIN_SHOT = "pinning_shot", LINE_OF_FIRE = "line_of_fire", POWDER_KEG = "powder_keg";
	static final List<String> SKILLS = List.of(RICOCHET, CRIPPLE, VANISH, VOLLEY, ICE_BURST, DOUBLE_NOCK, FIRE_ARROW, PIN_SHOT, LINE_OF_FIRE,
		POWDER_KEG);
	/** The readied shots (the rest go at once). */
	static final Set<String> READIED = Set.of(RICOCHET, CRIPPLE, DOUBLE_NOCK, FIRE_ARROW, PIN_SHOT, LINE_OF_FIRE);
	/** The source's name in Spell Engine's list, and the custom delivery every skill names. */
	static final String SOURCE = "jaymoskingdoms_archer";
	static final Identifier HANDLER = JaymosKingdoms.id("archer_skill");
	/** The fire's orange. */
	static final int FIRE = 0xE87A2A;
	/** Line of Fire: no fire is set this near the archer (blocks), so a weak draw doesn't light their own feet. */
	static final double LINE_CLEAR = 3.0;

	/** A readied shot: which, until when (game time). */
	private record Ready(String skill, long until) {
	}

	/** An arrow in flight carrying a skill: which, whose, the bounces it has made and the foes it struck, where it was, the fires it set. */
	private static final class Shot {
		final String skill;
		final UUID by;
		int bounces;
		final Set<UUID> struck = new HashSet<>();
		@Nullable Vec3 last;
		int fires;
		@Nullable BlockPos lastFire;

		Shot(String skill, UUID by) {
			this.skill = skill;
			this.by = by;
		}
	}

	/** A powder keg set: where, whose, when it is armed (game time), whether it cost nothing (creative), and whether it was set off. */
	private static final class Keg {
		final ServerLevel level;
		final BlockPos pos;
		final UUID by;
		final long armed;
		final boolean free;
		/** Lit, blown or struck: it bursts on the next tick, whatever is left of its block. */
		boolean due;

		Keg(ServerLevel level, BlockPos pos, UUID by, long armed, boolean free) {
			this.level = level;
			this.pos = pos;
			this.by = by;
			this.armed = armed;
			this.free = free;
		}
	}

	private static final Map<UUID, Ready> READY = new HashMap<>();
	private static final Map<AbstractArrow, Shot> SHOTS = new HashMap<>();
	private static final Map<UUID, Long> VANISHED = new HashMap<>();
	private static final List<Keg> KEGS = new ArrayList<>();
	private ArcherSkills() {
	}

	/** From {@link ArcherWays#register}. */
	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ArcherSkills::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			READY.remove(handler.player.getUUID());
			VANISHED.remove(handler.player.getUUID());
			// (before the player is saved) their kegs are taken back up
			takeUp(handler.player);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			READY.clear();
			SHOTS.clear();
			VANISHED.clear();
			KEGS.clear();
		});
		// a blow on a set keg sets it off
		AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
			if (world instanceof ServerLevel level && !KEGS.isEmpty()) {
				for (Keg keg : List.copyOf(KEGS)) {
					if (keg.level == level && keg.pos.equals(pos)) {
						burst(keg);
						return InteractionResult.SUCCESS;
					}
				}
			}
			return InteractionResult.PASS;
		});
		if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
			Hooks.init();
		}
	}

	// ---- the bar ----------------------------------------------------------------------------------------------------------

	/** The skill a spell id stands for ({@code jaymoskingdoms:arch_<skill>}), or null. */
	static @Nullable String skillOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(PREFIX.length());
		return SKILLS.contains(name) ? name : null;
	}

	/** Whether {@code spell} is one of the archer's skills (no words or free hand asked, {@link SpellParts#engineBlocked}). */
	public static boolean ours(@Nullable Identifier spell) {
		return skillOf(spell) != null;
	}

	/** The tree perk that teaches {@code skill}. */
	public static String nodeOf(String skill) {
		return "ranger_" + skill;
	}

	/** Whether {@code stack} is a bow or a crossbow (anything that looses ammunition). */
	static boolean bow(ItemStack stack) {
		return stack.getItem() instanceof ProjectileWeaponItem;
	}

	/** The skills on {@code player}'s bar (both sides): each one learned, while a bow or crossbow is in hand. */
	public static List<String> spells(Player player) {
		List<String> out = new ArrayList<>();
		if (ArcherWays.way(player) == null || !bow(player.getMainHandItem())) {
			return out;
		}
		for (String skill : SKILLS) {
			if (ArcherWays.has(player, nodeOf(skill))) {
				out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + skill);
			}
		}
		return out;
	}

	/** Casts {@code skill}: false when it can't go (the bar's wait doesn't start). */
	static boolean cast(ServerPlayer archer, String skill) {
		if (!ArcherWays.has(archer, nodeOf(skill)) || !archer.isAlive() || !(archer.level() instanceof ServerLevel level)) {
			return false;
		}
		ItemStack weapon = archer.getMainHandItem();
		if (!bow(weapon)) {
			archer.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.archer.bow"));
			return false;
		}
		if (READIED.contains(skill)) {
			if (ammo(archer, weapon).isEmpty()) {
				archer.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.archer.no_arrows"));
				return false;
			}
			READY.put(archer.getUUID(), new Ready(skill, level.getGameTime() + READY_TICKS));
			archer.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.archer.readied",
				Component.translatable("spell.jaymoskingdoms." + PREFIX + skill + ".name")));
			level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.7F, 1.2F);
			return true;
		}
		return switch (skill) {
			case VANISH -> vanish(level, archer);
			case VOLLEY -> volley(level, archer, weapon);
			case ICE_BURST -> iceBurst(level, archer);
			default -> powderKeg(level, archer);
		};
	}

	// ---- arrows: finding, spending, loosing ---------------------------------------------------------------------------------

	/** Whether {@code arrow} left a bow or a crossbow. */
	static boolean bowShot(AbstractArrow arrow) {
		ItemStack weapon = arrow.getWeaponItem();
		return weapon != null && (weapon.getItem() instanceof BowItem || weapon.getItem() instanceof CrossbowItem);
	}

	/** The arrows {@code archer} would shoot from {@code weapon} (the quiver, the off hand, the pack), or empty: never fireworks. */
	static ItemStack ammo(ServerPlayer archer, ItemStack weapon) {
		ItemStack ammo = archer.getProjectile(weapon);
		return ammo.getItem() instanceof ArrowItem ? ammo : ItemStack.EMPTY;
	}

	/**
	 * One real arrow taken out of {@code archer}'s ammunition and loosed along {@code dir} at {@code speed}, marked as seen so it
	 * isn't taken for a fresh bow shot; null when there is none left. Only a creative player's arrows cost nothing (as a bow's).
	 */
	static @Nullable AbstractArrow loose(ServerLevel level, ServerPlayer archer, ItemStack weapon, Vec3 from, Vec3 dir, float speed, boolean crit) {
		ItemStack ammo = ammo(archer, weapon);
		if (ammo.isEmpty()) {
			return null;
		}
		boolean free = archer.hasInfiniteMaterials();
		ItemStack one = free ? ammo.copyWithCount(1) : ammo.split(1);
		AbstractArrow arrow = ((ArrowItem) one.getItem()).createArrow(level, one, archer, weapon);
		if (free) {
			arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
		}
		arrow.setPos(from.x, from.y, from.z);
		arrow.shoot(dir.x, dir.y, dir.z, speed, 0.0F);
		arrow.setCritArrow(crit);
		arrow.addTag(SEEN_TAG);
		level.addFreshEntity(arrow);
		return arrow;
	}

	/** {@code dir} turned by {@code degrees} about the up axis. */
	private static Vec3 turn(Vec3 dir, float degrees) {
		return dir.yRot((float) Math.toRadians(degrees));
	}

	/** A shot of {@code archer}'s has just left the bow (from {@link ArcherWays}): a readied skill goes with it. */
	static void loosed(ServerLevel level, ServerPlayer archer, AbstractArrow arrow) {
		Ready ready = READY.remove(archer.getUUID());
		if (ready == null || ready.until < level.getGameTime() || !ArcherWays.has(archer, nodeOf(ready.skill))) {
			return;
		}
		switch (ready.skill) {
			case CRIPPLE -> {
				// the string's kick: a spring back off it
				Vec3 back = archer.getLookAngle().multiply(-1.0, 0.0, -1.0);
				if (back.lengthSqr() > 1.0E-4) {
					back = back.normalize().scale(SPRING_BACK);
					NightGifts.push(archer, new Vec3(back.x, SPRING_UP, back.z));
					NightGifts.fallsSoftly(archer);
				}
				level.sendParticles(ParticleTypes.CLOUD, archer.getX(), archer.getY(0.1), archer.getZ(), 6, 0.3, 0.05, 0.3, 0.02);
			}
			case DOUBLE_NOCK -> {
				ItemStack weapon = arrow.getWeaponItem() == null ? archer.getMainHandItem() : arrow.getWeaponItem();
				Vec3 v = arrow.getDeltaMovement();
				double speed = v.length();
				if (speed > 0.1) {
					loose(level, archer, weapon, arrow.position(), turn(v.normalize(), NOCK_ANGLE), (float) speed, arrow.isCritArrow());
				}
				return;
			}
			case FIRE_ARROW, LINE_OF_FIRE -> arrow.igniteForSeconds(FIRE_SECONDS);
			case PIN_SHOT -> arrow.addTag(ClassPerks.LEG_PIN_TAG);
			default -> {
			}
		}
		SHOTS.put(arrow, new Shot(ready.skill, archer.getUUID()));
	}

	/**
	 * An arrow of {@code archer}'s struck {@code foe} (a blow that landed, or one that killed; from {@link ArcherWays}): what its
	 * skill does there.
	 */
	static void struck(ServerLevel level, ServerPlayer archer, LivingEntity foe, AbstractArrow arrow, float harm) {
		Shot shot = SHOTS.remove(arrow);
		if (shot == null) {
			return;
		}
		shot.struck.add(foe.getUUID());
		switch (shot.skill) {
			case RICOCHET -> ricochet(level, archer, foe, arrow, shot);
			case CRIPPLE -> foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CRIPPLE_TICKS, CRIPPLE_LEVEL), archer);
			case FIRE_ARROW -> fireBurst(level, archer, foe.getBoundingBox().getCenter(), arrow);
			case PIN_SHOT -> {
				ClassPerks.legPin(foe, level.getGameTime() + PIN_TICKS);
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.8F, 0.6F);
				level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY(0.1), foe.getZ(), 8, 0.2, 0.05, 0.2, 0.1);
			}
			default -> {
			}
		}
	}

	/** The arrow flies on from {@code foe} to the nearest foe it hasn't struck, the same arrow (the one that struck is gone). */
	private static void ricochet(ServerLevel level, ServerPlayer archer, LivingEntity foe, AbstractArrow arrow, Shot shot) {
		if (shot.bounces >= RICOCHET_BOUNCES || !(arrow.getPickupItemStackOrigin().getItem() instanceof ArrowItem kind)) {
			return;
		}
		LivingEntity next = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : CombatArts.foes(level, archer, foe.getBoundingBox().inflate(RICOCHET_REACH))) {
			double d = e.distanceToSqr(foe);
			if (e != foe && !shot.struck.contains(e.getUUID()) && d < best && foe.hasLineOfSight(e)) {
				best = d;
				next = e;
			}
		}
		if (next == null) {
			return;
		}
		Vec3 dir = next.getBoundingBox().getCenter().subtract(foe.getBoundingBox().getCenter()).normalize();
		Vec3 from = foe.getBoundingBox().getCenter().add(dir.scale(foe.getBbWidth() * 0.5 + 0.6));
		ItemStack weapon = arrow.getWeaponItem() == null ? ItemStack.EMPTY : arrow.getWeaponItem();
		AbstractArrow on = kind.createArrow(level, arrow.getPickupItemStackOrigin().copyWithCount(1), archer, weapon);
		on.pickup = arrow.pickup;
		on.setPos(from.x, from.y, from.z);
		on.shoot(dir.x, dir.y + 0.05, dir.z, RICOCHET_SPEED, 0.0F);
		on.setCritArrow(arrow.isCritArrow());
		on.addTag(SEEN_TAG);
		level.addFreshEntity(on);
		// the one that struck goes no further (a piercing one would fly on as well: two arrows out of one)
		arrow.discard();
		shot.bounces++;
		shot.last = null;
		SHOTS.put(on, shot);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.ARROW_HIT, SoundSource.PLAYERS, 0.7F, 1.6F);
		level.sendParticles(ParticleTypes.CRIT, from.x, from.y, from.z, 6, 0.1, 0.1, 0.1, 0.2);
	}

	// ---- fire ------------------------------------------------------------------------------------------------------------

	/**
	 * Sets {@code pos} alight if fire can stand there and {@code archer} may change it (an ordinary fire, which spreads and is
	 * fought as any).
	 */
	private static boolean light(ServerLevel level, ServerPlayer archer, BlockPos pos) {
		if (level.getBlockState(pos).isAir() && mayChange(level, archer, pos) && BaseFireBlock.canBePlacedAt(level, pos, Direction.NORTH)) {
			level.setBlock(pos, BaseFireBlock.getState(level, pos), Block.UPDATE_ALL);
			return true;
		}
		return false;
	}

	/** The fire arrow bursts at {@code at}: harm and burning to the foes near, and fire set on the ground round it. */
	private static void fireBurst(ServerLevel level, ServerPlayer archer, Vec3 at, AbstractArrow arrow) {
		for (LivingEntity foe : CombatArts.foes(level, archer, new AABB(at, at).inflate(FIRE_REACH))) {
			if (foe.position().distanceTo(at) <= FIRE_REACH + foe.getBbWidth()) {
				foe.hurtServer(level, level.damageSources().explosion(arrow, archer), FIRE_HARM);
				foe.igniteForSeconds(FIRE_BURN);
			}
		}
		BlockPos centre = BlockPos.containing(at);
		net.minecraft.util.RandomSource random = level.getRandom();
		int set = 0;
		for (int tries = 0; tries < FIRE_BLOCKS * 4 && set < FIRE_BLOCKS; tries++) {
			BlockPos p = centre.offset(random.nextInt(FIRE_SPREAD * 2 + 1) - FIRE_SPREAD, random.nextInt(3) - 1,
				random.nextInt(FIRE_SPREAD * 2 + 1) - FIRE_SPREAD);
			if (light(level, archer, p)) {
				set++;
			}
		}
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 30, 0.6, 0.4, 0.6, 0.06);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 8, 0.5, 0.3, 0.5, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** Whether {@code archer} may change the world at {@code pos} (spawn protection, adventure mode), as the bolt arts ask. */
	private static boolean mayChange(ServerLevel level, ServerPlayer archer, BlockPos pos) {
		return archer.mayBuild() && level.mayInteract(archer, pos);
	}

	/** One tick of a line of fire in flight: the ground under it catches (none while its archer is away). */
	private static void lineOfFire(ServerLevel level, @Nullable ServerPlayer archer, AbstractArrow arrow, Shot shot) {
		if (shot.fires >= LINE_FIRES || archer == null || archer.level() != level || arrow.distanceToSqr(archer) < LINE_CLEAR * LINE_CLEAR) {
			return;
		}
		BlockPos at = arrow.blockPosition();
		for (int down = 0; down <= LINE_DROP; down++) {
			BlockPos p = at.below(down);
			if (!level.getBlockState(p).isAir()) {
				BlockPos fire = p.above();
				if (!fire.equals(shot.lastFire) && light(level, archer, fire)) {
					shot.fires++;
					shot.lastFire = fire;
				}
				return;
			}
		}
	}

	// ---- Vanish and the decoys ---------------------------------------------------------------------------------------------

	private static boolean vanish(ServerLevel level, ServerPlayer archer) {
		Vec3 side = archer.getLookAngle().multiply(1.0, 0.0, 1.0);
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize().yRot((float) (Math.PI / 2));
		for (int s = -1; s <= 1; s += 2) {
			Vec3 at = archer.position().add(side.scale(s * DECOY_SIDE));
			ArcherKit.Decoy decoy = ArcherKit.DECOY.create(level, EntitySpawnReason.TRIGGERED);
			if (decoy == null) {
				continue;
			}
			if (!level.noCollision(decoy.getType().getSpawnAABB(at.x, at.y, at.z))) {
				// no room at the side: where you stood
				at = archer.position();
			}
			decoy.snapTo(at.x, at.y, at.z, archer.getYRot(), 0.0F);
			decoy.dress(archer.getUUID());
			level.addFreshEntity(decoy);
		}
		archer.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, VANISH_TICKS, 0, false, false, true));
		VANISHED.put(archer.getUUID(), level.getGameTime() + VANISH_TICKS);
		turnAway(level, archer);
		level.sendParticles(ParticleTypes.POOF, archer.getX(), archer.getY(0.5), archer.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
		level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	/** Everything after an unseen {@code archer} goes for the nearest of their decoys, or loses them. */
	private static void turnAway(ServerLevel level, ServerPlayer archer) {
		List<ArcherKit.Decoy> decoys = level.getEntitiesOfClass(ArcherKit.Decoy.class, archer.getBoundingBox().inflate(VANISH_REACH),
			d -> d.isAlive() && archer.getUUID().equals(d.owner()));
		for (Mob mob : level.getEntitiesOfClass(Mob.class, archer.getBoundingBox().inflate(VANISH_REACH), m -> m.getTarget() == archer)) {
			ArcherKit.Decoy near = null;
			for (ArcherKit.Decoy d : decoys) {
				if (near == null || d.distanceToSqr(mob) < near.distanceToSqr(mob)) {
					near = d;
				}
			}
			mob.setTarget(near);
		}
	}

	// ---- Volley ------------------------------------------------------------------------------------------------------------

	private static boolean volley(ServerLevel level, ServerPlayer archer, ItemStack weapon) {
		Vec3 look = archer.getLookAngle();
		Vec3 from = archer.getEyePosition().add(0.0, -0.1, 0.0);
		int loosed = 0;
		for (int i = 0; i < VOLLEY_ARROWS; i++) {
			// out from the middle: 0, +1, -1, +2, -2 steps
			int step = (i + 1) / 2 * (i % 2 == 0 ? -1 : 1);
			if (loose(level, archer, weapon, from, turn(look, step * VOLLEY_STEP), SHOT_SPEED, true) == null) {
				break;
			}
			loosed++;
		}
		if (loosed == 0) {
			archer.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.archer.no_arrows"));
			return false;
		}
		archer.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F, 0.9F);
		level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.8F, 1.2F);
		return true;
	}

	// ---- Ice Burst -------------------------------------------------------------------------------------------------------

	private static boolean iceBurst(ServerLevel level, ServerPlayer archer) {
		AABB box = archer.getBoundingBox().inflate(BURST_REACH);
		for (LivingEntity foe : CombatArts.foes(level, archer, box)) {
			if (foe.distanceTo(archer) <= BURST_REACH) {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BURST_SLOW_TICKS, BURST_SLOW_LEVEL), archer);
				ArcherWays.chill(level, archer, foe, 1);
			}
		}
		for (LivingEntity friend : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && (e == archer || ArtKeys.friend(archer, e)))) {
			if (friend.distanceTo(archer) <= BURST_REACH) {
				friend.addEffect(new MobEffectInstance(MobEffects.SPEED, BURST_SPEED_TICKS, BURST_SPEED_LEVEL), archer);
			}
		}
		Fx.ring(level, archer.position().add(0.0, 0.1, 0.0), (float) BURST_REACH, ArcherWays.FROST);
		Fx.blast(level, archer.position().add(0.0, 1.0, 0.0), 1.2F, ArcherWays.FROST);
		level.sendParticles(ParticleTypes.SNOWFLAKE, archer.getX(), archer.getY(0.5), archer.getZ(), 60, BURST_REACH * 0.5, 0.5, BURST_REACH * 0.5, 0.05);
		level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.POWDER_SNOW_BREAK, SoundSource.PLAYERS, 1.0F, 0.8F);
		level.playSound(null, archer.getX(), archer.getY(), archer.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.5F, 1.4F);
		return true;
	}

	// ---- Powder Keg --------------------------------------------------------------------------------------------------------

	/** Takes one block of TNT (a powder keg) out of {@code archer}'s pack: false with none (a creative player needs none). */
	private static boolean takeKeg(ServerPlayer archer) {
		if (archer.hasInfiniteMaterials()) {
			return true;
		}
		var inv = archer.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (stack.is(Items.TNT)) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	private static boolean powderKeg(ServerLevel level, ServerPlayer archer) {
		BlockHitResult hit = ArtKeys.block(archer, KEG_REACH);
		BlockPos pos = hit != null && hit.getDirection() == Direction.UP ? hit.getBlockPos().above() : archer.blockPosition();
		if (!level.getBlockState(pos).canBeReplaced() || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
			|| !mayChange(level, archer, pos)) {
			ArtKeys.refuse(archer, "no_room");
			return false;
		}
		boolean free = archer.hasInfiniteMaterials();
		if (!takeKeg(archer)) {
			archer.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.archer.no_keg"));
			return false;
		}
		long mine = KEGS.stream().filter(k -> k.by.equals(archer.getUUID())).count();
		if (mine >= KEG_MOST) {
			// the oldest is left as it is, a plain block of TNT on the ground (the archer's own, to take back up)
			for (Iterator<Keg> it = KEGS.iterator(); it.hasNext();) {
				if (it.next().by.equals(archer.getUUID())) {
					it.remove();
					break;
				}
			}
		}
		// known as a keg before it is set down, so ground already powered sets it off as a keg, not as loose TNT
		Keg keg = new Keg(level, pos.immutable(), archer.getUUID(), level.getGameTime() + KEG_ARM, free);
		KEGS.add(keg);
		if (!level.setBlock(pos, Blocks.TNT.defaultBlockState(), Block.UPDATE_ALL)) {
			KEGS.remove(keg);
			if (!free) {
				archer.getInventory().placeItemBackInInventory(new ItemStack(Items.TNT), net.minecraft.util.Prediction.SERVER_ONLY);
			}
			ArtKeys.refuse(archer, "no_room");
			return false;
		}
		level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	/**
	 * The TNT at {@code pos} is being lit or blown up (fire, a spark, redstone, a burning arrow, another blast;
	 * {@code ArcherKegMixin}): if it is a set keg it goes up as a keg on the next tick and this is true (the game's own priming
	 * is skipped). False for any other TNT.
	 */
	public static boolean setOff(Level level, BlockPos pos) {
		if (!(level instanceof ServerLevel server) || KEGS.isEmpty()) {
			return false;
		}
		for (Keg keg : KEGS) {
			if (keg.level == server && keg.pos.equals(pos)) {
				keg.due = true;
				return true;
			}
		}
		return false;
	}

	/** {@code archer} leaves the game: their kegs still set are taken back up (the TNT back in their pack, unless it was free). */
	private static void takeUp(ServerPlayer archer) {
		for (Keg keg : List.copyOf(KEGS)) {
			if (!keg.by.equals(archer.getUUID())) {
				continue;
			}
			KEGS.remove(keg);
			if (!keg.due && Loaded.made(keg.level, keg.pos) && keg.level.getBlockState(keg.pos).is(Blocks.TNT)) {
				keg.level.removeBlock(keg.pos, false);
				if (!keg.free) {
					archer.getInventory().placeItemBackInInventory(new ItemStack(Items.TNT), net.minecraft.util.Prediction.SERVER_ONLY);
				}
			}
		}
	}

	/** A keg goes up: the keg is spent, and the blast harms and throws all near (it breaks no blocks: a trap, not a mine). */
	private static void burst(Keg keg) {
		KEGS.remove(keg);
		ServerLevel level = keg.level;
		if (!Loaded.made(level, keg.pos)) {
			return;
		}
		if (level.getBlockState(keg.pos).is(Blocks.TNT)) {
			level.removeBlock(keg.pos, false);
		} else if (!keg.due) {
			// gone some other way (moved, broken): nothing to burst
			return;
		}
		ServerPlayer by = level.getServer().getPlayerList().getPlayer(keg.by);
		level.explode(by, keg.pos.getX() + 0.5, keg.pos.getY() + 0.5, keg.pos.getZ() + 0.5, KEG_POWER, Level.ExplosionInteraction.NONE);
	}

	/**
	 * One look at a set keg: false when it's done with (burst, moved or broken, or its ground unloaded: left there, it is a
	 * plain block of TNT again). Set off, or a foe near, or an arrow in it, it bursts.
	 */
	private static boolean watch(Keg keg) {
		ServerLevel level = keg.level;
		if (!Loaded.made(level, keg.pos)) {
			return false;
		}
		if (keg.due) {
			burst(keg);
			return false;
		}
		if (!level.getBlockState(keg.pos).is(Blocks.TNT)) {
			return false;
		}
		if (level.getGameTime() < keg.armed) {
			return true;
		}
		AABB box = new AABB(keg.pos);
		if (!level.getEntitiesOfClass(AbstractArrow.class, box.inflate(0.2), a -> a.isAlive()).isEmpty()) {
			burst(keg);
			return false;
		}
		ServerPlayer by = level.getServer().getPlayerList().getPlayer(keg.by);
		for (Mob mob : level.getEntitiesOfClass(Mob.class, box.inflate(KEG_TRIGGER), m -> m.isAlive()
			&& (m instanceof Enemy || by != null && m.getTarget() == by))) {
			if (by == null || !ArtKeys.mine(by, mob)) {
				burst(keg);
				return false;
			}
		}
		return true;
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!SHOTS.isEmpty()) {
			// a copy: a fire arrow's burst hurts foes, and that blow comes back through struck, which takes the arrow out of
			// SHOTS (and a ricochet puts a new one in) while this walks it
			for (Map.Entry<AbstractArrow, Shot> e : new ArrayList<>(SHOTS.entrySet())) {
				AbstractArrow arrow = e.getKey();
				Shot shot = e.getValue();
				if (SHOTS.get(arrow) != shot) {
					continue;
				}
				if (arrow.isRemoved() || !(arrow.level() instanceof ServerLevel level)) {
					SHOTS.remove(arrow, shot);
					continue;
				}
				Vec3 now = arrow.position();
				boolean landed = shot.last != null && arrow.tickCount > 2 && now.distanceToSqr(shot.last) < 1.0E-4;
				shot.last = now;
				ServerPlayer by = server.getPlayerList().getPlayer(shot.by);
				if (shot.skill.equals(LINE_OF_FIRE)) {
					lineOfFire(level, by, arrow, shot);
				}
				if (landed) {
					// in the ground: a fire arrow bursts there, the rest are done
					if (shot.skill.equals(FIRE_ARROW) && by != null && by.level() == level) {
						fireBurst(level, by, now, arrow);
					}
					SHOTS.remove(arrow, shot);
				}
			}
		}
		if (!READY.isEmpty() && server.getTickCount() % 20 == 0) {
			long now = server.overworld().getGameTime();
			READY.values().removeIf(r -> r.until < now);
		}
		if (!VANISHED.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Long>> it = VANISHED.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> e = it.next();
				ServerPlayer archer = server.getPlayerList().getPlayer(e.getKey());
				if (archer == null || archer.level().getGameTime() >= e.getValue()) {
					it.remove();
				} else {
					turnAway(archer.level(), archer);
				}
			}
		}
		if (!KEGS.isEmpty()) {
			boolean look = server.getTickCount() % 2 == 0;
			for (Keg keg : List.copyOf(KEGS)) {
				if ((look || keg.due) && KEGS.contains(keg) && !watch(keg)) {
					KEGS.remove(keg);
				}
			}
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			net.spell_engine.internals.container.SpellContainerSource.addSource(new net.spell_engine.internals.container.SpellContainerSource.Entry(SOURCE,
				(player, name) -> {
					List<String> spells = spells(player);
					return spells.isEmpty() ? List.of() : List.of(new net.spell_engine.internals.container.SpellContainerSource.SourcedContainer(name, null,
						new net.spell_engine.api.spell.container.SpellContainer(net.spell_engine.api.spell.container.SpellContainer.ContentType.NONE, "", "", "", 0,
							spells, 0)));
				}, ArcherSkills::spells), net.spell_engine.internals.container.SpellContainerSource.MAIN_HAND.name());
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HANDLER, (level, spell, caster, targets, context, position) -> {
				String skill = skillOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return skill != null && caster instanceof ServerPlayer player && cast(player, skill);
			});
		}
	}
}
