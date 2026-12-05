package ru.chunkrandom.mixin;

import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import ru.chunkrandom.RandomChunk;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Inject(method = "tickServer", at = @At("TAIL"))
    private void chunkrandom$tick(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        RandomChunk.tick((MinecraftServer) (Object) this);
    }
}
