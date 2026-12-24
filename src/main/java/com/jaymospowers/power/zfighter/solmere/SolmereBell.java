package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Perch;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.ZFighterTales;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Ones Who Carved the Sea (Andy's tale, 2026-12-24; Jaymo's Kingdoms tells it, {@code the_ones_who_carved_the_sea}): Harrod,
 * the last man alive who helped carve the ring of sea, and the bell at the bottom of it that he was told not to ring.
 * <ul>
 * <li><b>One story to a world</b> ({@link Story}, on Solmere): whoever is in the tale is in the same one, and it goes on for them all.</li>
 * <li><b>Harrod</b> sits on the shore, for anyone to talk to; the tale is for those with leave to stay, and those born Solmeri.</li>
 * <li><b>The bell</b> hangs at the end of {@link SolmereStreet}. Whoever has it sinks whenever they stop swimming ({@link #WEIGHT}). Left
 * anywhere, it is back on its post, till it has once been brought up into the air.</li>
 * <li><b>Across</b>, he rides on the back of whoever takes him to the nearest wild shore, and rings it for Kessa and her hunters.
 * <b>In the square</b> it is hung for the city to hear. <b>By his bed</b> nobody hears it at all.</li>
 * <li>A few days later he is dead ({@link Stage#GONE}), and what everyone says goes by where the bell is.</li>
 * </ul>
 */
public final class SolmereBell {
	static final String TALE = "the_ones_who_carved_the_sea";
	/** On everyone here who is made for this and not kept, on the bell as an item, and on his boots. */
	static final String GUEST_TAG = "jaymospowers_solmere_bell_guest", THING = "jaymospowers_solmere_bell", BOOTS_TAG = "jaymospowers_solmere_boots",
		CLOTH_TAG = "jaymospowers_solmere_cloth";
	/** Where he sits, where his boots are, and where the bell stands beside him. */
	static final BlockPos SEAT = new BlockPos(189, 63, -534), BESIDE = new BlockPos(188, 63, -534);
	private static final Vec3 BOOTS = new Vec3(190.35, 63.02, -533.35);
	/** The square: under the bell, between its posts. */
	static final BlockPos SQUARE = new BlockPos(-54, 66, -360);
	/** The bed in his house. */
	static final BlockPos BED = new BlockPos(214, 64, -481);

	// ---- tuning ----
	/** Everything here is looked at this often (ticks); a line of talk is left this long. */
	static final int LOOKS = 10, SAYS = 80;
	/** He and the others are there with a player this near, and gone with none within {@link #LEAVES}. */
	static final double THERE = 72.0, LEAVES = 96.0;
	/** What the bell adds to the pull on whoever has it in the water: more than treading water makes up for, nothing to a swimmer. */
	private static final double WEIGHT = 0.75;
	private static final Identifier HEAVY = JaymosPowers.id("solmere_bell_weight");
	/** It is heard this far when it comes up, and those who hear it stand for this long (ticks). */
	private static final double HEARD = 72.0;
	private static final int STAND = 100;
	/** The far shore: how far off it is looked for, a step at a time, how many places a tick, and how high over the sea it may be. */
	private static final int FAR_LEAST = 700, FAR_MOST = 2600, FAR_STEP = 24, BEARINGS = 23, PLACES = 6, BEACH = 6;
	private static final double SWEEP = 100.0;
	/** The island with the tower of light on it is nobody's far bank. */
	private static final int TOWER_X = 200, TOWER_Z = -1300, TOWER_KEEP = 260;
	/** They are at the far shore, at the square, or by his bed, this near. */
	private static final double ARRIVES = 40.0, SQUARE_NEAR = 22.0, BED_NEAR = 6.0, STRAYS = 40.0;
	/** Kessa's hunters: how many come with her, from how far, and how near they stop. */
	private static final int HUNTERS = 3;
	private static final double COME_FROM = 15.0, STOP = 4.5;
	/** He lives this much longer (ticks). */
	private static final int DAYS_LEAST = 2 * 24000, DAYS_MORE = 24000;
	/** A hunter comes to help this near the far shore, against anything with this much health. */
	private static final double HELPS = 260.0;
	private static final float GREAT = 40.0F;
	private static final int MOTES = 6;
	private static final DustParticleOptions GOLD = new DustParticleOptions(0xFFC84A, 1.0F);

	/**
	 * How far along it is: he sits there (and the bell is down there), the bell is up, he has one night, it is dark, he asks, then
	 * one of the three, then it has been settled and he is alive yet, and then he isn't.
	 */
	enum Stage {
		SITS, UP, NIGHT, DARK, ASKS, ACROSS, SQUARE, LEFT, SETTLED, GONE;

		static final Codec<Stage> CODEC = Codec.STRING.xmap(s -> valueOf(s.toUpperCase(Locale.ROOT)), s -> s.name().toLowerCase(Locale.ROOT));
	}

	/** What was done with the bell. */
	enum How {
		ACROSS(Stage.ACROSS), SQUARE(Stage.SQUARE), LEFT(Stage.LEFT);

		final Stage stage;

		How(Stage stage) {
			this.stage = stage;
		}

		static final Codec<How> CODEC = Codec.STRING.xmap(s -> valueOf(s.toUpperCase(Locale.ROOT)), How::key);

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** On Solmere: the stage, when it is over (game time), what was done, the far shore, where the bell hangs now, and how he and Kessa look. */
	record Story(Stage stage, long until, Optional<How> how, Optional<BlockPos> far, Optional<BlockPos> bell, CompoundTag harrod, CompoundTag kessa) {
		static final Codec<Story> CODEC = RecordCodecBuilder.create(i -> i.group(
			Stage.CODEC.fieldOf("stage").forGetter(Story::stage),
			Codec.LONG.fieldOf("until").forGetter(Story::until),
			How.CODEC.optionalFieldOf("how").forGetter(Story::how),
			BlockPos.CODEC.optionalFieldOf("far").forGetter(Story::far),
			BlockPos.CODEC.optionalFieldOf("bell").forGetter(Story::bell),
			CompoundTag.CODEC.optionalFieldOf("harrod", new CompoundTag()).forGetter(Story::harrod),
			CompoundTag.CODEC.optionalFieldOf("kessa", new CompoundTag()).forGetter(Story::kessa)).apply(i, Story::new));
		static final Story NEW = new Story(Stage.SITS, 0L, Optional.empty(), Optional.empty(), Optional.empty(), new CompoundTag(), new CompoundTag());

		Story at(Stage now, long until) {
			return new Story(now, until, how, far, bell, harrod, kessa);
		}

		Story chose(How now) {
			return new Story(now.stage, 0L, Optional.of(now), far, bell, harrod, kessa);
		}

		Story far(BlockPos at) {
			return new Story(stage, until, how, Optional.of(at), bell, harrod, kessa);
		}

		Story bell(BlockPos at) {
			return new Story(stage, until, how, far, Optional.of(at), harrod, kessa);
		}

		Story looks(CompoundTag his, CompoundTag hers) {
			return new Story(stage, until, how, far, bell, his, hers);
		}

		boolean before(Stage than) {
			return stage.ordinal() < than.ordinal();
		}
	}

	static final AttachmentType<Story> STORY = AttachmentRegistry.create(JaymosPowers.id("solmere_bell_story"), builder -> builder.persistent(Story.CODEC));
	/** On a player: they have the bell; they have him on their back. Neither outlives them. */
	static final AttachmentType<Boolean> CARRIES = AttachmentRegistry.create(JaymosPowers.id("solmere_bell_carries"), builder -> builder.persistent(Codec.BOOL));
	static final AttachmentType<Integer> RIDDEN = AttachmentRegistry.create(JaymosPowers.id("solmere_bell_ridden"), builder -> builder.persistent(Codec.INT));
	/** On a player: how it ended for them. */
	static final AttachmentType<How> KNOWN = AttachmentRegistry.create(JaymosPowers.id("solmere_bell_known"), builder -> builder.persistent(How.CODEC).copyOnDeath());

	/** Something being said and done, a beat at a time, for whoever it began with. */
	private static final class Scene {
		final How how;
		final UUID player;
		final Vec3 at;
		final List<Runnable> beats = new ArrayList<>();
		int beat;
		long next;

		Scene(How how, ServerPlayer player, Vec3 at) {
			this.how = how;
			this.player = player.getUUID();
			this.at = at;
		}
	}

	private static @Nullable Scene scene;
	private static @Nullable PathfinderMob harrod, kessa;
	/** The other island-born, and whoever has come to the square for it. */
	private static final List<PathfinderMob> HUNTING = new ArrayList<>(), CITY = new ArrayList<>();
	/** Whoever is out with a player against something, and what. */
	private record Help(PathfinderMob hunter, Mob beast) {
	}

	private static final Map<UUID, Help> HELP = new HashMap<>();
	/** Everyone by the shore stands till then (game time). */
	private static long standing;
	/** How far the far shore has been looked for. */
	private static int looked;
	/** When it was last rung at dusk (game time). */
	private static long rung = Long.MIN_VALUE / 2;
	private static boolean making;

	private SolmereBell() {
	}

	static void init() {
		SolmereStreet.init();
		ServerTickEvents.END_SERVER_TICK.register(SolmereBell::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			scene = null;
			harrod = null;
			kessa = null;
			HUNTING.clear();
			CITY.clear();
			HELP.clear();
			standing = 0L;
			looked = 0;
			rung = Long.MIN_VALUE / 2;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && is(item.getItem())) {
				// (let go of, it is back on its post, or with whoever has it)
				item.discard();
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (is(player.getItemInHand(hand)) && !level.isClientSide()) {
				return InteractionResult.FAIL;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer p && post(server, hit.getBlockPos())) {
				take(server, p);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, block) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer p && post(server, pos)) {
				take(server, p);
				return false;
			}
			// (nor does it come away from wherever it is put after that)
			return !(level instanceof ServerLevel server && server.dimension() == Solmere.LEVEL && state.is(Blocks.BELL)
				&& (pos.equals(BESIDE) || pos.equals(story(server).bell().orElse(null))));
		});
	}

	// ---- what the others ask ------------------------------------------------------------------------------------------------

	static Story story(ServerLevel level) {
		return level.getAttachedOrElse(STORY, Story.NEW);
	}

	private static void keep(ServerLevel level, Story story) {
		level.setAttached(STORY, story);
	}

	/** Whether {@code mob} is one of those made for this: nothing hurts them, and none fights but a hunter who has come to help. */
	static boolean is(Entity mob) {
		return mob.entityTags().contains(GUEST_TAG);
	}

	static boolean astray(PathfinderMob mob) {
		return !making && is(mob) && !tracked(mob);
	}

	private static boolean tracked(PathfinderMob mob) {
		return mob == harrod || mob == kessa || HUNTING.contains(mob) || CITY.contains(mob) || HELP.values().stream().anyMatch(h -> h.hunter() == mob);
	}

	/** What {@code mob} is out to help against, or null. */
	static @Nullable LivingEntity foe(PathfinderMob mob) {
		for (Help h : HELP.values()) {
			if (h.hunter() == mob && h.beast().isAlive() && h.beast().level() == mob.level()) {
				return h.beast();
			}
		}
		return null;
	}

	private static Component words(String key) {
		return Component.translatable("talk.jaymospowers.solmeri.bell." + key);
	}

	private static void say(@Nullable Entity who, String key) {
		if (who != null && !who.isRemoved()) {
			Solmeri.say(who, words(key));
		}
	}

	private static Option option(String key, Runnable pick) {
		return Option.of("talk.jaymospowers.solmeri.bell.ask." + key, true, pick);
	}

	/** Nothing said back: they go on. */
	private static Option silent(Runnable pick) {
		return Option.of("talk.jaymospowers.solmeri.letter.ask.wait", true, pick);
	}

	/** Whether {@code player} is in the tale. */
	private static boolean told(ServerPlayer player) {
		return !SolmereCameDown.told(player, TALE, "instance").isEmpty();
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code op} is one of the tale's: {@code bell_asked} (at once), {@code bell_up} (it is out of the water), {@code bell_told}
	 * (he has said what it is), {@code bell_say} (what was chosen: {@code across}, {@code square} or {@code left}), {@code bell_end} (it is done).
	 */
	public static boolean op(String op) {
		return op.startsWith("bell_");
	}

	public static @Nullable String check(ServerPlayer player, String op) {
		ServerLevel level = player.level().getServer().getLevel(Solmere.LEVEL);
		return level == null ? null : check(player, op, story(level));
	}

	static @Nullable String check(ServerPlayer player, String op, Story s) {
		return switch (op) {
			case "bell_asked" -> "done";
			case "bell_up" -> s.before(Stage.UP) ? null : "done";
			case "bell_told" -> s.before(Stage.NIGHT) ? null : "done";
			case "bell_say" -> s.how().map(How::key).orElse(null);
			case "bell_end" -> {
				if (s.before(Stage.SETTLED)) {
					yield null;
				}
				s.how().ifPresent(how -> player.setAttached(KNOWN, how));
				yield "done";
			}
			default -> null;
		};
	}

	// ---- the bell -------------------------------------------------------------------------------------------------------------

	static boolean is(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(THING, false);
	}

	static ItemStack bell() {
		ItemStack stack = new ItemStack(Items.BELL);
		CompoundTag tag = new CompoundTag();
		tag.putBoolean(THING, true);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		stack.set(DataComponents.MAX_STACK_SIZE, 1);
		stack.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.solmere_bell"));
		return stack;
	}

	/** Whether {@code pos} is the bell on its post, down there. */
	private static boolean post(ServerLevel level, BlockPos pos) {
		return level.dimension() == Solmere.LEVEL && pos.equals(SolmereStreet.bell()) && level.getBlockState(pos).is(Blocks.BELL) && SolmereStreet.stands(level);
	}

	/** Off its post, and into {@code player}'s arms; it will not come away for anyone who wasn't asked. */
	static void take(ServerLevel level, ServerPlayer player) {
		if (story(level).stage() != Stage.SITS || !told(player)) {
			level.playSound(null, SolmereStreet.bell(), SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 0.6F, 0.6F);
			return;
		}
		SolmereStreet.bell(level, false);
		level.playSound(null, SolmereStreet.bell(), SoundEvents.LEAD_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
		give(player);
	}

	private static void give(ServerPlayer player) {
		player.setAttached(CARRIES, true);
		player.getInventory().placeItemBackInInventory(bell(), Prediction.SERVER_ONLY);
	}

	private static boolean has(ServerPlayer player) {
		return player.getInventory().contains(SolmereBell::is) || is(player.containerMenu.getCarried());
	}

	/** It is out of {@code player}'s hands. */
	private static void letGo(ServerPlayer player) {
		player.removeAttached(CARRIES);
		weigh(player, false);
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (is(player.getInventory().getItem(i))) {
				player.getInventory().setItem(i, ItemStack.EMPTY);
			}
		}
		if (is(player.containerMenu.getCarried())) {
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	private static void weigh(ServerPlayer player, boolean on) {
		AttributeInstance pull = player.getAttribute(Attributes.GRAVITY);
		if (pull == null || on == pull.hasModifier(HEAVY)) {
			return;
		}
		if (on) {
			pull.addTransientModifier(new AttributeModifier(HEAVY, WEIGHT, AttributeModifier.Operation.ADD_VALUE));
		} else {
			pull.removeModifier(HEAVY);
		}
	}

	/** One look at {@code player}'s hands. */
	private static void hands(ServerLevel level, ServerPlayer player) {
		boolean here = player.level() == level;
		if (!player.getAttachedOrElse(CARRIES, false)) {
			if (has(player)) {
				letGo(player);
			}
			return;
		}
		Story s = story(level);
		if (!here || s.stage().ordinal() > Stage.UP.ordinal() || s.stage() == Stage.SITS && (!has(player) || !told(player))) {
			letGo(player);
			return;
		}
		if (s.stage() == Stage.UP && !has(player)) {
			player.getInventory().placeItemBackInInventory(bell(), Prediction.SERVER_ONLY);
		}
		if (s.stage() == Stage.SITS && !player.isUnderWater() && player.getY() > SolmereStreet.SEA - 3) {
			// (it sounds, by itself)
			keep(level, s.at(Stage.UP, 0L));
			ring(level, player.position(), 3.0F);
			standing = level.getGameTime() + STAND;
		}
	}

	private static void ring(ServerLevel level, Vec3 at, float loud) {
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, loud, 0.75F);
	}

	private static void ring(ServerLevel level, BlockPos at, Direction from) {
		if (level.getBlockState(at).getBlock() instanceof BellBlock bell) {
			bell.attemptToRing(level, at, from);
		}
	}

	// ---- him, on the shore -------------------------------------------------------------------------------------------------------

	/** What they wear: the city's uniform, any of the plain wools, or (0 up) that one of them. */
	private static final int UNIFORM = -2, ANY = -1;

	private static @Nullable PathfinderMob guest(ServerLevel level, Vec3 at, int standing, boolean female, int wool) {
		making = true;
		try {
			PathfinderMob mob = Solmeri.make(level, at, level.getRandom().nextFloat() * 360.0F, standing, female);
			if (mob != null) {
				mob.addTag(GUEST_TAG);
				if (wool != UNIFORM) {
					// (in clothes of their own, not the city's)
					KingdomsCompat.call("CameDown", "wool", new Class<?>[] {PathfinderMob.class, int.class}, null, mob, wool);
					Solmeri.become(mob, standing);
				}
			}
			return mob;
		} finally {
			making = false;
		}
	}

	/** Him, at {@code at}: the same face every time, white-haired, with gold over both shoulders. */
	private static @Nullable PathfinderMob him(ServerLevel level, Vec3 at, boolean goodCoat) {
		PathfinderMob mob = guest(level, at, Solmeri.ORDINARY, false, goodCoat ? UNIFORM : 0);
		if (mob == null) {
			return null;
		}
		Story s = story(level);
		CompoundTag look = s.harrod();
		if (look.isEmpty()) {
			look = Solmeri.look(mob);
			look.putInt("dye", 0xDCDCD6);
			keep(level, s.looks(look, s.kessa()));
		}
		Solmeri.seenBefore(mob, "Harrod", look);
		KingdomsCompat.call("Gravitas", "whole", new Class<?>[] {LivingEntity.class}, null, mob);
		return mob;
	}

	/** Where he is to be found just now: null on somebody's back, while a scene has him, and once he is dead. */
	private static @Nullable Vec3 place(ServerLevel level, Story s) {
		if (scene != null || s.stage() == Stage.GONE || s.stage() == Stage.SQUARE || s.stage() == Stage.LEFT || s.stage() == Stage.ACROSS && rider(level) != null) {
			return null;
		}
		if (s.how().orElse(null) == How.ACROSS && s.bell().isPresent()) {
			return under(level, s.bell().get(), 1);
		}
		return Vec3.atBottomCenterOf(SEAT);
	}

	private static @Nullable ServerPlayer rider(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (player.hasAttached(RIDDEN)) {
				return player;
			}
		}
		return null;
	}

	private static boolean near(ServerLevel level, Vec3 at, double range) {
		return level.isPositionEntityTicking(BlockPos.containing(at)) && level.getNearestPlayer(at.x, at.y, at.z, range, false) != null;
	}

	private static void him(ServerLevel level, Story s) {
		if (harrod != null && harrod.isRemoved()) {
			harrod = null;
		}
		Vec3 at = place(level, s);
		if (at == null) {
			if (harrod != null && scene == null && rider(level) == null) {
				harrod.discard();
				harrod = null;
			}
			return;
		}
		if (harrod != null && (harrod.distanceToSqr(at) > 9.0 || !near(level, at, LEAVES))) {
			sit(harrod, null);
			harrod.discard();
			harrod = null;
		}
		if (harrod == null && near(level, at, THERE)) {
			harrod = him(level, at, false);
		}
		if (harrod != null) {
			if (!harrod.isPassenger()) {
				harrod.setOnGround(true);
				// (his feet in the sea, or looking back over it)
				sit(harrod, s.stage() == Stage.SETTLED && s.how().orElse(null) == How.ACROSS ? Vec3.atCenterOf(SEAT) : at.add(0.0, 0.0, -20.0));
			}
			SolmereArms.show(harrod, LOOKS * 3);
		}
	}

	/** {@code mob} sits down facing {@code face}, or gets up. */
	private static void sit(PathfinderMob mob, @Nullable Vec3 face) {
		if (face != null) {
			KingdomsCompat.call("GroundSeats", "sitDown", new Class<?>[] {Mob.class, Vec3.class}, null, mob, face);
		} else {
			KingdomsCompat.call("GroundSeats", "standUp", new Class<?>[] {Mob.class}, null, mob);
		}
	}

	/** What is by him on the sand: his boots, for good, and the bell while he has it there. */
	private static void sand(ServerLevel level, Story s) {
		if (!level.isPositionEntityTicking(SEAT) || !near(level, Vec3.atCenterOf(SEAT), LEAVES)) {
			return;
		}
		if (level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(SEAT).inflate(4.0), d -> d.entityTags().contains(BOOTS_TAG)).isEmpty()) {
			SolmereStreet.thing(level, BOOTS.add(0.0, 0.28, 0.0), new ItemStack(Items.LEATHER_BOOTS), 0.6F, 0.0F, 25.0F, 0.0F, BOOTS_TAG);
		}
		boolean want = !s.before(Stage.NIGHT) && s.before(Stage.SQUARE) && s.bell().isEmpty() && scene == null && rider(level) == null;
		if (want != level.getBlockState(BESIDE).is(Blocks.BELL)) {
			level.setBlock(BESIDE, want ? Blocks.BELL.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	// ---- what he says -------------------------------------------------------------------------------------------------------------

	/** Whether {@code npc} is one of these, or has a word about it, and says it to {@code player}. */
	static boolean talk(ServerPlayer player, PathfinderMob npc) {
		if (!is(npc)) {
			return false;
		}
		Story s = story(player.level());
		if (npc == harrod) {
			return harrod(player, npc, s);
		}
		boolean gone = s.stage() == Stage.GONE;
		if (npc == kessa && scene == null) {
			ZFighterNpcs.ask(player, npc, words(gone ? "after.kessa" : "kessa.eat"), List.of());
		} else if (HUNTING.contains(npc) && scene == null) {
			ZFighterNpcs.ask(player, npc, words("after.island"), List.of());
		}
		return true;
	}

	private static boolean harrod(ServerPlayer player, PathfinderMob him, Story s) {
		if (scene != null) {
			return true;
		}
		boolean told = told(player);
		if (!told && !s.before(Stage.UP) && s.before(Stage.SETTLED) && SolmereVisitors.welcome(player) && ZFighterTales.found(player, TALE, him)) {
			// (it is under way already, with somebody else: they are in it from here)
			told = true;
		}
		switch (s.stage()) {
			case SITS -> {
				if (!told && !SolmereVisitors.welcome(player)) {
					return false;
				}
				if (told) {
					asks(player, him);
				} else {
					opens(player, him);
				}
			}
			case UP -> {
				boolean brought = player.getAttachedOrElse(CARRIES, false);
				if (told && (brought || player.level().players().stream().noneMatch(p -> p.getAttachedOrElse(CARRIES, false)))) {
					rope(player, him, 0);
				} else {
					ZFighterNpcs.ask(player, him, words("sea"), List.of());
				}
			}
			case NIGHT, DARK -> ZFighterNpcs.ask(player, him, words("night"), List.of());
			case ASKS -> ZFighterNpcs.ask(player, him, words("say"), !told ? List.of() : List.of(
				option("across", () -> choose(player, How.ACROSS)), option("square", () -> choose(player, How.SQUARE)), option("left", () -> choose(player, How.LEFT))));
			case ACROSS -> {
				if (told && s.bell().isPresent()) {
					// (whoever took him over went off in the middle of it)
					arrive(player.level(), player, s.bell().get());
				} else if (told) {
					up(player);
				} else {
					ZFighterNpcs.ask(player, him, words("sea"), List.of());
				}
			}
			case SETTLED -> ZFighterNpcs.ask(player, him, words(switch (s.how().orElse(How.SQUARE)) {
				case ACROSS -> "across.mid";
				case SQUARE -> "rope.3";
				case LEFT -> "left.1";
			}), List.of());
			default -> {
			}
		}
		return true;
	}

	/** What he says first goes by who has come. */
	private static void opens(ServerPlayer player, PathfinderMob him) {
		boolean born = player.entityTags().contains(SolmereVisitors.BLOOD_TAG), throne = SolmereThrone.holds(player);
		String first = throne ? "first.throne" : born ? SolmereArms.ringward(player) ? "first.island" : "first.city"
			: SolmereHearing.known(player.level().getServer()) ? "first.letter" : null;
		Runnable four = () -> ZFighterNpcs.ask(player, him, words("sea"), List.of(silent(() -> asks(player, him))));
		// (whoever was born here is not told that they aren't from here)
		Runnable one = born ? four : () -> ZFighterNpcs.ask(player, him, words("sit"), List.of(silent(four)));
		if (first == null) {
			one.run();
		} else {
			ZFighterNpcs.ask(player, him, words(first), List.of(silent(one)));
		}
	}

	private static void asks(ServerPlayer player, PathfinderMob him) {
		List<Option> options = new ArrayList<>();
		for (String reply : List.of("own", "what", "carved")) {
			options.add(option(reply, () -> {
				ZFighterNpcs.ask(player, him, words("reply." + reply), List.of());
				begins(player, him);
			}));
		}
		ZFighterNpcs.ask(player, him, words("thing"), options);
	}

	/** {@code player} will go: he points, and that is all. */
	private static void begins(ServerPlayer player, PathfinderMob him) {
		if (!told(player)) {
			ZFighterTales.found(player, TALE, him);
		}
		Vec3 out = Vec3.atCenterOf(SolmereStreet.AT.offset(SolmereStreet.LONG / 2, 30, SolmereStreet.WIDE / 2));
		him.getLookControl().setLookAt(out.x, out.y, out.z, 30.0F, 30.0F);
		him.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		SolmereArms.glint(him);
	}

	/** The bell is by him, and he says what it is. */
	private static void rope(ServerPlayer player, PathfinderMob him, int line) {
		if (line < 3) {
			ZFighterNpcs.ask(player, him, words("rope." + line), List.of(silent(() -> rope(player, him, line + 1))));
			return;
		}
		List<Option> options = new ArrayList<>();
		for (String reply : List.of("boy", "other", "rang")) {
			options.add(option(reply, () -> ZFighterNpcs.ask(player, him, words("reply." + reply), List.of(silent(() -> night(player, him))))));
		}
		ZFighterNpcs.ask(player, him, words("rope.3"), options);
	}

	private static void night(ServerPlayer player, PathfinderMob him) {
		ServerLevel level = player.level();
		if (story(level).stage() == Stage.UP) {
			for (ServerPlayer p : level.players()) {
				if (p.getAttachedOrElse(CARRIES, false)) {
					letGo(p);
				}
			}
			keep(level, story(level).at(Stage.NIGHT, 0L));
		}
		ZFighterNpcs.ask(player, him, words("night"), List.of());
	}

	static void choose(ServerPlayer player, How how) {
		ServerLevel level = player.level();
		if (story(level).stage() != Stage.ASKS) {
			return;
		}
		keep(level, story(level).chose(how));
		if (how == How.ACROSS) {
			up(player);
		} else if (harrod != null) {
			// (he goes on ahead)
			sit(harrod, null);
			SolmereThrone.go(harrod, level.getGameTime());
			harrod = null;
		}
	}

	/** Now and then what {@code npc}, one of the city, has to say to {@code player} is about him, or the bell; else null. */
	static @Nullable Component after(ServerPlayer player, PathfinderMob npc) {
		if (player.level().dimension() != Solmere.LEVEL || Solmeri.standing(npc) == Solmeri.RULER) {
			return null;
		}
		String key = after(story(player.level()), Solmeri.child(npc), SolmereVisitors.welcome(player), npc.getRandom());
		return key == null ? null : words(key);
	}

	static @Nullable String after(Story s, boolean child, boolean welcome, RandomSource random) {
		if (random.nextInt(5) >= 2) {
			return null;
		}
		How how = s.how().orElse(null);
		boolean settled = !s.before(Stage.SETTLED), gone = s.stage() == Stage.GONE;
		if (child) {
			return settled && how == How.SQUARE ? "after.child" : null;
		}
		List<String> lines = new ArrayList<>();
		if (settled && how == How.SQUARE) {
			lines.add("after.square");
		}
		if (gone) {
			lines.add("after.seat");
			if (how == How.LEFT) {
				lines.add("after.left");
			}
		}
		if (s.stage() == Stage.SITS && welcome) {
			lines.add("before");
		}
		return lines.isEmpty() ? null : lines.get(random.nextInt(lines.size()));
	}

	// ---- across -----------------------------------------------------------------------------------------------------------------------

	private static boolean carriesHim(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping() && !Carry.isCarried(player);
	}

	/** Up on {@code player}'s back, the bell in his lap. */
	static void up(ServerPlayer player) {
		if (rider(player.level()) == null && carriesHim(player)) {
			player.setAttached(RIDDEN, 0);
			ride(player.level(), player, story(player.level()));
		}
	}

	/** One look at {@code player}, who has him on their back. {@link #RIDDEN}: 0 up, 1 has said he is heavy, 2 has said how wide it is. */
	private static void ride(ServerLevel level, ServerPlayer player, Story s) {
		if (s.stage() != Stage.ACROSS || !told(player) || !carriesHim(player) || player.level() != level) {
			player.removeAttached(RIDDEN);
			if (harrod != null && harrod.getVehicle() == player) {
				harrod.discard();
				harrod = null;
			}
			return;
		}
		if (scene != null) {
			return;
		}
		if (harrod != null && harrod.isRemoved()) {
			harrod = null;
		}
		if (harrod == null) {
			harrod = him(level, player.position(), false);
			if (harrod == null) {
				return;
			}
		}
		if (harrod.getVehicle() != player) {
			sit(harrod, null);
			harrod.stopRiding();
			harrod.setNoAi(true);
			harrod.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
			harrod.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BELL));
			Perch.onBack(player, harrod);
		}
		SolmereArms.show(harrod, LOOKS * 3);
		int said = player.getAttachedOrElse(RIDDEN, 0);
		double gone = flat(player.position(), Vec3.atCenterOf(SEAT));
		if (said == 0 && gone > 12.0) {
			player.setAttached(RIDDEN, 1);
			say(harrod, "across.leave");
			return;
		}
		BlockPos far = s.far().orElse(null);
		if (far == null) {
			return;
		}
		double left = flat(player.position(), Vec3.atCenterOf(far));
		if (said == 1 && left < gone) {
			player.setAttached(RIDDEN, 2);
			say(harrod, "across.mid");
		} else if (left < ARRIVES && level.isPositionEntityTicking(far)
			&& (player.onGround() || !level.noCollision(player, player.getBoundingBox().expandTowards(0.0, -3.0, 0.0)))) {
			arrive(level, player, branch(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, far)));
		}
	}

	private static double flat(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	/** Looks a little further for the nearest wild shore to the north of his, asking only the land's shape, so nothing is made there. */
	private static void seek(ServerLevel level) {
		ChunkGenerator generator = level.getChunkSource().getGenerator();
		int sea = generator.getSeaLevel() - 1, all = (FAR_MOST - FAR_LEAST) / FAR_STEP * BEARINGS;
		for (int i = 0; i < PLACES; i++, looked++) {
			if (looked >= all) {
				BlockPos any = Solmere.isle(level);
				looked = 0;
				if (any != null) {
					keep(level, story(level).far(any));
				}
				return;
			}
			int far = FAR_LEAST + looked / BEARINGS * FAR_STEP, b = looked % BEARINGS;
			// (straight across first, and then further to either side)
			double turn = Math.toRadians((b + 1) / 2 * (b % 2 == 0 ? 1 : -1) * SWEEP / (BEARINGS / 2)), east = Math.sin(turn), north = -Math.cos(turn);
			int x = SEAT.getX() + (int)(east * far), z = SEAT.getZ() + (int)(north * far);
			if (Solmere.inHomeland(x, z) || Math.hypot(x - TOWER_X, z - TOWER_Z) < TOWER_KEEP) {
				continue;
			}
			int bed = height(level, generator, x, z);
			if (bed > sea && bed <= sea + BEACH && height(level, generator, x + (int)(east * 40.0), z + (int)(north * 40.0)) > sea) {
				keep(level, story(level).far(new BlockPos(x, bed + 1, z)));
				return;
			}
		}
	}

	private static int height(ServerLevel level, ChunkGenerator generator, int x, int z) {
		return generator.getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
	}

	/** A branch by {@code far} with room under it for a bell and someone to ring it: a tree's, or an old dead one put there. Where the bell goes. */
	static BlockPos branch(ServerLevel level, BlockPos far) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(far.offset(-14, -4, -14), far.offset(14, 10, 14))) {
			double d = p.distSqr(far);
			if (d < bestD && level.getBlockState(p).is(BlockTags.LEAVES) && level.getBlockState(p.below()).isAir() && level.getBlockState(p.below(2)).isAir()
				&& SolmereCameDown.stands(level, p.below(3))) {
				best = p.immutable();
				bestD = d;
			}
		}
		if (best != null) {
			BlockState log = Blocks.OAK_LOG.defaultBlockState();
			for (BlockPos p : BlockPos.betweenClosed(best.offset(-4, -4, -4), best.offset(4, 4, 4))) {
				if (level.getBlockState(p).is(BlockTags.LOGS)) {
					log = level.getBlockState(p);
					break;
				}
			}
			level.setBlock(best, log.trySetValue(RotatedPillarBlock.AXIS, Direction.Axis.X), Block.UPDATE_ALL);
			return best.below();
		}
		BlockPos at = far;
		for (BlockPos p : BlockPos.withinBoxByManhattanDistance(far, 8, 4, 8)) {
			if (SolmereCameDown.stands(level, p) && SolmereCameDown.stands(level, p.east()) && level.getBlockState(p.above(3)).isAir()) {
				at = p.immutable();
				break;
			}
		}
		for (int y = 0; y < 5; y++) {
			level.setBlock(at.above(y), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), Block.UPDATE_ALL);
		}
		for (int x = 1; x < 3; x++) {
			level.setBlock(at.offset(x, 3, 0), Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), Block.UPDATE_ALL);
		}
		return at.offset(1, 2, 0);
	}

	/** The {@code n}th place to stand by what hangs at {@code bell}. */
	private static Vec3 under(ServerLevel level, BlockPos bell, int n) {
		for (int r = 1; r <= 4; r++) {
			for (BlockPos p : BlockPos.betweenClosed(bell.offset(-r, -4, -r), bell.offset(r, -1, r))) {
				if (Math.max(Math.abs(p.getX() - bell.getX()), Math.abs(p.getZ() - bell.getZ())) == r && SolmereCameDown.stands(level, p) && n-- <= 1) {
					return Vec3.atBottomCenterOf(p);
				}
			}
		}
		return Vec3.atBottomCenterOf(bell.below(2));
	}

	/** He is there, and the bell is to hang at {@code bell}. */
	private static void arrive(ServerLevel level, ServerPlayer player, BlockPos bell) {
		if (harrod == null || harrod.isRemoved()) {
			return;
		}
		Scene s = new Scene(How.ACROSS, player, Vec3.atCenterOf(bell));
		PathfinderMob him = harrod;
		s.beats.add(() -> {
			// (down by himself)
			player.removeAttached(RIDDEN);
			sit(him, null);
			him.stopRiding();
			him.setNoAi(false);
			Vec3 by = player.position().add(player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize());
			if (level.noCollision(him, him.getBoundingBox().move(by.subtract(him.position())))) {
				him.snapTo(by.x, by.y, by.z, player.getYRot(), 0.0F);
			}
			Vec3 to = under(level, bell, 1);
			him.getNavigation().moveTo(to.x, to.y, to.z, 0.6);
		});
		s.beats.add(() -> {
			Vec3 to = under(level, bell, 1);
			if (him.distanceToSqr(to) > 6.0) {
				him.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
			}
			him.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			level.setBlock(bell, SolmereStreet.hung(Direction.NORTH), Block.UPDATE_ALL);
			level.playSound(null, bell, SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 1.0F, 0.8F);
			pulls(him, bell);
			keep(level, story(level).bell(bell));
		});
		for (int i = 0; i < 2; i++) {
			float loud = 0.12F + i * 0.18F;
			s.beats.add(() -> {
				pulls(him, bell);
				ring(level, Vec3.atCenterOf(bell), loud);
			});
		}
		s.beats.add(() -> {
			pulls(him, bell);
			ring(level, bell, Direction.NORTH);
			ring(level, Vec3.atCenterOf(bell), 3.0F);
			islanders(level, bell, true);
		});
		s.beats.add(() -> {
		});
		s.beats.add(() -> say(kessa, "kessa.what"));
		s.beats.add(() -> say(him, "across.come"));
		s.beats.add(() -> {
			// (she looks at the sea for some time)
			if (kessa != null) {
				kessa.getLookControl().setLookAt(SEAT.getX(), kessa.getEyeY(), SEAT.getZ(), 30.0F, 30.0F);
			}
		});
		s.beats.add(() -> say(kessa, "kessa.late"));
		s.beats.add(() -> say(him, "across.yes"));
		s.beats.add(() -> say(kessa, "kessa.bell"));
		s.beats.add(() -> say(kessa, "kessa.who"));
		s.beats.add(() -> say(him, "across.shirt"));
		s.beats.add(() -> say(kessa, "kessa.eat"));
		s.beats.add(() -> settle(level));
		scene = s;
	}

	private static void pulls(@Nullable PathfinderMob mob, BlockPos bell) {
		if (mob != null) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(bell.getX() + 0.5, bell.getY() + 0.5, bell.getZ() + 0.5, 60.0F, 60.0F);
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
	}

	/** Kessa and her hunters: out of the trees to {@code bell}, or already by it. */
	private static void islanders(ServerLevel level, BlockPos bell, boolean come) {
		double turn = level.getRandom().nextDouble() * Math.PI;
		for (int i = 0; i <= HUNTERS; i++) {
			boolean she = i == 0;
			if (she && kessa != null && !kessa.isRemoved() || !she && HUNTING.size() >= HUNTERS) {
				continue;
			}
			Vec3 at = come ? away(level, bell, turn + i * Math.PI * 2.0 / (HUNTERS + 1)) : under(level, bell, 5 + i * 5);
			PathfinderMob mob = guest(level, at, Solmeri.WARRIOR, she || level.getRandom().nextBoolean(), she ? 3 : ANY);
			if (mob == null) {
				return;
			}
			// (it comes to their hand as our own stone javelin: CrudeTools)
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SPEAR));
			if (she) {
				Story s = story(level);
				CompoundTag look = s.kessa();
				if (look.isEmpty()) {
					look = Solmeri.look(mob);
					keep(level, s.looks(s.harrod(), look));
				}
				Solmeri.seenBefore(mob, "Kessa", look);
				kessa = mob;
			} else {
				HUNTING.add(mob);
			}
		}
	}

	/** Dry ground some way off {@code bell}, that way or near it. */
	private static Vec3 away(ServerLevel level, BlockPos bell, double turn) {
		for (int i = 0; i < 16; i++) {
			double a = turn + (i + 1) / 2 * (i % 2 == 0 ? 0.4 : -0.4);
			BlockPos p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bell.offset((int)(Math.cos(a) * COME_FROM), 0, (int)(Math.sin(a) * COME_FROM)));
			if (SolmereCameDown.stands(level, p)) {
				return Vec3.atBottomCenterOf(p);
			}
		}
		return under(level, bell, 8);
	}

	// ---- in the square -----------------------------------------------------------------------------------------------------------------

	/** Two posts and a beam over {@code feet}, and the bell under it. */
	static BlockPos hang(ServerLevel level, BlockPos feet) {
		for (int side : new int[] {-2, 2}) {
			for (int y = 0; y < 4; y++) {
				level.setBlock(feet.offset(side, y, 0), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		for (int x = -2; x <= 2; x++) {
			level.setBlock(feet.offset(x, 4, 0), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), Block.UPDATE_ALL);
		}
		level.setBlock(feet.above(3), SolmereStreet.hung(Direction.NORTH), Block.UPDATE_ALL);
		return feet.above(3);
	}

	private static void square(ServerLevel level, ServerPlayer player, BlockPos feet) {
		BlockPos bell = hang(level, feet);
		keep(level, story(level).bell(bell));
		Vec3 mid = Vec3.atBottomCenterOf(feet);
		if (harrod != null) {
			harrod.discard();
		}
		harrod = him(level, mid.add(0.0, 0.0, 1.0), true);
		PathfinderMob him = harrod;
		if (him == null) {
			return;
		}
		him.setYRot(0.0F);
		PathfinderMob warrior = city(level, mid.add(-3.0, 0.0, 1.6), Solmeri.WARRIOR, false), old = city(level, mid.add(3.0, 0.0, 1.6), Solmeri.ORDINARY, true);
		if (old != null) {
			CompoundTag look = Solmeri.look(old);
			look.putInt("dye", 0xC9C9C9);
			Solmeri.seenBefore(old, old.getName().getString(), look);
		}
		boolean holds = SolmereThrone.holds(player);
		// (from the steps up to the bridge)
		PathfinderMob ruler = holds ? null : city(level, mid.add(0.0, 1.0, -2.4), Solmeri.RULER, level.getRandom().nextBoolean());
		if (ruler != null) {
			SolmereThrone.Reign reign = SolmereThrone.reign(level.getServer());
			if (reign.crown() > 0) {
				Solmeri.seenBefore(ruler, reign.name(), reign.look());
			}
		}
		Scene s = new Scene(How.SQUARE, player, mid);
		s.beats.add(() -> {
		});
		s.beats.add(() -> say(him, "square.this"));
		s.beats.add(() -> say(warrior, "square.rang"));
		s.beats.add(() -> say(him, "square.ring"));
		s.beats.add(() -> {
			pulls(warrior, bell);
			ring(level, bell, Direction.NORTH);
			ring(level, Vec3.atCenterOf(bell), 2.0F);
		});
		s.beats.add(() -> say(old, "square.old"));
		if (holds) {
			s.beats.add(() -> {
				him.getLookControl().setLookAt(player, 60.0F, 60.0F);
				say(him, "square.throne");
			});
		} else {
			s.beats.add(() -> say(ruler, "square.leave"));
			s.beats.add(() -> {
			});
			s.beats.add(() -> say(ruler, "square.polish"));
		}
		s.beats.add(() -> settle(level));
		scene = s;
	}

	private static @Nullable PathfinderMob city(ServerLevel level, Vec3 at, int standing, boolean female) {
		PathfinderMob mob = guest(level, at, standing, female, UNIFORM);
		if (mob != null) {
			CITY.add(mob);
		}
		return mob;
	}

	// ---- by his bed --------------------------------------------------------------------------------------------------------------------------

	private static void bedside(ServerLevel level, ServerPlayer player, BlockPos bed) {
		clear(level);
		BlockPos by = null;
		for (BlockPos p : BlockPos.withinBoxByManhattanDistance(bed, 3, 0, 3)) {
			if (SolmereCameDown.stands(level, p)) {
				by = p.immutable();
				break;
			}
		}
		if (by == null) {
			by = player.blockPosition();
		}
		level.setBlock(by, Blocks.BELL.defaultBlockState(), Block.UPDATE_ALL);
		// (with a cloth over it)
		Display.BlockDisplay cloth = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		cloth.setBlockState(Blocks.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState());
		cloth.setTransformation(new Transformation(new Vector3f(-0.36F, 0.32F, -0.36F), new Quaternionf(), new Vector3f(0.72F, 0.56F, 0.72F), new Quaternionf()));
		cloth.addTag(CLOTH_TAG);
		cloth.snapTo(by.getX() + 0.5, by.getY(), by.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(cloth);
		keep(level, story(level).bell(by));
		Vec3 stand = null;
		for (BlockPos p : BlockPos.withinBoxByManhattanDistance(bed, 4, 0, 4)) {
			if (!p.equals(by) && SolmereCameDown.stands(level, p) && !player.getBoundingBox().intersects(new AABB(p))) {
				stand = Vec3.atBottomCenterOf(p);
				break;
			}
		}
		if (harrod != null) {
			harrod.discard();
		}
		harrod = him(level, stand == null ? player.position() : stand, false);
		PathfinderMob him = harrod;
		Scene s = new Scene(How.LEFT, player, Vec3.atCenterOf(bed));
		s.beats.add(() -> say(him, "left.0"));
		s.beats.add(() -> say(him, "left.1"));
		s.beats.add(() -> {
			if (him != null) {
				him.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			player.getInventory().placeItemBackInInventory(pick(level), Prediction.SERVER_ONLY);
			level.playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6F, 0.7F);
			settle(level);
		});
		scene = s;
	}

	/** His carving pick. */
	static ItemStack pick(ServerLevel level) {
		ItemStack stack = new ItemStack(Items.NETHERITE_PICKAXE);
		stack.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.harrods_pick"));
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.harrods_pick.lore").withStyle(ChatFormatting.GRAY))));
		enchant(level, stack, Enchantments.EFFICIENCY, 4);
		enchant(level, stack, Enchantments.UNBREAKING, 3);
		return stack;
	}

	private static void enchant(ServerLevel level, ItemStack stack, ResourceKey<Enchantment> with, int much) {
		stack.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(with), much);
	}

	// ---- settled --------------------------------------------------------------------------------------------------------------------------------

	/** It is done, and he has a few days. */
	static void settle(ServerLevel level) {
		Story s = story(level);
		keep(level, s.at(Stage.SETTLED, level.getGameTime() + DAYS_LEAST + level.getRandom().nextInt(DAYS_MORE)));
		long now = level.getGameTime();
		for (PathfinderMob mob : CITY) {
			SolmereThrone.go(mob, now);
		}
		CITY.clear();
		if (s.how().orElse(null) != How.ACROSS && harrod != null) {
			// (off to his place on the shore)
			SolmereThrone.go(harrod, now);
			harrod = null;
		}
	}

	/** Whether {@code mob} has something to do here, and does it. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		if (level.dimension() != Solmere.LEVEL) {
			return is(mob);
		}
		if (!is(mob)) {
			return hears(level, mob, now);
		}
		if (mob.isPassenger() || mob.isNoAi()) {
			return true;
		}
		Player near = level.getNearestPlayer(mob, 16.0);
		if (mob == kessa || HUNTING.contains(mob)) {
			BlockPos bell = story(level).bell().orElse(null);
			if (bell != null && flat(mob.position(), Vec3.atCenterOf(bell)) > STOP && mob.getNavigation().isDone()) {
				Vec3 to = under(level, bell, 5 + (mob == kessa ? 0 : HUNTING.indexOf(mob) + 1) * 5);
				if (mob.distanceToSqr(to) > 2.0) {
					mob.getNavigation().moveTo(to.x, to.y, to.z, scene != null ? 1.1 : 0.7);
				}
			}
		}
		Entity at = scene != null && mob != harrod && harrod != null ? harrod : near;
		if (at != null && mob.getNavigation().isDone() && !(mob == kessa && scene != null && scene.beat == 9)) {
			mob.getLookControl().setLookAt(at, 30.0F, 30.0F);
		}
		return true;
	}

	/** One of the city: the bell comes up out of the water, or is spoken of in the square, or there is an old man in the way. */
	private static boolean hears(ServerLevel level, PathfinderMob mob, long now) {
		Vec3 to = scene != null && scene.how == How.SQUARE ? scene.at : now < standing && mob.distanceToSqr(Vec3.atCenterOf(SEAT)) < HEARD * HEARD ? Vec3.atCenterOf(SEAT) : null;
		if (to != null && (now < standing || mob.distanceToSqr(to) < SQUARE_NEAR * SQUARE_NEAR) && !Brawl.flying(mob)) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(to.x, to.y + 1.0, to.z, 30.0F, 30.0F);
			return true;
		}
		if (harrod != null && harrod.isPassenger() && mob.distanceToSqr(harrod) < 9.0 && !Brawl.flying(mob)) {
			// (they walk round him)
			Vec3 off = mob.position().subtract(harrod.position()).multiply(1.0, 0.0, 1.0).add(0.01, 0.0, 0.01).normalize().scale(5.0);
			mob.getNavigation().moveTo(mob.getX() + off.x, mob.getY(), mob.getZ() + off.z, 0.6);
			return true;
		}
		return false;
	}

	// ---- its days ----------------------------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(Solmere.LEVEL);
		if (level == null) {
			return;
		}
		int ticks = server.getTickCount();
		if (level.players().isEmpty()) {
			if (ticks % LOOKS == 5) {
				days(level, story(level));
				server.getPlayerList().getPlayers().forEach(p -> {
					hands(level, p);
					p.removeAttached(RIDDEN);
				});
				if (tracking()) {
					nobody();
				}
			}
			return;
		}
		if (!SolmereMap.ready()) {
			return;
		}
		if (!SolmereStreet.stands(level) && near(level, Vec3.atCenterOf(SEAT), SolmereStreet.NEAR)) {
			SolmereStreet.tend(level);
		}
		if (story(level).far().isEmpty() && level.players().stream().anyMatch(SolmereBell::told)) {
			seek(level);
		}
		for (ServerPlayer player : level.players()) {
			weigh(player, player.getAttachedOrElse(CARRIES, false) && player.isInWater());
			if (ticks % MOTES == 0) {
				motes(level, player);
			}
		}
		if (ticks % LOOKS == 5) {
			look(server, level);
		}
	}

	private static boolean tracking() {
		return scene != null || harrod != null || kessa != null || !HUNTING.isEmpty() || !CITY.isEmpty() || !HELP.isEmpty();
	}

	private static void nobody() {
		scene = null;
		for (PathfinderMob mob : new PathfinderMob[] {harrod, kessa}) {
			if (mob != null) {
				mob.discard();
			}
		}
		harrod = null;
		kessa = null;
		HUNTING.forEach(Entity::discard);
		CITY.forEach(Entity::discard);
		HELP.values().forEach(h -> h.hunter().discard());
		HUNTING.clear();
		CITY.clear();
		HELP.clear();
	}

	/** His one night passes, and later his last few. */
	private static void days(ServerLevel level, Story s) {
		boolean dark = Math.floorMod(level.getDefaultClockTime(), 24000L) >= 13000L;
		if (s.stage() == Stage.NIGHT && dark) {
			keep(level, s.at(Stage.DARK, 0L));
		} else if (s.stage() == Stage.DARK && !dark) {
			keep(level, s.at(Stage.ASKS, 0L));
		} else if (s.stage() == Stage.SETTLED && level.getGameTime() >= s.until() && (harrod == null || harrod.isRemoved())) {
			// (out of sight)
			keep(level, s.at(Stage.GONE, 0L));
		}
	}

	private static void look(MinecraftServer server, ServerLevel level) {
		days(level, story(level));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			hands(level, player);
			if (player.hasAttached(RIDDEN)) {
				ride(level, player, story(level));
			}
		}
		Story s = story(level);
		if (s.stage() == Stage.SITS && SolmereStreet.stands(level) && level.isLoaded(SolmereStreet.bell()) && !level.getBlockState(SolmereStreet.bell()).is(Blocks.BELL)
			&& level.players().stream().noneMatch(p -> p.getAttachedOrElse(CARRIES, false))) {
			SolmereStreet.bell(level, true);
		}
		scene(level, s);
		s = story(level);
		if (s.stage() == Stage.GONE && s.how().orElse(null) == How.LEFT && s.bell().isPresent() && level.isPositionEntityTicking(s.bell().get())
			&& level.getBlockState(s.bell().get()).is(Blocks.BELL)) {
			// (for the goats)
			clear(level);
		}
		him(level, s);
		sand(level, s);
		farShore(level, s);
		help(level, s);
	}

	private static void scene(ServerLevel level, Story s) {
		long now = level.getGameTime();
		if (scene != null) {
			Scene on = scene;
			if (!(level.getPlayerByUUID(on.player) instanceof ServerPlayer player) || !player.isAlive() || player.position().distanceTo(on.at) > STRAYS * 1.5) {
				broken(level);
				return;
			}
			if (now < on.next) {
				return;
			}
			on.next = now + SAYS;
			on.beats.get(on.beat++).run();
			if (on.beat >= on.beats.size()) {
				scene = null;
			}
			return;
		}
		if (s.stage() != Stage.SQUARE && s.stage() != Stage.LEFT) {
			return;
		}
		BlockPos at = s.stage() == Stage.SQUARE ? SQUARE : BED;
		double near = s.stage() == Stage.SQUARE ? SQUARE_NEAR : BED_NEAR;
		for (ServerPlayer player : level.players()) {
			if (told(player) && player.isAlive() && !player.isSpectator() && player.position().distanceTo(Vec3.atCenterOf(at)) < near && level.isPositionEntityTicking(at)) {
				if (s.stage() == Stage.SQUARE) {
					square(level, player, SQUARE);
				} else {
					bedside(level, player, BED);
				}
				return;
			}
		}
	}

	/** Whoever it was for has gone off in the middle of it: it is all to do again. */
	private static void broken(ServerLevel level) {
		scene = null;
		if (harrod != null) {
			harrod.discard();
			harrod = null;
		}
		if (story(level).stage() != Stage.ACROSS) {
			clear(level);
		}
		CITY.forEach(Entity::discard);
		CITY.clear();
	}

	/** The bell is gone from where it hung or stood last, and the cloth with it. */
	private static void clear(ServerLevel level) {
		story(level).bell().ifPresent(b -> {
			if (level.getBlockState(b).is(Blocks.BELL)) {
				level.setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(b).inflate(1.0), d -> d.entityTags().contains(CLOTH_TAG)).forEach(Entity::discard);
		});
	}

	/** Who is at the far shore, once the bell is there; and it is rung when the light goes. */
	private static void farShore(ServerLevel level, Story s) {
		BlockPos bell = s.bell().orElse(null);
		HUNTING.removeIf(Entity::isRemoved);
		if (kessa != null && kessa.isRemoved()) {
			kessa = null;
		}
		boolean theirs = bell != null && !s.before(Stage.SETTLED) && s.how().orElse(null) == How.ACROSS;
		if (scene != null && scene.how == How.ACROSS) {
			return;
		}
		if (!theirs || !near(level, Vec3.atCenterOf(bell), LEAVES)) {
			if (kessa != null) {
				kessa.discard();
				kessa = null;
			}
			HUNTING.forEach(Entity::discard);
			HUNTING.clear();
			return;
		}
		if (near(level, Vec3.atCenterOf(bell), THERE)) {
			islanders(level, bell, false);
		}
		long time = Math.floorMod(level.getDefaultClockTime(), 24000L), now = level.getGameTime();
		if (time >= 12500L && time < 13000L && now - rung > 2000L) {
			rung = now;
			pulls(kessa, bell);
			ring(level, bell, Direction.NORTH);
		}
	}

	/** A hunter comes to whoever brought it across, against anything great near that shore. */
	private static void help(ServerLevel level, Story s) {
		long now = level.getGameTime();
		HELP.entrySet().removeIf(e -> {
			PathfinderMob hunter = e.getValue().hunter();
			Mob beast = e.getValue().beast();
			if (!hunter.isRemoved() && beast.isAlive() && !beast.isRemoved() && level.getPlayerByUUID(e.getKey()) != null && beast.distanceTo(hunter) < LEAVES) {
				return false;
			}
			if (!hunter.isRemoved()) {
				SolmereThrone.go(hunter, now);
			}
			return true;
		});
		BlockPos far = s.far().orElse(null);
		if (far == null || s.before(Stage.SETTLED)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.getAttached(KNOWN) != How.ACROSS || HELP.containsKey(player.getUUID()) || flat(player.position(), Vec3.atCenterOf(far)) > HELPS
				|| Solmere.inHomeland(player.getBlockX(), player.getBlockZ()) || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			Mob beast = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(24.0), m -> great(player, m)).stream()
				.min(Comparator.comparingDouble(m -> m.distanceToSqr(player))).orElse(null);
			if (beast != null) {
				comes(level, player, beast);
			}
		}
	}

	/** Whether {@code m} is a great beast that is fighting {@code player}. */
	static boolean great(ServerPlayer player, Mob m) {
		return m.isAlive() && !Solmeri.is(m) && m.getMaxHealth() >= GREAT && (m.getTarget() == player || player.getLastHurtMob() == m && player.tickCount - player.getLastHurtMobTimestamp() < 100);
	}

	static void comes(ServerLevel level, ServerPlayer player, Mob beast) {
		Vec3 at = away(level, player.blockPosition(), level.getRandom().nextDouble() * Math.PI * 2.0);
		PathfinderMob hunter = guest(level, at, Solmeri.WARRIOR, level.getRandom().nextBoolean(), ANY);
		if (hunter != null) {
			hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SPEAR));
			HELP.put(player.getUUID(), new Help(hunter, beast));
		}
	}

	/** A few gold motes for {@code player} alone, toward wherever the tale has him go: the far shore, the square, or his house. */
	private static void motes(ServerLevel level, ServerPlayer player) {
		Story s = story(level);
		if (scene != null || s.stage() != Stage.ACROSS && s.stage() != Stage.SQUARE && s.stage() != Stage.LEFT || !told(player)) {
			return;
		}
		boolean across = s.stage() == Stage.ACROSS;
		BlockPos to = !across ? s.stage() == Stage.SQUARE ? SQUARE : BED : player.hasAttached(RIDDEN) ? s.far().orElse(null) : null;
		if (to == null) {
			return;
		}
		RandomSource random = player.getRandom();
		Vec3 eye = player.getEyePosition(), way = Vec3.atCenterOf(to).subtract(eye).normalize();
		Vec3 at = eye.add(way.scale(2.0 + random.nextDouble() * 5.0)).add((random.nextDouble() - 0.5) * 0.8, (random.nextDouble() - 0.5) * 0.8, (random.nextDouble() - 0.5) * 0.8);
		level.sendParticles(player, GOLD, true, false, at.x, at.y, at.z, 2, 0.08, 0.08, 0.08, 0.0);
	}
}
