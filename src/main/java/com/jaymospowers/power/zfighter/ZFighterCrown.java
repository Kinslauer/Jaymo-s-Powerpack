package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The third saga's beats, The Glass Crown (Andy's Z Fighter beat sheet, H1 to H6).
 * <ul>
 * <li><b>H1, the scar</b> ({@link #scar}): the master asks for a private word. He and the Hollow King trained together
 * as boys; he shows the scar the man gave him and asks you to find him, not kill him if you can help it, and names his
 * mother's farm.</li>
 * <li><b>H2, sky-glass sings</b> ({@link #chime}, {@link #ward}): amethyst near you chimes, louder down in the caves;
 * the master makes the ward in front of you (shards in a ring, his ki through them, a band of light on your wrist).</li>
 * <li><b>H3, his mother</b> ({@link #giveBand}): she gives you his first training band. Shown to him in his words before
 * the fight, he stops ({@link ZFighterWords}); and (Andy's note) you can choose not to attack him at all and bring him
 * home to the master, his old friend ({@link #follow}, {@link #reunion}).</li>
 * <li><b>H4, the ward sets</b> ({@link #chamber}): in the Time Chamber, crouched and still, while the white fills with
 * the crown's whispers. Move and it starts again.</li>
 * <li><b>H5, he will find you</b> ({@link #dread}, {@link #ended}): crops near you wilt, the animals go quiet and the
 * edges of your view lose their colour before he comes. Downed, crack the crown (finish him) and he dies free, or hold
 * it away while the ward drinks its light (bring him round, a held use) and he lives, empty but himself.</li>
 * <li><b>H6, the crown put away</b> ({@link #home}): the master takes it in cloth and locks it in a chest in his house.
 * If the man lived, he's at the yard days later learning the first stance again ({@link #yard}); weeks on, the crown
 * chimes in your sleep.</li>
 * </ul>
 */
final class ZFighterCrown {
	/** A story foe who has given up the fight and follows a fighter, or stays at a master's yard: he takes no one on. */
	static final String CALM_TAG = "jaymospowers_calm";
	/** The Hollow King at his old friend's yard, learning again. */
	static final String YARD_TAG = "jaymospowers_hollow_yard";
	/** On the hollow following a fighter home (with the fighter's UUID after it). */
	static final String FOLLOWS = "jaymospowers_follows_";
	/** The band and the crown: their custom data keys. */
	static final String BAND_KEY = "jaymospowers_training_band", CROWN_KEY = "jaymospowers_glass_crown";
	/** Amethyst chimes: how many spots are tried round you each scan, how far. */
	static final int CHIME_TRIES = 40, CHIME_RANGE = 12;
	/** The ward setting: how long you hold still (ticks), how far counts as moving, whispers every this long. */
	static final int CHAMBER_STILL = 600, WHISPER_EVERY = 100, WHISPERS = 4;
	static final double CHAMBER_MOVE = 0.35;
	/** He's felt this long before he comes (ticks); crops and animals this near. */
	static final int DREAD_LEAD = 200;
	static final int DREAD_RANGE = 10, DREAD_CROPS = 24;
	static final double HUSH_RANGE = 24.0;
	/** Following home: he keeps within this, catches up past that, and meets the master this near. */
	static final double FOLLOW_NEAR = 3.5, FOLLOW_CATCH = 40.0, MEET = 6.0;
	/** The yard: he's there this long after the crown is put away (two days), stays this near the master. */
	static final long YARD_AFTER = 2L * ZFighterMasters.DAY;
	static final int YARD_RANGE = 8;
	/** The crown chimes in your sleep this long after it's put away (two weeks). */
	static final long SLEEP_CHIME_AFTER = 14L * ZFighterMasters.DAY;
	/** The ward drinking the crown's light: the motes' trip (ticks). */
	static final int DRINK_TICKS = 60;
	static final int CROWN_COLOR = 0xC69CFF, WARD_COLOR = 0xE8D8FF, SCAR_LINES = 5, YARD_LINES = 3;

	private static final class Still {
		Vec3 at;
		int ticks;

		Still(Vec3 at) {
			this.at = at;
		}
	}

	private static final Map<UUID, Still> STILL = new HashMap<>();
	private static final Set<UUID> DREADED = new HashSet<>();
	/** Animals hushed by his coming (they sing again after). */
	private static final Set<UUID> HUSHED = new HashSet<>();
	/** The hollow following each fighter home: his UUID by theirs. */
	private static final Map<UUID, Mob> FOLLOWING = new HashMap<>();

	private ZFighterCrown() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterCrown::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STILL.clear();
			DREADED.clear();
			HUSHED.clear();
			FOLLOWING.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(HUSH_TAG) && !HUSHED.contains(entity.getUUID())) {
				// (hushed before a restart: sings again)
				entity.setSilent(false);
				entity.removeTag(HUSH_TAG);
			}
			if (entity instanceof Mob mob && entity.entityTags().contains(CALM_TAG)) {
				for (String tag : entity.entityTags()) {
					if (tag.startsWith(FOLLOWS)) {
						try {
							FOLLOWING.put(UUID.fromString(tag.substring(FOLLOWS.length())), mob);
						} catch (IllegalArgumentException ignored) {
						}
					}
				}
			}
		});
		net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player) {
				sleepChime(player);
			}
		});
	}

	private static final String HUSH_TAG = "jaymospowers_hushed";

	// ---- H1 ------------------------------------------------------------------------------------------------------

	/** (H1) The master's private word: the scar, the old friend, the farm. */
	static void scar(ServerPlayer player, LivingEntity master, Runnable then) {
		for (int i = 0; i < SCAR_LINES; i++) {
			int line = i;
			ZFighterSagaBeats.later(10 + i * 70, () -> {
				if (!master.isAlive() || player.isRemoved()) {
					return;
				}
				face(master, player);
				ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.scar." + line));
				if (line == 2) {
					// (he rolls back a sleeve: the view goes to it)
					master.swing(InteractionHand.OFF_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					ZFighterScenes.look(player, master.position().add(0.0, master.getBbHeight() * 0.55, 0.0), 50);
				}
			});
		}
		ZFighterSagaBeats.later(10 + SCAR_LINES * 70, then);
	}

	// ---- H2 ------------------------------------------------------------------------------------------------------

	/** (H2) Amethyst near you chimes: louder below the sky, where the crown passed through. */
	static void chime(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos at = player.blockPosition();
		for (int i = 0; i < CHIME_TRIES; i++) {
			BlockPos pos = at.offset(player.getRandom().nextInt(CHIME_RANGE * 2 + 1) - CHIME_RANGE,
				player.getRandom().nextInt(CHIME_RANGE * 2 + 1) - CHIME_RANGE, player.getRandom().nextInt(CHIME_RANGE * 2 + 1) - CHIME_RANGE);
			if (!amethyst(level.getBlockState(pos))) {
				continue;
			}
			boolean under = !level.canSeeSky(at);
			float near = 1.0F - (float)Math.sqrt(pos.distSqr(at)) / (CHIME_RANGE * 1.8F);
			level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, (under ? 1.6F : 0.8F) * near, 0.8F + player.getRandom().nextFloat() * 0.6F);
			level.sendParticles(player, MagicFx.mote(CROWN_COLOR, 0.35F), true, false, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5,
				3, 0.3, 0.3, 0.3, 0.0);
			return;
		}
	}

	private static boolean amethyst(BlockState state) {
		return state.is(Blocks.AMETHYST_BLOCK) || state.is(Blocks.BUDDING_AMETHYST) || state.is(Blocks.AMETHYST_CLUSTER)
			|| state.is(Blocks.LARGE_AMETHYST_BUD) || state.is(Blocks.MEDIUM_AMETHYST_BUD) || state.is(Blocks.SMALL_AMETHYST_BUD);
	}

	/** (H2) The master makes the ward in front of you: shards in a ring, his ki through them, a band of light on your wrist. */
	static void ward(ServerPlayer player, @Nullable Entity giver) {
		LivingEntity master = giver instanceof LivingEntity living ? living : nearestMaster(player, 16.0);
		ServerLevel level = player.level();
		Vec3 from = master != null ? master.position() : player.position().add(player.getLookAngle().horizontal().scale(2.0));
		Vec3 centre = from.add(player.position().subtract(from).scale(0.5)).add(0.0, 1.0, 0.0);
		if (master != null) {
			face(master, player);
			ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.ward.0"));
		}
		ZFighterScenes.look(player, centre, 120);
		for (int i = 0; i < 12; i++) {
			double a = Math.PI * 2.0 * i / 12.0;
			Vec3 shard = centre.add(Math.cos(a) * 0.9, 0.0, Math.sin(a) * 0.9);
			ZFighterSagaBeats.later(4 + i * 3, () -> {
				level.sendParticles(MagicFx.mote(CROWN_COLOR, 0.5F), shard.x, shard.y, shard.z, 4, 0.03, 0.03, 0.03, 0.0);
				level.playSound(null, shard.x, shard.y, shard.z, SoundEvents.AMETHYST_BLOCK_PLACE, SoundSource.PLAYERS, 0.6F, 1.2F + (float)Math.random() * 0.4F);
			});
		}
		ZFighterSagaBeats.later(48, () -> {
			if (master != null) {
				master.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				MagicFx.beam(level, master.getEyePosition().add(master.getLookAngle().scale(0.4)).add(0.0, -0.4, 0.0), centre, 0.08F, WARD_COLOR, 30);
			}
			MagicFx.ring(level, centre, 0.9F, WARD_COLOR);
			level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.0F);
		});
		ZFighterSagaBeats.later(80, () -> {
			// the ring closes onto your wrist
			Vec3 wrist = wrist(player);
			MagicFx.line(level, centre, wrist, MagicFx.mote(WARD_COLOR, 0.4F), 10);
			MagicFx.ring(level, wrist, 0.3F, WARD_COLOR);
			ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 1.0F, 1.4F);
			ZFighterMemory.note(player, "ward", "1");
		});
		if (master != null) {
			ZFighterSagaBeats.later(110, () -> ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.ward.1")));
		}
	}

	private static Vec3 wrist(Player player) {
		Vec3 side = Vec3.directionFromRotation(0.0F, player.yBodyRot + 90.0F);
		return player.position().add(0.0, 0.9, 0.0).add(side.scale(-0.35)).add(player.getLookAngle().horizontal().scale(0.25));
	}

	// ---- H3 ------------------------------------------------------------------------------------------------------

	/** (H3) His mother gives you his first training band. */
	static void giveBand(ServerPlayer player) {
		if (hasBand(player)) {
			return;
		}
		ItemStack band = new ItemStack(Items.LEATHER);
		band.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.training_band"));
		band.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.training_band.lore"))));
		CustomData.update(DataComponents.CUSTOM_DATA, band, tag -> tag.putBoolean(BAND_KEY, true));
		give(player, band);
	}

	static boolean hasBand(Player player) {
		for (ItemStack stack : player.getInventory()) {
			if (isBand(stack)) {
				return true;
			}
		}
		return false;
	}

	static boolean isBand(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(BAND_KEY, false);
	}

	/** Whether {@code player} holds the band out (in either hand). */
	static boolean showsBand(Player player) {
		return isBand(player.getMainHandItem()) || isBand(player.getOffhandItem());
	}

	/** (Andy's note on H3) He gave up the fight: he follows {@code player} to the master, and takes no one on. */
	static void follow(ServerPlayer player, Mob hollow) {
		hollow.addTag(CALM_TAG);
		hollow.addTag(FOLLOWS + player.getUUID());
		hollow.setTarget(null);
		FOLLOWING.put(player.getUUID(), hollow);
	}

	/** He's met his old friend: the step is done, and he stays at the yard. */
	private static void reunion(ServerPlayer player, Mob hollow, LivingEntity master) {
		ServerLevel level = player.level();
		face(master, hollow);
		face(hollow, master);
		hollow.getNavigation().stop();
		ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.reunion.master"));
		ZFighterSagaBeats.later(60, () -> {
			if (hollow.isAlive()) {
				ZFighterKingdoms.say(hollow, Component.translatable("beats.jaymospowers.crown.reunion.hollow"), 0xFFD966, 24.0);
				// (he takes the crown off and holds it out; the master takes it in cloth)
				hollow.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				Vec3 between = hollow.position().add(master.position()).scale(0.5).add(0.0, 1.2, 0.0);
				level.sendParticles(MagicFx.mote(CROWN_COLOR, 0.5F), between.x, between.y, between.z, 8, 0.15, 0.1, 0.15, 0.0);
				level.playSound(null, between.x, between.y, between.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.0F, 0.7F);
				ZFighterMemory.note(player, "crown_with", master.getUUID().toString());
			}
		});
		// the win: his saga step is done
		ZFighterMemory.foe(player, "hollow", "home");
		List<Component> lines = new ArrayList<>();
		lines.add(Component.translatable("town.jaymospowers.zfighter.home." + player.getRandom().nextInt(3), player.getDisplayName(), hollow.getDisplayName()));
		ZFighterKingdoms.fightSeen(player, hollow.blockPosition(), lines);
		for (var listener : ZFighterStoryFight.FELL) {
			listener.accept(player, hollow);
		}
		hollow.removeTag(FOLLOWS + player.getUUID());
		toYard(hollow, master);
	}

	/** He stays at the master's yard, learning from the first stance. */
	private static void toYard(Mob hollow, LivingEntity master) {
		for (String tag : List.copyOf(hollow.entityTags())) {
			if (tag.startsWith("jaymospowers_saga_")) {
				hollow.removeTag(tag);
			}
		}
		hollow.addTag(ZFighterStoryFight.FALLEN_TAG);
		hollow.addTag(CALM_TAG);
		hollow.addTag(YARD_TAG);
		if (hollow instanceof ZFighterRogue rogue) {
			rogue.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.saga_boss.hollow.home"));
		}
		if (hollow instanceof net.minecraft.world.entity.PathfinderMob walker) {
			walker.setHomeTo(master.blockPosition(), YARD_RANGE);
		}
		hollow.setPersistenceRequired();
	}

	// ---- H4 ------------------------------------------------------------------------------------------------------

	/**
	 * (H4) In the Time Chamber (every {@link ZFighterSagas#SCAN_TICKS}): crouched and still, the ward sets while the
	 * crown whispers. True once it has.
	 */
	static boolean chamber(ServerPlayer player) {
		if (!ZFighterMemory.note(player, "ward_set").isEmpty()) {
			return true;
		}
		Still still = STILL.computeIfAbsent(player.getUUID(), k -> new Still(player.position()));
		ServerLevel level = player.level();
		boolean moved = player.position().distanceToSqr(still.at) > CHAMBER_MOVE * CHAMBER_MOVE;
		if (!player.isShiftKeyDown() || moved) {
			if (still.ticks > 0) {
				// the whispers scatter: again
				player.sendOverlayMessage(Component.translatable("beats.jaymospowers.crown.chamber.moved"));
				ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.6F, 0.6F);
			} else if (!player.isShiftKeyDown()) {
				player.sendOverlayMessage(Component.translatable("beats.jaymospowers.crown.chamber.sit"));
			}
			still.ticks = 0;
			still.at = player.position();
			return false;
		}
		still.ticks += ZFighterSagas.SCAN_TICKS;
		float part = Math.min(1.0F, still.ticks / (float)CHAMBER_STILL);
		// the white fills with whispers: more of them, nearer, as it sets
		int motes = 2 + (int)(part * 14);
		level.sendParticles(player, MagicFx.wisp(CROWN_COLOR, 0.5F), true, false, player.getX(), player.getY() + 1.0, player.getZ(), motes,
			3.0 - part * 2.0, 1.2, 3.0 - part * 2.0, 0.0);
		if (still.ticks % WHISPER_EVERY == 0) {
			ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 0.4F + part * 0.5F, 0.5F + part * 0.3F);
			player.sendOverlayMessage(Component.translatable("beats.jaymospowers.crown.whisper." + player.getRandom().nextInt(WHISPERS)));
		}
		if (still.ticks < CHAMBER_STILL) {
			return false;
		}
		STILL.remove(player.getUUID());
		ZFighterMemory.note(player, "ward_set", "1");
		MagicFx.ring(level, wrist(player), 0.4F, WARD_COLOR);
		ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 1.6F);
		player.sendOverlayMessage(Component.translatable("beats.jaymospowers.crown.chamber.set"));
		return true;
	}

	// ---- H5 ------------------------------------------------------------------------------------------------------

	/** (H5) He's felt before he comes: once a step, true when it starts now (he lands {@link #DREAD_LEAD} later). */
	static boolean dread(ServerPlayer player) {
		if (!DREADED.add(player.getUUID())) {
			return false;
		}
		ServerLevel level = player.level();
		ZFighterScenes.dread(player);
		// crops near you wilt
		BlockPos at = player.blockPosition();
		for (int i = 0; i < DREAD_CROPS * 4; i++) {
			BlockPos pos = at.offset(player.getRandom().nextInt(DREAD_RANGE * 2 + 1) - DREAD_RANGE, player.getRandom().nextInt(7) - 3,
				player.getRandom().nextInt(DREAD_RANGE * 2 + 1) - DREAD_RANGE);
			BlockState state = level.getBlockState(pos);
			IntegerProperty age = state.hasProperty(BlockStateProperties.AGE_7) ? BlockStateProperties.AGE_7
				: state.hasProperty(BlockStateProperties.AGE_3) ? BlockStateProperties.AGE_3 : null;
			if (age != null && state.getValue(age) > 0 && state.is(net.minecraft.tags.BlockTags.CROPS)) {
				level.setBlock(pos, state.setValue(age, Math.max(0, state.getValue(age) - 2)), 2);
				level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.0);
			}
		}
		// the animals go quiet
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(HUSH_RANGE),
			e -> e.isAlive() && !e.isSilent() && (e instanceof Animal || e instanceof net.minecraft.world.entity.animal.parrot.Parrot))) {
			mob.setSilent(true);
			mob.addTag(HUSH_TAG);
			HUSHED.add(mob.getUUID());
			ZFighterSagaBeats.later(DREAD_LEAD + 400, () -> {
				mob.setSilent(false);
				mob.removeTag(HUSH_TAG);
				HUSHED.remove(mob.getUUID());
			});
		}
		ZFighterSagaBeats.hear(player, SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, 0.8F, 0.7F);
		return true;
	}

	/** (H5) His fight is over: the crown cracked (he dies free), drunk dark by the ward (he lives), or left on his head. */
	static void ended(ServerPlayer player, LivingEntity hollow, String outcome) {
		DREADED.remove(player.getUUID());
		ServerLevel level = player.level();
		Vec3 head = hollow.getEyePosition().add(0.0, 0.3, 0.0);
		if (ZFighterMemory.KILLED.equals(outcome)) {
			level.playSound(null, head.x, head.y, head.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
			level.playSound(null, head.x, head.y, head.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0F, 0.5F);
			MagicFx.burst(level, head.x, head.y, head.z, CROWN_COLOR, 0.5F, 18, 0.3, 0.2, 0.3);
			give(player, crown(true));
		} else if (ZFighterMemory.SPARED.equals(outcome)) {
			// the ward drinks the crown's light: it flows from his head to your wrist
			for (int i = 0; i < DRINK_TICKS; i += 4) {
				int t = i;
				ZFighterSagaBeats.later(t, () -> {
					Vec3 wrist = wrist(player);
					double f = t / (double)DRINK_TICKS;
					Vec3 at = head.add(wrist.subtract(head).scale(f));
					level.sendParticles(MagicFx.mote(CROWN_COLOR, 0.45F), at.x, at.y, at.z, 3, 0.05, 0.05, 0.05, 0.0);
				});
			}
			ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
			ZFighterSagaBeats.later(DRINK_TICKS, () -> {
				MagicFx.ring(level, wrist(player), 0.35F, WARD_COLOR);
				ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 1.0F, 0.8F);
				give(player, crown(false));
			});
		}
	}

	/** The crown, whole and dark, or cracked. */
	private static ItemStack crown(boolean cracked) {
		ItemStack crown = new ItemStack(Items.AMETHYST_CLUSTER);
		crown.set(DataComponents.ITEM_NAME, Component.translatable(cracked ? "item.jaymospowers.glass_crown.cracked" : "item.jaymospowers.glass_crown"));
		crown.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.glass_crown.lore"))));
		CustomData.update(DataComponents.CUSTOM_DATA, crown, tag -> tag.putBoolean(CROWN_KEY, true));
		return crown;
	}

	private static boolean isCrown(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(CROWN_KEY, false);
	}

	// ---- H6 ------------------------------------------------------------------------------------------------------

	/** (H6) Back to the master: the beard joke, how it ended, and the crown taken in cloth and locked away. */
	static void home(ServerPlayer player, LivingEntity master, Runnable then) {
		String fate = ZFighterMemory.fate(player, "hollow");
		face(master, player);
		ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.home.beard"));
		ZFighterSagaBeats.later(70, () -> {
			face(master, player);
			ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.home." + (fate == null ? "none" : fate)));
		});
		ZFighterSagaBeats.later(150, () -> {
			// taken in cloth
			boolean had = false;
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				if (isCrown(player.getInventory().getItem(i))) {
					ItemStack crown = player.getInventory().removeItemNoUpdate(i);
					had = true;
					lockAway(master, crown);
				}
			}
			if (had || "home".equals(fate)) {
				master.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				ZFighterTales.tell(player, master, Component.translatable("beats.jaymospowers.crown.home.cloth"));
				master.level().playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.WOOL_PLACE, SoundSource.NEUTRAL, 0.8F, 0.9F);
				ZFighterSagaBeats.later(50, () -> master.level().playSound(null, master.getX(), master.getY(), master.getZ(), SoundEvents.CHEST_LOCKED,
					SoundSource.NEUTRAL, 0.8F, 1.0F));
				long now = player.level().getGameTime();
				ZFighterMemory.note(player, "crown_chime", Long.toString(now + SLEEP_CHIME_AFTER));
			}
			if (ZFighterMemory.SPARED.equals(fate)) {
				// he'll come to the yard
				ZFighterMemory.note(player, "yard", master.getUUID() + "@" + (player.level().getGameTime() + YARD_AFTER));
			}
			then.run();
		});
	}

	/** The crown goes into a chest in the master's house, if there's one near him, with a lock no key of yours opens. */
	private static void lockAway(LivingEntity master, ItemStack crown) {
		if (!(master.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos at = master.blockPosition();
		ChestBlockEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-12, -4, -12), at.offset(12, 4, 12))) {
			BlockEntity entity = level.getBlockEntity(pos);
			if (entity instanceof ChestBlockEntity chest && pos.distSqr(at) < bestDistance) {
				best = chest;
				bestDistance = pos.distSqr(at);
			}
		}
		if (best == null) {
			return;
		}
		Container chest = best;
		for (int i = 0; i < chest.getContainerSize(); i++) {
			if (chest.getItem(i).isEmpty()) {
				chest.setItem(i, crown);
				lock(best);
				return;
			}
		}
	}

	/** A lock nothing a fighter carries opens (Vanilla's container lock, keyed to an item no one has). */
	private static void lock(ChestBlockEntity chest) {
		if (!(chest.getLevel() instanceof ServerLevel level)) {
			return;
		}
		net.minecraft.world.LockCode code = new net.minecraft.world.LockCode(net.minecraft.advancements.predicates.ItemPredicate.Builder.item()
			.of(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ITEM), Items.STRUCTURE_VOID).build());
		chest.applyComponents(net.minecraft.core.component.DataComponentMap.builder().addAll(chest.components())
			.set(DataComponents.LOCK, code).build(), net.minecraft.core.component.DataComponentPatch.EMPTY);
		chest.setChanged();
	}

	/** Weeks on, one night: you hear it chime in your sleep. */
	private static void sleepChime(ServerPlayer player) {
		String when = ZFighterMemory.note(player, "crown_chime");
		if (when.isEmpty() || when.equals("heard")) {
			return;
		}
		try {
			if (player.level().getGameTime() < Long.parseLong(when)) {
				return;
			}
		} catch (NumberFormatException e) {
			return;
		}
		ZFighterMemory.note(player, "crown_chime", "heard");
		ZFighterSagaBeats.later(60, () -> {
			if (player.isSleeping()) {
				ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.6F, 0.6F);
				ZFighterSagaBeats.later(25, () -> ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.5F, 0.5F));
			}
		});
	}

	// ---- the yard and the walk home ------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 10 == 0) {
			Iterator<Map.Entry<UUID, Mob>> it = FOLLOWING.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Mob> e = it.next();
				Mob hollow = e.getValue();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (!hollow.isAlive() || hollow.isRemoved() || Downed.isDowned(hollow)) {
					it.remove();
					continue;
				}
				if (player == null || player.level() != hollow.level()) {
					hollow.getNavigation().stop();
					continue;
				}
				hollow.setTarget(null);
				LivingEntity master = nearestMaster(hollow, MEET);
				if (master != null && player.distanceTo(hollow) <= MEET * 2.0) {
					it.remove();
					reunion(player, hollow, master);
					continue;
				}
				double d = hollow.distanceTo(player);
				if (d > FOLLOW_CATCH) {
					// (he flies after you)
					Vec3 behind = player.position().subtract(player.getLookAngle().horizontal().scale(3.0));
					BlockPos ground = player.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(behind));
					hollow.snapTo(behind.x, Math.max(ground.getY(), (int)player.getY()), behind.z, hollow.getYRot(), 0.0F);
				} else if (d > FOLLOW_NEAR) {
					hollow.getNavigation().moveTo(player, 1.0);
				} else {
					hollow.getNavigation().stop();
					hollow.getLookControl().setLookAt(player);
				}
			}
		}
		if (now % 100 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				yard(player, now);
			}
		}
	}

	/** (H6) Days after, the man who lived is at the master's yard, learning again from the start. */
	private static void yard(ServerPlayer player, long now) {
		String yard = ZFighterMemory.note(player, "yard");
		int at = yard.indexOf('@');
		if (at < 0 || player.level().dimension() != Level.OVERWORLD) {
			return;
		}
		long when;
		UUID masterId;
		try {
			when = Long.parseLong(yard.substring(at + 1));
			masterId = UUID.fromString(yard.substring(0, at));
		} catch (IllegalArgumentException e) {
			ZFighterMemory.note(player, "yard", "");
			return;
		}
		if (now < when) {
			return;
		}
		ServerLevel level = player.level();
		if (!(level.getEntity(masterId) instanceof LivingEntity master) || !master.isAlive() || master.distanceTo(player) > 64.0) {
			return;
		}
		ZFighterMemory.note(player, "yard", "");
		ZFighterRogue hollow = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (hollow == null) {
			return;
		}
		Vec3 by = master.position().add(master.getLookAngle().horizontal().scale(3.0));
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(by));
		hollow.snapTo(by.x, ground.getY(), by.z, master.getYRot() + 180.0F, 0.0F);
		level.addFreshEntity(hollow);
		toYard(hollow, master);
	}

	/** At the yard: now and then he works the first stance, and says a word if you're near. */
	static void yardTick(ZFighterRogue hollow, ServerLevel level) {
		if (level.getGameTime() % 200 != hollow.getId() % 200) {
			return;
		}
		hollow.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Player near = level.getNearestPlayer(hollow, 6.0);
		if (near != null && hollow.getRandom().nextInt(4) == 0) {
			hollow.getLookControl().setLookAt(near);
			ZFighterKingdoms.say(hollow, Component.translatable("beats.jaymospowers.crown.yard." + hollow.getRandom().nextInt(YARD_LINES)), 0xFFFFFF, 12.0);
		}
	}

	// ---- helpers -------------------------------------------------------------------------------------------------

	private static @Nullable LivingEntity nearestMaster(Entity from, double range) {
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity e : from.level().getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(range),
			e -> e.isAlive() && e.entityTags().contains(ZFighterMasters.TAG))) {
			double d = e.distanceToSqr(from);
			if (d < bestDistance) {
				best = e;
				bestDistance = d;
			}
		}
		return best;
	}

	private static void face(LivingEntity who, Entity at) {
		if (who instanceof Mob mob) {
			mob.getLookControl().setLookAt(at);
			mob.getNavigation().stop();
		}
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}
