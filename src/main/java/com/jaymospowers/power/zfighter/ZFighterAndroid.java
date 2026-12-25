package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.chrono.future.FutureMachines;
import com.jaymospowers.power.chrono.future.FutureMech;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * (0.17.50, Andy's NOEA picks) The Android upgrade: a mad scientist rebuilds a Z Fighter who has broken through to Super.
 * He sets up shop now and then near such a fighter ({@link #SPAWN_EVERY}: a wandering tinkerer, tagged {@link #TAG},
 * who leaves after {@link #LIFETIME} ticks; right-click him). Four steps, kept in {@link #STAGE}:
 * <ol>
 * <li>he asks for <b>parts</b> ({@link #PARTS}: iron, redstone blocks, diamonds, lightning rods, copper);</li>
 * <li>he wheels out a <b>test unit</b> (a glowing android mech from the future, {@link #TEST_HEALTH} health, {@link #TEST_DAMAGE} a blow,
 * set on you): beat it before {@link #TEST_LIFE} ticks run out and without going further than {@link #TEST_LEASH} from
 * him, or he builds another (free);</li>
 * <li>the <b>operation</b> ({@link #OPERATION_TICKS}): you lie held in place, sparks, a few hearts of pain, and he must
 * not be left;</li>
 * <li>you are rebuilt.</li>
 * </ol>
 * After it, for good (0.17.93, Andy: "infinite ki and no aura, no other debuff"): his ki never runs out (every cost is
 * free and the bar stays full: techniques, flight, guarding, forms), he shows no aura, and two android forms open past
 * the top of his ladder ({@link ZFighterBranchForms#OVERDRIVE} at once, {@link ZFighterBranchForms#REACTOR}
 * after time in it). Saved, kept through death. {@link #undo} takes it all back (a wish, later).
 */
public final class ZFighterAndroid {
	/** Quest steps: 0 not begun, 1 asked for parts, 2 test fight, 3 operation, {@link #DONE} rebuilt. */
	static final int PARTS_STAGE = 1;
	static final int TEST_STAGE = 2;
	static final int OPERATION_STAGE = 3;
	public static final int DONE = 4;

	/** An android's ki costs (times): nothing, his ki is endless. */
	static final float COST = 0.0F;

	/** The parts: what he asks for, and how many. */
	static final Item[] PARTS = {Items.IRON_INGOT, Items.REDSTONE_BLOCK, Items.DIAMOND, Items.LIGHTNING_ROD.asList().get(0), Items.COPPER_INGOT};
	static final int[] PARTS_COUNT = {32, 8, 6, 2, 16};

	/** The scientist: checks (ticks), the odds (1 in this) per fighter per check, how long he stays, where he sets up (blocks away). */
	static final int SPAWN_EVERY = 400;
	static final int SPAWN_ODDS = 4;
	static final long LIFETIME = 36000L;
	static final double SPAWN_MIN = 20.0, SPAWN_MAX = 36.0;
	/** No second scientist within this far (blocks) of a fighter. */
	static final double ALONE = 160.0;
	/** The test unit: health, damage a blow, how long it runs (ticks), and how far from the scientist you may go (blocks). */
	static final double TEST_HEALTH = 100.0;
	static final double TEST_DAMAGE = 8.0;
	/** (0.17.135) The test mech's plating: lighter than a wild one's, since it also fires its arm guns. */
	static final double TEST_ARMOR = 4.0;
	static final int TEST_LIFE = 4800;
	static final double TEST_LEASH = 64.0;
	/** The operation: ticks, hearts of pain (half-hearts total), how near he must stay (blocks), health he needs to begin. */
	static final int OPERATION_TICKS = 200;
	static final float OPERATION_PAIN = 6.0F;
	static final double OPERATION_NEAR = 6.0;
	static final float OPERATION_HEALTH = 12.0F;
	static final int COLOR = 0x40E0F0;

	public static final String TAG = "jaymospowers_scientist";
	static final String UNTIL_TAG = "jaymospowers_scientist_until_";
	static final String TEST_TAG = "jaymospowers_test_unit";

	/** How far along the questline he is; {@link #DONE} is an android. Everyone sees it (the look). Saved, kept through death. */
	public static final AttachmentType<Integer> STAGE = AttachmentRegistry.create(JaymosPowers.id("zfighter_android_stage"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final Identifier SPEED_ID = JaymosPowers.id("zfighter_android_speed");

	/** An operation under way. */
	private static final class Operation {
		UUID scientist;
		int ticks;
		float pain;

		Operation(UUID scientist) {
			this.scientist = scientist;
		}
	}

	private static final Map<UUID, Operation> OPERATIONS = new HashMap<>();
	/** Test unit → the fighter it is set on, and the fighter → his unit. */
	private static final Map<UUID, UUID> TEST_OWNERS = new HashMap<>();
	private static final Map<UUID, UUID> TEST_UNITS = new HashMap<>();
	private static final Map<UUID, Long> TEST_STARTS = new HashMap<>();

	private ZFighterAndroid() {
	}

	static void init() {
		TinkererEchoes.init();
		TinkererVisits.init();
		TinkererLabs.init();
		TinkererScenes.init();
		TinkererKeepsakes.init();
		TinkererTock.init();
		ZFighterRebuildBeats.init();
		ServerTickEvents.END_SERVER_TICK.register(ZFighterAndroid::tickServer);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!entity.entityTags().contains(TAG) || ZFighterNpcs.viaMca(entity)) {
				// ((0.17.146) as an MCA villager, his menu leads to his talk: talkMenu)
				return InteractionResult.PASS;
			}
			if (!level.isClientSide() && player instanceof ServerPlayer server && hand == net.minecraft.world.InteractionHand.MAIN_HAND) {
				talk(server, entity);
			}
			// (the trade window never opens: he doesn't sell)
			return InteractionResult.SUCCESS;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			UUID owner = TEST_OWNERS.get(entity.getUUID());
			if (owner != null && entity.level() instanceof ServerLevel level && level.getServer().getPlayerList().getPlayer(owner) != null) {
				passed(level.getServer().getPlayerList().getPlayer(owner), entity.getUUID());
			}
		});
		// (0.17.93) he doesn't let you die on his table: whatever would kill you mid-operation leaves you at the edge, and he
		// brings you round when he's done (rebuilt)
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && OPERATIONS.containsKey(player.getUUID())) {
				player.setHealth(1.0F);
				return false;
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OPERATIONS.clear();
			TEST_OWNERS.clear();
			TEST_UNITS.clear();
			TEST_STARTS.clear();
		});
	}

	// ---------------------------------------------------------------- reading

	public static int stage(Player player) {
		return player.getAttachedOrElse(STAGE, 0);
	}

	/** He has been rebuilt (and still has the power). */
	public static boolean android(Player player) {
		return stage(player) >= DONE && ZFighterBranchForms.fighter(player);
	}

	static float costFactor(ServerPlayer player) {
		return android(player) ? COST : 1.0F;
	}

	static void setStage(ServerPlayer player, int stage) {
		if (stage <= 0) {
			player.removeAttached(STAGE);
		} else {
			player.setAttached(STAGE, stage);
		}
		ZFighterPower.refresh(player, ZFighterPower.live(player));
	}

	/**
	 * Undoes the upgrade: back to flesh (a wish for it later; nothing calls this yet). The android forms close and he steps
	 * out of one.
	 */
	public static void undo(ServerPlayer player) {
		player.removeAttached(STAGE);
		if (OPERATIONS.remove(player.getUUID()) != null) {
			ZFighterRebuildBeats.tableEnds(player, false);
		}
		int branch = ZFighterBranchForms.of(player);
		if (branch == ZFighterBranchForms.OVERDRIVE || branch == ZFighterBranchForms.REACTOR) {
			player.removeAttached(ZFighterBranchForms.BRANCH);
		}
		int open = player.getAttachedOrElse(ZFighterBranchForms.OPEN, 0) & ~(1 << ZFighterBranchForms.OVERDRIVE - ZFighterBranchForms.FIRST
			| 1 << ZFighterBranchForms.REACTOR - ZFighterBranchForms.FIRST);
		player.setAttached(ZFighterBranchForms.OPEN, open);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_android_undone").withStyle(ChatFormatting.GRAY));
		ZFighterPower.refresh(player, ZFighterPower.live(player));
	}

	static void clear(ServerPlayer player) {
		player.removeAttached(STAGE);
		if (OPERATIONS.remove(player.getUUID()) != null) {
			ZFighterRebuildBeats.tableEnds(player, false);
		}
		ZFighterPower.set(player, Attributes.MOVEMENT_SPEED, SPEED_ID, 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	/** An android's body runs a touch lighter: refreshed with the rest of his attributes. */
	static void attributes(ServerPlayer player, ZFighterPower.Live live) {
		ZFighterPower.set(player, Attributes.MOVEMENT_SPEED, SPEED_ID, android(player) ? 0.02 : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	/** Every tick of the power: an android's ki is always full, and (0.17.93) it never needs to eat. */
	static void tick(ServerPlayer player, ZFighterPower.Live live) {
		if (android(player)) {
			live.ki = ZFighterPower.maxKi(player);
			player.getFoodData().setFoodLevel(20);
		}
	}

	// ---------------------------------------------------------------- the scientist

	private static void tickServer(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % SPAWN_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive() && !player.isSpectator() && eligible(player) && player.level().dimension() == net.minecraft.world.level.Level.OVERWORLD
					&& player.getRandom().nextInt(SPAWN_ODDS) == 0) {
					summon(player);
				}
			}
		}
		if (now % 200 == 0) {
			for (ServerLevel level : server.getAllLevels()) {
				for (Entity entity : level.getAllEntities()) {
					if (entity.entityTags().contains(TAG) && expired(entity, now) && !operating(entity)) {
						level.sendParticles(ParticleTypes.POOF, entity.getX(), entity.getY() + 1.0, entity.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
						entity.discard();
					}
				}
			}
		}
		operations(server);
		if (now % 20 == 0) {
			tests(server, now);
		}
	}

	/** A Z Fighter past the breakthrough who is not yet rebuilt: the scientist comes looking for him. */
	/** Whether {@code player} is on his table right now. */
	static boolean operating(ServerPlayer player) {
		return OPERATIONS.containsKey(player.getUUID());
	}

	static boolean eligible(ServerPlayer player) {
		return ZFighterBranchForms.fighter(player) && Fate.isAscended(player) && stage(player) < DONE;
	}

	private static boolean expired(Entity entity, long now) {
		for (String tag : entity.entityTags()) {
			if (tag.startsWith(UNTIL_TAG)) {
				try {
					return now > Long.parseLong(tag.substring(UNTIL_TAG.length()));
				} catch (NumberFormatException e) {
					return true;
				}
			}
		}
		return true;
	}

	private static boolean operating(Entity scientist) {
		for (Operation operation : OPERATIONS.values()) {
			if (operation.scientist.equals(scientist.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** Sets a scientist up near {@code player}, unless one is already about. False if there was no room. */
	static boolean summon(ServerPlayer player) {
		ServerLevel level = player.level();
		if (!level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, player.getBoundingBox().inflate(ALONE), e -> e.entityTags().contains(TAG)).isEmpty()) {
			return false;
		}
		RandomSource random = level.getRandom();
		// (Andy's Z Fighter beat sheet, D1) he sets up in a hollow: the lowest of the spots tried
		BlockPos best = null;
		for (int attempt = 0; attempt < 8; attempt++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = SPAWN_MIN + random.nextDouble() * (SPAWN_MAX - SPAWN_MIN);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * distance, 0.0, player.getZ() + Math.sin(angle) * distance);
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(at.below()).isEmpty() || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
				continue;
			}
			if (best == null || at.getY() < best.getY()) {
				best = at;
			}
		}
		if (best == null) {
			return false;
		}
		// facing the fighter he's come for
		Vec3 to = player.position().subtract(Vec3.atBottomCenterOf(best));
		Entity npc = tinkerer(level, Vec3.atBottomCenterOf(best), (float)(Math.atan2(to.z, to.x) * 180.0 / Math.PI) - 90.0F);
		if (npc == null) {
			return false;
		}
		npc.addTag(UNTIL_TAG + (level.getGameTime() + LIFETIME));
		level.sendParticles(MagicFx.CRACKLE, npc.getX(), npc.getY() + 1.2, npc.getZ(), 20, 0.4, 0.8, 0.4, 0.2);
		level.playSound(null, npc.getX(), npc.getY(), npc.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.NEUTRAL, 1.0F, 1.8F);
		// (D1) no word of where: his bench smokes and sparks, and he shouts when you come near
		ZFighterRebuildBeats.setUp(level, npc);
		return true;
	}

	/**
	 * The Mad Tinkerer at {@code at}, facing {@code yaw}: with Kingdoms and MCA an MCA villager held at his bench, else
	 * the old frozen trader. He can be hurt and killed (the other characters can't): his echoes carry on for him
	 * ({@link TinkererEchoes}). Null if he couldn't be made.
	 */
	static @org.jspecify.annotations.Nullable Entity tinkerer(ServerLevel level, Vec3 at, float yaw) {
		Entity npc = ZFighterNpcs.villager(level, at, yaw, TAG, "entity.jaymospowers.scientist", false);
		if (npc == null) {
			WanderingTrader trader = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.EVENT);
			if (trader == null) {
				return null;
			}
			trader.snapTo(at.x, at.y, at.z, yaw, 0.0F);
			trader.setNoAi(true);
			trader.setPersistenceRequired();
			trader.setDespawnDelay(0);
			trader.addTag(TAG);
			trader.setCustomName(Component.translatable("entity.jaymospowers.scientist"));
			trader.setCustomNameVisible(true);
			trader.getOffers().clear();
			level.addFreshEntity(trader);
			npc = trader;
		}
		TinkererEchoes.mortal(npc);
		return npc;
	}

	// ---------------------------------------------------------------- talking

	private static void talk(ServerPlayer player, Entity scientist) {
		Component name = scientist.getDisplayName();
		if (!ZFighterBranchForms.fighter(player)) {
			say(player, name, "message.jaymospowers.zfighter_scientist_no_spark");
			return;
		}
		if (OPERATIONS.containsKey(player.getUUID())) {
			return;
		}
		switch (stage(player)) {
			case 0 -> {
				if (!Fate.isAscended(player)) {
					say(player, name, "message.jaymospowers.zfighter_scientist_not_ready");
					return;
				}
				player.setAttached(STAGE, PARTS_STAGE);
				say(player, name, "message.jaymospowers.zfighter_scientist_offer");
				// (D2) the drawing, each part pointed at, and the wreck the heart lies in
				ZFighterRebuildBeats.offer(player, scientist);
				player.sendSystemMessage(partsList(player).withStyle(ChatFormatting.AQUA));
			}
			case PARTS_STAGE -> {
				if (!hasParts(player)) {
					say(player, name, "message.jaymospowers.zfighter_scientist_parts_missing");
					player.sendSystemMessage(partsList(player).withStyle(ChatFormatting.AQUA));
					return;
				}
				takeParts(player);
				player.setAttached(STAGE, TEST_STAGE);
				say(player, name, "message.jaymospowers.zfighter_scientist_parts_ok");
				startTest(player, scientist);
			}
			case TEST_STAGE -> {
				if (TEST_UNITS.containsKey(player.getUUID())) {
					say(player, name, "message.jaymospowers.zfighter_scientist_test_running");
				} else {
					say(player, name, "message.jaymospowers.zfighter_scientist_test_again");
					startTest(player, scientist);
				}
			}
			case OPERATION_STAGE -> operate(player, scientist);
			default -> say(player, name, "message.jaymospowers.zfighter_scientist_done");
		}
	}

	/**
	 * (0.17.146) His talk (MCA's "Talk about work"): where your rebuild stands, and the one thing to do next (what he
	 * says back comes on the screen, {@link ZFighterNpcs#reply}).
	 */
	static void talkMenu(ServerPlayer player, net.minecraft.world.entity.LivingEntity scientist) {
		// the Chrono's road: the Tinkerer's trail begins at his bench
		com.jaymospowers.power.chrono.ChronoRoad.tinkerer(player);
		Runnable back = () -> talkMenu(player, scientist);
		Runnable next = () -> ZFighterNpcs.reply(player, scientist, () -> talk(player, scientist), back);
		// (Andy, 2026-11-15) a Tinkerer of Kingdoms' calling, and only one, may buy his gadgets or learn their drawings
		ZFighterNpcs.Option gadgets = com.jaymospowers.compat.KingdomsCompat.tinkerer(player)
			? ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.gadgets", true, () -> com.jaymospowers.compat.KingdomsCompat.mimicShop(player, scientist))
			: null;
		// (pb-spider) an aside about the filings on his bench: heard by anyone who talks to him
		ZFighterNpcs.Option filings = ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.filings", true, () -> ZFighterNpcs.ask(player, scientist,
			Component.translatable("talk.jaymospowers.tinkerer.filings.1"),
			java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))));
		// (the Octo Core) the four-armed Rig Core was his, and he tells anyone who asks
		ZFighterNpcs.Option octo = ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.octo", true, () -> ZFighterNpcs.ask(player, scientist,
			Component.translatable("talk.jaymospowers.tinkerer.octo." + (1 + player.getRandom().nextInt(2))),
			java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))));
		// (Andy's nanite suit picks f4) the Octo Core was his, so he mends its worn and broken arms, for a fee for each arm
		ZFighterNpcs.Option mend = mendOcto(player, scientist, back);
		// (Dege's implant picks, 2026-12-13) he fits, swaps, takes out and refinishes brass parts, for his fee (the fitting menu);
		// Dege (2026-12-13): "The rig implant should work through this system at the tinkerer", so a Reactor Implant goes in there too
		ZFighterNpcs.Option fit = ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.fit_parts", true,
			() -> com.jaymospowers.implant.Fitting.openBy(player, scientist));
		// (Andy's nanite picks A3, B1) Tock, his nanite AI: a copy for a Tinkerer, a kind no to anyone else
		// (Andy's nanite suit picks v3, f12) the first time it's an offer, and a test: turn it down and it comes back in a few days
		ZFighterNpcs.Option tock = ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.tock", true, () -> {
			if (com.jaymospowers.power.nanite.TockGift.offers(player)) {
				ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.tock.offer"), java.util.List.of(
					ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.tock.take", true, () -> ZFighterNpcs.ask(player, scientist,
						Component.translatable(com.jaymospowers.power.nanite.TockGift.take(player)),
						java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))),
					ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.tock.turn_down", true, () -> ZFighterNpcs.ask(player, scientist,
						Component.translatable(com.jaymospowers.power.nanite.TockGift.decline(player)),
						java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))))));
				return;
			}
			ZFighterNpcs.ask(player, scientist, Component.translatable(com.jaymospowers.power.nanite.TockGift.ask(player)),
				java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
		});
		// (Andy's nanite mob pick f7) wild nanites in you: he settles them in a Nanite Chamber, if he trusts you
		ZFighterNpcs.Option settle = com.jaymospowers.power.nanite.wild.WildNanites.wild(player)
			? ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.wild", true, () -> ZFighterNpcs.ask(player, scientist,
				Component.translatable(settleWild(player, scientist)), java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))))
			: null;
		// (Mythos k6, Andy 2026-12-09) he fits anyone's bronze owl with the owl's eye or the bronze horn, for his fee (Kingdoms' BronzeOwls)
		ZFighterNpcs.Option owl = Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("creatures.BronzeOwls", "hasOwlNear",
			new Class<?>[] {ServerPlayer.class}, false, player)) ? ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.owl", true, () -> {
				Object price = com.jaymospowers.compat.KingdomsCompat.call("creatures.BronzeOwls", "fitPrice", new Class<?>[] {ServerPlayer.class},
					Component.empty(), player);
				java.util.List<ZFighterNpcs.Option> fits = new java.util.ArrayList<>();
				for (int which = 0; which < 2; which++) {
					int w = which;
					fits.add(ZFighterNpcs.Option.of(w == 0 ? "talk.jaymospowers.tinkerer.owl.eye" : "talk.jaymospowers.tinkerer.owl.horn", true, () -> {
						Object said = com.jaymospowers.compat.KingdomsCompat.call("creatures.BronzeOwls", "madTinkererFit",
							new Class<?>[] {ServerPlayer.class, net.minecraft.world.entity.LivingEntity.class, int.class}, Component.empty(), player, scientist, w);
						ZFighterNpcs.ask(player, scientist, said instanceof Component c ? c : Component.empty(),
							java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
					}, price));
				}
				fits.add(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back));
				ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.owl.1"), fits);
			}) : null;
		// (Andy, 2026-12-03) bring him back something of his from the future, and he'll answer some questions (any copy of him)
		java.util.List<ZFighterNpcs.Option> keepsake = TinkererKeepsakes.options(player, scientist, back);
		// (Andy, 2026-12-03) on the road he says why he's come, gives a riddle about the Chrono, and sells his bench wares to anyone
		if (scientist instanceof net.minecraft.world.entity.Mob mob && TinkererVisits.onRoad(scientist)) {
			java.util.List<ZFighterNpcs.Option> road = new java.util.ArrayList<>();
			road.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.road.ask_why", true, () -> ZFighterNpcs.ask(player, scientist,
				TinkererVisits.why(player), java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
			road.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.road.ask_hint", true, () -> ZFighterNpcs.ask(player, scientist,
				TinkererVisits.hint(player, mob), java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
			road.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.road.ask_tower", true, () -> ZFighterNpcs.ask(player, scientist,
				Component.translatable(TinkererVisits.chart(player) ? "talk.jaymospowers.tinkerer.road.tower" : "talk.jaymospowers.tinkerer.road.no_tower"),
				java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
			road.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.road.wares", true, () -> {
				if (!TinkererVisits.wares(player, scientist)) {
					ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.road.no_wares"),
						java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}
			}));
			road.addAll(keepsake);
			if (gadgets != null) {
				road.add(gadgets);
			}
			if (settle != null) {
				road.add(settle);
			}
			road.add(tock);
			road.add(octo);
			if (mend != null) {
				road.add(mend);
			}
			road.add(fit);
			if (owl != null) {
				road.add(owl);
			}
			road.add(filings);
			ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.road.greet"), road);
			return;
		}
		// (at his tower his bench wares are for anyone, as on the road)
		ZFighterNpcs.Option wares = TinkererVisits.atTower(scientist) || TinkererLabs.atLab(scientist) ? ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.road.wares", true, () -> {
			if (!TinkererLabs.wares(player, scientist)) {
				ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.road.no_wares"),
					java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
			}
		}) : null;
		// (Andy, 2026-12-03) at his tower, someone who has met him on the road may ask about his deeper work: the lab, and a chart to it
		ZFighterNpcs.Option deeper = TinkererVisits.atTower(scientist) && TinkererVisits.metOnRoad(player)
			? ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.deeper", true, () -> ZFighterNpcs.ask(player, scientist, TinkererLabs.deeper(player),
				java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))))
			: null;
		if (!ZFighterBranchForms.fighter(player) || OPERATIONS.containsKey(player.getUUID())) {
			java.util.List<ZFighterNpcs.Option> bare = new java.util.ArrayList<>();
			if (wares != null) {
				bare.add(wares);
			}
			if (deeper != null) {
				bare.add(deeper);
			}
			bare.addAll(keepsake);
			if (gadgets != null) {
				bare.add(gadgets);
			}
			if (settle != null) {
				bare.add(settle);
			}
			bare.add(tock);
			bare.add(octo);
			if (mend != null) {
				bare.add(mend);
			}
			bare.add(fit);
			if (owl != null) {
				bare.add(owl);
			}
			bare.add(filings);
			ZFighterNpcs.ask(player, scientist, Component.translatable(OPERATIONS.containsKey(player.getUUID())
				? "message.jaymospowers.zfighter_scientist_operating" : TinkererLabs.atLab(scientist) ? "talk.jaymospowers.tinkerer.lab.greet"
				: gadgets != null ? "talk.jaymospowers.tinkerer.gadgets.greet"
				: "message.jaymospowers.zfighter_scientist_no_spark"), bare);
			return;
		}
		int stage = stage(player);
		java.util.List<ZFighterNpcs.Option> options = new java.util.ArrayList<>();
		switch (stage) {
			case 0 -> options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.ask", true, next));
			case PARTS_STAGE -> {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.parts", hasParts(player), next));
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.list", true, () -> ZFighterNpcs.ask(player, scientist,
					Component.translatable("talk.jaymospowers.tinkerer.needs", partsList(player)), java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
			}
			case TEST_STAGE -> options.add(ZFighterNpcs.Option.of(TEST_UNITS.containsKey(player.getUUID()) ? "talk.jaymospowers.tinkerer.test_running"
				: "talk.jaymospowers.tinkerer.test", true, next));
			case OPERATION_STAGE -> options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.operate", true, next));
			default -> options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.after", true, next));
		}
		if (wares != null) {
			options.add(wares);
		}
		if (deeper != null) {
			options.add(deeper);
		}
		options.addAll(keepsake);
		if (gadgets != null) {
			options.add(gadgets);
		}
		// (0.18.5, Andy) the pod was his: he lost the know-how along with his time machine
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.pod", true, () -> ZFighterNpcs.ask(player, scientist,
			Component.translatable("talk.jaymospowers.tinkerer.pod." + (1 + player.getRandom().nextInt(3))),
			java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		if (settle != null) {
			options.add(settle);
		}
		options.add(tock);
		options.add(octo);
		if (mend != null) {
			options.add(mend);
		}
		options.add(fit);
		if (owl != null) {
			options.add(owl);
		}
		options.add(filings);
		// (Andy, 2026-11-11: the bug that turned Los Perrito's androids was his, and he will never tell you)
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.turned", true, () -> ZFighterNpcs.ask(player, scientist,
			Component.translatable("talk.jaymospowers.tinkerer.turned." + (1 + player.getRandom().nextInt(3))),
			java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		ZFighterNpcs.ask(player, scientist, Component.translatable("talk.jaymospowers.tinkerer.greet." + Math.min(stage, DONE)), options);
	}

	/** How near (blocks) a Nanite Chamber has to be, to him or to you, for him to settle wild nanites in it. */
	static final int SETTLE_REACH = 8;

	/**
	 * (Andy's nanite mob pick f7) Asked to settle the wild nanites in {@code player}: he needs to trust them first, and a
	 * Nanite Chamber near (his design: set one down by him if there's none); then he settles them in it, there and then.
	 * Returns what he says (a lang key).
	 */
	static String settleWild(ServerPlayer player, net.minecraft.world.entity.LivingEntity scientist) {
		if (!com.jaymospowers.power.nanite.wild.WildNanites.wild(player)) {
			return "talk.jaymospowers.tinkerer.wild.gone";
		}
		if (!com.jaymospowers.power.nanite.wild.WildNanites.tinkererTrusts(player, scientist)) {
			return "talk.jaymospowers.tinkerer.wild.not_yet";
		}
		net.minecraft.core.BlockPos chamber = chamberNear(player.level(), scientist.blockPosition());
		if (chamber == null) {
			chamber = chamberNear(player.level(), player.blockPosition());
		}
		if (chamber == null) {
			return "talk.jaymospowers.tinkerer.wild.no_chamber";
		}
		com.jaymospowers.power.nanite.wild.WildNanites.settle(player, chamber);
		return "talk.jaymospowers.tinkerer.wild.settled";
	}

	/** The nearest empty Nanite Chamber within {@link #SETTLE_REACH} of {@code at}, in loaded land, or null. */
	static net.minecraft.core.BlockPos chamberNear(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos at) {
		net.minecraft.core.BlockPos best = null;
		double nearest = Double.MAX_VALUE;
		for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(at.offset(-SETTLE_REACH, -3, -SETTLE_REACH),
			at.offset(SETTLE_REACH, 3, SETTLE_REACH))) {
			if (!level.isLoaded(pos)) {
				continue;
			}
			net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
			if (!state.is(com.jaymospowers.power.nanite.chamber.Chambers.CHAMBER_BLOCK)
				|| state.getValue(com.jaymospowers.power.nanite.chamber.NaniteChamberBlock.FULL)) {
				continue; // (one with someone's swarm in it is taken)
			}
			double distance = pos.distSqr(at);
			if (distance < nearest) {
				nearest = distance;
				best = pos.immutable();
			}
		}
		return best;
	}

	/**
	 * The Mad Tinkerer's offer to mend a worn Octo Core's arms (null when nothing is worn): he names the price for every
	 * worn arm, takes it (Kingdoms' coin of the place, or emeralds), and every arm is whole again.
	 */
	private static ZFighterNpcs.Option mendOcto(ServerPlayer player, net.minecraft.world.entity.LivingEntity scientist, Runnable back) {
		int worn = com.jaymospowers.rig.RigOctoArms.wornArms(player);
		if (worn <= 0) {
			return null;
		}
		int silver = worn * com.jaymospowers.rig.RigOctoArms.TINKER_SILVER, emeralds = worn * com.jaymospowers.rig.RigOctoArms.TINKER_EMERALDS;
		Component price = com.jaymospowers.implant.Fitting.price(player, silver, emeralds);
		return ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.octo_mend", true, () -> ZFighterNpcs.ask(player, scientist,
			Component.translatable("talk.jaymospowers.tinkerer.octo_mend.ask", worn, price),
			java.util.List.of(
				ZFighterNpcs.Option.of("talk.jaymospowers.tinkerer.octo_mend.pay", true, () -> {
					// the arms may have changed while he talked: look again before taking anything
					String said;
					if (com.jaymospowers.rig.RigOctoArms.wornArms(player) != worn) {
						said = "talk.jaymospowers.tinkerer.octo_mend.changed";
					} else if (!com.jaymospowers.implant.Fitting.charge(player, silver, emeralds)) {
						said = "talk.jaymospowers.tinkerer.octo_mend.poor";
					} else {
						com.jaymospowers.rig.RigOctoArms.mendAll(player);
						said = "talk.jaymospowers.tinkerer.octo_mend.done";
					}
					ZFighterNpcs.ask(player, scientist, Component.translatable(said, price),
						java.util.List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}, price),
				ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back))), worn);
	}

	private static void say(ServerPlayer player, Component name, String key) {
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_scientist_says", name, Component.translatable(key))
			.withStyle(ChatFormatting.AQUA));
	}

	/** "32 Iron Ingot, 8 Block of Redstone ...", marked with what is still missing. */
	private static MutableComponent partsList(ServerPlayer player) {
		MutableComponent list = Component.empty();
		for (int i = 0; i < PARTS.length; i++) {
			int have = count(player, PARTS[i]);
			if (i > 0) {
				list.append(Component.literal(", "));
			}
			list.append(Component.literal(Math.min(have, PARTS_COUNT[i]) + "/" + PARTS_COUNT[i] + " ")).append(new ItemStack(PARTS[i]).getHoverName());
		}
		if (ZFighterRebuildBeats.wantsCore(player)) {
			// (D2) and one part from a wreck, not a shop
			list.append(Component.literal(", " + (ZFighterRebuildBeats.coreSlot(player) >= 0 ? 1 : 0) + "/1 "))
				.append(Component.translatable("item.jaymospowers.pod_heart"));
		}
		return list;
	}

	private static int count(ServerPlayer player, Item item) {
		int total = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(item)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	private static boolean hasParts(ServerPlayer player) {
		if (player.isCreative()) {
			return true;
		}
		for (int i = 0; i < PARTS.length; i++) {
			if (count(player, PARTS[i]) < PARTS_COUNT[i]) {
				return false;
			}
		}
		return !ZFighterRebuildBeats.wantsCore(player) || ZFighterRebuildBeats.coreSlot(player) >= 0;
	}

	private static void takeParts(ServerPlayer player) {
		if (player.isCreative()) {
			return;
		}
		int heart = ZFighterRebuildBeats.wantsCore(player) ? ZFighterRebuildBeats.coreSlot(player) : -1;
		if (heart >= 0) {
			player.getInventory().getItem(heart).shrink(1);
		}
		for (int part = 0; part < PARTS.length; part++) {
			int left = PARTS_COUNT[part];
			for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
				ItemStack stack = player.getInventory().getItem(i);
				if (stack.is(PARTS[part])) {
					int take = Math.min(left, stack.getCount());
					stack.shrink(take);
					left -= take;
				}
			}
		}
	}

	// ---------------------------------------------------------------- the test fight

	private static void startTest(ServerPlayer player, Entity scientist) {
		ServerLevel level = player.level();
		// (0.17.135) an android mech from the future, not an iron golem
		FutureMech unit = FutureMachines.ANDROID_MECH.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (unit == null) {
			return;
		}
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		Vec3 side = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
			BlockPos.containing(player.getX() + side.x * 7.0, 0.0, player.getZ() + side.z * 7.0));
		unit.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, player.getYRot() + 180.0F, 0.0F);
		var health = unit.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(TEST_HEALTH);
		}
		var armor = unit.getAttribute(Attributes.ARMOR);
		if (armor != null) {
			armor.setBaseValue(TEST_ARMOR);
		}
		var damage = unit.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage != null) {
			damage.setBaseValue(TEST_DAMAGE);
		}
		unit.setHealth((float)TEST_HEALTH);
		unit.setCustomName(Component.translatable("entity.jaymospowers.test_unit"));
		unit.setCustomNameVisible(true);
		unit.setGlowingTag(true);
		unit.setPersistenceRequired();
		unit.addTag(TEST_TAG);
		unit.setTarget(player);
		level.addFreshEntity(unit);
		TEST_OWNERS.put(unit.getUUID(), player.getUUID());
		TEST_UNITS.put(player.getUUID(), unit.getUUID());
		TEST_STARTS.put(player.getUUID(), level.getGameTime());
		// (D3) it copies you, and he calls the fight
		ZFighterRebuildBeats.testBegins(player, unit, scientist);
		level.sendParticles(MagicFx.CRACKLE, unit.getX(), unit.getY() + 1.5, unit.getZ(), 30, 0.5, 1.0, 0.5, 0.3);
		level.playSound(null, unit.getX(), unit.getY(), unit.getZ(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 1.5F, 0.6F);
		level.playSound(null, unit.getX(), unit.getY(), unit.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.2F, 1.4F);
	}

	/** Once a second: keep each unit on its fighter, and end the test when it is won, lost or abandoned. */
	private static void tests(MinecraftServer server, long now) {
		// walk a copy: passed() removes the owner's entry from TEST_UNITS when a unit is beaten
		for (Map.Entry<UUID, UUID> entry : new java.util.ArrayList<>(TEST_UNITS.entrySet())) {
			if (TEST_UNITS.get(entry.getKey()) != entry.getValue()) {
				continue;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			Entity unit = null;
			if (owner != null) {
				unit = owner.level().getEntity(entry.getValue());
			}
			boolean over = owner == null || unit == null || !unit.isAlive() || !owner.isAlive()
				|| now - TEST_STARTS.getOrDefault(entry.getKey(), now) > TEST_LIFE || unit.distanceToSqr(owner) > TEST_LEASH * TEST_LEASH;
			if (over) {
				if (unit != null && unit.isAlive()) {
					unit.discard();
				}
				TEST_OWNERS.remove(entry.getValue());
				TEST_STARTS.remove(entry.getKey());
				TEST_UNITS.remove(entry.getKey(), entry.getValue());
				if (owner != null) {
					ZFighterRebuildBeats.testEnds(owner, entry.getValue(), false);
				}
				if (owner != null && stage(owner) == TEST_STAGE) {
					owner.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_scientist_test_failed").withStyle(ChatFormatting.AQUA));
				}
				continue;
			}
			if (unit instanceof Mob mob && mob.getTarget() != owner) {
				mob.setTarget(owner);
			}
			if (unit != null && com.jaymospowers.core.wounds.Downed.isDowned(unit)) {
				// (a downed unit is a beaten one)
				passed(owner, unit.getUUID());
				unit.discard();
				TEST_UNITS.remove(entry.getKey(), entry.getValue());
			}
		}
	}

	private static void passed(ServerPlayer player, UUID unit) {
		ZFighterRebuildBeats.testEnds(player, unit, true);
		TEST_OWNERS.remove(unit);
		TEST_UNITS.remove(player.getUUID());
		TEST_STARTS.remove(player.getUUID());
		if (stage(player) != TEST_STAGE) {
			return;
		}
		player.setAttached(STAGE, OPERATION_STAGE);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_scientist_test_passed").withStyle(ChatFormatting.AQUA));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.2F);
	}

	// ---------------------------------------------------------------- the operation

	private static void operate(ServerPlayer player, Entity scientist) {
		if (player.getHealth() < OPERATION_HEALTH && !player.isCreative()) {
			say(player, scientist.getDisplayName(), "message.jaymospowers.zfighter_scientist_too_weak");
			return;
		}
		say(player, scientist.getDisplayName(), "message.jaymospowers.zfighter_scientist_operating");
		OPERATIONS.put(player.getUUID(), new Operation(scientist.getUUID()));
		// (D4) on his table: the camera yours, looking up at him; the world dull but for his humming
		ZFighterRebuildBeats.tableBegins(player, scientist);
	}

	private static void operations(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Operation>> it = OPERATIONS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Operation> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Operation operation = entry.getValue();
			Entity scientist = player == null ? null : player.level().getEntity(operation.scientist);
			if (player != null && player.isAlive() && TinkererEchoes.owed(operation.scientist)) {
				// (he was killed over you: hold still, his echo is a breath away and finishes the job)
				player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 10, false, false));
				continue;
			}
			if (player == null || !player.isAlive() || scientist == null || !scientist.isAlive() || scientist.distanceToSqr(player) > OPERATION_NEAR * OPERATION_NEAR) {
				it.remove();
				if (player != null) {
					ZFighterRebuildBeats.tableEnds(player, false);
					player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_scientist_interrupted").withStyle(ChatFormatting.AQUA));
				}
				continue;
			}
			ServerLevel level = player.level();
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 10, false, false));
			player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 5, 128, false, false));
			// (D4) the table's scene: held while the raider creeps up; spoiled if he gets to the Tinkerer
			int beat = ZFighterRebuildBeats.tableTick(player, scientist, operation.ticks);
			if (beat == ZFighterRebuildBeats.SPOILED) {
				it.remove();
				ZFighterRebuildBeats.tableEnds(player, false);
				player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_scientist_interrupted").withStyle(ChatFormatting.AQUA));
				continue;
			}
			if (beat == ZFighterRebuildBeats.HOLD) {
				continue;
			}
			operation.ticks++;
			if (operation.ticks % 2 == 0) {
				level.sendParticles(MagicFx.CRACKLE, true, false, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.4, 0.8, 0.4, 0.25);
			}
			if (operation.ticks % 20 == 0) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.6F, 1.6F);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.8F, 1.5F);
				float pain = Math.min(OPERATION_PAIN / (OPERATION_TICKS / 20), Math.max(0.0F, player.getHealth() - 2.0F));
				if (pain > 0.0F && !player.isCreative()) {
					player.hurtServer(level, level.damageSources().magic(), pain);
				}
			}
			if (operation.ticks >= OPERATION_TICKS) {
				it.remove();
				rebuilt(player, scientist);
			}
		}
	}

	/** {@code dead}'s echo {@code echo} takes over whatever operation he was in the middle of. */
	static void handOver(UUID dead, UUID echo) {
		for (Operation operation : OPERATIONS.values()) {
			if (operation.scientist.equals(dead)) {
				operation.scientist = echo;
			}
		}
	}

	/** The operation is done: he is an android. */
	private static void rebuilt(ServerPlayer player, Entity scientist) {
		ServerLevel level = player.level();
		player.setAttached(STAGE, DONE);
		ZFighterPower.Live live = ZFighterPower.live(player);
		// (0.17.93) he brings you round: up off the table if you went down, whole, and none of the operation's weight left on you
		if (Downed.isDowned(player)) {
			Downed.undo(level, player);
		}
		player.removeEffect(MobEffects.SLOWNESS);
		player.removeEffect(MobEffects.JUMP_BOOST);
		player.setHealth(player.getMaxHealth());
		live.ki = ZFighterPower.maxKi(player);
		ZFighterBranchForms.grant(player, ZFighterBranchForms.OVERDRIVE);
		ZFighterPower.refresh(player, live);
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
		if (bolt != null) {
			bolt.snapTo(player.getX(), player.getY(), player.getZ());
			bolt.setVisualOnly(true);
			level.addFreshEntity(bolt);
		}
		level.sendParticles(MagicFx.LIGHT, true, false, player.getX(), player.getY() + 1.0, player.getZ(), 60, 0.5, 0.9, 0.5, 0.2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.5F, 1.2F);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_android_done").withStyle(ChatFormatting.AQUA));
		// (the Tinkerer's Children, TC4) if you brought his runaway in, its parts are in you now, and he says so
		ZFighterChildren.rebuilt(player);
		// (D5) you stand and look at your hands; he has you jump, hit a tree, say your name; and he'll look in on you
		ZFighterRebuildBeats.rebuilt(player, scientist);
	}
}
