package com.jaymoskingdoms.bomd;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Scout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Soul Star (Bosses of Mass Destruction's {@code SoulStarItem}; LGPL-3.0, miyo6032): dropped now and then by the
 * undead a player slays. Thrown, it flies toward the nearest Night Lich tower; set on one of the tower's four altars, it
 * lights it, and when all four burn the Night Lich comes.
 */
public final class SoulStarItem extends Item {
	/** Where the other altars stand from one (a quarter turn of these, four ways round). */
	static final List<BlockPos> QUARTER = List.of(new BlockPos(12, 0, 0), new BlockPos(6, 0, 6));
	static final int SUMMON_DELAY = 20, SEARCH_RINGS = 100;

	public SoulStarItem(Item.Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		Level level = context.getLevel();
		BlockPos pos = context.getClickedPos();
		BlockState state = level.getBlockState(pos);
		if (!state.is(Lich.ALTAR) || state.getValue(LichAltarBlock.LIT)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			server.setBlock(pos, state.setValue(LichAltarBlock.LIT, true), 2);
			context.getItemInHand().shrink(1);
			Vec3 hit = context.getClickLocation();
			server.playSound(null, hit.x, hit.y, hit.z, BomdSounds.SOUL_STAR, SoundSource.NEUTRAL, 0.5F, BomdMath.pitch(server.getRandom()));
			Fx.ring(server, Vec3.atCenterOf(pos).add(0, 0.7, 0), 0.6F, NightLich.BLUE);
			List<BlockPos> others = new ArrayList<>();
			for (Rotation r : Rotation.values()) {
				for (BlockPos q : QUARTER) {
					others.add(pos.offset(q.rotate(r)));
				}
			}
			long lit = others.stream().filter(p -> {
				BlockState s = server.getBlockState(p);
				return s.is(Lich.ALTAR) && s.getValue(LichAltarBlock.LIT);
			}).count();
			if (lit == 3) {
				Events.of(server).add(SUMMON_DELAY, () -> {
					for (BlockPos p : others) {
						if (server.getBlockState(p).is(Lich.ALTAR)) {
							server.destroyBlock(p, false);
						}
					}
					server.destroyBlock(pos, false);
					Lich.summon(server, pos, context.getPlayer());
				});
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE);
		if (hit.getType() == HitResult.Type.BLOCK && level.getBlockState(hit.getBlockPos()).is(Lich.ALTAR)) {
			return InteractionResult.PASS;
		}
		if (level instanceof ServerLevel server) {
			BlockPos tower = Scout.nearest(server, Lich.SOUL_STAR_TARGET, player.blockPosition(), SEARCH_RINGS);
			if (tower == null) {
				return InteractionResult.PASS;
			}
			SoulStarEye eye = new SoulStarEye(server, player.getX(), player.getY(0.5), player.getZ());
			eye.signalTo(tower);
			server.addFreshEntity(eye);
			server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_EYE_LAUNCH, SoundSource.NEUTRAL, 0.5F,
				0.4F / (server.getRandom().nextFloat() * 0.4F + 0.8F));
			stack.consume(1, player);
			player.awardStat(Stats.ITEM_USED.get(this));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("item.jaymoskingdoms.soul_star.tooltip").withStyle(ChatFormatting.GRAY));
	}
}
