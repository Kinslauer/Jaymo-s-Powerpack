package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.life.ShoreBeast;
import com.jaymospowers.power.zfighter.farshore.life.ShoreKind;
import com.jaymospowers.power.zfighter.farshore.life.ShoreLife;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * What lets the worlds go (Andy's pick for the Works: "It was built to move worlds. Its makers died, and it still does it. Vesna gets her
 * answer, and you could find a way to stop it"). It stands in the Works ({@link ShoreLand}), and it has a brake, and nothing to hold the
 * brake with. A {@link #STAY} made of all six of the Far Shore's metals does: while it's in, no more worlds are let go, here or at home.
 * One that's already falling goes on falling. Whoever takes the stay out again sets it going again.
 */
public final class ShoreCradle {
	/** What's in the Works that minds when it's stopped, and how many of each come. */
	private static final ShoreKind[] MINDS = {ShoreKind.DROPFORGE, ShoreKind.LAMPLEGS, ShoreKind.LAMPLEGS, ShoreKind.DROPFORGE};

	/** On the Overworld: the brake is held. */
	public static final AttachmentType<Boolean> STAYED = AttachmentRegistry.create(JaymosPowers.id("cradle_stayed"), b -> b.persistent(Codec.BOOL));

	/** On a player: they've stood under it. Kept through death. */
	public static final AttachmentType<Boolean> SEEN = AttachmentRegistry.create(JaymosPowers.id("cradle_seen"), b -> b.persistent(Codec.BOOL).copyOnDeath());
	private static final double UNDER = 34.0;

	public static Block BRAKE;
	public static Item STAY;

	private ShoreCradle() {
	}

	static void init() {
		ResourceKey<Block> brake = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("cradle_brake"));
		BRAKE = Registry.register(BuiltInRegistries.BLOCK, brake, new Brake(BlockBehaviour.Properties.of().setId(brake).strength(-1.0F, 3600000.0F).sound(SoundType.COPPER)
			.lightLevel(state -> state.getValue(Brake.HELD) ? 12 : 4).noOcclusion()));
		ResourceKey<Item> stay = ResourceKey.create(Registries.ITEM, JaymosPowers.id("world_stay"));
		STAY = Registry.register(BuiltInRegistries.ITEM, stay, new Item(new Item.Properties().setId(stay).stacksTo(1).rarity(Rarity.EPIC).fireResistant()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel works = server.getTickCount() % 40 == 0 ? server.getLevel(ShoreWorld.WORKS.level()) : null;
			if (works != null) {
				for (ServerPlayer player : works.players()) {
					if (!player.hasAttached(SEEN) && player.blockPosition().closerThan(brake(), UNDER)) {
						player.setAttached(SEEN, true);
					}
				}
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(STAY));
	}

	/** Whether the brake is held, and no more worlds are let go. */
	public static boolean stayed(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STAYED, false);
	}

	/** Whether {@code player} has stood under it, and can say what it is. */
	public static boolean seen(ServerPlayer player) {
		return player.getAttachedOrElse(SEEN, false);
	}

	/** Where the brake is. */
	public static BlockPos brake() {
		return new BlockPos(ShoreLand.CRADLE_X * ShoreLand.CELL + ShoreLand.ROAD + (ShoreLand.CELL - ShoreLand.ROAD) / 2, ShoreLand.STREET + 2,
			ShoreLand.CRADLE_Z * ShoreLand.CELL + ShoreLand.ROAD + (ShoreLand.CELL - ShoreLand.ROAD) / 2);
	}

	static void set(ServerLevel level, BlockPos at, boolean held) {
		MinecraftServer server = level.getServer();
		if (held) {
			server.overworld().setAttached(STAYED, true);
		} else {
			server.overworld().removeAttached(STAYED);
		}
		level.setBlock(at, level.getBlockState(at).setValue(Brake.HELD, held), Block.UPDATE_ALL);
		level.playSound(null, at, held ? SoundEvents.ANVIL_LAND : SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 4.0F, 0.5F);
		level.playSound(null, at, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.AMBIENT, 4.0F, held ? 0.5F : 0.8F);
		level.sendParticles(held ? ParticleTypes.LARGE_SMOKE : ParticleTypes.FLAME, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 40, 0.6, 0.6, 0.6, 0.05);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.sendSystemMessage(Component.translatable(held ? "message.jaymospowers.cradle.stopped" : "message.jaymospowers.cradle.going").withStyle(ChatFormatting.GOLD));
		}
	}

	/** What kept it going comes to see who's stopped it. */
	private static void minds(ServerLevel level, ServerPlayer player, BlockPos at) {
		for (int i = 0; i < MINDS.length; i++) {
			double turn = Math.PI * 2.0 * i / MINDS.length + 0.4;
			ShoreBeast beast = ShoreLife.make(level, MINDS[i], at.getX() + 0.5 + Math.cos(turn) * 16.0, ShoreLand.STREET + 1.0, at.getZ() + 0.5 + Math.sin(turn) * 16.0, player);
			if (beast != null && level.noCollision(beast)) {
				level.addFreshEntity(beast);
				beast.setTarget(player);
			}
		}
	}

	/** The brake: a post with a slot in it. */
	static final class Brake extends Block {
		static final BooleanProperty HELD = BooleanProperty.create("held");

		Brake(Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(HELD, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(HELD);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
			if (state.getValue(HELD) || !stack.is(STAY)) {
				return InteractionResult.TRY_WITH_EMPTY_HAND;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer by) {
				if (!player.hasInfiniteMaterials()) {
					stack.shrink(1);
				}
				set(server, pos, true);
				minds(server, by, pos);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer by) {
				if (!state.getValue(HELD)) {
					by.sendOverlayMessage(Component.translatable("message.jaymospowers.cradle.empty"));
				} else if (!player.isSecondaryUseActive()) {
					by.sendOverlayMessage(Component.translatable("message.jaymospowers.cradle.held"));
				} else {
					set(server, pos, false);
					player.getInventory().placeItemBackInInventory(new ItemStack(STAY), Prediction.SERVER_ONLY);
				}
			}
			return InteractionResult.SUCCESS;
		}
	}
}
