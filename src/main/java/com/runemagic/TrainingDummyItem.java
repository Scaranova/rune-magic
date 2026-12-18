package com.runemagic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Stands a {@link TrainingDummyEntity} on the clicked block, facing whoever placed it. */
public class TrainingDummyItem extends Item {

    public TrainingDummyItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        BlockPlaceContext place = new BlockPlaceContext(ctx);
        if (!place.canPlace()) return InteractionResult.FAIL;
        Vec3 at = Vec3.atBottomCenterOf(place.getClickedPos());
        if (!ctx.getLevel().noCollision(ModEntities.DUMMY.get().getDimensions().makeBoundingBox(at))) return InteractionResult.FAIL;
        if (ctx.getLevel() instanceof ServerLevel level) {
            TrainingDummyEntity dummy = ModEntities.DUMMY.get().create(level);
            float yaw = net.minecraft.util.Mth.floor((ctx.getRotation() - 180 + 22.5f) / 45) * 45f;
            dummy.moveTo(at.x, at.y, at.z, yaw, 0);
            dummy.setYHeadRot(yaw);
            dummy.setYBodyRot(yaw);
            level.addFreshEntity(dummy);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_STAND_PLACE, SoundSource.BLOCKS, 0.75f, 0.8f);
        }
        ctx.getItemInHand().consume(1, ctx.getPlayer());
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.runemagic.training_dummy").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.runemagic.training_dummy.use").withStyle(ChatFormatting.DARK_GRAY));
    }
}
