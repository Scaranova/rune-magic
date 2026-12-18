package com.runemagic.mixin;

import com.runemagic.client.cinematic.CinematicDirector;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Moves the camera while a spell cinematic plays. Camera events can only turn it, hence the mixin. */
@Mixin(Camera.class)
public abstract class CameraMixin {

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Inject(method = "setup", at = @At("TAIL"))
    private void runemagic$cinematic(BlockGetter level, Entity entity, boolean detached, boolean mirrored,
                                     float partialTick, CallbackInfo ci) {
        CinematicDirector.Pose pose = CinematicDirector.pose(partialTick);
        if (pose == null) return;
        this.detached = pose.detached();
        setRotation(pose.yaw(), pose.pitch());
        setPosition(pose.position());
    }
}
