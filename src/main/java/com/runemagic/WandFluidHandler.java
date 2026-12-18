package com.runemagic;

import com.runemagic.engine.RuneRegistry;
import com.runemagic.engine.WandSpec;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;

/**
 * The wand's mana reserve seen as one honey tank, so Create's Spout fills it and its Item Drain empties it.
 * 1 mB of honey is 1 mana.
 */
public final class WandFluidHandler implements IFluidHandlerItem {

    private final ItemStack wand;
    private final String specId;

    public WandFluidHandler(ItemStack wand, String specId) {
        this.wand = wand;
        this.specId = specId;
    }

    private int capacity() {
        RuneRegistry reg = RuneData.server();
        if (reg == null) reg = RuneData.client();
        WandSpec spec = reg == null ? null : reg.wand(specId);
        return spec == null ? 0 : spec.manaCapacity();
    }

    @Override
    public ItemStack getContainer() {
        return wand;
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        int have = WandItem.mana(wand);
        return tank != 0 || have <= 0 ? FluidStack.EMPTY : new FluidStack(Honey.fluid(), have);
    }

    @Override
    public int getTankCapacity(int tank) {
        return tank == 0 ? capacity() : 0;
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return tank == 0 && Honey.is(stack.getFluid());
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        if (resource.isEmpty() || !Honey.is(resource.getFluid()) || wand.getCount() != 1) return 0;
        int have = WandItem.mana(wand);
        int filled = Math.max(0, Math.min(resource.getAmount(), capacity() - have));
        if (filled > 0 && action.execute()) wand.set(ModContent.MANA.get(), have + filled);
        return filled;
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        if (resource.isEmpty() || !Honey.is(resource.getFluid())) return FluidStack.EMPTY;
        return drain(resource.getAmount(), action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        int have = WandItem.mana(wand);
        int drained = Math.min(Math.max(maxDrain, 0), have);
        if (drained <= 0 || wand.getCount() != 1) return FluidStack.EMPTY;
        if (action.execute()) wand.set(ModContent.MANA.get(), have - drained);
        return new FluidStack(Honey.fluid(), drained);
    }
}
